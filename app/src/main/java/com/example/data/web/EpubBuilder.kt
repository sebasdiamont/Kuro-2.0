package com.example.data.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class MangaEpubPageSource(
    val chapterTitle: String,
    val chapterIndex: Int,
    val fileExt: String,
    val openBytes: () -> ByteArray?
)

object EpubBuilder {

    suspend fun createNovelEpubMangaItem(
        context: Context,
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>
    ): MangaItem = withContext(Dispatchers.IO) {
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            throw IllegalArgumentException("No hay capítulos con texto seleccionados.")
        }

        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Novela Web" }
        val cleanAuthor = author.trim().ifBlank { "Autor desconocido" }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_novel" }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val epubFile = File(filesDir, "${id}_${safeBase}.epub")
        val coverFile = File(coversDir, "${id}_cover.jpg")

        generateBookCoverJpeg(cleanTitle, cleanAuthor, coverFile)

        FileOutputStream(epubFile).use { fos ->
            writeNovelEpubToStream(
                output = fos,
                bookId = id,
                title = cleanTitle,
                author = cleanAuthor,
                summary = summary,
                coverJpegBytes = if (coverFile.exists()) coverFile.readBytes() else null,
                chapters = selected
            )
        }

        val domainChapters = selected.mapIndexed { idx, ch ->
            MangaChapter(
                id = "${id}_ch${idx + 1}",
                mangaId = id,
                title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                chapterNumber = idx + 1,
                pageCount = 1,
                currentPage = idx + 1,
                startPage = idx + 1,
                endPage = idx + 1
            )
        }

