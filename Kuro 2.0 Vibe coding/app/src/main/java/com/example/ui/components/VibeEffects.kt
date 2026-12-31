package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.NavTab
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Returns true when system animator duration scale is set to 0 (reduced motion).
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Tactile spring scale feedback modifier for press interactions.
 */
fun Modifier.vibePressScale(pressedScale: Float = 0.97f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "vibe_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                waitForUpOrCancellation()
                pressed = false
            }
        }
}

/**
 * Animated aurora + subtle dot-matrix backdrop exclusive to Kuro Vibe.
 */
@Composable
fun VibeAmbientBackdrop(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    phaseShift: Float = 0f,
    primaryAccent: Color? = null,
    secondaryAccent: Color? = null,
    showGrid: Boolean = true
) {
    val kuro = LocalKuroColors.current
    val accentA = primaryAccent ?: kuro.accent
    val accentB = secondaryAccent ?: kuro.infoAccent
    val accentC = kuro.accentSecondary
    val reducedMotion = rememberReducedMotion()

    val drift: Float
    val pulse: Float
    if (reducedMotion) {
        drift = 0f
        pulse = 1f
    } else {
        val infinite = rememberInfiniteTransition(label = "vibe_aurora")
        val animatedDrift by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vibe_drift"
        )
        val animatedPulse by infinite.animateFloat(
            initialValue = 0.86f,
            targetValue = 1.14f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "vibe_pulse"
        )
        drift = animatedDrift
        pulse = animatedPulse
    }

    val darkMul = if (kuro.isDark) 1f else 0.5f
    val alphaScale = (intensity * darkMul).coerceIn(0.05f, 1.35f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val t = drift + phaseShift

        // Subtle futuristic dot matrix
        if (showGrid && w > 0f && h > 0f) {
            val step = 36.dp.toPx()
            val dotColor = accentA.copy(alpha = (0.085f * alphaScale).coerceAtMost(0.14f))
            var x = step * 0.5f
            while (x < w) {
                var y = step * 0.5f
                while (y < h) {
                    drawCircle(color = dotColor, radius = 1.25.dp.toPx(), center = Offset(x, y))
                    y += step
                }
                x += step
            }
        }

        // Top-left violet orb
        val orb1Center = Offset(
            x = w * (0.20f + 0.16f * sin(t)),
            y = h * (0.14f + 0.08f * cos(t * 0.8f))
        )
        val orb1Radius = maxOf(w, h) * 0.52f * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentA.copy(alpha = (0.28f * alphaScale).coerceAtMost(0.45f)),
                    accentA.copy(alpha = (0.09f * alphaScale).coerceAtMost(0.18f)),
                    Color.Transparent
                ),
                center = orb1Center,
                radius = orb1Radius
            ),
            radius = orb1Radius,
            center = orb1Center
        )

        // Bottom-right cyan orb
        val orb2Center = Offset(
            x = w * (0.82f + 0.14f * cos(t * 0.9f)),
            y = h * (0.76f + 0.10f * sin(t * 1.1f))
        )
        val orb2Radius = maxOf(w, h) * 0.48f * (2f - pulse * 0.85f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentB.copy(alpha = (0.22f * alphaScale).coerceAtMost(0.36f)),
                    accentB.copy(alpha = (0.06f * alphaScale).coerceAtMost(0.14f)),
                    Color.Transparent
                ),
                center = orb2Center,
                radius = orb2Radius
            ),
            radius = orb2Radius,
            center = orb2Center
        )

        // Center orchid shimmer orb
        val orb3Center = Offset(
            x = w * (0.55f + 0.22f * sin(t * 0.6f + 1.8f)),
            y = h * (0.42f + 0.12f * cos(t * 0.7f + 0.9f))
        )
        val orb3Radius = maxOf(w, h) * 0.40f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentC.copy(alpha = (0.14f * alphaScale).coerceAtMost(0.24f)),
                    Color.Transparent
                ),
                center = orb3Center,
                radius = orb3Radius
            ),
            radius = orb3Radius,
            center = orb3Center
        )

        // Subtle deterministic grain layer to reduce banding on OLED displays
        if (w > 0f && h > 0f) {
            val grainColor = if (kuro.isDark) {
                Color.White.copy(alpha = 0.03f)
            } else {
                Color.Black.copy(alpha = 0.025f)
            }
            val grainRadius = 0.75.dp.toPx()
            val grainCount = 140
            for (i in 0 until grainCount) {
                val hx = ((i * 73856093) xor (i * 19349663)).ushr(1) % 1000
                val hy = ((i * 83492791) xor (i * 297121507)).ushr(1) % 1000
                drawCircle(
                    color = grainColor,
                    radius = grainRadius,
                    center = Offset(
                        x = w * (hx / 1000f),
                        y = h * (hy / 1000f)
                    )
                )
            }
        }
    }
}

