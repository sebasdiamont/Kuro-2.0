package com.example.data.editor

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

@Serializable
enum class EditorAspectRatio(
    val label: String,
    val ratio: Float,
    val shortDesc: String
) {
    RATIO_16_9("16:9", 16f / 9f, "YouTube / Horizontal"),
    RATIO_9_16("9:16", 9f / 16f, "Reels / TikTok / Shorts"),
    RATIO_1_1("1:1", 1f, "Cuadrado"),
    RATIO_4_5("4:5", 4f / 5f, "Instagram Feed"),
    RATIO_4_3("4:3", 4f / 3f, "Clásico"),
    RATIO_21_9("21:9", 21f / 9f, "Cine")
}

@Serializable
enum class EditorClipKind {
    VIDEO,
    IMAGE,
    AUDIO,
    TEXT,
    SUBTITLE,
    SHAPE,
    STICKER
}

@Serializable
enum class EditorTrackType(val defaultTitle: String) {
    MAIN_VIDEO("V1 · Vídeo principal"),
    OVERLAY_PIP("V2 · Superposición / PiP"),
    AUDIO("A1 · Audio y Voz"),
    TEXT_SUBTITLE("T1 · Texto y Subtítulos"),
    GRAPHICS("G1 · Formas y Stickers")
}

@Serializable
enum class EditorTransitionType(val label: String) {
    NONE("Ninguna"),
    CROSSFADE("Disolver (Crossfade)"),
    DIP_BLACK("Fundido a negro"),
    DIP_WHITE("Fundido a blanco"),
    WIPE_LEFT("Barrido izquierda"),
    WIPE_RIGHT("Barrido derecha"),
    SLIDE_LEFT("Deslizar izquierda"),
    SLIDE_UP("Deslizar arriba"),
    ZOOM_IN("Zoom entrada")
}

@Serializable
enum class EditorBlendMode(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiplicar"),
    SCREEN("Trama (Screen)"),
    OVERLAY("Superponer"),
    ADD("Añadir (Add)"),
    SUBTRACT("Restar")
}

@Serializable
enum class EditorMaskType(val label: String) {
    NONE("Sin máscara"),
    RECTANGLE("Rectángulo"),
    CIRCLE("Círculo"),
    ROUNDED("Redondeada"),
    LINEAR_SPLIT("División lineal"),
    RADIAL_SPOT("Foco radial")
}

@Serializable
enum class EditorSpeedCurvePreset(val label: String) {
    CONSTANT("Constante"),
    HERO("Heroica (Suave-Rápido-Suave)"),
    BULLET("Bala (Rápido-Lento-Rápido)"),
    JUMP_CUT("Salto rápido"),
    MONTAGE("Montaje creciente")
}

@Serializable
enum class EditorBackgroundPattern(val label: String) {
    SOLID("Sólido"),
    LINEAR_GRADIENT("Degradado lineal"),
    RADIAL_MESH("Malla radial"),
    GRID("Cuadrícula"),
    DOTS("Puntos"),
    STRIPES("Rayas")
}

@Serializable
enum class EditorLutPreset(val label: String) {
    NONE("Original"),
    CINE_TEAL_ORANGE("Cine Teal & Orange"),
    VINTAGE_WARM("Vintage Cálido"),
    NOIR_BW("Noir B&N"),
    CYBERPUNK("Cyberpunk Neón"),
    PASTEL("Pastel Suave"),
    VIBRANT_POP("Vibrante Pop"),
    SEPIA("Sepia Película"),
    BLEACH_BYPASS("Bleach Bypass")
}

@Serializable
enum class EditorKeyframeEasing(val label: String) {
    LINEAR("Lineal"),
    EASE_IN_OUT("Suave (Ease)"),
    SPRING("Rebote (Spring)")
}

@Serializable
enum class EditorTextFontStyle(val label: String) {
    SANS("Moderna Sans"),
    SERIF("Editorial Serif"),
    MONO("Técnica Mono"),
    DISPLAY("Impacto Bold")
}

@Serializable
enum class EditorTextAlign(val label: String) {
    LEFT("Izquierda"),
    CENTER("Centro"),
    RIGHT("Derecha")
}

