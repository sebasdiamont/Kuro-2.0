package com.example

import com.example.data.editor.EditorAspectRatio
import com.example.data.editor.EditorClip
import com.example.data.editor.EditorClipKind
import com.example.data.editor.EditorColorAdjustments
import com.example.data.editor.EditorColorWheel
import com.example.data.editor.EditorKeyframe
import com.example.data.editor.EditorKeyframeEasing
import com.example.data.editor.EditorProjectTemplate
import com.example.data.editor.EditorSpeedCurvePreset
import com.example.data.editor.EditorTimelineMarker
import com.example.data.editor.EditorTrackType
import com.example.data.editor.SrtSubtitleParser
import com.example.data.editor.VideoEditorProject
import com.example.data.editor.VideoWaveformExtractor
import com.example.ui.editor.VideoEditorTimelineOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEditorTimelineOpsTest {

    @Test
    fun addSplitDuplicateRippleDeleteAndReorder_behaveDeterministically() {
        val base = VideoEditorProject(name = "Test Project")
        val clipA = EditorClip(
            id = "clip_a",
            kind = EditorClipKind.VIDEO,
            displayName = "Clip A",
            sourceUri = "file:///a.mp4",
            sourceDurationMs = 10_000L,
            trimStartMs = 0L,
            trimEndMs = 10_000L
        )
        val clipB = EditorClip(
            id = "clip_b",
            kind = EditorClipKind.VIDEO,
            displayName = "Clip B",
            sourceUri = "file:///b.mp4",
            sourceDurationMs = 6_000L,
            trimStartMs = 0L,
            trimEndMs = 6_000L
        )

        val (afterAddA, placedA) = VideoEditorTimelineOps.addClipToTrack(base, EditorTrackType.MAIN_VIDEO, clipA, 0L)
        assertEquals(0L, placedA.startTimeMs)
        val (afterAddB, placedB) = VideoEditorTimelineOps.addClipToTrack(afterAddA, EditorTrackType.MAIN_VIDEO, clipB, 0L)
        assertEquals(10_000L, placedB.startTimeMs)
        assertEquals(16_000L, afterAddB.totalDurationMs)

        // Split Clip A at 4000ms -> 4000ms + 6000ms
        val afterSplit = VideoEditorTimelineOps.splitClipAt(afterAddB, "clip_a", 4_000L)
        assertNotNull(afterSplit)
        afterSplit!!
        val mainClips = afterSplit.tracks.first { it.type == EditorTrackType.MAIN_VIDEO }.clips
        assertEquals(3, mainClips.size)
        assertEquals(4_000L, mainClips[0].durationMs)
        assertEquals(6_000L, mainClips[1].durationMs)

        // Duplicate middle split clip
        val (afterDup, cloned) = VideoEditorTimelineOps.duplicateClip(afterSplit, mainClips[1].id)
        assertNotNull(cloned)
        assertEquals(22_000L, afterDup.totalDurationMs)

        // Ripple delete removes cloned clip and closes gap
        val afterDelete = VideoEditorTimelineOps.deleteClip(afterDup, cloned!!.id, rippleDelete = true)
        assertEquals(16_000L, afterDelete.totalDurationMs)

        // Reorder last clip earlier on MAIN_VIDEO
        val reordered = VideoEditorTimelineOps.reorderMainClip(afterDelete, "clip_b", -1)
        val reorderedClips = reordered.tracks.first { it.type == EditorTrackType.MAIN_VIDEO }.clips
        assertEquals("clip_b", reorderedClips[1].id)
        assertEquals(4_000L, reorderedClips[1].startTimeMs)
    }

    @Test
    fun moveOverlayClipWithMagneticSnap_andKeyframeInterpolation_andSrtParse() {
        val base = VideoEditorProject()
        val videoClip = EditorClip(
            id = "v1",
            kind = EditorClipKind.VIDEO,
            displayName = "Intro",
            sourceDurationMs = 5_000L,
            trimStartMs = 0L,
            trimEndMs = 5_000L
        )
        val (withVideo, _) = VideoEditorTimelineOps.addClipToTrack(base, EditorTrackType.MAIN_VIDEO, videoClip, 0L)
        val textClip = EditorClip(
            id = "t1",
            kind = EditorClipKind.TEXT,
            displayName = "Título",
            sourceDurationMs = 3_000L,
            trimStartMs = 0L,
            trimEndMs = 3_000L,
            keyframes = listOf(
                EditorKeyframe(id = "k1", relativeTimeMs = 0L, posX = 0f, scale = 1f, easing = EditorKeyframeEasing.LINEAR),
                EditorKeyframe(id = "k2", relativeTimeMs = 1_000L, posX = 0.5f, scale = 2f, easing = EditorKeyframeEasing.LINEAR)
            )
        )
        val (withText, _) = VideoEditorTimelineOps.addClipToTrack(withVideo, EditorTrackType.TEXT_SUBTITLE, textClip, 1_000L)

        // Move near endTimeMs (5000ms) -> snaps cleanly within 180ms threshold
        val snapped = VideoEditorTimelineOps.moveClip(withText, "t1", desiredStartMs = 4_910L, snapEnabled = true)
        val movedText = snapped.findClip("t1")!!.second
        assertEquals(5_000L, movedText.startTimeMs)

        val midTf = movedText.evaluateTransformAt(500L)
        assertEquals(0.25f, midTf.posX, 0.01f)
        assertEquals(1.5f, midTf.scale, 0.01f)

        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            <i>Hola mundo</i>

            2
            00:00:04,200 --> 00:00:06,100
            Segunda línea
        """.trimIndent()
        val cues = SrtSubtitleParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(4_000L, cues[0].endMs)
        assertEquals("Hola mundo", cues[0].text)
        assertTrue(cues[1].startMs == 4_200L)
    }

    @Test
    fun beatDetection_snapToBeatAndMarker_speedCurves_templates_andColorWheel() {
        // Peak energy beat detection
        val samples = listOf(0.1f, 0.15f, 0.85f, 0.2f, 0.15f, 0.12f, 0.90f, 0.25f, 0.1f, 0.12f, 0.88f, 0.2f)
        val beats = VideoWaveformExtractor.detectBeatMarkers(samples, durationMs = 6_000L)
        assertTrue(beats.size >= 2)

        // Snap to beat / timeline marker
        val base = VideoEditorProject(
            beatMarkersMs = listOf(2_500L),
            markers = listOf(EditorTimelineMarker(timeMs = 4_200L, label = "Drop"))
        )
        val textClip = EditorClip(id = "t_snap", kind = EditorClipKind.TEXT, displayName = "Snap", sourceDurationMs = 1_500L, trimEndMs = 1_500L)
        val (withText, _) = VideoEditorTimelineOps.addClipToTrack(base, EditorTrackType.TEXT_SUBTITLE, textClip, 0L)
        val snappedToBeat = VideoEditorTimelineOps.moveClip(withText, "t_snap", desiredStartMs = 2_430L, snapEnabled = true)
        assertEquals(2_500L, snappedToBeat.findClip("t_snap")!!.second.startTimeMs)
        val snappedToMarker = VideoEditorTimelineOps.moveClip(snappedToBeat, "t_snap", desiredStartMs = 4_290L, snapEnabled = true)
        assertEquals(4_200L, snappedToMarker.findClip("t_snap")!!.second.startTimeMs)

        // Templates
        val reel = VideoEditorProject.createFromTemplate(EditorProjectTemplate.REEL_TIKTOK_9_16)
        assertEquals(EditorAspectRatio.RATIO_9_16, reel.aspectRatio)
        assertTrue(reel.tracks.first { it.type == EditorTrackType.TEXT_SUBTITLE }.clips.isNotEmpty())

        // Speed curves & Color grading identity check
        val speedClip = EditorClip(kind = EditorClipKind.VIDEO, displayName = "Ramp", speed = 1f, speedCurvePreset = EditorSpeedCurvePreset.HERO)
        assertTrue(speedClip.effectiveSpeedAt(0.5f) > speedClip.effectiveSpeedAt(0f))
        assertFalse(EditorColorAdjustments(colorWheel = EditorColorWheel(liftR = 0.2f)).isIdentity())
    }
}
