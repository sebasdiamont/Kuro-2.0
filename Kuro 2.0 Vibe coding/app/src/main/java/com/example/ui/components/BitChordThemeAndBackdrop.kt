package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.music.KuroMusicTab
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val KuroMusicAccentRed = Color(0xFFFA2D48)

@Immutable
data class KuroMusicColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val accent: Color = KuroMusicAccentRed,
    val floatingPillBg: Color,
    val floatingPillBorder: Color,
    val selectedTabPillBg: Color
)

@Composable
fun rememberKuroMusicColors(isDark: Boolean): KuroMusicColors {
    val kuro = LocalKuroColors.current
    val auroraViolet = Color(0xFF8E7BFF)
    val auroraCyan = Color(0xFF67E8F9)
    return remember(kuro, isDark) {
        val harmonizedAccent = lerp(kuro.accent, auroraViolet, if (kuro.isDark) 0.55f else 0.40f)
        val harmonizedHighlight = lerp(auroraViolet, auroraCyan, if (kuro.isDark) 0.35f else 0.45f)
        KuroMusicColors(
            isDark = kuro.isDark,
            background = kuro.bgBase,
            surface = kuro.bgCard,
            surfaceVariant = kuro.bgElevated,
            onBackground = kuro.textPrimary,
            onSurfaceVariant = kuro.textSecondary,
       outline = lerp(kuro.border, auroraCyan, if (kuro.isDark) 0.14f else 0.10f),
            accent = harmonizedAccent,
            floatingPillBg = lerp(kuro.bgElevated, auroraViolet, if (kuro.isDark) 0.08f else 0.05f).copy(alpha = 0.94f),
            floatingPillBorder = lerp(kuro.border, harmonizedHighlight, if (kuro.isDark) 0.28f else 0.20f),
            selectedTabPillBg = lerp(harmonizedAccent, auroraCyan, 0.25f).copy(alpha = 0.22f)
        )
    }
}

@Immutable
data class KuroMusicDetailPalette(
    val washColor: Color,
    val deepTint: Color,
    val accentColor: Color
)

private object KuroMusicArtworkCache {
    val thumbBitmapCache = object : LruCache<String, Bitmap>(28) {}
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}

suspend fun loadSmallArtworkBitmap(coverPath: String?, thumbnailUrl: String?): Bitmap? =
    withContext(Dispatchers.IO) {
        val key = coverPath?.takeIf { it.isNotBlank() } ?: thumbnailUrl?.takeIf { it.isNotBlank() } ?: return@withContext null
        KuroMusicArtworkCache.thumbBitmapCache.get(key)?.let { return@withContext it }

        val rawBmp = runCatching {
            val bytes = when {
                !coverPath.isNullOrBlank() && File(coverPath).exists() -> File(coverPath).readBytes()
                !thumbnailUrl.isNullOrBlank() && thumbnailUrl.startsWith("http") -> {
                    val req = Request.Builder().url(thumbnailUrl).get().build()
                    KuroMusicArtworkCache.http.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.bytes() else null
                    }
                }
                else -> null
            } ?: return@runCatching null

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            var sample = 1
            while ((boundsOpts.outWidth / sample) > 128 && (boundsOpts.outHeight / sample) > 128) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }.getOrNull() ?: return@withContext null

        val scaled = Bitmap.createScaledBitmap(rawBmp, 64, 64, true)
        if (scaled !== rawBmp) rawBmp.recycle()
        KuroMusicArtworkCache.thumbBitmapCache.put(key, scaled)
        scaled
    }