@Serializable
enum class EditorTextAnimation(val label: String) {
    NONE("Ninguna"),
    FADE("Desvanecer"),
    TYPEWRITER("Máquina de escribir"),
    SLIDE_UP("Subir"),
    SLIDE_DOWN("Bajar"),
    SLIDE_LEFT("Entrar derecha"),
    SLIDE_RIGHT("Entrar izquierda"),
    ZOOM_IN("Zoom entrada"),
    ZOOM_OUT("Zoom salida"),
    BOUNCE("Rebote"),
    POP("Pop"),
    ELASTIC("Elástico"),
    GLITCH("Glitch"),
    PULSE("Pulso"),
    FLOAT("Flotante"),
    ROTATE_IN("Rotar entrada"),
    SPIN("Giro 360°"),
    BLUR_IN("Aparición suave"),
    SWING("Balanceo"),
    DROP("Caída"),
    KARAOKE_WAVE("Onda Karaoke")
}

@Serializable
enum class EditorShapeType(val label: String) {
    RECTANGLE("Rectángulo"),
    CIRCLE("Círculo"),
    ARROW("Flecha"),
    STAR("Estrella"),
    TRIANGLE("Triángulo"),
    POLYGON("Hexágono"),
    LINE("Línea")
}

@Serializable
enum class EditorAudioEqPreset(val label: String) {
    ORIGINAL("Original"),
    VOICE_BOOST("Voz clara"),
    DEEP_BASS("Bajos profundos"),
    RADIO_LOFI("Radio Lo-Fi"),
    STUDIO("Estudio")
}

@Serializable
enum class EditorExportResolution(val label: String, val shortEdge: Int) {
    HD_720("720p HD", 720),
    FHD_1080("1080p Full HD", 1080),
    UHD_4K("4K UHD", 2160)
}

@Serializable
enum class EditorExportFormat(val label: String, val extension: String) {
    MP4_H264("MP4 (H.264)", "mp4"),
    MP4_HEVC("MP4 (HEVC / H.265)", "mp4"),
    WEBM_VP9("WebM (VP9)", "webm"),
    AUDIO_M4A("Solo Audio (.m4a)", "m4a"),
    GIF_ANIMATED("GIF animado (.gif)", "gif")
}

@Serializable
enum class EditorExportQuality(val label: String, val bitrateFactor: Float) {
    LIGHT("Ligero", 0.6f),
    STANDARD("Estándar", 1.0f),
    HIGH("Alta calidad", 1.6f),
    MAX("Máxima", 2.4f)
}

enum class EditorProjectTemplate(
    val title: String,
    val subtitle: String,
    val aspectRatio: EditorAspectRatio,
    val primaryBgHex: String,
    val secondaryBgHex: String,
    val pattern: EditorBackgroundPattern,
    val introText: String
) {
    REEL_TIKTOK_9_16(
        title = "Reel / TikTok 9:16",
        subtitle = "Vertical dinámico con título Pop",
        aspectRatio = EditorAspectRatio.RATIO_9_16,
        primaryBgHex = "#100B1C",
        secondaryBgHex = "#2B1055",
        pattern = EditorBackgroundPattern.LINEAR_GRADIENT,
        introText = "Título Reel"
    ),
    YOUTUBE_16_9(
        title = "YouTube 16:9",
        subtitle = "Apaisado Full HD con malla radial",
        aspectRatio = EditorAspectRatio.RATIO_16_9,
        primaryBgHex = "#0B0B0F",
        secondaryBgHex = "#1A2238",
        pattern = EditorBackgroundPattern.RADIAL_MESH,
        introText = "Episodio Kuro Studio"
    ),
    AUDIOGRAM_1_1(
        title = "Audiograma 1:1",
        subtitle = "Cuadrado con subtítulos karaoke",
        aspectRatio = EditorAspectRatio.RATIO_1_1,
        primaryBgHex = "#0D1117",
        secondaryBgHex = "#1F2937",
        pattern = EditorBackgroundPattern.DOTS,
        introText = "Podcast / Clip"
    ),
    VLOG_CINE_21_9(
        title = "Vlog Cine 21:9",
        subtitle = "Panorámico con cuadrícula sutil",
        aspectRatio = EditorAspectRatio.RATIO_21_9,
        primaryBgHex = "#08080C",
        secondaryBgHex = "#161B22",
        pattern = EditorBackgroundPattern.GRID,
        introText = "Kuro Cinema"
    )
}

@Serializable
data class EditorKeyframe(
    val id: String = UUID.randomUUID().toString().take(8),
    val relativeTimeMs: Long = 0L,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val easing: EditorKeyframeEasing = EditorKeyframeEasing.EASE_IN_OUT
)

