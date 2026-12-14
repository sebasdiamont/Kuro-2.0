package com.example.data.web

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.parser.UniversalFormatHelper
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class PageQualityInfo(
    val pageNumber: Int,
    val label: String,
    val width: Int,
    val height: Int,
    val byteSize: Long,
    val isLowQuality: Boolean
)

data class FileQualityScanReport(
    val mangaId: String,
    val totalPages: Int,
    val lowQualityPages: Int,
    val avgWidth: Int,
    val avgHeight: Int,
    val minWidth: Int,
    val minHeight: Int,
    val pages: List<PageQualityInfo>,
    val sampleLowResPage: Int,
    val recommendedPreset: EnhancementPreset
)

data class EnhancementPreviewResult(
    val pageNumber: Int,
    val beforeBitmap: Bitmap,
    val afterBitmap: Bitmap,
    val beforeWidth: Int,
    val beforeHeight: Int,
    val afterWidth: Int,
    val afterHeight: Int,
    val isLowQuality: Boolean,
    val engineLabel: String = "Real-ESRGAN IA Neural"
)

data class EnhancedMangaResult(
    val updatedOrCreatedManga: MangaItem,
    val replacedOriginal: Boolean,
    val totalPages: Int,
    val enhancedPagesCount: Int,
    val preservedPagesCount: Int,
    val outputFileSize: Long,
    val engineLabel: String = "Real-ESRGAN IA Neural"
)

data class DeviceImagesEnhancementResult(
    val savedGalleryCount: Int,
    val galleryLocationLabel: String,
    val createdManga: MangaItem?,
    val enhancedCount: Int,
    val totalCount: Int,
    val engineLabel: String = "Real-ESRGAN IA Neural"
)

object MangaQualityEnhancerEngine {

    const val DEVICE_IMAGES_ID = "__device_images__"

    private sealed class PageSource {
        data class ZipEntrySource(val entryName: String, val byteSize: Long) : PageSource()
        data class LocalFileSource(val file: File) : PageSource()
        data class SafUriSource(val uri: Uri, val name: String, val byteSize: Long) : PageSource()
        data class PdfPageSource(val pageIndex: Int) : PageSource()
    }

    private class ResolvedDocumentHandle(
        val pages: List<PageSource>,
        val zipFile: ZipFile? = null,
        val pdfRenderer: PdfRenderer? = null,
        val pdfFd: ParcelFileDescriptor? = null,
        val tempDirsToDelete: List<File> = emptyList(),
        val tempFilesToDelete: List<File> = emptyList()
    ) : AutoCloseable {
        override fun close() {
            runCatching { zipFile?.close() }
            runCatching { pdfRenderer?.close() }
            runCatching { pdfFd?.close() }
            tempDirsToDelete.forEach { dir -> runCatching { dir.deleteRecursively() } }
            tempFilesToDelete.forEach { file -> runCatching { file.delete() } }
        }
    }

    suspend fun scanMangaQuality(
        context: Context,
        manga: MangaItem
    ): FileQualityScanReport = withContext(Dispatchers.IO) {
        if (!manga.format.isMangaFormat) {
            throw IllegalArgumentException("El mejorador de calidad admite archivos de imágenes (CBZ, CBR, ZIP, 7Z, PDF, Carpeta o Imagen).")
        }
        openHandle(context, manga).use { handle ->
            val pagesInfo = mutableListOf<PageQualityInfo>()
            var colorSamples = 0
            var grayscaleSamples = 0

            handle.pages.forEachIndexed { idx, src ->
                currentCoroutineContext().ensureActive()
                val pageNum = idx + 1
                val (w, h, sizeBytes, label) = probeDimensions(context, handle, src, pageNum)
                val isLow = BiggerPicsPixelCore.isLowQualityMetrics(w, h, sizeBytes)
                pagesInfo.add(
                    PageQualityInfo(
                        pageNumber = pageNum,
                        label = label,
                        width = w,
                        height = h,
                        byteSize = sizeBytes,
                        isLowQuality = isLow
                    )
                )
                // Check color vs grayscale on up to 3 sample pages for preset recommendation
                if (idx == 0 || idx == handle.pages.size / 2 || idx == handle.pages.lastIndex) {
                    val sampleBmp = decodePageBitmap(
                        context = context,
                        handle = handle,
                        src = src,
                        maxDecodeDim = 320,
                        pdfRenderScale = 1.0f
                    )
                    if (sampleBmp != null) {
                        if (looksGrayscale(sampleBmp)) grayscaleSamples++ else colorSamples++
                        sampleBmp.recycle()
                    }
                }
            }

            if (pagesInfo.isEmpty()) {
                throw IllegalStateException("No se encontraron páginas de imagen legibles en \"${manga.title}\".")
            }

            val validDims = pagesInfo.filter { it.width > 0 && it.height > 0 }
            val avgW = if (validDims.isNotEmpty()) (validDims.sumOf { it.width.toLong() } / validDims.size).toInt() else 0
            val avgH = if (validDims.isNotEmpty()) (validDims.sumOf { it.height.toLong() } / validDims.size).toInt() else 0
            val minW = validDims.minOfOrNull { it.width } ?: 0
            val minH = validDims.minOfOrNull { it.height } ?: 0
            val lowPages = pagesInfo.count { it.isLowQuality }
            val sampleLow = pagesInfo.firstOrNull { it.isLowQuality }?.pageNumber
                ?: validDims.minByOrNull { it.width.toLong() * it.height.toLong() }?.pageNumber
                ?: 1

            val recommended = when {
                manga.format == SupportedFormat.IMAGE && colorSamples > grayscaleSamples -> EnhancementPreset.PHOTO_DETAIL
                colorSamples > grayscaleSamples -> EnhancementPreset.WEBTOON_COLOR
                else -> EnhancementPreset.MANGA_LINEART
            }

            FileQualityScanReport(
                mangaId = manga.id,
                totalPages = pagesInfo.size,
                lowQualityPages = lowPages,
                avgWidth = avgW,
                avgHeight = avgH,
                minWidth = minW,
                minHeight = minH,
                pages = pagesInfo,
                sampleLowResPage = sampleLow,
                recommendedPreset = recommended
            )
        }
    }

