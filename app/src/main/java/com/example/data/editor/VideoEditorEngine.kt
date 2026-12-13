package com.example.data.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

data class VideoEditorExportState(
    val isExporting: Boolean = false,
    val progressPercent: Int = 0,
    val statusText: String = "",
    val elapsedMs: Long = 0L,
    val outputFilePath: String? = null,
    val errorMessage: String? = null
)

@UnstableApi
class VideoEditorEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeTransformer: Transformer? = null
    private var activeGifJob: Job? = null
    private var progressRunnable: Runnable? = null

    private val _exportState = MutableStateFlow(VideoEditorExportState())
    val exportState: StateFlow<VideoEditorExportState> = _exportState.asStateFlow()

    fun startExport(
        project: VideoEditorProject,
        config: EditorExportConfig,
        outputFile: File,
        onCompleted: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        if (config.format == EditorExportFormat.GIF_ANIMATED) {
            startGifExport(project, config, outputFile, onCompleted, onError)
            return
        }

        mainHandler.post {
            cancelInternal(silent = true)
            val videoTrack = project.tracks.firstOrNull { it.type == EditorTrackType.MAIN_VIDEO }
            val videoClips = videoTrack?.clips?.sortedBy { it.startTimeMs }.orEmpty()
            val audioClips = project.tracks
                .filter { it.type == EditorTrackType.AUDIO && !it.isMuted }
                .flatMap { it.clips }
                .sortedBy { it.startTimeMs }
                .filter { !it.sourceUri.isNullOrBlank() && !it.audio.muted }

            if (config.format == EditorExportFormat.AUDIO_M4A) {
                startAudioOnlyExport(project, videoTrack, videoClips, audioClips, outputFile, onCompleted, onError)
                return@post
            }

            if (videoClips.isEmpty()) {
                val msg = "Añade al menos un clip de vídeo o imagen en la pista principal."
                _exportState.value = VideoEditorExportState(errorMessage = msg)
                onError(msg)
                return@post
            }

            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val voiceoverWindows = collectVoiceoverWindows(project)
            val (outW, outH) = project.outputDimensions(config.resolution)
            val videoItems = videoClips.map { clip ->
                buildEditedVideoOrImageItem(
                    clip = clip,
                    targetFps = config.fps,
                    trackMuted = videoTrack?.isMuted == true,
                    duckingWindows = voiceoverWindows
                )
            }
            val mainSequence = EditedMediaItemSequence.Builder(videoItems).build()

            val sequences = mutableListOf(mainSequence)
            if (audioClips.isNotEmpty()) {
                val audioItems = audioClips.map { buildEditedAudioItem(it, voiceoverWindows) }
                sequences.add(EditedMediaItemSequence.Builder(audioItems).build())
            }

            val globalEffects = mutableListOf<Effect>(
                Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT)
            )
            val hasOverlayContent = project.tracks.any { t ->
                !t.isHidden && (t.type == EditorTrackType.TEXT_SUBTITLE || t.type == EditorTrackType.GRAPHICS) && t.clips.isNotEmpty()
            } || videoClips.any {
                it.color.vignette > 0.02f || it.color.glow > 0.02f || it.transform.maskType != EditorMaskType.NONE
            }

            if (hasOverlayContent) {
                val overlayBitmap = KuroTimelineOverlayBitmap(project, outW, outH)
                globalEffects.add(OverlayEffect(listOf(overlayBitmap)))
            }

            val composition = Composition.Builder(sequences)
                .setEffects(Effects(emptyList(), globalEffects))
                .build()

            val startMono = SystemClock.elapsedRealtime()
            _exportState.value = VideoEditorExportState(
                isExporting = true,
                progressPercent = 0,
                statusText = "Preparando codificación ${config.resolution.label} (${outW}×${outH})..."
            )

            val targetMime = when (config.format) {
                EditorExportFormat.MP4_H264 -> MimeTypes.VIDEO_H264
                EditorExportFormat.MP4_HEVC -> MimeTypes.VIDEO_H265
                EditorExportFormat.WEBM_VP9,
                EditorExportFormat.AUDIO_M4A,
                EditorExportFormat.GIF_ANIMATED -> MimeTypes.VIDEO_H264
            }

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(targetMime)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        stopProgressPolling()
                        activeTransformer = null
                        val elapsed = SystemClock.elapsedRealtime() - startMono
                        _exportState.value = VideoEditorExportState(
                            isExporting = false,
                            progressPercent = 100,
                            statusText = "Exportación completada sin marca de agua",
                            elapsedMs = elapsed,
                            outputFilePath = outputFile.absolutePath
                        )
                        onCompleted(outputFile)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        stopProgressPolling()
                        activeTransformer = null
                        val msg = exportException.message ?: "Error al exportar el vídeo con Media3."
                        _exportState.value = VideoEditorExportState(
                            isExporting = false,
                            errorMessage = msg
                        )
                        onError(msg)
                    }
                })
                .build()

            activeTransformer = transformer
            runCatching {
                transformer.start(composition, outputFile.absolutePath)
                startProgressPolling(transformer, startMono)
            }.onFailure { err ->
                activeTransformer = null
                val msg = err.message ?: "No se pudo iniciar la exportación."
                _exportState.value = VideoEditorExportState(isExporting = false, errorMessage = msg)
                onError(msg)
            }
        }
    }

    private fun startAudioOnlyExport(
        project: VideoEditorProject,
        videoTrack: EditorTrack?,
        videoClips: List<EditorClip>,
        audioClips: List<EditorClip>,
        outputFile: File,
        onCompleted: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        val voiceoverWindows = collectVoiceoverWindows(project)
        val audioFromMain = if (videoTrack?.isMuted == true) emptyList() else {
            videoClips.filter { it.kind == EditorClipKind.VIDEO && !it.sourceUri.isNullOrBlank() && !it.audio.muted }
        }
        if (audioFromMain.isEmpty() && audioClips.isEmpty()) {
            val msg = "No hay pistas de audio activas para exportar (.m4a)."
            _exportState.value = VideoEditorExportState(errorMessage = msg)
            onError(msg)
            return
        }

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val sequences = mutableListOf<EditedMediaItemSequence>()
        if (audioFromMain.isNotEmpty()) {
            sequences.add(EditedMediaItemSequence.Builder(audioFromMain.map { buildEditedAudioItem(it, voiceoverWindows) }).build())
        }
        if (audioClips.isNotEmpty()) {
            sequences.add(EditedMediaItemSequence.Builder(audioClips.map { buildEditedAudioItem(it, voiceoverWindows) }).build())
        }

        val composition = Composition.Builder(sequences).build()
        val startMono = SystemClock.elapsedRealtime()
        _exportState.value = VideoEditorExportState(
            isExporting = true,
            progressPercent = 0,
            statusText = "Exportando mezcla de audio AAC (.m4a)..."
        )

        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    stopProgressPolling()
                    activeTransformer = null
                    val elapsed = SystemClock.elapsedRealtime() - startMono
                    _exportState.value = VideoEditorExportState(
                        isExporting = false,
                        progressPercent = 100,
                        statusText = "Audio (.m4a) exportado",
                        elapsedMs = elapsed,
                        outputFilePath = outputFile.absolutePath
                    )
                    onCompleted(outputFile)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    stopProgressPolling()
                    activeTransformer = null
                    val msg = exportException.message ?: "Error al exportar el audio."
                    _exportState.value = VideoEditorExportState(isExporting = false, errorMessage = msg)
                    onError(msg)
                }
            })
            .build()

        activeTransformer = transformer
        runCatching {
            transformer.start(composition, outputFile.absolutePath)
            startProgressPolling(transformer, startMono)
        }.onFailure { err ->
            activeTransformer = null
            val msg = err.message ?: "No se pudo iniciar la exportación de audio."
            _exportState.value = VideoEditorExportState(isExporting = false, errorMessage = msg)
            onError(msg)
        }
    }

    private fun startGifExport(
        project: VideoEditorProject,
        config: EditorExportConfig,
        outputFile: File,
        onCompleted: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        cancelInternal(silent = true)
        val totalMs = project.totalDurationMs
        if (totalMs <= 0L) {
            val msg = "Añade al menos un clip para exportar como GIF animado."
            _exportState.value = VideoEditorExportState(errorMessage = msg)
            onError(msg)
            return
        }

        val (rawW, rawH) = project.outputDimensions(config.resolution)
        val scale = min(1f, 480f / max(rawW, rawH).toFloat())
        val gifW = ((rawW * scale).toInt() / 2 * 2).coerceAtLeast(160)
        val gifH = ((rawH * scale).toInt() / 2 * 2).coerceAtLeast(160)
        val gifFps = config.fps.coerceIn(8, 15)
        val stepMs = (1000L / gifFps).coerceAtLeast(66L)
        val startMono = SystemClock.elapsedRealtime()

        _exportState.value = VideoEditorExportState(
            isExporting = true,
            progressPercent = 0,
            statusText = "Generando GIF animado (${gifW}×${gifH})..."
        )

        activeGifJob = engineScope.launch {
            val retrievers = mutableMapOf<String, MediaMetadataRetriever>()
            val imageBitmaps = mutableMapOf<String, Bitmap>()
            val canvasBmp = Bitmap.createBitmap(gifW, gifH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBmp)

            try {
                outputFile.parentFile?.mkdirs()
                if (outputFile.exists()) outputFile.delete()

                val encoder = AnimatedGifEncoder(delayMs = stepMs.toInt())
                FileOutputStream(outputFile).use { fos ->
                    if (!encoder.start(fos, gifW, gifH)) {
                        throw IllegalStateException("No se pudo iniciar el codificador GIF.")
                    }

                    val frameCount = max(1, ((min(totalMs, 15_000L)) / stepMs).toInt())
                    val mainTrack = project.tracks.firstOrNull { it.type == EditorTrackType.MAIN_VIDEO && !it.isHidden }

                    for (f in 0 until frameCount) {
                        if (!isActive) throw InterruptedException("Cancelado")
                        val tMs = (f * stepMs).coerceAtMost(totalMs)
                        KuroTimelineOverlayBitmap.drawCanvasBackground(canvas, project, gifW.toFloat(), gifH.toFloat())

                        val activeMain = mainTrack?.clips?.firstOrNull { tMs in it.startTimeMs..it.endTimeMs }
                        if (activeMain != null && !activeMain.sourceUri.isNullOrBlank()) {
                            val elapsed = (tMs - activeMain.startTimeMs).coerceIn(0L, activeMain.durationMs)
                            val frameBmp = sampleClipBitmap(activeMain, elapsed, retrievers, imageBitmaps)
                            if (frameBmp != null) {
                                drawFittedClipBitmap(canvas, frameBmp, activeMain, elapsed, gifW.toFloat(), gifH.toFloat())
                                if (activeMain.kind == EditorClipKind.VIDEO) {
                                    frameBmp.recycle()
                                }
                            }
                        }

                        KuroTimelineOverlayBitmap.drawActiveProjectOverlays(
                            canvas = canvas,
                            project = project,
                            timelineMs = tMs,
                            width = gifW.toFloat(),
                            height = gifH.toFloat()
                        )

                        encoder.addFrame(canvasBmp)
                        val pct = (((f + 1) * 98) / frameCount).coerceIn(1, 99)
                        _exportState.value = VideoEditorExportState(
                            isExporting = true,
                            progressPercent = pct,
                            elapsedMs = SystemClock.elapsedRealtime() - startMono,
                            statusText = "Codificando GIF · $pct%"
                        )
                    }
                    encoder.finish()
                }

                val elapsed = SystemClock.elapsedRealtime() - startMono
                _exportState.value = VideoEditorExportState(
                    isExporting = false,
                    progressPercent = 100,
                    statusText = "GIF animado exportado",
                    elapsedMs = elapsed,
                    outputFilePath = outputFile.absolutePath
                )
                withContext(Dispatchers.Main) { onCompleted(outputFile) }
            } catch (err: Throwable) {
                if (err is InterruptedException) return@launch
                val msg = err.message ?: "Error al crear GIF animado."
                _exportState.value = VideoEditorExportState(isExporting = false, errorMessage = msg)
                withContext(Dispatchers.Main) { onError(msg) }
            } finally {
                canvasBmp.recycle()
                retrievers.values.forEach { runCatching { it.release() } }
                imageBitmaps.values.forEach { it.recycle() }
            }
        }
    }

    private fun sampleClipBitmap(
        clip: EditorClip,
        elapsedMs: Long,
        retrievers: MutableMap<String, MediaMetadataRetriever>,
        images: MutableMap<String, Bitmap>
    ): Bitmap? {
        val rawUri = clip.sourceUri ?: return null
        if (clip.kind == EditorClipKind.IMAGE) {
            return images.getOrPut(rawUri) {
                val uri = VideoWaveformExtractor.parseUriOrFile(rawUri)
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: return null
            }
        }
        val retriever = retrievers.getOrPut(rawUri) {
            MediaMetadataRetriever().apply {
                val uri = VideoWaveformExtractor.parseUriOrFile(rawUri)
                if (uri.scheme == "file" && !uri.path.isNullOrBlank()) setDataSource(uri.path)
                else setDataSource(context, uri)
            }
        }
        val span = (clip.trimEndMs - clip.trimStartMs).coerceAtLeast(250L)
        val progress = (elapsedMs.toFloat() / clip.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
        val effectivePos = if (clip.isReversed) (1f - progress) else progress
        val timeMs = if (clip.isFreezeFrame) clip.trimStartMs else (clip.trimStartMs + (span * effectivePos).toLong())
        return runCatching {
            retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
    }

    private fun drawFittedClipBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        clip: EditorClip,
        elapsedMs: Long,
        targetW: Float,
        targetH: Float
    ) {
        val tf = clip.evaluateTransformAt(elapsedMs)
        val scaleToFit = min(targetW / bmp.width.coerceAtLeast(1), targetH / bmp.height.coerceAtLeast(1))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (resolveMediaAlphaAt(clip, elapsedMs) * 255).toInt()
            if (!clip.color.isIdentity()) {
                val cm = ColorMatrix()
                cm.setSaturation((1f + clip.color.saturation).coerceIn(0f, 2f))
                colorFilter = ColorMatrixColorFilter(cm)
            }
        }
        canvas.save()
        canvas.translate(targetW * (0.5f + tf.posX * 0.5f), targetH * (0.5f + tf.posY * 0.5f))
        canvas.rotate(tf.rotationDeg)
        val sx = scaleToFit * tf.scale * if (tf.flipHorizontal) -1f else 1f
        val sy = scaleToFit * tf.scale * if (tf.flipVertical) -1f else 1f
        canvas.scale(sx, sy)
        canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, paint)
        canvas.restore()
    }

    fun cancelExport() {
        mainHandler.post { cancelInternal(silent = false) }
    }

    fun clearExportStatus() {
        _exportState.value = VideoEditorExportState()
    }

    private fun cancelInternal(silent: Boolean) {
        stopProgressPolling()
        activeGifJob?.cancel()
        activeGifJob = null
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        if (!silent) {
            _exportState.value = VideoEditorExportState(
                isExporting = false,
                statusText = "Exportación cancelada"
            )
        }
    }

    private fun startProgressPolling(transformer: Transformer, startMono: Long) {
        stopProgressPolling()
        val holder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                val state = transformer.getProgress(holder)
                val elapsed = SystemClock.elapsedRealtime() - startMono
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    _exportState.value = _exportState.value.copy(
                        isExporting = true,
                        progressPercent = holder.progress.coerceIn(0, 99),
                        elapsedMs = elapsed,
                        statusText = "Renderizando · ${holder.progress.coerceIn(0, 99)}%"
                    )
                }
                if (activeTransformer === transformer && state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    mainHandler.postDelayed(this, 220L)
                }
            }
        }
        progressRunnable = runnable
        mainHandler.postDelayed(runnable, 200L)
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private fun collectVoiceoverWindows(project: VideoEditorProject): List<LongRange> {
        return project.tracks
            .filter { it.type == EditorTrackType.AUDIO && !it.isMuted }
            .flatMap { it.clips }
            .filter { it.audio.isVoiceover && !it.audio.muted }
            .map { it.startTimeMs..it.endTimeMs }
    }

    private fun buildEditedVideoOrImageItem(
        clip: EditorClip,
        targetFps: Int,
        trackMuted: Boolean,
        duckingWindows: List<LongRange>
    ): EditedMediaItem {
        val uri = VideoWaveformExtractor.parseUriOrFile(clip.sourceUri.orEmpty())
        val builder = MediaItem.Builder().setUri(uri)
        if (clip.kind == EditorClipKind.IMAGE) {
            builder.setImageDurationMs(clip.durationMs.coerceAtLeast(500L))
        } else {
            val endMs = clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 250L)
            builder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(endMs)
                    .build()
            )
        }

        val videoEffects = mutableListOf<Effect>()
        videoEffects.add(KuroTransformMatrixEffect(clip))
        if (!clip.color.isIdentity() ||
            clip.transitionIn.type != EditorTransitionType.NONE ||
            clip.transitionOut.type != EditorTransitionType.NONE
        ) {
            videoEffects.add(KuroColorGradingMatrix(clip))
        }
        if (clip.color.blur > 0.05f) {
            videoEffects.add(GaussianBlur(clip.color.blur * 14f))
        }

        val audioProcessors = mutableListOf<AudioProcessor>()
        val removeAudio = clip.kind == EditorClipKind.IMAGE || trackMuted || clip.audio.muted
        if (!removeAudio) {
            val avgSpeed = if (clip.speedCurvePreset != EditorSpeedCurvePreset.CONSTANT) {
                clip.effectiveSpeedAt(0.5f)
            } else clip.speed
            if (avgSpeed != 1f) {
                val sonic = SonicAudioProcessor().apply {
                    setSpeed(avgSpeed.coerceIn(0.25f, 4f))
                    setPitch(if (clip.audio.preservePitch) 1f else avgSpeed.coerceIn(0.5f, 2f))
                }
                audioProcessors.add(sonic)
            }
            audioProcessors.add(KuroAudioFxProcessor(clip.audio, clip.startTimeMs, clip.durationMs, duckingWindows))
        }

        return EditedMediaItem.Builder(builder.build())
            .setRemoveAudio(removeAudio)
            .apply {
                if (clip.kind == EditorClipKind.IMAGE) {
                    setFrameRate(targetFps.coerceIn(24, 60))
                }
            }
            .setEffects(Effects(audioProcessors, videoEffects))
            .build()
    }

    private fun buildEditedAudioItem(clip: EditorClip, duckingWindows: List<LongRange>): EditedMediaItem {
        val uri = VideoWaveformExtractor.parseUriOrFile(clip.sourceUri.orEmpty())
        val endMs = clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 250L)
        val item = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(endMs)
                    .build()
            )
            .build()

        val audioProcessors = mutableListOf<AudioProcessor>()
        if (clip.speed != 1f) {
            val sonic = SonicAudioProcessor().apply {
                setSpeed(clip.speed.coerceIn(0.25f, 4f))
                setPitch(if (clip.audio.preservePitch) 1f else clip.speed.coerceIn(0.5f, 2f))
            }
            audioProcessors.add(sonic)
        }
        audioProcessors.add(KuroAudioFxProcessor(clip.audio, clip.startTimeMs, clip.durationMs, duckingWindows))

        return EditedMediaItem.Builder(item)
            .setRemoveVideo(true)
            .setEffects(Effects(audioProcessors, emptyList()))
            .build()
    }
}