@Serializable
data class EditorTransform(
    val posX: Float = 0f,       // Normalized -1f..1f relative to canvas width
    val posY: Float = 0f,       // Normalized -1f..1f relative to canvas height
    val scale: Float = 1f,      // 0.2f..3.0f
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropLeft: Float = 0f,   // 0f..0.45f
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val perspectiveX: Float = 0f, // -35f..35f deg 3D tilt
    val perspectiveY: Float = 0f, // -35f..35f deg 3D tilt
    val maskType: EditorMaskType = EditorMaskType.NONE,
    val maskFeather: Float = 0.08f, // 0f..0.5f
    val maskScale: Float = 0.85f,   // 0.2f..1f
    val maskInvert: Boolean = false,
    val blendMode: EditorBlendMode = EditorBlendMode.NORMAL
)

@Serializable
data class EditorColorWheel(
    val liftR: Float = 0f,      // Shadows (-0.5..0.5)
    val liftG: Float = 0f,
    val liftB: Float = 0f,
    val gammaR: Float = 0f,     // Midtones (-0.5..0.5)
    val gammaG: Float = 0f,
    val gammaB: Float = 0f,
    val gainR: Float = 0f,      // Highlights (-0.5..0.5)
    val gainG: Float = 0f,
    val gainB: Float = 0f
) {
    fun isIdentity(): Boolean =
        liftR == 0f && liftG == 0f && liftB == 0f &&
            gammaR == 0f && gammaG == 0f && gammaB == 0f &&
            gainR == 0f && gainG == 0f && gainB == 0f
}

@Serializable
data class EditorColorAdjustments(
    val brightness: Float = 0f,      // -1f..1f
    val contrast: Float = 0f,        // -1f..1f
    val saturation: Float = 0f,      // -1f..1f
    val exposure: Float = 0f,        // -1f..1f
    val temperature: Float = 0f,     // -1f..1f (cool -> warm)
    val tint: Float = 0f,            // -1f..1f (green -> magenta)
    val hueShiftDeg: Float = 0f,     // -180f..180f
    val luminance: Float = 0f,       // -1f..1f
    val toneShadows: Float = 0f,     // -1f..1f
    val toneMids: Float = 0f,        // -1f..1f
    val toneHighlights: Float = 0f,  // -1f..1f
    val noiseReduction: Float = 0f,  // 0f..1f
    val colorWheel: EditorColorWheel = EditorColorWheel(),
    val blur: Float = 0f,            // 0f..1f
    val sharpen: Float = 0f,         // 0f..1f
    val vignette: Float = 0f,        // 0f..1f
    val glow: Float = 0f,            // 0f..1f
    val lutPreset: EditorLutPreset = EditorLutPreset.NONE,
    val chromaKeyEnabled: Boolean = false,
    val chromaKeyColorHex: String = "#00C853",
    val chromaSimilarity: Float = 0.28f,
    val chromaSmoothness: Float = 0.14f
) {
    fun isIdentity(): Boolean =
        brightness == 0f && contrast == 0f && saturation == 0f &&
            exposure == 0f && temperature == 0f && tint == 0f &&
            hueShiftDeg == 0f && luminance == 0f &&
            toneShadows == 0f && toneMids == 0f && toneHighlights == 0f &&
            noiseReduction == 0f && colorWheel.isIdentity() &&
            blur == 0f && sharpen == 0f && vignette == 0f && glow == 0f &&
            lutPreset == EditorLutPreset.NONE && !chromaKeyEnabled
}

@Serializable
data class EditorTextStyle(
    val text: String = "Título Kuro Studio",
    val fontStyle: EditorTextFontStyle = EditorTextFontStyle.SANS,
    val fontSizeSp: Float = 28f,
    val bold: Boolean = true,
    val italic: Boolean = false,
    val colorHex: String = "#FFFFFF",
    val useGradient: Boolean = false,
    val gradientColorHex: String = "#FF6B6B",
    val strokeColorHex: String = "#000000",
    val strokeWidth: Float = 3f,
    val shadowEnabled: Boolean = true,
    val bgPillEnabled: Boolean = false,
    val bgColorHex: String = "#AA121218",
    val align: EditorTextAlign = EditorTextAlign.CENTER,
    val animation: EditorTextAnimation = EditorTextAnimation.FADE,
    val karaokeEnabled: Boolean = false,
    val karaokeActiveColorHex: String = "#FFD600"
)

