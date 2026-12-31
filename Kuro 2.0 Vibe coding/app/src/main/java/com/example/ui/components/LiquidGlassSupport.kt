package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalKuroColors
import kotlin.math.cos
import kotlin.math.sin

val LocalLiquidGlassActive = staticCompositionLocalOf { false }
val LocalLiquidGlassBackdrop = staticCompositionLocalOf<LiquidGlassBackdropState?> { null }
val LocalInsideLiquidGlassBackdrop = staticCompositionLocalOf { false }
val LocalFloatingGlassDockBottomPadding = androidx.compose.runtime.compositionLocalOf<Dp> { 0.dp }

/**
 * AGSL shader simulating iOS-style Liquid Glass optics:
 * - Rounded-rect SDF surface normal calculation
 * - Snell-inspired inward lens refraction along the curved bezel
 * - Subtle RGB chromatic prism dispersion near the edge
 * - Directional Fresnel specular highlight + soft top dome sheen
 *
 * Uses float3/float4 math internally with safe pow() guards for broad GPU compatibility.
 */
private const val LIQUID_GLASS_AGSL_SHADER = """
    uniform shader content;
    uniform float2 size;
    uniform float radius;
    uniform float rimWidth;
    uniform float refraction;
    uniform float dispersion;
    uniform float highlightStrength;
    uniform float isDark;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r, r);
        return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 safeSize = max(size, float2(1.0, 1.0));
        float2 halfSize = safeSize * 0.5;
        float maxR = min(halfSize.x, halfSize.y);
        float r = clamp(radius, 0.0, maxR);
        float2 p = fragCoord - halfSize;

        float d = sdRoundedBox(p, halfSize, r);
        float eps = 1.5;
        float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
        float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
        float2 grad = float2(dx, dy);
        float gLen = max(length(grad), 0.0001);
        float2 n = grad / gLen;

        float inset = max(-d, 0.0);
        float rw = max(rimWidth, 2.0);
        float t = 1.0 - clamp(inset / rw, 0.0, 1.0);
        float curve = t * t * (3.0 - 2.0 * t);

        float2 offset = -n * (curve * refraction);
        float2 dispVec = -n * (curve * curve * dispersion);

        float2 uvR = clamp(fragCoord + offset + dispVec, float2(0.0, 0.0), safeSize);
        float2 uvG = clamp(fragCoord + offset, float2(0.0, 0.0), safeSize);
        float2 uvB = clamp(fragCoord + offset - dispVec, float2(0.0, 0.0), safeSize);

        half4 cR = content.eval(uvR);
        half4 cG = content.eval(uvG);
        half4 cB = content.eval(uvB);
        float3 rgb = float3(float(cR.r), float(cG.g), float(cB.b));

        float edgeBand = exp(-inset * 0.24);
        float lightDir = clamp((-n.x * 0.62 - n.y * 0.78) * 0.5 + 0.5, 0.0001, 1.0);
        float backDir = clamp((n.x * 0.55 + n.y * 0.83) * 0.5 + 0.5, 0.0001, 1.0);
        float spec = edgeBand * (0.28 + 0.72 * pow(lightDir, 2.1)) * highlightStrength;
        float bounce = edgeBand * pow(backDir, 2.8) * highlightStrength * 0.45;

        float yNorm = clamp(1.0 - (fragCoord.y / safeSize.y), 0.0001, 1.0);
        float crown = pow(yNorm, 2.8) * (isDark > 0.5 ? 0.14 : 0.26);

        float3 specColor = float3(spec + crown, spec + crown, spec + crown);
        float3 bounceColor = float3(0.76, 0.90, 1.0) * bounce;
        float3 outRgb = clamp(rgb + specColor + bounceColor, float3(0.0, 0.0, 0.0), float3(1.0, 1.0, 1.0));
        return half4(half(outRgb.r), half(outRgb.g), half(outRgb.b), cG.a);
    }
"""

enum class LiquidGlassTier {
    AGSL_REFRACTION,
    RENDER_EFFECT_BLUR,
    OPTICAL_FALLBACK
}

object LiquidGlassSupport {
    private val XIAOMI_BRANDS = setOf("xiaomi", "redmi", "poco")

