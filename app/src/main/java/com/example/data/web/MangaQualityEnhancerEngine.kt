package com.example.data.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.documentfile.provider.DocumentFile
import com.example.data.ai.AiOutputScale
import com.example.data.ai.AiRamBudgetManager
import com.example.data.ai.AiTileQualityMode
import com.example.data.ai.LocalAiModelSpec
import com.example.data.ai.OnnxSuperResEngine
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.parser.UniversalFormatHelper
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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
    val modelDisplayName: String,
    val activeProvider: String,
    val tilesProcessed: Int,
    val durationMs: Long
)

data class EnhancedMangaResult(
    val updatedOrCreatedManga: MangaItem,
    val replacedOriginal: Boolean,
    val totalPages: Int,
    val enhancedPagesCount: Int,
    val preservedPagesCount: Int,
    val outputFileSize: Long,
    val modelDisplayName: String,
    val activeProvider: String
)

object MangaQualityEnhancerEngine {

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

    private sealed class DecodedPageTask {
        data class PreserveRaw(
            val index: Int,
            val pageNumber: Int,
            val ext: String,
            val bytes: ByteArray
        ) : DecodedPageTask()

        data class InferBitmap(
            val index: Int,
            val pageNumber: Int,
            val bitmap: Bitmap,
            val preferLosslessPng: Boolean
        ) : DecodedPageTask()
    }

    private data class PreparedArchivePage(
        val index: Int,
        val pageNumber: Int,
        val ext: String,
        val bytes: ByteArray,
        val wasEnhanced: Boolean
    )