private fun buildCoarseArtworkMesh(bitmap: Bitmap): Pair<ImageBitmap, List<Color>> {
    val grid = 6
    val w = bitmap.width
    val h = bitmap.height
    val cellColors = IntArray(grid * grid)
    val stepX = (w / grid).coerceAtLeast(1)
    val stepY = (h / grid).coerceAtLeast(1)

    for (gy in 0 until grid) {
        for (gx in 0 until grid) {
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0
            val startX = gx * stepX
            val endX = ((gx + 1) * stepX).coerceAtMost(w)
            val startY = gy * stepY
            val endY = ((gy + 1) * stepY).coerceAtMost(h)
            for (y in startY until endY step 2) {
                for (x in startX until endX step 2) {
                    val px = bitmap.getPixel(x, y)
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                    count++
                }
            }
            val safeCount = count.coerceAtLeast(1)
            val r = (rSum / safeCount).toInt()
            val g = (gSum / safeCount).toInt()
            val b = (bSum / safeCount).toInt()
            // Deepen slightly so player chrome and white lyric text maintain strong contrast
            val argb = (0xFF shl 24) or
                (((r * 86) / 100) shl 16) or
                (((g * 86) / 100) shl 8) or
                ((b * 86) / 100)
            cellColors[gy * grid + gx] = argb
        }
    }

    // Rotate/flip below seam row so the background evokes the cover without mirroring objects column-for-column
    val outBitmap = Bitmap.createBitmap(grid, grid, Bitmap.Config.ARGB_8888)
    for (y in 0 until grid) {
        for (x in 0 until grid) {
            val mappedColor = if (y == 0) {
                cellColors[x]
            } else {
                val srcX = (grid - 1) - y
                val srcY = x
                cellColors[srcY * grid + srcX]
            }
            outBitmap.setPixel(x, y, mappedColor)
        }
    }

    val swatches = listOf(
        Color(cellColors[0]),
        Color(cellColors[grid - 1]),
        Color(cellColors[grid * (grid / 2) + (grid / 2)]),
        Color(cellColors[grid * (grid - 1) + (grid - 1)])
    )
    return outBitmap.asImageBitmap() to swatches
}

@Composable
fun rememberKuroMusicArtworkMesh(
    coverPath: String?,
    thumbnailUrl: String?
): Pair<ImageBitmap?, List<Color>> {
    var result by remember { mutableStateOf<Pair<ImageBitmap?, List<Color>>>(null to emptyList()) }
    LaunchedEffect(coverPath, thumbnailUrl) {
        val bmp = loadSmallArtworkBitmap(coverPath, thumbnailUrl)
        result = if (bmp != null) {
            withContext(Dispatchers.Default) {
                buildCoarseArtworkMesh(bmp)
            }
        } else {
            null to emptyList()
        }
    }
    return result
}

@Composable
fun rememberKuroMusicDetailPalette(
    coverPath: String?,
    thumbnailUrl: String?,
    defaultBg: Color,
    fallbackAccent: Color = KuroMusicAccentRed
): KuroMusicDetailPalette {
    val (_, swatches) = rememberKuroMusicArtworkMesh(coverPath, thumbnailUrl)
    val rawWash = remember(swatches, defaultBg) {
        swatches.maxByOrNull { c ->
            val maxC = maxOf(c.red, c.green, c.blue)
            val minC = minOf(c.red, c.green, c.blue)
            (maxC - minC) + c.luminance() * 0.25f
        } ?: lerp(defaultBg, fallbackAccent, 0.22f)
    }
    val wash by animateColorAsState(
        targetValue = lerp(rawWash, Color.Black, 0.18f),
        animationSpec = tween(550),
        label = "detailWash"
    )
    return KuroMusicDetailPalette(
        washColor = wash,
        deepTint = lerp(wash, defaultBg, 0.65f),
        accentColor = fallbackAccent
    )
}

/**
 * Kuro Music signature Now Playing background:
 * Coarse bilinear-filtered artwork mesh (keeping true cover proportions) with gentle rotational drift
 * and a vertical contrast veil for crisp typography & lyrics readability.
 */
