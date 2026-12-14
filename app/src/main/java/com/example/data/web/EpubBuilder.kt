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
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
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
        chapters: List<ExtractedNovelChapter>,
        coverUrl: String? = null,
        coverBytesOverride: ByteArray? = null,
        imageReferer: String? = null,
        imageCookies: String = ""
    ): MangaItem = withContext(Dispatchers.IO) {
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            throw IllegalArgumentException("No hay capítulos con texto seleccionados.")
        }

        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Novela Web" }
        val cleanAuthor = author.trim().ifBlank { "Autor desconocido" }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_novel" }

        val userAgent = runCatching { HiddenWebViewHost.resolveBrowserUserAgent(context) }
            .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36")

        val embeddedImages = linkedMapOf<String, ByteArray>()
        val chaptersWithEmbeddedImages = embedRemoteAndDataImagesForChapters(
            chapters = selected,
            referer = imageReferer?.takeIf { it.isNotBlank() } ?: sourceUrl,
            cookies = imageCookies,
            userAgent = userAgent,
            outImages = embeddedImages
        )

        var resolvedCoverBytes: ByteArray? = coverBytesOverride?.takeIf { it.size > 64 }
        if (resolvedCoverBytes == null && !coverUrl.isNullOrBlank()) {
            resolvedCoverBytes = downloadNovelImageBytes(
                rawUrl = coverUrl,
                referer = imageReferer?.takeIf { it.isNotBlank() } ?: sourceUrl,
                cookies = imageCookies,
                userAgent = userAgent
            )?.first
        }
        if (resolvedCoverBytes == null) {
            resolvedCoverBytes = embeddedImages.values.firstOrNull { it.size > 1024 }
        }

        val estimatedBytes = chaptersWithEmbeddedImages.sumOf { it.htmlBody.length.toLong() * 2L } +
            embeddedImages.values.sumOf { it.size.toLong() } +
            512L * 1024L
        val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes)
        if (!diskCheck.hasEnoughSpace) {
            throw IOException("Espacio insuficiente para guardar el EPUB (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
        }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val epubFile = File(filesDir, "${id}_${safeBase}.epub")
        val coverFile = File(coversDir, "${id}_cover.jpg")

        if (resolvedCoverBytes != null && resolvedCoverBytes.isNotEmpty()) {
            runCatching {
                resolvedCoverBytes.inputStream().use { inp ->
                    com.example.data.parser.FileParserService.saveBitmapStreamAsJpeg(inp, coverFile)
                }
            }.onFailure {
                generateBookCoverJpeg(cleanTitle, cleanAuthor, coverFile)
            }
        } else {
            generateBookCoverJpeg(cleanTitle, cleanAuthor, coverFile)
        }

        val finalCoverBytes = if (coverFile.exists() && coverFile.length() > 0L) coverFile.readBytes() else resolvedCoverBytes

        AdaptiveResourceManager.writeFileAtomically(
            targetFile = epubFile,
            validateStaging = ::validateEpubZipArchive
        ) { tmpFile ->
            FileOutputStream(tmpFile).use { fos ->
                writeNovelEpubToStream(
                    output = fos,
                    bookId = id,
                    title = cleanTitle,
                    author = cleanAuthor,
                    summary = summary,
                    coverJpegBytes = finalCoverBytes,
                    chapters = chaptersWithEmbeddedImages,
                    embeddedImages = embeddedImages
                )
            }
        }
        KuroDiagnostics.record(
            operation = "epub_builder",
            stage = "GUARDADO_EPUB",
            message = "EPUB creado atómicamente (${chaptersWithEmbeddedImages.size} cap., ${embeddedImages.size} imgs, ${epubFile.length() / 1024} KB)"
        )

        val domainChapters = chaptersWithEmbeddedImages.mapIndexed { idx, ch ->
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

        val detectedNovelLang = com.example.data.parser.BookLanguageDetector.detectFromTextSample(
            chaptersWithEmbeddedImages.asSequence()
                .take(2)
                .joinToString(" ") { it.plainPreview.ifBlank { it.htmlBody.replace(Regex("<[^>]+>"), " ") } }
        ).ifBlank {
            com.example.data.parser.BookLanguageDetector.detectFromMetadata(cleanTitle, summary)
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
            internalFilePath = epubFile.absolutePath,
            language = detectedNovelLang
        )
    }

    suspend fun updateNovelEpubMangaItem(
        context: Context,
        existing: MangaItem,
        title: String,
        author: String,
        summary: String,
        chapters: List<ExtractedNovelChapter>
    ): MangaItem = withContext(Dispatchers.IO) {
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            throw IllegalArgumentException("Debe haber al menos un capítulo con texto.")
        }
        val cleanTitle = title.trim().ifBlank { existing.title.ifBlank { "Libro" } }
        val cleanAuthor = author.trim().ifBlank { existing.author.ifBlank { "Autor desconocido" } }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_novel" }

        val estimatedBytes = selected.sumOf { it.htmlBody.length.toLong() * 2L } + 512L * 1024L
        val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes)
        if (!diskCheck.hasEnoughSpace) {
            throw IOException("Espacio insuficiente para actualizar el EPUB (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
        }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val epubFile = existing.internalFilePath?.let { File(it) }?.takeIf { it.parentFile?.exists() == true }
            ?: File(filesDir, "${existing.id}_${safeBase}.epub")
        val coverFile = existing.coverPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
            ?: File(coversDir, "${existing.id}_cover.jpg").also {
                generateBookCoverJpeg(cleanTitle, cleanAuthor, it)
            }

        AdaptiveResourceManager.writeFileAtomically(
            targetFile = epubFile,
            validateStaging = ::validateEpubZipArchive
        ) { tmpFile ->
            FileOutputStream(tmpFile).use { fos ->
                writeNovelEpubToStream(
                    output = fos,
                    bookId = existing.id,
                    title = cleanTitle,
                    author = cleanAuthor,
                    summary = summary,
                    coverJpegBytes = if (coverFile.exists()) coverFile.readBytes() else null,
                    chapters = selected
                )
            }
        }
        com.example.data.parser.FileParserService.invalidateEpubCache(context, existing.id)
        KuroDiagnostics.record(
            operation = "epub_builder",
            stage = "ACTUALIZACION_EPUB",
            message = "EPUB actualizado atómicamente (${selected.size} cap.)"
        )

        val domainChapters = selected.mapIndexed { idx, ch ->
            MangaChapter(
                id = "${existing.id}_ch${idx + 1}",
                mangaId = existing.id,
                title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                chapterNumber = idx + 1,
                pageCount = 1,
                currentPage = idx + 1,
                startPage = idx + 1,
                endPage = idx + 1
            )
        }

        val updatedLang = com.example.data.parser.BookLanguageDetector.detectFromTextSample(
            selected.asSequence()
                .take(2)
                .joinToString(" ") { it.plainPreview.ifBlank { it.htmlBody.replace(Regex("<[^>]+>"), " ") } }
        ).ifBlank { existing.language }

        existing.copy(
            title = cleanTitle,
            originalFilename = if (existing.originalFilename.endsWith(".epub", true)) existing.originalFilename else "${safeBase}.epub",
            author = cleanAuthor,
            description = summary.ifBlank { existing.description },
            coverPath = if (coverFile.exists()) coverFile.absolutePath else existing.coverPath,
            pageCount = selected.size,
            currentPage = existing.currentPage.coerceIn(1, selected.size),
            fileSize = epubFile.length(),
            chapters = domainChapters,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            internalFilePath = epubFile.absolutePath,
            language = updatedLang
        )
    }

    suspend fun buildEpub(
        outputFile: File,
        title: String,
        author: String,
        summary: String,
        chapters: List<ExtractedNovelChapter>,
        coverBytes: ByteArray? = null,
        embedImages: Boolean = false,
        imageReferer: String = "",
        imageCookies: String = ""
    ) = withContext(Dispatchers.IO) {
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            throw IllegalArgumentException("No hay capítulos con texto para construir el EPUB.")
        }
        val cleanTitle = title.trim().ifBlank { "Libro traducido" }
        val cleanAuthor = author.trim().ifBlank { "Autor desconocido" }

        val embeddedImages = linkedMapOf<String, ByteArray>()
        val finalChapters = if (embedImages) {
            val ua = HiddenWebViewHost.resolveBrowserUserAgent(null)
            embedRemoteAndDataImagesForChapters(
                chapters = selected,
                referer = imageReferer,
                cookies = imageCookies,
                userAgent = ua,
                outImages = embeddedImages
            )
        } else {
            selected
        }

        val resolvedCoverBytes = when {
            coverBytes != null && coverBytes.isNotEmpty() -> coverBytes
            embeddedImages.values.any { it.size > 1024 } -> embeddedImages.values.first { it.size > 1024 }
            else -> {
                val tmpCover = File.createTempFile("kuro_cover_", ".jpg", outputFile.parentFile)
                try {
                    generateBookCoverJpeg(cleanTitle, cleanAuthor, tmpCover)
                    if (tmpCover.exists()) tmpCover.readBytes() else null
                } finally {
                    tmpCover.delete()
                }
            }
        }
        outputFile.parentFile?.mkdirs()
        AdaptiveResourceManager.writeFileAtomically(
            targetFile = outputFile,
            validateStaging = ::validateEpubZipArchive
        ) { tmpFile ->
            FileOutputStream(tmpFile).use { fos ->
                writeNovelEpubToStream(
                    output = fos,
                    bookId = "kuro_epub_${System.currentTimeMillis()}",
                    title = cleanTitle,
                    author = cleanAuthor,
                    summary = summary,
                    coverJpegBytes = resolvedCoverBytes,
                    chapters = finalChapters,
                    embeddedImages = embeddedImages
                )
            }
        }
    }

    private fun validateEpubZipArchive(file: File): Boolean = runCatching {
        ZipFile(file).use { zip ->
            zip.getEntry("mimetype") != null &&
                zip.getEntry("META-INF/container.xml") != null &&
                zip.getEntry("OEBPS/content.opf") != null
        }
    }.getOrDefault(false)

    fun writeNovelEpubToStream(
        output: OutputStream,
        bookId: String,
        title: String,
        author: String,
        summary: String,
        coverJpegBytes: ByteArray?,
        chapters: List<ExtractedNovelChapter>,
        embeddedImages: Map<String, ByteArray> = emptyMap()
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

            embeddedImages.entries.forEachIndexed { imgIdx, (hrefRaw, imgBytes) ->
                if (imgBytes.isEmpty()) return@forEachIndexed
                val cleanHref = hrefRaw.trimStart('/').let {
                    if (it.startsWith("images/")) it else "images/$it"
                }
                val lower = cleanHref.lowercase()
                val mime = when {
                    lower.endsWith(".png") -> "image/png"
                    lower.endsWith(".webp") -> "image/webp"
                    lower.endsWith(".gif") -> "image/gif"
                    lower.endsWith(".avif") -> "image/avif"
                    else -> "image/jpeg"
                }
                zos.putNextEntry(ZipEntry("OEBPS/$cleanHref"))
                zos.write(imgBytes)
                zos.closeEntry()
                manifestItems.append("""    <item id="emb_img_$imgIdx" href="${escapeXml(cleanHref)}" media-type="$mime"/>""").append('\n')
            }

            chapters.forEachIndexed { idx, ch ->
                val chNum = idx + 1
                val fileName = String.format("ch_%04d.xhtml", chNum)
                val chTitle = ch.title.ifBlank { "Capítulo $chNum" }
                val safeTitle = escapeXml(chTitle)
                val safeBody = sanitizeHtmlForXhtml(ch.htmlBody)
                val xhtml = buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                    append("<!DOCTYPE html>\n")
                    append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"es\">\n")
                    append("<head>\n")
                    append("  <meta charset=\"utf-8\"/>\n")
                    append("  <title>$safeTitle</title>\n")
                    append("  <link rel=\"stylesheet\" type=\"text/css\" href=\"style.css\"/>\n")
                    append("</head>\n")
                    append("<body>\n")
                    append("  <h1 class=\"chapter-title\">$safeTitle</h1>\n")
                    append("  <div class=\"chapter-body\">\n")
                    append(safeBody).append('\n')
                    append("  </div>\n")
                    append("</body>\n")
                    append("</html>\n")
                }

                writeTextEntry(zos, "OEBPS/$fileName", xhtml)
                manifestItems.append("""    <item id="ch$chNum" href="$fileName" media-type="application/xhtml+xml"/>""").append('\n')
                spineItems.append("""    <itemref idref="ch$chNum"/>""").append('\n')
                navLinks.append("""      <li><a href="$fileName">$safeTitle</a></li>""").append('\n')
                ncxNavPoints.append(
                    "    <navPoint id=\"navPoint-$chNum\" playOrder=\"$chNum\">\n" +
                        "      <navLabel><text>$safeTitle</text></navLabel>\n" +
                        "      <content src=\"$fileName\"/>\n" +
                        "    </navPoint>\n"
                )
            }

            val navXhtml = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<!DOCTYPE html>\n")
                append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">\n")
                append("<head><meta charset=\"utf-8\"/><title>${escapeXml(title)}</title></head>\n")
                append("<body>\n")
                append("  <nav epub:type=\"toc\" id=\"toc\">\n")
                append("    <h1>Índice</h1>\n")
                append("    <ol>\n")
                append(navLinks)
                append("    </ol>\n")
                append("  </nav>\n")
                append("</body>\n")
                append("</html>\n")
            }
            writeTextEntry(zos, "OEBPS/nav.xhtml", navXhtml)

            val ncx = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\">\n")
                append("  <head>\n")
                append("    <meta name=\"dtb:uid\" content=\"${escapeXml(bookId)}\"/>\n")
                append("  </head>\n")
                append("  <docTitle><text>${escapeXml(title)}</text></docTitle>\n")
                append("  <navMap>\n")
                append(ncxNavPoints)
                append("  </navMap>\n")
                append("</ncx>\n")
            }
            writeTextEntry(zos, "OEBPS/toc.ncx", ncx)

            val coverMetaTag = if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                "    <meta name=\"cover\" content=\"cover-image\"/>\n"
            } else ""

            val opf = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"BookId\">\n")
                append("  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n")
                append("    <dc:identifier id=\"BookId\">${escapeXml(bookId)}</dc:identifier>\n")
                append("    <dc:title>${escapeXml(title)}</dc:title>\n")
                append("    <dc:creator>${escapeXml(author)}</dc:creator>\n")
                append("    <dc:language>es</dc:language>\n")
                append("    <dc:description>${escapeXml(summary)}</dc:description>\n")
                append(coverMetaTag)
                append("  </metadata>\n")
                append("  <manifest>\n")
                append(manifestItems)
                append("  </manifest>\n")
                append("  <spine toc=\"ncx\">\n")
                append(spineItems)
                append("  </spine>\n")
                append("</package>\n")
            }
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
                val xhtml = buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                    append("<!DOCTYPE html>\n")
                    append("<html xmlns=\"http://www.w3.org/1999/xhtml\">\n")
                    append("<head>\n")
                    append("  <meta charset=\"utf-8\"/>\n")
                    append("  <title>$safeChTitle - Pág. $pageNum</title>\n")
                    append("  <link rel=\"stylesheet\" type=\"text/css\" href=\"../style.css\"/>\n")
                    append("</head>\n")
                    append("<body>\n")
                    append("  <div class=\"page-wrap\">\n")
                    append("    <img src=\"../$imgHref\" alt=\"$safeChTitle - $pageNum\"/>\n")
                    append("  </div>\n")
                    append("</body>\n")
                    append("</html>\n")
                }
                writeTextEntry(zos, "OEBPS/$xhtmlHref", xhtml)

                manifestItems.append("""    <item id="img$pageNum" href="$imgHref" media-type="$mime"/>""").append('\n')
                manifestItems.append("""    <item id="page$pageNum" href="$xhtmlHref" media-type="application/xhtml+xml"/>""").append('\n')
                spineItems.append("""    <itemref idref="page$pageNum"/>""").append('\n')

                if (page.chapterIndex != lastChapterIndex) {
                    lastChapterIndex = page.chapterIndex
                    navCount++
                    navLinks.append("""      <li><a href="$xhtmlHref">$safeChTitle</a></li>""").append('\n')
                    ncxNavPoints.append(
                        "    <navPoint id=\"navPoint-$navCount\" playOrder=\"$navCount\">\n" +
                            "      <navLabel><text>$safeChTitle</text></navLabel>\n" +
                            "      <content src=\"$xhtmlHref\"/>\n" +
                            "    </navPoint>\n"
                    )
                }
            }

            val navXhtml = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<!DOCTYPE html>\n")
                append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">\n")
                append("<head><meta charset=\"utf-8\"/><title>${escapeXml(title)}</title></head>\n")
                append("<body>\n")
                append("  <nav epub:type=\"toc\" id=\"toc\">\n")
                append("    <h1>Capítulos</h1>\n")
                append("    <ol>\n")
                append(navLinks)
                append("    </ol>\n")
                append("  </nav>\n")
                append("</body>\n")
                append("</html>\n")
            }
            writeTextEntry(zos, "OEBPS/nav.xhtml", navXhtml)

            val ncx = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\">\n")
                append("  <head><meta name=\"dtb:uid\" content=\"${escapeXml(bookId)}\"/></head>\n")
                append("  <docTitle><text>${escapeXml(title)}</text></docTitle>\n")
                append("  <navMap>\n")
                append(ncxNavPoints)
                append("  </navMap>\n")
                append("</ncx>\n")
            }
            writeTextEntry(zos, "OEBPS/toc.ncx", ncx)

            val coverMetaTag = if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
                "    <meta name=\"cover\" content=\"cover-image\"/>\n"
            } else ""
            val progressionAttr = if (isRtl) """ page-progression-direction="rtl"""" else """ page-progression-direction="ltr""""

            val opf = buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"BookId\">\n")
                append("  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n")
                append("    <dc:identifier id=\"BookId\">${escapeXml(bookId)}</dc:identifier>\n")
                append("    <dc:title>${escapeXml(title)}</dc:title>\n")
                append("    <dc:creator>${escapeXml(author)}</dc:creator>\n")
                append("    <dc:language>es</dc:language>\n")
                append("    <dc:description>${escapeXml(description)}</dc:description>\n")
                append(coverMetaTag)
                append("  </metadata>\n")
                append("  <manifest>\n")
                append(manifestItems)
                append("  </manifest>\n")
                append("  <spine toc=\"ncx\"$progressionAttr>\n")
                append(spineItems)
                append("  </spine>\n")
                append("</package>\n")
            }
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

    private fun containerXml(): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">\n")
        append("  <rootfiles>\n")
        append("    <rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/>\n")
        append("  </rootfiles>\n")
        append("</container>\n")
    }

    private fun defaultNovelCss(): String = """
        body { font-family: Georgia, serif; line-height: 1.65; padding: 1em; margin: 0; }
        h1.chapter-title { font-size: 1.45em; margin-bottom: 1em; border-bottom: 1px solid rgba(128,128,128,0.25); padding-bottom: 0.4em; }
        p { margin: 0.7em 0; text-align: left; }
        blockquote { margin: 1em 1.2em; padding-left: 0.8em; border-left: 3px solid rgba(139,92,246,0.55); opacity: 0.9; }
        .epub-img { margin: 1.1em auto; text-align: center; page-break-inside: avoid; }
        img { max-width: 100%; height: auto; display: block; margin: 0.9em auto; border-radius: 8px; }
    """.trimIndent()

    private fun sanitizeHtmlForXhtml(rawHtml: String): String {
        val cleaned = rawHtml
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace("<br>", "<br/>")
            .replace("<br >", "<br/>")
            .replace("<hr>", "<hr/>")
            .replace("&nbsp;", "&#160;")
            .replace(Regex("""<img\b([^>]*?)(?<!/)>""", RegexOption.IGNORE_CASE)) { m ->
                "<img${m.groupValues[1]}/>"
            }
        if (!cleaned.contains("<p", ignoreCase = true) && !cleaned.contains("<div", ignoreCase = true) && !cleaned.contains("<img", ignoreCase = true)) {
            return cleaned.split(Regex("\\n\\s*\\n+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n") { "<p>${escapeXml(it)}</p>" }
        }
        return cleaned
    }

    private suspend fun embedRemoteAndDataImagesForChapters(
        chapters: List<ExtractedNovelChapter>,
        referer: String,
        cookies: String,
        userAgent: String,
        outImages: MutableMap<String, ByteArray>
    ): List<ExtractedNovelChapter> = coroutineScope {
        val imgRegex = Regex("""<img\b([^>]*)\bsrc=["']([^"']+)["']([^>]*)>""", RegexOption.IGNORE_CASE)
        val urlMap = linkedMapOf<String, Pair<String, ByteArray>>()
        val sem = Semaphore(6)
        val pendingUrls = linkedSetOf<String>()

        chapters.forEach { ch ->
            imgRegex.findAll(ch.htmlBody).forEach { m ->
                val src = m.groupValues[2].trim()
                if (src.startsWith("http://", true) || src.startsWith("https://", true) || src.startsWith("data:image/", true)) {
                    pendingUrls.add(src)
                }
            }
        }
        if (pendingUrls.isEmpty()) return@coroutineScope chapters

        val downloadedList = pendingUrls.take(180).mapIndexed { idx, rawSrc ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val res = downloadNovelImageBytes(rawSrc, referer, cookies, userAgent)
                    if (res != null && res.first.size > 128) {
                        val ext = res.second
                        val href = String.format(java.util.Locale.US, "images/novel_%04d.%s", idx + 1, ext)
                        rawSrc to (href to res.first)
                    } else null
                }
            }
        }.awaitAll().filterNotNull()

        downloadedList.forEach { (src, pair) ->
            urlMap[src] = pair
            outImages[pair.first] = pair.second
        }

        chapters.map { ch ->
            val replaced = imgRegex.replace(ch.htmlBody) { m ->
                val rawSrc = m.groupValues[2].trim()
                val mapped = urlMap[rawSrc]
                if (mapped != null) {
                    "<img src=\"${escapeXml(mapped.first)}\" alt=\"\"/>"
                } else {
                    ""
                }
            }
            ch.copy(htmlBody = replaced)
        }
    }

    internal fun downloadNovelImageBytes(
        rawUrl: String,
        referer: String,
        cookies: String,
        userAgent: String
    ): Pair<ByteArray, String>? {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("data:image/", ignoreCase = true)) {
            val comma = trimmed.indexOf(',')
            if (comma <= 0) return null
            val header = trimmed.substring(0, comma).lowercase()
            val b64 = trimmed.substring(comma + 1)
            val bytes = runCatching { android.util.Base64.decode(b64, android.util.Base64.DEFAULT) }.getOrNull() ?: return null
            val ext = when {
                header.contains("png") -> "png"
                header.contains("webp") -> "webp"
                header.contains("gif") -> "gif"
                else -> "jpg"
            }
            return if (bytes.size > 64) bytes to ext else null
        }

        return runCatching {
            var cur = trimmed
            repeat(4) {
                val urlObj = URL(cur)
                val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 8_000
                    readTimeout = 14_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.8,*/*;q=0.5")
                    if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                    if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return@runCatching null
                        cur = URL(urlObj, loc).toString()
                        return@repeat
                    }
                    if (code !in 200..299) return@runCatching null
                    val cType = conn.contentType.orEmpty().lowercase()
                    val bytes = conn.inputStream.use { it.readBytes() }
                    if (bytes.size < 128 || cType.contains("text/html")) return@runCatching null
                    val ext = when {
                        cType.contains("png") || cur.contains(".png", true) -> "png"
                        cType.contains("webp") || cur.contains(".webp", true) -> "webp"
                        cType.contains("gif") || cur.contains(".gif", true) -> "gif"
                        cType.contains("avif") || cur.contains(".avif", true) -> "avif"
                        else -> "jpg"
                    }
                    return@runCatching bytes to ext
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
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