    fun currentTier(): LiquidGlassTier = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassTier.AGSL_REFRACTION
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> LiquidGlassTier.RENDER_EFFECT_BLUR
        else -> LiquidGlassTier.OPTICAL_FALLBACK
    }

    fun isXiaomiOrHyperOs(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        if (manufacturer in XIAOMI_BRANDS || brand in XIAOMI_BRANDS) {
            return true
        }
        val hyperOsVersion = readSystemProperty("ro.mi.os.version.name")
        val miuiVersion = readSystemProperty("ro.miui.ui.version.name")
        return hyperOsVersion.isNotBlank() || miuiVersion.isNotBlank()
    }

    fun isCrossWindowBlurEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            val windowManager = context.getSystemService(WindowManager::class.java)
            windowManager?.isCrossWindowBlurEnabled == true
        } catch (_: Throwable) {
            false
        }
    }

    fun isNativelySupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            isCrossWindowBlurEnabled(context) || isXiaomiOrHyperOs()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Enables real Android 12+ system window blur behind floating dialog/sheet windows when active.
     */
    fun applyWindowBlur(window: Window?, active: Boolean, blurRadiusPx: Int = 56) {
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            if (active) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = blurRadiusPx.coerceIn(0, 150)
                }
                window.setBackgroundBlurRadius((blurRadiusPx * 0.7f).toInt().coerceIn(0, 120))
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = 0
                }
                window.setBackgroundBlurRadius(0)
            }
        } catch (_: Throwable) {
            // Safe no-op on OEM ROMs restricting window blur APIs.
        }
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String {
        return try {
            val systemProperties = Class.forName("android.os.SystemProperties")
            val getMethod = systemProperties.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String).orEmpty().trim()
        } catch (_: Throwable) {
            ""
        }
    }
}

/**
 * Strictly honors the user's Settings toggle ("obvio solo apretando ese botón").
 * When the toggle is OFF, Liquid Glass is completely disabled regardless of device OEM.
 */
@Composable
fun rememberLiquidGlassActive(manualOverride: Boolean): Boolean = manualOverride

@Stable
class LiquidGlassBackdropState(
    val layer: GraphicsLayer
) {
    var rootOffset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)
    var hasFrame by mutableStateOf(false)
    var canSample by mutableStateOf(true)
}

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

/**
 * Captures the underlying screen tree into [state.layer] so floating Liquid Glass chrome
 * (header, bottom dock, navigation rail, floating banners, snackbars) can optically blur
 * and refract the real live content scrolling underneath without any recursion.
 */
fun Modifier.liquidGlassBackdropSource(
    state: LiquidGlassBackdropState?,
    active: Boolean
): Modifier {
    if (state == null || !active) return this
    return this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                state.rootOffset = coords.positionInRoot()
                state.size = coords.size
            }
        }
        .drawWithContent {
            if (!state.canSample || size.width < 1f || size.height < 1f || state.layer.isReleased) {
                drawContent()
                return@drawWithContent
            }
            try {
                state.layer.record {
                    this@drawWithContent.drawContent()
                }
                state.hasFrame = true
                drawLayer(state.layer)
            } catch (_: Throwable) {
                drawContent()
            }
        }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun buildBlurredVibrantEffect(
    blurRadiusPx: Float,
    saturation: Float = 1.68f
): AndroidRenderEffect {
    val safeBlur = blurRadiusPx.coerceIn(1f, 80f)
    val matrix = ColorMatrix().apply { setSaturation(saturation) }
    val saturateEffect = AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix))
    val blurEffect = AndroidRenderEffect.createBlurEffect(safeBlur, safeBlur, Shader.TileMode.CLAMP)
    return AndroidRenderEffect.createChainEffect(blurEffect, saturateEffect)
}

