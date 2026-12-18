package com.example.data.web

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import com.example.data.model.MangaItem
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.parser.UniversalFormatHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale
import java.util.TreeMap
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

enum class MangaCompressionPreset(
    val id: String,
    val labelEs: String,
    val shortLabelEs: String,
    val descriptionEs: String,
    val quality: Int,
    val isLossless: Boolean
) {
    HIGH_FIDELITY(
        id = "high_fidelity",
        labelEs = "Alta fidelidad · Sin pérdida visual",
        shortLabelEs = "Alta fidelidad (92%)",
        descriptionEs = "WebP calidad 92 a resolución 100% original. Reduce un 60–85% del peso conservando nitidez y trazo originales.",
        quality = 92,
        isLossless = false
    ),
    BALANCED(
        id = "balanced",
        labelEs = "Ahorro máximo · Muy alta calidad",
        shortLabelEs = "Ahorro máximo (86%)",
        descriptionEs = "WebP calidad 86 a resolución 100% original. Reduce hasta un 75–90% el peso manteniendo textos y tramas limpios.",
        quality = 86,
        isLossless = false
    ),
    LOSSLESS(
        id = "lossless",
        labelEs = "Sin pérdida matemática (WebP Lossless)",
        shortLabelEs = "Sin pérdida (100%)",
        descriptionEs = "Preserva cada píxel exacto (ideal para PNG o BMP). Si una página JPEG ya es más compacta, se mantiene intacta.",
        quality = 100,
        isLossless = true
    );

    companion object {
        fun fromId(id: String?): MangaCompressionPreset = when (id?.lowercase(Locale.ROOT)?.trim()) {
            "balanced" -> BALANCED
            "lossless" -> LOSSLESS
            else -> HIGH_FIDELITY
        }
    }
}

data class OptimizedImageBytesResult(
    val bytes: ByteArray,
    val ext: String,
    val wasOptimized: Boolean,
    val width: Int = 0,
    val height: Int = 0
)

data class MangaOptimizationResult(
    val updatedManga: MangaItem,
    val originalBytes: Long,
    val optimizedBytes: Long,
    val totalPagesProcessed: Int,
    val pagesReencoded: Int,
    val pagesKeptOriginal: Int,
    val skippedAlreadyOptimal: Boolean = false
) {
    val bytesSaved: Long get() = (originalBytes - optimizedBytes).coerceAtLeast(0L)
}

data class StorageCleanupReport(
    val orphanMangaDirsDeleted: Int = 0,
    val orphanFolderDirsDeleted: Int = 0,
    val tempFilesDeleted: Int = 0,
    val bytesFreed: Long = 0L
)

object MangaStorageOptimizer {

    private const val WEBP_MAX_DIMENSION = 16383
    private const val MIN_COMPRESSIBLE_BYTES = 4096
    private const val MIN_SAVINGS_FRACTION = 0.08 // Require >= 8% savings to replace original
    private val imageEncodeCpuSemaphore = Semaphore(
        (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
    )

    fun formatBytesReadable(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    internal fun isAnimatedOrGif(bytes: ByteArray, ext: String): Boolean {
        if (ext.equals("gif", ignoreCase = true)) return true
        return bytes.size >= 6 &&
            bytes[0] == 0x47.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x38.toByte()
    }

    internal fun shouldReplaceWithOptimized(
        originalSize: Int,
        optimizedSize: Int,
        minSavingsFraction: Double = MIN_SAVINGS_FRACTION
    ): Boolean {
        if (originalSize <= 0 || optimizedSize <= 0) return false
        val threshold = (originalSize * (1.0 - minSavingsFraction)).toInt()
        return optimizedSize < threshold && (originalSize - optimizedSize) >= 512
    }

    internal fun remapZipEntryExtension(entryName: String, newExt: String): String {
        val cleanExt = newExt.trimStart('.').lowercase(Locale.ROOT).ifBlank { "webp" }
        val lastSlash = entryName.lastIndexOf('/')
        val dir = if (lastSlash >= 0) entryName.substring(0, lastSlash + 1) else ""
        val file = if (lastSlash >= 0) entryName.substring(lastSlash + 1) else entryName
        val lastDot = file.lastIndexOf('.')
        val base = if (lastDot > 0) file.substring(0, lastDot) else file
        return "$dir$base.$cleanExt"
    }

    private fun recommendCompressionWorkers(context: Context?): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        if (context == null) return cores.coerceIn(4, 6)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMem = runCatching { am?.getMemoryInfo(memInfo); am != null }.getOrDefault(false)
        val lowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false) ||
            (hasMem && memInfo.totalMem / (1024L * 1024L) <= 2800L)
        return if (lowRam) cores.coerceIn(2, 3) else cores.coerceIn(4, 6)
    }

    private fun isLossyVp8Webp(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        return bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte() &&
            bytes[12] == 'V'.code.toByte() &&
            bytes[13] == 'P'.code.toByte() &&
            bytes[14] == '8'.code.toByte() &&
            bytes[15] == ' '.code.toByte()
    }

    private fun isModernCompactCodec(bytes: ByteArray, normalizedExt: String): Boolean {
        if (normalizedExt == "avif" || normalizedExt == "heic" || normalizedExt == "heif" || normalizedExt == "jxl") {
            return true
        }
        if (bytes.size >= 12 &&
            bytes[4] == 0x66.toByte() && bytes[5] == 0x74.toByte() &&
            bytes[6] == 0x79.toByte() && bytes[7] == 0x70.toByte()
        ) {
            val brand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
            if (brand.startsWith("avi") || brand.startsWith("hei") || brand.startsWith("mif")) return true
        }
        return false
    }