@Composable
fun KuroMusicMeshBackdrop(
    coverPath: String?,
    thumbnailUrl: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val (meshBitmap, swatches) = rememberKuroMusicArtworkMesh(coverPath, thumbnailUrl)
    val primaryGlow by animateColorAsState(
        targetValue = swatches.getOrNull(0) ?: Color(0xFF1F172A),
        animationSpec = tween(1400, easing = FastOutSlowInEasing),
        label = "meshGlow0"
    )
    val secondaryGlow by animateColorAsState(
        targetValue = swatches.getOrNull(2) ?: Color(0xFF111827),
        animationSpec = tween(1400, easing = FastOutSlowInEasing),
        label = "meshGlow1"
    )
    val infinite = rememberInfiniteTransition(label = "meshDrift")
    val driftPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isPlaying) 18_000 else 36_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "driftPhase"
    )

    Box(modifier = modifier.background(Color(0xFF070709))) {
        Crossfade(
            targetState = meshBitmap,
            animationSpec = tween(1200, easing = FastOutSlowInEasing),
            label = "meshCrossfade"
        ) { bmp ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (bmp != null) {
                    val overdraw = 0.22f
                    val dx = (cos(driftPhase) * size.width * 0.04f).roundToInt()
                    val dy = (sin(driftPhase) * size.height * 0.04f).roundToInt()
                    drawImage(
                        image = bmp,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bmp.width, bmp.height),
                        dstOffset = IntOffset(
                            (-size.width * overdraw * 0.5f).roundToInt() + dx,
                            (-size.height * overdraw * 0.5f).roundToInt() + dy
                        ),
                        dstSize = IntSize(
                            (size.width * (1f + overdraw)).roundToInt(),
                            (size.height * (1f + overdraw)).roundToInt()
                        ),
                        filterQuality = FilterQuality.High
                    )
                }
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow.copy(alpha = 0.36f), Color.Transparent),
                        center = Offset(
                            size.width * (0.28f + 0.14f * cos(driftPhase)),
                            size.height * (0.22f + 0.10f * sin(driftPhase))
                        ),
                        radius = size.maxDimension * 0.78f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryGlow.copy(alpha = 0.32f), Color.Transparent),
                        center = Offset(
                            size.width * (0.72f - 0.14f * sin(driftPhase)),
                            size.height * (0.74f - 0.10f * cos(driftPhase))
                        ),
                        radius = size.maxDimension * 0.85f
                    )
                )
            }
        }
        // Subtle scrim preserving cover hue while guaranteeing white text legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.22f),
                        0.45f to Color.Black.copy(alpha = 0.34f),
                        1f to Color.Black.copy(alpha = 0.62f)
                    )
                )
        )
    }
}

/**
 * Kuro Music / Apple Music squircle segmented control with spring-animated sliding pill.
 */
