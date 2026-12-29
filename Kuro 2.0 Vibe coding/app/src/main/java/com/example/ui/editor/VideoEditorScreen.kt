package com.example.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.example.data.editor.EditorClipKind
import com.example.data.editor.EditorTrackType
import com.example.data.model.VideoItem
import com.example.ui.theme.LocalKuroColors
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun VideoEditorScreen(
    controller: VideoEditorController,
    kuroVideos: List<VideoItem>,
    onSaveToKuroVideos: suspend (File, String) -> Result<VideoItem>,
    onExportToDevice: suspend (File, String) -> Result<Unit>,
    onNotify: (String) -> Unit,
    onBack: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val state by controller.state.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)

    var showImportSheet by remember { mutableStateOf(false) }
    var showKuroPicker by remember { mutableStateOf(false) }
    var showProjectsDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingTargetTrack by remember { mutableStateOf(EditorTrackType.MAIN_VIDEO) }

    val selectedClip = remember(state.project, state.selectedClipId) {
        state.project.findClip(state.selectedClipId)?.second
    }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (!msg.isNullOrBlank()) {
            onNotify(msg)
            controller.clearBanner()
        }
    }

    // Zero-permission Photo Picker for Videos/Images (Google Play Policy compliant)
    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        val videos = mutableListOf<Uri>()
        val images = mutableListOf<Uri>()
        uris.forEach { uri ->
            val mime = resolver.getType(uri).orEmpty()
            if (mime.startsWith("image/")) images.add(uri) else videos.add(uri)
        }
        if (videos.isNotEmpty()) {
            controller.importDeviceMedia(videos, EditorClipKind.VIDEO, pendingTargetTrack)
        }
        if (images.isNotEmpty()) {
            controller.importDeviceMedia(images, EditorClipKind.IMAGE, pendingTargetTrack)
        }
    }

    // SAF OpenDocument for Audio files
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            controller.importDeviceMedia(uris, EditorClipKind.AUDIO, EditorTrackType.AUDIO)
        }
    }

    // SAF OpenDocument for SRT/VTT subtitle files
    val srtPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            controller.importSrtFile(uri)
        }
    }

    // Runtime permission flow only when recording mic voiceover
    val recordAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            controller.startVoiceoverRecording()
        } else {
            controller.showMessage("Permiso de micrófono denegado para grabar voz.")
        }
    }

    val requestVoiceoverRecord = {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            controller.startVoiceoverRecording()
        } else {
            recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        VideoEditorTopBar(
            project = state.project,
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            onOpenProjects = { showProjectsDialog = true },
            onOpenImportSheet = { showImportSheet = true },
            onUndo = controller::undo,
            onRedo = controller::redo,
            onSelectAspectRatio = controller::setAspectRatio,
            onOpenExport = {
                controller.setPlaying(false)
                showExportDialog = true
            }
        )

        if (state.isProbingMedia) {
            LinearProgressIndicator(
                color = kuro.accent,
                trackColor = kuro.bgElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        }

        // Live Video + Canvas Overlay Stage
        VideoEditorPreviewStage(
            project = state.project,
            playheadMs = state.playheadMs,
            isPlaying = state.isPlaying,
            selectedClipId = state.selectedClipId,
            onPlayheadTick = controller::setPlayhead,
            onPlaybackStopped = { controller.setPlaying(false) },
            onTogglePlaying = controller::togglePlaying,
            onSeekMs = { ms ->
                controller.setPlaying(false)
                controller.setPlayhead(ms)
            },
            onToggleSafeZones = controller::toggleSafeZones,
            onSelectClip = controller::selectClip,
            onOpenImport = { showImportSheet = true },
            modifier = Modifier.weight(0.38f)
        )

        // Multi-Track Non-Linear Timeline
        VideoEditorTimelineSection(
            project = state.project,
            playheadMs = state.playheadMs,
            selectedClipId = state.selectedClipId,
            timelineZoom = state.timelineZoom,
            snapEnabled = state.snapEnabled,
            filmstripsByClipId = state.filmstripsByClipId,
            onSeekMs = { ms ->
                controller.setPlaying(false)
                controller.setPlayhead(ms)
            },
            onSelectClip = controller::selectClip,
            onMoveClip = controller::moveClip,
            onSplitClip = controller::splitSelectedClipAtPlayhead,
            onDuplicateClip = controller::duplicateSelectedClip,
            onDeleteClip = controller::deleteSelectedClip,
            onAddKeyframe = controller::addOrUpdateKeyframeAtPlayhead,
            onAddMarker = { controller.addMarkerAtPlayhead() },
            onDetectBeats = controller::detectBeatsForSelectedClip,
            onToggleSnap = controller::toggleSnap,
            onZoomChange = controller::setTimelineZoom,
            onToggleTrackMute = controller::toggleTrackMute,
            onToggleTrackHidden = controller::toggleTrackHidden,
            onToggleTrackLock = controller::toggleTrackLock,
            onOpenImport = { showImportSheet = true },
            modifier = Modifier.weight(0.32f)
        )

        // Tool Inspector Dock
        VideoEditorToolInspector(
            project = state.project,
            selectedClip = selectedClip,
            activeTab = state.activeToolTab,
            playheadMs = state.playheadMs,
            isSynthesizingTts = state.isSynthesizingTts,
            isRecordingVoiceover = state.isRecordingVoiceover,
            recordingVoiceoverElapsedMs = state.recordingVoiceoverElapsedMs,
            onSelectTab = controller::selectToolTab,
            controller = controller,
            onOpenImportSheet = { showImportSheet = true },
            onPickSrtFile = { srtPickerLauncher.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*")) },
            onPickAudioFile = { audioPickerLauncher.launch(arrayOf("audio/*")) },
            onRequestRecordVoiceover = requestVoiceoverRecord,
            onStopRecordVoiceover = controller::stopVoiceoverRecording,
            modifier = Modifier.weight(0.30f)
        )
    }

    if (showImportSheet) {
        VideoEditorImportSheetDialog(
            onPickVideoOrImageMain = {
                pendingTargetTrack = EditorTrackType.MAIN_VIDEO
                visualPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onPickOverlayMedia = {
                pendingTargetTrack = EditorTrackType.OVERLAY_PIP
                visualPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onOpenKuroVideosPicker = { showKuroPicker = true },
            onPickAudio = { audioPickerLauncher.launch(arrayOf("audio/*")) },
            onAddText = { controller.addTextClip() },
            onPickSrt = { srtPickerLauncher.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*")) },
            onAddSticker = { controller.addShapeOrSticker(emoji = "✨") },
            onDismiss = { showImportSheet = false }
        )
    }

    if (showKuroPicker) {
        VideoEditorKuroLibraryPickerDialog(
            videos = kuroVideos,
            onSelectVideo = { vid -> controller.addKuroLibraryVideo(vid) },
            onDismiss = { showKuroPicker = false }
        )
    }

    if (showProjectsDialog) {
        VideoEditorProjectsDialog(
            projects = state.projects,
            activeProjectId = state.project.id,
            onCreateNew = { controller.createNewProject() },
            onCreateFromTemplate = controller::createProjectFromTemplate,
            onSelectProject = controller::switchProject,
            onDeleteProject = controller::deleteProject,
            onDismiss = { showProjectsDialog = false }
        )
    }

    if (showExportDialog) {
        VideoEditorExportDialog(
            project = state.project,
            exportState = state.exportState,
            onStartExport = { cfg ->
                controller.startExport(
                    config = cfg,
                    onSaveToKuroVideos = onSaveToKuroVideos,
                    onExportToDevice = onExportToDevice,
                    onNotify = onNotify
                )
            },
            onCancelExport = controller::cancelExport,
            onDismiss = {
                controller.clearExportStatus()
                showExportDialog = false
            }
        )
    }
}
