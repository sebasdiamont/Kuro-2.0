package com.example.data.editor

import android.content.Context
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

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
    private var activeTransformer: Transformer? = null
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
        mainHandler.post {
            cancelInternal(silent = true)
            val videoTrack = project.tracks.firstOrNull { it.type == EditorTrackType.MAIN_VIDEO }
            val videoClips = videoTrack?.clips?.sortedBy { it.startTimeMs }.orEmpty()
            if (videoClips.isEmpty()) {
                val msg = "Añade al menos un clip de vídeo o imagen en la pista principal."
                _exportState.value = VideoEditorExportState(errorMessage = msg)
                onError(msg)
                return@post
            }

            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val (outW, outH) = project.outputDimensions(config.resolution)
            val videoItems = videoClips.map { clip ->
                buildEditedVideoOrImageItem(clip, config.fps, trackMuted = videoTrack?.isMuted == true)
            }
            val mainSequence = EditedMediaItemSequence.Builder(videoItems).build()

            val audioClips = project.tracks
                .filter { it.type == EditorTrackType.AUDIO && !it.isMuted }
                .flatMap { it.clips }
                .sortedBy { it.startTimeMs }
                .filter { !it.sourceUri.isNullOrBlank() && !it.audio.muted }

            val sequences = mutableListOf(mainSequence)
            if (audioClips.isNotEmpty()) {
                val audioItems = audioClips.map { buildEditedAudioItem(it) }
                sequences.add(EditedMediaItemSequence.Builder(audioItems).build())
            }

            val globalEffects = mutableListOf<Effect>(
                Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT)
            )
            val hasOverlayContent = project.tracks.any { t ->
                !t.isHidden && (t.type == EditorTrackType.TEXT_SUBTITLE || t.type == EditorTrackType.GRAPHICS) && t.clips.isNotEmpty()
            } || videoClips.any { it.color.vignette > 0.02f || it.color.glow > 0.02f }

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
                EditorExportFormat.WEBM_VP9 -> MimeTypes.VIDEO_H264 // MP4 container fallback for max compatibility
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

    fun cancelExport() {
        mainHandler.post { cancelInternal(silent = false) }
    }

    fun clearExportStatus() {
        _exportState.value = VideoEditorExportState()
    }

    private fun cancelInternal(silent: Boolean) {
        stopProgressPolling()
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
                        statusText = "Renderizando por GPU · ${holder.progress.coerceIn(0, 99)}%"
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

    private fun buildEditedVideoOrImageItem(
        clip: EditorClip,
        targetFps: Int,
        trackMuted: Boolean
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
            if (clip.speed != 1f) {
                val sonic = SonicAudioProcessor().apply {
                    setSpeed(clip.speed.coerceIn(0.25f, 4f))
                    setPitch(if (clip.audio.preservePitch) 1f else clip.speed.coerceIn(0.5f, 2f))
                }
                audioProcessors.add(sonic)
            }
            audioProcessors.add(KuroAudioFxProcessor(clip.audio, clip.durationMs))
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

    private fun buildEditedAudioItem(clip: EditorClip): EditedMediaItem {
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
        audioProcessors.add(KuroAudioFxProcessor(clip.audio, clip.durationMs))

        return EditedMediaItem.Builder(item)
            .setRemoveVideo(true)
            .setEffects(Effects(audioProcessors, emptyList()))
            .build()
    }
}