    suspend fun renderPreviewComparison(
        context: Context,
        manga: MangaItem,
        pageNumber: Int,
        config: BiggerPicsConfig
    ): EnhancementPreviewResult = withContext(Dispatchers.IO) {
        val lowRam = FileParserService.isLowRamDevice(context)
        openHandle(context, manga).use { handle ->
            val clamped = pageNumber.coerceIn(1, handle.pages.size.coerceAtLeast(1))
            val src = handle.pages[clamped - 1]
            val (_, _, sizeBytes, _) = probeDimensions(context, handle, src, clamped)

            // Keep preview responsive and memory-safe even on large pages
            val decodeMax = if (lowRam) 720 else 960
            val srcBmp = decodePageBitmap(
                context = context,
                handle = handle,
                src = src,
                maxDecodeDim = decodeMax,
                pdfRenderScale = 1.4f
            ) ?: throw IllegalStateException("No se pudo decodificar la página $clamped para previsualización.")

            val beforeW = srcBmp.width
            val beforeH = srcBmp.height
            val neuralOut = BiggerPicsNeuralEngine.enhanceBitmapNeural(
                context = context,
                src = srcBmp,
                config = config,
                maxDimension = if (lowRam) 2400 else 3200,
                maxPixels = if (lowRam) 5_500_000L else 10_000_000L
            )
            val afterBmp = neuralOut.bitmap
            EnhancementPreviewResult(
                pageNumber = clamped,
                beforeBitmap = srcBmp,
                afterBitmap = afterBmp,
                beforeWidth = beforeW,
                beforeHeight = beforeH,
                afterWidth = afterBmp.width,
                afterHeight = afterBmp.height,
                isLowQuality = BiggerPicsPixelCore.isLowQualityMetrics(beforeW, beforeH, sizeBytes),
                engineLabel = neuralOut.engineLabel
            )
        }
    }

    suspend fun enhanceMangaArchive(
        context: Context,
        manga: MangaItem,
        config: BiggerPicsConfig,
        onlyLowQualityPages: Boolean,
        replaceExisting: Boolean,
        onProgress: (done: Int, total: Int, statusText: String) -> Unit
    ): EnhancedMangaResult = withContext(Dispatchers.IO) {
        if (!manga.format.isMangaFormat) {
            throw IllegalArgumentException("Formato no compatible con mejora de imágenes.")
        }
        val lowRam = FileParserService.isLowRamDevice(context)
        val maxDecodeDim = if (lowRam) 1800 else 2400
        val maxOutputDim = if (lowRam) 2880 else 3840
        val maxOutputPixels = if (lowRam) 8_000_000L else 14_000_000L

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }

