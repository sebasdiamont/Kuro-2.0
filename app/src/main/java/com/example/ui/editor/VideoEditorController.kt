package com.example.ui.editor

import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.util.UnstableApi
import com.example.data.editor.EditorAspectRatio
import com.example.data.editor.EditorAudioSettings
import com.example.data.editor.EditorBackgroundPattern
import com.example.data.editor.EditorClip
import com.example.data.editor.EditorClipKind
import com.example.data.editor.EditorColorAdjustments
import com.example.data.editor.EditorExportConfig
import com.example.data.editor.EditorKeyframe
import com.example.data.editor.EditorProjectTemplate
import com.example.data.editor.EditorShapeStyle
import com.example.data.editor.EditorShapeType
import com.example.data.editor.EditorSubtitleCue
import com.example.data.editor.EditorTextAnimation
import com.example.data.editor.EditorTextStyle
import com.example.data.editor.EditorTimelineMarker
import com.example.data.editor.EditorTrack
import com.example.data.editor.EditorTrackType
import com.example.data.editor.EditorTransform
import com.example.data.editor.SrtSubtitleParser
import com.example.data.editor.VideoEditorEngine
import com.example.data.editor.VideoEditorExportState
import com.example.data.editor.VideoEditorProject
import com.example.data.editor.VideoEditorProjectStore
import com.example.data.editor.VideoWaveformExtractor
import com.example.data.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class EditorToolTab(val label: String) {
    CLIP("Clip"),
    TRANSFORM("Transformar"),
    COLOR("Color Pro"),
    EFFECTS("FX y Transición"),
    TEXT("Texto y Sub"),
    GRAPHICS("Formas"),
    AUDIO("Audio y Voz"),
    CANVAS("Lienzo")
}

data class VideoEditorUiState(
    val projects: List<VideoEditorProject> = emptyList(),
    val project: VideoEditorProject = VideoEditorProject(),
    val selectedClipId: String? = null,
    val playheadMs: Long = 0L,
    val isPlaying: Boolean = false,
    val timelineZoom: Float = 1f,
    val snapEnabled: Boolean = true,
    val activeToolTab: EditorToolTab = EditorToolTab.CLIP,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isProbingMedia: Boolean = false,
    val isSynthesizingTts: Boolean = false,
    val isRecordingVoiceover: Boolean = false,
    val recordingVoiceoverElapsedMs: Long = 0L,
    val filmstripsByClipId: Map<String, List<String>> = emptyMap(),
    val exportState: VideoEditorExportState = VideoEditorExportState(),
    val statusBanner: String? = null
)

object VideoEditorTimelineOps {

    fun addClipToTrack(
        project: VideoEditorProject,
        trackType: EditorTrackType,
        clip: EditorClip,
        playheadMs: Long
    ): Pair<VideoEditorProject, EditorClip> {
        val updatedTracks = project.tracks.map { track ->
            if (track.type == trackType) {
                val startMs = if (trackType == EditorTrackType.MAIN_VIDEO) {
                    track.clips.maxOfOrNull { it.endTimeMs } ?: 0L
                } else {
                    playheadMs.coerceAtLeast(0L)
                }
                val placed = clip.copy(startTimeMs = startMs)
                track.copy(clips = (track.clips + placed).sortedBy { it.startTimeMs })
            } else track
        }
        val placedClip = updatedTracks.first { it.type == trackType }.clips.last { it.id == clip.id }
        return project.copy(tracks = updatedTracks) to placedClip
    }

    fun splitClipAt(
        project: VideoEditorProject,
        clipId: String,
        playheadMs: Long
    ): VideoEditorProject? {
        val (track, clip) = project.findClip(clipId) ?: return null
        val localOffsetMs = playheadMs - clip.startTimeMs
        if (localOffsetMs <= 200L || localOffsetMs >= clip.durationMs - 200L) return null

        val firstHalf: EditorClip
        val secondHalf: EditorClip
        if (clip.kind == EditorClipKind.VIDEO || clip.kind == EditorClipKind.AUDIO) {
            val sourceCutOffset = (localOffsetMs * clip.speed).toLong()
            val cutSourceMs = (clip.trimStartMs + sourceCutOffset).coerceIn(clip.trimStartMs + 150L, clip.trimEndMs - 150L)
            firstHalf = clip.copy(
                trimEndMs = cutSourceMs,
                keyframes = clip.keyframes.filter { it.relativeTimeMs <= localOffsetMs },
                transitionOut = clip.transitionOut.copy(durationMs = min(clip.transitionOut.durationMs, localOffsetMs))
            )
            secondHalf = clip.copy(
                id = "clip_${UUID.randomUUID().toString().take(8)}",
                startTimeMs = clip.startTimeMs + firstHalf.durationMs,
                trimStartMs = cutSourceMs,
                keyframes = clip.keyframes
                    .filter { it.relativeTimeMs >= localOffsetMs }
                    .map { it.copy(relativeTimeMs = (it.relativeTimeMs - localOffsetMs).coerceAtLeast(0L)) }
            )
        } else {
            val leftDur = localOffsetMs.coerceAtLeast(250L)
            val rightDur = (clip.durationMs - leftDur).coerceAtLeast(250L)
            firstHalf = clip.copy(
                trimStartMs = 0L,
                trimEndMs = leftDur,
                keyframes = clip.keyframes.filter { it.relativeTimeMs <= leftDur }
            )
            secondHalf = clip.copy(
                id = "clip_${UUID.randomUUID().toString().take(8)}",
                startTimeMs = clip.startTimeMs + leftDur,
                trimStartMs = 0L,
                trimEndMs = rightDur,
                subtitleCues = clip.subtitleCues.mapNotNull { cue ->
                    if (cue.endMs <= leftDur) null
                    else cue.copy(
                        startMs = (cue.startMs - leftDur).coerceAtLeast(0L),
                        endMs = (cue.endMs - leftDur).coerceAtLeast(200L)
                    )
                },
                keyframes = clip.keyframes
                    .filter { it.relativeTimeMs >= leftDur }
                    .map { it.copy(relativeTimeMs = (it.relativeTimeMs - leftDur).coerceAtLeast(0L)) }
            )
        }

        val updatedTracks = project.tracks.map { t ->
            if (t.id == track.id) {
                val replaced = t.clips.flatMap { c ->
                    if (c.id == clipId) listOf(firstHalf, secondHalf) else listOf(c)
                }.sortedBy { it.startTimeMs }
                t.copy(clips = replaced)
            } else t
        }
        return project.copy(tracks = updatedTracks)
    }

