package com.example.data.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.C
import androidx.media3.common.OverlaySettings
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.StaticOverlaySettings
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@UnstableApi
class KuroColorGradingMatrix(
    private val clip: EditorClip
) : RgbMatrix {

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val elapsedMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
        val c = clip.color
        val wheel = c.colorWheel

        // Base color grading + Tone Curve + HSL luminance + Color Wheel (Lift/Gamma/Gain)
        var contrast = 1f + (c.contrast * 0.65f) + (c.toneHighlights - c.toneShadows) * 0.18f - (c.noiseReduction * 0.08f)
        val brightness = (c.brightness * 0.35f) + (c.exposure * 0.28f) + (c.luminance * 0.28f) + (c.toneMids * 0.16f)
        var saturation = (1f + c.saturation).coerceIn(0f, 2.3f)

        var rScale = (1f + c.temperature * 0.22f + c.tint * 0.08f + wheel.gainR * 0.45f).coerceIn(0.3f, 2.0f)
        var gScale = (1f - c.tint * 0.16f + wheel.gainG * 0.45f).coerceIn(0.3f, 2.0f)
        var bScale = (1f - c.temperature * 0.24f + c.tint * 0.08f + wheel.gainB * 0.45f).coerceIn(0.3f, 2.0f)

        var rBias = brightness + wheel.liftR * 0.32f + wheel.gammaR * 0.22f + c.toneShadows * 0.10f
        var gBias = brightness + wheel.liftG * 0.32f + wheel.gammaG * 0.22f + c.toneShadows * 0.10f
        var bBias = brightness + wheel.liftB * 0.32f + wheel.gammaB * 0.22f + c.toneShadows * 0.10f

        when (c.lutPreset) {
            EditorLutPreset.NONE -> Unit
            EditorLutPreset.CINE_TEAL_ORANGE -> {
                contrast *= 1.12f
                saturation *= 1.10f
                rScale *= 1.12f
                gScale *= 0.99f
                bScale *= 0.92f
                bBias += 0.03f
            }
            EditorLutPreset.VINTAGE_WARM -> {
                contrast *= 0.94f
                saturation *= 0.85f
                rScale *= 1.15f
                gScale *= 1.03f
                bScale *= 0.82f
                rBias += 0.04f
                gBias += 0.02f
            }
            EditorLutPreset.NOIR_BW -> {
                saturation = 0f
                contrast *= 1.28f
                rBias -= 0.03f
                gBias -= 0.03f
                bBias -= 0.03f
            }
            EditorLutPreset.CYBERPUNK -> {
                contrast *= 1.18f
                saturation *= 1.38f
                rScale *= 1.16f
                gScale *= 0.88f
                bScale *= 1.24f
            }
            EditorLutPreset.PASTEL -> {
                contrast *= 0.84f
                saturation *= 0.78f
                rBias += 0.08f
                gBias += 0.08f
                bBias += 0.10f
            }
            EditorLutPreset.VIBRANT_POP -> {
                contrast *= 1.14f
                saturation *= 1.42f
            }
            EditorLutPreset.SEPIA -> {
                saturation = 0.20f
                rScale *= 1.20f
                bScale *= 0.74f
                rBias += 0.04f
            }
            EditorLutPreset.BLEACH_BYPASS -> {
                saturation *= 0.45f
                contrast *= 1.36f
            }
        }

        // Transition envelope
        var fadeGain = 1f
        var whiteDip = 0f
        val transIn = clip.transitionIn
        if (transIn.type != EditorTransitionType.NONE) {
            val d = min(transIn.durationMs, clip.durationMs / 2L).coerceAtLeast(1L)
            if (elapsedMs < d) {
                val p = (elapsedMs.toFloat() / d.toFloat()).coerceIn(0f, 1f)
                when (transIn.type) {
                    EditorTransitionType.CROSSFADE,
                    EditorTransitionType.DIP_BLACK -> fadeGain *= p
                    EditorTransitionType.DIP_WHITE -> whiteDip = max(whiteDip, 1f - p)
                    else -> Unit
                }
            }
        }
        val transOut = clip.transitionOut
        if (transOut.type != EditorTransitionType.NONE) {
            val d = min(transOut.durationMs, clip.durationMs / 2L).coerceAtLeast(1L)
            val remaining = (clip.durationMs - elapsedMs).coerceAtLeast(0L)
            if (remaining < d) {
                val p = (remaining.toFloat() / d.toFloat()).coerceIn(0f, 1f)
                when (transOut.type) {
                    EditorTransitionType.CROSSFADE,
                    EditorTransitionType.DIP_BLACK -> fadeGain *= p
                    EditorTransitionType.DIP_WHITE -> whiteDip = max(whiteDip, 1f - p)
                    else -> Unit
                }
            }
        }

        val invSat = 1f - saturation
        val lr = 0.2126f * invSat
        val lg = 0.7152f * invSat
        val lb = 0.0722f * invSat

        // Base 3x3 saturation/contrast/channel matrix
        var m00 = (lr + saturation) * contrast * rScale * fadeGain
        var m01 = lr * contrast * rScale * fadeGain
        var m02 = lr * contrast * rScale * fadeGain

        var m10 = lg * contrast * gScale * fadeGain
        var m11 = (lg + saturation) * contrast * gScale * fadeGain
        var m12 = lg * contrast * gScale * fadeGain

        var m20 = lb * contrast * bScale * fadeGain
        var m21 = lb * contrast * bScale * fadeGain
        var m22 = (lb + saturation) * contrast * bScale * fadeGain

        // Apply Hue Shift rotation around luminance axis (0.213, 0.715, 0.072) if non-zero
        if (abs(c.hueShiftDeg) > 0.5f) {
            val rad = Math.toRadians(c.hueShiftDeg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val h00 = 0.213f + cosA * 0.787f - sinA * 0.213f
            val h01 = 0.715f - cosA * 0.715f - sinA * 0.715f
            val h02 = 0.072f - cosA * 0.072f + sinA * 0.928f
            val h10 = 0.213f - cosA * 0.213f + sinA * 0.143f
            val h11 = 0.715f + cosA * 0.285f + sinA * 0.140f
            val h12 = 0.072f - cosA * 0.072f - sinA * 0.283f
            val h20 = 0.213f - cosA * 0.213f - sinA * 0.787f
            val h21 = 0.715f - cosA * 0.715f + sinA * 0.715f
            val h22 = 0.072f + cosA * 0.928f + sinA * 0.072f

            val n00 = h00 * m00 + h01 * m10 + h02 * m20
            val n01 = h00 * m01 + h01 * m11 + h02 * m21
            val n02 = h00 * m02 + h01 * m12 + h02 * m22
            val n10 = h10 * m00 + h11 * m10 + h12 * m20
            val n11 = h10 * m01 + h11 * m11 + h12 * m21
            val n12 = h10 * m02 + h11 * m12 + h12 * m22
            val n20 = h20 * m00 + h21 * m10 + h22 * m20
            val n21 = h20 * m01 + h21 * m11 + h22 * m21
            val n22 = h20 * m02 + h21 * m12 + h22 * m22

            m00 = n00; m01 = n01; m02 = n02
            m10 = n10; m11 = n11; m12 = n12
            m20 = n20; m21 = n21; m22 = n22
        }

        val centerShift = 0.5f * (1f - contrast)
        val tr = ((rBias + centerShift) * fadeGain + whiteDip).coerceIn(-1f, 1f)
        val tg = ((gBias + centerShift) * fadeGain + whiteDip).coerceIn(-1f, 1f)
        val tb = ((bBias + centerShift) * fadeGain + whiteDip).coerceIn(-1f, 1f)

        return floatArrayOf(
            m00, m10, m20, 0f,
            m01, m11, m21, 0f,
            m02, m12, m22, 0f,
            tr, tg, tb, 1f
        )
    }
}

