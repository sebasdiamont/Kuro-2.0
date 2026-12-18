package com.example.data.web

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import java.util.concurrent.Semaphore
import java.util.zip.CRC32
import kotlin.math.abs

/**
 * Comparación visual perceptual (dHash 64-bit) y huella técnica para deduplicar imágenes
 * idénticas incluso cuando provienen de URLs, parámetros, dominios o nombres distintos,
 * protegiendo páginas distintas de dimensiones o proporciones similares y paneles sólidos.
 */
object ImageVisualHash {

    private val bitmapDecodeSemaphore = Semaphore(
        Runtime.getRuntime().availableProcessors().coerceIn(4, 8)
    )

    data class ExactDuplicateKey(
        val byteCrc32: Long,
        val byteSize: Int,
        val width: Int,
        val height: Int
    )

    data class VisualFingerprint(
        val dHash: Long,
        val width: Int,
        val height: Int,
        val luminanceSpread: Int,
        val byteCrc32: Long,
        val byteSize: Int
    ) {
        val aspectRatio: Float
            get() = if (height > 0) width.toFloat() / height.toFloat() else 0f
    }

    data class DuplicateMatchResult(
        val isDuplicate: Boolean,
        val reason: String = "",
        val hammingDistance: Int = 64
    )

    fun computeFromBytes(bytes: ByteArray, crc32Hint: Long = -1L, knownWidth: Int = 0, knownHeight: Int = 0): VisualFingerprint? {
        if (bytes.isEmpty()) return null
        val crc = if (crc32Hint >= 0L) crc32Hint else computeCrc32(bytes)
        var rawW = knownWidth
        var rawH = knownHeight
        if (rawW <= 0 || rawH <= 0) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
            rawW = bounds.outWidth
            rawH = bounds.outHeight
        }
        if (rawW <= 0 || rawH <= 0) {
            return VisualFingerprint(
                dHash = 0L,
                width = 0,
                height = 0,
                luminanceSpread = 0,
                byteCrc32 = crc,
                byteSize = bytes.size
            )
        }
        val sample = calculateInSampleSize(rawW, rawH, targetMinDim = 32)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        bitmapDecodeSemaphore.acquireUninterruptibly()
        try {
            val decoded = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }.getOrNull() ?: return VisualFingerprint(
                dHash = 0L,
                width = rawW,
                height = rawH,
                luminanceSpread = 0,
                byteCrc32 = crc,
                byteSize = bytes.size
            )

