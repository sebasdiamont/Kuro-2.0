package com.example.data.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.text.HtmlCompat
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.AppSettings
import com.example.data.model.BackupCounts
import com.example.data.model.BackupFileEntry
import com.example.data.model.BackupManifest
import com.example.data.model.BackupPayload
import com.example.data.model.BackupScope
import com.example.data.model.Bookmark
import com.example.data.model.Collection
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.web.EpubBuilder
import com.example.data.web.MangaEpubPageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class PortableChapterMeta(
    val chapterNumber: Int,
    val title: String,
    val startPage: Int,
    val endPage: Int
)

@Serializable
data class PortableItemMeta(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val format: String,
    val readingDirection: String,
    val chapters: List<PortableChapterMeta>
)

private val IMAGE_EXTS = setOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp")

object BackupExportManager {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())

    private fun sanitizeFileName(raw: String, fallback: String = "kuro_item"): String {
        return raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .take(64)
            .ifBlank { fallback }
    }

    private val precompressedZipExts = hashSetOf(
        "jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "heif", "jxl"
    )

    private fun putStoredOrDeflatedBytes(zos: ZipOutputStream, entryPath: String, bytes: ByteArray) {
        val entry = ZipEntry(entryPath)
        val ext = entryPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext in precompressedZipExts && bytes.isNotEmpty()) {
            entry.method = ZipEntry.STORED
            entry.size = bytes.size.toLong()
            entry.compressedSize = bytes.size.toLong()
            entry.crc = CRC32().apply { update(bytes) }.value
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun putFileLossless(zos: ZipOutputStream, entryPath: String, file: File) {
        val ext = entryPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val entry = ZipEntry(entryPath)
        val buf = ByteArray(128 * 1024)
        if (ext in precompressedZipExts && file.length() > 0L) {
            val crc = CRC32()
            file.inputStream().use { inp ->
                var n = inp.read(buf)
                while (n >= 0) {
                    if (n > 0) crc.update(buf, 0, n)
                    n = inp.read(buf)
                }
            }
            entry.method = ZipEntry.STORED
            entry.size = file.length()
            entry.compressedSize = file.length()
            entry.crc = crc.value
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        file.inputStream().use { inp ->
            var n = inp.read(buf)
            while (n >= 0) {
                if (n > 0) zos.write(buf, 0, n)
                n = inp.read(buf)
            }
        }
        zos.closeEntry()
    }

    suspend fun exportKuroBackupToUri(
        context: Context,
        destUri: Uri,
        selectedMangas: List<MangaItem>,
        allSeries: List<Series>,
        allCollections: List<Collection>,
        allBookmarks: List<Bookmark>,
        settings: AppSettings,
        onProgress: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (selectedMangas.isEmpty()) throw IllegalArgumentException("Selecciona al menos un título para exportar.")

        val selectedIds = selectedMangas.map { it.id }.toSet()
        val seriesIds = selectedMangas.mapNotNull { it.seriesId }.toSet()
        val colIds = selectedMangas.flatMap { it.collections }.toSet()

        val filteredSeries = allSeries.filter { it.id in seriesIds || it.tomeIds.any { tid -> tid in selectedIds } }
        val filteredCols = allCollections.filter { it.id in colIds }
        val filteredBookmarks = allBookmarks.filter { it.mangaId in selectedIds }
        val fileEntries = mutableListOf<BackupFileEntry>()

        context.contentResolver.openOutputStream(destUri)?.use { rawOut ->
            ZipOutputStream(BufferedOutputStream(rawOut, 2 * 1024 * 1024)).use { zos ->
                zos.setLevel(Deflater.BEST_COMPRESSION)
                selectedMangas.forEachIndexed { idx, manga ->
                    onProgress("Respaldando (${idx + 1}/${selectedMangas.size}): ${manga.title}")

                    // Cover bytes (stored losslessly without wasting CPU/bytes re-deflating images)
                    val coverFile = manga.coverPath.takeIf { it.isNotBlank() }?.let { File(it) }
                    if (coverFile != null && coverFile.exists() && coverFile.isFile) {
                        val coverExt = coverFile.extension.lowercase(Locale.ROOT).ifBlank { "jpg" }
                        putFileLossless(zos, "covers/${manga.id}_cover.$coverExt", coverFile)
                    }

                    // Internal or referenced media lossless copy
                    when (manga.format) {
                        SupportedFormat.FOLDER -> {
                            val dir = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
                            if (dir != null) {
                                val files = FileParserService.collectOrderedFolderImages(dir)
                                files.forEach { f ->
                                    val rel = runCatching { f.relativeTo(dir).invariantSeparatorsPath }.getOrDefault(f.name)
                                    putFileLossless(zos, "manga_folders/${manga.id}/$rel", f)
                                }
                                fileEntries.add(BackupFileEntry(manga.id, "folder:${manga.id}", files.sumOf { it.length() }))
                            } else if (!manga.fileUri.isNullOrBlank()) {
                                val tree = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(manga.fileUri)) }.getOrNull()
                                val docs = tree?.listFiles()?.filter { f ->
                                    f.isFile && f.name?.let { n -> IMAGE_EXTS.any { n.lowercase().endsWith(it) } } == true
                                }?.sortedWith { a, b -> FileParserService.naturalCompare(a.name.orEmpty(), b.name.orEmpty()) }.orEmpty()
                                docs.forEachIndexed { fIdx, doc ->
                                    val ext = doc.name?.substringAfterLast('.', "jpg") ?: "jpg"
                                    val entryName = String.format("%04d.%s", fIdx + 1, ext)
                                    context.contentResolver.openInputStream(doc.uri)?.use { input ->
                                        zos.putNextEntry(ZipEntry("manga_folders/${manga.id}/$entryName"))
                                        input.copyTo(zos)
                                        zos.closeEntry()
                                    }
                                }
                                if (docs.isNotEmpty()) {
                                    fileEntries.add(BackupFileEntry(manga.id, "folder:${manga.id}", docs.sumOf { it.length() }))
                                }
                            }
                        }

                        else -> {
                            val safeName = "${manga.id}_${manga.originalFilename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                            val internal = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
                            if (internal != null) {
                                putFileLossless(zos, "manga_files/$safeName", internal)
                                fileEntries.add(BackupFileEntry(manga.id, safeName, internal.length()))
                            } else if (!manga.fileUri.isNullOrBlank()) {
                                runCatching {
                                    context.contentResolver.openInputStream(Uri.parse(manga.fileUri))?.use { input ->
                                        zos.putNextEntry(ZipEntry("manga_files/$safeName"))
                                        val copied = input.copyTo(zos)
                                        zos.closeEntry()
                                        fileEntries.add(BackupFileEntry(manga.id, safeName, copied))
                                    }
                                }
                            }
                        }
                    }
                }

                val payload = BackupPayload(
                    manifest = BackupManifest(
                        version = 3,
                        schemaVersion = "3.0.0",
                        appName = "Kuro Library",
                        exportedAt = nowIso(),
                        scope = BackupScope.FULL_WITH_FILES,
                        counts = BackupCounts(
                            mangas = selectedMangas.size,
                            series = filteredSeries.size,
                            collections = filteredCols.size,
                            bookmarks = filteredBookmarks.size,
                            filesIncluded = fileEntries.size
                        ),
                        fileList = fileEntries
                    ),
                    settings = settings,
                    series = filteredSeries,
                    collections = filteredCols,
                    bookmarks = filteredBookmarks,
                    mangas = selectedMangas
                )

                onProgress("Guardando manifiesto .kurobackup...")
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(compactJson.encodeToString(payload).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        } ?: throw IllegalStateException("No se pudo escribir el archivo .kurobackup.")
    }

    suspend fun exportPortableZipToUri(
        context: Context,
        destUri: Uri,
        selectedMangas: List<MangaItem>,
        onProgress: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (selectedMangas.isEmpty()) throw IllegalArgumentException("Selecciona al menos un título para exportar.")

        context.contentResolver.openOutputStream(destUri)?.use { rawOut ->
            ZipOutputStream(BufferedOutputStream(rawOut, 2 * 1024 * 1024)).use { zos ->
                zos.setLevel(Deflater.BEST_SPEED)
                selectedMangas.forEachIndexed { idx, manga ->
                    onProgress("Exportando ZIP (${idx + 1}/${selectedMangas.size}): ${manga.title}")
                    val rootDir = sanitizeFileName(manga.title, "Kuro_${idx + 1}")
                    writePortableItemIntoZip(context, zos, rootDir, manga)
                }
            }
        } ?: throw IllegalStateException("No se pudo crear el archivo ZIP.")
    }

    private suspend fun writePortableItemIntoZip(
        context: Context,
        zos: ZipOutputStream,
        rootDir: String,
        manga: MangaItem
    ) {
        val sortedChapters = manga.chapters.sortedBy { it.chapterNumber }
        val meta = PortableItemMeta(
            id = manga.id,
            title = manga.title,
            author = manga.author,
            description = manga.description,
            format = manga.format.ext,
            readingDirection = manga.readingDirection.name,
            chapters = sortedChapters.mapIndexed { idx, ch ->
                val sp = if (ch.endPage > 0 || ch.startPage > 1) ch.startPage else ch.currentPage.coerceAtLeast(1)
                val ep = if (ch.endPage >= sp) ch.endPage else (sp + ch.pageCount.coerceAtLeast(1) - 1)
                PortableChapterMeta(ch.chapterNumber, ch.title.ifBlank { "Capítulo ${idx + 1}" }, sp, ep)
            }
        )
        zos.putNextEntry(ZipEntry("$rootDir/metadata.json"))
        zos.write(json.encodeToString(meta).toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        when (manga.format) {
            SupportedFormat.EPUB -> {
                val epubSession = runCatching { FileParserService.openEpubSession(context, manga, isolatedTemp = true) }.getOrNull()
                if (epubSession != null) {
                    try {
                        epubSession.chapters.forEachIndexed { chIdx, ch ->
                            val chFile = File(ch.filePath)
                            if (chFile.exists()) {
                                val rawHtml = chFile.readText()
                                val plainText = HtmlCompat.fromHtml(rawHtml, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
                                val safeChName = sanitizeFileName(ch.title, "Capítulo_${chIdx + 1}")
                                val prefix = String.format("%03d - %s", chIdx + 1, safeChName)
                                zos.putNextEntry(ZipEntry("$rootDir/$prefix.txt"))
                                zos.write("${ch.title}\n\n$plainText".toByteArray(Charsets.UTF_8))
                                zos.closeEntry()

                                zos.putNextEntry(ZipEntry("$rootDir/html/${String.format("ch_%03d.xhtml", chIdx + 1)}"))
                                zos.write(rawHtml.toByteArray(Charsets.UTF_8))
                                zos.closeEntry()
                            }
                        }
                    } finally {
                        runCatching { epubSession.extractDir.deleteRecursively() }
                    }
                } else {
                    copyRawFileIntoZip(context, zos, "$rootDir/${sanitizeFileName(manga.originalFilename, "libro.epub")}", manga)
                }
            }

            SupportedFormat.PDF -> {
                val outName = sanitizeFileName(manga.originalFilename, "${rootDir}.pdf").let {
                    if (it.lowercase().endsWith(".pdf")) it else "$it.pdf"
                }
                copyRawFileIntoZip(context, zos, "$rootDir/$outName", manga)
            }

            SupportedFormat.CBZ, SupportedFormat.ZIP, SupportedFormat.FOLDER, SupportedFormat.IMAGE -> {
                val rawPages = collectRawImagePages(context, manga)
                rawPages.forEach { page ->
                    val folderName = sanitizeFileName(page.chapterFolderLabel, "Capítulo 1")
                    val entryPath = "$rootDir/$folderName/${String.format("%04d.%s", page.pageInChapter, page.ext)}"
                    page.readBytes()?.let { bytes ->
                        putStoredOrDeflatedBytes(zos, entryPath, bytes)
                    }
                }
            }

            else -> {
                copyRawFileIntoZip(context, zos, "$rootDir/${sanitizeFileName(manga.originalFilename)}", manga)
            }
        }
    }

    private fun copyRawFileIntoZip(context: Context, zos: ZipOutputStream, entryPath: String, manga: MangaItem) {
        val internal = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
        if (internal != null) {
            zos.putNextEntry(ZipEntry(entryPath))
            internal.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()
        } else if (!manga.fileUri.isNullOrBlank()) {
            context.contentResolver.openInputStream(Uri.parse(manga.fileUri))?.use { input ->
                zos.putNextEntry(ZipEntry(entryPath))
                input.copyTo(zos)
                zos.closeEntry()
            }
        }
    }

    suspend fun exportSinglePdfToUri(
        context: Context,
        destUri: Uri,
        manga: MangaItem,
        onProgress: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            writeMangaAsPdfToStream(context, manga, out, onProgress)
        } ?: throw IllegalStateException("No se pudo escribir el archivo PDF.")
    }

    suspend fun exportSingleEpubToUri(
        context: Context,
        destUri: Uri,
        manga: MangaItem,
        onProgress: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            writeMangaAsEpubToStream(context, manga, out, onProgress)
        } ?: throw IllegalStateException("No se pudo escribir el archivo EPUB.")
    }

    suspend fun exportMultipleToTreeUri(
        context: Context,
        treeUri: Uri,
        selectedMangas: List<MangaItem>,
        format: com.example.data.model.BackupExportFormat,
        onProgress: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val parentDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("No se pudo acceder a la carpeta seleccionada.")

        var exported = 0
        selectedMangas.forEachIndexed { idx, manga ->
            onProgress("Exportando ${format.ext.uppercase()} (${idx + 1}/${selectedMangas.size}): ${manga.title}")
            val baseName = sanitizeFileName(manga.title, "Kuro_${idx + 1}")
            val targetName = "$baseName.${format.ext}"
            val mime = when (format) {
                com.example.data.model.BackupExportFormat.PDF -> "application/pdf"
                com.example.data.model.BackupExportFormat.EPUB -> "application/epub+zip"
                com.example.data.model.BackupExportFormat.ZIP -> "application/zip"
                com.example.data.model.BackupExportFormat.KUROBACKUP -> "application/octet-stream"
            }
            parentDoc.findFile(targetName)?.delete()
            val outDoc = parentDoc.createFile(mime, targetName)
                ?: throw IllegalStateException("No se pudo crear $targetName en la carpeta seleccionada.")
            context.contentResolver.openOutputStream(outDoc.uri)?.use { out ->
                when (format) {
                    com.example.data.model.BackupExportFormat.PDF -> writeMangaAsPdfToStream(context, manga, out) {}
                    com.example.data.model.BackupExportFormat.EPUB -> writeMangaAsEpubToStream(context, manga, out) {}
                    com.example.data.model.BackupExportFormat.ZIP -> {
                        ZipOutputStream(out).use { zos -> writePortableItemIntoZip(context, zos, baseName, manga) }
                    }
                    com.example.data.model.BackupExportFormat.KUROBACKUP -> Unit
                }
            }
            exported++
        }
        exported
    }

    private suspend fun writeMangaAsPdfToStream(
        context: Context,
        manga: MangaItem,
        output: OutputStream,
        onProgress: (String) -> Unit
    ) {
        when (manga.format) {
            SupportedFormat.PDF -> {
                onProgress("Copiando PDF original...")
                val internal = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() }
                if (internal != null) {
                    internal.inputStream().use { it.copyTo(output) }
                } else if (!manga.fileUri.isNullOrBlank()) {
                    context.contentResolver.openInputStream(Uri.parse(manga.fileUri))?.use { it.copyTo(output) }
                        ?: throw IllegalStateException("No se pudo leer el PDF original.")
                } else {
                    throw IllegalStateException("El PDF de \"${manga.title}\" no está accesible.")
                }
            }

            SupportedFormat.EPUB -> {
                onProgress("Paginando libro EPUB a PDF...")
                val epubSession = FileParserService.openEpubSession(context, manga, isolatedTemp = true)
                val pdf = PdfDocument()
                try {
                    val pageW = 595
                    val pageH = 842
                    val marginX = 48f
                    val marginTop = 54f
                    val marginBottom = 52f
                    val contentW = (pageW - marginX * 2).toInt()
                    var pageNum = 1

                    // Cover / Title Page
                    run {
                        val pInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create()
                        val page = pdf.startPage(pInfo)
                        val c = page.canvas
                        c.drawColor(Color.WHITE)

                        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(20, 20, 28)
                            textSize = 26f
                            isFakeBoldText = true
                        }
                        val titleLayout = StaticLayout.Builder.obtain(manga.title, 0, manga.title.length, titlePaint, contentW)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER)
                            .build()
                        c.save()
                        c.translate(marginX, 180f)
                        titleLayout.draw(c)
                        c.restore()

                        val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(90, 90, 110)
                            textSize = 15f
                        }
                        val authorLayout = StaticLayout.Builder.obtain(manga.author, 0, manga.author.length, authorPaint, contentW)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER)
                            .build()
                        c.save()
                        c.translate(marginX, 180f + titleLayout.height + 24f)
                        authorLayout.draw(c)
                        c.restore()
                        pdf.finishPage(page)
                    }

                    val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(30, 25, 50)
                        textSize = 18f
                        isFakeBoldText = true
                    }
                    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(32, 32, 36)
                        textSize = 11.5f
                    }
                    val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.GRAY
                        textSize = 9f
                    }

                    epubSession.chapters.forEachIndexed { chIdx, ch ->
                        onProgress("Generando PDF: ${ch.title} (${chIdx + 1}/${epubSession.chapters.size})")
                        val chFile = File(ch.filePath)
                        if (!chFile.exists()) return@forEachIndexed
                        val plain = HtmlCompat.fromHtml(chFile.readText(), HtmlCompat.FROM_HTML_MODE_LEGACY)
                            .toString()
                            .replace(Regex("\n{3,}"), "\n\n")
                            .trim()
                        if (plain.isEmpty()) return@forEachIndexed

                        var curPage = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
                        var canvas = curPage.canvas
                        canvas.drawColor(Color.WHITE)
                        var cursorY = marginTop

                        val hLayout = StaticLayout.Builder.obtain(ch.title, 0, ch.title.length, headingPaint, contentW).build()
                        canvas.save()
                        canvas.translate(marginX, cursorY)
                        hLayout.draw(canvas)
                        canvas.restore()
                        cursorY += hLayout.height + 16f

                        val paragraphs = plain.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
                        for (para in paragraphs) {
                            val pLayout = StaticLayout.Builder.obtain(para, 0, para.length, bodyPaint, contentW)
                                .setLineSpacing(2f, 1.25f)
                                .build()
                            if (cursorY + pLayout.height > pageH - marginBottom) {
                                canvas.drawText("${pageNum - 1}", pageW / 2f, pageH - 22f, footerPaint)
                                pdf.finishPage(curPage)
                                curPage = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
                                canvas = curPage.canvas
                                canvas.drawColor(Color.WHITE)
                                cursorY = marginTop
                            }
                            canvas.save()
                            canvas.translate(marginX, cursorY)
                            pLayout.draw(canvas)
                            canvas.restore()
                            cursorY += pLayout.height + 9f
                        }
                        canvas.drawText("${pageNum - 1}", pageW / 2f, pageH - 22f, footerPaint)
                        pdf.finishPage(curPage)
                    }
                    pdf.writeTo(output)
                } finally {
                    pdf.close()
                    runCatching { epubSession.extractDir.deleteRecursively() }
                }
            }

            else -> {
                val pages = collectRawImagePages(context, manga)
                if (pages.isEmpty()) throw IllegalStateException("No se encontraron imágenes para exportar.")
                val pdf = PdfDocument()
                try {
                    pages.forEachIndexed { idx, p ->
                        onProgress("Renderizando PDF (${idx + 1}/${pages.size})")
                        val bytes = p.readBytes() ?: return@forEachIndexed
                        val bmp = decodeHighQualityBitmap(bytes) ?: return@forEachIndexed
                        try {
                            val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, idx + 1).create()
                            val pdfPage = pdf.startPage(pageInfo)
                            pdfPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                            pdf.finishPage(pdfPage)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    pdf.writeTo(output)
                } finally {
                    pdf.close()
                }
            }
        }
    }

    private suspend fun writeMangaAsEpubToStream(
        context: Context,
        manga: MangaItem,
        output: OutputStream,
        onProgress: (String) -> Unit
    ) {
        when (manga.format) {
            SupportedFormat.EPUB -> {
                onProgress("Exportando EPUB original...")
                val internal = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() }
                if (internal != null) {
                    internal.inputStream().use { it.copyTo(output) }
                } else if (!manga.fileUri.isNullOrBlank()) {
                    context.contentResolver.openInputStream(Uri.parse(manga.fileUri))?.use { it.copyTo(output) }
                        ?: throw IllegalStateException("No se pudo leer el EPUB original.")
                } else {
                    throw IllegalStateException("El archivo EPUB no está accesible.")
                }
            }

            SupportedFormat.PDF -> {
                val tempCache = File(context.cacheDir, "epub_exp_${manga.id}.pdf")
                try {
                    val srcFile = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() } ?: run {
                        val uri = manga.fileUri?.let { Uri.parse(it) } ?: throw IllegalStateException("PDF no disponible.")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tempCache).use { fos -> input.copyTo(fos) }
                        }
                        tempCache
                    }
                    ParcelFileDescriptor.open(srcFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val pageSources = (0 until renderer.pageCount).map { idx ->
                                MangaEpubPageSource(
                                    chapterTitle = manga.title,
                                    chapterIndex = 0,
                                    fileExt = "jpg",
                                    openBytes = {
                                        renderer.openPage(idx).use { page ->
                                            val w = (page.width * 1.5f).toInt().coerceIn(800, 1600)
                                            val h = ((w.toFloat() / page.width) * page.height).toInt().coerceAtLeast(1)
                                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                            bmp.eraseColor(Color.WHITE)
                                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            val baos = ByteArrayOutputStream()
                                            bmp.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                                            bmp.recycle()
                                            baos.toByteArray()
                                        }
                                    }
                                )
                            }
                            EpubBuilder.writeMangaEpubToStream(
                                output = output,
                                bookId = manga.id,
                                title = manga.title,
                                author = manga.author,
                                description = manga.description,
                                isRtl = manga.readingDirection == ReadingDirection.RTL,
                                coverJpegBytes = readCoverBytes(manga),
                                pages = pageSources,
                                onProgress = { done, total -> onProgress("Empaquetando EPUB ($done/$total)") }
                            )
                        }
                    }
                } finally {
                    runCatching { tempCache.delete() }
                }
            }

            else -> {
                val pages = collectRawImagePages(context, manga)
                if (pages.isEmpty()) throw IllegalStateException("No se encontraron imágenes para exportar.")
                val epubPages = pages.map { p ->
                    MangaEpubPageSource(
                        chapterTitle = p.chapterFolderLabel,
                        chapterIndex = p.chapterIndex,
                        fileExt = p.ext,
                        openBytes = { p.readBytes() }
                    )
                }
                EpubBuilder.writeMangaEpubToStream(
                    output = output,
                    bookId = manga.id,
                    title = manga.title,
                    author = manga.author,
                    description = manga.description,
                    isRtl = manga.readingDirection == ReadingDirection.RTL,
                    coverJpegBytes = readCoverBytes(manga),
                    pages = epubPages,
                    onProgress = { done, total -> onProgress("Construyendo EPUB ($done/$total)") }
                )
            }
        }
    }

    private fun readCoverBytes(manga: MangaItem): ByteArray? {
        val f = manga.coverPath.takeIf { it.isNotBlank() }?.let { File(it) }
        return if (f != null && f.exists() && f.isFile) runCatching { f.readBytes() }.getOrNull() else null
    }

    private fun decodeHighQualityBitmap(bytes: ByteArray): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > 4096 || opts.outHeight / sample > 4096) {
            sample *= 2
        }
        return try {
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } catch (_: OutOfMemoryError) {
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = (sample * 2).coerceAtLeast(2) }
            )
        }
    }

    private data class RawImagePage(
        val chapterIndex: Int,
        val chapterFolderLabel: String,
        val pageInChapter: Int,
        val ext: String,
        val readBytes: () -> ByteArray?
    )

    private fun resolveChapterForGlobalPage(
        sortedChapters: List<MangaChapter>,
        globalPage: Int
    ): Pair<Int, String> {
        if (sortedChapters.isEmpty()) return 0 to "Capítulo 1"
        sortedChapters.forEachIndexed { idx, ch ->
            val sp = if (ch.endPage > 0 || ch.startPage > 1) ch.startPage else ch.currentPage.coerceAtLeast(1)
            val ep = if (ch.endPage >= sp) ch.endPage else {
                val next = sortedChapters.getOrNull(idx + 1)
                val nextSp = next?.let { if (it.endPage > 0 || it.startPage > 1) it.startPage else it.currentPage }
                if (nextSp != null && nextSp > sp) nextSp - 1 else sp + ch.pageCount.coerceAtLeast(1) - 1
            }
            if (globalPage in sp..ep) {
                val label = "Capítulo ${ch.chapterNumber}" +
                    if (ch.title.isNotBlank() && !ch.title.equals("Capítulo ${ch.chapterNumber}", true)) " - ${ch.title}" else ""
                return idx to label
            }
        }
        val lastIdx = sortedChapters.lastIndex
        val last = sortedChapters[lastIdx]
        return lastIdx to "Capítulo ${last.chapterNumber}"
    }

    private suspend fun collectRawImagePages(context: Context, manga: MangaItem): List<RawImagePage> = withContext(Dispatchers.IO) {
        val sortedChapters = manga.chapters.sortedBy { it.chapterNumber }
        val pages = mutableListOf<RawImagePage>()
        val perChapterCount = mutableMapOf<Int, Int>()

        fun addPage(globalPage: Int, ext: String, reader: () -> ByteArray?) {
            val (chIdx, chLabel) = resolveChapterForGlobalPage(sortedChapters, globalPage)
            val nextInCh = (perChapterCount[chIdx] ?: 0) + 1
            perChapterCount[chIdx] = nextInCh
            pages.add(RawImagePage(chIdx, chLabel, nextInCh, ext.lowercase().ifBlank { "jpg" }, reader))
        }

        when (manga.format) {
            SupportedFormat.FOLDER -> {
                val dir = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
                if (dir != null) {
                    val files = FileParserService.collectOrderedFolderImages(dir)
                    files.forEachIndexed { idx, f ->
                        addPage(idx + 1, f.extension) { runCatching { f.readBytes() }.getOrNull() }
                    }
                } else if (!manga.fileUri.isNullOrBlank()) {
                    val tree = DocumentFile.fromTreeUri(context, Uri.parse(manga.fileUri))
                    val docs = tree?.listFiles()?.filter { f ->
                        f.isFile && f.name?.let { n -> IMAGE_EXTS.any { n.lowercase().endsWith(it) } } == true
                    }?.sortedWith { a, b -> FileParserService.naturalCompare(a.name.orEmpty(), b.name.orEmpty()) }.orEmpty()
                    docs.forEachIndexed { idx, doc ->
                        val ext = doc.name?.substringAfterLast('.', "jpg") ?: "jpg"
                        addPage(idx + 1, ext) {
                            runCatching { context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() } }.getOrNull()
                        }
                    }
                }
            }

            SupportedFormat.IMAGE -> {
                val f = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() }
                if (f != null) {
                    addPage(1, f.extension) { runCatching { f.readBytes() }.getOrNull() }
                } else if (!manga.fileUri.isNullOrBlank()) {
                    addPage(1, "jpg") {
                        runCatching { context.contentResolver.openInputStream(Uri.parse(manga.fileUri))?.use { it.readBytes() } }.getOrNull()
                    }
                }
            }

            SupportedFormat.CBZ, SupportedFormat.ZIP -> {
                val tempCache = File(context.cacheDir, "zip_exp_${manga.id}_${System.currentTimeMillis()}.tmp")
                try {
                    val srcFile = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
                        ?: run {
                            val uri = manga.fileUri?.let { Uri.parse(it) } ?: return@withContext emptyList()
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(tempCache).use { fos -> input.copyTo(fos) }
                            }
                            tempCache
                        }
                    val entries = ZipFile(srcFile).use { zf ->
                        zf.entries().asSequence()
                            .filter { !it.isDirectory }
                            .map { it.name }
                            .filter { path ->
                                val base = path.substringAfterLast('/')
                                !path.contains("__MACOSX") && !base.startsWith(".") &&
                                    IMAGE_EXTS.any { path.lowercase().endsWith(it) }
                            }
                            .sortedWith(FileParserService::naturalCompare)
                            .toList()
                    }

                    entries.forEachIndexed { idx, entryName ->
                        val ext = entryName.substringAfterLast('.', "jpg")
                        addPage(idx + 1, ext) {
                            ZipFile(srcFile).use { zf ->
                                zf.getEntry(entryName)?.let { entry ->
                                    zf.getInputStream(entry).use { it.readBytes() }
                                }
                            }
                        }
                    }
                } finally {
                    runCatching { tempCache.delete() }
                }
            }

            else -> Unit
        }
        pages
    }

    /**
     * Imports a portable chapter-organized ZIP (exported by Kuro ZIP or standard chapter folders)
     * when no Kuro manifest.json is present. Reconstructs MangaItems and MangaChapters cleanly.
     */
    suspend fun inspectPortableZipStructure(
        context: Context,
        uri: Uri,
        displayName: String
    ): List<MangaItem> = withContext(Dispatchers.IO) {
        val tempZip = File(context.cacheDir, "inspect_portable_${System.currentTimeMillis()}.zip")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempZip).use { fos -> input.copyTo(fos) }
            } ?: throw IllegalArgumentException("No se pudo leer el archivo ZIP.")

            ZipFile(tempZip).use { zf ->
                val allEntries = zf.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList()
                val imageEntries = allEntries.filter { path ->
                    val base = path.substringAfterLast('/')
                    !path.contains("__MACOSX") && !base.startsWith(".") &&
                        IMAGE_EXTS.any { path.lowercase().endsWith(it) }
                }.sortedWith(FileParserService::naturalCompare)

                if (imageEntries.isEmpty()) {
                    throw IllegalArgumentException("El archivo ZIP no contiene respaldo de Kuro Library ni imágenes compatibles.")
                }

                // Group by top-level folder if multiple books exist, else treat as 1 manga with chapter subfolders
                val topSegments = imageEntries.mapNotNull { p ->
                    val parts = p.split('/').filter { it.isNotBlank() }
                    if (parts.size >= 3) parts.first() else null
                }.distinct()

                val groups: Map<String, List<String>> = if (topSegments.size >= 2) {
                    imageEntries.groupBy { it.split('/').firstOrNull()?.takeIf { s -> s.isNotBlank() } ?: displayName.substringBeforeLast('.') }
                } else {
                    val titleFromMeta = allEntries.firstOrNull { it.endsWith("metadata.json") }?.let { metaPath ->
                        runCatching {
                            val txt = zf.getInputStream(zf.getEntry(metaPath)).use { it.readBytes().toString(Charsets.UTF_8) }
                            json.decodeFromString<PortableItemMeta>(txt)
                        }.getOrNull()
                    }
                    val title = titleFromMeta?.title ?: (topSegments.firstOrNull() ?: displayName.substringBeforeLast('.'))
                    mapOf(title to imageEntries)
                }

                val builtItems = mutableListOf<MangaItem>()
                groups.entries.forEachIndexed { idx, (rawTitle, paths) ->
                    val id = "manga_${System.currentTimeMillis()}_zip${idx}_${UUID.randomUUID().toString().take(4)}"
                    val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
                    val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
                    val safeBase = sanitizeFileName(rawTitle, "imported_$idx")
                    val outCbz = File(filesDir, "${id}_${safeBase}.cbz")
                    val outCover = File(coversDir, "${id}_cover.jpg")

                    val byChapter = paths.groupBy { p ->
                        val segs = p.split('/').filter { it.isNotBlank() }
                        when {
                            segs.size >= 3 -> segs[segs.size - 2]
                            segs.size == 2 -> segs[0]
                            else -> "Capítulo 1"
                        }
                    }

                    val chapterList = mutableListOf<MangaChapter>()
                    var globalPage = 0
                    var firstImgBytes: ByteArray? = null

                    ZipOutputStream(BufferedOutputStream(FileOutputStream(outCbz), 2 * 1024 * 1024)).use { outZos ->
                        outZos.setLevel(Deflater.BEST_SPEED)
                        byChapter.entries.forEachIndexed { chIdx, (chFolder, chPaths) ->
                            val sortedPaths = chPaths.sortedWith(FileParserService::naturalCompare)
                            val chStart = globalPage + 1
                            var chCount = 0
                            val folderKey = String.format("ch_%03d", chIdx + 1)

                            sortedPaths.forEach { entryName ->
                                val bytes = zf.getInputStream(zf.getEntry(entryName)).use { it.readBytes() }
                                if (firstImgBytes == null) firstImgBytes = bytes
                                globalPage++
                                chCount++
                                val ext = entryName.substringAfterLast('.', "jpg")
                                val targetEntry = if (byChapter.size > 1) {
                                    String.format("%s/%04d.%s", folderKey, chCount, ext)
                                } else {
                                    String.format("%04d.%s", chCount, ext)
                                }
                                putStoredOrDeflatedBytes(outZos, targetEntry, bytes)
                            }

                            if (chCount > 0) {
                                chapterList.add(
                                    MangaChapter(
                                        id = "${id}_ch${chIdx + 1}",
                                        mangaId = id,
                                        title = chFolder,
                                        chapterNumber = chIdx + 1,
                                        pageCount = chCount,
                                        currentPage = chStart,
                                        startPage = chStart,
                                        endPage = globalPage
                                    )
                                )
                            }
                        }
                    }

                    firstImgBytes?.let { bytes ->
                        runCatching {
                            ByteArrayInputStream(bytes).use { FileParserService.saveBitmapStreamAsJpeg(it, outCover) }
                        }
                    }

                    builtItems.add(
                        MangaItem(
                            id = id,
                            title = rawTitle,
                            originalFilename = "${safeBase}.cbz",
                            author = "Importado (ZIP)",
                            description = "Importado desde archivo ZIP ($globalPage págs. · ${chapterList.size} capítulo(s)).",
                            format = SupportedFormat.CBZ,
                            coverPath = if (outCover.exists()) outCover.absolutePath else "",
                            pageCount = globalPage,
                            currentPage = 1,
                            addedDate = System.currentTimeMillis(),
                            status = ReadingStatus.READING,
                            collections = listOf("manga"),
                            tags = listOf("ZIP", "Recuperado"),
                            readingDirection = ReadingDirection.RTL,
                            fileSize = outCbz.length(),
                            chapters = chapterList,
                            storageType = StorageType.INTERNAL,
                            isAvailable = true,
                            internalFilePath = outCbz.absolutePath
                        )
                    )
                }
                builtItems
            }
        } finally {
            runCatching { tempZip.delete() }
        }
    }
}