/**
 * Floating luminous emblem with concentric rings and rotating neon gradient halo arcs.
 */
@Composable
fun VibePulseOrbIcon(
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    accent: Color? = null,
    secondaryAccent: Color? = null,
    icon: ImageVector? = null,
    glyphText: String? = null
) {
    val kuro = LocalKuroColors.current
    val c1 = accent ?: kuro.accent
    val c2 = secondaryAccent ?: kuro.infoAccent
    val c3 = kuro.accentSecondary
    val reducedMotion = rememberReducedMotion()

    val spin: Float
    val floatY: Float
    val ringScale: Float
    if (reducedMotion) {
        spin = 0f
        floatY = 0f
        ringScale = 1f
    } else {
        val infinite = rememberInfiniteTransition(label = "vibe_orb")
        val animatedSpin by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vibe_orb_spin"
        )
        val animatedFloatY by infinite.animateFloat(
            initialValue = -5f,
            targetValue = 5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "vibe_orb_float"
        )
        val animatedRingScale by infinite.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "vibe_orb_ring"
        )
        spin = animatedSpin
        floatY = animatedFloatY
        ringScale = animatedRingScale
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer { translationY = floatY.dp.toPx() }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Outer ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c1.copy(alpha = 0.36f), c2.copy(alpha = 0.14f), Color.Transparent),
                    center = center,
                    radius = (s * 0.56f) * ringScale
                ),
                radius = (s * 0.56f) * ringScale,
                center = center
            )

            // Static hairline orbital ring
            drawCircle(
                color = c1.copy(alpha = 0.28f),
                radius = s * 0.44f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Rotating glowing arc
            val arcInset = s * 0.06f
            val arcSize = Size(s - arcInset * 2f, s - arcInset * 2f)
            rotate(degrees = spin, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, c2, c1, c3, Color.Transparent)),
                    startAngle = 0f,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcSize.width / 2f, center.y - arcSize.height / 2f),
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Counter-rotating inner accent arc
            val innerInset = s * 0.15f
            val innerSize = Size(s - innerInset * 2f, s - innerInset * 2f)
            rotate(degrees = -spin * 1.35f, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, c3, c2, Color.Transparent)),
                    startAngle = 40f,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(center.x - innerSize.width / 2f, center.y - innerSize.height / 2f),
                    size = innerSize,
                    style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Core frosted jewel
        val coreSize = size * 0.62f
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(coreSize)
                .clip(RoundedCornerShape(coreSize * 0.30f))
                .background(
                    Brush.linearGradient(
                        listOf(
                            c1.copy(alpha = if (kuro.isDark) 0.32f else 0.22f),
                            kuro.bgSurface.copy(alpha = if (kuro.isDark) 0.88f else 0.94f),
                            c2.copy(alpha = if (kuro.isDark) 0.24f else 0.16f)
                        )
                    )
                )
                .border(
                    width = 1.25.dp,
                    brush = Brush.linearGradient(listOf(c1.copy(alpha = 0.85f), c2.copy(alpha = 0.65f))),
                    shape = RoundedCornerShape(coreSize * 0.30f)
                )
        ) {
            if (!glyphText.isNullOrBlank()) {
                Text(
                    text = glyphText,
                    fontSize = (coreSize.value * 0.48f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (kuro.isDark) Color.White else c1
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (kuro.isDark) Color.White else c1,
                    modifier = Modifier.size(coreSize * 0.48f)
                )
            }
        }
    }
}

/**
 * Compact glowing AI badge pill.
 */
@Composable
fun VibeGlowBadge(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.AutoAwesome,
    accent: Color? = null
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val c1 = accent ?: kuro.accent
    val c2 = kuro.infoAccent
    val infinite = rememberInfiniteTransition(label = "vibe_badge")
    val dotAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vibe_badge_dot"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = RoundedCornerShape(999.dp),
                        tintColor = c1.copy(alpha = 0.30f),
                        borderHighlight = Color.White,
                        borderLowlight = c2.copy(alpha = 0.55f),
                        cornerRadius = 999.dp,
                        accentGlow = c2,
                        isDark = kuro.isDark,
                        elevated = true
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(c1.copy(alpha = 0.20f), c2.copy(alpha = 0.14f))
                            )
                        )
                        .border(
                            width = 0.9.dp,
                            brush = Brush.horizontalGradient(
                                listOf(c1.copy(alpha = 0.72f), c2.copy(alpha = 0.55f))
                            ),
                            shape = RoundedCornerShape(999.dp)
                        )
                }
            )
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = c2.copy(alpha = dotAlpha),
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            fontFamily = KuroMonoFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            color = if (kuro.isDark) Color.White else c1,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Animated neon progress bar with subtle glowing sheen.
 */