        val canReplace = replaceExisting && manga.storageType == StorageType.INTERNAL
        val targetId = if (canReplace) manga.id else "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val targetTitle = if (canReplace) manga.title else buildHdTitle(manga.title)
        val safeBase = targetTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "kuro_hd" }
        val finalCbzFile = File(filesDir, "${targetId}_${safeBase}.cbz")
        val tempCbzFile = File(filesDir, "${finalCbzFile.name}.${System.nanoTime()}.tmp")
        val finalCoverFile = File(coversDir, "${targetId}_cover.jpg")
        val tempCoverFile = File(coversDir, "${targetId}_cover.jpg.tmp")

        openHandle(context, manga).use { handle ->
            val total = handle.pages.size
            if (total == 0) {
                throw IllegalStateException("El archivo no contiene páginas para mejorar.")
            }

            val estimatedBytes = (total.toLong() * 900L * 1024L).coerceAtLeast(8L * 1024L * 1024L)
            val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes)
            if (!diskCheck.hasEnoughSpace) {
                throw IOException("Espacio insuficiente para guardar la versión mejorada (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
            }

            var enhancedCount = 0
            var preservedCount = 0
            var firstPageBytes: ByteArray? = null
            var lastEngineLabel = "Real-ESRGAN IA Neural (${config.scale.labelEs})"

            try {
                ZipOutputStream(FileOutputStream(tempCbzFile).buffered(128 * 1024)).use { zos ->
                    handle.pages.forEachIndexed { idx, src ->
                        currentCoroutineContext().ensureActive()
                        val pageNum = idx + 1
                        onProgress(idx, total, "Analizando página $pageNum/$total…")

                        val (w, h, rawLen, _) = probeDimensions(context, handle, src, pageNum)
                        val isLow = BiggerPicsPixelCore.isLowQualityMetrics(w, h, rawLen)

                        val shouldEnhance = !onlyLowQualityPages || isLow || src is PageSource.PdfPageSource

                        var written = false
                        if (!shouldEnhance) {
                            val rawBytes = readRawBytesIfCopyable(context, handle, src)
                            if (rawBytes != null && rawBytes.isNotEmpty()) {
                                val ext = inferEntryExt(src, rawBytes)
                                val entryName = String.format("p_%04d.%s", pageNum, ext)
                                putStoredZipEntry(zos, entryName, rawBytes)
                                if (firstPageBytes == null) firstPageBytes = rawBytes
                                preservedCount++
                                written = true
                            }
                        }

                        if (!written) {
                            onProgress(idx, total, "IA Neural · Página $pageNum/$total (${config.scale.labelEs})…")
                            val decoded = decodePageBitmap(
                                context = context,
                                handle = handle,
                                src = src,
                                maxDecodeDim = maxDecodeDim,
                                pdfRenderScale = if (config.scale == EnhancementScale.UPSCALE_4X) 2.2f else 1.8f
                            ) ?: throw IllegalStateException("No se pudo decodificar la página $pageNum.")

                            val enhancedBmp = try {
                                val neuralOut = BiggerPicsNeuralEngine.enhanceBitmapNeural(
                                    context = context,
                                    src = decoded,
                                    config = config,
                                    maxDimension = maxOutputDim,
                                    maxPixels = maxOutputPixels
                                ) { tileFrac ->
                                    val tilePct = (tileFrac * 100f).toInt().coerceIn(0, 100)
                                    onProgress(idx, total, "IA Neural · Página $pageNum/$total ($tilePct%)")
                                }
                                lastEngineLabel = neuralOut.engineLabel
                                neuralOut.bitmap
                            } finally {
                                if (!decoded.isRecycled) decoded.recycle()
                            }

                            val encodedBytes = try {
                                encodeBitmapForArchive(enhancedBmp)
                            } finally {
                                if (!enhancedBmp.isRecycled) enhancedBmp.recycle()
                            }

                            val ext = if (encodedBytes.ext == "png") "png" else "jpg"
                            val entryName = String.format("p_%04d.%s", pageNum, ext)
                            putStoredZipEntry(zos, entryName, encodedBytes.bytes)
                            if (firstPageBytes == null) firstPageBytes = encodedBytes.bytes
                            enhancedCount++
                        }

                        onProgress(pageNum, total, "Página $pageNum/$total completada")
                    }
                }

                if (!tempCbzFile.exists() || tempCbzFile.length() <= 0L) {
                    throw IOException("No se pudo generar el archivo CBZ mejorado.")
                }

                // Generate updated cover
                firstPageBytes?.let { covBytes ->
                    runCatching {
                        covBytes.inputStream().use { FileParserService.saveBitmapStreamAsJpeg(it, tempCoverFile) }
                    }
                }

                // Commit files atomically
                val previousInternalPath = if (canReplace) manga.internalFilePath else null
                if (finalCbzFile.exists()) finalCbzFile.delete()
                if (!tempCbzFile.renameTo(finalCbzFile)) {
                    tempCbzFile.copyTo(finalCbzFile, overwrite = true)
                    tempCbzFile.delete()
                }
                if (tempCoverFile.exists()) {
                    if (finalCoverFile.exists()) finalCoverFile.delete()
                    if (!tempCoverFile.renameTo(finalCoverFile)) {
                        tempCoverFile.copyTo(finalCoverFile, overwrite = true)
                        tempCoverFile.delete()
                    }
                }
                if (canReplace && previousInternalPath != null && previousInternalPath != finalCbzFile.absolutePath) {
                    val prevFile = File(previousInternalPath)
                    if (prevFile.exists() && prevFile.absolutePath.contains("kuro_")) {
                        runCatching { prevFile.deleteRecursively() }
                    }
                }
                if (canReplace) {
                    runCatching { File(context.cacheDir, "kuro_archive_${manga.id}").deleteRecursively() }
                }

                val newSize = finalCbzFile.length()
                val newCoverPath = if (finalCoverFile.exists()) finalCoverFile.absolutePath else manga.coverPath
                val updatedTags = (manga.tags.filterNot { it.equals("HD", ignoreCase = true) || it.equals("IA", ignoreCase = true) } + "HD" + "IA")
                    .distinct()

                val resultingManga = if (canReplace) {
                    manga.copy(
                        originalFilename = finalCbzFile.name,
                        format = SupportedFormat.CBZ,
                        coverPath = newCoverPath,
                        pageCount = total,
                        currentPage = manga.currentPage.coerceIn(1, total),
                        fileSize = newSize,
                        tags = updatedTags,
                        storageType = StorageType.INTERNAL,
                        isAvailable = true,
                        fileUri = null,
                        internalFilePath = finalCbzFile.absolutePath
                    )
                } else {
                    MangaItem(
                        id = targetId,
                        title = targetTitle,
                        originalFilename = finalCbzFile.name,
                        author = manga.author,
                        description = "Versión mejorada con $lastEngineLabel (${config.preset.labelEs}) de \"${manga.title}\". $enhancedCount/$total páginas mejoradas.",
                        format = SupportedFormat.CBZ,
                        coverPath = newCoverPath,
                        pageCount = total,
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.READING,
                        collections = manga.collections.ifEmpty { listOf("manga") },
                        tags = updatedTags,
                        genre = manga.genre,
                        readingDirection = manga.readingDirection,
                        fileSize = newSize,
                        isFavorite = false,
                        chapters = listOf(
                            MangaChapter(
                                id = "${targetId}_ch1",
                                mangaId = targetId,
                                title = targetTitle,
                                chapterNumber = 1,
                                pageCount = total,
                                currentPage = 1,
                                isRead = false
                            )
                        ),
                        storageType = StorageType.INTERNAL,
                        isAvailable = true,
                        fileUri = null,
                        internalFilePath = finalCbzFile.absolutePath,
                        language = manga.language
                    )
                }

                EnhancedMangaResult(
                    updatedOrCreatedManga = resultingManga,
                    replacedOriginal = canReplace,
                    totalPages = total,
                    enhancedPagesCount = enhancedCount,
                    preservedPagesCount = preservedCount,
                    outputFileSize = newSize,
                    engineLabel = lastEngineLabel
                )
            } catch (t: Throwable) {
                runCatching { tempCbzFile.delete() }
                runCatching { tempCoverFile.delete() }
                throw t
            }
        }
    }

    suspend fun scanDeviceImages(
        context: Context,
        uris: List<Uri>
    ): FileQualityScanReport = withContext(Dispatchers.IO) {
        openDeviceUrisHandle(context, uris).use { handle ->
            val pagesInfo = mutableListOf<PageQualityInfo>()
            var colorSamples = 0
            var grayscaleSamples = 0

            handle.pages.forEachIndexed { idx, src ->
                currentCoroutineContext().ensureActive()
                val pageNum = idx + 1
                val (w, h, sizeBytes, label) = probeDimensions(context, handle, src, pageNum)
                val isLow = BiggerPicsPixelCore.isLowQualityMetrics(w, h, sizeBytes)
                pagesInfo.add(
                    PageQualityInfo(
                        pageNumber = pageNum,
                        label = label,
                        width = w,
                        height = h,
                        byteSize = sizeBytes,
                        isLowQuality = isLow
                    )
                )
                if (idx == 0 || idx == handle.pages.size / 2 || idx == handle.pages.lastIndex) {
                    val sampleBmp = decodePageBitmap(
                        context = context,
                        handle = handle,
                        src = src,
                        maxDecodeDim = 320,
                        pdfRenderScale = 1.0f
                    )
                    if (sampleBmp != null) {
                        if (looksGrayscale(sampleBmp)) grayscaleSamples++ else colorSamples++
                        sampleBmp.recycle()
                    }
                }
            }

            if (pagesInfo.isEmpty()) {
                throw IllegalStateException("No se pudieron leer las imágenes seleccionadas del dispositivo.")
            }

            val validDims = pagesInfo.filter { it.width > 0 && it.height > 0 }
            val avgW = if (validDims.isNotEmpty()) (validDims.sumOf { it.width.toLong() } / validDims.size).toInt() else 0
            val avgH = if (validDims.isNotEmpty()) (validDims.sumOf { it.height.toLong() } / validDims.size).toInt() else 0
            val minW = validDims.minOfOrNull { it.width } ?: 0
            val minH = validDims.minOfOrNull { it.height } ?: 0
            val lowPages = pagesInfo.count { it.isLowQuality }
            val sampleLow = pagesInfo.firstOrNull { it.isLowQuality }?.pageNumber
                ?: validDims.minByOrNull { it.width.toLong() * it.height.toLong() }?.pageNumber
                ?: 1

            val recommended = if (colorSamples >= grayscaleSamples) {
                EnhancementPreset.PHOTO_DETAIL
            } else {
                EnhancementPreset.MANGA_LINEART
            }

            FileQualityScanReport(
                mangaId = DEVICE_IMAGES_ID,
                totalPages = pagesInfo.size,
                lowQualityPages = lowPages,
                avgWidth = avgW,
                avgHeight = avgH,
                minWidth = minW,
                minHeight = minH,
                pages = pagesInfo,
                sampleLowResPage = sampleLow,
                recommendedPreset = recommended
            )
        }
    }

    suspend fun renderDeviceImagesPreview(
        context: Context,
        uris: List<Uri>,
        pageNumber: Int,
        config: BiggerPicsConfig
    ): EnhancementPreviewResult = withContext(Dispatchers.IO) {
        val lowRam = FileParserService.isLowRamDevice(context)
        openDeviceUrisHandle(context, uris).use { handle ->
            val clamped = pageNumber.coerceIn(1, handle.pages.size.coerceAtLeast(1))
            val src = handle.pages[clamped - 1]
            val (_, _, sizeBytes, _) = probeDimensions(context, handle, src, clamped)

            val decodeMax = if (lowRam) 720 else 960
            val srcBmp = decodePageBitmap(
                context = context,
                handle = handle,
                src = src,
                maxDecodeDim = decodeMax,
                pdfRenderScale = 1.0f
            ) ?: throw IllegalStateException("No se pudo decodificar la imagen $clamped para vista previa.")

            val beforeW = srcBmp.width
            val beforeH = srcBmp.height
            val neuralOut = BiggerPicsNeuralEngine.enhanceBitmapNeural(
                context = context,
                src = srcBmp,
                config = config,
                maxDimension = if (lowRam) 2400 else 3200,
                maxPixels = if (lowRam) 5_500_000L else 10_000_000L
            )
            EnhancementPreviewResult(
                pageNumber = clamped,
                beforeBitmap = srcBmp,
                afterBitmap = neuralOut.bitmap,
                beforeWidth = beforeW,
                beforeHeight = beforeH,
                afterWidth = neuralOut.bitmap.width,
                afterHeight = neuralOut.bitmap.height,
                isLowQuality = BiggerPicsPixelCore.isLowQualityMetrics(beforeW, beforeH, sizeBytes),
                engineLabel = neuralOut.engineLabel
            )
        }
    }

    suspend fun enhanceDeviceImages(
        context: Context,
        uris: List<Uri>,
        title: String,
        config: BiggerPicsConfig,
        saveToGallery: Boolean,
        saveToLibrary: Boolean,
        onProgress: (done: Int, total: Int, statusText: String) -> Unit
    ): DeviceImagesEnhancementResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            throw IllegalArgumentException("Selecciona al menos una imagen del dispositivo.")
        }
        if (!saveToGallery && !saveToLibrary) {
            throw IllegalArgumentException("Activa al menos un destino de guardado (Galería o Biblioteca).")
        }

        val lowRam = FileParserService.isLowRamDevice(context)
        val maxDecodeDim = if (lowRam) 1800 else 2400
        val maxOutputDim = if (lowRam) 2880 else 3840
        val maxOutputPixels = if (lowRam) 8_000_000L else 14_000_000L

        openDeviceUrisHandle(context, uris).use { handle ->
            val total = handle.pages.size
            val cleanTitle = title.trim().ifBlank { "Imágenes IA HD" }
            val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(44).ifBlank { "kuro_ia_hd" }

            val diskCheck = AdaptiveResourceManager.ensureFreeSpace(
                context,
                (total.toLong() * 1_200_000L).coerceAtLeast(8L * 1024L * 1024L)
            )
            if (!diskCheck.hasEnoughSpace) {
                throw IOException("Espacio insuficiente para guardar las imágenes mejoradas.")
            }

            val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
            val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
            val targetId = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val singleImageMode = total == 1
            val finalCbzFile = File(filesDir, "${targetId}_${safeBase}.cbz")
            val tempCbzFile = File(filesDir, "${finalCbzFile.name}.${System.nanoTime()}.tmp")
            val finalCoverFile = File(coversDir, "${targetId}_cover.jpg")
            var finalSingleImageFile: File? = null
            var tempSingleImageFile: File? = null

            var savedGalleryCount = 0
            var enhancedCount = 0
            var firstPageBytes: ByteArray? = null
            var firstPageExt = "jpg"
            var lastEngineLabel = "Real-ESRGAN IA Neural (${config.scale.labelEs})"

            val zos: ZipOutputStream? = if (saveToLibrary && !singleImageMode) {
                ZipOutputStream(FileOutputStream(tempCbzFile).buffered(128 * 1024))
            } else {
                null
            }

            try {
                handle.pages.forEachIndexed { idx, src ->
                    currentCoroutineContext().ensureActive()
                    val num = idx + 1
                    onProgress(idx, total, "IA Neural · Imagen $num/$total (${config.scale.labelEs})…")

                    val decoded = decodePageBitmap(
                        context = context,
                        handle = handle,
                        src = src,
                        maxDecodeDim = maxDecodeDim,
                        pdfRenderScale = 1.0f
                    ) ?: throw IllegalStateException("No se pudo decodificar la imagen $num del dispositivo.")

                    val enhancedBmp = try {
                        val neuralOut = BiggerPicsNeuralEngine.enhanceBitmapNeural(
                            context = context,
                            src = decoded,
                            config = config,
                            maxDimension = maxOutputDim,
                            maxPixels = maxOutputPixels
                        ) { tileFrac ->
                            val tilePct = (tileFrac * 100f).toInt().coerceIn(0, 100)
                            onProgress(idx, total, "IA Neural · Imagen $num/$total ($tilePct%)")
                        }
                        lastEngineLabel = neuralOut.engineLabel
                        neuralOut.bitmap
                    } finally {
                        if (!decoded.isRecycled) decoded.recycle()
                    }

                    val encoded = try {
                        encodeBitmapForArchive(enhancedBmp)
                    } finally {
                        if (!enhancedBmp.isRecycled) enhancedBmp.recycle()
                    }

                    if (firstPageBytes == null) {
                        firstPageBytes = encoded.bytes
                        firstPageExt = encoded.ext
                    }

                    if (saveToGallery) {
                        val rawName = when (src) {
                            is PageSource.SafUriSource -> src.name.substringBeforeLast('.')
                            else -> "imagen_$num"
                        }.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(36).ifBlank { "imagen_$num" }
                        val exportName = "${rawName}_HD_${System.currentTimeMillis() % 100000}.${encoded.ext}"
                        saveEnhancedImageToGallery(
                            context = context,
                            bytes = encoded.bytes,
                            ext = encoded.ext,
                            displayName = exportName
                        )
                        savedGalleryCount++
                    }

                    if (saveToLibrary) {
                        if (singleImageMode) {
                            val singleOut = File(filesDir, "${targetId}_${safeBase}.${encoded.ext}")
                            val singleTmp = File(filesDir, "${singleOut.name}.${System.nanoTime()}.tmp")
                            FileOutputStream(singleTmp).use { it.write(encoded.bytes) }
                            finalSingleImageFile = singleOut
                            tempSingleImageFile = singleTmp
                        } else if (zos != null) {
                            val entryName = String.format("p_%04d.%s", num, encoded.ext)
                            putStoredZipEntry(zos, entryName, encoded.bytes)
                        }
                    }

                    enhancedCount++
                    onProgress(num, total, "Imagen $num/$total mejorada")
                }

                zos?.close()

                var createdManga: MangaItem? = null
                if (saveToLibrary) {
                    firstPageBytes?.let { covBytes ->
                        runCatching {
                            covBytes.inputStream().use { FileParserService.saveBitmapStreamAsJpeg(it, finalCoverFile) }
                        }
                    }

                    val outputFile: File
                    val outputFormat: SupportedFormat
                    if (singleImageMode) {
                        val outF = finalSingleImageFile ?: File(filesDir, "${targetId}_${safeBase}.$firstPageExt")
                        val tmpF = tempSingleImageFile
                        if (tmpF != null && tmpF.exists()) {
                            if (outF.exists()) outF.delete()
                            if (!tmpF.renameTo(outF)) {
                                tmpF.copyTo(outF, overwrite = true)
                                tmpF.delete()
                            }
                        }
                        outputFile = outF
                        outputFormat = SupportedFormat.IMAGE
                    } else {
                        if (!tempCbzFile.exists() || tempCbzFile.length() <= 0L) {
                            throw IOException("No se pudo generar el archivo CBZ.")
                        }
                        if (finalCbzFile.exists()) finalCbzFile.delete()
                        if (!tempCbzFile.renameTo(finalCbzFile)) {
                            tempCbzFile.copyTo(finalCbzFile, overwrite = true)
                            tempCbzFile.delete()
                        }
                        outputFile = finalCbzFile
                        outputFormat = SupportedFormat.CBZ
                    }

                    createdManga = MangaItem(
                        id = targetId,
                        title = cleanTitle,
                        originalFilename = outputFile.name,
                        author = "Dispositivo · IA",
                        description = "Mejorado desde dispositivo con $lastEngineLabel (${config.preset.labelEs}). $enhancedCount imágenes.",
                        format = outputFormat,
                        coverPath = if (finalCoverFile.exists()) finalCoverFile.absolutePath else "",
                        pageCount = total,
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.READING,
                        collections = listOf("manga"),
                        tags = listOf("HD", "IA"),
                        readingDirection = if (total == 1) ReadingDirection.LTR else ReadingDirection.WEBTOON,
                        fileSize = outputFile.length(),
                        isFavorite = false,
                        chapters = listOf(
                            MangaChapter(
                                id = "${targetId}_ch1",
                                mangaId = targetId,
                                title = cleanTitle,
                                chapterNumber = 1,
                                pageCount = total,
                                currentPage = 1,
                                isRead = false
                            )
                        ),
                        storageType = StorageType.INTERNAL,
                        isAvailable = true,
                        fileUri = null,
                        internalFilePath = outputFile.absolutePath,
                        language = ""
                    )
                }

                val galleryLoc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "Pictures/KuroHD"
                } else {
                    "Imágenes/KuroHD"
                }

                DeviceImagesEnhancementResult(
                    savedGalleryCount = savedGalleryCount,
                    galleryLocationLabel = galleryLoc,
                    createdManga = createdManga,
                    enhancedCount = enhancedCount,
                    totalCount = total,
                    engineLabel = lastEngineLabel
                )
            } catch (t: Throwable) {
                runCatching { zos?.close() }
                runCatching { tempCbzFile.delete() }
                runCatching { tempSingleImageFile?.delete() }
                runCatching { finalCoverFile.delete() }
                throw t
            }
        }
    }

    private fun saveEnhancedImageToGallery(
        context: Context,
        bytes: ByteArray,
        ext: String,
        displayName: String
    ) {
        val mime = when (ext.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KuroHD")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("No se pudo guardar la imagen en la galería del dispositivo.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: throw IOException("No se pudo abrir flujo de escritura en galería.")
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val basePictures = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: File(context.filesDir, "Pictures")
            val dir = File(basePictures, "KuroHD").apply { mkdirs() }
            val outFile = File(dir, displayName)
            FileOutputStream(outFile).use { it.write(bytes) }
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf(mime),
                    null
                )
            }
        }
    }

    private fun openDeviceUrisHandle(context: Context, uris: List<Uri>): ResolvedDocumentHandle {
        if (uris.isEmpty()) {
            throw IllegalArgumentException("Selecciona al menos una imagen del dispositivo.")
        }
        val sources = uris.mapIndexed { idx, uri ->
            val (name, size) = FileParserService.queryUriDisplayNameAndSize(context, uri)
            val safeName = name.ifBlank { "imagen_${idx + 1}.jpg" }
            PageSource.SafUriSource(uri = uri, name = safeName, byteSize = size)
        }
        return ResolvedDocumentHandle(pages = sources)
    }

    private fun buildHdTitle(title: String): String {
        val clean = title.trim().ifBlank { "Manga" }
        return if (clean.endsWith("(HD)", ignoreCase = true)) clean else "$clean (HD)"
    }

    fun enhanceBitmap(
        src: Bitmap,
        config: BiggerPicsConfig,
        maxDimension: Int = 3840,
        maxPixels: Long = 14_000_000L
    ): Bitmap {
        val softwareSrc = if (src.config != Bitmap.Config.ARGB_8888 ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE)
        ) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            src
        }

        val srcW = softwareSrc.width
        val srcH = softwareSrc.height
        val srcPixels = IntArray(srcW * srcH)
        softwareSrc.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
        if (softwareSrc !== src && !softwareSrc.isRecycled) {
            softwareSrc.recycle()
        }

        val enhanced = BiggerPicsPixelCore.enhanceArgb(
            srcPixels = srcPixels,
            srcWidth = srcW,
            srcHeight = srcH,
            config = config,
            maxDimension = maxDimension,
            maxPixels = maxPixels
        )

        val outBmp = Bitmap.createBitmap(enhanced.width, enhanced.height, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(enhanced.pixels, 0, enhanced.width, 0, 0, enhanced.width, enhanced.height)
        return outBmp
    }

    private fun looksGrayscale(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return true
        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 16).coerceAtLeast(1)
        var colorful = 0
        var total = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bmp.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                val chroma = maxOf(r, g, b) - minOf(r, g, b)
                if (chroma > 28) colorful++
                total++
                x += stepX
            }
            y += stepY
        }
        return total == 0 || (colorful.toFloat() / total.toFloat()) < 0.08f
    }

    private fun openHandle(context: Context, manga: MangaItem): ResolvedDocumentHandle {
        if (manga.format == SupportedFormat.FOLDER) {
            val internalDir = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
            if (internalDir != null) {
                val files = FileParserService.collectOrderedFolderImages(internalDir)
                if (files.isEmpty()) throw IllegalStateException("La carpeta interna no contiene imágenes.")
                return ResolvedDocumentHandle(pages = files.map { PageSource.LocalFileSource(it) })
            }
            val treeUri = manga.fileUri?.let { Uri.parse(it) }
                ?: throw IllegalStateException("No se encontró la carpeta de imágenes.")
            val docTree = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalStateException("La carpeta ya no tiene permisos de acceso.")
            val sources = docTree.listFiles()
                .filter { f -> f.isFile && UniversalFormatHelper.isSupportedImageFilename(f.name.orEmpty()) }
                .sortedWith { a, b -> FileParserService.naturalCompare(a.name.orEmpty(), b.name.orEmpty()) }
                .map { PageSource.SafUriSource(it.uri, it.name ?: "pagina.jpg", it.length()) }
            if (sources.isEmpty()) throw IllegalStateException("La carpeta no contiene imágenes válidas.")
            return ResolvedDocumentHandle(pages = sources)
        }

        if (manga.format == SupportedFormat.IMAGE) {
            val internalFile = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
            if (internalFile != null) {
                return ResolvedDocumentHandle(pages = listOf(PageSource.LocalFileSource(internalFile)))
            }
            val uriStr = manga.fileUri ?: throw IllegalStateException("Imagen no accesible.")
            val uri = Uri.parse(uriStr)
            val (name, size) = FileParserService.queryUriDisplayNameAndSize(context, uri)
            return ResolvedDocumentHandle(pages = listOf(PageSource.SafUriSource(uri, name, size)))
        }

        val tempFiles = mutableListOf<File>()
        val sourceFile = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
            ?: run {
                val uriStr = manga.fileUri ?: throw IllegalStateException("Archivo original no disponible.")
                val tmp = File(context.cacheDir, "enhance_src_${manga.id}_${System.nanoTime()}.tmp")
                context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { inp ->
                    FileOutputStream(tmp).use { out -> inp.copyTo(out) }
                } ?: throw IllegalStateException("No se pudo abrir el archivo original.")
                tempFiles.add(tmp)
                tmp
            }

        return when (manga.format) {
            SupportedFormat.CBZ, SupportedFormat.ZIP -> {
                val zf = runCatching { ZipFile(sourceFile) }.getOrNull()
                if (zf != null) {
                    val entries = zf.entries().asSequence()
                        .filter { !it.isDirectory && UniversalFormatHelper.isSupportedImageFilename(it.name) }
                        .sortedWith { a, b -> FileParserService.naturalCompare(a.name, b.name) }
                        .map { PageSource.ZipEntrySource(it.name, it.size.coerceAtLeast(0L)) }
                        .toList()
                    if (entries.isEmpty()) {
                        zf.close()
                        tempFiles.forEach { it.delete() }
                        throw IllegalStateException("No se encontraron imágenes en \"${manga.title}\".")
                    }
                    ResolvedDocumentHandle(
                        pages = entries,
                        zipFile = zf,
                        tempFilesToDelete = tempFiles
                    )
                } else {
                    val extractDir = File(context.cacheDir, "enhance_extract_${manga.id}_${System.nanoTime()}")
                    val files = UniversalFormatHelper.extractArchiveImagesToDir(
                        archiveFile = sourceFile,
                        format = manga.format,
                        destDir = extractDir,
                        filename = manga.originalFilename
                    )
                    ResolvedDocumentHandle(
                        pages = files.map { PageSource.LocalFileSource(it) },
                        tempDirsToDelete = listOf(extractDir),
                        tempFilesToDelete = tempFiles
                    )
                }
            }

            SupportedFormat.CBR, SupportedFormat.RAR, SupportedFormat.CB7, SupportedFormat.SEVEN_Z -> {
                val extractDir = File(context.cacheDir, "enhance_extract_${manga.id}_${System.nanoTime()}")
                val files = UniversalFormatHelper.extractArchiveImagesToDir(
                    archiveFile = sourceFile,
                    format = manga.format,
                    destDir = extractDir,
                    filename = manga.originalFilename
                )
                ResolvedDocumentHandle(
                    pages = files.map { PageSource.LocalFileSource(it) },
                    tempDirsToDelete = listOf(extractDir),
                    tempFilesToDelete = tempFiles
                )
            }

            SupportedFormat.PDF -> {
                val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                val pages = (0 until renderer.pageCount).map { PageSource.PdfPageSource(it) }
                ResolvedDocumentHandle(
                    pages = pages,
                    pdfRenderer = renderer,
                    pdfFd = pfd,
                    tempFilesToDelete = tempFiles
                )
            }

            else -> {
                tempFiles.forEach { it.delete() }
                throw IllegalArgumentException("Formato no compatible.")
            }
        }
    }

    private data class PageProbe(val w: Int, val h: Int, val bytes: Long, val label: String)

    private fun probeDimensions(
        context: Context,
        handle: ResolvedDocumentHandle,
        src: PageSource,
        pageNumber: Int
    ): PageProbe {
        if (src is PageSource.PdfPageSource) {
            val renderer = handle.pdfRenderer ?: return PageProbe(0, 0, 0L, "Pág. $pageNumber")
            return runCatching {
                renderer.openPage(src.pageIndex).use { page ->
                    PageProbe(page.width, page.height, 0L, "PDF pág. $pageNumber")
                }
            }.getOrDefault(PageProbe(0, 0, 0L, "PDF pág. $pageNumber"))
        }

        val label = when (src) {
            is PageSource.ZipEntrySource -> src.entryName.substringAfterLast('/')
            is PageSource.LocalFileSource -> src.file.name
            is PageSource.SafUriSource -> src.name
            is PageSource.PdfPageSource -> "Pág. $pageNumber"
        }

        val sizeBytes = when (src) {
            is PageSource.ZipEntrySource -> src.byteSize
            is PageSource.LocalFileSource -> src.file.length()
            is PageSource.SafUriSource -> src.byteSize
            is PageSource.PdfPageSource -> 0L
        }

        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            when (src) {
                is PageSource.ZipEntrySource -> {
                    val zf = handle.zipFile
                    val entry = zf?.getEntry(src.entryName)
                    if (zf != null && entry != null) {
                        zf.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, opts) }
                    }
                }
                is PageSource.LocalFileSource -> {
                    FileInputStream(src.file).buffered(16 * 1024).use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                }
                is PageSource.SafUriSource -> {
                    context.contentResolver.openInputStream(src.uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                }
                is PageSource.PdfPageSource -> Unit
            }
        }
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            return PageProbe(opts.outWidth, opts.outHeight, sizeBytes, label)
        }
        return PageProbe(0, 0, sizeBytes, label)
    }

    private fun readRawBytesIfCopyable(
        context: Context,
        handle: ResolvedDocumentHandle,
        src: PageSource
    ): ByteArray? {
        return when (src) {
            is PageSource.ZipEntrySource -> {
                val zf = handle.zipFile ?: return null
                val entry = zf.getEntry(src.entryName) ?: return null
                zf.getInputStream(entry).use { it.readBytes() }
            }
            is PageSource.LocalFileSource -> runCatching { src.file.readBytes() }.getOrNull()
            is PageSource.SafUriSource -> runCatching {
                context.contentResolver.openInputStream(src.uri)?.use { it.readBytes() }
            }.getOrNull()
            is PageSource.PdfPageSource -> null
        }
    }

    private fun decodePageBitmap(
        context: Context,
        handle: ResolvedDocumentHandle,
        src: PageSource,
        maxDecodeDim: Int,
        pdfRenderScale: Float
    ): Bitmap? {
        if (src is PageSource.PdfPageSource) {
            val renderer = handle.pdfRenderer ?: return null
            return runCatching {
                renderer.openPage(src.pageIndex).use { page ->
                    val targetW = (page.width * pdfRenderScale).toInt().coerceIn(520, maxDecodeDim)
                    val targetH = ((targetW.toFloat() / page.width.coerceAtLeast(1)) * page.height).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
        }

        val rawBytes = readRawBytesIfCopyable(context, handle, src) ?: return null
        if (rawBytes.isEmpty()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            var sample = 1
            while (bounds.outWidth / sample > maxDecodeDim || bounds.outHeight / sample > maxDecodeDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) }.getOrNull()
            if (decoded != null) return decoded
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(rawBytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (w > maxDecodeDim || h > maxDecodeDim) {
                        val ratio = maxOf(w.toFloat() / maxDecodeDim, h.toFloat() / maxDecodeDim).coerceAtLeast(1f)
                        decoder.setTargetSize(
                            (w / ratio).toInt().coerceAtLeast(1),
                            (h / ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
        }
        return null
    }

    private data class EncodedImage(val bytes: ByteArray, val ext: String)

    private fun encodeBitmapForArchive(bitmap: Bitmap): EncodedImage {
        val baos = ByteArrayOutputStream(256 * 1024)
        val usePng = bitmap.hasAlpha() && hasMeaningfulAlpha(bitmap)
        if (usePng) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
            return EncodedImage(baos.toByteArray(), "png")
        }
        bitmap.compress(Bitmap.CompressFormat.JPEG, 94, baos)
        return EncodedImage(baos.toByteArray(), "jpg")
    }

    private fun hasMeaningfulAlpha(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val stepX = (w / 12).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if (Color.alpha(bmp.getPixel(x, y)) < 250) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }

    private fun inferEntryExt(src: PageSource, bytes: ByteArray): String {
        if (bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) return "png"
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) return "jpg"
        if (bytes.size >= 12 && bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte()) return "webp"
        val name = when (src) {
            is PageSource.ZipEntrySource -> src.entryName
            is PageSource.LocalFileSource -> src.file.name
            is PageSource.SafUriSource -> src.name
            is PageSource.PdfPageSource -> "page.jpg"
        }
        val ext = name.substringAfterLast('.', "jpg").lowercase()
        return if (ext in setOf("jpg", "jpeg", "png", "webp")) ext else "jpg"
    }

    private fun putStoredZipEntry(zos: ZipOutputStream, entryName: String, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }
        val entry = ZipEntry(entryName).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc.value
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }
}
