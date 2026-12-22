package com.example.data.video

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class VideoCompressionPreset(
    val id: String,
    val labelEs: String,
    val shortLabelEs: String,
    val descriptionEs: String,
    val maxBppHevc: Float,
    val maxBppH264: Float,
    val maxSourceRatio: Float,
    val minBitrateBps: Int,
    val isLosslessMode: Boolean
) {
    HIGH_FIDELITY(
        id = "high_fidelity",
        labelEs = "Alta fidelidad · Sin pérdida visual",
        shortLabelEs = "Alta fidelidad (92%)",
        descriptionEs = "Re-codifica a H.265 (o H.264 compatible) a resolución 100% original. Reduce un 35–65% del peso conservando nitidez y movimiento.",
        maxBppHevc = 0.095f,
        maxBppH264 = 0.145f,
        maxSourceRatio = 0.68f,
        minBitrateBps = 260_000,
        isLosslessMode = false
    ),
    BALANCED(
        id = "balanced",
        labelEs = "Ahorro máximo · Muy alta calidad",
        shortLabelEs = "Ahorro máximo (86%)",
        descriptionEs = "Re-codifica a H.265 eficiente a resolución 100% original. Reduce hasta un 55–80% el peso manteniendo buena claridad y audio AAC limpio.",
        maxBppHevc = 0.060f,
        maxBppH264 = 0.095f,
        maxSourceRatio = 0.45f,
        minBitrateBps = 180_000,
        isLosslessMode = false
    ),
    LOSSLESS(
        id = "lossless",
        labelEs = "Sin pérdida visual (Solo vídeos pesados)",
        shortLabelEs = "Sin pérdida (100%)",
        descriptionEs = "Solo recomprime vídeos con tasa de bits muy alta o códecs antiguos a H.265 transparente. Los vídeos ya eficientes se mantienen intactos.",
        maxBppHevc = 0.135f,
        maxBppH264 = 0.190f,
        maxSourceRatio = 0.78f,
        minBitrateBps = 350_000,
        isLosslessMode = true
    );

    companion object {
        fun fromId(id: String?): VideoCompressionPreset = when (id?.lowercase(Locale.ROOT)?.trim()) {
            "balanced" -> BALANCED
            "lossless" -> LOSSLESS
            else -> HIGH_FIDELITY
        }
    }
}

data class VideoOptimizationResult(
    val updatedVideo: VideoItem,
    val originalBytes: Long,
    val optimizedBytes: Long,
    val skippedAlreadyOptimal: Boolean = false,
    val codecUsed: String = ""
) {
    val bytesSaved: Long get() = (originalBytes - optimizedBytes).coerceAtLeast(0L)
}

private data class VideoProbeInfo(
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val fps: Float,
    val sourceBitrateBps: Long,
    val mimeType: String
)

object VideoStorageOptimizer {

    private const val MIN_SAVINGS_FACTOR = 0.94 // Require >= 6% real disk savings
    private const val MIN_OPTIMIZABLE_BYTES = 512L * 1024L // Skip tiny <512 KB clips
    private const val BLOATED_BPP_THRESHOLD = 0.22f

