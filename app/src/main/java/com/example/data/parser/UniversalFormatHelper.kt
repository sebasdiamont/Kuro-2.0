package com.example.data.parser

import android.content.Context
import android.util.Base64
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.SupportedFormat
import com.example.data.web.DocxConverter
import com.example.data.web.EpubBuilder
import com.example.data.web.WebTextStorage
import com.github.junrar.Archive
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

data class ExtractedBookDocument(
    val title: String,
    val author: String,
    val summary: String,
    val coverBytes: ByteArray?,
    val chapters: List<ExtractedNovelChapter>,
    val embeddedImages: Map<String, ByteArray> = emptyMap()
)

object UniversalFormatHelper {

    private val IMAGE_EXTS = setOf(
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".heic", ".heif", ".bmp", ".tif", ".tiff"
    )

    fun isSupportedImageFilename(path: String): Boolean {
        val base = path.substringAfterLast('/')
        if (path.contains("__MACOSX") || base.startsWith(".")) return false
        val lower = base.lowercase(Locale.ROOT)
        return IMAGE_EXTS.any { lower.endsWith(it) }
    }

    fun detectFormatFromFilenameAndMime(filename: String, mimeType: String? = null): SupportedFormat {
        val lower = filename.lowercase(Locale.ROOT).trim()
        val byName = when {
            lower.endsWith(".cbz") -> SupportedFormat.CBZ
            lower.endsWith(".cbr") -> SupportedFormat.CBR
            lower.endsWith(".zip") -> SupportedFormat.ZIP
            lower.endsWith(".rar") -> SupportedFormat.RAR
            lower.endsWith(".cb7") -> SupportedFormat.CB7
            lower.endsWith(".7z") -> SupportedFormat.SEVEN_Z
            lower.endsWith(".pdf") -> SupportedFormat.PDF
            lower.endsWith(".epub") -> SupportedFormat.EPUB
            lower.endsWith(".docx") || lower.endsWith(".docm") -> SupportedFormat.DOCX
            lower.endsWith(".doc") -> SupportedFormat.DOC
            lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml") || lower.endsWith(".mhtml") -> SupportedFormat.HTML
            lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".text") || lower.endsWith(".csv") -> SupportedFormat.TXT
            lower.endsWith(".md") || lower.endsWith(".markdown") -> SupportedFormat.MD
            lower.endsWith(".rtf") -> SupportedFormat.RTF
            lower.endsWith(".odt") -> SupportedFormat.ODT
            lower.endsWith(".fb2") -> SupportedFormat.FB2
            IMAGE_EXTS.any { lower.endsWith(it) } -> SupportedFormat.IMAGE
            else -> SupportedFormat.OTHER
        }
        if (byName != SupportedFormat.OTHER) return byName

        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            mime.contains("epub") -> SupportedFormat.EPUB
            mime == "application/pdf" -> SupportedFormat.PDF
            mime.contains("wordprocessingml") -> SupportedFormat.DOCX
            mime == "application/msword" -> SupportedFormat.DOC
            mime.contains("opendocument.text") -> SupportedFormat.ODT
            mime.contains("fictionbook") -> SupportedFormat.FB2
            mime == "text/html" || mime == "application/xhtml+xml" -> SupportedFormat.HTML
            mime == "text/markdown" -> SupportedFormat.MD
            mime == "application/rtf" || mime == "text/rtf" -> SupportedFormat.RTF
            mime.startsWith("text/") -> SupportedFormat.TXT
            mime.contains("comicbook-rar") || mime.contains("rar") -> SupportedFormat.CBR
            mime.contains("7z") -> SupportedFormat.SEVEN_Z
            mime.contains("comicbook") || mime == "application/zip" -> SupportedFormat.CBZ
            mime.startsWith("image/") -> SupportedFormat.IMAGE
            else -> SupportedFormat.OTHER
        }
    }

    private fun readMagicBytes(file: File, count: Int = 16): ByteArray {
        if (!file.exists() || !file.isFile) return ByteArray(0)
        return FileInputStream(file).use { fis ->
            val buf = ByteArray(count)
            val read = fis.read(buf)
            if (read <= 0) ByteArray(0) else buf.copyOf(read)
        }
    }

    private fun isZipMagic(magic: ByteArray): Boolean =
        magic.size >= 4 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte() &&
            ((magic[2] == 0x03.toByte() && magic[3] == 0x04.toByte()) ||
                (magic[2] == 0x05.toByte() && magic[3] == 0x06.toByte()))

    private fun is7zMagic(magic: ByteArray): Boolean =
        magic.size >= 6 &&
            magic[0] == 0x37.toByte() && magic[1] == 0x7A.toByte() &&
            magic[2] == 0xBC.toByte() && magic[3] == 0xAF.toByte() &&
            magic[4] == 0x27.toByte() && magic[5] == 0x1C.toByte()

    private fun isRar5Magic(magic: ByteArray): Boolean =
        magic.size >= 8 &&
            magic[0] == 0x52.toByte() && magic[1] == 0x61.toByte() &&
            magic[2] == 0x72.toByte() && magic[3] == 0x21.toByte() &&
            magic[4] == 0x1A.toByte() && magic[5] == 0x07.toByte() &&
            magic[6] == 0x01.toByte() && magic[7] == 0x00.toByte()

    private fun isRarMagic(magic: ByteArray): Boolean =
        magic.size >= 4 &&
            magic[0] == 0x52.toByte() && magic[1] == 0x61.toByte() &&
            magic[2] == 0x72.toByte() && magic[3] == 0x21.toByte()

    private fun isPdfMagic(magic: ByteArray): Boolean =
        magic.size >= 5 &&
            magic[0] == 0x25.toByte() && magic[1] == 0x50.toByte() &&
            magic[2] == 0x44.toByte() && magic[3] == 0x46.toByte() &&
            magic[4] == 0x2D.toByte()

    private fun isImageMagic(magic: ByteArray): Boolean {
        if (magic.size >= 3 && magic[0] == 0xFF.toByte() && magic[1] == 0xD8.toByte() && magic[2] == 0xFF.toByte()) return true // JPEG
        if (magic.size >= 8 && magic[0] == 0x89.toByte() && magic[1] == 0x50.toByte() && magic[2] == 0x4E.toByte() && magic[3] == 0x47.toByte()) return true // PNG
        if (magic.size >= 6 && magic[0] == 0x47.toByte() && magic[1] == 0x49.toByte() && magic[2] == 0x46.toByte() && magic[3] == 0x38.toByte()) return true // GIF
        if (magic.size >= 12 &&
            magic[0] == 0x52.toByte() && magic[1] == 0x49.toByte() && magic[2] == 0x46.toByte() && magic[3] == 0x46.toByte() &&
            magic[8] == 0x57.toByte() && magic[9] == 0x45.toByte() && magic[10] == 0x42.toByte() && magic[11] == 0x50.toByte()
        ) return true // WEBP
        if (magic.size >= 2 && magic[0] == 0x42.toByte() && magic[1] == 0x4D.toByte()) return true // BMP
        return false
    }

    /**
     * Inspects actual file bytes (magic header + ZIP entry layout) when filename/MIME lacks a clear extension.
     */
    fun detectFormatByFileContent(file: File): SupportedFormat {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return SupportedFormat.OTHER
        val head = readMagicBytes(file, 1024)
        if (head.isEmpty()) return SupportedFormat.OTHER

        if (isPdfMagic(head)) return SupportedFormat.PDF
        if (isImageMagic(head)) return SupportedFormat.IMAGE
        if (is7zMagic(head)) return SupportedFormat.SEVEN_Z
        if (isRarMagic(head)) return SupportedFormat.CBR

        if (isZipMagic(head)) {
            val zipDetected = runCatching {
                ZipFile(file).use { zf ->
                    var hasContainer = false
                    var hasOpf = false
                    var hasDocx = false
                    var hasOdt = false
                    var hasImages = false
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val n = entry.name.lowercase(Locale.ROOT)
                        when {
                            n == "meta-inf/container.xml" -> hasContainer = true
                            n.endsWith(".opf") -> hasOpf = true
                            n == "word/document.xml" -> hasDocx = true
                            n == "content.xml" -> hasOdt = true
                            n == "mimetype" -> {
                                val mt = runCatching {
                                    zf.getInputStream(entry).bufferedReader().use { it.readText().trim().lowercase(Locale.ROOT) }
                                }.getOrDefault("")
                                if (mt.contains("epub")) hasContainer = true
                                if (mt.contains("opendocument.text")) hasOdt = true
                            }
                            isSupportedImageFilename(entry.name) -> hasImages = true
                        }
                    }
                    when {
                        hasContainer || hasOpf -> SupportedFormat.EPUB
                        hasDocx -> SupportedFormat.DOCX
                        hasOdt -> SupportedFormat.ODT
                        hasImages -> SupportedFormat.CBZ
                        else -> SupportedFormat.ZIP
                    }
                }
            }.getOrDefault(SupportedFormat.ZIP)
            return zipDetected
        }

        val headText = head.toString(Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
        if (headText.startsWith("{\\rtf")) return SupportedFormat.RTF
        if (headText.contains("<fictionbook")) return SupportedFormat.FB2
        if (headText.startsWith("<!doctype html") || headText.startsWith("<html") || headText.contains("<body")) {
            return SupportedFormat.HTML
        }

        val hasNull = head.any { it == 0.toByte() }
        if (!hasNull) {
            val printable = head.count { b ->
                val v = b.toInt() and 0xFF
                v == 9 || v == 10 || v == 13 || v >= 32
            }
            if (printable.toFloat() / head.size.toFloat() >= 0.88f) {
                return SupportedFormat.TXT
            }
        }
        return SupportedFormat.OTHER
    }

    /**
     * Extracts image entries from CBZ, ZIP, CBR, RAR, 7Z, or CB7 into [destDir] cleanly
     * with zip-slip protection, returning naturally-ordered image [File]s.
     */
    fun extractArchiveImagesToDir(
        archiveFile: File,
        format: SupportedFormat,
        destDir: File,
        filename: String
    ): List<File> {
        val magic = readMagicBytes(archiveFile)
        val effectiveKind = when {
            isZipMagic(magic) -> SupportedFormat.ZIP
            is7zMagic(magic) -> SupportedFormat.SEVEN_Z
            isRar5Magic(magic) -> {
                throw IllegalArgumentException(
                    "\"$filename\" usa compresión RAR5. Puedes abrir CBR/RAR4, ZIP/CBZ y 7Z/CB7 directamente; para RAR5 reempaqueta a CBZ o 7Z."
                )
            }
            else -> format
        }

        val sigFile = File(destDir, ".kuro_arch_sig")
        val expectedSig = "${archiveFile.length()}:${archiveFile.lastModified()}:${archiveFile.name}"
        if (destDir.exists() && sigFile.exists() && runCatching { sigFile.readText() == expectedSig }.getOrDefault(false)) {
            val cached = FileParserService.collectOrderedFolderImages(destDir)
            if (cached.isNotEmpty()) return cached
        }

        if (destDir.exists()) destDir.deleteRecursively()
        destDir.mkdirs()
        val canonicalRoot = destDir.canonicalPath + File.separator

        when (effectiveKind) {
            SupportedFormat.ZIP, SupportedFormat.CBZ -> {
                ZipFile(archiveFile).use { zf ->
                    zf.entries().asSequence()
                        .filter { !it.isDirectory && isSupportedImageFilename(it.name) }
                        .forEachIndexed { idx, entry ->
                            val cleanName = sanitizeRelativeEntryName(entry.name, idx)
                            val outFile = File(destDir, cleanName)
                            if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Ruta inválida en archivo: ${entry.name}")
                            }
                            outFile.parentFile?.mkdirs()
                            zf.getInputStream(entry).use { inp ->
                                FileOutputStream(outFile).use { fos -> inp.copyTo(fos) }
                            }
                        }
                }
            }

            SupportedFormat.SEVEN_Z, SupportedFormat.CB7 -> {
                SevenZFile.Builder().setFile(archiveFile).get().use { szf ->
                    var entry = szf.nextEntry
                    var idx = 0
                    val buf = ByteArray(32 * 1024)
                    while (entry != null) {
                        if (!entry.isDirectory && isSupportedImageFilename(entry.name)) {
                            val cleanName = sanitizeRelativeEntryName(entry.name, idx++)
                            val outFile = File(destDir, cleanName)
                            if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Ruta inválida en 7Z: ${entry.name}")
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                while (true) {
                                    val n = szf.read(buf)
                                    if (n <= 0) break
                                    fos.write(buf, 0, n)
                                }
                            }
                        }
                        entry = szf.nextEntry
                    }
                }
            }

            SupportedFormat.CBR, SupportedFormat.RAR -> {
                runCatching {
                    Archive(archiveFile).use { rar ->
                        if (rar.isEncrypted) {
                            throw IllegalArgumentException("\"$filename\" está cifrado con contraseña.")
                        }
                        var header = rar.nextFileHeader()
                        var idx = 0
                        while (header != null) {
                            val name = header.fileName.replace('\\', '/')
                            if (!header.isDirectory && isSupportedImageFilename(name)) {
                                val cleanName = sanitizeRelativeEntryName(name, idx++)
                                val outFile = File(destDir, cleanName)
                                if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                                    throw SecurityException("Ruta inválida en RAR/CBR: $name")
                                }
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    rar.extractFile(header, fos)
                                }
                            }
                            header = rar.nextFileHeader()
                        }
                    }
                }.getOrElse { err ->
                    if (err is IllegalArgumentException || err is SecurityException) throw err
                    throw IllegalArgumentException(
                        "No se pudo extraer \"$filename\" como RAR/CBR (${err.message ?: "formato RAR no compatible"})."
                    )
                }
            }

            else -> throw IllegalArgumentException("Formato de archivo comprimido no compatible: $filename")
        }

        val ordered = FileParserService.collectOrderedFolderImages(destDir)
        if (ordered.isEmpty()) {
            destDir.deleteRecursively()
            throw IllegalArgumentException("No se encontraron imágenes válidas dentro de \"$filename\".")
        }
        runCatching { sigFile.writeText(expectedSig) }
        return ordered
    }

    private fun sanitizeRelativeEntryName(raw: String, fallbackIdx: Int): String {
        val norm = raw.replace('\\', '/').trimStart('/')
        val segments = norm.split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .map { seg -> seg.replace(Regex("[^a-zA-Z0-9._ -]"), "_") }
        return if (segments.isEmpty()) String.format(Locale.US, "page_%04d.jpg", fallbackIdx + 1)
        else segments.joinToString("/")
    }

    /**
     * Parses ANY supported text/book format (DOCX, DOC, ODT, FB2, HTML, MD, RTF, TXT) into structured chapters
     * and optional cover + embedded images.
     */
    fun extractBookDocument(
        file: File,
        filename: String,
        format: SupportedFormat
    ): ExtractedBookDocument {
        val magic = readMagicBytes(file)
        val headAscii = magic.toString(Charsets.ISO_8859_1).lowercase(Locale.ROOT)
        val effectiveFormat = when {
            format == SupportedFormat.DOC && headAscii.startsWith("{\\rtf") -> SupportedFormat.RTF
            format == SupportedFormat.DOC && (headAscii.contains("<html") || headAscii.contains("<!doctype")) -> SupportedFormat.HTML
            format == SupportedFormat.DOC && isZipMagic(magic) -> SupportedFormat.DOCX
            else -> format
        }

        val meta = FileParserService.parseFilenameMetadata(filename)
        return when (effectiveFormat) {
            SupportedFormat.DOCX -> extractDocxDocument(file, meta.title, meta.author)
            SupportedFormat.ODT -> extractOdtDocument(file, meta.title, meta.author)
            SupportedFormat.FB2 -> extractFb2Document(file, meta.title, meta.author)
            SupportedFormat.HTML -> extractHtmlDocument(file, meta.title, meta.author)
            SupportedFormat.MD -> extractMarkdownDocument(file, meta.title, meta.author)
            SupportedFormat.RTF -> extractRtfDocument(file, meta.title, meta.author)
            SupportedFormat.TXT -> extractTxtDocument(file, meta.title, meta.author)
            SupportedFormat.DOC -> extractLegacyDocBinary(file, meta.title, meta.author)
            else -> throw IllegalArgumentException("Formato de documento no compatible: $filename")
        }
    }

    /**
     * Materializes any extracted [SupportedFormat.isBookFormat] into a real offline EPUB cache file
     * so `EpubReaderScreen` renders every book format with full pagination, fonts, TTS, notes, and illustrations.
     */
    fun materializeCachedEpubFromBookFile(
        context: Context,
        mangaId: String,
        sourceFile: File,
        filename: String,
        format: SupportedFormat,
        fallbackTitle: String,
        fallbackAuthor: String
    ): File {
        val cacheDir = File(context.cacheDir, "kuro_converted_epub").apply { mkdirs() }
        val outEpub = File(cacheDir, "${mangaId}_${format.ext}.epub")
        val sigFile = File(cacheDir, "${mangaId}_${format.ext}.sig")
        val sig = "${sourceFile.length()}:${sourceFile.lastModified()}:${sourceFile.absolutePath}"
        if (outEpub.exists() && outEpub.length() > 128L &&
            sigFile.exists() && runCatching { sigFile.readText() == sig }.getOrDefault(false)
        ) {
            return outEpub
        }

        val doc = extractBookDocument(sourceFile, filename, format)
        val tmpOut = File(cacheDir, "${mangaId}_${format.ext}.tmp.epub")
        FileOutputStream(tmpOut).use { fos ->
            EpubBuilder.writeNovelEpubToStream(
                output = fos,
                bookId = mangaId,
                title = doc.title.ifBlank { fallbackTitle },
                author = doc.author.ifBlank { fallbackAuthor },
                summary = doc.summary,
                coverJpegBytes = doc.coverBytes,
                chapters = doc.chapters,
                embeddedImages = doc.embeddedImages
            )
        }
        if (outEpub.exists()) outEpub.delete()
        if (!tmpOut.renameTo(outEpub)) {
            tmpOut.copyTo(outEpub, overwrite = true)
            tmpOut.delete()
        }
        runCatching { sigFile.writeText(sig) }
        return outEpub
    }

    private fun extractDocxDocument(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml")
                ?: throw IllegalArgumentException("El DOCX no contiene word/document.xml válido.")
            val docXml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()

            var title = fallbackTitle
            var author = fallbackAuthor
            var summary = ""
            zip.getEntry("docProps/core.xml")?.let { core ->
                runCatching {
                    val xml = zip.getInputStream(core).bufferedReader(Charsets.UTF_8).readText()
                    Regex("""<dc:title[^>]*>(.*?)</dc:title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { title = decodeXmlText(it) }
                    Regex("""<dc:creator[^>]*>(.*?)</dc:creator>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { author = decodeXmlText(it) }
                    Regex("""<dc:description[^>]*>(.*?)</dc:description>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { summary = decodeXmlText(it) }
                }
            }

            // Map relationship IDs to word/media/* images
            val relsMap = mutableMapOf<String, String>()
            zip.getEntry("word/_rels/document.xml.rels")?.let { relEntry ->
                runCatching {
                    val relXml = zip.getInputStream(relEntry).bufferedReader(Charsets.UTF_8).readText()
                    Regex("""<Relationship\b([^>]+)/?>""", RegexOption.IGNORE_CASE).findAll(relXml).forEach { m ->
                        val attrs = m.groupValues[1]
                        val id = Regex("""\bId=["']([^"']+)["']""").find(attrs)?.groupValues?.getOrNull(1) ?: return@forEach
                        val target = Regex("""\bTarget=["']([^"']+)["']""").find(attrs)?.groupValues?.getOrNull(1) ?: return@forEach
                        val normalized = if (target.startsWith("word/")) target else "word/${target.trimStart('/')}"
                        relsMap[id] = normalized
                    }
                }
            }

            val embeddedImages = linkedMapOf<String, ByteArray>()
            var coverBytes: ByteArray? = null

            val blocks = parseDocxBlocks(docXml, relsMap) { zipPath ->
                val cleanKey = "images/docx_${zipPath.substringAfterLast('/')}"
                if (!embeddedImages.containsKey(cleanKey)) {
                    zip.getEntry(zipPath)?.let { entry ->
                        runCatching { zip.getInputStream(entry).readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { bytes ->
                            embeddedImages[cleanKey] = bytes
                            if (coverBytes == null) coverBytes = bytes
                        }
                    }
                }
                if (embeddedImages.containsKey(cleanKey)) cleanKey else null
            }

            val chapters = buildChaptersFromBlocks(blocks, title)
            if (chapters.isEmpty()) {
                throw IllegalArgumentException("El documento DOCX no contiene texto legible.")
            }
            return ExtractedBookDocument(
                title = title,
                author = author,
                summary = summary.ifBlank { "Documento DOCX (${chapters.size} secciones)." },
                coverBytes = coverBytes,
                chapters = chapters,
                embeddedImages = embeddedImages
            )
        }
    }

    private data class DocBlock(
        val isHeading: Boolean,
        val headingLevel: Int = 0,
        val text: String = "",
        val imageHref: String? = null
    )

    private fun parseDocxBlocks(
        xml: String,
        relsMap: Map<String, String>,
        resolveMediaKey: (String) -> String?
    ): List<DocBlock> {
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = dbf.newDocumentBuilder().parse(org.xml.sax.InputSource(StringReader(xml)))
        val out = mutableListOf<DocBlock>()

        fun walkParagraphContent(node: Node, buf: StringBuilder, imagesFound: MutableList<String>) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType != Node.ELEMENT_NODE) continue
                val local = (child.localName ?: child.nodeName).substringAfter(':')
                when (local) {
                    "t", "delText" -> buf.append(child.textContent ?: "")
                    "br", "cr" -> buf.append('\n')
                    "tab" -> buf.append(' ')
                    "blip" -> {
                        val attrs = child.attributes
                        val embedId = (0 until attrs.length)
                            .map { attrs.item(it) }
                            .firstOrNull { (it.localName ?: it.nodeName).endsWith("embed") }
                            ?.nodeValue
                        if (!embedId.isNullOrBlank()) {
                            relsMap[embedId]?.let { zipPath ->
                                resolveMediaKey(zipPath)?.let { key -> imagesFound.add(key) }
                            }
                        }
                    }
                    else -> walkParagraphContent(child, buf, imagesFound)
                }
            }
        }

        fun detectHeadingLevel(pNode: Node): Int {
            val pChildren = pNode.childNodes
            for (i in 0 until pChildren.length) {
                val child = pChildren.item(i)
                if (child.nodeType != Node.ELEMENT_NODE) continue
                val local = (child.localName ?: child.nodeName).substringAfter(':')
                if (local == "pPr") {
                    val prChildren = child.childNodes
                    for (j in 0 until prChildren.length) {
                        val prChild = prChildren.item(j) as? Element ?: continue
                        val prLocal = (prChild.localName ?: prChild.nodeName).substringAfter(':')
                        if (prLocal == "pStyle") {
                            val valAttr = prChild.getAttribute("w:val").ifBlank { prChild.getAttribute("val") }
                            if (valAttr.equals("Title", true) || valAttr.equals("Heading1", true) || valAttr.equals("Ttulo1", true) || valAttr == "1") {
                                return 1
                            }
                            if (valAttr.equals("Heading2", true) || valAttr.equals("Ttulo2", true) || valAttr == "2") {
                                return 2
                            }
                        }
                    }
                }
            }
            return 0
        }

        fun walkTree(node: Node) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType != Node.ELEMENT_NODE) continue
                val local = (child.localName ?: child.nodeName).substringAfter(':')
                if (local == "p") {
                    val buf = StringBuilder()
                    val imgs = mutableListOf<String>()
                    walkParagraphContent(child, buf, imgs)
                    val hLevel = detectHeadingLevel(child)
                    val txt = buf.toString().trim()
                    if (txt.isNotEmpty()) {
                        out.add(DocBlock(isHeading = hLevel > 0, headingLevel = hLevel, text = txt))
                    }
                    imgs.forEach { href ->
                        out.add(DocBlock(isHeading = false, imageHref = href))
                    }
                } else {
                    walkTree(child)
                }
            }
        }

        walkTree(doc.documentElement)
        return out
    }

    private fun extractOdtDocument(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        ZipFile(file).use { zip ->
            val contentEntry = zip.getEntry("content.xml")
                ?: throw IllegalArgumentException("El archivo ODT no contiene content.xml válido.")
            val contentXml = zip.getInputStream(contentEntry).bufferedReader(Charsets.UTF_8).readText()

            var title = fallbackTitle
            var author = fallbackAuthor
            var summary = ""
            zip.getEntry("meta.xml")?.let { metaEntry ->
                runCatching {
                    val xml = zip.getInputStream(metaEntry).bufferedReader(Charsets.UTF_8).readText()
                    Regex("""<dc:title[^>]*>(.*?)</dc:title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { title = decodeXmlText(it) }
                    Regex("""<dc:creator[^>]*>(.*?)</dc:creator>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { author = decodeXmlText(it) }
                    Regex("""<dc:description[^>]*>(.*?)</dc:description>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { summary = decodeXmlText(it) }
                }
            }

            val embeddedImages = linkedMapOf<String, ByteArray>()
            var coverBytes: ByteArray? = null
            val blocks = mutableListOf<DocBlock>()

            val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            val doc = dbf.newDocumentBuilder().parse(org.xml.sax.InputSource(StringReader(contentXml)))

            fun collectText(node: Node, buf: StringBuilder) {
                val children = node.childNodes
                for (i in 0 until children.length) {
                    val c = children.item(i)
                    when (c.nodeType) {
                        Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> buf.append(c.nodeValue ?: "")
                        Node.ELEMENT_NODE -> {
                            val l = (c.localName ?: c.nodeName).substringAfter(':')
                            when (l) {
                                "line-break" -> buf.append('\n')
                                "s" -> buf.append(' ')
                                "tab" -> buf.append(' ')
                                "image" -> {
                                    val el = c as Element
                                    val href = (0 until el.attributes.length).map { el.attributes.item(it) }
                                        .firstOrNull { (it.localName ?: it.nodeName) == "href" }?.nodeValue
                                    if (!href.isNullOrBlank()) {
                                        val norm = href.trimStart('/')
                                        zip.getEntry(norm)?.let { entry ->
                                            val bytes = runCatching { zip.getInputStream(entry).readBytes() }.getOrNull()
                                            if (bytes != null && bytes.isNotEmpty()) {
                                                val key = "images/odt_${norm.substringAfterLast('/')}"
                                                embeddedImages[key] = bytes
                                                if (coverBytes == null) coverBytes = bytes
                                                blocks.add(DocBlock(isHeading = false, imageHref = key))
                                            }
                                        }
                                    }
                                }
                                else -> collectText(c, buf)
                            }
                        }
                    }
                }
            }

            fun walk(node: Node) {
                val children = node.childNodes
                for (i in 0 until children.length) {
                    val c = children.item(i)
                    if (c.nodeType != Node.ELEMENT_NODE) continue
                    val local = (c.localName ?: c.nodeName).substringAfter(':')
                    if (local == "h" || local == "p") {
                        val buf = StringBuilder()
                        collectText(c, buf)
                        val txt = buf.toString().trim()
                        if (txt.isNotEmpty()) {
                            val outline = if (local == "h") {
                                (c as? Element)?.getAttribute("text:outline-level")?.toIntOrNull() ?: 1
                            } else 0
                            blocks.add(DocBlock(isHeading = local == "h", headingLevel = outline, text = txt))
                        }
                    } else {
                        walk(c)
                    }
                }
            }

            walk(doc.documentElement)
            val chapters = buildChaptersFromBlocks(blocks, title)
            if (chapters.isEmpty()) {
                throw IllegalArgumentException("El documento ODT no contiene texto legible.")
            }
            return ExtractedBookDocument(
                title = title,
                author = author,
                summary = summary.ifBlank { "Documento ODT (${chapters.size} secciones)." },
                coverBytes = coverBytes,
                chapters = chapters,
                embeddedImages = embeddedImages
            )
        }
    }

    private fun extractFb2Document(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        val rawBytes = file.readBytes()
        val xmlText = decodeBytesSmart(rawBytes)
        val embeddedImages = linkedMapOf<String, ByteArray>()
        var coverId: String? = null

        // Parse binary images first
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser().apply { setInput(StringReader(xmlText.dropWhile { it != '<' })) }

        var title = fallbackTitle
        var authorFirst = ""
        var authorLast = ""
        val summaryBuf = StringBuilder()
        val chapters = mutableListOf<ExtractedNovelChapter>()

        var inTitleInfo = false
        var inBookTitle = false
        var inAuthor = false
        var inFirstName = false
        var inLastName = false
        var inAnnotation = false
        var inCoverPage = false
        var inBody = false
        var sectionDepth = 0
        var inSectionTitle = false
        var currentSectionTitle = StringBuilder()
        var currentSectionHtml = StringBuilder()
        var currentParaBuf = StringBuilder()
        var inParagraphTag = false
        var currentBinaryId: String? = null
        var currentBinaryExt = "jpg"
        val currentBinaryB64 = StringBuilder()

        fun flushSection() {
            val html = currentSectionHtml.toString().trim()
            val plain = WebTextStorage.htmlToEditablePlainText(html)
            val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
            if (words > 0 || html.contains("<img")) {
                val idx = chapters.size + 1
                val chTitle = currentSectionTitle.toString().trim().ifBlank { "Sección $idx" }
                chapters.add(
                    ExtractedNovelChapter(
                        id = "fb2_ch_$idx",
                        chapterNumber = idx,
                        title = chTitle,
                        htmlBody = html,
                        plainPreview = plain.take(240),
                        wordCount = words,
                        selected = true
                    )
                )
            }
            currentSectionTitle.clear()
            currentSectionHtml.clear()
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    when (tag) {
                        "title-info" -> inTitleInfo = true
                        "book-title" -> if (inTitleInfo) inBookTitle = true
                        "author" -> if (inTitleInfo) inAuthor = true
                        "first-name" -> if (inAuthor) inFirstName = true
                        "last-name" -> if (inAuthor) inLastName = true
                        "annotation" -> if (inTitleInfo) inAnnotation = true
                        "coverpage" -> if (inTitleInfo) inCoverPage = true
                        "body" -> inBody = true
                        "section" -> if (inBody) {
                            if (sectionDepth == 0) {
                                currentSectionTitle.clear()
                                currentSectionHtml.clear()
                            }
                            sectionDepth++
                        }
                        "title" -> if (inBody && sectionDepth > 0) inSectionTitle = true
                        "p", "v", "subtitle" -> {
                            inParagraphTag = true
                            currentParaBuf.clear()
                        }
                        "empty-line" -> if (inBody) currentSectionHtml.append("<p><br/></p>\n")
                        "image" -> {
                            val hrefAttr = (0 until parser.attributeCount)
                                .map { parser.getAttributeName(it) to parser.getAttributeValue(it) }
                                .firstOrNull { it.first.substringAfter(':') == "href" }
                                ?.second
                                ?.trimStart('#')
                            if (!hrefAttr.isNullOrBlank()) {
                                if (inCoverPage && coverId == null) {
                                    coverId = hrefAttr
                                } else if (inBody) {
                                    currentSectionHtml.append("<div class=\"epub-img\"><img src=\"images/fb2_${escapeXmlAttr(hrefAttr)}\" alt=\"\"/></div>\n")
                                }
                            }
                        }
                        "binary" -> {
                            currentBinaryId = parser.getAttributeValue(null, "id")
                            val cType = parser.getAttributeValue(null, "content-type").orEmpty().lowercase(Locale.ROOT)
                            currentBinaryExt = when {
                                cType.contains("png") -> "png"
                                cType.contains("webp") -> "webp"
                                else -> "jpg"
                            }
                            currentBinaryB64.clear()
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    val t = parser.text.orEmpty()
                    when {
                        currentBinaryId != null -> currentBinaryB64.append(t)
                        inBookTitle -> title = t.trim().ifBlank { title }
                        inFirstName -> authorFirst = t.trim()
                        inLastName -> authorLast = t.trim()
                        inAnnotation -> summaryBuf.append(t).append(' ')
                        inSectionTitle -> currentSectionTitle.append(t).append(' ')
                        inParagraphTag -> currentParaBuf.append(t)
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    when (tag) {
                        "title-info" -> inTitleInfo = false
                        "book-title" -> inBookTitle = false
                        "author" -> inAuthor = false
                        "first-name" -> inFirstName = false
                        "last-name" -> inLastName = false
                        "annotation" -> inAnnotation = false
                        "coverpage" -> inCoverPage = false
                        "title" -> inSectionTitle = false
                        "p", "v", "subtitle" -> {
                            if (inParagraphTag && inBody && !inSectionTitle) {
                                val text = currentParaBuf.toString().trim()
                                if (text.isNotEmpty()) {
                                    if (tag == "subtitle") {
                                        currentSectionHtml.append("<h3>").append(escapeXmlAttr(text)).append("</h3>\n")
                                    } else {
                                        currentSectionHtml.append("<p>").append(escapeXmlAttr(text)).append("</p>\n")
                                    }
                                }
                            }
                            inParagraphTag = false
                        }
                        "section" -> {
                            if (inBody) {
                                sectionDepth--
                                if (sectionDepth <= 0) {
                                    sectionDepth = 0
                                    flushSection()
                                }
                            }
                        }
                        "body" -> {
                            flushSection()
                            inBody = false
                        }
                        "binary" -> {
                            val binId = currentBinaryId
                            if (!binId.isNullOrBlank()) {
                                runCatching {
                                    val cleanB64 = currentBinaryB64.toString().replace(Regex("\\s+"), "")
                                    val decoded = Base64.decode(cleanB64, Base64.DEFAULT)
                                    if (decoded.isNotEmpty()) {
                                        embeddedImages["images/fb2_$binId"] = decoded
                                    }
                                }
                            }
                            currentBinaryId = null
                            currentBinaryB64.clear()
                        }
                    }
                }
            }
            event = parser.next()
        }

        // Rewrite image references in htmlBody to exact manifest keys and resolve cover
        val coverBytes = coverId?.let { embeddedImages["images/fb2_$it"] } ?: embeddedImages.values.firstOrNull()
        val author = listOf(authorFirst, authorLast).filter { it.isNotBlank() }.joinToString(" ").ifBlank { fallbackAuthor }
        if (chapters.isEmpty()) {
            throw IllegalArgumentException("El archivo FB2 no contiene texto legible.")
        }
        return ExtractedBookDocument(
            title = title,
            author = author,
            summary = summaryBuf.toString().trim().take(400),
            coverBytes = coverBytes,
            chapters = chapters,
            embeddedImages = embeddedImages
        )
    }

    private fun extractHtmlDocument(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        val raw = decodeBytesSmart(file.readBytes())
        val title = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(raw)?.groupValues?.getOrNull(1)?.let { decodeXmlText(it.replace(Regex("<[^>]+>"), "")) }
            ?.trim()?.ifBlank { fallbackTitle } ?: fallbackTitle
        val author = Regex("""<meta[^>]+name=["']author["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.getOrNull(1)?.let(::decodeXmlText)?.trim()?.ifBlank { fallbackAuthor } ?: fallbackAuthor

        val bodyMatch = Regex("""<body[^>]*>(.*?)</body>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(raw)
        val bodyHtml = (bodyMatch?.groupValues?.getOrNull(1) ?: raw)
            .replace(Regex("""<(script|style|noscript|nav|header|footer)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")

        // Split on <h1> or <h2> if multiple headings present, else build single/chunked chapters preserving <p> and <img>
        val headingSplit = Regex("""(?=<h[12]\b[^>]*>)""", RegexOption.IGNORE_CASE).split(bodyHtml)
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val chapters = mutableListOf<ExtractedNovelChapter>()
        if (headingSplit.size >= 2) {
            headingSplit.forEach { chunk ->
                val chTitle = Regex("""<h[12][^>]*>(.*?)</h[12]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(chunk)?.groupValues?.getOrNull(1)?.replace(Regex("<[^>]+>"), "")?.let(::decodeXmlText)?.trim()
                val withoutHeading = chunk.replaceFirst(Regex("""<h[12][^>]*>.*?</h[12]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
                val safeHtml = sanitizeBodyHtmlPreservingParagraphsAndImages(withoutHeading)
                val plain = WebTextStorage.htmlToEditablePlainText(safeHtml)
                val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
                if (words > 0 || safeHtml.contains("<img")) {
                    val idx = chapters.size + 1
                    chapters.add(
                        ExtractedNovelChapter(
                            id = "html_ch_$idx",
                            chapterNumber = idx,
                            title = chTitle?.ifBlank { null } ?: "Sección $idx",
                            htmlBody = safeHtml,
                            plainPreview = plain.take(240),
                            wordCount = words,
                            selected = true
                        )
                    )
                }
            }
        }

        if (chapters.isEmpty()) {
            val safeHtml = sanitizeBodyHtmlPreservingParagraphsAndImages(bodyHtml)
            val plain = WebTextStorage.htmlToEditablePlainText(safeHtml)
            val paras = plain.split(Regex("\\n\\s*\\n+")).filter { it.isNotBlank() }
            if (paras.isEmpty() && !safeHtml.contains("<img")) {
                throw IllegalArgumentException("El documento HTML no contiene texto legible.")
            }
            if (safeHtml.contains("<img") && paras.size <= 35) {
                chapters.add(
                    ExtractedNovelChapter(
                        id = "html_ch_1",
                        chapterNumber = 1,
                        title = title,
                        htmlBody = safeHtml,
                        plainPreview = plain.take(240),
                        wordCount = plain.split(Regex("\\s+")).count { it.isNotBlank() },
                        selected = true
                    )
                )
            } else {
                paras.chunked(26).forEachIndexed { idx, chunk ->
                    val chunkText = chunk.joinToString("\n\n")
                    chapters.add(
                        ExtractedNovelChapter(
                            id = "html_ch_${idx + 1}",
                            chapterNumber = idx + 1,
                            title = if (idx == 0) title else "Parte ${idx + 1}",
                            htmlBody = WebTextStorage.plainTextToHtmlBody(chunkText),
                            plainPreview = chunkText.take(240),
                            wordCount = chunkText.split(Regex("\\s+")).count { it.isNotBlank() },
                            selected = true
                        )
                    )
                }
            }
        }

        return ExtractedBookDocument(
            title = title,
            author = author,
            summary = "Documento HTML (${chapters.size} secciones).",
            coverBytes = null,
            chapters = chapters
        )
    }

    private fun extractMarkdownDocument(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        val text = decodeBytesSmart(file.readBytes()).replace("\r\n", "\n")
        val blocks = mutableListOf<DocBlock>()
        val paraBuf = StringBuilder()

        fun flushPara() {
            val p = paraBuf.toString().trim()
            if (p.isNotEmpty()) {
                val cleaned = p
                    .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                    .replace(Regex("""__(.+?)__"""), "$1")
                    .replace(Regex("""\*(.+?)\*"""), "$1")
                    .replace(Regex("""`([^`]+)`"""), "$1")
                    .replace(Regex("""\[([^]]+)]\(([^)]+)\)"""), "$1")
                blocks.add(DocBlock(isHeading = false, text = cleaned))
            }
            paraBuf.clear()
        }

        text.lines().forEach { rawLine ->
            val line = rawLine.trimEnd()
            val headingMatch = Regex("""^(#{1,3})\s+(.+)$""").find(line.trim())
            when {
                headingMatch != null -> {
                    flushPara()
                    val level = headingMatch.groupValues[1].length
                    val headingText = headingMatch.groupValues[2].trim().trimEnd('#').trim()
                    blocks.add(DocBlock(isHeading = true, headingLevel = level, text = headingText))
                }
                line.isBlank() -> flushPara()
                line.trimStart().startsWith("---") || line.trimStart().startsWith("***") -> {
                    flushPara()
                }
                else -> {
                    val cleanedLine = line.trim().removePrefix("> ").removePrefix("- ").removePrefix("* ")
                    if (paraBuf.isNotEmpty()) paraBuf.append('\n')
                    paraBuf.append(cleanedLine)
                }
            }
        }
        flushPara()

        val firstTitle = blocks.firstOrNull { it.isHeading && it.headingLevel == 1 }?.text ?: fallbackTitle
        val chapters = buildChaptersFromBlocks(blocks, firstTitle)
        if (chapters.isEmpty()) {
            throw IllegalArgumentException("El archivo Markdown está vacío.")
        }
        return ExtractedBookDocument(
            title = firstTitle,
            author = fallbackAuthor,
            summary = "Documento Markdown (${chapters.size} secciones).",
            coverBytes = null,
            chapters = chapters
        )
    }

    private fun extractRtfDocument(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        val raw = file.readBytes().toString(Charsets.ISO_8859_1)
        val plain = parseRtfToPlainText(raw)
        val blocks = splitPlainTextIntoSmartBlocks(plain)
        val chapters = buildChaptersFromBlocks(blocks, fallbackTitle)
        if (chapters.isEmpty()) {
            throw IllegalArgumentException("El archivo RTF no contiene texto legible.")
        }
        return ExtractedBookDocument(
            title = fallbackTitle,
            author = fallbackAuthor,
            summary = "Documento RTF (${chapters.size} secciones).",
            coverBytes = null,
            chapters = chapters
        )
    }

    private fun extractTxtDocument(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        val plain = decodeBytesSmart(file.readBytes()).replace("\r\n", "\n")
        val blocks = splitPlainTextIntoSmartBlocks(plain)
        val chapters = buildChaptersFromBlocks(blocks, fallbackTitle)
        if (chapters.isEmpty()) {
            throw IllegalArgumentException("El archivo de texto está vacío.")
        }
        return ExtractedBookDocument(
            title = fallbackTitle,
            author = fallbackAuthor,
            summary = "Documento de texto (${chapters.size} secciones).",
            coverBytes = null,
            chapters = chapters
        )
    }

    private fun extractLegacyDocBinary(
        file: File,
        fallbackTitle: String,
        fallbackAuthor: String
    ): ExtractedBookDocument {
        val bytes = file.readBytes()
        // Scan OLE2 Word binary for printable UTF-16LE runs and Windows-1252 runs
        val utf16Runs = extractPrintableUtf16LeRuns(bytes)
        val cp1252Runs = extractPrintableCp1252Runs(bytes)
        val bestText = if (utf16Runs.length >= cp1252Runs.length * 0.6) utf16Runs else cp1252Runs
        val cleaned = bestText
            .replace(Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F]"""), " ")
            .replace(Regex("""[ \t]{2,}"""), " ")
            .trim()
        val blocks = splitPlainTextIntoSmartBlocks(cleaned)
        val chapters = buildChaptersFromBlocks(blocks, fallbackTitle)
        if (chapters.isEmpty()) {
            throw IllegalArgumentException("No se pudo extraer texto legible de este archivo .DOC antiguo. Conviértelo a DOCX o PDF si está cifrado.")
        }
        return ExtractedBookDocument(
            title = fallbackTitle,
            author = fallbackAuthor,
            summary = "Documento Word (.doc) (${chapters.size} secciones).",
            coverBytes = null,
            chapters = chapters
        )
    }

    private fun extractPrintableUtf16LeRuns(bytes: ByteArray): String {
        val out = StringBuilder()
        val run = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            val code = (hi shl 8) or lo
            val ch = code.toChar()
            val isText = code == 0x0D || code == 0x0A || code == 0x09 ||
                (code in 0x20..0x7E) || (code in 0x00A0..0x024F) || (code in 0x2010..0x2026)
            if (isText) {
                run.append(if (code == 0x0D) '\n' else ch)
            } else {
                if (run.length >= 24 && run.count { it.isLetter() } >= 10) {
                    out.append(run).append("\n\n")
                }
                run.clear()
            }
            i += 2
        }
        if (run.length >= 24 && run.count { it.isLetter() } >= 10) {
            out.append(run)
        }
        return out.toString()
    }

    private fun extractPrintableCp1252Runs(bytes: ByteArray): String {
        val text = String(bytes, Charset.forName("windows-1252"))
        val out = StringBuilder()
        val run = StringBuilder()
        for (ch in text) {
            val code = ch.code
            val ok = ch == '\n' || ch == '\r' || ch == '\t' ||
                (code in 0x20..0x7E) || (code in 0x00A0..0x024F)
            if (ok) {
                run.append(if (ch == '\r') '\n' else ch)
            } else {
                if (run.length >= 32 && run.count { it.isLetter() } >= 14) {
                    out.append(run).append("\n\n")
                }
                run.clear()
            }
        }
        if (run.length >= 32 && run.count { it.isLetter() } >= 14) {
            out.append(run)
        }
        return out.toString()
    }

    fun parseRtfToPlainText(rtf: String): String {
        val skipDestinations = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "headerl", "headerr", "headerf", "footerl", "footerr", "footerf",
            "footnote", "listtable", "listoverridetable", "revtbl", "rsidtbl", "generator"
        )
        data class GroupState(val uc: Int, val skip: Boolean)

        val stack = ArrayDeque<GroupState>()
        var ucSkip = 1
        var skip = false
        var ignorable = false
        val out = StringBuilder()
        val win1252 = Charset.forName("windows-1252")

        var i = 0
        val len = rtf.length
        while (i < len) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    stack.addLast(GroupState(ucSkip, skip))
                    ignorable = false
                    i++
                }
                '}' -> {
                    val prev = if (stack.isNotEmpty()) stack.removeLast() else GroupState(1, false)
                    ucSkip = prev.uc
                    skip = prev.skip
                    ignorable = false
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= len) break
                    val next = rtf[i]
                    when (next) {
                        '*' -> {
                            ignorable = true
                            i++
                        }
                        '\\', '{', '}' -> {
                            if (!skip) out.append(next)
                            i++
                        }
                        '~' -> {
                            if (!skip) out.append(' ')
                            i++
                        }
                        '-', '_' -> {
                            if (!skip) out.append('-')
                            i++
                        }
                        '\'' -> {
                            i++
                            val hex = if (i + 1 < len) rtf.substring(i, i + 2) else ""
                            val byteVal = hex.toIntOrNull(16)
                            if (byteVal != null && !skip) {
                                out.append(String(byteArrayOf(byteVal.toByte()), win1252))
                            }
                            if (hex.length == 2) i += 2
                        }
                        '\r', '\n' -> {
                            if (!skip) out.append("\n\n")
                            i++
                        }
                        else -> {
                            val wordStart = i
                            while (i < len && rtf[i].isLetter()) i++
                            val word = rtf.substring(wordStart, i)
                            val paramStart = i
                            if (i < len && (rtf[i] == '-' || rtf[i].isDigit())) {
                                i++
                                while (i < len && rtf[i].isDigit()) i++
                            }
                            val param = rtf.substring(paramStart, i).toIntOrNull()
                            if (i < len && rtf[i] == ' ') i++

                            if (ignorable || word in skipDestinations) {
                                skip = true
                            } else if (!skip) {
                                when (word) {
                                    "par", "line" -> out.append("\n\n")
                                    "tab" -> out.append(' ')
                                    "emdash" -> out.append('—')
                                    "endash" -> out.append('–')
                                    "lquote" -> out.append('‘')
                                    "rquote" -> out.append('’')
                                    "ldblquote" -> out.append('“')
                                    "rdblquote" -> out.append('”')
                                    "bullet" -> out.append("• ")
                                    "uc" -> if (param != null) ucSkip = param.coerceAtLeast(0)
                                    "u" -> {
                                        if (param != null) {
                                            val cp = if (param < 0) param + 65536 else param
                                            out.append(cp.toChar())
                                            var skipped = 0
                                            while (skipped < ucSkip && i < len) {
                                                if (rtf[i] == '\\' && i + 3 < len && rtf[i + 1] == '\'') {
                                                    i += 4
                                                    skipped++
                                                } else if (rtf[i] == '{' || rtf[i] == '}') {
                                                    break
                                                } else {
                                                    i++
                                                    skipped++
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            ignorable = false
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (!skip) out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private val CHAPTER_HEADING_REGEX = Regex(
        """^(Cap[íi]tulo|Chapter|Parte|Part|Libro|Book|Acto|Pr[óo]logo|Prologue|Ep[íi]logo|Epilogue|Prefacio)\b.*""",
        RegexOption.IGNORE_CASE
    )

    private fun splitPlainTextIntoSmartBlocks(plain: String): List<DocBlock> {
        val rawParas = plain
            .replace("\r\n", "\n")
            .split(Regex("\\n\\s*\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val effectiveLines = if (rawParas.size <= 1 && plain.lines().size > 8) {
            plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else rawParas

        return effectiveLines.map { p ->
            val singleLine = p.replace('\n', ' ').trim()
            val isHeading = singleLine.length in 2..110 && CHAPTER_HEADING_REGEX.matches(singleLine)
            DocBlock(isHeading = isHeading, headingLevel = if (isHeading) 1 else 0, text = p)
        }
    }

    private fun buildChaptersFromBlocks(blocks: List<DocBlock>, fallbackTitle: String): List<ExtractedNovelChapter> {
        if (blocks.isEmpty()) return emptyList()

        val headingCount = blocks.count { it.isHeading && it.headingLevel in 1..2 }
        val chapters = mutableListOf<ExtractedNovelChapter>()

        if (headingCount >= 2) {
            var curTitle = fallbackTitle
            val htmlBuf = StringBuilder()
            val plainBuf = StringBuilder()

            fun flush() {
                val html = htmlBuf.toString().trim()
                val plain = plainBuf.toString().trim()
                val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
                if (words > 0 || html.contains("<img")) {
                    val idx = chapters.size + 1
                    chapters.add(
                        ExtractedNovelChapter(
                            id = "doc_ch_$idx",
                            chapterNumber = idx,
                            title = curTitle.ifBlank { "Sección $idx" },
                            htmlBody = html,
                            plainPreview = plain.take(240),
                            wordCount = words,
                            selected = true
                        )
                    )
                }
                htmlBuf.clear()
                plainBuf.clear()
            }

            for (b in blocks) {
                if (b.isHeading && b.headingLevel in 1..2) {
                    if (htmlBuf.isNotEmpty()) flush()
                    curTitle = b.text
                } else if (!b.imageHref.isNullOrBlank()) {
                    htmlBuf.append("<div class=\"epub-img\"><img src=\"${escapeXmlAttr(b.imageHref)}\" alt=\"\"/></div>\n")
                } else if (b.isHeading) {
                    htmlBuf.append("<h3>").append(escapeXmlAttr(b.text)).append("</h3>\n")
                    plainBuf.append(b.text).append("\n\n")
                } else {
                    htmlBuf.append("<p>").append(escapeXmlAttr(b.text).replace("\n", "<br/>")).append("</p>\n")
                    plainBuf.append(b.text).append("\n\n")
                }
            }
            flush()
        } else {
            val contentBlocks = blocks.filterNot { it.isHeading && it.text.equals(fallbackTitle, true) }
            val chunkSize = 26
            contentBlocks.chunked(chunkSize).forEachIndexed { idx, chunk ->
                val htmlBuf = StringBuilder()
                val plainBuf = StringBuilder()
                chunk.forEach { b ->
                    when {
                        !b.imageHref.isNullOrBlank() -> htmlBuf.append("<div class=\"epub-img\"><img src=\"${escapeXmlAttr(b.imageHref)}\" alt=\"\"/></div>\n")
                        b.isHeading -> {
                            htmlBuf.append("<h2>").append(escapeXmlAttr(b.text)).append("</h2>\n")
                            plainBuf.append(b.text).append("\n\n")
                        }
                        else -> {
                            htmlBuf.append("<p>").append(escapeXmlAttr(b.text).replace("\n", "<br/>")).append("</p>\n")
                            plainBuf.append(b.text).append("\n\n")
                        }
                    }
                }
                val plain = plainBuf.toString().trim()
                val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
                if (words > 0 || htmlBuf.contains("<img")) {
                    val num = chapters.size + 1
                    chapters.add(
                        ExtractedNovelChapter(
                            id = "doc_sec_$num",
                            chapterNumber = num,
                            title = if (num == 1) fallbackTitle else "Sección $num",
                            htmlBody = htmlBuf.toString(),
                            plainPreview = plain.take(240),
                            wordCount = words,
                            selected = true
                        )
                    )
                }
            }
        }
        return chapters
    }

    private fun sanitizeBodyHtmlPreservingParagraphsAndImages(bodyHtml: String): String {
        val sb = StringBuilder()
        val tokenRegex = Regex(
            """<img\b[^>]*src=["']([^"']+)["'][^>]*>|<p\b[^>]*>(.*?)</p>|<h([1-6])\b[^>]*>(.*?)</h\3>|<blockquote\b[^>]*>(.*?)</blockquote>|<li\b[^>]*>(.*?)</li>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        tokenRegex.findAll(bodyHtml).forEach { m ->
            val imgSrc = m.groupValues[1]
            val pInner = m.groupValues[2]
            val hLvl = m.groupValues[3]
            val hInner = m.groupValues[4]
            val bqInner = m.groupValues[5]
            val liInner = m.groupValues[6]
            when {
                imgSrc.isNotBlank() && !imgSrc.startsWith("data:image/svg", true) -> {
                    if (imgSrc.startsWith("data:image/", true)) {
                        sb.append("<div class=\"epub-img\"><img src=\"").append(escapeXmlAttr(imgSrc)).append("\" alt=\"\"/></div>\n")
                    }
                }
                hInner.isNotBlank() -> {
                    val t = decodeXmlText(hInner.replace(Regex("<[^>]+>"), "")).trim()
                    if (t.isNotEmpty()) sb.append("<h$hLvl>").append(escapeXmlAttr(t)).append("</h$hLvl>\n")
                }
                bqInner.isNotBlank() -> {
                    val t = decodeXmlText(bqInner.replace(Regex("<[^>]+>"), "")).trim()
                    if (t.isNotEmpty()) sb.append("<blockquote>").append(escapeXmlAttr(t)).append("</blockquote>\n")
                }
                liInner.isNotBlank() -> {
                    val t = decodeXmlText(liInner.replace(Regex("<[^>]+>"), "")).trim()
                    if (t.isNotEmpty()) sb.append("<p>• ").append(escapeXmlAttr(t)).append("</p>\n")
                }
                pInner.isNotBlank() -> {
                    // Check for inline data:image inside <p>
                    Regex("""<img\b[^>]*src=["'](data:image/[^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE).findAll(pInner).forEach { im ->
                        sb.append("<div class=\"epub-img\"><img src=\"").append(escapeXmlAttr(im.groupValues[1])).append("\" alt=\"\"/></div>\n")
                    }
                    val t = decodeXmlText(pInner.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), "")).trim()
                    if (t.isNotEmpty()) sb.append("<p>").append(escapeXmlAttr(t).replace("\n", "<br/>")).append("</p>\n")
                }
            }
        }
        return sb.toString()
    }

    private fun decodeBytesSmart(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('\uFFFD')) {
            String(bytes, Charset.forName("windows-1252"))
        } else utf8
    }

    private fun decodeXmlText(raw: String): String =
        raw.replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")

    private fun escapeXmlAttr(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