@Composable
fun VibeShimmerProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    accent: Color? = null
) {
    val kuro = LocalKuroColors.current
    val c1 = accent ?: kuro.accent
    val c2 = kuro.infoAccent
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "vibe_progress"
    )
    val infinite = rememberInfiniteTransition(label = "vibe_prog_shimmer")
    val shimmerX by infinite.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vibe_prog_x"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(kuro.border.copy(alpha = 0.45f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                .height(height)
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(
                        0f to c1,
                        (shimmerX - 0.12f).coerceIn(0.01f, 0.98f) to c2,
                        1f to kuro.accentSecondary
                    )
                )
        )
    }
}

/**
 * Frosted luminous glass card with dual-light specular rim.
 */
@Composable
fun VibeGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accent: Color? = null,
    secondaryAccent: Color? = null,
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val c1 = accent ?: kuro.accent
    val c2 = secondaryAccent ?: kuro.infoAccent
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface.copy(alpha = if (kuro.isDark) 0.78f else 0.90f),
        shape = shape,
        shadowElevation = if (liquidGlassActive) 0.dp else if (kuro.isDark) 10.dp else 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = shape,
                        tintColor = kuro.bgSurface,
                        borderHighlight = Color.White,
                        borderLowlight = c2.copy(alpha = 0.35f),
                        cornerRadius = cornerRadius,
                        accentGlow = c1,
                        isDark = kuro.isDark,
                        elevated = true
                    )
                } else {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                kuro.glassHighlight,
                                kuro.borderSubtle.copy(alpha = 0.36f),
                                kuro.infoAccent.copy(alpha = 0.24f)
                            )
                        ),
                        shape = shape
                    )
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            c1.copy(alpha = if (kuro.isDark) 0.12f else 0.06f),
                            Color.Transparent,
                            c2.copy(alpha = if (kuro.isDark) 0.06f else 0.03f)
                        )
                    )
                )
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun VibeNeonDivider(modifier: Modifier = Modifier) {
    val kuro = LocalKuroColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, kuro.accent.copy(alpha = 0.55f), kuro.infoAccent.copy(alpha = 0.55f), Color.Transparent)
                )
            )
    )
}

@Composable
fun VibePageEntrance(
    delayMs: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(delayMs == 0) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(340, easing = FastOutSlowInEasing)) +
            slideInVertically(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { (it * 0.16f).toInt().coerceAtLeast(24) }
            ) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(320, easing = FastOutSlowInEasing)),
        modifier = modifier
    ) {
        content()
    }
}

private fun NavTab.vibeOrder(): Int = when (this) {
    NavTab.HOME -> 0
    NavTab.LIBRARY -> 1
    NavTab.SERIES -> 2
    NavTab.COLLECTIONS -> 3
    NavTab.HISTORY -> 4
    NavTab.PRIVATE -> 5
    NavTab.AI_GENERATOR -> 6
    NavTab.MULTIMEDIA -> 7
    NavTab.EDITOR -> 8
    NavTab.WEB -> 9
    NavTab.DOWNLOADS -> 10
    NavTab.SETTINGS -> 11
}

/**
 * Unmistakable directional slide + scale + fade page transition for Kuro Vibe.
 */
fun vibeNavTransitionSpec(initial: NavTab, target: NavTab): ContentTransform {
    val forward = target.vibeOrder() >= initial.vibeOrder()
    val enterSlide = slideInHorizontally(
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        initialOffsetX = { fullWidth -> if (forward) (fullWidth * 0.24f).toInt() else -(fullWidth * 0.24f).toInt() }
    )
    val exitSlide = slideOutHorizontally(
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        targetOffsetX = { fullWidth -> if (forward) -(fullWidth * 0.16f).toInt() else (fullWidth * 0.16f).toInt() }
    )
    val enter = enterSlide +
        fadeIn(tween(durationMillis = 320, easing = FastOutSlowInEasing)) +
        scaleIn(initialScale = 0.94f, animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing))
    val exit = exitSlide +
        fadeOut(tween(durationMillis = 210, easing = FastOutSlowInEasing)) +
        scaleOut(targetScale = 1.03f, animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
    return enter togetherWith exit
}