@Composable
private fun rememberLiquidGlassRenderEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    blurRadiusPx: Float,
    rimWidthPx: Float,
    refractionPx: Float,
    dispersionPx: Float,
    highlightStrength: Float,
    isDark: Boolean
): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                RuntimeShader(LIQUID_GLASS_AGSL_SHADER)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }
    return remember(
        shader,
        widthPx.toInt(),
        heightPx.toInt(),
        cornerRadiusPx.toInt(),
        blurRadiusPx.toInt(),
        rimWidthPx.toInt(),
        refractionPx,
        dispersionPx,
        highlightStrength,
        isDark
    ) {
        try {
            val baseBlur = buildBlurredVibrantEffect(
                blurRadiusPx = blurRadiusPx,
                saturation = if (isDark) 1.72f else 1.50f
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && widthPx > 2f && heightPx > 2f) {
                shader.setFloatUniform("size", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
                shader.setFloatUniform("radius", cornerRadiusPx.coerceIn(0f, minOf(widthPx, heightPx) * 0.5f))
                shader.setFloatUniform("rimWidth", rimWidthPx.coerceAtLeast(4f))
                shader.setFloatUniform("refraction", refractionPx.coerceIn(0f, 40f))
                shader.setFloatUniform("dispersion", dispersionPx.coerceIn(0f, 8f))
                shader.setFloatUniform("highlightStrength", highlightStrength.coerceIn(0f, 1f))
                shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
                val refractionEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                AndroidRenderEffect.createChainEffect(refractionEffect, baseBlur).asComposeRenderEffect()
            } else {
                baseBlur.asComposeRenderEffect()
            }
        } catch (_: Throwable) {
            try {
                buildBlurredVibrantEffect(blurRadiusPx, 1.5f).asComposeRenderEffect()
            } catch (_: Throwable) {
                null
            }
        }
    }
}

/**
 * Full optical Liquid Glass container.
 * When placed outside the scrolling backdrop (e.g., Bottom Dock, Top Header, Nav Rail,
 * Floating Banners, Snackbars), it live-samples, blurs, saturates, and AGSL-refracts
 * the actual pixels underneath while keeping child text & icons razor-sharp.
 *
 * When placed inside the backdrop (or on the Web tab), it renders multi-layer optical glass
 * with specular meniscus reflections, internal caustics, and dual-edge chromatic rim.
 */
@Composable
fun LiquidGlassBox(
    shape: Shape,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    active: Boolean = LocalLiquidGlassActive.current,
    tintColor: Color = LocalKuroColors.current.bgSurface,
    borderHighlight: Color = Color.White,
    borderLowlight: Color = LocalKuroColors.current.border,
    blurRadius: Dp = 20.dp,
    refractionPx: Float = 16f,
    dispersionPx: Float = 2.4f,
    rimWidthDp: Dp = 24.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    if (!active) {
        Box(
            modifier = modifier,
            contentAlignment = contentAlignment,
            content = content
        )
        return
    }

    val kuro = LocalKuroColors.current
    val density = LocalDensity.current
    val backdrop = LocalLiquidGlassBackdrop.current
    val isInsideBackdrop = LocalInsideLiquidGlassBackdrop.current
    val canSampleLive = backdrop != null && !isInsideBackdrop && backdrop.canSample

    var myRootOffset by remember { mutableStateOf(Offset.Zero) }
    var mySize by remember { mutableStateOf(IntSize.Zero) }

    val widthPx = mySize.width.toFloat().coerceAtLeast(1f)
    val heightPx = mySize.height.toFloat().coerceAtLeast(1f)
    val cornerPx = with(density) { cornerRadius.toPx() }
    val blurPx = with(density) { blurRadius.toPx() }
    val rimPx = with(density) { rimWidthDp.toPx() }

    val renderEffect = if (canSampleLive) {
        rememberLiquidGlassRenderEffect(
            widthPx = widthPx,
            heightPx = heightPx,
            cornerRadiusPx = cornerPx,
            blurRadiusPx = blurPx,
            rimWidthPx = rimPx,
            refractionPx = refractionPx,
            dispersionPx = dispersionPx,
            highlightStrength = if (kuro.isDark) 0.24f else 0.42f,
            isDark = kuro.isDark
        )
    } else null

    val surfaceAlpha = when {
        canSampleLive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (kuro.isDark) 0.44f else 0.56f
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (kuro.isDark) 0.58f else 0.72f
        else -> if (kuro.isDark) 0.68f else 0.80f
    }

    val sheenBrush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (kuro.isDark) 0.20f else 0.55f),
        0.22f to Color.White.copy(alpha = if (kuro.isDark) 0.06f else 0.18f),
        0.65f to Color.Transparent,
        1f to kuro.infoAccent.copy(alpha = if (kuro.isDark) 0.12f else 0.08f)
    )

    val outerRimBrush = Brush.linearGradient(
        colors = listOf(
            borderHighlight.copy(alpha = if (kuro.isDark) 0.68f else 0.92f),
            kuro.accent.copy(alpha = if (kuro.isDark) 0.28f else 0.22f),
            borderLowlight.copy(alpha = if (kuro.isDark) 0.22f else 0.30f),
            kuro.infoAccent.copy(alpha = if (kuro.isDark) 0.42f else 0.34f)
        )
    )

    Box(
        contentAlignment = contentAlignment,
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    myRootOffset = coords.positionInRoot()
                    mySize = coords.size
                }
            }
            .clip(shape)
    ) {
        if (canSampleLive && backdrop != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (renderEffect != null) {
                            this.renderEffect = renderEffect
                        }
                        clip = true
                    }
                    .drawBehind {
                        if (backdrop.hasFrame && backdrop.canSample && !backdrop.layer.isReleased &&
                            backdrop.size.width > 0 && backdrop.size.height > 0
                        ) {
                            val dx = myRootOffset.x - backdrop.rootOffset.x
                            val dy = myRootOffset.y - backdrop.rootOffset.y
                            try {
                                translate(left = -dx, top = -dy) {
                                    drawLayer(backdrop.layer)
                                }
                            } catch (_: Throwable) {
                                // Safe fallback: tinted optical film below still renders cleanly.
                            }
                        }
                    }
            )
        }

        // Translucent optical glass tint + internal meniscus caustic + dual-edge prism bevel
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(tintColor.copy(alpha = surfaceAlpha))
                .background(sheenBrush)
                .drawBehind {
                    val strokeOuter = 1.1.dp.toPx()
                    val strokeInner = 0.7.dp.toPx()
                    val r = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
                    // Crisp inner highlight meniscus just inside the outer glass wall
                    val inset = strokeOuter * 1.4f
                    if (size.width > inset * 2.5f && size.height > inset * 2.5f) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (kuro.isDark) 0.24f else 0.65f),
                                0.35f to Color.Transparent,
                                1f to Color.White.copy(alpha = if (kuro.isDark) 0.08f else 0.28f)
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2f, size.height - inset * 2f),
                            cornerRadius = CornerRadius((r - inset).coerceAtLeast(1f)),
                            style = Stroke(width = strokeInner)
                        )
                    }
                    // Outer refractive rim
                    drawRoundRect(
                        brush = outerRimBrush,
                        topLeft = Offset(strokeOuter * 0.5f, strokeOuter * 0.5f),
                        size = Size(
                            (size.width - strokeOuter).coerceAtLeast(1f),
                            (size.height - strokeOuter).coerceAtLeast(1f)
                        ),
                        cornerRadius = CornerRadius(r),
                        style = Stroke(width = strokeOuter)
                    )
                }
        )

        content()
    }
}