@Composable
fun KuroMusicPillSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    colors: KuroMusicColors,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val liquidGlassActive = LocalLiquidGlassActive.current
    val haptics = LocalHapticFeedback.current
    val trackColor = if (colors.isDark) {
        Color(0xFF767680).copy(alpha = 0.24f)
    } else {
        Color(0xFF767680).copy(alpha = 0.12f)
    }
    val pillColor = if (colors.isDark) Color(0xFF636366) else Color.White
    val textColor = if (colors.isDark) Color.White else Color.Black

    Row(
        modifier = modifier
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = RoundedCornerShape(999.dp),
                        tintColor = trackColor,
                        borderHighlight = Color.White,
                        borderLowlight = Color.White.copy(alpha = 0.24f),
                        cornerRadius = 999.dp,
                        accentGlow = colors.accent,
                        isDark = colors.isDark
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(trackColor)
                }
            )
            .horizontalScroll(rememberScrollState())
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) pillColor else Color.Transparent,
                animationSpec = tween(180),
                label = "segBg_$idx"
            )
            val segShape = RoundedCornerShape(if (liquidGlassActive) 999.dp else 8.dp)
            Box(
                modifier = Modifier
                    .then(
                        if (liquidGlassActive && selected) {
                            Modifier.liquidGlassSurface(
                                active = true,
                                shape = segShape,
                                tintColor = colors.accent.copy(alpha = 0.42f),
                                borderHighlight = Color.White,
                                borderLowlight = colors.accent.copy(alpha = 0.65f),
                                cornerRadius = 999.dp,
                                accentGlow = colors.accent,
                                isDark = colors.isDark,
                                elevated = true
                            )
                        } else {
                            Modifier
                                .clip(segShape)
                                .then(
                                    if (selected && !colors.isDark) {
                                        Modifier.shadow(1.5.dp, segShape, ambientColor = Color.Black.copy(alpha = 0.12f))
                                    } else Modifier
                                )
                                .background(bg)
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!selected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(idx)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) textColor else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Kuro Music floating pill bottom navigation bar with animated sliding selection indicator.
 */
@Composable
fun KuroMusicFloatingTabBar(
    selectedTab: KuroMusicTab,
    onSelectTab: (KuroMusicTab) -> Unit,
    colors: KuroMusicColors,
    modifier: Modifier = Modifier
) {
    val s = LocalKuroStrings.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val tabs = KuroMusicTab.entries
    val selectedIdx = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val density = LocalDensity.current
    val pillShape = RoundedCornerShape(if (liquidGlassActive) 28.dp else 22.dp)

    val tabBarContent: @Composable () -> Unit = {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp)
        ) {
            val totalWidthPx = with(density) { maxWidth.toPx() }
            val tabWidthPx = totalWidthPx / tabs.size.coerceAtLeast(1)
            val indicatorOffsetPx by animateFloatAsState(
                targetValue = selectedIdx * tabWidthPx,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                label = "tabPillOffset"
            )

            Box(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffsetPx.roundToInt(), 0) }
                    .width(with(density) { tabWidthPx.toDp() })
                    .height(48.dp)
                    .then(
                        if (liquidGlassActive) {
                            Modifier.liquidGlassSurface(
                                active = true,
                                shape = RoundedCornerShape(22.dp),
                                tintColor = colors.accent.copy(alpha = 0.28f),
                                borderHighlight = Color.White,
                                borderLowlight = colors.accent.copy(alpha = 0.55f),
                                cornerRadius = 22.dp,
                                accentGlow = colors.accent,
                                isDark = colors.isDark,
                                elevated = true
                            )
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.selectedTabPillBg)
                                .border(0.75.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        }
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val tint by animateColorAsState(
                        targetValue = if (isSelected) (if (liquidGlassActive && colors.isDark) Color.White else colors.accent) else colors.onSurfaceVariant,
                        animationSpec = tween(160),
                        label = "tabTint_${tab.name}"
                    )
                    val icon = when (tab) {
                        KuroMusicTab.HOME -> if (isSelected) Icons.Rounded.Home else Icons.Outlined.Home
                        KuroMusicTab.EXPLORE -> if (isSelected) Icons.Rounded.Explore else Icons.Outlined.Explore
                        KuroMusicTab.SEARCH -> if (isSelected) Icons.Rounded.Search else Icons.Outlined.Search
                        KuroMusicTab.LIBRARY -> if (isSelected) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic
                        KuroMusicTab.VIDEOS -> if (isSelected) Icons.Rounded.VideoLibrary else Icons.Outlined.VideoLibrary
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectTab(tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.localizedLabel(s),
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = tab.localizedLabel(s),
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (liquidGlassActive) {
        LiquidGlassBox(
            shape = pillShape,
            cornerRadius = 28.dp,
            tintColor = colors.floatingPillBg,
            borderHighlight = Color.White,
            borderLowlight = colors.accent.copy(alpha = 0.32f),
            blurRadius = 24.dp,
            refractionPx = 20f,
            dispersionPx = 2.8f,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .shadow(
                    elevation = if (colors.isDark) 18.dp else 10.dp,
                    shape = pillShape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = colors.accent.copy(alpha = 0.24f)
                )
        ) {
            tabBarContent()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .shadow(
                    elevation = if (colors.isDark) 18.dp else 10.dp,
                    shape = pillShape,
                    ambientColor = Color.Black.copy(alpha = 0.50f),
                    spotColor = colors.accent.copy(alpha = 0.22f)
                )
                .clip(pillShape)
                .background(colors.floatingPillBg)
                .border(
                    width = 0.85.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            colors.floatingPillBorder.copy(alpha = 0.9f),
                            colors.accent.copy(alpha = 0.32f),
                            colors.floatingPillBorder.copy(alpha = 0.9f)
                        )
                    ),
                    shape = pillShape
                )
        ) {
            tabBarContent()
        }
    }
}

/**
 * Kuro Music / Apple Music scrub bar: thin 3.5dp resting track swelling smoothly to 7dp on touch.
 */
@Composable
fun KuroMusicThinSlider(
    fraction: Float,
    onSeekCommitted: (Float) -> Unit,
    onScrubFraction: ((Float?) -> Unit)? = null,
    activeColor: Color = Color.White,
    trackColor: Color = Color.White.copy(alpha = 0.24f),
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    val displayFraction = if (isDragging) dragFraction else fraction.coerceIn(0f, 1f)
    val barHeight by animateDpAsState(
        targetValue = if (isDragging) 7.dp else 3.5.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "sliderThickness"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val next = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onSeekCommitted(next)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onScrubFraction?.invoke(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onScrubFraction?.invoke(dragFraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        onScrubFraction?.invoke(null)
                        onSeekCommitted(dragFraction)
                    },
                    onDragCancel = {
                        isDragging = false
                        onScrubFraction?.invoke(null)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius
            )
            val fillWidth = (size.width * displayFraction.coerceIn(0f, 1f))
            if (fillWidth > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset.Zero,
                    size = Size(fillWidth, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}
