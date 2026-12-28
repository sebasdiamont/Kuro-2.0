package com.example.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.editor.EditorAspectRatio
import com.example.data.editor.EditorAudioEqPreset
import com.example.data.editor.EditorBackgroundPattern
import com.example.data.editor.EditorBlendMode
import com.example.data.editor.EditorClip
import com.example.data.editor.EditorClipKind
import com.example.data.editor.EditorColorAdjustments
import com.example.data.editor.EditorColorWheel
import com.example.data.editor.EditorLutPreset
import com.example.data.editor.EditorMaskType
import com.example.data.editor.EditorProjectTemplate
import com.example.data.editor.EditorShapeType
import com.example.data.editor.EditorSpeedCurvePreset
import com.example.data.editor.EditorTextAlign
import com.example.data.editor.EditorTextAnimation
import com.example.data.editor.EditorTextFontStyle
import com.example.data.editor.EditorTransform
import com.example.data.editor.EditorTransitionType
import com.example.data.editor.VideoEditorProject
import com.example.data.editor.formatEditorTimecode
import com.example.data.model.VideoItem
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlin.math.roundToInt

@Composable
fun VideoEditorToolInspector(
    project: VideoEditorProject,
    selectedClip: EditorClip?,
    activeTab: EditorToolTab,
    playheadMs: Long,
    isSynthesizingTts: Boolean,
    isRecordingVoiceover: Boolean,
    recordingVoiceoverElapsedMs: Long,
    onSelectTab: (EditorToolTab) -> Unit,
    controller: VideoEditorController,
    onOpenImportSheet: () -> Unit,
    onPickSrtFile: () -> Unit,
    onPickAudioFile: () -> Unit,
    onRequestRecordVoiceover: () -> Unit,
    onStopRecordVoiceover: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(kuro.bgSurface)
    ) {
        // Horizontal Tool Strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(kuro.bgCard)
                .border(0.75.dp, kuro.border)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            EditorToolTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) kuro.accent else Color.Transparent)
                        .border(
                            width = 0.75.dp,
                            color = if (selected) kuro.accent else kuro.border.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("editor_tool_tab_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Inspector Content
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            when (activeTab) {
                EditorToolTab.CLIP -> ClipInspectorPanel(
                    clip = selectedClip,
                    controller = controller,
                    onOpenImportSheet = onOpenImportSheet
                )
                EditorToolTab.TRANSFORM -> TransformInspectorPanel(
                    clip = selectedClip,
                    controller = controller
                )
                EditorToolTab.COLOR -> ColorInspectorPanel(
                    clip = selectedClip,
                    controller = controller
                )
                EditorToolTab.EFFECTS -> EffectsTransitionsPanel(
                    clip = selectedClip,
                    controller = controller
                )
                EditorToolTab.TEXT -> TextSubtitleInspectorPanel(
                    clip = selectedClip,
                    controller = controller,
                    onPickSrtFile = onPickSrtFile
                )
                EditorToolTab.GRAPHICS -> GraphicsShapesPanel(
                    clip = selectedClip,
                    controller = controller
                )
                EditorToolTab.AUDIO -> AudioInspectorPanel(
                    clip = selectedClip,
                    isSynthesizingTts = isSynthesizingTts,
                    isRecordingVoiceover = isRecordingVoiceover,
                    recordingElapsedMs = recordingVoiceoverElapsedMs,
                    controller = controller,
                    onPickAudioFile = onPickAudioFile,
                    onRequestRecordVoiceover = onRequestRecordVoiceover,
                    onStopRecordVoiceover = onStopRecordVoiceover
                )
                EditorToolTab.CANVAS -> CanvasInspectorPanel(
                    project = project,
                    controller = controller
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipInspectorPanel(
    clip: EditorClip?,
    controller: VideoEditorController,
    onOpenImportSheet: () -> Unit
) {
    val kuro = LocalKuroColors.current
    if (clip == null) {
        EmptyClipPrompt(
            title = "Ningún clip seleccionado",
            subtitle = "Selecciona un clip en la línea de tiempo o añade multimedia.",
            actionLabel = "Añadir multimedia",
            onAction = onOpenImportSheet
        )
        return
    }

    Text(
        text = "${clip.displayName} · Duración ${formatEditorTimecode(clip.durationMs)}",
        fontFamily = KuroMonoFont,
        style = MaterialTheme.typography.labelSmall,
        color = kuro.accent
    )

    // Speed control (0.25x .. 4.0x)
    LabeledSliderRow(
        label = "Velocidad base",
        valueText = String.format("%.2fx", clip.speed),
        value = clip.speed,
        range = 0.25f..4.0f,
        onValueChange = { sp ->
            controller.updateSelectedClip { it.copy(speed = (sp * 20f).roundToInt() / 20f) }
        }
    )

    if (clip.kind == EditorClipKind.VIDEO || clip.kind == EditorClipKind.AUDIO) {
        Text("Curva de velocidad (Speed Ramp)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            EditorSpeedCurvePreset.entries.forEach { preset ->
                InspectorChoiceChip(label = preset.label, active = clip.speedCurvePreset == preset) {
                    controller.updateSelectedClip { it.copy(speedCurvePreset = preset) }
                }
            }
        }

        val maxDur = clip.sourceDurationMs.coerceAtLeast(1000L).toFloat()
        LabeledSliderRow(
            label = "Recorte inicio",
            valueText = formatEditorTimecode(clip.trimStartMs),
            value = clip.trimStartMs.toFloat(),
            range = 0f..(clip.trimEndMs - 300L).coerceAtLeast(0L).toFloat(),
            onValueChange = { v ->
                controller.updateSelectedClip { c ->
                    c.copy(trimStartMs = v.toLong().coerceIn(0L, (c.trimEndMs - 300L).coerceAtLeast(0L)))
                }
            }
        )
        LabeledSliderRow(
            label = "Recorte fin",
            valueText = formatEditorTimecode(clip.trimEndMs),
            value = clip.trimEndMs.toFloat(),
            range = (clip.trimStartMs + 300L).toFloat()..maxDur,
            onValueChange = { v ->
                controller.updateSelectedClip { c ->
                    c.copy(trimEndMs = v.toLong().coerceIn(c.trimStartMs + 300L, c.sourceDurationMs.coerceAtLeast(c.trimStartMs + 300L)))
                }
            }
        )
    } else {
        LabeledSliderRow(
            label = "Duración en pista",
            valueText = formatEditorTimecode(clip.durationMs),
            value = clip.trimEndMs.toFloat(),
            range = 500f..30000f,
            onValueChange = { v ->
                controller.updateSelectedClip { c ->
                    val d = v.toLong().coerceIn(500L, 60000L)
                    c.copy(trimStartMs = 0L, trimEndMs = d, sourceDurationMs = d)
                }
            }
        )
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.reorderSelectedMainClip(-1) }, shape = RoundedCornerShape(10.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Mover izq.")
        }
        OutlinedButton(onClick = { controller.reorderSelectedMainClip(1) }, shape = RoundedCornerShape(10.dp)) {
            Text("Mover der.")
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(16.dp))
        }
        OutlinedButton(
            onClick = { controller.updateSelectedClip { it.copy(isFreezeFrame = !it.isFreezeFrame) } },
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(if (clip.isFreezeFrame) "Descongelar" else "Congelar fotograma", color = if (clip.isFreezeFrame) kuro.accent else kuro.textPrimary)
        }
        if (clip.kind == EditorClipKind.VIDEO) {
            OutlinedButton(
                onClick = { controller.updateSelectedClip { it.copy(isReversed = !it.isReversed) } },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (clip.isReversed) "Reversa (On)" else "Reversa", color = if (clip.isReversed) kuro.accent else kuro.textPrimary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransformInspectorPanel(
    clip: EditorClip?,
    controller: VideoEditorController
) {
    val kuro = LocalKuroColors.current
    if (clip == null) {
        Text("Selecciona un clip para transformar, aplicar máscara, inclinación 3D o animar con keyframes.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
        return
    }
    val tf = clip.transform

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { controller.addOrUpdateKeyframeAtPlayhead() },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Diamond, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Keyframe aquí")
            }
            OutlinedButton(
                onClick = { controller.updateSelectedTransform { EditorTransform() } },
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset")
            }
        }
        Text("${clip.keyframes.size} KF", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
    }

    if (clip.keyframes.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            clip.keyframes.forEach { kf ->
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(formatEditorTimecode(kf.relativeTimeMs), fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.warning)
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Quitar keyframe",
                            tint = kuro.textMuted,
                            modifier = Modifier.size(14.dp).clickable { controller.removeKeyframe(kf.id) }
                        )
                    }
                }
            }
        }
    }

    LabeledSliderRow("Escala", String.format("%.2fx", tf.scale), tf.scale, 0.25f..3.0f) { v ->
        controller.updateSelectedTransform { it.copy(scale = v) }
    }
    LabeledSliderRow("Posición X", "${(tf.posX * 100).toInt()}%", tf.posX, -1f..1f) { v ->
        controller.updateSelectedTransform { it.copy(posX = v) }
    }
    LabeledSliderRow("Posición Y", "${(tf.posY * 100).toInt()}%", tf.posY, -1f..1f) { v ->
        controller.updateSelectedTransform { it.copy(posY = v) }
    }
    LabeledSliderRow("Rotación", "${tf.rotationDeg.toInt()}°", tf.rotationDeg, -180f..180f) { v ->
        controller.updateSelectedTransform { it.copy(rotationDeg = v) }
    }
    LabeledSliderRow("Opacidad", "${(tf.opacity * 100).toInt()}%", tf.opacity, 0f..1f) { v ->
        controller.updateSelectedTransform { it.copy(opacity = v) }
    }

    Text("Perspectiva 3D", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    LabeledSliderRow("Inclinación X (Tilt X)", "${tf.perspectiveX.toInt()}°", tf.perspectiveX, -35f..35f) { v ->
        controller.updateSelectedTransform { it.copy(perspectiveX = v) }
    }
    LabeledSliderRow("Inclinación Y (Tilt Y)", "${tf.perspectiveY.toInt()}°", tf.perspectiveY, -35f..35f) { v ->
        controller.updateSelectedTransform { it.copy(perspectiveY = v) }
    }

    Text("Máscara de recorte (Mask)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorMaskType.entries.forEach { mask ->
            InspectorChoiceChip(label = mask.label, active = tf.maskType == mask) {
                controller.updateSelectedTransform { it.copy(maskType = mask) }
            }
        }
    }
    if (tf.maskType != EditorMaskType.NONE) {
        LabeledSliderRow("Escala máscara", "${(tf.maskScale * 100).toInt()}%", tf.maskScale, 0.2f..1f) { v ->
            controller.updateSelectedTransform { it.copy(maskScale = v) }
        }
        LabeledSliderRow("Difuminado (Feather)", "${(tf.maskFeather * 100).toInt()}%", tf.maskFeather, 0f..0.5f) { v ->
            controller.updateSelectedTransform { it.copy(maskFeather = v) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Invertir máscara", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
            Switch(
                checked = tf.maskInvert,
                onCheckedChange = { inv -> controller.updateSelectedTransform { it.copy(maskInvert = inv) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
            )
        }
    }

    Text("Recorte (Crop)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    LabeledSliderRow("Izq / Der", "${(tf.cropLeft * 100).toInt()}%", tf.cropLeft, 0f..0.4f) { v ->
        controller.updateSelectedTransform { it.copy(cropLeft = v, cropRight = v) }
    }
    LabeledSliderRow("Arr / Abajo", "${(tf.cropTop * 100).toInt()}%", tf.cropTop, 0f..0.4f) { v ->
        controller.updateSelectedTransform { it.copy(cropTop = v, cropBottom = v) }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.updateSelectedTransform { it.copy(flipHorizontal = !it.flipHorizontal) } }) {
            Icon(Icons.Default.Flip, null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (tf.flipHorizontal) "Voltear H (On)" else "Voltear H")
        }
        OutlinedButton(onClick = { controller.updateSelectedTransform { it.copy(flipVertical = !it.flipVertical) } }) {
            Text(if (tf.flipVertical) "Voltear V (On)" else "Voltear V")
        }
    }

    Text("Modo de fusión (Blend)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorBlendMode.entries.forEach { bm ->
            InspectorChoiceChip(label = bm.label, active = tf.blendMode == bm) {
                controller.updateSelectedTransform { it.copy(blendMode = bm) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorInspectorPanel(
    clip: EditorClip?,
    controller: VideoEditorController
) {
    val kuro = LocalKuroColors.current
    if (clip == null) {
        Text("Selecciona un vídeo o imagen para ajustar color pro, ruedas cromáticas, LUTs o Chroma Key.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
        return
    }
    val col = clip.color
    val wheel = col.colorWheel

    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Filtros LUT cinematográficos", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        OutlinedButton(onClick = { controller.updateSelectedColor { EditorColorAdjustments() } }) {
            Text("Restablecer")
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorLutPreset.entries.forEach { lut ->
            InspectorChoiceChip(label = lut.label, active = col.lutPreset == lut) {
                controller.updateSelectedColor { it.copy(lutPreset = lut) }
            }
        }
    }

    LabeledSliderRow("Brillo", "${(col.brightness * 100).toInt()}", col.brightness, -1f..1f) { v ->
        controller.updateSelectedColor { it.copy(brightness = v) }
    }
    LabeledSliderRow("Contraste", "${(col.contrast * 100).toInt()}", col.contrast, -1f..1f) { v ->
        controller.updateSelectedColor { it.copy(contrast = v) }
    }
    LabeledSliderRow("Saturación", "${(col.saturation * 100).toInt()}", col.saturation, -1f..1f) { v ->
        controller.updateSelectedColor { it.copy(saturation = v) }
    }
    LabeledSliderRow("Exposición", "${(col.exposure * 100).toInt()}", col.exposure, -1f..1f) { v ->
        controller.updateSelectedColor { it.copy(exposure = v) }
    }
    LabeledSliderRow("Temperatura", "${(col.temperature * 100).toInt()}", col.temperature, -1f..1f) { v ->
        controller.updateSelectedColor { it.copy(temperature = v) }
    }
    LabeledSliderRow("Matiz (Tint)", "${(col.tint * 100).toInt()}", col.tint, -1f..1f) { v ->
        controller.updateSelectedColor { it.copy(tint = v) }
    }

    // HSL + Tone Curves + Noise Reduction
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("HSL y Curvas de Tono", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.accent)
            LabeledSliderRow("Tono (Hue Shift)", "${col.hueShiftDeg.toInt()}°", col.hueShiftDeg, -180f..180f) { v ->
                controller.updateSelectedColor { it.copy(hueShiftDeg = v) }
            }
            LabeledSliderRow("Luminancia", "${(col.luminance * 100).toInt()}", col.luminance, -1f..1f) { v ->
                controller.updateSelectedColor { it.copy(luminance = v) }
            }
            LabeledSliderRow("Curva · Sombras", "${(col.toneShadows * 100).toInt()}", col.toneShadows, -1f..1f) { v ->
                controller.updateSelectedColor { it.copy(toneShadows = v) }
            }
            LabeledSliderRow("Curva · Medios", "${(col.toneMids * 100).toInt()}", col.toneMids, -1f..1f) { v ->
                controller.updateSelectedColor { it.copy(toneMids = v) }
            }
            LabeledSliderRow("Curva · Altas luces", "${(col.toneHighlights * 100).toInt()}", col.toneHighlights, -1f..1f) { v ->
                controller.updateSelectedColor { it.copy(toneHighlights = v) }
            }
            LabeledSliderRow("Reducción de ruido", "${(col.noiseReduction * 100).toInt()}%", col.noiseReduction, 0f..1f) { v ->
                controller.updateSelectedColor { it.copy(noiseReduction = v) }
            }
        }
    }

    // Color Wheels (Lift / Gamma / Gain)
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Ruedas de Color (Lift / Gamma / Gain)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.accent)
                Text(
                    "Reset",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted,
                    modifier = Modifier.clickable { controller.updateSelectedColor { it.copy(colorWheel = EditorColorWheel()) } }
                )
            }
            LabeledSliderRow("Lift (Sombras) · R / B", "${(wheel.liftR * 100).toInt()} / ${(wheel.liftB * 100).toInt()}", wheel.liftR, -0.5f..0.5f) { v ->
                controller.updateSelectedColor { it.copy(colorWheel = it.colorWheel.copy(liftR = v, liftB = -v * 0.6f)) }
            }
            LabeledSliderRow("Gamma (Medios) · G", "${(wheel.gammaG * 100).toInt()}", wheel.gammaG, -0.5f..0.5f) { v ->
                controller.updateSelectedColor { it.copy(colorWheel = it.colorWheel.copy(gammaG = v)) }
            }
            LabeledSliderRow("Gain (Luces) · R / G", "${(wheel.gainR * 100).toInt()} / ${(wheel.gainG * 100).toInt()}", wheel.gainR, -0.5f..0.5f) { v ->
                controller.updateSelectedColor { it.copy(colorWheel = it.colorWheel.copy(gainR = v, gainB = -v * 0.5f)) }
            }
        }
    }

    // Chroma Key Green Screen section
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Chroma Key (Pantalla verde/azul)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Switch(
                    checked = col.chromaKeyEnabled,
                    onCheckedChange = { en -> controller.updateSelectedColor { it.copy(chromaKeyEnabled = en) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            if (col.chromaKeyEnabled) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("#00C853" to "Verde", "#2962FF" to "Azul", "#000000" to "Negro").forEach { (hex, label) ->
                        InspectorChoiceChip(label = label, active = col.chromaKeyColorHex == hex) {
                            controller.updateSelectedColor { it.copy(chromaKeyColorHex = hex) }
                        }
                    }
                }
                LabeledSliderRow("Tolerancia", "${(col.chromaSimilarity * 100).toInt()}%", col.chromaSimilarity, 0.05f..0.75f) { v ->
                    controller.updateSelectedColor { it.copy(chromaSimilarity = v) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectsTransitionsPanel(
    clip: EditorClip?,
    controller: VideoEditorController
) {
    val kuro = LocalKuroColors.current
    if (clip == null) {
        Text("Selecciona un clip para añadir efectos ópticos o transiciones.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
        return
    }
    val col = clip.color
    LabeledSliderRow("Desenfoque (Blur)", "${(col.blur * 100).toInt()}%", col.blur, 0f..1f) { v ->
        controller.updateSelectedColor { it.copy(blur = v) }
    }
    LabeledSliderRow("Nitidez (Sharpen)", "${(col.sharpen * 100).toInt()}%", col.sharpen, 0f..1f) { v ->
        controller.updateSelectedColor { it.copy(sharpen = v) }
    }
    LabeledSliderRow("Viñeta", "${(col.vignette * 100).toInt()}%", col.vignette, 0f..1f) { v ->
        controller.updateSelectedColor { it.copy(vignette = v) }
    }
    LabeledSliderRow("Resplandor (Glow)", "${(col.glow * 100).toInt()}%", col.glow, 0f..1f) { v ->
        controller.updateSelectedColor { it.copy(glow = v) }
    }

    Text("Transición de entrada", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorTransitionType.entries.forEach { t ->
            InspectorChoiceChip(label = t.label, active = clip.transitionIn.type == t) {
                controller.updateSelectedClip { it.copy(transitionIn = it.transitionIn.copy(type = t)) }
            }
        }
    }
    Text("Transición de salida", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorTransitionType.entries.forEach { t ->
            InspectorChoiceChip(label = t.label, active = clip.transitionOut.type == t) {
                controller.updateSelectedClip { it.copy(transitionOut = it.transitionOut.copy(type = t)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextSubtitleInspectorPanel(
    clip: EditorClip?,
    controller: VideoEditorController,
    onPickSrtFile: () -> Unit
) {
    val kuro = LocalKuroColors.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { controller.addTextClip() },
            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.TextFields, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("+ Título")
        }
        OutlinedButton(onClick = { controller.addQuickSubtitleClip() }, shape = RoundedCornerShape(10.dp)) {
            Icon(Icons.Default.Subtitles, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("+ Subtítulo Karaoke")
        }
        OutlinedButton(onClick = onPickSrtFile, shape = RoundedCornerShape(10.dp)) {
            Text("Importar .SRT")
        }
    }

    val style = clip?.textStyle
    if (clip == null || style == null) return

    OutlinedTextField(
        value = style.text,
        onValueChange = { txt -> controller.updateSelectedTextStyle { it.copy(text = txt) } },
        label = { Text(if (clip.kind == EditorClipKind.SUBTITLE) "Texto / Frase de subtítulo" else "Texto en pantalla") },
        modifier = Modifier.fillMaxWidth()
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("#FFFFFF", "#FFD600", "#FF5252", "#00E5FF", "#69F0AE", "#FF4081").forEach { hex ->
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(android.graphics.Color.parseColor(hex)))
                    .border(if (style.colorHex == hex) 2.5.dp else 1.dp, kuro.accent, CircleShape)
                    .clickable { controller.updateSelectedTextStyle { it.copy(colorHex = hex) } }
            )
        }
    }

    LabeledSliderRow("Tamaño fuente", "${style.fontSizeSp.toInt()}sp", style.fontSizeSp, 14f..64f) { v ->
        controller.updateSelectedTextStyle { it.copy(fontSizeSp = v) }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorTextFontStyle.entries.forEach { f ->
            InspectorChoiceChip(label = f.label, active = style.fontStyle == f) {
                controller.updateSelectedTextStyle { it.copy(fontStyle = f) }
            }
        }
        EditorTextAlign.entries.forEach { al ->
            InspectorChoiceChip(label = al.label, active = style.align == al) {
                controller.updateSelectedTextStyle { it.copy(align = al) }
            }
        }
        InspectorChoiceChip(label = "Fondo píldora", active = style.bgPillEnabled) {
            controller.updateSelectedTextStyle { it.copy(bgPillEnabled = !it.bgPillEnabled) }
        }
        InspectorChoiceChip(label = "Karaoke palabra", active = style.karaokeEnabled) {
            controller.updateSelectedTextStyle { it.copy(karaokeEnabled = !it.karaokeEnabled) }
        }
    }

    Text("Animación de texto (21 presets)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorTextAnimation.entries.forEach { anim ->
            InspectorChoiceChip(label = anim.label, active = style.animation == anim) {
                controller.updateSelectedTextStyle { it.copy(animation = anim) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GraphicsShapesPanel(
    clip: EditorClip?,
    controller: VideoEditorController
) {
    val kuro = LocalKuroColors.current
    Text("Añadir forma vectorial", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorShapeType.entries.forEach { st ->
            OutlinedButton(
                onClick = { controller.addShapeOrSticker(shapeType = st, emoji = null) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("+ ${st.label}")
            }
        }
    }

    Text("Stickers y reacciones", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("🔥", "✨", "⚡", "💥", "❤️", "😂", "👀", "🎬", "📌", "🏆").forEach { emoji ->
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { controller.addShapeOrSticker(emoji = emoji) }
            ) {
                Text(emoji, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }

    val shapeStyle = clip?.shapeStyle ?: return
    Text("Color de forma", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("#FF5252", "#448AFF", "#00E676", "#FFD600", "#E040FB", "#FFFFFF").forEach { hex ->
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(android.graphics.Color.parseColor(hex)))
                    .border(if (shapeStyle.fillColorHex == hex) 2.5.dp else 1.dp, kuro.accent, CircleShape)
                    .clickable { controller.updateSelectedShapeStyle { it.copy(fillColorHex = hex) } }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioInspectorPanel(
    clip: EditorClip?,
    isSynthesizingTts: Boolean,
    isRecordingVoiceover: Boolean,
    recordingElapsedMs: Long,
    controller: VideoEditorController,
    onPickAudioFile: () -> Unit,
    onRequestRecordVoiceover: () -> Unit,
    onStopRecordVoiceover: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var ttsScript by remember { mutableStateOf("") }
    var ttsRate by remember { mutableFloatStateOf(1.0f) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onPickAudioFile,
            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.Audiotrack, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Añadir música")
        }
        Button(
            onClick = { if (isRecordingVoiceover) onStopRecordVoiceover() else onRequestRecordVoiceover() },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecordingVoiceover) kuro.danger else kuro.bgCard,
                contentColor = if (isRecordingVoiceover) Color.White else kuro.textPrimary
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .border(1.dp, if (isRecordingVoiceover) kuro.danger else kuro.border, RoundedCornerShape(10.dp))
                .testTag("editor_record_voiceover_btn")
        ) {
            Icon(if (isRecordingVoiceover) Icons.Default.Stop else Icons.Default.Mic, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (isRecordingVoiceover) "Detener (${formatEditorTimecode(recordingElapsedMs)})" else "Grabar voz (Mic)"
            )
        }
        OutlinedButton(
            onClick = { controller.detectBeatsForSelectedClip() },
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.GraphicEq, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Detectar Beats")
        }
    }

    // TTS Voiceover Generator Card
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.RecordVoiceOver, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                Text("Generador de voz (TTS)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            }
            OutlinedTextField(
                value = ttsScript,
                onValueChange = { ttsScript = it },
                label = { Text("Guión para narrar en pista A1") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            LabeledSliderRow("Ritmo de voz", String.format("%.2fx", ttsRate), ttsRate, 0.6f..1.6f) {
                ttsRate = it
            }
            Button(
                enabled = !isSynthesizingTts && ttsScript.isNotBlank(),
                onClick = {
                    controller.synthesizeTtsVoiceover(ttsScript, speechRate = ttsRate)
                    ttsScript = ""
                },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isSynthesizingTts) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Sintetizando voz...")
                } else {
                    Text("Generar voz TTS en línea de tiempo")
                }
            }
        }
    }

    if (clip == null) return
    val aud = clip.audio

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Silenciar clip", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
        Switch(
            checked = aud.muted,
            onCheckedChange = { m -> controller.updateSelectedAudio { it.copy(muted = m) } },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.danger)
        )
    }

    LabeledSliderRow("Volumen", "${(aud.volume * 100).toInt()}%", aud.volume, 0f..2f) { v ->
        controller.updateSelectedAudio { it.copy(volume = v) }
    }
    LabeledSliderRow("Fade In", "${aud.fadeInMs}ms", aud.fadeInMs.toFloat(), 0f..4000f) { v ->
        controller.updateSelectedAudio { it.copy(fadeInMs = v.toLong()) }
    }
    LabeledSliderRow("Fade Out", "${aud.fadeOutMs}ms", aud.fadeOutMs.toFloat(), 0f..4000f) { v ->
        controller.updateSelectedAudio { it.copy(fadeOutMs = v.toLong()) }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Preservar tono (Pitch) al acelerar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
        Switch(
            checked = aud.preservePitch,
            onCheckedChange = { p -> controller.updateSelectedAudio { it.copy(preservePitch = p) } },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }

    Text("Ecualización (EQ)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorAudioEqPreset.entries.forEach { eq ->
            InspectorChoiceChip(label = eq.label, active = aud.eqPreset == eq) {
                controller.updateSelectedAudio { it.copy(eqPreset = eq) }
            }
        }
    }

    // Audio Engineering DSP (Compressor, Auto-Ducking, Reverb, Delay, Chorus, Noise Gate)
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Ingeniería de Audio (DSP)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.accent)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InspectorChoiceChip("Compresor", active = aud.compressorEnabled) {
                    controller.updateSelectedAudio { it.copy(compressorEnabled = !it.compressorEnabled) }
                }
                InspectorChoiceChip("Auto-Ducking (música)", active = aud.autoDucking) {
                    controller.updateSelectedAudio { it.copy(autoDucking = !it.autoDucking) }
                }
                InspectorChoiceChip("Chorus", active = aud.chorusEnabled) {
                    controller.updateSelectedAudio { it.copy(chorusEnabled = !it.chorusEnabled) }
                }
                InspectorChoiceChip("Es locución (Voz)", active = aud.isVoiceover) {
                    controller.updateSelectedAudio { it.copy(isVoiceover = !it.isVoiceover) }
                }
            }
            LabeledSliderRow("Reverb", "${(aud.reverbAmount * 100).toInt()}%", aud.reverbAmount, 0f..1f) { v ->
                controller.updateSelectedAudio { it.copy(reverbAmount = v) }
            }
            LabeledSliderRow("Delay / Eco", "${aud.delayMs} ms", aud.delayMs.toFloat(), 0f..500f) { v ->
                controller.updateSelectedAudio { it.copy(delayMs = v.toInt()) }
            }
            LabeledSliderRow("Reducción ruido audio", "${(aud.noiseReduction * 100).toInt()}%", aud.noiseReduction, 0f..1f) { v ->
                controller.updateSelectedAudio { it.copy(noiseReduction = v) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CanvasInspectorPanel(
    project: VideoEditorProject,
    controller: VideoEditorController
) {
    val kuro = LocalKuroColors.current
    var nameDraft by remember(project.id, project.name) { mutableStateOf(project.name) }

    OutlinedTextField(
        value = nameDraft,
        onValueChange = { nameDraft = it },
        label = { Text("Nombre del proyecto") },
        trailingIcon = {
            IconButton(onClick = { controller.renameProject(nameDraft) }) {
                Icon(Icons.Default.Add, "Guardar nombre", tint = kuro.accent)
            }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Text("Relación de aspecto", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorAspectRatio.entries.forEach { ar ->
            InspectorChoiceChip(label = "${ar.label} · ${ar.shortDesc}", active = project.aspectRatio == ar) {
                controller.setAspectRatio(ar)
            }
        }
    }

    Text("Fondo dinámico del lienzo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorBackgroundPattern.entries.forEach { pat ->
            InspectorChoiceChip(label = pat.label, active = project.backgroundPattern == pat) {
                controller.updateCanvasBackground(pat, project.backgroundColorHex, project.backgroundSecondaryHex)
            }
        }
    }

    Text("Color principal del fondo", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("#0B0B0F", "#000000", "#1E293B", "#311B92", "#100B1C", "#FFFFFF").forEach { hex ->
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(android.graphics.Color.parseColor(hex)))
                    .border(if (project.backgroundColorHex == hex) 2.5.dp else 1.dp, kuro.accent, CircleShape)
                    .clickable {
                        controller.updateCanvasBackground(project.backgroundPattern, hex, project.backgroundSecondaryHex)
                    }
            )
        }
    }

    if (project.backgroundPattern != EditorBackgroundPattern.SOLID) {
        Text("Color secundario / trama", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("#1E293B", "#2B1055", "#6366F1", "#EC4899", "#14B8A6", "#F59E0B").forEach { hex ->
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(android.graphics.Color.parseColor(hex)))
                        .border(if (project.backgroundSecondaryHex == hex) 2.5.dp else 1.dp, kuro.accent, CircleShape)
                        .clickable {
                            controller.updateCanvasBackground(project.backgroundPattern, project.backgroundColorHex, hex)
                        }
                )
            }
        }
    }

    if (project.markers.isNotEmpty() || project.beatMarkersMs.isNotEmpty()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "Marcadores (${project.markers.size}) · Beats (${project.beatMarkersMs.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
            if (project.beatMarkersMs.isNotEmpty()) {
                Text(
                    "Limpiar beats",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.danger,
                    modifier = Modifier.clickable { controller.clearBeatMarkers() }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            project.markers.forEach { marker ->
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                        .clickable { controller.setPlayhead(marker.timeMs) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text("${marker.label} ${formatEditorTimecode(marker.timeMs)}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.warning)
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Borrar marcador",
                            tint = kuro.textMuted,
                            modifier = Modifier.size(14.dp).clickable { controller.removeMarker(marker.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VideoEditorImportSheetDialog(
    onPickVideoOrImageMain: () -> Unit,
    onPickOverlayMedia: () -> Unit,
    onOpenKuroVideosPicker: () -> Unit,
    onPickAudio: () -> Unit,
    onAddText: () -> Unit,
    onPickSrt: () -> Unit,
    onAddSticker: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Añadir a la línea de tiempo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted)
                    }
                }
                ImportActionRow(Icons.Default.VideoLibrary, "Vídeo de Kuro Vídeos", "Usa tus vídeos guardados en la app") {
                    onDismiss(); onOpenKuroVideosPicker()
                }
                ImportActionRow(Icons.Default.PhotoLibrary, "Galería del dispositivo (Vídeo/Foto)", "Selector seguro sin permisos extra") {
                    onDismiss(); onPickVideoOrImageMain()
                }
                ImportActionRow(Icons.Default.Layers, "Superposición / PiP (V2)", "Añadir vídeo o imagen sobre la pista principal") {
                    onDismiss(); onPickOverlayMedia()
                }
                ImportActionRow(Icons.Default.Audiotrack, "Música o Audio (A1)", "Importar MP3, WAV, AAC o M4A") {
                    onDismiss(); onPickAudio()
                }
                ImportActionRow(Icons.Default.TextFields, "Título animado / Texto (T1)", "21 animaciones + estilo") {
                    onDismiss(); onAddText()
                }
                ImportActionRow(Icons.Default.Subtitles, "Subtítulos (.SRT / .VTT)", "Sincronización automática + karaoke") {
                    onDismiss(); onPickSrt()
                }
                ImportActionRow(Icons.Default.Image, "Sticker o Forma vectorial (G1)", "Formas vectoriales y reacciones") {
                    onDismiss(); onAddSticker()
                }
            }
        }
    }
}

@Composable
fun VideoEditorKuroLibraryPickerDialog(
    videos: List<VideoItem>,
    onSelectVideo: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Elegir de Kuro Vídeos (${videos.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted) }
                }
                if (videos.isEmpty()) {
                    Text("No tienes vídeos en Kuro Vídeos todavía.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(videos, key = { it.id }) { v ->
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.border, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onSelectVideo(v)
                                        onDismiss()
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(v.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(formatEditorTimecode(v.durationMs), fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                    }
                                    Icon(Icons.Default.Add, "Añadir", tint = kuro.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VideoEditorProjectsDialog(
    projects: List<VideoEditorProject>,
    activeProjectId: String,
    onCreateNew: () -> Unit,
    onCreateFromTemplate: (EditorProjectTemplate) -> Unit,
    onSelectProject: (VideoEditorProject) -> Unit,
    onDeleteProject: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kuro Studio (${projects.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted) }
                }

                Button(
                    onClick = {
                        onCreateNew()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Nuevo proyecto vacío")
                }

                Text("Plantillas rápidas", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    EditorProjectTemplate.entries.forEach { tpl ->
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .width(148.dp)
                                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onCreateFromTemplate(tpl)
                                    onDismiss()
                                }
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(tpl.title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tpl.subtitle, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = kuro.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                Text("Proyectos guardados", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(projects, key = { it.id }) { proj ->
                        val active = proj.id == activeProjectId
                        Surface(
                            color = if (active) kuro.accentSubtle.copy(alpha = 0.4f) else kuro.bgCard,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectProject(proj)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(proj.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${proj.aspectRatio.label} · ${formatEditorTimecode(proj.totalDurationMs)}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                }
                                if (projects.size > 1) {
                                    IconButton(onClick = { onDeleteProject(proj.id) }) {
                                        Icon(Icons.Default.Delete, "Eliminar proyecto", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.border, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
            }
        }
    }
}

@Composable
private fun EmptyClipPrompt(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
        Button(
            onClick = onAction,
            colors = ButtonDefaults.buttonColors(
                containerColor = kuro.accent,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(actionLabel)
        }
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val kuro = LocalKuroColors.current
    Column {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
            Text(valueText, fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun InspectorChoiceChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) kuro.accent else kuro.bgCard)
            .border(0.75.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.onPrimary else kuro.textSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}