/**
 * Multi-layer optical Liquid Glass surface modifier for cards, tiles, chips, pills,
 * search bars, settings rows, and buttons. Never blurs child text or icons.
 */
fun Modifier.liquidGlassSurface(
    active: Boolean,
    shape: Shape,
    tintColor: Color,
    borderHighlight: Color,
    borderLowlight: Color,
    cornerRadius: Dp = 18.dp,
    accentGlow: Color? = null,
    isDark: Boolean = true,
    elevated: Boolean = false
): Modifier {
    if (!active) {
        return this
            .clip(shape)
            .background(color = tintColor.copy(alpha = 0.96f), shape = shape)
            .border(
                width = 0.8.dp,
                color = borderLowlight.copy(alpha = 0.50f),
                shape = shape
            )
    }

    val baseAlpha = when {
        tintColor.alpha < 0.9f -> tintColor.alpha.coerceIn(0.10f, 0.56f)
        elevated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (isDark) 0.36f else 0.54f
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (isDark) 0.28f else 0.48f
        else -> if (isDark) 0.44f else 0.64f
    }

    val secondaryTint = accentGlow ?: Color(0xFF67E8F9)
    val lensFill = Brush.verticalGradient(
        0f to borderHighlight.copy(alpha = if (isDark) (if (elevated) 0.22f else 0.14f) else 0.50f),
        0.26f to tintColor.copy(alpha = (baseAlpha * 0.85f).coerceAtLeast(0.10f)),
        0.78f to tintColor.copy(alpha = (baseAlpha * 1.08f).coerceAtMost(0.58f)),
        1f to secondaryTint.copy(alpha = if (isDark) 0.12f else 0.08f)
    )

    val outerBorder = Brush.linearGradient(
        colors = listOf(
            borderHighlight.copy(alpha = if (isDark) 0.68f else 0.92f),
            (accentGlow ?: borderHighlight).copy(alpha = if (isDark) 0.28f else 0.24f),
            borderLowlight.copy(alpha = if (isDark) 0.24f else 0.26f),
            secondaryTint.copy(alpha = if (isDark) 0.42f else 0.30f)
        )
    )

    return this
        .clip(shape)
        .background(brush = lensFill, shape = shape)
        .drawWithContent {
            drawContent()
            val r = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
            val inset = 1.4.dp.toPx()
            if (size.width > inset * 3f && size.height > inset * 3f) {
                // Top curved specular meniscus arc inside the glass edge
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to borderHighlight.copy(alpha = if (isDark) 0.22f else 0.58f),
                        0.32f to Color.Transparent,
                        1f to borderHighlight.copy(alpha = if (isDark) 0.07f else 0.22f)
                    ),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2f, size.height - inset * 2f),
                    cornerRadius = CornerRadius((r - inset).coerceAtLeast(1f)),
                    style = Stroke(width = 0.65.dp.toPx())
                )
            }
            val outerStroke = 1.0.dp.toPx()
            drawRoundRect(
                brush = outerBorder,
                topLeft = Offset(outerStroke * 0.5f, outerStroke * 0.5f),
                size = Size(
                    (size.width - outerStroke).coerceAtLeast(1f),
                    (size.height - outerStroke).coerceAtLeast(1f)
                ),
                cornerRadius = CornerRadius(r),
                style = Stroke(width = outerStroke)
            )
        }
}