    private fun shouldSkipBeforeFullDecode(
        origBytes: ByteArray,
        normalizedExt: String,
        preset: MangaCompressionPreset,
        heavyPagesOnly: Boolean
    ): Boolean {
        if (preset.isLossless) return false
        if (isModernCompactCodec(origBytes, normalizedExt)) return true

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(origBytes, 0, origBytes.size, boundsOpts) }
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) return false
        val pixels = w.toLong() * h.toLong()
        if (pixels <= 0L) return false
        val bpp = origBytes.size.toDouble() / pixels.toDouble()

        val isLossyWebp = isLossyVp8Webp(origBytes)
        if (isLossyWebp && w <= WEBP_MAX_DIMENSION && h <= WEBP_MAX_DIMENSION) {
            val thresholdBpp = if (preset == MangaCompressionPreset.BALANCED) 0.11 else 0.17
            if (bpp <= thresholdBpp) return true
        }

        val isPngOrBmp = normalizedExt == "png" || normalizedExt == "bmp"
        if (heavyPagesOnly) {
            if (isPngOrBmp) {
                return origBytes.size < 240 * 1024 && bpp <= 0.85
            }
            // Fast path for live web downloads: normal JPEGs/WebPs (< 520 KB or already compact bpp)
            // skip expensive full ARGB_8888 decode + software WebP re-encoding so network throughput stays saturated.
            if (origBytes.size >= 1_200 * 1024) return false
            if (origBytes.size < 520 * 1024) return true
            val heavyBpp = if (preset == MangaCompressionPreset.BALANCED) 0.30 else 0.42
            return bpp <= heavyBpp
        }

        // Manual storage optimizer also skips tiny already-efficient JPEGs
        if (!isPngOrBmp && origBytes.size < 160 * 1024 && bpp <= 0.22) {
            return true
        }
        return false
    }

    private class ProgressThrottle(
        private val minIntervalMs: Long = 140L,
        private val delegate: (Int, Int, String) -> Unit
    ) {
        @Volatile
        private var lastEmitMs = 0L

        fun emit(processed: Int, total: Int, detail: String, force: Boolean = false) {
            val now = SystemClock.uptimeMillis()
            if (force || processed <= 0 || processed >= total || (now - lastEmitMs) >= minIntervalMs) {
                lastEmitMs = now
                delegate(processed, total, detail)
            }
        }
    }

    /**
     * Re-encodes an image to high-fidelity WebP (preserving 100% native pixel dimensions)
     * and ONLY keeps the new bytes when it meaningfully reduces size (>= 8% smaller).
     * Never upscales, downscales, or degrades animated GIFs.
     */
    fun optimizeImageBytes(
        origBytes: ByteArray,
        origExt: String,
        preset: MangaCompressionPreset,
        heavyPagesOnly: Boolean = false
    ): OptimizedImageBytesResult {
        val normalizedExt = origExt.trimStart('.').lowercase(Locale.ROOT).ifBlank { "jpg" }
        if (origBytes.size < MIN_COMPRESSIBLE_BYTES ||
            isAnimatedOrGif(origBytes, normalizedExt) ||
            shouldSkipBeforeFullDecode(origBytes, normalizedExt, preset, heavyPagesOnly)
        ) {
            return OptimizedImageBytesResult(origBytes, normalizedExt, wasOptimized = false)
        }

        var bitmap: Bitmap? = null
        imageEncodeCpuSemaphore.acquire()
        try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            bitmap = runCatching {
                BitmapFactory.decodeByteArray(origBytes, 0, origBytes.size, opts)
            }.getOrNull()

            if (bitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bitmap = runCatching {
                    val src = ImageDecoder.createSource(ByteBuffer.wrap(origBytes))
                    ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }.getOrNull()
            }

            val decoded = bitmap ?: return OptimizedImageBytesResult(origBytes, normalizedExt, wasOptimized = false)
            val width = decoded.width
            val height = decoded.height
            if (width <= 0 || height <= 0) {
                return OptimizedImageBytesResult(origBytes, normalizedExt, wasOptimized = false)
            }

            val fitsWebpBounds = width <= WEBP_MAX_DIMENSION && height <= WEBP_MAX_DIMENSION
            val candidate = if (fitsWebpBounds) {
                val out = ByteArrayOutputStream(minOf(origBytes.size, 256 * 1024))
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (preset.isLossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    if (preset.isLossless) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.WEBP
                }
                val outExt = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && preset.isLossless) "png" else "webp"
                val ok = runCatching { decoded.compress(format, preset.quality, out) }.getOrDefault(false)
                if (ok) out.toByteArray() to outExt else null
            } else if (!preset.isLossless) {
                // Ultra-tall stitched webtoon strips (> 16,383 px) exceed libwebp limit -> use high-quality JPEG
                val out = ByteArrayOutputStream(minOf(origBytes.size, 256 * 1024))
                val ok = runCatching { decoded.compress(Bitmap.CompressFormat.JPEG, preset.quality, out) }.getOrDefault(false)
                if (ok) out.toByteArray() to "jpg" else null
            } else {
                null
            }

            if (candidate != null) {
                val (newBytes, newExt) = candidate
                if (shouldReplaceWithOptimized(origBytes.size, newBytes.size)) {
                    return OptimizedImageBytesResult(
                        bytes = newBytes,
                        ext = newExt,
                        wasOptimized = true,
                        width = width,
                        height = height
                    )
                }
            }
            return OptimizedImageBytesResult(
                bytes = origBytes,
                ext = normalizedExt,
                wasOptimized = false,
                width = width,
                height = height
            )
        } catch (_: OutOfMemoryError) {
            return OptimizedImageBytesResult(origBytes, normalizedExt, wasOptimized = false)
        } catch (_: Throwable) {
            return OptimizedImageBytesResult(origBytes, normalizedExt, wasOptimized = false)
        } finally {
            runCatching { bitmap?.recycle() }
            imageEncodeCpuSemaphore.release()
        }
    }

    suspend fun optimizeManga(
        context: Context,
        manga: MangaItem,
        preset: MangaCompressionPreset,
        onProgress: (processedPages: Int, totalPages: Int, detail: String) -> Unit = { _, _, _ -> }
    ): MangaOptimizationResult = withContext(Dispatchers.IO) {
        if (!manga.format.isMangaFormat || manga.format == SupportedFormat.PDF) {
            throw IllegalArgumentException("Este título (${manga.format.displayLabel}) no es un manga de imágenes optimizable.")
        }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }

        when (manga.format) {
            SupportedFormat.FOLDER -> {
                val folder = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
                if (folder != null) {
                    return@withContext optimizeInternalFolder(context, manga, folder, preset, onProgress)
                }
                val treeUriStr = manga.fileUri ?: throw IllegalStateException("Carpeta original no accesible.")
                val copied = FileParserService.importImageFolderFromTreeUri(context, Uri.parse(treeUriStr), StorageType.INTERNAL)
                val destFolder = File(copied.internalFilePath ?: throw IllegalStateException("No se pudo copiar carpeta."))
                val merged = manga.copy(
                    storageType = StorageType.INTERNAL,
                    internalFilePath = destFolder.absolutePath,
                    fileUri = null,
                    isAvailable = true
                )
                return@withContext optimizeInternalFolder(context, merged, destFolder, preset, onProgress)
            }

            SupportedFormat.IMAGE -> {
                val srcFile = resolveReadableArchiveFile(context, manga, filesDir)
                val origSize = srcFile.length()
                val origBytes = srcFile.readBytes()
                val ext = srcFile.extension.ifBlank { "jpg" }
                onProgress(1, 1, "Optimizando imagen...")
                val res = optimizeImageBytes(origBytes, ext, preset)
                if (!res.wasOptimized) {
                    return@withContext MangaOptimizationResult(
                        updatedManga = manga.copy(fileSize = origSize),
                        originalBytes = origSize,
                        optimizedBytes = origSize,
                        totalPagesProcessed = 1,
                        pagesReencoded = 0,
                        pagesKeptOriginal = 1,
                        skippedAlreadyOptimal = true
                    )
                }
                val destFile = if (manga.storageType == StorageType.INTERNAL && !manga.internalFilePath.isNullOrBlank()) {
                    val existing = File(manga.internalFilePath)
                    val base = existing.nameWithoutExtension
                    File(existing.parentFile ?: filesDir, "$base.${res.ext}")
                } else {
                    val safeBase = manga.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "imagen" }
                    File(filesDir, "${manga.id}_${safeBase}.${res.ext}")
                }
                val tmp = File(destFile.parentFile, "${destFile.name}.${System.nanoTime()}.tmp")
                try {
                    FileOutputStream(tmp).use { it.write(res.bytes) }
                    if (tmp.length() <= 0L) throw IOException("Error al escribir imagen optimizada.")
                    if (destFile.exists()) destFile.delete()
                    if (!tmp.renameTo(destFile)) {
                        tmp.copyTo(destFile, overwrite = true)
                        tmp.delete()
                    }
                    if (manga.storageType == StorageType.INTERNAL && manga.internalFilePath != null && manga.internalFilePath != destFile.absolutePath) {
                        runCatching { File(manga.internalFilePath).delete() }
                    }
                } finally {
                    if (tmp.exists()) tmp.delete()
                    if (manga.storageType == StorageType.REFERENCE) runCatching { srcFile.delete() }
                }
                val newName = "${manga.originalFilename.substringBeforeLast('.')}.${res.ext}"
                return@withContext MangaOptimizationResult(
                    updatedManga = manga.copy(
                        originalFilename = newName,
                        fileSize = destFile.length(),
                        storageType = StorageType.INTERNAL,
                        internalFilePath = destFile.absolutePath,
                        fileUri = null,
                        isAvailable = true
                    ),
                    originalBytes = origSize,
                    optimizedBytes = destFile.length(),
                    totalPagesProcessed = 1,
                    pagesReencoded = 1,
                    pagesKeptOriginal = 0
                )
            }

            SupportedFormat.CBZ, SupportedFormat.ZIP -> {
                val srcFile = resolveReadableArchiveFile(context, manga, filesDir)
                val isZip = runCatching { ZipFile(srcFile).use { it.size() >= 0 } }.getOrDefault(false)
                if (isZip) {
                    return@withContext optimizeZipArchive(
                        context = context,
                        manga = manga,
                        sourceZipFile = srcFile,
                        wasTempReferenceCopy = manga.storageType == StorageType.REFERENCE,
                        preset = preset,
                        onProgress = onProgress
                    )
                } else {
                    return@withContext optimizeForeignArchiveToCbz(
                        context = context,
                        manga = manga,
                        sourceArchiveFile = srcFile,
                        wasTempReferenceCopy = manga.storageType == StorageType.REFERENCE,
                        preset = preset,
                        onProgress = onProgress
                    )
                }
            }

            SupportedFormat.CBR, SupportedFormat.RAR, SupportedFormat.CB7, SupportedFormat.SEVEN_Z -> {
                val srcFile = resolveReadableArchiveFile(context, manga, filesDir)
                return@withContext optimizeForeignArchiveToCbz(
                    context = context,
                    manga = manga,
                    sourceArchiveFile = srcFile,
                    wasTempReferenceCopy = manga.storageType == StorageType.REFERENCE,
                    preset = preset,
                    onProgress = onProgress
                )
            }

            else -> throw IllegalArgumentException("Formato no compatible para compresión.")
        }
    }

    private fun resolveReadableArchiveFile(context: Context, manga: MangaItem, filesDir: File): File {
        manga.internalFilePath?.let { path ->
            val f = File(path)
            if (f.exists() && f.isFile && f.length() > 0L) return f
        }
        val uriStr = manga.fileUri ?: throw IllegalStateException("Archivo físico de \"${manga.title}\" no disponible.")
        val tempRef = File(context.cacheDir, "opt_ref_${manga.id}_${System.nanoTime()}.tmp")
        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { inp ->
            FileOutputStream(tempRef).use { out -> inp.copyTo(out) }
        } ?: throw IllegalStateException("No se pudo leer el archivo original de \"${manga.title}\".")
        if (tempRef.length() <= 0L) {
            tempRef.delete()
            throw IllegalStateException("El archivo original está vacío.")
        }
        return tempRef
    }

    private suspend fun optimizeInternalFolder(
        context: Context,
        manga: MangaItem,
        rootDir: File,
        preset: MangaCompressionPreset,
        onProgress: (Int, Int, String) -> Unit
    ): MangaOptimizationResult = withContext(Dispatchers.Default) {
        val imageFiles = FileParserService.collectOrderedFolderImages(rootDir)
        if (imageFiles.isEmpty()) {
            throw IllegalStateException("La carpeta de \"${manga.title}\" no contiene imágenes.")
        }
        val origBytesTotal = FileParserService.directoryByteSize(rootDir)
        val total = imageFiles.size
        val processedCount = AtomicInteger(0)
        val reencodedCount = AtomicInteger(0)
        val keptCount = AtomicInteger(0)
        val nextIndex = AtomicInteger(0)
        val workers = recommendCompressionWorkers(context).coerceAtMost(total)
        val progressThrottle = ProgressThrottle(delegate = onProgress)
        progressThrottle.emit(0, total, "Optimizando $total páginas ($workers hilos)...", force = true)

        coroutineScope {
            List(workers) {
                launch(Dispatchers.Default) {
                    while (true) {
                        coroutineContext.ensureActive()
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= total) break
                        val imgFile = imageFiles[idx]
                        val origBytes = withContext(Dispatchers.IO) {
                            runCatching { imgFile.readBytes() }.getOrNull()
                        }
                        if (origBytes == null || origBytes.isEmpty()) {
                            keptCount.incrementAndGet()
                            val current = processedCount.incrementAndGet()
                            progressThrottle.emit(current, total, "Optimizando página $current/$total...")
                            continue
                        }
                        val origExt = imgFile.extension.ifBlank { "jpg" }
                        val res = optimizeImageBytes(origBytes, origExt, preset)
                        if (res.wasOptimized) {
                            val targetFile = File(imgFile.parentFile, "${imgFile.nameWithoutExtension}.${res.ext}")
                            val wroteOk = withContext(Dispatchers.IO) {
                                val tmp = File(imgFile.parentFile, "${targetFile.name}.${System.nanoTime()}.tmp")
                                val ok = runCatching {
                                    FileOutputStream(tmp).use { it.write(res.bytes) }
                                    tmp.length() > 0L
                                }.getOrDefault(false)
                                if (ok) {
                                    if (targetFile.absolutePath == imgFile.absolutePath) {
                                        imgFile.delete()
                                    }
                                    if (!tmp.renameTo(targetFile)) {
                                        tmp.copyTo(targetFile, overwrite = true)
                                        tmp.delete()
                                    }
                                    if (targetFile.absolutePath != imgFile.absolutePath && imgFile.exists()) {
                                        imgFile.delete()
                                    }
                                    true
                                } else {
                                    tmp.delete()
                                    false
                                }
                            }
                            if (wroteOk) {
                                reencodedCount.incrementAndGet()
                            } else {
                                keptCount.incrementAndGet()
                            }
                        } else {
                            keptCount.incrementAndGet()
                        }
                        val current = processedCount.incrementAndGet()
                        progressThrottle.emit(current, total, "Optimizando página $current/$total (${reencodedCount.get()} WebP)...")
                    }
                }
            }.forEach { it.join() }
        }

        val newBytesTotal = FileParserService.directoryByteSize(rootDir)
        MangaOptimizationResult(
            updatedManga = manga.copy(fileSize = newBytesTotal),
            originalBytes = origBytesTotal,
            optimizedBytes = newBytesTotal,
            totalPagesProcessed = total,
            pagesReencoded = reencodedCount.get(),
            pagesKeptOriginal = keptCount.get(),
            skippedAlreadyOptimal = reencodedCount.get() == 0
        )
    }

    private class RawZipWork(
        val index: Int,
        val entryName: String,
        val rawBytes: ByteArray,
        val isImage: Boolean
    )

    private class EncodedZipWork(
        val index: Int,
        val targetName: String,
        val bytes: ByteArray,
        val storeUncompressed: Boolean,
        val crc: Long,
        val isImage: Boolean,
        val wasOptimized: Boolean
    )

    private suspend fun optimizeZipArchive(
        context: Context,
        manga: MangaItem,
        sourceZipFile: File,
        wasTempReferenceCopy: Boolean,
        preset: MangaCompressionPreset,
        onProgress: (Int, Int, String) -> Unit
    ): MangaOptimizationResult {
        val origSize = sourceZipFile.length()
        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val availBytes = runCatching { StatFs(filesDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        val minRequired = minOf(origSize + 8L * 1024L * 1024L, maxOf(256L * 1024L * 1024L, origSize / 3L))
        if (availBytes < minRequired) {
            if (wasTempReferenceCopy) runCatching { sourceZipFile.delete() }
            throw IOException(
                "Espacio libre insuficiente para reempaquetar (${formatBytesReadable(availBytes)} libres; se recomiendan al menos ${formatBytesReadable(minRequired)})."
            )
        }

        val safeBase = manga.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "manga" }
        val finalDestFile = if (!wasTempReferenceCopy && manga.format == SupportedFormat.CBZ) {
            sourceZipFile
        } else {
            File(filesDir, "${manga.id}_${safeBase}.cbz")
        }
        val tempOutFile = File(filesDir, "${finalDestFile.name}.opt_${System.nanoTime()}.tmp")

        var totalImagePages = 0
        val processedImages = AtomicInteger(0)
        val reencoded = AtomicInteger(0)
        val kept = AtomicInteger(0)
        val seenNames = HashSet<String>()
        val workers = recommendCompressionWorkers(context)
        val progressThrottle = ProgressThrottle(delegate = onProgress)

        try {
            ZipFile(sourceZipFile).use { zf ->
                val allEntries = zf.entries().asSequence().filter { !it.isDirectory }.toList()
                totalImagePages = allEntries.count { UniversalFormatHelper.isSupportedImageFilename(it.name) }
                if (totalImagePages == 0) {
                    throw IllegalStateException("No se encontraron imágenes dentro del archivo.")
                }

                progressThrottle.emit(0, totalImagePages, "Optimizando $totalImagePages páginas ($workers hilos)...", force = true)

                val rawChannel = Channel<RawZipWork>(capacity = workers * 2)
                val encodedChannel = Channel<EncodedZipWork>(capacity = workers * 2)

                coroutineScope {
                    val producerJob = launch(Dispatchers.IO) {
                        try {
                            allEntries.forEachIndexed { index, entry ->
                                ensureActive()
                                val rawBytes = zf.getInputStream(entry).use { it.readBytes() }
                                val isImage = UniversalFormatHelper.isSupportedImageFilename(entry.name)
                                rawChannel.send(RawZipWork(index, entry.name, rawBytes, isImage))
                            }
                        } finally {
                            rawChannel.close()
                        }
                    }

                    val workerJobs = List(workers) {
                        launch(Dispatchers.Default) {
                            for (work in rawChannel) {
                                ensureActive()
                                if (!work.isImage) {
                                    encodedChannel.send(
                                        EncodedZipWork(
                                            index = work.index,
                                            targetName = work.entryName,
                                            bytes = work.rawBytes,
                                            storeUncompressed = false,
                                            crc = 0L,
                                            isImage = false,
                                            wasOptimized = false
                                        )
                                    )
                                    continue
                                }
                                val origExt = work.entryName.substringAfterLast('.', "jpg")
                                val opt = optimizeImageBytes(work.rawBytes, origExt, preset)
                                val rawTargetName = if (opt.wasOptimized) {
                                    remapZipEntryExtension(work.entryName, opt.ext)
                                } else {
                                    work.entryName
                                }
                                val extLower = opt.ext.lowercase(Locale.ROOT)
                                val alreadyCompressed = extLower == "webp" || extLower == "jpg" || extLower == "jpeg" ||
                                    extLower == "png" || extLower == "gif" || extLower == "avif" ||
                                    extLower == "heic" || extLower == "heif" || extLower == "jxl"
                                val crcValue = if (alreadyCompressed) CRC32().apply { update(opt.bytes) }.value else 0L
                                encodedChannel.send(
                                    EncodedZipWork(
                                        index = work.index,
                                        targetName = rawTargetName,
                                        bytes = opt.bytes,
                                        storeUncompressed = alreadyCompressed,
                                        crc = crcValue,
                                        isImage = true,
                                        wasOptimized = opt.wasOptimized
                                    )
                                )
                            }
                        }
                    }

                    val closerJob = launch(Dispatchers.Default) {
                        producerJob.join()
                        workerJobs.forEach { it.join() }
                        encodedChannel.close()
                    }

                    withContext(Dispatchers.IO) {
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(tempOutFile), 2 * 1024 * 1024)).use { zos ->
                            zos.setLevel(1)
                            val pending = TreeMap<Int, EncodedZipWork>()
                            var nextWriteIdx = 0
                            for (done in encodedChannel) {
                                ensureActive()
                                pending[done.index] = done
                                while (true) {
                                    val ready = pending.remove(nextWriteIdx) ?: break
                                    nextWriteIdx++
                                    val uniqueName = deduplicateEntryName(ready.targetName, seenNames)
                                    writeZipEntryPrecomputed(
                                        zos = zos,
                                        entryName = uniqueName,
                                        bytes = ready.bytes,
                                        storeUncompressed = ready.storeUncompressed,
                                        precomputedCrc = ready.crc
                                    )
                                    if (ready.isImage) {
                                        if (ready.wasOptimized) reencoded.incrementAndGet() else kept.incrementAndGet()
                                        val p = processedImages.incrementAndGet()
                                        progressThrottle.emit(
                                            p,
                                            totalImagePages,
                                            "Optimizando página $p/$totalImagePages (${reencoded.get()} WebP)..."
                                        )
                                    }
                                }
                            }
                            while (pending.isNotEmpty()) {
                                val firstKey = pending.firstKey()
                                val ready = pending.remove(firstKey) ?: break
                                val uniqueName = deduplicateEntryName(ready.targetName, seenNames)
                                writeZipEntryPrecomputed(
                                    zos = zos,
                                    entryName = uniqueName,
                                    bytes = ready.bytes,
                                    storeUncompressed = ready.storeUncompressed,
                                    precomputedCrc = ready.crc
                                )
                                if (ready.isImage) {
                                    if (ready.wasOptimized) reencoded.incrementAndGet() else kept.incrementAndGet()
                                    val p = processedImages.incrementAndGet()
                                    progressThrottle.emit(
                                        p,
                                        totalImagePages,
                                        "Optimizando página $p/$totalImagePages (${reencoded.get()} WebP)..."
                                    )
                                }
                            }
                        }
                    }
                    closerJob.join()
                }
            }

            // Validate output zip integrity before committing (O(1) central directory size check)
            val validatedCount = runCatching {
                ZipFile(tempOutFile).use { outZip -> outZip.size() }
            }.getOrDefault(0)

            if (validatedCount < totalImagePages) {
                throw IOException("Verificación fallida del archivo optimizado ($validatedCount/$totalImagePages páginas).")
            }

            val optimizedSize = tempOutFile.length()
            if (!wasTempReferenceCopy && manga.format == SupportedFormat.CBZ && optimizedSize >= (origSize * 0.97).toLong()) {
                tempOutFile.delete()
                return MangaOptimizationResult(
                    updatedManga = manga.copy(fileSize = origSize),
                    originalBytes = origSize,
                    optimizedBytes = origSize,
                    totalPagesProcessed = totalImagePages,
                    pagesReencoded = reencoded.get(),
                    pagesKeptOriginal = kept.get(),
                    skippedAlreadyOptimal = true
                )
            }

            if (finalDestFile.absolutePath == sourceZipFile.absolutePath) {
                val backupDir = sourceZipFile.parentFile ?: filesDir
                val backupOld = File(backupDir, "${sourceZipFile.name}.bak_${System.nanoTime()}")
                val backedUp = sourceZipFile.renameTo(backupOld)
                try {
                    val moved = tempOutFile.renameTo(finalDestFile)
                    if (!moved) {
                        tempOutFile.copyTo(finalDestFile, overwrite = true)
                        tempOutFile.delete()
                    }
                    if (backedUp && backupOld.exists()) backupOld.delete()
                } catch (e: Throwable) {
                    if (backedUp && backupOld.exists() && !finalDestFile.exists()) {
                        runCatching { backupOld.renameTo(finalDestFile) }
                    }
                    throw e
                }
            } else {
                if (finalDestFile.exists()) finalDestFile.delete()
                if (!tempOutFile.renameTo(finalDestFile)) {
                    tempOutFile.copyTo(finalDestFile, overwrite = true)
                    tempOutFile.delete()
                }
                if (!wasTempReferenceCopy && sourceZipFile.exists()) {
                    runCatching { sourceZipFile.delete() }
                }
            }

            val finalName = if (manga.originalFilename.lowercase(Locale.ROOT).endsWith(".cbz")) {
                manga.originalFilename
            } else {
                "${manga.originalFilename.substringBeforeLast('.')}.cbz"
            }

            val updated = manga.copy(
                originalFilename = finalName,
                format = SupportedFormat.CBZ,
                fileSize = finalDestFile.length(),
                storageType = StorageType.INTERNAL,
                internalFilePath = finalDestFile.absolutePath,
                fileUri = null,
                isAvailable = true
            )
            return MangaOptimizationResult(
                updatedManga = updated,
                originalBytes = origSize,
                optimizedBytes = finalDestFile.length(),
                totalPagesProcessed = totalImagePages,
                pagesReencoded = reencoded.get(),
                pagesKeptOriginal = kept.get()
            )
        } finally {
            if (tempOutFile.exists()) runCatching { tempOutFile.delete() }
            if (wasTempReferenceCopy && sourceZipFile.exists()) runCatching { sourceZipFile.delete() }
        }
    }

    private suspend fun optimizeForeignArchiveToCbz(
        context: Context,
        manga: MangaItem,
        sourceArchiveFile: File,
        wasTempReferenceCopy: Boolean,
        preset: MangaCompressionPreset,
        onProgress: (Int, Int, String) -> Unit
    ): MangaOptimizationResult {
        val origSize = sourceArchiveFile.length()
        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val workDir = File(context.cacheDir, "opt_arch_${manga.id}_${System.nanoTime()}")
        val safeBase = manga.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "manga" }
        val destCbz = File(filesDir, "${manga.id}_${safeBase}.cbz")
        val tempOutFile = File(filesDir, "${destCbz.name}.opt_${System.nanoTime()}.tmp")

        val reencoded = AtomicInteger(0)
        val kept = AtomicInteger(0)
        val processedCount = AtomicInteger(0)
        val workers = recommendCompressionWorkers(context)
        val progressThrottle = ProgressThrottle(delegate = onProgress)

        try {
            progressThrottle.emit(0, manga.pageCount.coerceAtLeast(1), "Extrayendo páginas de ${manga.format.displayLabel}...", force = true)
            val extracted = UniversalFormatHelper.extractArchiveImagesToDir(
                archiveFile = sourceArchiveFile,
                format = manga.format,
                destDir = workDir,
                filename = manga.originalFilename
            )
            val total = extracted.size
            val workerCount = workers.coerceAtMost(total.coerceAtLeast(1))
            val nextIdx = AtomicInteger(0)
            val encodedChannel = Channel<EncodedZipWork>(capacity = workerCount * 2)

            coroutineScope {
                val workerJobs = List(workerCount) {
                    launch(Dispatchers.Default) {
                        while (true) {
                            ensureActive()
                            val idx = nextIdx.getAndIncrement()
                            if (idx >= total) break
                            val imgFile = extracted[idx]
                            val origBytes = withContext(Dispatchers.IO) { imgFile.readBytes() }
                            val origExt = imgFile.extension.ifBlank { "jpg" }
                            val opt = optimizeImageBytes(origBytes, origExt, preset)
                            withContext(Dispatchers.IO) { runCatching { imgFile.delete() } }
                            val entryName = String.format(Locale.US, "%04d.%s", idx + 1, opt.ext)
                            val extLower = opt.ext.lowercase(Locale.ROOT)
                            val alreadyCompressed = extLower == "webp" || extLower == "jpg" || extLower == "jpeg" ||
                                extLower == "png" || extLower == "gif" || extLower == "avif" ||
                                extLower == "heic" || extLower == "heif" || extLower == "jxl"
                            val crcVal = if (alreadyCompressed) CRC32().apply { update(opt.bytes) }.value else 0L
                            encodedChannel.send(
                                EncodedZipWork(
                                    index = idx,
                                    targetName = entryName,
                                    bytes = opt.bytes,
                                    storeUncompressed = alreadyCompressed,
                                    crc = crcVal,
                                    isImage = true,
                                    wasOptimized = opt.wasOptimized
                                )
                            )
                        }
                    }
                }
                val closerJob = launch(Dispatchers.Default) {
                    workerJobs.forEach { it.join() }
                    encodedChannel.close()
                }
                withContext(Dispatchers.IO) {
                    ZipOutputStream(BufferedOutputStream(FileOutputStream(tempOutFile), 2 * 1024 * 1024)).use { zos ->
                        zos.setLevel(1)
                        val pending = TreeMap<Int, EncodedZipWork>()
                        var nextWriteIdx = 0
                        for (done in encodedChannel) {
                            ensureActive()
                            pending[done.index] = done
                            while (true) {
                                val ready = pending.remove(nextWriteIdx) ?: break
                                nextWriteIdx++
                                writeZipEntryPrecomputed(
                                    zos = zos,
                                    entryName = ready.targetName,
                                    bytes = ready.bytes,
                                    storeUncompressed = ready.storeUncompressed,
                                    precomputedCrc = ready.crc
                                )
                                if (ready.wasOptimized) reencoded.incrementAndGet() else kept.incrementAndGet()
                                val p = processedCount.incrementAndGet()
                                progressThrottle.emit(p, total, "Optimizando página $p/$total (${reencoded.get()} WebP)...")
                            }
                        }
                        while (pending.isNotEmpty()) {
                            val firstKey = pending.firstKey()
                            val ready = pending.remove(firstKey) ?: break
                            writeZipEntryPrecomputed(
                                zos = zos,
                                entryName = ready.targetName,
                                bytes = ready.bytes,
                                storeUncompressed = ready.storeUncompressed,
                                precomputedCrc = ready.crc
                            )
                            if (ready.wasOptimized) reencoded.incrementAndGet() else kept.incrementAndGet()
                            val p = processedCount.incrementAndGet()
                            progressThrottle.emit(p, total, "Optimizando página $p/$total (${reencoded.get()} WebP)...")
                        }
                    }
                }
                closerJob.join()
            }

            val validatedCount = runCatching {
                ZipFile(tempOutFile).use { outZip -> outZip.size() }
            }.getOrDefault(0)
            if (validatedCount < extracted.size) {
                throw IOException("El CBZ optimizado quedó incompleto ($validatedCount/${extracted.size}).")
            }

            if (destCbz.exists()) destCbz.delete()
            if (!tempOutFile.renameTo(destCbz)) {
                tempOutFile.copyTo(destCbz, overwrite = true)
                tempOutFile.delete()
            }
            if (!wasTempReferenceCopy && sourceArchiveFile.exists() && sourceArchiveFile.absolutePath != destCbz.absolutePath) {
                runCatching { sourceArchiveFile.delete() }
            }

            val finalName = "${manga.originalFilename.substringBeforeLast('.')}.cbz"
            return MangaOptimizationResult(
                updatedManga = manga.copy(
                    originalFilename = finalName,
                    format = SupportedFormat.CBZ,
                    fileSize = destCbz.length(),
                    storageType = StorageType.INTERNAL,
                    internalFilePath = destCbz.absolutePath,
                    fileUri = null,
                    isAvailable = true
                ),
                originalBytes = origSize,
                optimizedBytes = destCbz.length(),
                totalPagesProcessed = total,
                pagesReencoded = reencoded.get(),
                pagesKeptOriginal = kept.get()
            )
        } finally {
            if (tempOutFile.exists()) runCatching { tempOutFile.delete() }
            if (workDir.exists()) runCatching { workDir.deleteRecursively() }
            if (wasTempReferenceCopy && sourceArchiveFile.exists()) runCatching { sourceArchiveFile.delete() }
        }
    }

    private fun deduplicateEntryName(rawName: String, seenNames: MutableSet<String>): String {
        if (seenNames.add(rawName)) return rawName
        val lastDot = rawName.lastIndexOf('.')
        val stem = if (lastDot > 0) rawName.substring(0, lastDot) else rawName
        val ext = if (lastDot > 0) rawName.substring(lastDot) else ""
        var counter = 2
        while (true) {
            val candidate = "${stem}_$counter$ext"
            if (seenNames.add(candidate)) return candidate
            counter++
        }
    }

    private fun writeZipEntryPrecomputed(
        zos: ZipOutputStream,
        entryName: String,
        bytes: ByteArray,
        storeUncompressed: Boolean,
        precomputedCrc: Long
    ) {
        val entry = ZipEntry(entryName)
        if (storeUncompressed) {
            val crc = if (precomputedCrc != 0L || bytes.isEmpty()) precomputedCrc else CRC32().apply { update(bytes) }.value
            entry.method = ZipEntry.STORED
            entry.size = bytes.size.toLong()
            entry.compressedSize = bytes.size.toLong()
            entry.crc = crc
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun isCleanableCacheEntry(name: String, protectedMangaIds: Set<String>): Boolean {
        if (name == "coil_image_cache" ||
            name == "image_cache" ||
            name == "coil3_disk_cache" ||
            name == "kuro_direct_extract" ||
            name == "kuro_web_chunks" ||
            name == "kuro_web_downloads" ||
            name == "kuro_converted_epub" ||
            name == "kuro_favicons" ||
            name == "kuro_litertlm_cache" ||
            name == "kuro_aichat_litertlm_cache" ||
            name == "doc_translate_portal" ||
            name == "kuro_web_translator" ||
            name == "doc_translate_src" ||
            name == "portal_raw_captures" ||
            name == "vault_restore_stage" ||
            name == "kuro_vault_open" ||
            name == "editor_filmstrip" ||
            name == "editor_thumbs" ||
            name == "WebView"
        ) return true

        if (name.startsWith("kuro_archive_")) {
            val mId = name.removePrefix("kuro_archive_")
            return mId !in protectedMangaIds
        }
        if (name.startsWith("epub_") && !name.startsWith("epub_tmp_")) {
            val mId = name.removePrefix("epub_")
            return mId !in protectedMangaIds
        }

        return name.startsWith("probe_arch_") ||
            name.startsWith("parse_") ||
            name.startsWith("kuro_local_stage_") ||
            name.startsWith("opt_arch_") ||
            name.startsWith("opt_ref_") ||
            name.startsWith("epub_tmp_") ||
            name.startsWith("conv_src_") ||
            name.startsWith("lang_probe_") ||
            name.startsWith("kuro_tmp_") ||
            name.startsWith("web_extract_") ||
            name.startsWith("img_stage_") ||
            name.startsWith("portal_http_") ||
            (name.startsWith("read_") && name.endsWith(".tmp")) ||
            name.endsWith(".tmp") ||
            name.endsWith(".part")
    }

    private fun webViewHttpCacheDirs(context: Context): List<File> {
        val dataRoot = context.filesDir.parentFile ?: return emptyList()
        val webViewRoot = File(dataRoot, "app_webview")
        if (!webViewRoot.exists()) return emptyList()
        return listOf(
            File(webViewRoot, "Cache"),
            File(webViewRoot, "Default/Cache"),
            File(webViewRoot, "Default/Code Cache"),
            File(webViewRoot, "Default/Service Worker/CacheStorage")
        ).filter { it.exists() }
    }

    /**
     * Measures residual staging folders (e.g. `filesDir/Manga/` leftover after CBZ creation),
     * unreferenced `kuro_folders/` / `kuro_files/` / `kuro_covers/` orphans, `.tmp` staging archives,
     * extracted archive folders (`kuro_archive_*`), and app/WebView/Coil caches.
     */
    fun estimateResidualStorageBytes(
        context: Context,
        activeMangas: List<MangaItem>,
        activeTasks: List<BackgroundBookTask>,
        activeSeries: List<Series> = emptyList(),
        protectedMangaIds: Set<String> = emptySet()
    ): Long {
        val referencedPaths = activeMangas.mapNotNull { m ->
            m.internalFilePath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        }.toSet()
        val referencedCoverPaths = buildSet {
            activeMangas.mapNotNullTo(this) { m ->
                m.coverPath.takeIf { it.isNotBlank() }?.let { runCatching { File(it).canonicalPath }.getOrNull() }
            }
            activeSeries.mapNotNullTo(this) { s ->
                s.coverPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).canonicalPath }.getOrNull() }
            }
        }
        val liveTaskPaths = activeTasks
            .filter {
                it.status == BackgroundTaskStatus.RUNNING ||
                    it.status == BackgroundTaskStatus.QUEUED ||
                    it.status == BackgroundTaskStatus.PAUSED
            }
            .mapNotNull { it.mangaOutputRootPath?.let { p -> runCatching { File(p).canonicalPath }.getOrNull() } }
            .toSet()
        val recentCutoff = System.currentTimeMillis() - 5L * 60L * 1000L

        var totalBytes = 0L

        val mangaStagingRoot = File(context.filesDir, "Manga")
        if (mangaStagingRoot.exists() && mangaStagingRoot.isDirectory) {
            mangaStagingRoot.listFiles()?.forEach { child ->
                val cp = runCatching { child.canonicalPath }.getOrNull() ?: child.absolutePath
                if (cp !in referencedPaths && cp !in liveTaskPaths) {
                    totalBytes += FileParserService.directoryByteSize(child)
                }
            }
        }

        val kuroFolders = File(context.filesDir, "kuro_folders")
        if (kuroFolders.exists() && kuroFolders.isDirectory) {
            kuroFolders.listFiles()?.forEach { child ->
                val cp = runCatching { child.canonicalPath }.getOrNull() ?: child.absolutePath
                if (cp !in referencedPaths && cp !in liveTaskPaths) {
                    totalBytes += FileParserService.directoryByteSize(child)
                }
            }
        }

        val kuroFiles = File(context.filesDir, "kuro_files")
        if (kuroFiles.exists() && kuroFiles.isDirectory) {
            kuroFiles.listFiles()?.forEach { f ->
                val cp = runCatching { f.canonicalPath }.getOrNull() ?: f.absolutePath
                val isTempFile = f.isFile && (f.name.contains(".tmp") || f.name.contains(".bak_") || f.name.endsWith(".part"))
                val isOrphanFile = cp !in referencedPaths && cp !in liveTaskPaths && liveTaskPaths.isEmpty() && f.lastModified() < recentCutoff
                if (isTempFile || isOrphanFile) {
                    totalBytes += FileParserService.directoryByteSize(f)
                }
            }
        }

        val kuroCovers = File(context.filesDir, "kuro_covers")
        if (kuroCovers.exists() && kuroCovers.isDirectory) {
            kuroCovers.listFiles()?.forEach { f ->
                val cp = runCatching { f.canonicalPath }.getOrNull() ?: f.absolutePath
                if (cp !in referencedCoverPaths && liveTaskPaths.isEmpty() && f.lastModified() < recentCutoff) {
                    totalBytes += FileParserService.directoryByteSize(f)
                }
            }
        }

        val buildResume = File(context.filesDir, "kuro_build_resume")
        if (buildResume.exists() && liveTaskPaths.isEmpty()) {
            totalBytes += FileParserService.directoryByteSize(buildResume)
        }

        val epubCache = File(context.filesDir, "kuro_epub_cache")
        if (epubCache.exists()) {
            totalBytes += FileParserService.directoryByteSize(epubCache)
        }

        val videoStaging = File(context.filesDir, "kuro_videos/staging")
        if (videoStaging.exists() && videoStaging.lastModified() < recentCutoff) {
            totalBytes += FileParserService.directoryByteSize(videoStaging)
        }

        val musicStaging = File(context.filesDir, "kuro_music/staging")
        if (musicStaging.exists() && musicStaging.lastModified() < recentCutoff) {
            totalBytes += FileParserService.directoryByteSize(musicStaging)
        }

        context.cacheDir?.listFiles()?.forEach { entry ->
            if (isCleanableCacheEntry(entry.name, protectedMangaIds)) {
                totalBytes += FileParserService.directoryByteSize(entry)
            }
        }

        webViewHttpCacheDirs(context).forEach { wvCache ->
            totalBytes += FileParserService.directoryByteSize(wvCache)
        }

        return totalBytes
    }

    /**
     * Safely removes ONLY unreferenced staging directories, orphaned library/cover remnants,
     * and app/WebView/extraction caches. Never deletes active/paused download folders or files
     * referenced by any library item, downloaded music/video, AI models, or the Private Vault.
     */
    fun cleanOrphanTempAndStagingStorage(
        context: Context,
        activeMangas: List<MangaItem>,
        activeTasks: List<BackgroundBookTask>,
        activeSeries: List<Series> = emptyList(),
        protectedMangaIds: Set<String> = emptySet()
    ): StorageCleanupReport {
        val referencedPaths = activeMangas.mapNotNull { m ->
            m.internalFilePath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        }.toSet()
        val referencedCoverPaths = buildSet {
            activeMangas.mapNotNullTo(this) { m ->
                m.coverPath.takeIf { it.isNotBlank() }?.let { runCatching { File(it).canonicalPath }.getOrNull() }
            }
            activeSeries.mapNotNullTo(this) { s ->
                s.coverPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).canonicalPath }.getOrNull() }
            }
        }
        val liveTaskPaths = activeTasks
            .filter {
                it.status == BackgroundTaskStatus.RUNNING ||
                    it.status == BackgroundTaskStatus.QUEUED ||
                    it.status == BackgroundTaskStatus.PAUSED
            }
            .mapNotNull { it.mangaOutputRootPath?.let { p -> runCatching { File(p).canonicalPath }.getOrNull() } }
            .toSet()
        val recentCutoff = System.currentTimeMillis() - 5L * 60L * 1000L

        var mangaDirsDeleted = 0
        var folderDirsDeleted = 0
        var tempDeleted = 0
        var bytesFreed = 0L

        val mangaStagingRoot = File(context.filesDir, "Manga")
        if (mangaStagingRoot.exists() && mangaStagingRoot.isDirectory) {
            mangaStagingRoot.listFiles()?.forEach { child ->
                val cp = runCatching { child.canonicalPath }.getOrNull() ?: child.absolutePath
                if (cp !in referencedPaths && cp !in liveTaskPaths) {
                    val size = FileParserService.directoryByteSize(child)
                    if (runCatching { child.deleteRecursively() }.getOrDefault(false)) {
                        mangaDirsDeleted++
                        bytesFreed += size
                    }
                }
            }
        }

        val kuroFolders = File(context.filesDir, "kuro_folders")
        if (kuroFolders.exists() && kuroFolders.isDirectory) {
            kuroFolders.listFiles()?.forEach { child ->
                val cp = runCatching { child.canonicalPath }.getOrNull() ?: child.absolutePath
                if (cp !in referencedPaths && cp !in liveTaskPaths) {
                    val size = FileParserService.directoryByteSize(child)
                    if (runCatching { child.deleteRecursively() }.getOrDefault(false)) {
                        folderDirsDeleted++
                        bytesFreed += size
                    }
                }
            }
        }

        val kuroFiles = File(context.filesDir, "kuro_files")
        if (kuroFiles.exists() && kuroFiles.isDirectory) {
            kuroFiles.listFiles()?.forEach { f ->
                val cp = runCatching { f.canonicalPath }.getOrNull() ?: f.absolutePath
                val isTempFile = f.isFile && (f.name.contains(".tmp") || f.name.contains(".bak_") || f.name.endsWith(".part"))
                val isOrphanFile = cp !in referencedPaths && cp !in liveTaskPaths && liveTaskPaths.isEmpty() && f.lastModified() < recentCutoff
                if (isTempFile || isOrphanFile) {
                    val size = FileParserService.directoryByteSize(f)
                    if (runCatching { f.deleteRecursively() }.getOrDefault(false)) {
                        tempDeleted++
                        bytesFreed += size
                    }
                }
            }
        }

        val kuroCovers = File(context.filesDir, "kuro_covers")
        if (kuroCovers.exists() && kuroCovers.isDirectory) {
            kuroCovers.listFiles()?.forEach { f ->
                val cp = runCatching { f.canonicalPath }.getOrNull() ?: f.absolutePath
                if (cp !in referencedCoverPaths && liveTaskPaths.isEmpty() && f.lastModified() < recentCutoff) {
                    val size = FileParserService.directoryByteSize(f)
                    if (runCatching { f.deleteRecursively() }.getOrDefault(false)) {
                        tempDeleted++
                        bytesFreed += size
                    }
                }
            }
        }

        val buildResume = File(context.filesDir, "kuro_build_resume")
        if (buildResume.exists() && liveTaskPaths.isEmpty()) {
            val size = FileParserService.directoryByteSize(buildResume)
            if (runCatching { buildResume.deleteRecursively() }.getOrDefault(false)) {
                tempDeleted++
                bytesFreed += size
            }
        }

        val epubCache = File(context.filesDir, "kuro_epub_cache")
        if (epubCache.exists()) {
            val size = FileParserService.directoryByteSize(epubCache)
            if (runCatching { epubCache.deleteRecursively() }.getOrDefault(false)) {
                tempDeleted++
                bytesFreed += size
            }
        }

        val videoStaging = File(context.filesDir, "kuro_videos/staging")
        if (videoStaging.exists() && videoStaging.lastModified() < recentCutoff) {
            val size = FileParserService.directoryByteSize(videoStaging)
            videoStaging.listFiles()?.forEach { f -> runCatching { f.deleteRecursively() } }
            if (size > 0L) {
                tempDeleted++
                bytesFreed += size
            }
        }

        val musicStaging = File(context.filesDir, "kuro_music/staging")
        if (musicStaging.exists() && musicStaging.lastModified() < recentCutoff) {
            val size = FileParserService.directoryByteSize(musicStaging)
            musicStaging.listFiles()?.forEach { f -> runCatching { f.deleteRecursively() } }
            if (size > 0L) {
                tempDeleted++
                bytesFreed += size
            }
        }

        context.cacheDir?.listFiles()?.forEach { entry ->
            if (isCleanableCacheEntry(entry.name, protectedMangaIds)) {
                val size = FileParserService.directoryByteSize(entry)
                if (runCatching { entry.deleteRecursively() }.getOrDefault(false)) {
                    tempDeleted++
                    bytesFreed += size
                }
            }
        }

        webViewHttpCacheDirs(context).forEach { wvCache ->
            val size = FileParserService.directoryByteSize(wvCache)
            if (runCatching { wvCache.deleteRecursively() }.getOrDefault(false)) {
                tempDeleted++
                bytesFreed += size
            }
        }

        return StorageCleanupReport(
            orphanMangaDirsDeleted = mangaDirsDeleted,
            orphanFolderDirsDeleted = folderDirsDeleted,
            tempFilesDeleted = tempDeleted,
            bytesFreed = bytesFreed
        )
    }
}