@Serializable
data class EditorShapeStyle(
    val shapeType: EditorShapeType = EditorShapeType.RECTANGLE,
    val fillColorHex: String = "#FF5252",
    val strokeColorHex: String = "#FFFFFF",
    val strokeWidth: Float = 4f,
    val cornerRadius: Float = 16f,
    val animation: EditorTextAnimation = EditorTextAnimation.POP,
    val stickerEmoji: String? = null
)

@Serializable
data class EditorAudioSettings(
    val volume: Float = 1f,          // 0f..2f
    val muted: Boolean = false,
    val fadeInMs: Long = 0L,         // 0..5000
    val fadeOutMs: Long = 0L,        // 0..5000
    val preservePitch: Boolean = true,
    val eqPreset: EditorAudioEqPreset = EditorAudioEqPreset.ORIGINAL,
    val compressorEnabled: Boolean = false,
    val reverbAmount: Float = 0f,    // 0f..1f
    val delayMs: Int = 0,            // 0..600 ms
    val chorusEnabled: Boolean = false,
    val noiseReduction: Float = 0f,  // 0f..1f
    val autoDucking: Boolean = false,
    val isVoiceover: Boolean = false,
    val waveformSamples: List<Float> = emptyList()
)

@Serializable
data class EditorTransitionSpec(
    val type: EditorTransitionType = EditorTransitionType.NONE,
    val durationMs: Long = 600L
)

@Serializable
data class EditorSubtitleCue(
    val id: String = UUID.randomUUID().toString().take(8),
    val startMs: Long, // Relative to clip start
    val endMs: Long,
    val text: String
)

@Serializable
data class EditorTimelineMarker(
    val id: String = UUID.randomUUID().toString().take(8),
    val timeMs: Long,
    val label: String = "Marcador",
    val isBeat: Boolean = false
)