    fun deleteClip(
        project: VideoEditorProject,
        clipId: String,
        rippleDelete: Boolean
    ): VideoEditorProject {
        val (track, target) = project.findClip(clipId) ?: return project
        val delta = target.durationMs
        val updatedTracks = project.tracks.map { t ->
            if (t.id != track.id) t
            else {
                val filtered = t.clips.filterNot { it.id == clipId }
                val adjusted = if (rippleDelete) {
                    filtered.map { c ->
                        if (c.startTimeMs > target.startTimeMs) {
                            c.copy(startTimeMs = (c.startTimeMs - delta).coerceAtLeast(0L))
                        } else c
                    }
                } else filtered
                t.copy(clips = reflowMainTrackIfNeeded(t.type, adjusted, rippleDelete))
            }
        }
        return project.copy(tracks = updatedTracks)
    }

    fun duplicateClip(project: VideoEditorProject, clipId: String): Pair<VideoEditorProject, EditorClip?> {
        val (track, target) = project.findClip(clipId) ?: return project to null
        val clone = target.copy(
            id = "clip_${UUID.randomUUID().toString().take(8)}",
            displayName = "${target.displayName} (copia)",
            startTimeMs = target.endTimeMs
        )
        val updatedTracks = project.tracks.map { t ->
            if (t.id != track.id) t
            else {
                val updated = if (t.type == EditorTrackType.MAIN_VIDEO) {
                    val shifted = t.clips.map { c ->
                        if (c.startTimeMs >= target.endTimeMs) c.copy(startTimeMs = c.startTimeMs + clone.durationMs) else c
                    }
                    (shifted + clone).sortedBy { it.startTimeMs }
                } else {
                    (t.clips + clone).sortedBy { it.startTimeMs }
                }
                t.copy(clips = updated)
            }
        }
        return project.copy(tracks = updatedTracks) to clone
    }

    fun updateClip(
        project: VideoEditorProject,
        clipId: String,
        transform: (EditorClip) -> EditorClip
    ): VideoEditorProject {
        val updatedTracks = project.tracks.map { t ->
            val hasClip = t.clips.any { it.id == clipId }
            if (!hasClip) t
            else {
                val mapped = t.clips.map { if (it.id == clipId) transform(it) else it }
                val finalClips = if (t.type == EditorTrackType.MAIN_VIDEO) {
                    var cursor = 0L
                    mapped.sortedBy { it.startTimeMs }.map { c ->
                        val positioned = c.copy(startTimeMs = cursor)
                        cursor = positioned.endTimeMs
                        positioned
                    }
                } else mapped.sortedBy { it.startTimeMs }
                t.copy(clips = finalClips)
            }
        }
        return project.copy(tracks = updatedTracks)
    }

    fun moveClip(
        project: VideoEditorProject,
        clipId: String,
        desiredStartMs: Long,
        snapEnabled: Boolean
    ): VideoEditorProject {
        val (track, _) = project.findClip(clipId) ?: return project
        if (track.type == EditorTrackType.MAIN_VIDEO) return project

        var resolvedStart = desiredStartMs.coerceAtLeast(0L)
        if (snapEnabled) {
            val clipEdges = project.tracks.flatMap { it.clips }
                .filter { it.id != clipId }
                .flatMap { listOf(it.startTimeMs, it.endTimeMs) }
            val markerEdges = project.markers.map { it.timeMs }
            val snapCandidates = clipEdges + markerEdges + project.beatMarkersMs + listOf(0L)
            val nearest = snapCandidates.minByOrNull { abs(it - resolvedStart) }
            if (nearest != null && abs(nearest - resolvedStart) <= 180L) {
                resolvedStart = nearest
            } else {
                val grid = ((resolvedStart + 50L) / 100L) * 100L
                if (abs(grid - resolvedStart) <= 40L) resolvedStart = grid
            }
        }
        return updateClip(project, clipId) { it.copy(startTimeMs = resolvedStart) }
    }