        MangaItem(
            id = id,
            title = cleanTitle,
            originalFilename = "${safeBase}.epub",
            author = cleanAuthor,
            description = summary.ifBlank { "Novela guardada desde $sourceUrl (${selected.size} capítulos)." },
            format = SupportedFormat.EPUB,
            coverPath = if (coverFile.exists()) coverFile.absolutePath else "",
            pageCount = selected.size,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("EPUB", "Novela", "Web"),
            genre = "Novela",
            readingDirection = ReadingDirection.LTR,
            fileSize = epubFile.length(),
            isFavorite = false,
            chapters = domainChapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = epubFile.absolutePath
        )
    }

    fun writeNovelEpubToStream(
        output: OutputStream,
        bookId: String,
        title: String,
        author: String,
        summary: String,
        coverJpegBytes: ByteArray?,
        chapters: List<ExtractedNovelChapter>
    ) {
        ZipOutputStream(output).use { zos ->
            writeUncompressedMimetype(zos)
            writeTextEntry(zos, "META-INF/container.xml", containerXml())
            writeTextEntry(zos, "OEBPS/style.css", defaultNovelCss())

            if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                zos.putNextEntry(ZipEntry("OEBPS/images/cover.jpg"))
                zos.write(coverJpegBytes)
                zos.closeEntry()
            }

            val manifestItems = StringBuilder()
            val spineItems = StringBuilder()
            val navLinks = StringBuilder()
            val ncxNavPoints = StringBuilder()

            manifestItems.append("""    <item id="css" href="style.css" media-type="text/css"/>""").append('\n')
            manifestItems.append("""    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""").append('\n')
            manifestItems.append("""    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""").append('\n')
            if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                manifestItems.append("""    <item id="cover-image" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>""").append('\n')
            }

            chapters.forEachIndexed { idx, ch ->
                val chNum = idx + 1
                val fileName = String.format("ch_%04d.xhtml", chNum)
                val chTitle = ch.title.ifBlank { "Capítulo $chNum" }
                val safeTitle = escapeXml(chTitle)
                val safeBody = sanitizeHtmlForXhtml(ch.htmlBody)
                val xhtml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE html>
                    <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="es">
                    <head>
                      <meta charset="utf-8"/>
                      <title>$safeTitle</title>
                      <link rel="stylesheet" type="text/css" href="style.css"/>
                    </head>
                    <body>
                      <h1 class="chapter-title">$safeTitle</h1>
                      <div class="chapter-body">
                        $safeBody
                      </div>
                    </body>
                    </html>
                """.trimIndent()

                writeTextEntry(zos, "OEBPS/$fileName", xhtml)
                manifestItems.append("""    <item id="ch$chNum" href="$fileName" media-type="application/xhtml+xml"/>""").append('\n')
                spineItems.append("""    <itemref idref="ch$chNum"/>""").append('\n')
                navLinks.append("""      <li><a href="$fileName">$safeTitle</a></li>""").append('\n')
                ncxNavPoints.append(
                    """
                    |    <navPoint id="navPoint-$chNum" playOrder="$chNum">
                    |      <navLabel><text>$safeTitle</text></navLabel>
                    |      <content src="$fileName"/>
                    |    </navPoint>
                    """.trimMargin()
                ).append('\n')
            }

            val navXhtml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <head><meta charset="utf-8"/><title>${escapeXml(title)}</title></head>
                <body>
                  <nav epub:type="toc" id="toc">
                    <h1>Índice</h1>
                    <ol>
                $navLinks    </ol>
                  </nav>
                </body>
                </html>
            """.trimIndent()
            writeTextEntry(zos, "OEBPS/nav.xhtml", navXhtml)

            val ncx = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                  <head>
                    <meta name="dtb:uid" content="${escapeXml(bookId)}"/>
                  </head>
                  <docTitle><text>${escapeXml(title)}</text></docTitle>
                  <navMap>
                $ncxNavPoints  </navMap>
                </ncx>
            """.trimIndent()
            writeTextEntry(zos, "OEBPS/toc.ncx", ncx)

            val coverMetaTag = if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                """    <meta name="cover" content="cover-image"/>"""
            } else ""

            val opf = """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookId">${escapeXml(bookId)}</dc:identifier>
                    <dc:title>${escapeXml(title)}</dc:title>
                    <dc:creator>${escapeXml(author)}</dc:creator>
                    <dc:language>es</dc:language>
                    <dc:description>${escapeXml(summary)}</dc:description>
                $coverMetaTag
                  </metadata>
                  <manifest>
                $manifestItems  </manifest>
                  <spine toc="ncx">
                $spineItems  </spine>
                </package>
            """.trimIndent()
            writeTextEntry(zos, "OEBPS/content.opf", opf)
        }
    }

    fun writeMangaEpubToStream(
        output: OutputStream,
        bookId: String,
        title: String,
        author: String,
        description: String,
        isRtl: Boolean,
        coverJpegBytes: ByteArray?,
        pages: List<MangaEpubPageSource>,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        ZipOutputStream(output).use { zos ->
            writeUncompressedMimetype(zos)
            writeTextEntry(zos, "META-INF/container.xml", containerXml())
            writeTextEntry(
                zos,
                "OEBPS/style.css",
                """
                html, body { margin: 0; padding: 0; background: #000000; width: 100%; height: 100%; text-align: center; }
                .page-wrap { display: flex; justify-content: center; align-items: center; min-height: 100vh; }
                img { max-width: 100%; max-height: 100vh; width: auto; height: auto; display: block; margin: 0 auto; }
                """.trimIndent()
            )

            val manifestItems = StringBuilder()
            val spineItems = StringBuilder()
            val navLinks = StringBuilder()
            val ncxNavPoints = StringBuilder()

            manifestItems.append("""    <item id="css" href="style.css" media-type="text/css"/>""").append('\n')
            manifestItems.append("""    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""").append('\n')
            manifestItems.append("""    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""").append('\n')

            if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                zos.putNextEntry(ZipEntry("OEBPS/images/cover.jpg"))
                zos.write(coverJpegBytes)
                zos.closeEntry()
                manifestItems.append("""    <item id="cover-image" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>""").append('\n')
            }

            var lastChapterIndex = -1
            var navCount = 0
            pages.forEachIndexed { idx, page ->
                onProgress(idx + 1, pages.size)
                val bytes = page.openBytes() ?: return@forEachIndexed
                if (bytes.isEmpty()) return@forEachIndexed
                val pageNum = idx + 1
                val cleanExt = page.fileExt.lowercase().trimStart('.').ifBlank { "jpg" }
                val mime = when (cleanExt) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    else -> "image/jpeg"
                }
                val imgHref = String.format("images/page_%04d.%s", pageNum, cleanExt)
                val xhtmlHref = String.format("pages/page_%04d.xhtml", pageNum)

                zos.putNextEntry(ZipEntry("OEBPS/$imgHref"))
                zos.write(bytes)
                zos.closeEntry()

                val safeChTitle = escapeXml(page.chapterTitle.ifBlank { "Página $pageNum" })
                val xhtml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE html>
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head>
                      <meta charset="utf-8"/>
                      <title>$safeChTitle - Pág. $pageNum</title>
                      <link rel="stylesheet" type="text/css" href="../style.css"/>
                    </head>
                    <body>
                      <div class="page-wrap">
                        <img src="../$imgHref" alt="$safeChTitle - $pageNum"/>
                      </div>
                    </body>
                    </html>
                """.trimIndent()
                writeTextEntry(zos, "OEBPS/$xhtmlHref", xhtml)

                manifestItems.append("""    <item id="img$pageNum" href="$imgHref" media-type="$mime"/>""").append('\n')
                manifestItems.append("""    <item id="page$pageNum" href="$xhtmlHref" media-type="application/xhtml+xml"/>""").append('\n')
                spineItems.append("""    <itemref idref="page$pageNum"/>""").append('\n')

                if (page.chapterIndex != lastChapterIndex) {
                    lastChapterIndex = page.chapterIndex
                    navCount++
                    navLinks.append("""      <li><a href="$xhtmlHref">$safeChTitle</a></li>""").append('\n')
                    ncxNavPoints.append(
                        """
                        |    <navPoint id="navPoint-$navCount" playOrder="$navCount">
                        |      <navLabel><text>$safeChTitle</text></navLabel>
                        |      <content src="$xhtmlHref"/>
                        |    </navPoint>
                        """.trimMargin()
                    ).append('\n')
                }
            }

            val navXhtml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <head><meta charset="utf-8"/><title>${escapeXml(title)}</title></head>
                <body>
                  <nav epub:type="toc" id="toc">
                    <h1>Capítulos</h1>
                    <ol>
                $navLinks    </ol>
                  </nav>
                </body>
                </html>
            """.trimIndent()
            writeTextEntry(zos, "OEBPS/nav.xhtml", navXhtml)

            val ncx = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                  <head><meta name="dtb:uid" content="${escapeXml(bookId)}"/></head>
                  <docTitle><text>${escapeXml(title)}</text></docTitle>
                  <navMap>
                $ncxNavPoints  </navMap>
                </ncx>
            """.trimIndent()
            writeTextEntry(zos, "OEBPS/toc.ncx", ncx)

            val coverMetaTag = if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                """    <meta name="cover" content="cover-image"/>"""
            } else ""
            val progressionAttr = if (isRtl) """ page-progression-direction="rtl"""" else """ page-progression-direction="ltr""""

            val opf = """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookId">${escapeXml(bookId)}</dc:identifier>
                    <dc:title>${escapeXml(title)}</dc:title>
                    <dc:creator>${escapeXml(author)}</dc:creator>
                    <dc:language>es</dc:language>
                    <dc:description>${escapeXml(description)}</dc:description>
                $coverMetaTag
                  </metadata>
                  <manifest>
                $manifestItems  </manifest>
                  <spine toc="ncx"$progressionAttr>
                $spineItems  </spine>
                </package>
            """.trimIndent()
            writeTextEntry(zos, "OEBPS/content.opf", opf)
        }
    }

    private fun writeUncompressedMimetype(zos: ZipOutputStream) {
        val bytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply { update(bytes) }
        val entry = ZipEntry("mimetype").apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc.value
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun writeTextEntry(zos: ZipOutputStream, path: String, content: String) {
        zos.putNextEntry(ZipEntry(path))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun containerXml(): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
    """.trimIndent()

    private fun defaultNovelCss(): String = """
        body { font-family: Georgia, serif; line-height: 1.65; padding: 1em; margin: 0; }
        h1.chapter-title { font-size: 1.45em; margin-bottom: 1em; border-bottom: 1px solid rgba(128,128,128,0.25); padding-bottom: 0.4em; }
        p { margin: 0.7em 0; text-align: left; }
        blockquote { margin: 1em 1.2em; padding-left: 0.8em; border-left: 3px solid rgba(139,92,246,0.55); opacity: 0.9; }
    """.trimIndent()

    private fun sanitizeHtmlForXhtml(rawHtml: String): String {
        val cleaned = rawHtml
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace("<br>", "<br/>")
            .replace("<br >", "<br/>")
            .replace("<hr>", "<hr/>")
            .replace("&nbsp;", "&#160;")
        // If rawHtml has plain paragraphs without tags, wrap nicely
        if (!cleaned.contains("<p", ignoreCase = true) && !cleaned.contains("<div", ignoreCase = true)) {
            return cleaned.split(Regex("\\n\\s*\\n+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n") { "<p>${escapeXml(it)}</p>" }
        }
        return cleaned
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun generateBookCoverJpeg(title: String, author: String, dest: File) {
        runCatching {
            val w = 600
            val h = 900
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val bgPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(20, 18, 36), Color.rgb(44, 29, 78), Color.rgb(15, 16, 22)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

            val borderPaint = Paint().apply {
                color = Color.argb(95, 167, 139, 250)
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
            canvas.drawRoundRect(28f, 28f, w - 28f, h - 28f, 28f, 28f, borderPaint)

            val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(167, 139, 250)
                textSize = 26f
                isFakeBoldText = true
            }
            canvas.drawText("讀  KURO NOVEL", 58f, 92f, badgePaint)

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 52f
                isFakeBoldText = true
            }
            val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, w - 116)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(6)
                .build()
            canvas.save()
            canvas.translate(58f, 220f)
            titleLayout.draw(canvas)
            canvas.restore()

            val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(212, 212, 216)
                textSize = 30f
            }
            val authorLayout = StaticLayout.Builder.obtain(author, 0, author.length, authorPaint, w - 116)
                .setMaxLines(2)
                .build()
            canvas.save()
            canvas.translate(58f, h - 140f)
            authorLayout.draw(canvas)
            canvas.restore()

            FileOutputStream(dest).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            bmp.recycle()
        }
    }
}