@UnstableApi
class KuroTransformMatrixEffect(
    private val clip: EditorClip
) : MatrixTransformation {

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val elapsedMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
        val tf = clip.evaluateTransformAt(elapsedMs)
        val m = Matrix()

        var scaleX = tf.scale * (if (tf.flipHorizontal) -1f else 1f)
        var scaleY = tf.scale * (if (tf.flipVertical) -1f else 1f)
        var tx = tf.posX * 2f
        var ty = -tf.posY * 2f

        val transIn = clip.transitionIn
        if (transIn.type != EditorTransitionType.NONE) {
            val d = min(transIn.durationMs, clip.durationMs / 2L).coerceAtLeast(1L)
            if (elapsedMs < d) {
                val p = (elapsedMs.toFloat() / d.toFloat()).coerceIn(0f, 1f)
                when (transIn.type) {
                    EditorTransitionType.SLIDE_LEFT -> tx += (1f - p) * 2f
                    EditorTransitionType.SLIDE_UP -> ty -= (1f - p) * 2f
                    EditorTransitionType.ZOOM_IN -> {
                        val z = 0.65f + 0.35f * p
                        scaleX *= z
                        scaleY *= z
                    }
                    else -> Unit
                }
            }
        }

        val cropScaleX = 1f / (1f - tf.cropLeft - tf.cropRight).coerceIn(0.1f, 1f)
        val cropScaleY = 1f / (1f - tf.cropTop - tf.cropBottom).coerceIn(0.1f, 1f)
        val cropTx = (tf.cropLeft - tf.cropRight) * cropScaleX
        val cropTy = (tf.cropBottom - tf.cropTop) * cropScaleY

        // Apply 3D tilt perspective foreshortening + subtle skew
        val tiltXScale = cos(Math.toRadians(tf.perspectiveX.toDouble())).toFloat().coerceIn(0.45f, 1f)
        val tiltYScale = cos(Math.toRadians(tf.perspectiveY.toDouble())).toFloat().coerceIn(0.45f, 1f)
        val skewX = sin(Math.toRadians(tf.perspectiveY.toDouble())).toFloat() * 0.25f
        val skewY = sin(Math.toRadians(tf.perspectiveX.toDouble())).toFloat() * 0.25f

        m.postScale(scaleX * cropScaleX * tiltYScale, scaleY * cropScaleY * tiltXScale)
        if (abs(skewX) > 0.002f || abs(skewY) > 0.002f) {
            m.postSkew(skewX, skewY)
        }
        if (tf.rotationDeg != 0f) {
            m.postRotate(-tf.rotationDeg)
        }
        m.postTranslate(tx + cropTx, ty + cropTy)
        return m
    }
}

