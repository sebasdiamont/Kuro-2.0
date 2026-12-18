package com.example.data.parser

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.reader.BookOriginalBackupManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

private val SUPPORTED_IMAGE_EXTS = setOf(
    ".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".heic", ".heif", ".bmp", ".tif", ".tiff"
)

sealed class ReaderPageDecodeResult {
    data class Loaded(val bitmap: Bitmap) : ReaderPageDecodeResult()
    data class Failed(val reason: String) : ReaderPageDecodeResult()
}

data class ParsedFilenameMeta(
    val title: String,
    val author: String,
    val chapterNumber: Int?
)

data class EpubChapter(
    val index: Int,
    val title: String,
    val filePath: String
)

data class EpubBookSession(
    val mangaId: String,
    val extractDir: File,
    val chapters: List<EpubChapter>
)

class ReaderDocumentSession(
    val manga: MangaItem,
    private val context: Context,
    private val zipFile: ZipFile? = null,
    private val zipEntries: List<String> = emptyList(),
    private val pdfRenderer: PdfRenderer? = null,
    private val pdfFd: ParcelFileDescriptor? = null,
    private val folderImageFiles: List<File> = emptyList(),
    private val folderImageUris: List<Uri> = emptyList(),
    private val tempCacheFile: File? = null,
    private val tempArchiveDir: File? = null
) {
    val totalPageCount: Int = when {
        pdfRenderer != null -> pdfRenderer.pageCount.coerceAtLeast(1)
        zipEntries.isNotEmpty() -> zipEntries.size
        folderImageFiles.isNotEmpty() -> folderImageFiles.size
        folderImageUris.isNotEmpty() -> folderImageUris.size
        else -> manga.pageCount.coerceAtLeast(1)
    }

    private val lowRam = FileParserService.isLowRamDevice(context)
    private val pdfMutex = Mutex()
    private val decodeSemaphore = Semaphore(if (lowRam) 1 else 4)
    private val cacheLock = Any()
    private val inFlightLoads = ConcurrentHashMap<Int, CompletableDeferred<ReaderPageDecodeResult>>()
    private val aspectRatios = ConcurrentHashMap<Int, Float>()

    // Byte-bounded LRU cache (~8% low-RAM, ~15% up to 96MB on high-RAM phones)
    private val maxCacheKb: Int = ((Runtime.getRuntime().maxMemory() / 1024L) * (if (lowRam) 0.08 else 0.15))
        .toInt()
        .coerceIn(8 * 1024, 96 * 1024)

    private val pageCache = object : LruCache<Int, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: Int, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)

        override fun entryRemoved(evicted: Boolean, key: Int?, oldValue: Bitmap?, newValue: Bitmap?) {
            // Do not forcefully recycle if Compose might still be drawing it on screen
        }
    }

    private val unregisterTrim = com.example.data.system.KuroMemoryPressureRegistry.register {
        trimMemory()
    }

    fun trimMemory() {
        synchronized(cacheLock) {
            pageCache.evictAll()
        }
    }

    fun getCachedPage(pageNumber: Int): Bitmap? = synchronized(cacheLock) { pageCache.get(pageNumber) }

    fun getCachedAspectRatio(pageNumber: Int): Float? = aspectRatios[pageNumber]

    fun invalidatePage(pageNumber: Int) {
        synchronized(cacheLock) {
            pageCache.remove(pageNumber)
        }
        aspectRatios.remove(pageNumber)
    }

    suspend fun loadPage(pageNumber: Int): Bitmap? =
        (loadPageResult(pageNumber) as? ReaderPageDecodeResult.Loaded)?.bitmap

    suspend fun loadPageResult(pageNumber: Int): ReaderPageDecodeResult {
        val clamped = pageNumber.coerceIn(1, totalPageCount)
        synchronized(cacheLock) {
            pageCache.get(clamped)?.let { return ReaderPageDecodeResult.Loaded(it) }
        }

        val createdDeferred = CompletableDeferred<ReaderPageDecodeResult>()
        val existingDeferred = inFlightLoads.putIfAbsent(clamped, createdDeferred)
        if (existingDeferred != null) {
            return existingDeferred.await()
        }

        return try {
            val loaded = withContext(Dispatchers.IO) {
                decodeSemaphore.withPermit {
                    synchronized(cacheLock) {
                        pageCache.get(clamped)?.let { return@withPermit ReaderPageDecodeResult.Loaded(it) }
                    }
            when {
                pdfRenderer != null -> {
                    pdfMutex.withLock {
                        runCatching {
                            pdfRenderer.openPage(clamped - 1).use { page ->
                                val scale = if (lowRam) 1.25f else 1.55f
                                val maxW = if (lowRam) 1280 else 1750
                                val targetW = (page.width * scale).toInt().coerceIn(640, maxW)
                                val targetH = ((targetW.toFloat() / page.width) * page.height).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                ReaderPageDecodeResult.Loaded(bmp)
                            }
                        }.getOrElse { err ->
                            ReaderPageDecodeResult.Failed(err.message ?: "Error al renderizar página PDF.")
                        }
                    }
                }

                zipFile != null && zipEntries.isNotEmpty() -> {
                    val entryName = zipEntries.getOrNull(clamped - 1)
                        ?: return@withPermit ReaderPageDecodeResult.Failed("Página $clamped fuera de rango en el archivo.")
                    runCatching {
                        val entry = zipFile.getEntry(entryName)
                            ?: return@runCatching ReaderPageDecodeResult.Failed("No se encontró '$entryName' dentro del archivo.")
                        decodeSampledFromStreamPair { zipFile.getInputStream(entry) }
                    }.getOrElse { err ->
                        ReaderPageDecodeResult.Failed(err.message ?: "No se pudo leer '$entryName'.")
                    }
                }

                folderImageFiles.isNotEmpty() -> {
                    val file = folderImageFiles.getOrNull(clamped - 1)
                        ?: return@withPermit ReaderPageDecodeResult.Failed("Archivo de página no encontrado.")
                    runCatching {
                        decodeSampledFromStreamPair { file.inputStream() }
                    }.getOrElse { err ->
                        ReaderPageDecodeResult.Failed(err.message ?: "Error leyendo '${file.name}'.")
                    }
                }

                folderImageUris.isNotEmpty() -> {
                    val uri = folderImageUris.getOrNull(clamped - 1)
                        ?: return@withPermit ReaderPageDecodeResult.Failed("URI de página no disponible.")
                    runCatching {
                        decodeSampledFromStreamPair { context.contentResolver.openInputStream(uri) }
                    }.getOrElse { err ->
                        ReaderPageDecodeResult.Failed(err.message ?: "Error leyendo imagen de carpeta SAF.")
                    }
                }

                manga.format == SupportedFormat.IMAGE -> {
                    val localFile = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() }
                    if (localFile != null) {
                        runCatching { decodeSampledFromStreamPair { localFile.inputStream() } }
                            .getOrElse { ReaderPageDecodeResult.Failed(it.message ?: "Error al decodificar imagen.") }
                    } else {
                        manga.fileUri?.let { uriStr ->
                            runCatching {
                                decodeSampledFromStreamPair { context.contentResolver.openInputStream(Uri.parse(uriStr)) }
                            }.getOrElse { ReaderPageDecodeResult.Failed(it.message ?: "No se pudo abrir URI de imagen.") }
                        } ?: ReaderPageDecodeResult.Failed("Archivo de imagen no disponible.")
                    }
                }

                else -> ReaderPageDecodeResult.Failed("Origen de página no compatible.")
            }
                }
            }
            if (loaded is ReaderPageDecodeResult.Loaded) {
                val bmp = loaded.bitmap
                aspectRatios[clamped] = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.02f, 20f)
                synchronized(cacheLock) {
                    pageCache.put(clamped, bmp)
                }
            }
            createdDeferred.complete(loaded)
            loaded
        } catch (t: Throwable) {
            inFlightLoads.remove(clamped, createdDeferred)
            createdDeferred.cancel()
            throw t
        } finally {
            inFlightLoads.remove(clamped, createdDeferred)
        }
    }

    private fun decodeSampledFromStreamPair(openStream: () -> InputStream?): ReaderPageDecodeResult {
        val rawBytes = openStream()?.use { it.readBytes() }
            ?: return ReaderPageDecodeResult.Failed("No se pudo abrir el flujo de datos de la imagen.")
        if (rawBytes.isEmpty()) {
            return ReaderPageDecodeResult.Failed("La imagen descargada está vacía (0 bytes).")
        }
        val headText = String(rawBytes, 0, minOf(120, rawBytes.size), Charsets.UTF_8).trimStart().lowercase()
        if (headText.startsWith("<!doctype") || headText.startsWith("<html") || headText.startsWith("<svg") || headText.startsWith("{")) {
            return ReaderPageDecodeResult.Failed("El recurso guardado es HTML/SVG/JSON en lugar de una imagen real.")
        }

        // Preserve original native fidelity for manga spreads and tall Webtoon strips;
        // only clamp when dimensions exceed safe Android RecordingCanvas / GPU texture limits.
        val maxWidthCap = if (lowRam) 2400 else 3840
        val maxPixelsCap = if (lowRam) 14_000_000L else 28_000_000L

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decodedP = try {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(rawBytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val totalPx = w.toLong() * h.toLong()
                    if (w > maxWidthCap || totalPx > maxPixelsCap) {
                        val widthRatio = if (w > maxWidthCap) w.toFloat() / maxWidthCap else 1f
                        val areaRatio = if (totalPx > maxPixelsCap) {
                            kotlin.math.sqrt(totalPx.toDouble() / maxPixelsCap.toDouble()).toFloat()
                        } else 1f
                        val ratio = maxOf(widthRatio, areaRatio).coerceAtLeast(1f)
                        decoder.setTargetSize(
                            (w / ratio).toInt().coerceAtLeast(1),
                            (h / ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } catch (_: OutOfMemoryError) {
                runCatching {
                    val source = ImageDecoder.createSource(ByteBuffer.wrap(rawBytes))
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSize(
                            (info.size.width / 2).coerceAtLeast(1),
                            (info.size.height / 2).coerceAtLeast(1)
                        )
                    }
                }.getOrNull()
            } catch (_: Throwable) {
                null
            }
            if (decodedP != null) {
                return ReaderPageDecodeResult.Loaded(decodedP)
            }
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)

        if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            var inSampleSize = 1
            while (
                boundsOpts.outWidth / inSampleSize > maxWidthCap ||
                ((boundsOpts.outWidth.toLong() * boundsOpts.outHeight.toLong()) /
                    (inSampleSize.toLong() * inSampleSize.toLong())) > maxPixelsCap
            ) {
                inSampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = try {
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            } catch (_: OutOfMemoryError) {
                val fallbackOpts = BitmapFactory.Options().apply {
                    this.inSampleSize = (inSampleSize * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, fallbackOpts) }.getOrNull()
            }
            if (bmp != null) {
                return ReaderPageDecodeResult.Loaded(bmp)
            }
        }

        return ReaderPageDecodeResult.Failed("No se pudo decodificar el formato de imagen (${rawBytes.size / 1024} KB).")
    }

    fun close() {
        unregisterTrim()
        inFlightLoads.values.forEach { it.cancel() }
        inFlightLoads.clear()
        aspectRatios.clear()
        synchronized(cacheLock) {
            pageCache.evictAll()
        }
        runCatching { zipFile?.close() }
        runCatching { pdfRenderer?.close() }
        runCatching { pdfFd?.close() }
        runCatching { tempCacheFile?.delete() }
        runCatching { tempArchiveDir?.deleteRecursively() }
    }
}

object FileParserService {

    private val naturalSegmentRegex = Regex("(\\d+)|(\\D+)")

    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val sysLowRam = am?.isLowRamDevice == true
        val heapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        return sysLowRam || heapMb <= 200L
    }

    fun invalidateEpubCache(context: Context, mangaId: String) {
        runCatching {
            File(context.cacheDir, "epub_$mangaId").deleteRecursively()
        }
    }

    fun naturalCompare(a: String, b: String): Int {
        val chunksA = naturalSegmentRegex.findAll(a.lowercase()).map { it.value }.toList()
        val chunksB = naturalSegmentRegex.findAll(b.lowercase()).map { it.value }.toList()
        val len = minOf(chunksA.size, chunksB.size)
        for (i in 0 until len) {
            val sa = chunksA[i]
            val sb = chunksB[i]
            val numA = sa.toBigIntegerOrNull()
            val numB = sb.toBigIntegerOrNull()
            val cmp = if (numA != null && numB != null) {
                numA.compareTo(numB)
            } else {
                sa.compareTo(sb)
            }
            if (cmp != 0) return cmp
        }
        return chunksA.size.compareTo(chunksB.size)
    }

    fun getFormatFromFilename(filename: String, mimeType: String? = null): SupportedFormat {
        return UniversalFormatHelper.detectFormatFromFilenameAndMime(filename, mimeType)
    }

    fun parseFilenameMetadata(filename: String): ParsedFilenameMeta {
        val dotIdx = filename.lastIndexOf('.')
        val nameWithoutExt = if (dotIdx > 0) filename.substring(0, dotIdx) else filename

        var author = "Autor desconocido"
        var title = nameWithoutExt

        val bracketMatch = Regex("\\[(.*?)]").find(nameWithoutExt)
        if (bracketMatch != null) {
            author = bracketMatch.groupValues[1].trim().ifEmpty { "Autor desconocido" }
            title = nameWithoutExt.replaceFirst(Regex("\\[.*?]"), "").trim()
        }

        title = title.replace(Regex("\\(.*?\\)"), " ")
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val chMatch = Regex("(?:c|ch|cap|capitulo|chapter|vol|v)[\\s._-]*(\\d+)", RegexOption.IGNORE_CASE)
            .find(nameWithoutExt)
        val chapterNum = chMatch?.groupValues?.getOrNull(1)?.toIntOrNull()

        return ParsedFilenameMeta(
            title = title.ifEmpty { nameWithoutExt },
            author = author,
            chapterNumber = chapterNum
        )
    }

    private fun openUriInputStream(context: Context, uri: Uri): InputStream? {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            val file = uri.path?.let { File(it) }?.takeIf { it.exists() && it.isFile } ?: return null
            return file.inputStream()
        }
        return runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
    }

    fun queryUriDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            val f = uri.path?.let { File(it) }
            if (f != null) {
                return f.name.ifBlank { "archivo_${System.currentTimeMillis()}" } to (if (f.exists()) f.length() else 0L)
            }
        }
        var name: String? = null
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        if (name.isNullOrBlank()) {
            name = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        }
        if (name.isNullOrBlank()) {
            val seg = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringBefore('?')
                ?.substringBefore('#')
                ?.let { Uri.decode(it) }
                ?.trim()
            if (!seg.isNullOrBlank()) name = seg
        }
        return (name ?: "archivo_${System.currentTimeMillis()}") to size
    }

    suspend fun importDocumentFromFile(
        context: Context,
        file: File,
        displayFilename: String? = null,
        strategy: StorageType = StorageType.INTERNAL,
        defaultDirection: ReadingDirection = ReadingDirection.LTR
    ): MangaItem = importDocumentFromUri(
        context = context,
        uri = Uri.fromFile(file),
        strategy = strategy,
        defaultDirection = defaultDirection,
        overrideFilename = displayFilename
    )

    suspend fun importDocumentFromUri(
        context: Context,
        uri: Uri,
        strategy: StorageType,
        defaultDirection: ReadingDirection,
        overrideFilename: String? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val (queriedName, queriedSize) = queryUriDisplayNameAndSize(context, uri)
        var filename = overrideFilename?.trim()?.takeIf { it.isNotBlank() } ?: queriedName
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        var format = getFormatFromFilename(filename, mime)

        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }

        var targetFile: File
        var internalFilePath: String? = null
        var fileUriString: String? = uri.toString()

        if (strategy == StorageType.INTERNAL) {
            val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "archivo_$id" }
            targetFile = File(filesDir, "${id}_$safeName")
            openUriInputStream(context, uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Android seleccionó \"$filename\", pero Kuro Library no pudo leer su contenido.")
            internalFilePath = targetFile.absolutePath
            fileUriString = null
        } else {
            if (!"file".equals(uri.scheme, ignoreCase = true)) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            // Copy temporarily to cache for initial parsing, then remove temp
            targetFile = File(context.cacheDir, "parse_${id}_${filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
            openUriInputStream(context, uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado \"$filename\".")
        }

        if (format == SupportedFormat.OTHER) {
            val probed = UniversalFormatHelper.detectFormatByFileContent(targetFile)
            if (probed != SupportedFormat.OTHER) {
                format = probed
                if (!filename.lowercase().endsWith(".${probed.ext}")) {
                    val base = filename.substringBeforeLast('.').ifBlank { filename }
                    filename = "$base.${probed.ext}"
                    if (strategy == StorageType.INTERNAL) {
                        val renamed = File(filesDir, "${id}_${filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                        if (targetFile.renameTo(renamed)) {
                            targetFile = renamed
                            internalFilePath = renamed.absolutePath
                        }
                    }
                }
            } else {
                if (strategy == StorageType.INTERNAL) runCatching { targetFile.delete() }
                else runCatching { targetFile.delete() }
                throw IllegalArgumentException("El formato de archivo \"$filename\" no es compatible.")
            }
        }

        try {
            val actualSize = if (targetFile.exists() && targetFile.length() > 0) targetFile.length() else queriedSize
            if (actualSize <= 0L) {
                throw IllegalArgumentException("El archivo \"$filename\" está vacío o no se pudo leer.")
            }

            val meta = parseFilenameMetadata(filename)
            val coverOutFile = File(coversDir, "${id}_cover.jpg")

            return@withContext when {
                format == SupportedFormat.CBZ || format == SupportedFormat.ZIP -> {
                    val zip = runCatching { ZipFile(targetFile) }.getOrNull()
                    if (zip != null) {
                        zip.use { zf ->
                            val imageEntries = zf.entries().asSequence()
                                .filter { !it.isDirectory }
                                .map { it.name }
                                .filter { path -> UniversalFormatHelper.isSupportedImageFilename(path) }
                                .sortedWith(::naturalCompare)
                                .toList()

                            if (imageEntries.isEmpty()) {
                                throw IllegalArgumentException(
                                    "No se encontraron imágenes compatibles dentro de \"$filename\"."
                                )
                            }

                            zf.getInputStream(zf.getEntry(imageEntries.first())).use { stream ->
                                saveBitmapStreamAsJpeg(stream, coverOutFile)
                            }

                            MangaItem(
                                id = id,
                                title = meta.title,
                                originalFilename = filename,
                                author = meta.author,
                                description = "Importado desde $filename. Contiene ${imageEntries.size} páginas.",
                                format = format,
                                coverPath = coverOutFile.absolutePath,
                                pageCount = imageEntries.size,
                                currentPage = 1,
                                addedDate = System.currentTimeMillis(),
                                status = ReadingStatus.READING,
                                collections = listOf("manga"),
                                tags = listOf(format.displayLabel, "Archivo"),
                                genre = "General",
                                readingDirection = ReadingDirection.RTL,
                                fileSize = actualSize,
                                isFavorite = false,
                                chapters = listOf(
                                    MangaChapter(
                                        id = "${id}_ch1",
                                        mangaId = id,
                                        title = meta.title,
                                        chapterNumber = meta.chapterNumber ?: 1,
                                        pageCount = imageEntries.size,
                                        currentPage = 1,
                                        isRead = false
                                    )
                                ),
                                storageType = strategy,
                                isAvailable = true,
                                fileUri = fileUriString,
                                internalFilePath = internalFilePath
                            )
                        }
                    } else {
                        // Disguised RAR/7z inside .zip/.cbz extension
                        val probeDir = File(context.cacheDir, "probe_arch_$id")
                        try {
                            val extracted = UniversalFormatHelper.extractArchiveImagesToDir(targetFile, format, probeDir, filename)
                            extracted.first().inputStream().use { saveBitmapStreamAsJpeg(it, coverOutFile) }
                            MangaItem(
                                id = id,
                                title = meta.title,
                                originalFilename = filename,
                                author = meta.author,
                                description = "Importado desde $filename. Contiene ${extracted.size} páginas.",
                                format = format,
                                coverPath = coverOutFile.absolutePath,
                                pageCount = extracted.size,
                                currentPage = 1,
                                addedDate = System.currentTimeMillis(),
                                status = ReadingStatus.READING,
                                collections = listOf("manga"),
                                tags = listOf(format.displayLabel, "Archivo"),
                                genre = "General",
                                readingDirection = ReadingDirection.RTL,
                                fileSize = actualSize,
                                isFavorite = false,
                                chapters = listOf(
                                    MangaChapter(
                                        id = "${id}_ch1",
                                        mangaId = id,
                                        title = meta.title,
                                        chapterNumber = meta.chapterNumber ?: 1,
                                        pageCount = extracted.size,
                                        currentPage = 1,
                                        isRead = false
                                    )
                                ),
                                storageType = strategy,
                                isAvailable = true,
                                fileUri = fileUriString,
                                internalFilePath = internalFilePath
                            )
                        } finally {
                            runCatching { probeDir.deleteRecursively() }
                        }
                    }
                }

                format == SupportedFormat.CBR || format == SupportedFormat.RAR ||
                    format == SupportedFormat.CB7 || format == SupportedFormat.SEVEN_Z -> {
                    val probeDir = File(context.cacheDir, "probe_arch_$id")
                    try {
                        val extracted = UniversalFormatHelper.extractArchiveImagesToDir(targetFile, format, probeDir, filename)
                        extracted.first().inputStream().use { saveBitmapStreamAsJpeg(it, coverOutFile) }
                        MangaItem(
                            id = id,
                            title = meta.title,
                            originalFilename = filename,
                            author = meta.author,
                            description = "Importado desde $filename (${format.displayLabel}). Contiene ${extracted.size} páginas.",
                            format = format,
                            coverPath = coverOutFile.absolutePath,
                            pageCount = extracted.size,
                            currentPage = 1,
                            addedDate = System.currentTimeMillis(),
                            status = ReadingStatus.READING,
                            collections = listOf("manga"),
                            tags = listOf(format.displayLabel, "Archivo"),
                            genre = "General",
                            readingDirection = ReadingDirection.RTL,
                            fileSize = actualSize,
                            isFavorite = false,
                            chapters = listOf(
                                MangaChapter(
                                    id = "${id}_ch1",
                                    mangaId = id,
                                    title = meta.title,
                                    chapterNumber = meta.chapterNumber ?: 1,
                                    pageCount = extracted.size,
                                    currentPage = 1,
                                    isRead = false
                                )
                            ),
                            storageType = strategy,
                            isAvailable = true,
                            fileUri = fileUriString,
                            internalFilePath = internalFilePath
                        )
                    } finally {
                        runCatching { probeDir.deleteRecursively() }
                    }
                }

                format == SupportedFormat.PDF -> {
                    val pfd = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    pfd.use { fd ->
                        val renderer = try {
                            PdfRenderer(fd)
                        } catch (e: SecurityException) {
                            throw IllegalArgumentException("El PDF \"$filename\" está protegido con contraseña y no se puede importar todavía.")
                        } catch (e: Exception) {
                            throw IllegalArgumentException("No se pudo abrir el PDF \"$filename\". Compruebe que no esté dañado.")
                        }
                        renderer.use { r ->
                            if (r.pageCount == 0) {
                                throw IllegalArgumentException("El archivo PDF \"$filename\" no contiene páginas.")
                            }
                            r.openPage(0).use { p0 ->
                                val w = (p0.width * 1.2f).toInt().coerceIn(480, 1200)
                                val h = ((w.toFloat() / p0.width) * p0.height).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                p0.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                FileOutputStream(coverOutFile).use { out ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                                }
                                bmp.recycle()
                            }

                            val detectedPdfLang = BookLanguageDetector.detectFromFile(
                                file = targetFile,
                                format = SupportedFormat.PDF,
                                title = meta.title
                            )
                            MangaItem(
                                id = id,
                                title = meta.title,
                                originalFilename = filename,
                                author = meta.author,
                                description = "Documento PDF importado: $filename. ${r.pageCount} páginas completas en alta definición.",
                                format = SupportedFormat.PDF,
                                coverPath = coverOutFile.absolutePath,
                                pageCount = r.pageCount,
                                currentPage = 1,
                                addedDate = System.currentTimeMillis(),
                                status = ReadingStatus.READING,
                                collections = listOf("manga"),
                                tags = listOf("PDF", "Documento"),
                                genre = "General",
                                readingDirection = defaultDirection,
                                fileSize = actualSize,
                                isFavorite = false,
                                chapters = listOf(
                                    MangaChapter(
                                        id = "${id}_ch1",
                                        mangaId = id,
                                        title = meta.title,
                                        chapterNumber = meta.chapterNumber ?: 1,
                                        pageCount = r.pageCount,
                                        currentPage = 1,
                                        isRead = false
                                    )
                                ),
                                storageType = strategy,
                                isAvailable = true,
                                fileUri = fileUriString,
                                internalFilePath = internalFilePath,
                                language = detectedPdfLang
                            )
                        }
                    }
                }

                format == SupportedFormat.EPUB -> {
                    val epubMeta = parseEpubMetadata(targetFile, filename, coverOutFile)
                    val detectedEpubLang = BookLanguageDetector.detectFromFile(
                        file = targetFile,
                        format = SupportedFormat.EPUB,
                        title = epubMeta.title,
                        description = epubMeta.description,
                        epubLangHint = epubMeta.languageTag
                    )
                    MangaItem(
                        id = id,
                        title = epubMeta.title,
                        originalFilename = filename,
                        author = epubMeta.author,
                        description = epubMeta.description,
                        format = SupportedFormat.EPUB,
                        coverPath = if (coverOutFile.exists()) coverOutFile.absolutePath else "",
                        pageCount = epubMeta.spineCount.coerceAtLeast(1),
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.READING,
                        collections = listOf("manga"),
                        tags = listOf("EPUB", "Libro electrónico"),
                        genre = "Libro",
                        readingDirection = ReadingDirection.LTR,
                        fileSize = actualSize,
                        isFavorite = false,
                        chapters = listOf(
                            MangaChapter(
                                id = "${id}_ch1",
                                mangaId = id,
                                title = epubMeta.title,
                                chapterNumber = 1,
                                pageCount = epubMeta.spineCount.coerceAtLeast(1),
                                currentPage = 1,
                                isRead = false
                            )
                        ),
                        storageType = strategy,
                        isAvailable = true,
                        fileUri = fileUriString,
                        internalFilePath = internalFilePath,
                        language = detectedEpubLang
                    )
                }

                format.isBookFormat -> {
                    val parsedDoc = UniversalFormatHelper.extractBookDocument(targetFile, filename, format)
                    if (parsedDoc.coverBytes != null && parsedDoc.coverBytes.isNotEmpty()) {
                        runCatching {
                            parsedDoc.coverBytes.inputStream().use { saveBitmapStreamAsJpeg(it, coverOutFile) }
                        }
                    }
                    val docChapters = parsedDoc.chapters.mapIndexed { idx, ch ->
                        MangaChapter(
                            id = "${id}_ch${idx + 1}",
                            mangaId = id,
                            title = ch.title.ifBlank { "Sección ${idx + 1}" },
                            chapterNumber = idx + 1,
                            pageCount = 1,
                            currentPage = idx + 1,
                            startPage = idx + 1,
                            endPage = idx + 1
                        )
                    }
                    val docTitle = parsedDoc.title.ifBlank { meta.title }
                    val docSummary = parsedDoc.summary.ifBlank { "Documento ${format.displayLabel} importado ($filename)." }
                    val detectedBookLang = BookLanguageDetector.detectFromTextSample(
                        parsedDoc.chapters.asSequence()
                            .take(2)
                            .joinToString(" ") { it.htmlBody }
                            .replace(Regex("""<[^>]+>"""), " ")
                    ).ifBlank {
                        BookLanguageDetector.detectFromMetadata(docTitle, docSummary)
                    }
                    MangaItem(
                        id = id,
                        title = docTitle,
                        originalFilename = filename,
                        author = parsedDoc.author.ifBlank { meta.author },
                        description = docSummary,
                        format = format,
                        coverPath = if (coverOutFile.exists()) coverOutFile.absolutePath else "",
                        pageCount = docChapters.size.coerceAtLeast(1),
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.READING,
                        collections = listOf("manga"),
                        tags = listOf(format.displayLabel, "Libro"),
                        genre = "Libro",
                        readingDirection = ReadingDirection.LTR,
                        fileSize = actualSize,
                        isFavorite = false,
                        chapters = docChapters,
                        storageType = strategy,
                        isAvailable = true,
                        fileUri = fileUriString,
                        internalFilePath = internalFilePath,
                        language = detectedBookLang
                    )
                }

                format == SupportedFormat.IMAGE -> {
                    targetFile.inputStream().use { saveBitmapStreamAsJpeg(it, coverOutFile) }
                    MangaItem(
                        id = id,
                        title = meta.title,
                        originalFilename = filename,
                        author = meta.author,
                        description = "Imagen importada desde $filename.",
                        format = SupportedFormat.IMAGE,
                        coverPath = coverOutFile.absolutePath,
                        pageCount = 1,
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.READING,
                        collections = listOf("manga"),
                        tags = listOf("Imagen"),
                        genre = "General",
                        readingDirection = defaultDirection,
                        fileSize = actualSize,
                        isFavorite = false,
                        chapters = listOf(
                            MangaChapter(
                                id = "${id}_ch1",
                                mangaId = id,
                                title = meta.title,
                                chapterNumber = 1,
                                pageCount = 1,
                                currentPage = 1,
                                isRead = false
                            )
                        ),
                        storageType = strategy,
                        isAvailable = true,
                        fileUri = fileUriString,
                        internalFilePath = internalFilePath
                    )
                }

                else -> throw IllegalArgumentException("Formato no compatible.")
            }
        } finally {
            if (strategy == StorageType.REFERENCE) {
                runCatching { targetFile.delete() }
            }
        }
    }

    suspend fun importImageFolderFromTreeUri(
        context: Context,
        treeUri: Uri,
        strategy: StorageType
    ): MangaItem = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val docTree = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalArgumentException("No se pudo acceder a la carpeta seleccionada.")

        val folderName = docTree.name ?: "Carpeta de Manga"
        val imageDocs = docTree.listFiles()
            .filter { file ->
                file.isFile && file.name?.let { name ->
                    SUPPORTED_IMAGE_EXTS.any { name.lowercase().endsWith(it) }
                } == true
            }
            .sortedWith { a, b -> naturalCompare(a.name.orEmpty(), b.name.orEmpty()) }

        if (imageDocs.isEmpty()) {
            throw IllegalArgumentException("No se encontraron imágenes válidas en la carpeta \"$folderName\".")
        }

        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val coverOutFile = File(coversDir, "${id}_cover.jpg")

        var totalBytes = 0L
        var internalFolderPath: String? = null

        if (strategy == StorageType.INTERNAL) {
            val destFolder = File(context.filesDir, "kuro_folders/$id").apply { mkdirs() }
            imageDocs.forEachIndexed { idx, doc ->
                val ext = doc.name?.substringAfterLast('.', "jpg") ?: "jpg"
                val outFile = File(destFolder, String.format("%04d.%s", idx + 1, ext))
                context.contentResolver.openInputStream(doc.uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
                totalBytes += outFile.length()
            }
            internalFolderPath = destFolder.absolutePath
            destFolder.listFiles()?.minByOrNull { it.name }?.inputStream()?.use {
                saveBitmapStreamAsJpeg(it, coverOutFile)
            }
        } else {
            imageDocs.forEach { doc -> totalBytes += doc.length() }
            context.contentResolver.openInputStream(imageDocs.first().uri)?.use {
                saveBitmapStreamAsJpeg(it, coverOutFile)
            }
        }

        val meta = parseFilenameMetadata(folderName)
        MangaItem(
            id = id,
            title = meta.title,
            originalFilename = folderName,
            author = meta.author,
            description = "Colección de ${imageDocs.size} imágenes secuenciales.",
            format = SupportedFormat.FOLDER,
            coverPath = coverOutFile.absolutePath,
            pageCount = imageDocs.size,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Carpeta", "Imágenes"),
            genre = "General",
            readingDirection = ReadingDirection.RTL,
            fileSize = totalBytes,
            isFavorite = false,
            chapters = listOf(
                MangaChapter(
                    id = "${id}_ch1",
                    mangaId = id,
                    title = meta.title,
                    chapterNumber = 1,
                    pageCount = imageDocs.size,
                    currentPage = 1,
                    isRead = false
                )
            ),
            storageType = strategy,
            isAvailable = true,
            fileUri = if (strategy == StorageType.REFERENCE) treeUri.toString() else null,
            internalFilePath = internalFolderPath
        )
    }

    fun directoryByteSize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun collectOrderedFolderImages(rootDir: File): List<File> {
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
        val ordered = mutableListOf<File>()
        fun traverse(dir: File) {
            val entries = dir.listFiles().orEmpty()
            val filesHere = entries
                .filter { f ->
                    f.isFile && !f.name.startsWith(".") &&
                        SUPPORTED_IMAGE_EXTS.any { f.name.lowercase().endsWith(it) }
                }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
            ordered.addAll(filesHere)

            val subDirs = entries
                .filter { d -> d.isDirectory && !d.name.startsWith(".") }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
            subDirs.forEach { traverse(it) }
        }
        traverse(rootDir)
        return ordered
    }

    suspend fun openReaderSession(context: Context, manga: MangaItem): ReaderDocumentSession = withContext(Dispatchers.IO) {
        if (manga.format == SupportedFormat.FOLDER) {
            val internalDir = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
            if (internalDir != null) {
                val files = collectOrderedFolderImages(internalDir)
                if (files.isEmpty()) throw IllegalStateException("La carpeta interna no contiene imágenes.")
                return@withContext ReaderDocumentSession(manga = manga, context = context, folderImageFiles = files)
            }
            val treeUri = manga.fileUri?.let { Uri.parse(it) }
                ?: throw IllegalStateException("No se encontró la carpeta original.")
            val docTree = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalStateException("La carpeta original ya no es accesible.")
            val uris = docTree.listFiles()
                .filter { f -> f.isFile && f.name?.let { n -> SUPPORTED_IMAGE_EXTS.any { n.lowercase().endsWith(it) } } == true }
                .sortedWith { a, b -> naturalCompare(a.name.orEmpty(), b.name.orEmpty()) }
                .map { it.uri }
            if (uris.isEmpty()) throw IllegalStateException("La carpeta original no contiene imágenes.")
            return@withContext ReaderDocumentSession(manga = manga, context = context, folderImageUris = uris)
        }

        // Resolve source File (either internal copy or cached copy from SAF URI for seekable Zip/PDF access)
        var tempFile: File? = null
        val sourceFile: File = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
            ?: run {
                val uriStr = manga.fileUri
                    ?: throw IllegalStateException("El archivo físico de \"${manga.title}\" no está disponible.")
                val uri = Uri.parse(uriStr)
                val cached = File(context.cacheDir, "read_${manga.id}.tmp")
                openUriInputStream(context, uri)?.use { input ->
                    FileOutputStream(cached).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("El archivo \"${manga.originalFilename}\" no fue encontrado o fue movido.")
                tempFile = cached
                cached
            }

        return@withContext when (manga.format) {
            SupportedFormat.CBZ, SupportedFormat.ZIP -> {
                val zf = runCatching { ZipFile(sourceFile) }.getOrNull()
                if (zf != null) {
                    val entries = zf.entries().asSequence()
                        .filter { !it.isDirectory }
                        .map { it.name }
                        .filter { path -> UniversalFormatHelper.isSupportedImageFilename(path) }
                        .sortedWith(::naturalCompare)
                        .toList()
                    if (entries.isEmpty()) {
                        zf.close()
                        throw IllegalStateException("No se encontraron páginas de imagen en \"${manga.originalFilename}\".")
                    }
                    ReaderDocumentSession(
                        manga = manga,
                        context = context,
                        zipFile = zf,
                        zipEntries = entries,
                        tempCacheFile = tempFile
                    )
                } else {
                    val archDir = File(context.cacheDir, "kuro_archive_${manga.id}")
                    val files = UniversalFormatHelper.extractArchiveImagesToDir(
                        archiveFile = sourceFile,
                        format = manga.format,
                        destDir = archDir,
                        filename = manga.originalFilename
                    )
                    ReaderDocumentSession(
                        manga = manga,
                        context = context,
                        folderImageFiles = files,
                        tempCacheFile = tempFile,
                        tempArchiveDir = archDir
                    )
                }
            }

            SupportedFormat.CBR, SupportedFormat.RAR, SupportedFormat.CB7, SupportedFormat.SEVEN_Z -> {
                val archDir = File(context.cacheDir, "kuro_archive_${manga.id}")
                val files = UniversalFormatHelper.extractArchiveImagesToDir(
                    archiveFile = sourceFile,
                    format = manga.format,
                    destDir = archDir,
                    filename = manga.originalFilename
                )
                ReaderDocumentSession(
                    manga = manga,
                    context = context,
                    folderImageFiles = files,
                    tempCacheFile = tempFile,
                    tempArchiveDir = archDir
                )
            }

            SupportedFormat.PDF -> {
                val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                ReaderDocumentSession(
                    manga = manga,
                    context = context,
                    pdfRenderer = renderer,
                    pdfFd = pfd,
                    tempCacheFile = tempFile
                )
            }

            SupportedFormat.IMAGE -> {
                ReaderDocumentSession(
                    manga = manga,
                    context = context,
                    tempCacheFile = tempFile
                )
            }

            else -> throw IllegalStateException("Formato no compatible en lector de imágenes.")
        }
    }

    private data class ParsedEpubMeta(
        val title: String,
        val author: String,
        val description: String,
        val spineCount: Int,
        val languageTag: String? = null
    )

    private fun parseXmlSafely(rawBytes: ByteArray): org.w3c.dom.Document {
        var text = rawBytes.toString(Charsets.UTF_8)
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1)
        }
        // Strip leading whitespace / invalid preamble before '<' (fixes "processing instructions must not start with xm @1:15")
        val firstLt = text.indexOf('<')
        if (firstLt > 0) {
            text = text.substring(firstLt)
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
    }

    private fun parseEpubMetadata(epubFile: File, filename: String, coverOutFile: File): ParsedEpubMeta {
        val fallback = parseFilenameMetadata(filename)
        ZipFile(epubFile).use { zf ->
            val containerEntry = zf.getEntry("META-INF/container.xml")
                ?: throw IllegalArgumentException("\"$filename\" no contiene META-INF/container.xml; no parece ser un EPUB válido.")
            val containerDoc = parseXmlSafely(zf.getInputStream(containerEntry).use { it.readBytes() })
            val rootfiles = containerDoc.getElementsByTagNameNS("*", "rootfile")
            val opfPath = (rootfiles.item(0) as? Element)?.getAttribute("full-path")?.let { Uri.decode(it) }
                ?: throw IllegalArgumentException("No se encontró el archivo OPF dentro de \"$filename\".")
            val opfEntry = zf.getEntry(opfPath)
                ?: zf.getEntry(normalizeZipPath(opfPath))
                ?: throw IllegalArgumentException("No se encontró $opfPath dentro de \"$filename\".")

            val opfDoc = parseXmlSafely(zf.getInputStream(opfEntry).use { it.readBytes() })

            fun firstText(localName: String): String? {
                val list = opfDoc.getElementsByTagNameNS("*", localName)
                return if (list.length > 0) list.item(0).textContent?.trim()?.takeIf { it.isNotEmpty() } else null
            }

            val spineNodes = opfDoc.getElementsByTagNameNS("*", "itemref")
            if (spineNodes.length == 0) {
                throw IllegalArgumentException("El EPUB \"$filename\" no contiene capítulos legibles.")
            }

            // Extract cover if present
            val manifestNodes = opfDoc.getElementsByTagNameNS("*", "item")
            val metaNodes = opfDoc.getElementsByTagNameNS("*", "meta")
            var coverMetaId: String? = null
            for (i in 0 until metaNodes.length) {
                val el = metaNodes.item(i) as? Element ?: continue
                if (el.getAttribute("name") == "cover") {
                    coverMetaId = el.getAttribute("content")
                    break
                }
            }
            var coverHref: String? = null
            for (i in 0 until manifestNodes.length) {
                val item = manifestNodes.item(i) as? Element ?: continue
                val id = item.getAttribute("id")
                val props = item.getAttribute("properties")
                val mediaType = item.getAttribute("media-type")
                if ((coverMetaId != null && id == coverMetaId) ||
                    (props.contains("cover-image", ignoreCase = true)) ||
                    (id.contains("cover", ignoreCase = true) && mediaType.startsWith("image/"))
                ) {
                    coverHref = item.getAttribute("href")
                    break
                }
            }
            if (!coverHref.isNullOrBlank()) {
                val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
                val resolved = normalizeZipPath(opfDir + Uri.decode(coverHref))
                zf.getEntry(resolved)?.let { entry ->
                    zf.getInputStream(entry).use { stream ->
                        saveBitmapStreamAsJpeg(stream, coverOutFile)
                    }
                }
            }

            return ParsedEpubMeta(
                title = firstText("title") ?: fallback.title,
                author = firstText("creator") ?: fallback.author,
                description = firstText("description") ?: "Libro EPUB importado desde $filename.",
                spineCount = spineNodes.length,
                languageTag = firstText("language")
            )
        }
    }

    suspend fun openEpubSession(
        context: Context,
        manga: MangaItem,
        isolatedTemp: Boolean = false
    ): EpubBookSession = withContext(Dispatchers.IO) {
        val extractDir = if (isolatedTemp) {
            File(context.cacheDir, "epub_tmp_${manga.id}_${System.currentTimeMillis()}").apply { mkdirs() }
        } else {
            File(context.cacheDir, "epub_${manga.id}")
        }

        val internalFile = manga.internalFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.isFile }
        var tempFromUri: File? = null
        val effectiveEpubFile: File? = if (manga.format.isBookFormat && manga.format != SupportedFormat.EPUB) {
            val sourceDoc = internalFile ?: run {
                val uriStr = manga.fileUri?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("No se encontró el archivo original de \"${manga.title}\".")
                val tmp = File(context.cacheDir, "conv_src_${manga.id}_${System.currentTimeMillis()}")
                openUriInputStream(context, Uri.parse(uriStr))?.use { inp ->
                    FileOutputStream(tmp).use { out -> inp.copyTo(out) }
                } ?: throw IllegalStateException("No se pudo leer el archivo \"${manga.originalFilename}\".")
                tempFromUri = tmp
                tmp
            }
            UniversalFormatHelper.materializeCachedEpubFromBookFile(
                context = context,
                mangaId = manga.id,
                sourceFile = sourceDoc,
                filename = manga.originalFilename,
                format = manga.format,
                fallbackTitle = manga.title,
                fallbackAuthor = manga.author
            )
        } else {
            internalFile
        }

        val sigBase = effectiveEpubFile ?: internalFile
        val cacheSig = "${sigBase?.length() ?: 0}:${sigBase?.lastModified() ?: 0}:${sigBase?.absolutePath ?: manga.fileUri.orEmpty()}"
        val markerFile = File(extractDir, ".kuro_epub_ok")
        val containerFile = File(extractDir, "META-INF/container.xml")

        val canReuseCache = !isolatedTemp &&
            extractDir.exists() &&
            containerFile.exists() &&
            markerFile.exists() &&
            runCatching { markerFile.readText() == cacheSig }.getOrDefault(false)

        if (!canReuseCache) {
            if (extractDir.exists()) extractDir.deleteRecursively()
            extractDir.mkdirs()

            val sourceStream = effectiveEpubFile?.inputStream()
                ?: manga.fileUri?.takeIf { it.isNotBlank() }?.let { uriStr ->
                    openUriInputStream(context, Uri.parse(uriStr))
                }
                ?: throw IllegalStateException("No se encontró el archivo del libro. Vuelve a importarlo o localiza el archivo original.")

            try {
                sourceStream.use { raw ->
                    ZipInputStream(raw).use { zis ->
                        val canonicalRoot = extractDir.canonicalPath + File.separator
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val outFile = File(extractDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Entrada ZIP inválida: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
                if (!isolatedTemp && containerFile.exists()) {
                    runCatching { markerFile.writeText(cacheSig) }
                }
            } finally {
                runCatching { tempFromUri?.delete() }
            }
        } else {
            runCatching { tempFromUri?.delete() }
        }

        if (!containerFile.exists()) throw IllegalStateException("EPUB inválido: falta META-INF/container.xml")
        val containerDoc = parseXmlSafely(containerFile.readBytes())
        val opfPath = (containerDoc.getElementsByTagNameNS("*", "rootfile").item(0) as? Element)
            ?.getAttribute("full-path")?.let { Uri.decode(it) }
            ?: throw IllegalStateException("No se encontró OPF.")
        val opfFile = File(extractDir, opfPath).takeIf { it.exists() }
            ?: File(extractDir, normalizeZipPath(opfPath))
        if (!opfFile.exists()) {
            throw IllegalStateException("No se encontró el archivo OPF ($opfPath) dentro del EPUB.")
        }
        val opfDir = opfFile.parentFile ?: extractDir
        val opfDoc = parseXmlSafely(opfFile.readBytes())

        val manifestMap = mutableMapOf<String, String>()
        val manifestNodes = opfDoc.getElementsByTagNameNS("*", "item")
        for (i in 0 until manifestNodes.length) {
            val item = manifestNodes.item(i) as? Element ?: continue
            val id = item.getAttribute("id")
            val href = item.getAttribute("href")
            if (id.isNotEmpty() && href.isNotEmpty()) {
                manifestMap[id] = Uri.decode(href)
            }
        }

        val chapters = mutableListOf<EpubChapter>()
        val spineNodes = opfDoc.getElementsByTagNameNS("*", "itemref")
        for (i in 0 until spineNodes.length) {
            val ref = spineNodes.item(i) as? Element ?: continue
            val idref = ref.getAttribute("idref")
            val href = manifestMap[idref] ?: continue
            val cleanHref = href.substringBefore('#')
            val resolved = File(opfDir, cleanHref).takeIf { it.exists() }
                ?: File(extractDir, normalizeZipPath(cleanHref)).takeIf { it.exists() }
            if (resolved != null && resolved.exists()) {
                val chapterTitle = extractHtmlTitle(resolved) ?: "Capítulo ${chapters.size + 1}"
                chapters.add(EpubChapter(index = chapters.size + 1, title = chapterTitle, filePath = resolved.absolutePath))
            }
        }

        if (chapters.isEmpty()) {
            throw IllegalStateException("El EPUB no contiene capítulos legibles.")
        }

        BookOriginalBackupManager(context).applySavedReplacementsToSession(manga.id, chapters)

        EpubBookSession(mangaId = manga.id, extractDir = extractDir, chapters = chapters)
    }

    private fun extractHtmlTitle(file: File): String? {
        return runCatching {
            val snippet = file.readText().take(4000)
            val titleMatch = Regex("<title>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(snippet)?.groupValues?.getOrNull(1)?.trim()
            if (!titleMatch.isNullOrBlank()) return titleMatch.replace(Regex("<[^>]+>"), "").trim()
            val hMatch = Regex("<h[12][^>]*>(.*?)</h[12]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(snippet)?.groupValues?.getOrNull(1)?.trim()
            hMatch?.replace(Regex("<[^>]+>"), "")?.trim()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun normalizeZipPath(raw: String): String {
        val parts = mutableListOf<String>()
        raw.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return parts.joinToString("/")
    }

    fun saveBitmapStreamAsJpeg(stream: InputStream, dest: File) {
        val bytes = stream.readBytes()
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var bmp: Bitmap? = null
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            var sample = 1
            while (opts.outWidth / sample > 900 || opts.outHeight / sample > 1200) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }
        if (bmp == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bmp = runCatching {
                val src = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    if (info.size.width > 900 || info.size.height > 1200) {
                        val ratio = maxOf(info.size.width / 900f, info.size.height / 1200f).coerceAtLeast(1f)
                        decoder.setTargetSize(
                            (info.size.width / ratio).toInt().coerceAtLeast(1),
                            (info.size.height / ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
        }
        val finalBmp = bmp ?: throw IllegalArgumentException("No se pudo decodificar la imagen de portada.")
        FileOutputStream(dest).use { out ->
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        finalBmp.recycle()
    }

    fun copyCoverImageUri(context: Context, id: String, uri: Uri): String {
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val dest = File(coversDir, "${id}_custom_${System.currentTimeMillis()}.jpg")
        openUriInputStream(context, uri)?.use { stream ->
            saveBitmapStreamAsJpeg(stream, dest)
        } ?: throw IllegalArgumentException("No se pudo leer la imagen seleccionada.")
        return dest.absolutePath
    }
}