    suspend fun optimizeVideo(
        context: Context,
        video: VideoItem,
        preset: VideoCompressionPreset,
        onProgress: (percent: Int) -> Unit = {}
    ): Pair<VideoOptimizationResult, File?> = withContext(Dispatchers.IO) {
        if (video.storageMode != VideoStorageMode.INTERNAL) {
            return@withContext VideoOptimizationResult(
                updatedVideo = video,
                originalBytes = video.fileSize,
                optimizedBytes = video.fileSize,
                skippedAlreadyOptimal = true
            ) to null
        }

        val srcPath = video.internalPath
        val srcFile = if (!srcPath.isNullOrBlank()) File(srcPath) else null
        if (srcFile == null || !srcFile.exists() || srcFile.length() <= 0L) {
            throw IOException("El archivo interno de \"${video.title}\" no está disponible.")
        }

        val originalBytes = srcFile.length()
        if (originalBytes < MIN_OPTIMIZABLE_BYTES) {
            return@withContext VideoOptimizationResult(
                updatedVideo = video,
                originalBytes = originalBytes,
                optimizedBytes = originalBytes,
                skippedAlreadyOptimal = true
            ) to null
        }

        val probe = probeVideo(srcFile)
        val pixelsPerSec = (probe.width.coerceAtLeast(320).toLong() *
            probe.height.coerceAtLeast(240).toLong() *
            probe.fps.coerceIn(12f, 60f)).coerceAtLeast(1f)
        val sourceBpp = probe.sourceBitrateBps.toFloat() / pixelsPerSec

        val isAlreadyModernCodec = probe.mimeType.equals(MimeTypes.VIDEO_H265, true) ||
            probe.mimeType.equals("video/av01", true) ||
            probe.mimeType.equals(MimeTypes.VIDEO_VP9, true)

        if (preset.isLosslessMode && isAlreadyModernCodec && sourceBpp <= BLOATED_BPP_THRESHOLD) {
            return@withContext VideoOptimizationResult(
                updatedVideo = video,
                originalBytes = originalBytes,
                optimizedBytes = originalBytes,
                skippedAlreadyOptimal = true
            ) to null
        }
        if (preset.isLosslessMode && sourceBpp <= BLOATED_BPP_THRESHOLD * 0.85f) {
            return@withContext VideoOptimizationResult(
                updatedVideo = video,
                originalBytes = originalBytes,
                optimizedBytes = originalBytes,
                skippedAlreadyOptimal = true
            ) to null
        }

        val workDir = File(context.cacheDir, "kuro_video_opt").apply { mkdirs() }
        val tmpOut = File(workDir, "${video.id}_opt_${System.currentTimeMillis()}.mp4")

        val hevcTargetBps = computeTargetBitrateBps(
            probe = probe,
            pixelsPerSec = pixelsPerSec,
            preset = preset,
            useHevc = true
        )
        val h264TargetBps = computeTargetBitrateBps(
            probe = probe,
            pixelsPerSec = pixelsPerSec,
            preset = preset,
            useHevc = false
        )

        var usedCodec = "H.265"
        var transcodeSucceeded = false

        // Try hardware/default HEVC first, fall back to H.264 if device encoder rejects HEVC
        runCatching {
            transcodeWithMedia3(
                context = context.applicationContext,
                inputFile = srcFile,
                outputFile = tmpOut,
                targetMime = MimeTypes.VIDEO_H265,
                targetBitrateBps = hevcTargetBps,
                onProgress = onProgress
            )
            transcodeSucceeded = true
        }.onFailure {
            if (it is CancellationException) {
                runCatching { tmpOut.delete() }
                throw it
            }
            runCatching { tmpOut.delete() }
            usedCodec = "H.264"
            transcodeWithMedia3(
                context = context.applicationContext,
                inputFile = srcFile,
                outputFile = tmpOut,
                targetMime = MimeTypes.VIDEO_H264,
                targetBitrateBps = h264TargetBps,
                onProgress = onProgress
            )
            transcodeSucceeded = true
        }

        val optimizedBytes = if (transcodeSucceeded && tmpOut.exists()) tmpOut.length() else 0L
        val maxAllowedBytes = (originalBytes * MIN_SAVINGS_FACTOR).toLong()

        if (optimizedBytes <= 0L || optimizedBytes > maxAllowedBytes) {
            runCatching { tmpOut.delete() }
            return@withContext VideoOptimizationResult(
                updatedVideo = video,
                originalBytes = originalBytes,
                optimizedBytes = originalBytes,
                skippedAlreadyOptimal = true,
                codecUsed = usedCodec
            ) to null
        }

        val outProbe = probeVideo(tmpOut)
        val updatedMeta = video.copy(
            fileSize = optimizedBytes,
            durationMs = if (outProbe.durationMs > 0L) outProbe.durationMs else video.durationMs,
            width = if (outProbe.width > 0) outProbe.width else video.width,
            height = if (outProbe.height > 0) outProbe.height else video.height
        )

        VideoOptimizationResult(
            updatedVideo = updatedMeta,
            originalBytes = originalBytes,
            optimizedBytes = optimizedBytes,
            skippedAlreadyOptimal = false,
            codecUsed = usedCodec
        ) to tmpOut
    }