    suspend fun loadOriginalPreviewBitmap(
        context: Context,
        manga: MangaItem,
        pageNumber: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!manga.format.isMangaFormat) return@withContext null
        openHandle(context, manga).use { handle ->
            if (handle.pages.isEmpty()) return@use null
            val clamped = pageNumber.coerceIn(1, handle.pages.size)
            val src = handle.pages[clamped - 1]
            decodePageBitmap(
                context = context,
                handle = handle,
                src = src,
                maxDecodeDim = 1080,
                pdfRenderScale = 1.4f
            )
        }
    }

    suspend fun renderAiPreviewComparison(
        context: Context,
        manga: MangaItem,
        pageNumber: Int,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode,
        onTileProgress: (doneTiles: Int, totalTiles: Int, providerLabel: String) -> Unit = { _, _, _ -> }
    ): EnhancementPreviewResult = withContext(Dispatchers.IO) {
        val aiProfile = AiRamBudgetManager.resolveProfile(context, tileMode)
        openHandle(context, manga).use { handle ->
            val clamped = pageNumber.coerceIn(1, handle.pages.size.coerceAtLeast(1))
            val src = handle.pages[clamped - 1]
            val (_, _, sizeBytes, _) = probeDimensions(context, handle, src, clamped)

            // Keep preview responsive while honoring user RAM budget for neural block size
            val decodeMax = if (aiProfile.effectiveBudgetMb >= 1536) 1080 else 800
            val srcBmp = decodePageBitmap(
                context = context,
                handle = handle,
                src = src,
                maxDecodeDim = decodeMax,
                pdfRenderScale = 1.4f
            ) ?: throw IllegalStateException("No se pudo decodificar la página $clamped para previsualización.")

            val beforeW = srcBmp.width
            val beforeH = srcBmp.height
            val aiResult = withContext(Dispatchers.Default) {
                OnnxSuperResEngine.upscaleBitmapWithAi(
                    context = context,
                    src = srcBmp,
                    modelSpec = modelSpec,
                    outputScale = outputScale,
                    tileMode = tileMode,
                    maxOutputDimension = aiProfile.maxOutputDimension.coerceAtMost(4096),
                    maxOutputPixels = aiProfile.maxOutputPixels.coerceAtMost(14_000_000L),
                    aiProfileOverride = aiProfile,
                    onTileProgress = onTileProgress
                )
            }
            EnhancementPreviewResult(
                pageNumber = clamped,
                beforeBitmap = srcBmp,
                afterBitmap = aiResult.bitmap,
                beforeWidth = beforeW,
                beforeHeight = beforeH,
                afterWidth = aiResult.bitmap.width,
                afterHeight = aiResult.bitmap.height,
                isLowQuality = BiggerPicsPixelCore.isLowQualityMetrics(beforeW, beforeH, sizeBytes),
                modelDisplayName = modelSpec.displayName,
                activeProvider = aiResult.activeProvider,
                tilesProcessed = aiResult.tilesProcessed,
                durationMs = aiResult.durationMs
            )
        }
    }

    suspend fun enhanceMangaWithAi(
        context: Context,
        manga: MangaItem,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode,
        onlyLowQualityPages: Boolean,
        replaceExisting: Boolean,
        onProgress: (done: Int, total: Int, statusText: String) -> Unit
    ): EnhancedMangaResult = withContext(Dispatchers.IO) {
        if (!manga.format.isMangaFormat) {
            throw IllegalArgumentException("Formato no compatible con superresolución IA.")
        }
        val aiProfile = AiRamBudgetManager.resolveProfile(context, tileMode)
        val maxDecodeDim = aiProfile.maxDecodeDimension
        val maxOutputDim = aiProfile.maxOutputDimension
        val maxOutputPixels = aiProfile.maxOutputPixels

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }

        val canReplace = replaceExisting && manga.storageType == StorageType.INTERNAL
        val targetId = if (canReplace) manga.id else "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val targetTitle = if (canReplace) manga.title else buildAiCopyTitle(manga.title, outputScale)
        val safeBase = targetTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "kuro_ia" }
        val finalCbzFile = File(filesDir, "${targetId}_${safeBase}.cbz")
        val tempCbzFile = File(filesDir, "${finalCbzFile.name}.${System.nanoTime()}.tmp")
        val finalCoverFile = File(coversDir, "${targetId}_cover.jpg")
        val tempCoverFile = File(coversDir, "${targetId}_cover.jpg.tmp")

        openHandle(context, manga).use { handle ->
            val total = handle.pages.size
            if (total == 0) {
                throw IllegalStateException("El archivo no contiene páginas para mejorar.")
            }

            val estimatedBytes = (total.toLong() * 1_100L * 1024L).coerceAtLeast(10L * 1024L * 1024L)
            val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes)
            if (!diskCheck.hasEnoughSpace) {
                throw IOException("Espacio insuficiente para guardar la versión mejorada (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
            }

            var enhancedCount = 0
            var preservedCount = 0
            var firstPageBytes: ByteArray? = null
            val lastProviderLabel = AtomicReference("")
            val writtenCount = AtomicInteger(0)

            try {
                ZipOutputStream(FileOutputStream(tempCbzFile).buffered(256 * 1024)).use { zos ->
                    coroutineScope {
                        val decodedChannel = Channel<DecodedPageTask>(capacity = aiProfile.pagePreloadAhead)
                        val writeQueue = Channel<Deferred<PreparedArchivePage>>(capacity = (aiProfile.pagePreloadAhead + 1).coerceAtLeast(2))
                        val encodeSemaphore = Semaphore(aiProfile.pageEncodeConcurrency)

                        // Stage 1: Bounded IO pre-decoder (keeps ONNX fed without waiting on disk/bitmap decoding)
                        val decodeJob = launch(Dispatchers.IO) {
                            try {
                                for (idx in handle.pages.indices) {
                                    currentCoroutineContext().ensureActive()
                                    val src = handle.pages[idx]
                                    val pageNum = idx + 1
                                    val (w, h, rawLen, _) = probeDimensions(context, handle, src, pageNum)
                                    val isLow = BiggerPicsPixelCore.isLowQualityMetrics(w, h, rawLen)
                                    val shouldEnhance = !onlyLowQualityPages || isLow || src is PageSource.PdfPageSource

                                    if (!shouldEnhance) {
                                        val rawBytes = readRawBytesIfCopyable(context, handle, src)
                                        if (rawBytes != null && rawBytes.isNotEmpty()) {
                                            val ext = inferEntryExt(src, rawBytes)
                                            decodedChannel.send(
                                                DecodedPageTask.PreserveRaw(
                                                    index = idx,
                                                    pageNumber = pageNum,
                                                    ext = ext,
                                                    bytes = rawBytes
                                                )
                                            )
                                            continue
                                        }
                                    }

                                    val decoded = decodePageBitmap(
                                        context = context,
                                        handle = handle,
                                        src = src,
                                        maxDecodeDim = maxDecodeDim,
                                        pdfRenderScale = when (outputScale) {
                                            AiOutputScale.X4_NATIVE, AiOutputScale.X3_NATIVE -> 2.0f
                                            AiOutputScale.X2_FROM_4X -> 1.6f
                                            AiOutputScale.RESTORE_1X -> 1.5f
                                        }
                                    ) ?: throw IllegalStateException("No se pudo decodificar la página $pageNum.")

                                    try {
                                        decodedChannel.send(
                                            DecodedPageTask.InferBitmap(
                                                index = idx,
                                                pageNumber = pageNum,
                                                bitmap = decoded,
                                                preferLosslessPng = false
                                            )
                                        )
                                    } catch (sendErr: Throwable) {
                                        if (!decoded.isRecycled) decoded.recycle()
                                        throw sendErr
                                    }
                                }
                            } finally {
                                decodedChannel.close()
                            }
                        }

                        // Stage 2: Neural ONNX super-resolution + parallel async image compression
                        val inferJob = launch(Dispatchers.Default) {
                            try {
                                for (task in decodedChannel) {
                                    currentCoroutineContext().ensureActive()
                                    when (task) {
                                        is DecodedPageTask.PreserveRaw -> {
                                            writeQueue.send(
                                                CompletableDeferred(
                                                    PreparedArchivePage(
                                                        index = task.index,
                                                        pageNumber = task.pageNumber,
                                                        ext = task.ext,
                                                        bytes = task.bytes,
                                                        wasEnhanced = false
                                                    )
                                                )
                                            )
                                        }
                                        is DecodedPageTask.InferBitmap -> {
                                            val aiResult = try {
                                                OnnxSuperResEngine.upscaleBitmapWithAi(
                                                    context = context,
                                                    src = task.bitmap,
                                                    modelSpec = modelSpec,
                                                    outputScale = outputScale,
                                                    tileMode = tileMode,
                                                    maxOutputDimension = maxOutputDim,
                                                    maxOutputPixels = maxOutputPixels,
                                                    aiProfileOverride = aiProfile,
                                                    onTileProgress = { doneTiles, totalTiles, providerLabel ->
                                                        lastProviderLabel.set(providerLabel)
                                                        val donePages = writtenCount.get()
                                                        onProgress(
                                                            donePages,
                                                            total,
                                                            "IA local pág. ${task.pageNumber}/$total · bloque $doneTiles/$totalTiles"
                                                        )
                                                    }
                                                )
                                            } finally {
                                                if (!task.bitmap.isRecycled) task.bitmap.recycle()
                                            }
                                            lastProviderLabel.set(aiResult.activeProvider)

                                            val encodeDeferred = async(Dispatchers.Default) {
                                                try {
                                                    encodeSemaphore.withPermit {
                                                        val encoded = encodeBitmapForArchive(
                                                            aiResult.bitmap,
                                                            preferLosslessPng = task.preferLosslessPng
                                                        )
                                                        PreparedArchivePage(
                                                            index = task.index,
                                                            pageNumber = task.pageNumber,
                                                            ext = encoded.ext,
                                                            bytes = encoded.bytes,
                                                            wasEnhanced = true
                                                        )
                                                    }
                                                } finally {
                                                    if (!aiResult.bitmap.isRecycled) aiResult.bitmap.recycle()
                                                }
                                            }
                                            writeQueue.send(encodeDeferred)
                                        }
                                    }
                                }
                            } finally {
                                writeQueue.close()
                                // Drain and recycle any unread bitmaps if cancelled mid-stream
                                while (true) {
                                    val leftover = decodedChannel.tryReceive().getOrNull() ?: break
                                    if (leftover is DecodedPageTask.InferBitmap && !leftover.bitmap.isRecycled) {
                                        leftover.bitmap.recycle()
                                    }
                                }
                            }
                        }

                        // Stage 3: Ordered CBZ writer
                        try {
                            for (deferredPage in writeQueue) {
                                val ready = deferredPage.await()
                                currentCoroutineContext().ensureActive()
                                val entryName = String.format(Locale.US, "p_%04d.%s", ready.pageNumber, ready.ext)
                                putStoredZipEntry(zos, entryName, ready.bytes)
                                if (firstPageBytes == null) firstPageBytes = ready.bytes
                                if (ready.wasEnhanced) enhancedCount++ else preservedCount++
                                val doneNow = writtenCount.incrementAndGet()
                                onProgress(
                                    doneNow,
                                    total,
                                    if (ready.wasEnhanced) {
                                        "Página ${ready.pageNumber}/$total mejorada con IA"
                                    } else {
                                        "Página ${ready.pageNumber}/$total conservada en original"
                                    }
                                )
                            }
                            decodeJob.join()
                            inferJob.join()
                        } catch (t: Throwable) {
                            decodeJob.cancel()
                            inferJob.cancel()
                            throw t
                        }
                    }
                }

                if (!tempCbzFile.exists() || tempCbzFile.length() <= 0L) {
                    throw IOException("No se pudo generar el archivo CBZ mejorado con IA.")
                }

                // Generate updated cover thumbnail without touching archive bytes
                firstPageBytes?.let { covBytes ->
                    runCatching {
                        covBytes.inputStream().use { FileParserService.saveBitmapStreamAsJpeg(it, tempCoverFile) }
                    }
                }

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
                val updatedTags = (manga.tags.filterNot {
                    it.equals("HD", ignoreCase = true) || it.equals("IA", ignoreCase = true)
                } + "IA").distinct()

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
                        description = "Superresolución local (${modelSpec.displayName} · ${outputScale.labelEs}) de \"${manga.title}\". $enhancedCount/$total páginas mejoradas.",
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
                    modelDisplayName = modelSpec.displayName,
                    activeProvider = lastProviderLabel.get()
                )
            } catch (t: Throwable) {
                runCatching { tempCbzFile.delete() }
                runCatching { tempCoverFile.delete() }
                throw t
            }
        }
    }

    suspend fun prepareDeviceImagesMangaItem(
        context: Context,
        uris: List<Uri>,
        appendToExisting: MangaItem? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            throw IllegalArgumentException("No se seleccionaron imágenes del dispositivo.")
        }
        val reusingDir = appendToExisting?.let { existing ->
            val path = existing.internalFilePath?.let { File(it) }
            when {
                path != null && path.isDirectory && path.name.startsWith("device_enhancer_") -> path
                path != null && path.isFile && path.parentFile?.name?.startsWith("device_enhancer_") == true -> path.parentFile
                else -> null
            }
        }
        val batchId = reusingDir?.name ?: "device_enhancer_${System.currentTimeMillis()}"
        val destDir = (reusingDir ?: File(context.cacheDir, batchId)).apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val existingFiles = if (reusingDir != null) {
            FileParserService.collectOrderedFolderImages(destDir)
        } else {
            emptyList()
        }
        val startIndex = existingFiles.size
        val copiedFiles = existingFiles.toMutableList()
        var firstDisplayName: String? = existingFiles.firstOrNull()?.nameWithoutExtension
            ?.replace(Regex("^\\d{3}_"), "")
            ?.takeIf { it.isNotBlank() }
        var totalBytes = existingFiles.sumOf { it.length() }

        uris.forEachIndexed { idx, uri ->
            currentCoroutineContext().ensureActive()
            val (rawName, _) = FileParserService.queryUriDisplayNameAndSize(context, uri)
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val cleanBase = rawName.substringBeforeLast('.', rawName)
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(40)
                .ifBlank { "imagen" }
            val extFromName = rawName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "bmp") }
            val ext = extFromName ?: DeviceDownloadExporter.inferExtensionFromMime(mime) ?: "jpg"
            val outFile = File(destDir, String.format(Locale.US, "%03d_%s.%s", startIndex + idx + 1, cleanBase, ext))

            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(outFile).buffered(64 * 1024).use { out -> inp.copyTo(out, 64 * 1024) }
                } ?: false
                outFile.exists() && outFile.length() > 0L
            }.getOrDefault(false)

            if (ok) {
                copiedFiles.add(outFile)
                totalBytes += outFile.length()
                if (firstDisplayName == null) {
                    firstDisplayName = rawName.substringBeforeLast('.', rawName).trim()
                }
            } else {
                runCatching { outFile.delete() }
            }
        }

        if (copiedFiles.isEmpty()) {
            if (reusingDir == null) runCatching { destDir.deleteRecursively() }
            throw IllegalStateException("No se pudieron leer las imágenes seleccionadas del dispositivo.")
        }

        val coverFile = File(coversDir, "${batchId}_cover.jpg")
        if (!coverFile.exists() || reusingDir == null) {
            runCatching {
                copiedFiles.first().inputStream().use { FileParserService.saveBitmapStreamAsJpeg(it, coverFile) }
            }
        }

        val cleanFirst = firstDisplayName?.takeIf { it.isNotBlank() } ?: "Imagen del dispositivo"
        val title = if (copiedFiles.size == 1) cleanFirst else "$cleanFirst (+${copiedFiles.size - 1})"
        val format = if (copiedFiles.size == 1) SupportedFormat.IMAGE else SupportedFormat.FOLDER

        MangaItem(
            id = batchId,
            title = title,
            originalFilename = if (copiedFiles.size == 1) copiedFiles.first().name else "$batchId.cbz",
            author = "Dispositivo",
            description = "${copiedFiles.size} imagen(es) seleccionada(s) desde el dispositivo para super-resolución HD.",
            format = format,
            coverPath = coverFile.takeIf { it.exists() }?.absolutePath.orEmpty(),
            pageCount = copiedFiles.size,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Dispositivo", "Enhancer"),
            readingDirection = ReadingDirection.LTR,
            fileSize = totalBytes,
            storageType = StorageType.INTERNAL,
            internalFilePath = if (copiedFiles.size == 1) copiedFiles.first().absolutePath else destDir.absolutePath,
            isAvailable = true
        )
    }

    suspend fun exportBitmapToDownloads(
        context: Context,
        bitmap: Bitmap,
        baseTitle: String
    ): DeviceExportResult = withContext(Dispatchers.IO) {
        val cleanTitle = DeviceDownloadExporter.sanitizeFilename(
            baseTitle.ifBlank { "Kuro_IA" },
            fallback = "Kuro_IA"
        ).take(80).ifBlank { "Kuro_IA" }
        val encoded = encodeBitmapForArchive(bitmap, preferLosslessPng = false)
        val filename = "${cleanTitle}.${encoded.ext}"
        val mime = DeviceDownloadExporter.guessMimeType(filename)
        DeviceDownloadExporter.saveBytesToDeviceDownloads(
            context = context,
            bytes = encoded.bytes,
            desiredFilename = filename,
            mimeType = mime
        )
    }

    suspend fun exportEnhancedPagesToDownloads(
        context: Context,
        resultManga: MangaItem,
        exportIndividualImages: Boolean,
        archiveExt: String = "cbz"
    ): List<DeviceExportResult> = withContext(Dispatchers.IO) {
        val cleanTitle = DeviceDownloadExporter.sanitizeFilename(
            resultManga.title.ifBlank { "Kuro_HD" },
            fallback = "Kuro_HD"
        ).take(80).ifBlank { "Kuro_HD" }
        val normalizedArchiveExt = if (archiveExt.equals("zip", ignoreCase = true)) "zip" else "cbz"

        if (!exportIndividualImages) {
            val archiveFile = resultManga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isFile && it.length() > 0L }
            if (archiveFile != null && (resultManga.format == SupportedFormat.CBZ || resultManga.format == SupportedFormat.ZIP)) {
                val mime = if (normalizedArchiveExt == "zip") "application/zip" else "application/vnd.comicbook+zip"
                val res = DeviceDownloadExporter.saveStreamToDeviceDownloads(
                    context = context,
                    desiredFilename = "${cleanTitle}.${normalizedArchiveExt}",
                    mimeType = mime
                ) { out ->
                    FileInputStream(archiveFile).buffered(256 * 1024).use { inp ->
                        inp.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES)
                    }
                }
                return@withContext listOf(res)
            }

            // Stream folder/image pages directly into a STORED CBZ/ZIP in Downloads (zero temp file)
            val mime = if (normalizedArchiveExt == "zip") "application/zip" else "application/vnd.comicbook+zip"
            val exportCoroutineContext = currentCoroutineContext()
            val res = DeviceDownloadExporter.saveStreamToDeviceDownloads(
                context = context,
                desiredFilename = "${cleanTitle}.${normalizedArchiveExt}",
                mimeType = mime
            ) { out ->
                ZipOutputStream(out).use { zos ->
                    openHandle(context, resultManga).use { handle ->
                        handle.pages.forEachIndexed { idx, src ->
                            exportCoroutineContext.ensureActive()
                            val raw = readRawBytesIfCopyable(context, handle, src) ?: return@forEachIndexed
                            val ext = inferEntryExt(src, raw)
                            val entryName = String.format(Locale.US, "p_%04d.%s", idx + 1, ext)
                            putStoredZipEntry(zos, entryName, raw)
                        }
                    }
                }
            }
            return@withContext listOf(res)
        }

        // Individual image export: stream each page directly into MediaStore Downloads without temp files
        val exported = mutableListOf<DeviceExportResult>()
        openHandle(context, resultManga).use { handle ->
            handle.pages.forEachIndexed { idx, src ->
                currentCoroutineContext().ensureActive()
                if (src is PageSource.LocalFileSource && src.file.exists() && src.file.length() > 0L) {
                    val ext = src.file.extension.lowercase(Locale.ROOT).takeIf {
                        it in setOf("jpg", "jpeg", "png", "webp")
                    } ?: "jpg"
                    val filename = if (handle.pages.size == 1) {
                        "${cleanTitle}.${ext}"
                    } else {
                        String.format(Locale.US, "%s_p%03d.%s", cleanTitle, idx + 1, ext)
                    }
                    val mime = DeviceDownloadExporter.guessMimeType(filename)
                    exported.add(
                        DeviceDownloadExporter.saveFileToDeviceDownloads(
                            context = context,
                            sourceFile = src.file,
                            desiredFilename = filename,
                            mimeType = mime
                        )
                    )
                } else {
                    val raw = readRawBytesIfCopyable(context, handle, src) ?: return@forEachIndexed
                    val ext = inferEntryExt(src, raw)
                    val filename = if (handle.pages.size == 1) {
                        "${cleanTitle}.${ext}"
                    } else {
                        String.format(Locale.US, "%s_p%03d.%s", cleanTitle, idx + 1, ext)
                    }
                    val mime = DeviceDownloadExporter.guessMimeType(filename)
                    exported.add(
                        DeviceDownloadExporter.saveBytesToDeviceDownloads(
                            context = context,
                            bytes = raw,
                            desiredFilename = filename,
                            mimeType = mime
                        )
                    )
                }
            }
        }
        if (exported.isEmpty()) {
            throw IllegalStateException("No se pudo exportar ninguna imagen mejorada.")
        }
        exported
    }

    private fun buildAiCopyTitle(title: String, scale: AiOutputScale): String {
        val clean = title.trim().ifBlank { "Manga" }
        val suffix = "(${scale.labelEs})"
        return if (clean.contains("(IA", ignoreCase = true) || clean.endsWith("(HD)", ignoreCase = true)) {
            clean
        } else {
            "$clean $suffix"
        }
    }

    private fun inferSourcePrefersLosslessPng(src: PageSource): Boolean {
        val name = when (src) {
            is PageSource.ZipEntrySource -> src.entryName
            is PageSource.LocalFileSource -> src.file.name
            is PageSource.SafUriSource -> src.name
            is PageSource.PdfPageSource -> ""
        }.lowercase(Locale.ROOT)
        return name.endsWith(".png") || name.endsWith(".webp") || name.endsWith(".bmp")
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

        val gpuResult = GlAnimeSuperResRenderer.enhanceBitmapGpu(
            src = softwareSrc,
            config = config,
            maxDimension = maxDimension,
            maxPixels = maxPixels
        )
        if (gpuResult != null) {
            if (softwareSrc !== src && !softwareSrc.isRecycled) {
                softwareSrc.recycle()
            }
            return gpuResult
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
            return synchronized(renderer) {
                runCatching {
                    renderer.openPage(src.pageIndex).use { page ->
                        PageProbe(page.width, page.height, 0L, "PDF pág. $pageNumber")
                    }
                }.getOrDefault(PageProbe(0, 0, 0L, "PDF pág. $pageNumber"))
            }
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
                    if (zf != null) {
                        synchronized(zf) {
                            val entry = zf.getEntry(src.entryName)
                            if (entry != null) {
                                zf.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, opts) }
                            }
                        }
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
                synchronized(zf) {
                    val entry = zf.getEntry(src.entryName) ?: return@synchronized null
                    zf.getInputStream(entry).use { it.readBytes() }
                }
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
            return synchronized(renderer) {
                runCatching {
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

    private fun encodeBitmapForArchive(bitmap: Bitmap, preferLosslessPng: Boolean = false): EncodedImage {
        val baos = ByteArrayOutputStream(256 * 1024)
        val hasAlpha = bitmap.hasAlpha() && hasMeaningfulAlpha(bitmap)
        if (hasAlpha) {
            val webpFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            bitmap.compress(webpFormat, 92, baos)
            return EncodedImage(baos.toByteArray(), "webp")
        }
        if (preferLosslessPng) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
            return EncodedImage(baos.toByteArray(), "png")
        }
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, baos)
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
