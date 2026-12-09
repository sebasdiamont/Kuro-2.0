package com.example.data.web

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object WebMangaCreator {

    suspend fun createMangaFromWebImages(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        pageUrl: String,
        userAgent: String,
        cookies: String,
        images: List<ExtractedWebImage>,
        onProgress: (completed: Int, total: Int) -> Unit
    ): MangaItem {
        val singleChapter = com.example.data.model.StagedWebChapter(
            id = "ch1",
            chapterNumber = 1,
            title = "Capítulo 1",
            pageUrl = pageUrl,
            userAgent = userAgent,
            cookies = cookies,
            images = images
        )
        return createMultiChapterMangaFromWeb(
            context = context,
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            chapters = listOf(singleChapter),
            onProgress = onProgress
        )
    }

    suspend fun createMultiChapterMangaFromWeb(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<com.example.data.model.StagedWebChapter>,
        onProgress: (completed: Int, total: Int) -> Unit
    ): MangaItem = withContext(Dispatchers.IO) {
        val normalizedChapters = chapters.mapNotNull { ch ->
            val sel = ch.images.filter { it.selected }
            if (sel.isEmpty()) null else ch.copy(images = sel)
        }
        if (normalizedChapters.isEmpty()) {
            throw IllegalArgumentException("Selecciona al menos una imagen para crear el manga.")
        }

        val totalToDownload = normalizedChapters.sumOf { it.images.size }
        val firstUrl = normalizedChapters.first().pageUrl
        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Manga Web" }
        val cleanAuthor = author.trim().ifBlank {
            runCatching { URL(firstUrl).host.removePrefix("www.") }.getOrDefault("Web")
        }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_manga" }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val cbzFile = File(filesDir, "${id}_${safeBase}.cbz")
        val coverFile = File(coversDir, "${id}_cover.jpg")

        var totalSaved = 0
        var processed = 0
        var firstImageBytes: ByteArray? = null
        val builtChapters = mutableListOf<MangaChapter>()

        ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
            normalizedChapters.forEachIndexed { chIdx, stagedCh ->
                val chNum = chIdx + 1
                val chStartPage = totalSaved + 1
                var chPageCount = 0
                val folderPrefix = String.format("ch_%03d", chNum)

                stagedCh.images.forEach { img ->
                    processed++
                    onProgress(processed, totalToDownload)
                    val downloaded = runCatching {
                        fetchImageBytes(
                            rawUrl = img.url,
                            referer = stagedCh.pageUrl,
                            userAgent = stagedCh.userAgent,
                            cookies = stagedCh.cookies
                        )
                    }.getOrNull()

                    if (downloaded != null && downloaded.first.isNotEmpty() && isValidImage(downloaded.first)) {
                        totalSaved++
                        chPageCount++
                        if (firstImageBytes == null) {
                            firstImageBytes = downloaded.first
                        }
                        val entryName = if (normalizedChapters.size > 1) {
                            String.format("%s/%04d.%s", folderPrefix, chPageCount, downloaded.second)
                        } else {
                            String.format("%04d.%s", chPageCount, downloaded.second)
                        }
                        zos.putNextEntry(ZipEntry(entryName))
                        zos.write(downloaded.first)
                        zos.closeEntry()
                    }
                }

                if (chPageCount > 0) {
                    builtChapters.add(
                        MangaChapter(
                            id = "${id}_ch$chNum",
                            mangaId = id,
                            title = stagedCh.title.trim().ifBlank { "Capítulo $chNum" },
                            chapterNumber = chNum,
                            pageCount = chPageCount,
                            currentPage = chStartPage,
                            isRead = false,
                            startPage = chStartPage,
                            endPage = totalSaved
                        )
                    )
                }
            }
        }

        if (totalSaved == 0) {
            runCatching { cbzFile.delete() }
            throw IllegalStateException("No se pudo descargar ninguna de las imágenes seleccionadas.")
        }

        firstImageBytes?.let { bytes ->
            runCatching {
                ByteArrayInputStream(bytes).use { stream ->
                    FileParserService.saveBitmapStreamAsJpeg(stream, coverFile)
                }
            }
        }

        MangaItem(
            id = id,
            title = cleanTitle,
            originalFilename = "${safeBase}.cbz",
            author = cleanAuthor,
            description = "Capturado desde $firstUrl ($totalSaved páginas · ${builtChapters.size} capítulo(s)).",
            format = SupportedFormat.CBZ,
            coverPath = if (coverFile.exists()) coverFile.absolutePath else "",
            pageCount = totalSaved,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Web", "CBZ"),
            genre = "Web",
            readingDirection = readingDirection,
            fileSize = cbzFile.length(),
            isFavorite = false,
            chapters = builtChapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = cbzFile.absolutePath
        )
    }

    suspend fun createLocalMangaFromChapters(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<com.example.data.model.LocalMangaChapterDraft>,
        onProgress: (completed: Int, total: Int) -> Unit
    ): MangaItem = withContext(Dispatchers.IO) {
        val validChapters = chapters.filter { it.imageUris.isNotEmpty() }
        if (validChapters.isEmpty()) {
            throw IllegalArgumentException("Agrega al menos un capítulo con imágenes.")
        }

        val totalImages = validChapters.sumOf { it.imageUris.size }
        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Manga Local" }
        val cleanAuthor = author.trim().ifBlank { "Autor desconocido" }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "local_manga" }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val cbzFile = File(filesDir, "${id}_${safeBase}.cbz")
        val coverFile = File(coversDir, "${id}_cover.jpg")

        var totalSaved = 0
        var processed = 0
        var firstImageBytes: ByteArray? = null
        val builtChapters = mutableListOf<MangaChapter>()

        ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
            validChapters.forEachIndexed { chIdx, draftCh ->
                val chNum = chIdx + 1
                val chStartPage = totalSaved + 1
                var chPageCount = 0
                val folderPrefix = String.format("ch_%03d", chNum)

                draftCh.imageUris.forEach { uriStr ->
                    processed++
                    onProgress(processed, totalImages)
                    val uri = android.net.Uri.parse(uriStr)
                    val bytes = runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()

                    if (bytes != null && bytes.isNotEmpty() && isValidImage(bytes)) {
                        totalSaved++
                        chPageCount++
                        if (firstImageBytes == null) {
                            firstImageBytes = bytes
                        }
                        val ext = detectImageExtension(bytes, context.contentResolver.getType(uri).orEmpty(), uriStr)
                        val entryName = if (validChapters.size > 1) {
                            String.format("%s/%04d.%s", folderPrefix, chPageCount, ext)
                        } else {
                            String.format("%04d.%s", chPageCount, ext)
                        }
                        zos.putNextEntry(ZipEntry(entryName))
                        zos.write(bytes)
                        zos.closeEntry()
                    }
                }

                if (chPageCount > 0) {
                    builtChapters.add(
                        MangaChapter(
                            id = "${id}_ch$chNum",
                            mangaId = id,
                            title = draftCh.title.trim().ifBlank { "Capítulo $chNum" },
                            chapterNumber = chNum,
                            pageCount = chPageCount,
                            currentPage = chStartPage,
                            isRead = false,
                            startPage = chStartPage,
                            endPage = totalSaved
                        )
                    )
                }
            }
        }

        if (totalSaved == 0) {
            runCatching { cbzFile.delete() }
            throw IllegalStateException("No se pudo leer ninguna de las imágenes seleccionadas.")
        }

        firstImageBytes?.let { bytes ->
            runCatching {
                ByteArrayInputStream(bytes).use { stream ->
                    FileParserService.saveBitmapStreamAsJpeg(stream, coverFile)
                }
            }
        }

        MangaItem(
            id = id,
            title = cleanTitle,
            originalFilename = "${safeBase}.cbz",
            author = cleanAuthor,
            description = "Manga creado en Kuro ($totalSaved páginas · ${builtChapters.size} capítulo(s)).",
            format = SupportedFormat.CBZ,
            coverPath = if (coverFile.exists()) coverFile.absolutePath else "",
            pageCount = totalSaved,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Creado", "CBZ"),
            genre = "Manga",
            readingDirection = readingDirection,
            fileSize = cbzFile.length(),
            isFavorite = false,
            chapters = builtChapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = cbzFile.absolutePath
        )
    }

    private fun fetchImageBytes(
        rawUrl: String,
        referer: String,
        userAgent: String,
        cookies: String
    ): Pair<ByteArray, String>? {
        if (rawUrl.startsWith("data:image/", ignoreCase = true)) {
            val commaIdx = rawUrl.indexOf(',')
            if (commaIdx <= 0) return null
            val header = rawUrl.substring(0, commaIdx).lowercase()
            val payload = rawUrl.substring(commaIdx + 1)
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            val ext = when {
                header.contains("png") -> "png"
                header.contains("webp") -> "webp"
                header.contains("gif") -> "gif"
                else -> "jpg"
            }
            return bytes to ext
        }

        var currentUrl = rawUrl
        var redirects = 0
        while (redirects < 4) {
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
                if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    currentUrl = URL(url, loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                val contentType = conn.contentType?.lowercase().orEmpty()
                val bytes = conn.inputStream.use { it.readBytes() }
                val ext = detectImageExtension(bytes, contentType, currentUrl)
                return bytes to ext
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun isValidImage(bytes: ByteArray): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    private fun detectImageExtension(bytes: ByteArray, contentType: String, url: String): String {
        if (bytes.size >= 12) {
            // PNG: 89 50 4E 47
            if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
                return "png"
            }
            // GIF: 47 49 46
            if (bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()) {
                return "gif"
            }
            // WEBP: RIFF....WEBP
            if (bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() && bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte()) {
                return "webp"
            }
            // JPEG: FF D8 FF
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
                return "jpg"
            }
        }
        return when {
            contentType.contains("png") -> "png"
            contentType.contains("webp") -> "webp"
            contentType.contains("gif") -> "gif"
            url.lowercase().contains(".png") -> "png"
            url.lowercase().contains(".webp") -> "webp"
            else -> "jpg"
        }
    }
}