@UnstableApi
class KuroTimelineOverlayBitmap(
    private val project: VideoEditorProject,
    private val outputWidth: Int,
    private val outputHeight: Int
) : BitmapOverlay() {

    private var cachedBitmap: Bitmap? = null
    private var lastBucketMs: Long = Long.MIN_VALUE

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val timelineMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
        val bucketMs = timelineMs / 33L
        val existing = cachedBitmap
        if (existing != null && bucketMs == lastBucketMs) {
            return existing
        }

        val w = outputWidth.coerceIn(320, 1920)
        val h = outputHeight.coerceIn(320, 1920)
        val bmp = existing ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            cachedBitmap = it
        }
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        drawActiveProjectOverlays(
            canvas = canvas,
            project = project,
            timelineMs = timelineMs,
            width = w.toFloat(),
            height = h.toFloat()
        )
        lastBucketMs = bucketMs
        return bmp
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        return StaticOverlaySettings.Builder().build()
    }

    override fun release() {
        super.release()
        cachedBitmap?.recycle()
        cachedBitmap = null
    }

    companion object {
        fun drawCanvasBackground(
            canvas: Canvas,
            project: VideoEditorProject,
            width: Float,
            height: Float
        ) {
            val primary = parseColorSafe(project.backgroundColorHex, Color.rgb(11, 11, 15))
            val secondary = parseColorSafe(project.backgroundSecondaryHex, Color.rgb(30, 41, 59))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            when (project.backgroundPattern) {
                EditorBackgroundPattern.SOLID -> {
                    canvas.drawColor(primary)
                }
                EditorBackgroundPattern.LINEAR_GRADIENT -> {
                    paint.shader = LinearGradient(0f, 0f, width, height, primary, secondary, Shader.TileMode.CLAMP)
                    canvas.drawRect(0f, 0f, width, height, paint)
                }
                EditorBackgroundPattern.RADIAL_MESH -> {
                    paint.shader = RadialGradient(
                        width * 0.5f, height * 0.45f, max(width, height) * 0.72f,
                        secondary, primary, Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, width, height, paint)
                }
                EditorBackgroundPattern.GRID -> {
                    canvas.drawColor(primary)
                    val step = max(24f, min(width, height) / 14f)
                    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = secondary
                        alpha = 110
                        strokeWidth = max(1.5f, width / 500f)
                    }
                    var x = 0f
                    while (x <= width) {
                        canvas.drawLine(x, 0f, x, height, linePaint)
                        x += step
                    }
                    var y = 0f
                    while (y <= height) {
                        canvas.drawLine(0f, y, width, y, linePaint)
                        y += step
                    }
                }
                EditorBackgroundPattern.DOTS -> {
                    canvas.drawColor(primary)
                    val step = max(24f, min(width, height) / 13f)
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = secondary
                        alpha = 150
                    }
                    val radius = max(2.2f, width / 300f)
                    var y = step * 0.5f
                    while (y < height) {
                        var x = step * 0.5f
                        while (x < width) {
                            canvas.drawCircle(x, y, radius, dotPaint)
                            x += step
                        }
                        y += step
                    }
                }
                EditorBackgroundPattern.STRIPES -> {
                    canvas.drawColor(primary)
                    val step = max(28f, min(width, height) / 11f)
                    val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = secondary
                        alpha = 90
                        strokeWidth = step * 0.35f
                    }
                    var offset = -height
                    while (offset < width + height) {
                        canvas.drawLine(offset, 0f, offset + height, height, stripePaint)
                        offset += step
                    }
                }
            }
        }

        fun drawActiveProjectOverlays(
            canvas: Canvas,
            project: VideoEditorProject,
            timelineMs: Long,
            width: Float,
            height: Float
        ) {
            val mainVideoTrack = project.tracks.firstOrNull { it.type == EditorTrackType.MAIN_VIDEO && !it.isHidden }
            val activeVideoClip = mainVideoTrack?.clips?.firstOrNull { timelineMs in it.startTimeMs..it.endTimeMs }
            if (activeVideoClip != null) {
                // 1a. Clip Mask Overlay
                drawClipMaskMatte(canvas, project, activeVideoClip, timelineMs - activeVideoClip.startTimeMs, width, height)

                // 1b. Vignette & Glow post-processing
                val vig = activeVideoClip.color.vignette.coerceIn(0f, 1f)
                if (vig > 0.02f) {
                    val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            width / 2f,
                            height / 2f,
                            max(width, height) * 0.68f,
                            intArrayOf(Color.TRANSPARENT, Color.argb((vig * 210).toInt(), 0, 0, 0)),
                            floatArrayOf(0.45f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(0f, 0f, width, height, vigPaint)
                }
                val glow = activeVideoClip.color.glow.coerceIn(0f, 1f)
                if (glow > 0.02f) {
                    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            width / 2f,
                            height / 2f,
                            max(width, height) * 0.55f,
                            intArrayOf(Color.argb((glow * 64).toInt(), 255, 240, 210), Color.TRANSPARENT),
                            floatArrayOf(0f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(0f, 0f, width, height, glowPaint)
                }
            }

            // 2. Render shapes & stickers (GRAPHICS)
            project.tracks.filter { it.type == EditorTrackType.GRAPHICS && !it.isHidden }.forEach { track ->
                track.clips.filter { timelineMs in it.startTimeMs..it.endTimeMs }.forEach { clip ->
                    drawShapeOrSticker(canvas, clip, timelineMs - clip.startTimeMs, width, height)
                }
            }

            // 3. Render text & karaoke subtitles (TEXT_SUBTITLE)
            project.tracks.filter { it.type == EditorTrackType.TEXT_SUBTITLE && !it.isHidden }.forEach { track ->
                track.clips.filter { timelineMs in it.startTimeMs..it.endTimeMs }.forEach { clip ->
                    drawTextOrSubtitle(canvas, clip, timelineMs - clip.startTimeMs, width, height)
                }
            }
        }

        private fun drawClipMaskMatte(
            canvas: Canvas,
            project: VideoEditorProject,
            clip: EditorClip,
            elapsedMs: Long,
            width: Float,
            height: Float
        ) {
            val tf = clip.evaluateTransformAt(elapsedMs)
            if (tf.maskType == EditorMaskType.NONE) return
            val bgColor = parseColorSafe(project.backgroundColorHex, Color.rgb(11, 11, 15))
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val scale = tf.maskScale.coerceIn(0.2f, 1f)

            if (tf.maskType == EditorMaskType.RADIAL_SPOT) {
                val r = (min(width, height) * 0.5f * scale).coerceAtLeast(24f)
                val featherStop = (1f - tf.maskFeather.coerceIn(0.02f, 0.48f)).coerceIn(0.25f, 0.96f)
                val colors = if (tf.maskInvert) {
                    intArrayOf(bgColor, Color.TRANSPARENT)
                } else {
                    intArrayOf(Color.TRANSPARENT, bgColor)
                }
                maskPaint.shader = RadialGradient(
                    width / 2f, height / 2f, r,
                    colors, floatArrayOf(featherStop, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, width, height, maskPaint)
                return
            }

            val maskPath = Path()
            val padW = width * (1f - scale) * 0.5f
            val padH = height * (1f - scale) * 0.5f
            when (tf.maskType) {
                EditorMaskType.CIRCLE -> {
                    val r = min(width, height) * 0.5f * scale
                    maskPath.addCircle(width / 2f, height / 2f, r, Path.Direction.CW)
                }
                EditorMaskType.RECTANGLE -> {
                    maskPath.addRect(padW, padH, width - padW, height - padH, Path.Direction.CW)
                }
                EditorMaskType.ROUNDED -> {
                    val cr = min(width, height) * 0.12f
                    maskPath.addRoundRect(RectF(padW, padH, width - padW, height - padH), cr, cr, Path.Direction.CW)
                }
                EditorMaskType.LINEAR_SPLIT -> {
                    val splitX = width * scale.coerceIn(0.15f, 0.9f)
                    maskPath.addRect(0f, 0f, splitX, height, Path.Direction.CW)
                }
                else -> return
            }
            canvas.save()
            if (tf.maskInvert) {
                canvas.clipPath(maskPath)
            } else {
                @Suppress("DEPRECATION")
                canvas.clipPath(maskPath, Region.Op.DIFFERENCE)
            }
            canvas.drawRect(0f, 0f, width, height, maskPaint)
            canvas.restore()
        }

        private fun drawShapeOrSticker(
            canvas: Canvas,
            clip: EditorClip,
            elapsedMs: Long,
            width: Float,
            height: Float
        ) {
            val shape = clip.shapeStyle ?: return
            val tf = clip.evaluateTransformAt(elapsedMs)
            val anim = computeAnimationVisual(shape.animation, elapsedMs, clip.durationMs)
            val alpha = (tf.opacity * anim.alpha).coerceIn(0f, 1f)
            if (alpha <= 0.01f) return

            val cx = width * (0.5f + tf.posX * 0.5f) + anim.offsetX * width
            val cy = height * (0.5f + tf.posY * 0.5f) + anim.offsetY * height
            val baseSize = min(width, height) * 0.20f * tf.scale * anim.scale

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(tf.rotationDeg + anim.rotationDeg)

            val emoji = shape.stickerEmoji
            if (!emoji.isNullOrBlank()) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    textSize = baseSize * 0.92f
                    this.alpha = (alpha * 255).toInt()
                }
                val fm = p.fontMetrics
                canvas.drawText(emoji, 0f, -(fm.ascent + fm.descent) / 2f, p)
                canvas.restore()
                return
            }

            val fillColor = parseColorSafe(shape.fillColorHex, Color.RED)
            val strokeColor = parseColorSafe(shape.strokeColorHex, Color.WHITE)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = fillColor
                this.alpha = (Color.alpha(fillColor) * alpha).toInt()
            }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = strokeColor
                strokeWidth = shape.strokeWidth.coerceAtLeast(0f) * (width / 720f)
                this.alpha = (Color.alpha(strokeColor) * alpha).toInt()
            }

            val half = baseSize / 2f
            when (shape.shapeType) {
                EditorShapeType.RECTANGLE -> {
                    val rect = RectF(-half, -half * 0.72f, half, half * 0.72f)
                    val cr = shape.cornerRadius * (width / 720f)
                    canvas.drawRoundRect(rect, cr, cr, fillPaint)
                    if (shape.strokeWidth > 0f) canvas.drawRoundRect(rect, cr, cr, strokePaint)
                }
                EditorShapeType.CIRCLE -> {
                    canvas.drawCircle(0f, 0f, half, fillPaint)
                    if (shape.strokeWidth > 0f) canvas.drawCircle(0f, 0f, half, strokePaint)
                }
                EditorShapeType.TRIANGLE -> {
                    val path = Path().apply {
                        moveTo(0f, -half)
                        lineTo(half, half * 0.85f)
                        lineTo(-half, half * 0.85f)
                        close()
                    }
                    canvas.drawPath(path, fillPaint)
                    if (shape.strokeWidth > 0f) canvas.drawPath(path, strokePaint)
                }
                EditorShapeType.STAR -> {
                    val path = buildPolygonPath(points = 5, outerR = half, innerR = half * 0.44f)
                    canvas.drawPath(path, fillPaint)
                    if (shape.strokeWidth > 0f) canvas.drawPath(path, strokePaint)
                }
                EditorShapeType.POLYGON -> {
                    val path = buildPolygonPath(points = 6, outerR = half, innerR = half)
                    canvas.drawPath(path, fillPaint)
                    if (shape.strokeWidth > 0f) canvas.drawPath(path, strokePaint)
                }
                EditorShapeType.ARROW -> {
                    val path = Path().apply {
                        moveTo(-half, -half * 0.25f)
                        lineTo(half * 0.25f, -half * 0.25f)
                        lineTo(half * 0.25f, -half * 0.65f)
                        lineTo(half, 0f)
                        lineTo(half * 0.25f, half * 0.65f)
                        lineTo(half * 0.25f, half * 0.25f)
                        lineTo(-half, half * 0.25f)
                        close()
                    }
                    canvas.drawPath(path, fillPaint)
                    if (shape.strokeWidth > 0f) canvas.drawPath(path, strokePaint)
                }
                EditorShapeType.LINE -> {
                    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        color = fillColor
                        strokeWidth = max(6f, shape.strokeWidth * 2f) * (width / 720f)
                        this.alpha = (255 * alpha).toInt()
                    }
                    canvas.drawLine(-half * 1.3f, 0f, half * 1.3f, 0f, linePaint)
                }
            }
            canvas.restore()
        }

        private fun drawTextOrSubtitle(
            canvas: Canvas,
            clip: EditorClip,
            elapsedMs: Long,
            width: Float,
            height: Float
        ) {
            val style = clip.textStyle ?: return
            val tf = clip.evaluateTransformAt(elapsedMs)
            val anim = computeAnimationVisual(style.animation, elapsedMs, clip.durationMs)
            val alpha = (tf.opacity * anim.alpha).coerceIn(0f, 1f)
            if (alpha <= 0.01f) return

            val activeCue = if (clip.kind == EditorClipKind.SUBTITLE && clip.subtitleCues.isNotEmpty()) {
                clip.subtitleCues.firstOrNull { elapsedMs in it.startMs..it.endMs } ?: return
            } else null

            val rawText = activeCue?.text ?: style.text
            if (rawText.isBlank()) return

            val displayText = if (style.animation == EditorTextAnimation.TYPEWRITER) {
                val revealDuration = min(1400L, clip.durationMs).coerceAtLeast(300L)
                val chars = ((elapsedMs.toFloat() / revealDuration.toFloat()).coerceIn(0.05f, 1f) * rawText.length).toInt().coerceIn(1, rawText.length)
                rawText.take(chars)
            } else rawText

            val scaleFactor = min(width, height) / 720f
            val textSizePx = (style.fontSizeSp * 2.15f * scaleFactor * tf.scale * anim.scale).coerceIn(16f, 240f)
            val typefaceStyle = when {
                style.bold && style.italic -> Typeface.BOLD_ITALIC
                style.bold -> Typeface.BOLD
                style.italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            val family = when (style.fontStyle) {
                EditorTextFontStyle.SANS -> Typeface.SANS_SERIF
                EditorTextFontStyle.SERIF -> Typeface.SERIF
                EditorTextFontStyle.MONO -> Typeface.MONOSPACE
                EditorTextFontStyle.DISPLAY -> Typeface.DEFAULT_BOLD
            }

            val cx = width * (0.5f + tf.posX * 0.5f) + anim.offsetX * width
            val defaultY = if (clip.kind == EditorClipKind.SUBTITLE && tf.posY == 0f) 0.78f else 0.5f + tf.posY * 0.5f
            val cy = height * defaultY + anim.offsetY * height

            val primaryColor = parseColorSafe(style.colorHex, Color.WHITE)
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.textSize = textSizePx
                this.typeface = Typeface.create(family, typefaceStyle)
                color = primaryColor
                this.alpha = (alpha * 255).toInt()
                if (style.shadowEnabled) {
                    setShadowLayer(8f * scaleFactor, 2f * scaleFactor, 3f * scaleFactor, Color.argb((185 * alpha).toInt(), 0, 0, 0))
                }
                if (style.useGradient) {
                    val grad2 = parseColorSafe(style.gradientColorHex, primaryColor)
                    shader = LinearGradient(
                        -width * 0.3f, 0f, width * 0.3f, 0f,
                        primaryColor, grad2, Shader.TileMode.CLAMP
                    )
                }
            }

            val maxBoxWidth = (width * 0.86f).toInt().coerceAtLeast(160)
            val align = when (style.align) {
                EditorTextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
                EditorTextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                EditorTextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            }

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(tf.rotationDeg + anim.rotationDeg)

            if (style.karaokeEnabled && activeCue != null) {
                drawKaraokeLine(canvas, displayText, textPaint, style, activeCue, elapsedMs, alpha, scaleFactor)
                canvas.restore()
                return
            }

            val layout = StaticLayout.Builder.obtain(displayText, 0, displayText.length, textPaint, maxBoxWidth)
                .setAlignment(align)
                .setIncludePad(true)
                .build()

            val boxW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: maxBoxWidth.toFloat()
            val boxH = layout.height.toFloat()

            if (style.bgPillEnabled) {
                val bgCol = parseColorSafe(style.bgColorHex, Color.argb(180, 15, 15, 22))
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = bgCol
                    this.alpha = (Color.alpha(bgCol) * alpha).toInt()
                }
                val padX = 22f * scaleFactor
                val padY = 12f * scaleFactor
                canvas.drawRoundRect(
                    RectF(-boxW / 2f - padX, -boxH / 2f - padY, boxW / 2f + padX, boxH / 2f + padY),
                    18f * scaleFactor,
                    18f * scaleFactor,
                    bgPaint
                )
            }

            canvas.translate(-maxBoxWidth / 2f, -boxH / 2f)
            if (style.strokeWidth > 0f) {
                val strokePaint = TextPaint(textPaint).apply {
                    shader = null
                    clearShadowLayer()
                    this.style = Paint.Style.STROKE
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = style.strokeWidth * 2.2f * scaleFactor
                    color = parseColorSafe(style.strokeColorHex, Color.BLACK)
                    this.alpha = (alpha * 255).toInt()
                }
                val strokeLayout = StaticLayout.Builder.obtain(displayText, 0, displayText.length, strokePaint, maxBoxWidth)
                    .setAlignment(align)
                    .setIncludePad(true)
                    .build()
                strokeLayout.draw(canvas)
            }
            layout.draw(canvas)
            canvas.restore()
        }

        private fun drawKaraokeLine(
            canvas: Canvas,
            text: String,
            paint: TextPaint,
            style: EditorTextStyle,
            cue: EditorSubtitleCue,
            elapsedMs: Long,
            alpha: Float,
            scaleFactor: Float
        ) {
            val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return
            val span = (cue.endMs - cue.startMs).coerceAtLeast(1L)
            val progress = ((elapsedMs - cue.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            val activeWordIdx = (progress * words.size).toInt().coerceIn(0, words.lastIndex)

            val spaceW = paint.measureText(" ")
            val totalW = words.sumOf { paint.measureText(it).toDouble() }.toFloat() + spaceW * (words.size - 1)
            val fm = paint.fontMetrics
            val lineH = fm.descent - fm.ascent

            if (style.bgPillEnabled) {
                val bgCol = parseColorSafe(style.bgColorHex, Color.argb(180, 15, 15, 22))
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = bgCol
                    this.alpha = (Color.alpha(bgCol) * alpha).toInt()
                }
                canvas.drawRoundRect(
                    RectF(-totalW / 2f - 20f * scaleFactor, -lineH / 2f - 10f * scaleFactor, totalW / 2f + 20f * scaleFactor, lineH / 2f + 10f * scaleFactor),
                    16f * scaleFactor,
                    16f * scaleFactor,
                    bgPaint
                )
            }

            var cursorX = -totalW / 2f
            val baselineY = -(fm.ascent + fm.descent) / 2f
            val activeCol = parseColorSafe(style.karaokeActiveColorHex, Color.YELLOW)
            val baseCol = parseColorSafe(style.colorHex, Color.WHITE)

            words.forEachIndexed { idx, word ->
                val wordPaint = TextPaint(paint).apply {
                    shader = null
                    color = if (idx <= activeWordIdx) activeCol else baseCol
                    this.alpha = (alpha * 255).toInt()
                }
                if (style.strokeWidth > 0f) {
                    val sp = TextPaint(wordPaint).apply {
                        this.style = Paint.Style.STROKE
                        strokeWidth = style.strokeWidth * 2f * scaleFactor
                        color = parseColorSafe(style.strokeColorHex, Color.BLACK)
                        clearShadowLayer()
                    }
                    canvas.drawText(word, cursorX, baselineY, sp)
                }
                canvas.drawText(word, cursorX, baselineY, wordPaint)
                cursorX += paint.measureText(word) + spaceW
            }
        }

        private fun buildPolygonPath(points: Int, outerR: Float, innerR: Float): Path {
            val path = Path()
            val total = if (outerR == innerR) points else points * 2
            for (i in 0 until total) {
                val r = if (outerR == innerR || i % 2 == 0) outerR else innerR
                val angle = -PI / 2.0 + (2.0 * PI * i / total)
                val x = (r * cos(angle)).toFloat()
                val y = (r * sin(angle)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            return path
        }
    }
}

data class AnimationVisualState(
    val alpha: Float = 1f,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotationDeg: Float = 0f
)

fun computeAnimationVisual(
    animation: EditorTextAnimation,
    elapsedMs: Long,
    totalDurationMs: Long
): AnimationVisualState {
    val inDur = min(550L, totalDurationMs / 2L).coerceAtLeast(150L)
    val p = (elapsedMs.toFloat() / inDur.toFloat()).coerceIn(0f, 1f)
    val sec = elapsedMs / 1000f
    return when (animation) {
        EditorTextAnimation.NONE,
        EditorTextAnimation.TYPEWRITER -> AnimationVisualState()
        EditorTextAnimation.FADE,
        EditorTextAnimation.BLUR_IN -> AnimationVisualState(alpha = p)
        EditorTextAnimation.SLIDE_UP -> AnimationVisualState(alpha = p, offsetY = (1f - p) * 0.14f)
        EditorTextAnimation.SLIDE_DOWN -> AnimationVisualState(alpha = p, offsetY = -(1f - p) * 0.14f)
        EditorTextAnimation.SLIDE_LEFT -> AnimationVisualState(alpha = p, offsetX = (1f - p) * 0.18f)
        EditorTextAnimation.SLIDE_RIGHT -> AnimationVisualState(alpha = p, offsetX = -(1f - p) * 0.18f)
        EditorTextAnimation.ZOOM_IN -> AnimationVisualState(alpha = p, scale = 0.5f + 0.5f * p)
        EditorTextAnimation.ZOOM_OUT -> AnimationVisualState(alpha = p, scale = 1.45f - 0.45f * p)
        EditorTextAnimation.BOUNCE -> {
            val bounce = sin(p * PI).toFloat() * 0.25f
            AnimationVisualState(alpha = p, scale = 0.7f + 0.3f * p + bounce)
        }
        EditorTextAnimation.POP -> AnimationVisualState(alpha = p, scale = if (p < 0.7f) (p / 0.7f) * 1.15f else 1.15f - ((p - 0.7f) / 0.3f) * 0.15f)
        EditorTextAnimation.ELASTIC -> AnimationVisualState(alpha = p, scale = 1f + sin(p * 12f) * (1f - p) * 0.35f)
        EditorTextAnimation.GLITCH -> {
            val jitter = if (((elapsedMs / 80L) % 7L) == 0L) 0.025f else 0f
            AnimationVisualState(offsetX = jitter, offsetY = -jitter * 0.5f)
        }
        EditorTextAnimation.PULSE -> AnimationVisualState(scale = 1f + 0.08f * sin(sec * 5f))
        EditorTextAnimation.FLOAT -> AnimationVisualState(offsetY = 0.025f * sin(sec * 3.2f))
        EditorTextAnimation.ROTATE_IN -> AnimationVisualState(alpha = p, scale = 0.6f + 0.4f * p, rotationDeg = (1f - p) * -28f)
        EditorTextAnimation.SPIN -> AnimationVisualState(alpha = p, rotationDeg = (1f - p) * 360f)
        EditorTextAnimation.SWING -> AnimationVisualState(rotationDeg = 8f * sin(sec * 4f))
        EditorTextAnimation.DROP -> AnimationVisualState(alpha = p, offsetY = -(1f - p * p) * 0.28f)
        EditorTextAnimation.KARAOKE_WAVE -> AnimationVisualState(offsetY = 0.012f * sin(sec * 6f))
    }
}

fun parseColorSafe(hex: String, fallback: Int): Int {
    return try {
        Color.parseColor(hex.trim())
    } catch (_: Throwable) {
        fallback
    }
}

@UnstableApi
class KuroAudioFxProcessor(
    private val settings: EditorAudioSettings,
    private val clipStartTimeMs: Long = 0L,
    private val clipDurationMs: Long,
    private val duckingWindowsMs: List<LongRange> = emptyList()
) : BaseAudioProcessor() {

    private var processedFrames: Long = 0L
    private var delayBuffer = FloatArray(0)
    private var delayWritePos = 0
    private var envFollower = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        val bufLen = (inputAudioFormat.sampleRate * inputAudioFormat.channelCount).coerceIn(8000, 96000)
        delayBuffer = FloatArray(bufLen)
        delayWritePos = 0
        envFollower = 0f
        return inputAudioFormat
    }

    override fun onFlush() {
        processedFrames = 0L
        delayBuffer.fill(0f)
        delayWritePos = 0
        envFollower = 0f
    }

    override fun onReset() {
        processedFrames = 0L
        delayBuffer = FloatArray(0)
        delayWritePos = 0
        envFollower = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val eqGain = when (settings.eqPreset) {
            EditorAudioEqPreset.ORIGINAL -> 1.0f
            EditorAudioEqPreset.VOICE_BOOST -> 1.18f
            EditorAudioEqPreset.DEEP_BASS -> 1.12f
            EditorAudioEqPreset.RADIO_LOFI -> 0.85f
            EditorAudioEqPreset.STUDIO -> 1.08f
        }
        val baseVol = if (settings.muted) 0f else (settings.volume * eqGain).coerceIn(0f, 2.5f)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val delaySamples = ((settings.delayMs.coerceIn(0, 600) * sampleRate) / 1000) * channels
        val reverbTap1 = ((65 * sampleRate) / 1000) * channels
        val reverbTap2 = ((135 * sampleRate) / 1000) * channels
        val noiseGateThresh = (settings.noiseReduction.coerceIn(0f, 1f) * 1400f)

        val out = replaceOutputBuffer(remaining)
        while (inputBuffer.hasRemaining()) {
            val currentTimeMs = (processedFrames * 1000L) / sampleRate
            val timelineMs = clipStartTimeMs + currentTimeMs
            var fade = 1f
            if (settings.fadeInMs > 0L && currentTimeMs < settings.fadeInMs) {
                fade *= (currentTimeMs.toFloat() / settings.fadeInMs.toFloat()).coerceIn(0f, 1f)
            }
            if (settings.fadeOutMs > 0L && clipDurationMs > settings.fadeOutMs) {
                val rem = (clipDurationMs - currentTimeMs).coerceAtLeast(0L)
                if (rem < settings.fadeOutMs) {
                    fade *= (rem.toFloat() / settings.fadeOutMs.toFloat()).coerceIn(0f, 1f)
                }
            }

            // Auto-ducking: gently duck background music by -9dB when voiceover clips are active
            val duckFactor = if (settings.autoDucking && !settings.isVoiceover &&
                duckingWindowsMs.any { timelineMs in it }
            ) 0.35f else 1f

            val gain = baseVol * fade * duckFactor
            for (ch in 0 until channels) {
                if (inputBuffer.remaining() >= 2) {
                    var x = inputBuffer.short.toFloat()

                    // Soft noise gate
                    if (noiseGateThresh > 5f && abs(x) < noiseGateThresh) {
                        x *= 0.18f
                    }

                    // Soft-knee compressor
                    if (settings.compressorEnabled) {
                        val absX = abs(x)
                        envFollower = envFollower * 0.92f + absX * 0.08f
                        val thresh = 12000f
                        if (envFollower > thresh) {
                            val ratio = thresh + (envFollower - thresh) * 0.35f
                            x *= (ratio / envFollower.coerceAtLeast(1f))
                        }
                        x *= 1.12f
                    }

                    // Delay / Reverb / Chorus ring buffer DSP
                    if (delayBuffer.isNotEmpty()) {
                        var wet = 0f
                        if (delaySamples in 1 until delayBuffer.size) {
                            val readIdx = (delayWritePos - delaySamples + delayBuffer.size) % delayBuffer.size
                            wet += delayBuffer[readIdx] * 0.36f
                        }
                        if (settings.reverbAmount > 0.02f) {
                            val t1 = if (reverbTap1 < delayBuffer.size) delayBuffer[(delayWritePos - reverbTap1 + delayBuffer.size) % delayBuffer.size] else 0f
                            val t2 = if (reverbTap2 < delayBuffer.size) delayBuffer[(delayWritePos - reverbTap2 + delayBuffer.size) % delayBuffer.size] else 0f
                            wet += (t1 * 0.55f + t2 * 0.35f) * settings.reverbAmount.coerceIn(0f, 1f) * 0.48f
                        }
                        if (settings.chorusEnabled) {
                            val modOffset = ((18f + 9f * sin(processedFrames * 0.002)) * sampleRate / 1000f).toInt() * channels
                            if (modOffset in 1 until delayBuffer.size) {
                                val readIdx = (delayWritePos - modOffset + delayBuffer.size) % delayBuffer.size
                                wet += delayBuffer[readIdx] * 0.28f
                            }
                        }
                        delayBuffer[delayWritePos] = (x + wet * 0.4f).coerceIn(-32767f, 32767f)
                        delayWritePos = (delayWritePos + 1) % delayBuffer.size
                        x += wet
                    }

                    val scaled = (x * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    out.putShort(scaled)
                }
            }
            processedFrames++
        }
        out.flip()
    }
}
