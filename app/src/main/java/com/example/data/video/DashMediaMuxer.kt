package com.example.data.video

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Muxes separate DASH video + audio tracks locally into a single playable MP4 container.
 * 1. Fast path: Android native MediaExtractor + MediaMuxer (zero re-encoding, disk-speed muxing).
 * 2. Fallback path: Media3 Transformer for codecs/containers incompatible with raw MediaMuxer (e.g. WebM VP9/Opus).
 */
object DashMediaMuxer {

    suspend fun muxVideoAndAudioToMp4(
        context: Context,
        videoFile: File,
        audioFile: File,
        outputFile: File,
        isCancelled: () -> Boolean = { false }
    ): File {
        if (!videoFile.exists() || videoFile.length() <= 0L) {
            throw IOException("La pista de vídeo descargada está vacía.")
        }
        if (!audioFile.exists() || audioFile.length() <= 0L) {
            throw IOException("La pista de audio descargada está vacía.")
        }
        if (isCancelled()) throw CancellationException("Descarga cancelada")

        outputFile.parentFile?.mkdirs()
        val tmpOut = File(outputFile.parentFile, "${outputFile.name}.mux.tmp")
        runCatching { tmpOut.delete() }

        val nativeOk = withContext(Dispatchers.IO) {
            runCatching {
                muxWithAndroidMediaMuxer(videoFile, audioFile, tmpOut, isCancelled)
            }.getOrDefault(false)
        }

        if (!nativeOk) {
            runCatching { tmpOut.delete() }
            if (isCancelled()) throw CancellationException("Descarga cancelada")
            muxWithMedia3Transformer(context.applicationContext, videoFile, audioFile, tmpOut, isCancelled)
        }

        if (!tmpOut.exists() || tmpOut.length() <= 0L) {
            runCatching { tmpOut.delete() }
            throw IOException("No se pudo combinar el vídeo y el audio en un archivo MP4 válido.")
        }
        if (outputFile.exists()) outputFile.delete()
        if (!tmpOut.renameTo(outputFile)) {
            tmpOut.copyTo(outputFile, overwrite = true)
            tmpOut.delete()
        }
        return outputFile
    }

    private fun muxWithAndroidMediaMuxer(
        videoFile: File,
        audioFile: File,
        outFile: File,
        isCancelled: () -> Boolean
    ): Boolean {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val videoTrackIdx = findTrackIndex(videoExtractor, "video/") ?: return false
            val audioTrackIdx = findTrackIndex(audioExtractor, "audio/") ?: return false

            val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

            val vMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            val aMime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            // MediaMuxer MUXER_OUTPUT_MPEG_4 cleanly accepts AVC/HEVC/MP4V/AV1 + AAC/MP3/AC3; VP9/Opus go to Transformer
            if (vMime.contains("vp8") || vMime.contains("vp9") || aMime.contains("opus") || aMime.contains("vorbis")) {
                return false
            }

            videoExtractor.selectTrack(videoTrackIdx)
            audioExtractor.selectTrack(audioTrackIdx)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(videoFormat)
            val outAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            val maxVSize = runCatching { videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }
                .getOrDefault(2 * 1024 * 1024).coerceIn(256 * 1024, 8 * 1024 * 1024)
            val maxASize = runCatching { audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }
                .getOrDefault(512 * 1024).coerceIn(64 * 1024, 2 * 1024 * 1024)

            copyExtractorSamples(videoExtractor, muxer, outVideoTrack, maxVSize, isCancelled)
            copyExtractorSamples(audioExtractor, muxer, outAudioTrack, maxASize, isCancelled)
            return outFile.exists() && outFile.length() > 0L
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix, ignoreCase = true)) return i
        }
        return null
    }

    private fun copyExtractorSamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        muxerTrackIndex: Int,
        bufferCapacity: Int,
        isCancelled: () -> Boolean
    ) {
        val buf = ByteBuffer.allocate(bufferCapacity)
        val info = MediaCodec.BufferInfo()
        var lastPtsUs = -1L
        while (true) {
            if (isCancelled()) throw CancellationException("Descarga cancelada")
            val sampleSize = extractor.readSampleData(buf, 0)
            if (sampleSize < 0) break
            val rawPts = extractor.sampleTime.coerceAtLeast(0L)
            val safePts = if (rawPts <= lastPtsUs) lastPtsUs + 1L else rawPts
            lastPtsUs = safePts
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = safePts
            @Suppress("WrongConstant")
            info.flags = extractor.sampleFlags
            buf.position(0)
            buf.limit(sampleSize)
            muxer.writeSampleData(muxerTrackIndex, buf, info)
            extractor.advance()
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private suspend fun muxWithMedia3Transformer(
        context: Context,
        videoFile: File,
        audioFile: File,
        outFile: File,
        isCancelled: () -> Boolean
    ) = withContext(Dispatchers.Main) {
        if (isCancelled()) throw CancellationException("Descarga cancelada")
        suspendCancellableCoroutine { cont ->
            val videoItem = EditedMediaItem.Builder(MediaItem.fromUri(videoFile.toURI().toString()))
                .setRemoveAudio(true)
                .build()
            val audioItem = EditedMediaItem.Builder(MediaItem.fromUri(audioFile.toURI().toString()))
                .setRemoveVideo(true)
                .build()
            @Suppress("DEPRECATION")
            val videoSeq = EditedMediaItemSequence.Builder(listOf(videoItem)).build()
            @Suppress("DEPRECATION")
            val audioSeq = EditedMediaItemSequence.Builder(listOf(audioItem)).build()
            val composition = Composition.Builder(listOf(videoSeq, audioSeq)).build()

            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IOException(
                                    exportException.message ?: "Error al unir vídeo y audio con Media3",
                                    exportException
                                )
                            )
                        }
                    }
                })
                .build()

            cont.invokeOnCancellation {
                runCatching { transformer.cancel() }
            }
            transformer.start(composition, outFile.absolutePath)
        }
    }
}