    fun reorderMainClip(project: VideoEditorProject, clipId: String, deltaIndex: Int): VideoEditorProject {
        val updatedTracks = project.tracks.map { t ->
            if (t.type != EditorTrackType.MAIN_VIDEO) t
            else {
                val sorted = t.clips.sortedBy { it.startTimeMs }.toMutableList()
                val idx = sorted.indexOfFirst { it.id == clipId }
                val targetIdx = (idx + deltaIndex).coerceIn(0, sorted.lastIndex)
                if (idx >= 0 && targetIdx != idx) {
                    val item = sorted.removeAt(idx)
                    sorted.add(targetIdx, item)
                }
                var cursor = 0L
                val reflowed = sorted.map { c ->
                    val placed = c.copy(startTimeMs = cursor)
                    cursor = placed.endTimeMs
                    placed
                }
                t.copy(clips = reflowed)
            }
        }
        return project.copy(tracks = updatedTracks)
    }

    fun upsertKeyframe(project: VideoEditorProject, clipId: String, playheadMs: Long): VideoEditorProject {
        val (_, clip) = project.findClip(clipId) ?: return project
        val relMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val currentTf = clip.evaluateTransformAt(relMs)
        val existingIdx = clip.keyframes.indexOfFirst { abs(it.relativeTimeMs - relMs) <= 80L }
        val newKf = EditorKeyframe(
            id = if (existingIdx >= 0) clip.keyframes[existingIdx].id else UUID.randomUUID().toString().take(8),
            relativeTimeMs = relMs,
            posX = currentTf.posX,
            posY = currentTf.posY,
            scale = currentTf.scale,
            rotationDeg = currentTf.rotationDeg,
            opacity = currentTf.opacity
        )
        val nextList = if (existingIdx >= 0) {
            clip.keyframes.toMutableList().apply { set(existingIdx, newKf) }
        } else {
            (clip.keyframes + newKf).sortedBy { it.relativeTimeMs }
        }
        return updateClip(project, clipId) { it.copy(keyframes = nextList) }
    }

    private fun reflowMainTrackIfNeeded(
        type: EditorTrackType,
        clips: List<EditorClip>,
        ripple: Boolean
    ): List<EditorClip> {
        if (type != EditorTrackType.MAIN_VIDEO || !ripple) return clips.sortedBy { it.startTimeMs }
        var cursor = 0L
        return clips.sortedBy { it.startTimeMs }.map { c ->
            val next = c.copy(startTimeMs = cursor)
            cursor = next.endTimeMs
            next
        }
    }
}