/**
 * Tactile iOS-style spring jelly press animation for Liquid Glass controls.
 */
@Composable
fun Modifier.liquidGlassPressScale(
    interactionSource: MutableInteractionSource,
    active: Boolean = LocalLiquidGlassActive.current,
    pressedScale: Float = 0.965f
): Modifier {
    if (!active) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "lg_press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Subtle animated chromatic light field rendered ONLY when Liquid Glass is active so
 * glass capsules, cards, headers, and docks have rich depth & color to blur and refract
 * even on solid Dark / AMOLED backgrounds.
 */
@Composable
fun LiquidGlassAmbientField(
    modifier: Modifier = Modifier,
    phaseShift: Float = 0f,
    intensity: Float = 1f
) {
    val kuro = LocalKuroColors.current
    val accentA = kuro.accent
    val accentB = kuro.infoAccent
    val accentC = kuro.accentSecondary

    val infinite = rememberInfiniteTransition(label = "lg_ambient")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "lg_drift"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lg_breathe"
    )

    val modeMul = if (kuro.isDark) 1.0f else 0.75f
    val alphaScale = (intensity * modeMul).coerceIn(0.2f, 1.35f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val t = drift + phaseShift

        // Primary upper-left prismatic orb
        val c1 = Offset(w * (0.20f + 0.18f * sin(t)), h * (0.16f + 0.10f * cos(t * 0.8f)))
        val r1 = maxOf(w, h) * 0.54f * breathe
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentA.copy(alpha = (0.34f * alphaScale).coerceAtMost(0.46f)),
                    accentA.copy(alpha = (0.11f * alphaScale).coerceAtMost(0.20f)),
                    Color.Transparent
                ),
                center = c1,
                radius = r1
            ),
            radius = r1,
            center = c1
        )

        // Secondary lower-right aqua orb
        val c2 = Offset(w * (0.80f + 0.15f * cos(t * 0.9f)), h * (0.76f + 0.12f * sin(t * 1.1f)))
        val r2 = maxOf(w, h) * 0.52f * (2f - breathe * 0.86f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentB.copy(alpha = (0.28f * alphaScale).coerceAtMost(0.38f)),
                    accentB.copy(alpha = (0.09f * alphaScale).coerceAtMost(0.16f)),
                    Color.Transparent
                ),
                center = c2,
                radius = r2
            ),
            radius = r2,
            center = c2
        )

        // Mid-canvas luminous highlight orb
        val c3 = Offset(w * (0.52f + 0.24f * sin(t * 0.65f + 2.1f)), h * (0.46f + 0.14f * cos(t * 0.72f + 1.0f)))
        val r3 = maxOf(w, h) * 0.44f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentC.copy(alpha = (0.22f * alphaScale).coerceAtMost(0.30f)),
                    Color.Transparent
                ),
                center = c3,
                radius = r3
            ),
            radius = r3,
            center = c3
        )
    }
}
