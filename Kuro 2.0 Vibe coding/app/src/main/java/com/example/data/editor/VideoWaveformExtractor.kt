package com.example.data.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

data class ProbedMediaAsset(
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val thumbnailPath: String?,
    val waveformSamples: List<Float>
)

object VideoWaveformExtractor {

    suspend fun probeMediaAsset(
        context: Context,
        uri: Uri,
        kind: EditorClipKind
    ): ProbedMediaAsset = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri)
        when (kind) {
            EditorClipKind.IMAGE -> {
                val (w, h) = decodeImageDimensions(context, uri)
                val thumbPath = cacheImageThumbnail(context, uri)
                ProbedMediaAsset(
                    displayName = displayName,
                    durationMs = 5000L,
                    width = w,
                    height = h,
                    thumbnailPath = thumbPath,
                    waveformSamples = emptyList()
                )
            }
            EditorClipKind.AUDIO -> {
                val durationMs = extractDurationMs(context, uri).coerceAtLeast(1000L)
                val waveform = extractWaveformSamples(context, uri, sampleCount = 72)
                ProbedMediaAsset(
                    displayName = displayName,
                    durationMs = durationMs,
                    width = 1920,
                    height = 1080,
                    thumbnailPath = null,
                    waveformSamples = waveform
                )
            }
            else -> {
                var durationMs = 5000L
                var width = 1920
                var height = 1080
                var thumbPath: String? = null
                val retriever = MediaMetadataRetriever()
                runCatching {
                    setDataSourceSafe(retriever, context, uri)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.coerceAtLeast(500L) ?: 5000L
                    val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        ?.toIntOrNull() ?: 1920
                    val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        ?.toIntOrNull() ?: 1080
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                        ?.toIntOrNull() ?: 0
                    if (rot == 90 || rot == 270) {
                        width = rawH
                        height = rawW
                    } else {
                        width = rawW
                        height = rawH
                    }
                    val frame = retriever.getFrameAtTime(
                        minOf(500_000L, (durationMs * 1000L) / 3L),
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    if (frame != null) {
                        thumbPath = saveBitmapThumb(context, frame, "vid_thumb_${uri.toString().hashCode()}")
                        frame.recycle()
                    }
                }
                runCatching { retriever.release() }
                val waveform = extractWaveformSamples(context, uri, sampleCount = 64)
                ProbedMediaAsset(
                    displayName = displayName,
                    durationMs = durationMs,
                    width = width.coerceAtLeast(160),
                    height = height.coerceAtLeast(160),
                    thumbnailPath = thumbPath,
                    waveformSamples = waveform
                )
            }
        }
    }

    suspend fun extractFilmstripPaths(
        context: Context,
        uriString: String,
        trimStartMs: Long,
        trimEndMs: Long,
        count: Int = 6
    ): List<String> = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "editor_filmstrip").apply { mkdirs() }
        val key = "${uriString.hashCode()}_${trimStartMs}_${trimEndMs}_$count"
        val out = mutableListOf<String>()
        val existing = (0 until count).map { idx -> File(cacheDir, "${key}_$idx.jpg") }
        if (existing.all { it.exists() && it.length() > 0L }) {
            return@withContext existing.map { it.absolutePath }
        }
        val retriever = MediaMetadataRetriever()
        val uri = parseUriOrFile(uriString)
        runCatching {
            setDataSourceSafe(retriever, context, uri)
            val span = (trimEndMs - trimStartMs).coerceAtLeast(250L)
            for (i in 0 until count) {
                val targetFile = existing[i]
                if (!targetFile.exists()) {
                    val timeUs = (trimStartMs + (span * i) / count.coerceAtLeast(1)) * 1000L
                    val bmp = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (bmp != null) {
                        val scaled = scaleBitmapMax(bmp, 160)
                        FileOutputStream(targetFile).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 72, fos)
                        }
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                    }
                }
                if (targetFile.exists()) {
                    out.add(targetFile.absolutePath)
                }
            }
        }
        runCatching { retriever.release() }
        out
    }

    fun extractWaveformSamples(
        context: Context,
        uri: Uri,
        sampleCount: Int = 64
    ): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            setExtractorSourceSafe(extractor, context, uri)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return emptyList()

            extractor.selectTrack(audioTrackIndex)
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1_000_000L)
            } else 10_000_000L
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }

            val peaks = FloatArray(sampleCount)
            val stepUs = max(120_000L, durationUs / sampleCount.coerceAtLeast(1))
            val info = MediaCodec.BufferInfo()

            for (bucket in 0 until sampleCount) {
                val targetUs = (bucket * stepUs).coerceAtMost(durationUs)
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()
                var maxAmp = 0
                var iterations = 0
                var sawOutput = false
                while (iterations < 12 && !sawOutput) {
                    iterations++
                    val inIdx = codec.dequeueInputBuffer(4_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 4_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 1) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val step = max(1, shortBuf.remaining() / 64)
                            var p = 0
                            while (p < shortBuf.remaining()) {
                                val v = abs(shortBuf.get(p).toInt())
                                if (v > maxAmp) maxAmp = v
                                p += step
                            }
                            sawOutput = true
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        // continue loop briefly
                    }
                }
                peaks[bucket] = (maxAmp / 32767f).coerceIn(0.06f, 1f)
            }
            val maxPeak = peaks.maxOrNull()?.coerceAtLeast(0.15f) ?: 1f
            peaks.map { (it / maxPeak).coerceIn(0.08f, 1f) }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun extractDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            setDataSourceSafe(retriever, context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
        } catch (_: Throwable) {
            5000L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Spectral/energy onset peak detector that identifies musical beats along an audio/video clip
     * using an adaptive sliding local energy mean + minimum refractory distance (240ms).
     */
    fun detectBeatMarkers(
        samples: List<Float>,
        durationMs: Long,
        startOffsetMs: Long = 0L
    ): List<Long> {
        if (samples.size < 6 || durationMs <= 400L) return emptyList()
        val window = 4
        val beats = mutableListOf<Long>()
        var lastBeatMs = -1000L
        val stepMs = durationMs.toFloat() / samples.size.toFloat()
        for (i in 1 until samples.lastIndex) {
            val prev = samples[i - 1]
            val cur = samples[i]
            val next = samples[i + 1]
            if (cur >= prev && cur > next) {
                val from = (i - window).coerceAtLeast(0)
                val to = (i + window).coerceAtMost(samples.lastIndex)
                var sum = 0f
                for (j in from..to) sum += samples[j]
                val localMean = sum / (to - from + 1).toFloat()
                val flux = cur - prev
                if (cur > localMean * 1.18f || flux > 0.22f) {
                    val timeMs = startOffsetMs + (i * stepMs).toLong()
                    if (timeMs - lastBeatMs >= 240L) {
                        beats.add(timeMs)
                        lastBeatMs = timeMs
                    }
                }
            }
        }
        return beats
    }

    private fun decodeImageDimensions(context: Context, uri: Uri): Pair<Int, Int> {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            (opts.outWidth.takeIf { it > 0 } ?: 1080) to (opts.outHeight.takeIf { it > 0 } ?: 1080)
        }.getOrDefault(1080 to 1080)
    }

    private fun cacheImageThumbnail(context: Context, uri: Uri): String? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            val path = saveBitmapThumb(context, bmp, "img_thumb_${uri.toString().hashCode()}")
            bmp.recycle()
            path
        }.getOrNull()
    }

    private fun saveBitmapThumb(context: Context, bitmap: Bitmap, name: String): String {
        val dir = File(context.cacheDir, "editor_thumbs").apply { mkdirs() }
        val file = File(dir, "$name.jpg")
        val scaled = scaleBitmapMax(bitmap, 280)
        FileOutputStream(file).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, fos)
        }
        if (scaled !== bitmap) scaled.recycle()
        return file.absolutePath
    }

    private fun scaleBitmapMax(src: Bitmap, maxEdge: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxEdge && h <= maxEdge) return src
        val ratio = maxEdge.toFloat() / max(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(16),
            (h * ratio).toInt().coerceAtLeast(16),
            true
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return File(uri.path.orEmpty()).name.ifBlank { "Clip" }
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx).orEmpty().ifBlank { "Clip" }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Clip" } ?: "Clip"
    }

    fun parseUriOrFile(raw: String): Uri {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("/")) Uri.fromFile(File(trimmed)) else Uri.parse(trimmed)
    }

    private fun setDataSourceSafe(retriever: MediaMetadataRetriever, context: Context, uri: Uri) {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            retriever.setDataSource(uri.path)
        } else {
            retriever.setDataSource(context, uri)
        }
    }

    private fun setExtractorSourceSafe(extractor: MediaExtractor, context: Context, uri: Uri) {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            extractor.setDataSource(uri.path!!)
        } else {
            extractor.setDataSource(context, uri, null)
        }
    }
}