@UnstableApi
class VideoEditorController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val store = VideoEditorProjectStore(context)
    private val engine = VideoEditorEngine(context)

    private val undoStack = ArrayDeque<VideoEditorProject>()
    private val redoStack = ArrayDeque<VideoEditorProject>()
    private var saveJob: Job? = null

    private var voiceRecorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartPlayheadMs: Long = 0L
    private var recordingTickerJob: Job? = null

    private val _state = MutableStateFlow(VideoEditorUiState())
    val state: StateFlow<VideoEditorUiState> = _state.asStateFlow()

    init {
        scope.launch {
            val (list, active) = store.loadOrCreateInitial()
            _state.update {
                it.copy(
                    projects = list,
                    project = active,
                    selectedClipId = active.tracks.flatMap { t -> t.clips }.firstOrNull()?.id
                )
            }
            refreshMissingFilmstrips(active)
        }
        scope.launch {
            store.projects.collect { list ->
                _state.update { it.copy(projects = list) }
            }
        }
        scope.launch {
            engine.exportState.collect { export ->
                _state.update { it.copy(exportState = export) }
            }
        }
    }

    fun selectToolTab(tab: EditorToolTab) {
        _state.update { it.copy(activeToolTab = tab) }
    }

    fun selectClip(clipId: String?) {
        _state.update { it.copy(selectedClipId = clipId) }
    }

    fun setPlayhead(ms: Long) {
        val total = _state.value.project.totalDurationMs.coerceAtLeast(0L)
        _state.update { it.copy(playheadMs = ms.coerceIn(0L, total)) }
    }

    fun setPlaying(playing: Boolean) {
        _state.update { it.copy(isPlaying = playing) }
    }

    fun togglePlaying() {
        val st = _state.value
        val total = st.project.totalDurationMs
        if (total <= 0L) return
        val resetPos = if (!st.isPlaying && st.playheadMs >= total - 40L) 0L else st.playheadMs
        _state.update { it.copy(isPlaying = !st.isPlaying, playheadMs = resetPos) }
    }

    fun setTimelineZoom(zoom: Float) {
        _state.update { it.copy(timelineZoom = zoom.coerceIn(0.4f, 4.0f)) }
    }

    fun toggleSnap() {
        _state.update { it.copy(snapEnabled = !it.snapEnabled) }
    }

    fun clearBanner() {
        _state.update { it.copy(statusBanner = null) }
    }

    fun showMessage(msg: String) {
        _state.update { it.copy(statusBanner = msg) }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = _state.value.project
        redoStack.addLast(current)
        val prev = undoStack.removeLast()
        applyProjectWithoutHistory(prev)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = _state.value.project
        undoStack.addLast(current)
        val next = redoStack.removeLast()
        applyProjectWithoutHistory(next)
    }

    fun createNewProject(name: String = "Kuro Studio") {
        val created = VideoEditorProject(name = name.ifBlank { "Kuro Studio" })
        undoStack.clear()
        redoStack.clear()
        _state.update {
            it.copy(
                project = created,
                selectedClipId = null,
                playheadMs = 0L,
                isPlaying = false,
                canUndo = false,
                canRedo = false
            )
        }
        scheduleAutoSave(created)
    }

    fun createProjectFromTemplate(template: EditorProjectTemplate) {
        val created = VideoEditorProject.createFromTemplate(template)
        undoStack.clear()
        redoStack.clear()
        _state.update {
            it.copy(
                project = created,
                selectedClipId = created.tracks.flatMap { t -> t.clips }.firstOrNull()?.id,
                playheadMs = 0L,
                isPlaying = false,
                canUndo = false,
                canRedo = false,
                statusBanner = "Plantilla aplicada: ${template.title}"
            )
        }
        scheduleAutoSave(created)
    }

    fun switchProject(project: VideoEditorProject) {
        undoStack.clear()
        redoStack.clear()
        _state.update {
            it.copy(
                project = project,
                selectedClipId = project.tracks.flatMap { t -> t.clips }.firstOrNull()?.id,
                playheadMs = 0L,
                isPlaying = false,
                canUndo = false,
                canRedo = false
            )
        }
        scheduleAutoSave(project)
        scope.launch { refreshMissingFilmstrips(project) }
    }

    fun deleteProject(projectId: String) {
        scope.launch {
            val next = store.deleteProject(projectId)
            undoStack.clear()
            redoStack.clear()
            _state.update {
                it.copy(
                    project = next,
                    selectedClipId = next.tracks.flatMap { t -> t.clips }.firstOrNull()?.id,
                    playheadMs = 0L,
                    isPlaying = false,
                    canUndo = false,
                    canRedo = false
                )
            }
        }
    }

    fun renameProject(name: String) {
        commitProjectChange { it.copy(name = name.ifBlank { "Kuro Studio" }) }
    }

    fun setAspectRatio(ratio: EditorAspectRatio) {
        commitProjectChange { it.copy(aspectRatio = ratio) }
    }

    fun toggleSafeZones() {
        commitProjectChange { it.copy(showSafeZones = !it.showSafeZones) }
    }

    fun toggleCanvasBlurMatte() {
        commitProjectChange { it.copy(canvasBlurMatte = !it.canvasBlurMatte) }
    }

    fun setCanvasBackgroundColor(hex: String) {
        commitProjectChange { it.copy(backgroundColorHex = hex) }
    }

    fun updateCanvasBackground(
        pattern: EditorBackgroundPattern,
        primaryHex: String,
        secondaryHex: String
    ) {
        commitProjectChange {
            it.copy(
                backgroundPattern = pattern,
                backgroundColorHex = primaryHex,
                backgroundSecondaryHex = secondaryHex
            )
        }
    }

    fun addMarkerAtPlayhead(label: String = "") {
        val ms = _state.value.playheadMs
        commitProjectChange { p ->
            val existing = p.markers.any { abs(it.timeMs - ms) < 120L }
            if (existing) p
            else {
                val nextNum = p.markers.size + 1
                val m = EditorTimelineMarker(
                    timeMs = ms,
                    label = label.ifBlank { "M$nextNum" },
                    isBeat = false
                )
                p.copy(markers = (p.markers + m).sortedBy { it.timeMs })
            }
        }
    }

    fun removeMarker(markerId: String) {
        commitProjectChange { p ->
            p.copy(markers = p.markers.filterNot { it.id == markerId })
        }
    }

    fun detectBeatsForSelectedClip() {
        val st = _state.value
        val clip = st.project.findClip(st.selectedClipId)?.second
            ?: st.project.tracks.firstOrNull { it.type == EditorTrackType.AUDIO }?.clips?.firstOrNull()
            ?: st.project.tracks.firstOrNull { it.type == EditorTrackType.MAIN_VIDEO }?.clips?.firstOrNull()

        if (clip == null || clip.sourceUri.isNullOrBlank()) {
            _state.update { it.copy(statusBanner = "Añade un vídeo o audio primero para detectar el ritmo (beats).") }
            return
        }

        scope.launch {
            _state.update { it.copy(isProbingMedia = true) }
            val beats = withContext(Dispatchers.IO) {
                val samples = if (clip.audio.waveformSamples.size >= 48) {
                    clip.audio.waveformSamples
                } else {
                    VideoWaveformExtractor.extractWaveformSamples(
                        context = context,
                        uri = VideoWaveformExtractor.parseUriOrFile(clip.sourceUri!!),
                        sampleCount = 128
                    )
                }
                VideoWaveformExtractor.detectBeatMarkers(
                    samples = samples,
                    durationMs = clip.durationMs,
                    startOffsetMs = clip.startTimeMs
                )
            }
            _state.update { it.copy(isProbingMedia = false) }
            if (beats.isEmpty()) {
                _state.update { it.copy(statusBanner = "No se detectaron picos musicales claros en este clip.") }
                return@launch
            }
            commitProjectChange { p ->
                val merged = (p.beatMarkersMs + beats).distinct().sorted()
                p.copy(beatMarkersMs = merged)
            }
            _state.update { it.copy(statusBanner = "Detectados ${beats.size} beats para ajuste en línea de tiempo.") }
        }
    }

    fun clearBeatMarkers() {
        commitProjectChange { it.copy(beatMarkersMs = emptyList()) }
    }

    fun synthesizeTtsVoiceover(
        text: String,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            _state.update { it.copy(statusBanner = "Escribe el texto que quieres convertir en voz.") }
            return
        }
        scope.launch {
            _state.update { it.copy(isSynthesizingTts = true) }
            val dir = File(context.filesDir, "kuro_editor/voiceovers").apply { mkdirs() }
            val outFile = File(dir, "tts_${System.currentTimeMillis()}.wav")
            val success = withTimeoutOrNull(18_000L) {
                synthesizeTextToWav(clean, speechRate.coerceIn(0.5f, 2f), pitch.coerceIn(0.6f, 1.5f), outFile)
            } == true

            if (!success || !outFile.exists() || outFile.length() < 64L) {
                _state.update {
                    it.copy(
                        isSynthesizingTts = false,
                        statusBanner = "No se pudo sintetizar la voz TTS en este dispositivo."
                    )
                }
                return@launch
            }

            val uri = Uri.fromFile(outFile)
            val probed = VideoWaveformExtractor.probeMediaAsset(context, uri, EditorClipKind.AUDIO)
            val clip = EditorClip(
                kind = EditorClipKind.AUDIO,
                displayName = "Voz TTS: ${clean.take(16)}",
                sourceUri = uri.toString(),
                sourceDurationMs = probed.durationMs,
                trimStartMs = 0L,
                trimEndMs = probed.durationMs,
                audio = EditorAudioSettings(
                    isVoiceover = true,
                    waveformSamples = probed.waveformSamples
                )
            )
            val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
                _state.value.project,
                EditorTrackType.AUDIO,
                clip,
                _state.value.playheadMs
            )
            _state.update { it.copy(isSynthesizingTts = false) }
            commitProjectChange(selectedClipId = placed.id, toolTab = EditorToolTab.AUDIO) { nextProj }
            _state.update { it.copy(statusBanner = "Locución TTS añadida a la pista de audio.") }
        }
    }

    @Suppress("DEPRECATION")
    fun startVoiceoverRecording() {
        if (_state.value.isRecordingVoiceover) return
        val dir = File(context.filesDir, "kuro_editor/voiceovers").apply { mkdirs() }
        val outFile = File(dir, "mic_${System.currentTimeMillis()}.m4a")
        recordingStartPlayheadMs = _state.value.playheadMs

        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }

        val started = runCatching {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128_000)
            recorder.setAudioSamplingRate(44_100)
            recorder.setOutputFile(outFile.absolutePath)
            recorder.prepare()
            recorder.start()
            true
        }.getOrElse { err ->
            runCatching { recorder.release() }
            _state.update { it.copy(statusBanner = "No se pudo iniciar el micrófono: ${err.message}") }
            false
        }

        if (!started) return
        voiceRecorder = recorder
        recordingFile = outFile
        _state.update { it.copy(isRecordingVoiceover = true, recordingVoiceoverElapsedMs = 0L) }

        recordingTickerJob?.cancel()
        recordingTickerJob = scope.launch {
            val t0 = System.currentTimeMillis()
            while (isActive && _state.value.isRecordingVoiceover) {
                delay(150L)
                _state.update { it.copy(recordingVoiceoverElapsedMs = System.currentTimeMillis() - t0) }
            }
        }
    }

    fun stopVoiceoverRecording() {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        val recorder = voiceRecorder
        val file = recordingFile
        voiceRecorder = null
        recordingFile = null
        _state.update { it.copy(isRecordingVoiceover = false, recordingVoiceoverElapsedMs = 0L) }

        if (recorder == null || file == null) return
        runCatching { recorder.stop() }
        runCatching { recorder.release() }

        if (!file.exists() || file.length() < 256L) {
            _state.update { it.copy(statusBanner = "Grabación demasiado corta para guardar.") }
            return
        }

        scope.launch {
            _state.update { it.copy(isProbingMedia = true) }
            val uri = Uri.fromFile(file)
            val probed = VideoWaveformExtractor.probeMediaAsset(context, uri, EditorClipKind.AUDIO)
            val clip = EditorClip(
                kind = EditorClipKind.AUDIO,
                displayName = "Voz Mic",
                sourceUri = uri.toString(),
                sourceDurationMs = probed.durationMs,
                trimStartMs = 0L,
                trimEndMs = probed.durationMs,
                audio = EditorAudioSettings(
                    isVoiceover = true,
                    waveformSamples = probed.waveformSamples
                )
            )
            val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
                _state.value.project,
                EditorTrackType.AUDIO,
                clip,
                recordingStartPlayheadMs
            )
            _state.update { it.copy(isProbingMedia = false) }
            commitProjectChange(selectedClipId = placed.id, toolTab = EditorToolTab.AUDIO) { nextProj }
            _state.update { it.copy(statusBanner = "Voz grabada añadida a A1.") }
        }
    }

    private suspend fun synthesizeTextToWav(
        text: String,
        speechRate: Float,
        pitch: Float,
        outFile: File
    ): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            var ttsRef: TextToSpeech? = null
            val utteranceId = "kuro_tts_${System.currentTimeMillis()}"
            ttsRef = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    runCatching { ttsRef?.shutdown() }
                    if (cont.isActive) cont.resume(false)
                    return@TextToSpeech
                }
                val tts = ttsRef ?: run {
                    if (cont.isActive) cont.resume(false)
                    return@TextToSpeech
                }
                tts.language = Locale.getDefault()
                tts.setSpeechRate(speechRate)
                tts.setPitch(pitch)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) {
                        runCatching { tts.shutdown() }
                        if (cont.isActive) cont.resume(true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        runCatching { tts.shutdown() }
                        if (cont.isActive) cont.resume(false)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        runCatching { tts.shutdown() }
                        if (cont.isActive) cont.resume(false)
                    }
                })
                val res = tts.synthesizeToFile(text, Bundle(), outFile, utteranceId)
                if (res != TextToSpeech.SUCCESS) {
                    runCatching { tts.shutdown() }
                    if (cont.isActive) cont.resume(false)
                }
            }
            cont.invokeOnCancellation {
                runCatching { ttsRef?.stop() }
                runCatching { ttsRef?.shutdown() }
            }
        }
    }

    fun toggleTrackMute(trackId: String) {
        commitProjectChange { p ->
            p.copy(tracks = p.tracks.map { if (it.id == trackId) it.copy(isMuted = !it.isMuted) else it })
        }
    }

    fun toggleTrackHidden(trackId: String) {
        commitProjectChange { p ->
            p.copy(tracks = p.tracks.map { if (it.id == trackId) it.copy(isHidden = !it.isHidden) else it })
        }
    }

    fun toggleTrackLock(trackId: String) {
        commitProjectChange { p ->
            p.copy(tracks = p.tracks.map { if (it.id == trackId) it.copy(isLocked = !it.isLocked) else it })
        }
    }

    fun importDeviceMedia(uris: List<Uri>, kind: EditorClipKind, targetTrack: EditorTrackType? = null) {
        if (uris.isEmpty()) return
        scope.launch {
            _state.update { it.copy(isProbingMedia = true) }
            val resolvedTrack = targetTrack ?: when (kind) {
                EditorClipKind.AUDIO -> EditorTrackType.AUDIO
                else -> EditorTrackType.MAIN_VIDEO
            }
            var working = _state.value.project
            var lastClipId: String? = null
            for (uri in uris) {
                val probed = VideoWaveformExtractor.probeMediaAsset(context, uri, kind)
                val clip = EditorClip(
                    kind = kind,
                    displayName = probed.displayName,
                    sourceUri = uri.toString(),
                    thumbnailPath = probed.thumbnailPath,
                    sourceDurationMs = probed.durationMs,
                    trimStartMs = 0L,
                    trimEndMs = probed.durationMs,
                    sourceWidth = probed.width,
                    sourceHeight = probed.height,
                    audio = EditorAudioSettings(waveformSamples = probed.waveformSamples)
                )
                val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
                    working,
                    resolvedTrack,
                    clip,
                    _state.value.playheadMs
                )
                working = nextProj
                lastClipId = placed.id
            }
            _state.update { it.copy(isProbingMedia = false) }
            commitProjectChange(selectedClipId = lastClipId) { working }
            refreshMissingFilmstrips(working)
        }
    }

    fun addKuroLibraryVideo(video: VideoItem, targetTrack: EditorTrackType = EditorTrackType.MAIN_VIDEO) {
        val rawPath = video.internalPath?.takeIf { File(it).exists() } ?: video.fileUri
        if (rawPath.isNullOrBlank()) {
            _state.update { it.copy(statusBanner = "El vídeo seleccionado no tiene archivo disponible.") }
            return
        }
        val uri = VideoWaveformExtractor.parseUriOrFile(rawPath)
        scope.launch {
            _state.update { it.copy(isProbingMedia = true) }
            val probed = VideoWaveformExtractor.probeMediaAsset(context, uri, EditorClipKind.VIDEO)
            val dur = (if (video.durationMs > 0L) video.durationMs else probed.durationMs).coerceAtLeast(500L)
            val clip = EditorClip(
                kind = EditorClipKind.VIDEO,
                displayName = video.title.ifBlank { probed.displayName },
                sourceUri = uri.toString(),
                kuroVideoId = video.id,
                thumbnailPath = video.thumbnailPath ?: probed.thumbnailPath,
                sourceDurationMs = dur,
                trimStartMs = 0L,
                trimEndMs = dur,
                sourceWidth = if (video.width > 0) video.width else probed.width,
                sourceHeight = if (video.height > 0) video.height else probed.height,
                audio = EditorAudioSettings(waveformSamples = probed.waveformSamples)
            )
            val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
                _state.value.project,
                targetTrack,
                clip,
                _state.value.playheadMs
            )
            _state.update { it.copy(isProbingMedia = false) }
            commitProjectChange(selectedClipId = placed.id) { nextProj }
            refreshMissingFilmstrips(nextProj)
        }
    }

    fun addTextClip(
        text: String = "Título Kuro Studio",
        animation: EditorTextAnimation = EditorTextAnimation.FADE,
        karaoke: Boolean = false
    ) {
        val clip = EditorClip(
            kind = EditorClipKind.TEXT,
            displayName = text.take(18).ifBlank { "Texto" },
            sourceDurationMs = 3500L,
            trimStartMs = 0L,
            trimEndMs = 3500L,
            textStyle = EditorTextStyle(
                text = text,
                animation = animation,
                karaokeEnabled = karaoke
            )
        )
        val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
            _state.value.project,
            EditorTrackType.TEXT_SUBTITLE,
            clip,
            _state.value.playheadMs
        )
        commitProjectChange(selectedClipId = placed.id, toolTab = EditorToolTab.TEXT) { nextProj }
    }

    fun addQuickSubtitleClip(text: String = "Subtítulo sincronizado karaoke", karaoke: Boolean = true) {
        val dur = 3500L
        val cue = EditorSubtitleCue(startMs = 0L, endMs = dur, text = text)
        val clip = EditorClip(
            kind = EditorClipKind.SUBTITLE,
            displayName = "Sub: ${text.take(14)}",
            sourceDurationMs = dur,
            trimStartMs = 0L,
            trimEndMs = dur,
            textStyle = EditorTextStyle(
                text = text,
                fontSizeSp = 22f,
                bgPillEnabled = true,
                karaokeEnabled = karaoke,
                animation = if (karaoke) EditorTextAnimation.KARAOKE_WAVE else EditorTextAnimation.FADE
            ),
            subtitleCues = listOf(cue)
        )
        val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
            _state.value.project,
            EditorTrackType.TEXT_SUBTITLE,
            clip,
            _state.value.playheadMs
        )
        commitProjectChange(selectedClipId = placed.id, toolTab = EditorToolTab.TEXT) { nextProj }
    }

    fun importSrtFile(uri: Uri) {
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                _state.update { it.copy(statusBanner = "No se pudo leer el archivo SRT.") }
                return@launch
            }
            val cues = SrtSubtitleParser.parse(raw)
            if (cues.isEmpty()) {
                _state.update { it.copy(statusBanner = "El archivo no contiene subtítulos SRT válidos.") }
                return@launch
            }
            val totalSpan = cues.maxOf { it.endMs }.coerceAtLeast(1000L)
            val clip = EditorClip(
                kind = EditorClipKind.SUBTITLE,
                displayName = "SRT (${cues.size} líneas)",
                sourceDurationMs = totalSpan,
                trimStartMs = 0L,
                trimEndMs = totalSpan,
                textStyle = EditorTextStyle(
                    text = cues.first().text,
                    fontSizeSp = 21f,
                    bgPillEnabled = true,
                    karaokeEnabled = true,
                    animation = EditorTextAnimation.FADE
                ),
                subtitleCues = cues
            )
            val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
                _state.value.project,
                EditorTrackType.TEXT_SUBTITLE,
                clip,
                0L
            )
            commitProjectChange(selectedClipId = placed.id, toolTab = EditorToolTab.TEXT) { nextProj }
        }
    }

    fun addShapeOrSticker(shapeType: EditorShapeType = EditorShapeType.RECTANGLE, emoji: String? = null) {
        val isSticker = !emoji.isNullOrBlank()
        val clip = EditorClip(
            kind = if (isSticker) EditorClipKind.STICKER else EditorClipKind.SHAPE,
            displayName = if (isSticker) "Sticker $emoji" else shapeType.label,
            sourceDurationMs = 3000L,
            trimStartMs = 0L,
            trimEndMs = 3000L,
            shapeStyle = EditorShapeStyle(
                shapeType = shapeType,
                stickerEmoji = emoji,
                animation = EditorTextAnimation.POP
            )
        )
        val (nextProj, placed) = VideoEditorTimelineOps.addClipToTrack(
            _state.value.project,
            EditorTrackType.GRAPHICS,
            clip,
            _state.value.playheadMs
        )
        commitProjectChange(selectedClipId = placed.id, toolTab = EditorToolTab.GRAPHICS) { nextProj }
    }

    fun splitSelectedClipAtPlayhead() {
        val st = _state.value
        val clipId = st.selectedClipId ?: return
        val next = VideoEditorTimelineOps.splitClipAt(st.project, clipId, st.playheadMs)
        if (next == null) {
            _state.update { it.copy(statusBanner = "Sitúa el cabezal dentro del clip para dividirlo.") }
            return
        }
        commitProjectChange { next }
    }

    fun deleteSelectedClip(rippleDelete: Boolean) {
        val clipId = _state.value.selectedClipId ?: return
        commitProjectChange(selectedClipId = null) { p ->
            VideoEditorTimelineOps.deleteClip(p, clipId, rippleDelete)
        }
    }

    fun duplicateSelectedClip() {
        val clipId = _state.value.selectedClipId ?: return
        val (next, clone) = VideoEditorTimelineOps.duplicateClip(_state.value.project, clipId)
        commitProjectChange(selectedClipId = clone?.id) { next }
    }

    fun reorderSelectedMainClip(delta: Int) {
        val clipId = _state.value.selectedClipId ?: return
        commitProjectChange { p ->
            VideoEditorTimelineOps.reorderMainClip(p, clipId, delta)
        }
    }

    fun moveClip(clipId: String, newStartMs: Long) {
        val snap = _state.value.snapEnabled
        commitProjectChange { p ->
            VideoEditorTimelineOps.moveClip(p, clipId, newStartMs, snap)
        }
    }

    fun updateSelectedClip(transform: (EditorClip) -> EditorClip) {
        val clipId = _state.value.selectedClipId ?: return
        commitProjectChange { p ->
            VideoEditorTimelineOps.updateClip(p, clipId, transform)
        }
    }

    fun updateSelectedTransform(transform: (EditorTransform) -> EditorTransform) {
        updateSelectedClip { it.copy(transform = transform(it.transform)) }
    }

    fun updateSelectedColor(transform: (EditorColorAdjustments) -> EditorColorAdjustments) {
        updateSelectedClip { it.copy(color = transform(it.color)) }
    }

    fun updateSelectedAudio(transform: (EditorAudioSettings) -> EditorAudioSettings) {
        updateSelectedClip { it.copy(audio = transform(it.audio)) }
    }

    fun updateSelectedTextStyle(transform: (EditorTextStyle) -> EditorTextStyle) {
        updateSelectedClip { clip ->
            val current = clip.textStyle ?: EditorTextStyle()
            val updated = transform(current)
            val updatedCues = if (clip.kind == EditorClipKind.SUBTITLE && clip.subtitleCues.size <= 1) {
                listOf(EditorSubtitleCue(startMs = 0L, endMs = clip.durationMs, text = updated.text))
            } else clip.subtitleCues
            clip.copy(
                displayName = updated.text.take(18).ifBlank { clip.displayName },
                textStyle = updated,
                subtitleCues = updatedCues
            )
        }
    }

    fun updateSelectedShapeStyle(transform: (EditorShapeStyle) -> EditorShapeStyle) {
        updateSelectedClip { clip ->
            val current = clip.shapeStyle ?: EditorShapeStyle()
            clip.copy(shapeStyle = transform(current))
        }
    }

    fun addOrUpdateKeyframeAtPlayhead() {
        val st = _state.value
        val clipId = st.selectedClipId ?: return
        commitProjectChange { p ->
            VideoEditorTimelineOps.upsertKeyframe(p, clipId, st.playheadMs)
        }
    }

    fun removeKeyframe(keyframeId: String) {
        updateSelectedClip { clip ->
            clip.copy(keyframes = clip.keyframes.filterNot { it.id == keyframeId })
        }
    }

    fun startExport(
        config: EditorExportConfig,
        onSaveToKuroVideos: suspend (File, String) -> Result<VideoItem>,
        onExportToDevice: suspend (File, String) -> Result<Unit>,
        onNotify: (String) -> Unit
    ) {
        val st = _state.value
        val safeTitle = config.title.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "Kuro_Edit" }
        val ext = if (config.format.extension == "webm") "mp4" else config.format.extension
        val outFile = File(store.getTempExportDir(), "${safeTitle}_${System.currentTimeMillis()}.$ext")
        engine.startExport(
            project = st.project,
            config = config,
            outputFile = outFile,
            onCompleted = { file ->
                scope.launch {
                    val msgs = mutableListOf<String>()
                    if (config.saveToKuroVideos && ext == "mp4") {
                        onSaveToKuroVideos(file, "$safeTitle.$ext").onSuccess {
                            msgs.add("Guardado en Kuro Vídeos")
                        }.onFailure { err ->
                            msgs.add("Error guardando en Vídeos: ${err.message}")
                        }
                    }
                    if (config.exportToDevice || ext != "mp4") {
                        onExportToDevice(file, "$safeTitle.$ext").onSuccess {
                            msgs.add("Exportado al dispositivo ($ext)")
                        }.onFailure { err ->
                            msgs.add("Error exportando al dispositivo: ${err.message}")
                        }
                    }
                    onNotify(msgs.joinToString(" · ").ifBlank { "Exportación completada" })
                }
            },
            onError = { err ->
                onNotify("Error de exportación: $err")
            }
        )
    }

    fun cancelExport() = engine.cancelExport()

    fun clearExportStatus() = engine.clearExportStatus()

    private fun commitProjectChange(
        selectedClipId: String? = _state.value.selectedClipId,
        toolTab: EditorToolTab = _state.value.activeToolTab,
        transform: (VideoEditorProject) -> VideoEditorProject
    ) {
        val current = _state.value.project
        val updated = transform(current)
        if (updated == current) {
            _state.update { it.copy(selectedClipId = selectedClipId, activeToolTab = toolTab) }
            return
        }
        undoStack.addLast(current)
        while (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        val total = updated.totalDurationMs
        _state.update {
            it.copy(
                project = updated,
                selectedClipId = selectedClipId,
                activeToolTab = toolTab,
                playheadMs = it.playheadMs.coerceIn(0L, total),
                canUndo = undoStack.isNotEmpty(),
                canRedo = false
            )
        }
        scheduleAutoSave(updated)
    }

    private fun applyProjectWithoutHistory(project: VideoEditorProject) {
        val total = project.totalDurationMs
        _state.update {
            val validSelected = if (project.findClip(it.selectedClipId) != null) it.selectedClipId else null
            it.copy(
                project = project,
                selectedClipId = validSelected,
                playheadMs = it.playheadMs.coerceIn(0L, total),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleAutoSave(project)
    }

    private fun scheduleAutoSave(project: VideoEditorProject) {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(350L)
            store.saveProject(project)
        }
    }

    private suspend fun refreshMissingFilmstrips(project: VideoEditorProject) {
        val videoClips = project.tracks.flatMap { it.clips }
            .filter { it.kind == EditorClipKind.VIDEO && !it.sourceUri.isNullOrBlank() }
        for (clip in videoClips) {
            if (_state.value.filmstripsByClipId.containsKey(clip.id)) continue
            val paths = VideoWaveformExtractor.extractFilmstripPaths(
                context = context,
                uriString = clip.sourceUri!!,
                trimStartMs = clip.trimStartMs,
                trimEndMs = clip.trimEndMs,
                count = 6
            )
            if (paths.isNotEmpty()) {
                _state.update { st ->
                    st.copy(filmstripsByClipId = st.filmstripsByClipId + (clip.id to paths))
                }
            }
        }
    }
}