@Serializable
data class EditorClip(
    val id: String = "clip_${UUID.randomUUID().toString().take(8)}",
    val kind: EditorClipKind,
    val displayName: String,
    val sourceUri: String? = null,
    val kuroVideoId: String? = null,
    val thumbnailPath: String? = null,
    val startTimeMs: Long = 0L,          // Timeline start position
    val sourceDurationMs: Long = 5000L,  // Original full media duration
    val trimStartMs: Long = 0L,          // Trim offset in source media
    val trimEndMs: Long = 5000L,         // Trim end in source media
    val speed: Float = 1f,               // 0.25f..4.0f
    val speedCurvePreset: EditorSpeedCurvePreset = EditorSpeedCurvePreset.CONSTANT,
    val isReversed: Boolean = false,
    val isFreezeFrame: Boolean = false,
    val sourceWidth: Int = 1920,
    val sourceHeight: Int = 1080,
    val transform: EditorTransform = EditorTransform(),
    val keyframes: List<EditorKeyframe> = emptyList(),
    val color: EditorColorAdjustments = EditorColorAdjustments(),
    val audio: EditorAudioSettings = EditorAudioSettings(),
    val textStyle: EditorTextStyle? = null,
    val shapeStyle: EditorShapeStyle? = null,
    val subtitleCues: List<EditorSubtitleCue> = emptyList(),
    val transitionIn: EditorTransitionSpec = EditorTransitionSpec(),
    val transitionOut: EditorTransitionSpec = EditorTransitionSpec()
) {
    val trimmedSourceSpanMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(250L)

    val durationMs: Long
        get() = if (kind == EditorClipKind.VIDEO || kind == EditorClipKind.AUDIO) {
            (trimmedSourceSpanMs / speed.coerceIn(0.25f, 4f)).toLong().coerceAtLeast(250L)
        } else {
            trimmedSourceSpanMs
        }

    val endTimeMs: Long
        get() = startTimeMs + durationMs

    fun effectiveSpeedAt(normalizedProgress: Float): Float {
        val p = normalizedProgress.coerceIn(0f, 1f)
        val mult = when (speedCurvePreset) {
            EditorSpeedCurvePreset.CONSTANT -> 1f
            EditorSpeedCurvePreset.HERO -> {
                // Slow start -> 1.7x middle -> slow end
                0.7f + 1.0f * sin(p * PI).toFloat()
            }
            EditorSpeedCurvePreset.BULLET -> {
                // Fast edges -> dramatic slow-mo dip in middle
                1.5f - 1.05f * sin(p * PI).toFloat()
            }
            EditorSpeedCurvePreset.JUMP_CUT -> {
                if ((p * 4f).toInt() % 2 == 0) 1.55f else 0.72f
            }
            EditorSpeedCurvePreset.MONTAGE -> {
                0.65f + p * 1.15f
            }
        }
        return (speed * mult).coerceIn(0.25f, 4f)
    }

    fun evaluateTransformAt(clipElapsedMs: Long): EditorTransform {
        if (keyframes.isEmpty()) return transform
        val sorted = keyframes.sortedBy { it.relativeTimeMs }
        if (clipElapsedMs <= sorted.first().relativeTimeMs) {
            val k = sorted.first()
            return transform.copy(
                posX = k.posX,
                posY = k.posY,
                scale = k.scale,
                rotationDeg = k.rotationDeg,
                opacity = k.opacity
            )
        }
        if (clipElapsedMs >= sorted.last().relativeTimeMs) {
            val k = sorted.last()
            return transform.copy(
                posX = k.posX,
                posY = k.posY,
                scale = k.scale,
                rotationDeg = k.rotationDeg,
                opacity = k.opacity
            )
        }
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (clipElapsedMs in a.relativeTimeMs..b.relativeTimeMs) {
                val span = (b.relativeTimeMs - a.relativeTimeMs).coerceAtLeast(1L)
                val rawT = ((clipElapsedMs - a.relativeTimeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                val t = applyEasing(rawT, b.easing)
                return transform.copy(
                    posX = lerp(a.posX, b.posX, t),
                    posY = lerp(a.posY, b.posY, t),
                    scale = lerp(a.scale, b.scale, t),
                    rotationDeg = lerp(a.rotationDeg, b.rotationDeg, t),
                    opacity = lerp(a.opacity, b.opacity, t).coerceIn(0f, 1f)
                )
            }
        }
        return transform
    }
}

@Serializable
data class EditorTrack(
    val id: String,
    val name: String,
    val type: EditorTrackType,
    val isMuted: Boolean = false,
    val isLocked: Boolean = false,
    val isHidden: Boolean = false,
    val clips: List<EditorClip> = emptyList()
)

@Serializable
data class EditorExportConfig(
    val title: String = "Kuro_Edit",
    val resolution: EditorExportResolution = EditorExportResolution.FHD_1080,
    val fps: Int = 30,
    val format: EditorExportFormat = EditorExportFormat.MP4_H264,
    val quality: EditorExportQuality = EditorExportQuality.HIGH,
    val saveToKuroVideos: Boolean = true,
    val exportToDevice: Boolean = false
)

@Serializable
data class VideoEditorProject(
    val id: String = "proj_${UUID.randomUUID().toString().take(8)}",
    val name: String = "Kuro Studio",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val aspectRatio: EditorAspectRatio = EditorAspectRatio.RATIO_16_9,
    val backgroundColorHex: String = "#0B0B0F",
    val backgroundSecondaryHex: String = "#1E293B",
    val backgroundPattern: EditorBackgroundPattern = EditorBackgroundPattern.SOLID,
    val canvasBlurMatte: Boolean = false,
    val showSafeZones: Boolean = false,
    val markers: List<EditorTimelineMarker> = emptyList(),
    val beatMarkersMs: List<Long> = emptyList(),
    val tracks: List<EditorTrack> = defaultTracks()
) {
    val totalDurationMs: Long
        get() = tracks.flatMap { it.clips }.maxOfOrNull { it.endTimeMs } ?: 0L

    fun findClip(clipId: String?): Pair<EditorTrack, EditorClip>? {
        if (clipId == null) return null
        tracks.forEach { track ->
            track.clips.firstOrNull { it.id == clipId }?.let { clip ->
                return track to clip
            }
        }
        return null
    }

    fun outputDimensions(resolution: EditorExportResolution): Pair<Int, Int> {
        val shortEdge = resolution.shortEdge
        val r = aspectRatio.ratio
        val (rawW, rawH) = if (r >= 1f) {
            (shortEdge * r).toInt() to shortEdge
        } else {
            shortEdge to (shortEdge / r).toInt()
        }
        val evenW = (rawW / 2) * 2
        val evenH = (rawH / 2) * 2
        return max(320, evenW) to max(320, evenH)
    }

    companion object {
        fun defaultTracks(): List<EditorTrack> = listOf(
            EditorTrack(id = "track_v1", name = EditorTrackType.MAIN_VIDEO.defaultTitle, type = EditorTrackType.MAIN_VIDEO),
            EditorTrack(id = "track_v2", name = EditorTrackType.OVERLAY_PIP.defaultTitle, type = EditorTrackType.OVERLAY_PIP),
            EditorTrack(id = "track_a1", name = EditorTrackType.AUDIO.defaultTitle, type = EditorTrackType.AUDIO),
            EditorTrack(id = "track_t1", name = EditorTrackType.TEXT_SUBTITLE.defaultTitle, type = EditorTrackType.TEXT_SUBTITLE),
            EditorTrack(id = "track_g1", name = EditorTrackType.GRAPHICS.defaultTitle, type = EditorTrackType.GRAPHICS)
        )

        fun createFromTemplate(template: EditorProjectTemplate): VideoEditorProject {
            val isAudiogram = template == EditorProjectTemplate.AUDIOGRAM_1_1
            val clipKind = if (isAudiogram) EditorClipKind.SUBTITLE else EditorClipKind.TEXT
            val introClip = EditorClip(
                kind = clipKind,
                displayName = template.introText,
                startTimeMs = 0L,
                sourceDurationMs = 3500L,
                trimStartMs = 0L,
                trimEndMs = 3500L,
                textStyle = EditorTextStyle(
                    text = template.introText,
                    fontSizeSp = if (isAudiogram) 24f else 30f,
                    bgPillEnabled = isAudiogram,
                    karaokeEnabled = isAudiogram,
                    animation = if (isAudiogram) EditorTextAnimation.KARAOKE_WAVE else EditorTextAnimation.POP
                ),
                subtitleCues = if (isAudiogram) {
                    listOf(EditorSubtitleCue(startMs = 0L, endMs = 3500L, text = template.introText))
                } else emptyList()
            )
            val tracks = defaultTracks().map { track ->
                if (track.type == EditorTrackType.TEXT_SUBTITLE) {
                    track.copy(clips = listOf(introClip))
                } else track
            }
            return VideoEditorProject(
                name = template.title,
                aspectRatio = template.aspectRatio,
                backgroundColorHex = template.primaryBgHex,
                backgroundSecondaryHex = template.secondaryBgHex,
                backgroundPattern = template.pattern,
                tracks = tracks
            )
        }
    }
}

private fun lerp(start: Float, end: Float, t: Float): Float = start + (end - start) * t

private fun applyEasing(t: Float, easing: EditorKeyframeEasing): Float {
    return when (easing) {
        EditorKeyframeEasing.LINEAR -> t
        EditorKeyframeEasing.EASE_IN_OUT ->
            if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
        EditorKeyframeEasing.SPRING -> {
            if (t <= 0f || t >= 1f) t
            else {
                val c4 = (2.0 * PI) / 3.0
                (2.0.pow((-10f * t).toDouble()) * sin((t * 10.0 - 0.75) * c4) + 1.0).toFloat()
            }
        }
    }
}

fun formatEditorTimecode(ms: Long): String {
    val safe = max(0L, ms)
    val totalSec = safe / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val centis = (safe % 1000L) / 10L
    return "%02d:%02d.%02d".format(mins, secs, centis)
}

fun resolveMediaAlphaAt(clip: EditorClip, elapsedMs: Long): Float {
    var alpha = clip.evaluateTransformAt(elapsedMs).opacity.coerceIn(0f, 1f)
    val transIn = clip.transitionIn
    if (transIn.type == EditorTransitionType.CROSSFADE ||
        transIn.type == EditorTransitionType.DIP_BLACK ||
        transIn.type == EditorTransitionType.DIP_WHITE
    ) {
        val d = min(transIn.durationMs, clip.durationMs / 2L).coerceAtLeast(1L)
        if (elapsedMs < d) {
            alpha *= (elapsedMs.toFloat() / d.toFloat()).coerceIn(0f, 1f)
        }
    }
    val transOut = clip.transitionOut
    if (transOut.type == EditorTransitionType.CROSSFADE ||
        transOut.type == EditorTransitionType.DIP_BLACK ||
        transOut.type == EditorTransitionType.DIP_WHITE
    ) {
        val d = min(transOut.durationMs, clip.durationMs / 2L).coerceAtLeast(1L)
        val remaining = (clip.durationMs - elapsedMs).coerceAtLeast(0L)
        if (remaining < d) {
            alpha *= (remaining.toFloat() / d.toFloat()).coerceIn(0f, 1f)
        }
    }
    return alpha.coerceIn(0f, 1f)
}