    private fun computeTargetBitrateBps(
        probe: VideoProbeInfo,
        pixelsPerSec: Float,
        preset: VideoCompressionPreset,
        useHevc: Boolean
    ): Int {
        val bppCap = if (useHevc) preset.maxBppHevc else preset.maxBppH264
        val resCapBps = (pixelsPerSec * bppCap).toLong()
        val ratioCapBps = if (probe.sourceBitrateBps > 0L) {
            (probe.sourceBitrateBps * preset.maxSourceRatio).toLong()
        } else {
            resCapBps
        }
        val chosen = minOf(resCapBps, ratioCapBps)
        return chosen.coerceIn(preset.minBitrateBps.toLong(), 12_000_000L).toInt()
    }

    private fun probeVideo(file: File): VideoProbeInfo {
        var width = 0
        var height = 0
        var durationMs = 0L
        var bitrateBps = 0L
        var rotation = 0
        var fps = 30f
        var mimeType = ""

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    mimeType = mime
                    if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        runCatching {
                            fps = fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                        }.onFailure {
                            runCatching { fps = fmt.getFloat(MediaFormat.KEY_FRAME_RATE) }
                        }
                    }
                    if (width <= 0 && fmt.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height <= 0 && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    break
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { extractor.release() }
        }

        if (rotation == 90 || rotation == 270) {
            val tmp = width
            width = height
            height = tmp
        }
        if (bitrateBps <= 0L && durationMs > 0L) {
            bitrateBps = ((file.length() * 8L * 1000L) / durationMs).coerceAtLeast(100_000L)
        }
        if (fps <= 0f) fps = 30f

        return VideoProbeInfo(
            width = width,
            height = height,
            durationMs = durationMs,
            fps = fps.coerceIn(12f, 60f),
            sourceBitrateBps = bitrateBps,
            mimeType = mimeType
        )
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun transcodeWithMedia3(
        context: Context,
        inputFile: File,
        outputFile: File,
        targetMime: String,
        targetBitrateBps: Int,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.Main) {
        if (outputFile.exists()) outputFile.delete()
        val mainHandler = Handler(Looper.getMainLooper())
        val progressHolder = ProgressHolder()

        suspendCancellableCoroutine<Unit> { cont ->
            val encoderSettings = VideoEncoderSettings.Builder()
                .setBitrate(targetBitrateBps)
                .build()
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(encoderSettings)
                .setEnableFallback(true)
                .build()

            var progressRunnable: Runnable? = null
            var transformerRef: Transformer? = null

            fun stopPolling() {
                progressRunnable?.let { mainHandler.removeCallbacks(it) }
                progressRunnable = null
            }

            val transformer = Transformer.Builder(context)
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(targetMime)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        stopPolling()
                        onProgress(100)
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        stopPolling()
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IOException(
                                    exportException.message ?: "Error al comprimir vídeo con Media3",
                                    exportException
                                )
                            )
                        }
                    }
                })
                .build()
            transformerRef = transformer

            val poll = object : Runnable {
                override fun run() {
                    val active = transformerRef ?: return
                    if (!cont.isActive) return
                    val state = active.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    mainHandler.postDelayed(this, 350L)
                }
            }
            progressRunnable = poll

            cont.invokeOnCancellation {
                stopPolling()
                mainHandler.post { runCatching { transformer.cancel() } }
            }

            val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
            val editedItem = EditedMediaItem.Builder(mediaItem).build()
            transformer.start(editedItem, outputFile.absolutePath)
            mainHandler.postDelayed(poll, 350L)
        }
    }
}