            return try {
                computeFromBitmap(
                    bitmap = decoded,
                    originalWidth = rawW,
                    originalHeight = rawH,
                    byteCrc32 = crc,
                    byteSize = bytes.size
                )
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } finally {
            bitmapDecodeSemaphore.release()
        }
    }

    fun computeFromFile(file: File, crc32Hint: Long = -1L, knownWidth: Int = 0, knownHeight: Int = 0): VisualFingerprint? {
        if (!file.exists() || file.length() <= 0L) return null
        val crc = if (crc32Hint >= 0L) crc32Hint else runCatching { computeFileCrc32(file) }.getOrDefault(-1L)
        var rawW = knownWidth
        var rawH = knownHeight
        if (rawW <= 0 || rawH <= 0) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
            rawW = bounds.outWidth
            rawH = bounds.outHeight
        }
        val fileLen = file.length().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (rawW <= 0 || rawH <= 0) {
            return VisualFingerprint(
                dHash = 0L,
                width = 0,
                height = 0,
                luminanceSpread = 0,
                byteCrc32 = crc,
                byteSize = fileLen
            )
        }
        val sample = calculateInSampleSize(rawW, rawH, targetMinDim = 32)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        bitmapDecodeSemaphore.acquireUninterruptibly()
        try {
            val decoded = runCatching {
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }.getOrNull() ?: return VisualFingerprint(
                dHash = 0L,
                width = rawW,
                height = rawH,
                luminanceSpread = 0,
                byteCrc32 = crc,
                byteSize = fileLen
            )

            return try {
                computeFromBitmap(
                    bitmap = decoded,
                    originalWidth = rawW,
                    originalHeight = rawH,
                    byteCrc32 = crc,
                    byteSize = fileLen
                )
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } finally {
            bitmapDecodeSemaphore.release()
        }
    }

    private fun computeFromBitmap(
        bitmap: Bitmap,
        originalWidth: Int,
        originalHeight: Int,
        byteCrc32: Long,
        byteSize: Int
    ): VisualFingerprint {
        val scaled = if (bitmap.width == 9 && bitmap.height == 8) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        }
        try {
            val w = scaled.width.coerceAtLeast(9)
            val h = scaled.height.coerceAtLeast(8)
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val luma = IntArray(9 * 8)
            var minLuma = 255
            var maxLuma = 0
            for (y in 0 until 8) {
                val rowSrc = y * w
                val rowDst = y * 9
                for (x in 0 until 9) {
                    val px = pixels[rowSrc + x]
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
                    val gray = (299 * r + 587 * g + 114 * b) / 1000
                    luma[rowDst + x] = gray
                    if (gray < minLuma) minLuma = gray
                    if (gray > maxLuma) maxLuma = gray
                }
            }
            var hash = 0L
            for (y in 0 until 8) {
                val rowOffset = y * 9
                for (x in 0 until 8) {
                    if (luma[rowOffset + x] > luma[rowOffset + x + 1]) {
                        val bitIdx = y * 8 + x
                        hash = hash or (1L shl bitIdx)
                    }
                }
            }
            return VisualFingerprint(
                dHash = hash,
                width = originalWidth,
                height = originalHeight,
                luminanceSpread = (maxLuma - minLuma).coerceAtLeast(0),
                byteCrc32 = byteCrc32,
                byteSize = byteSize
            )
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Evalúa si dos huellas corresponden visual o técnicamente a la misma imagen.
     * - Si el CRC32 + tamaño de bytes + dimensiones coinciden, es duplicado exacto.
     * - Para evitar falsos positivos en paneles sólidos/transiciones Webtoon (negro/blanco puro),
     *   solo aplica comparación perceptual dHash cuando ambas imágenes tienen contraste suficiente (spread >= 12),
     *   proporción compatible (|ratioA - ratioB| <= 0.08) y distancia Hamming estricta (<= 3 de 64 bits).
     */
    fun isDuplicate(a: VisualFingerprint, b: VisualFingerprint): DuplicateMatchResult {
        if (a.byteCrc32 >= 0L && b.byteCrc32 >= 0L &&
            a.byteCrc32 == b.byteCrc32 &&
            a.byteSize == b.byteSize &&
            a.width == b.width &&
            a.height == b.height
        ) {
            return DuplicateMatchResult(
                isDuplicate = true,
                reason = "Duplicado técnico exacto (CRC32=${a.byteCrc32}, ${a.width}×${a.height})",
                hammingDistance = 0
            )
        }

        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) {
            return DuplicateMatchResult(isDuplicate = false)
        }

        // Paneles casi planos (ej. separadores negros/blancos en Webtoon) no se comparan por dHash
        if (a.luminanceSpread < 12 || b.luminanceSpread < 12) {
            return DuplicateMatchResult(isDuplicate = false)
        }

        val ratioA = a.aspectRatio
        val ratioB = b.aspectRatio
        if (abs(ratioA - ratioB) > 0.08f) {
            return DuplicateMatchResult(isDuplicate = false)
        }

        val dist = hammingDistance(a.dHash, b.dHash)
        if (dist <= 3) {
            return DuplicateMatchResult(
                isDuplicate = true,
                reason = "Duplicado visual dHash (dist=$dist/64, ${a.width}×${a.height} ≈ ${b.width}×${b.height})",
                hammingDistance = dist
            )
        }
        return DuplicateMatchResult(isDuplicate = false, hammingDistance = dist)
    }

    fun isVisualDuplicateOnly(a: VisualFingerprint, b: VisualFingerprint): DuplicateMatchResult {
        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) {
            return DuplicateMatchResult(isDuplicate = false)
        }
        if (a.luminanceSpread < 12 || b.luminanceSpread < 12) {
            return DuplicateMatchResult(isDuplicate = false)
        }
        if (abs(a.aspectRatio - b.aspectRatio) > 0.08f) {
            return DuplicateMatchResult(isDuplicate = false)
        }
        val dist = hammingDistance(a.dHash, b.dHash)
        if (dist <= 3) {
            return DuplicateMatchResult(
                isDuplicate = true,
                reason = "Duplicado visual dHash (dist=$dist/64, ${a.width}×${a.height} ≈ ${b.width}×${b.height})",
                hammingDistance = dist
            )
        }
        return DuplicateMatchResult(isDuplicate = false, hammingDistance = dist)
    }

    private fun calculateInSampleSize(rawW: Int, rawH: Int, targetMinDim: Int): Int {
        var sample = 1
        var halfW = rawW / 2
        var halfH = rawH / 2
        while (halfW / sample >= targetMinDim && halfH / sample >= targetMinDim) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun computeCrc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    private fun computeFileCrc32(file: File): Long {
        val crc = CRC32()
        val buf = ByteArray(64 * 1024)
        file.inputStream().buffered(64 * 1024).use { inp ->
            var read = inp.read(buf)
            while (read >= 0) {
                if (read > 0) crc.update(buf, 0, read)
                read = inp.read(buf)
            }
        }
        return crc.value
    }
}
