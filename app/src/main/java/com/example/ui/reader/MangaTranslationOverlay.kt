package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.GEMINI_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.ReaderSettings
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.ChapterTranslationProgress
import com.example.data.reader.LanguageModelStatus
import com.example.data.reader.LocalProseDownloadState
import com.example.data.reader.LocalProseDownloadStatus
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseTranslationManager
import com.example.data.reader.MangaBubbleMergeMode
import com.example.data.reader.MangaCacheInventorySummary
import com.example.data.reader.MangaOverlayCollisionSolver
import com.example.data.reader.MangaTextRegionType
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.OverlayLayoutRect
import com.example.data.reader.PageTranslationResult
import com.example.data.reader.PageTranslationStatus
import com.example.data.reader.ProviderAvailabilityState
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.TranslatedTextBlockOverlay
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class RenderedBitmapBounds(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float
)

fun computeRenderedImageBounds(
    containerSize: IntSize,
    bitmapWidth: Int,
    bitmapHeight: Int,
    contentScale: ContentScale
): RenderedBitmapBounds? {
    if (containerSize.width <= 0 || containerSize.height <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) {
        return null
    }
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    val iw = bitmapWidth.toFloat()
    val ih = bitmapHeight.toFloat()

    val scale = when (contentScale) {
        ContentScale.FillWidth -> cw / iw
        ContentScale.FillHeight -> ch / ih
        ContentScale.Fit -> min(cw / iw, ch / ih)
        ContentScale.Inside -> if (iw <= cw && ih <= ch) 1f else min(cw / iw, ch / ih)
        ContentScale.Crop -> max(cw / iw, ch / ih)
        else -> min(cw / iw, ch / ih)
    }

    val drawnW = iw * scale
    val drawnH = ih * scale
    val left = (cw - drawnW) / 2f
    val top = (ch - drawnH) / 2f
    return RenderedBitmapBounds(
        leftPx = left,
        topPx = top,
        widthPx = drawnW,
        heightPx = drawnH
    )
}

private data class ResolvedOverlayRenderItem(
    val block: TranslatedTextBlockOverlay,
    val cleanRect: OverlayLayoutRect,
    val textRect: OverlayLayoutRect,
    val baseBg: Color,
    val baseFg: Color,
    val borderCol: Color,
    val fontSizeSp: Float,
    val lineHeightMult: Float,
    val padXPx: Float,
    val padYPx: Float
)

private data class DraftOverlayLayoutItem(
    val block: TranslatedTextBlockOverlay,
    val cleanRect: OverlayLayoutRect,
    val desiredRect: OverlayLayoutRect,
    val blockFontWeight: FontWeight,
    val baseBg: Color,
    val baseFg: Color,
    val borderCol: Color
)

private data class GoogleLensPatchData(
    val patchRect: OverlayLayoutRect,
    val imageBitmap: ImageBitmap,
    val detectedIsDark: Boolean
)

@Composable
fun MangaPageTranslationOverlay(
    pageResult: PageTranslationResult?,
    containerSize: IntSize,
    bitmapWidth: Int,
    bitmapHeight: Int,
    contentScale: ContentScale,
    sourceBitmap: Bitmap? = null,
    fontScale: Float = 1.0f,
    colorMode: String = "auto",
    presentation: String = "solid_box",
    fontFamilyKey: String = "default",
    fontWeightKey: String = "default",
    textAlignKey: String = "center",
    lineHeightMult: Float = 1.25f,
    autoFit: Boolean = true,
    fixedFontSp: Float = 12f,
    customTextColorHex: String = "",
    customBgColorHex: String = "",
    bgOpacity: Float = -1f,
    innerPaddingDp: Float = 3.0f,
    verticalPosKey: String = "center",
    onRetryPage: () -> Unit,
    onSkipPage: (() -> Unit)? = null,
    onEditBlock: ((TranslatedTextBlockOverlay) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val bounds = remember(containerSize, bitmapWidth, bitmapHeight, contentScale) {
        computeRenderedImageBounds(containerSize, bitmapWidth, bitmapHeight, contentScale)
    } ?: return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val clampedFontScale = fontScale.coerceIn(0.75f, 1.45f)
    val clampedLineHeightMult = lineHeightMult.coerceIn(1.00f, 1.60f)
    val clampedInnerPaddingDp = innerPaddingDp.coerceIn(0f, 10f)
    val resolvedFontFamily = remember(fontFamilyKey) {
        when (fontFamilyKey) {
            "sans" -> FontFamily.SansSerif
            "serif" -> FontFamily.Serif
            "mono" -> FontFamily.Monospace
            else -> FontFamily.Default
        }
    }
    val resolvedTextAlign = remember(textAlignKey) {
        when (textAlignKey) {
            "left" -> TextAlign.Left
            "right" -> TextAlign.Right
            else -> TextAlign.Center
        }
    }
    val boxContentAlignment = remember(verticalPosKey, textAlignKey) {
        when (verticalPosKey) {
            "top" -> when (textAlignKey) {
                "left" -> Alignment.TopStart
                "right" -> Alignment.TopEnd
                else -> Alignment.TopCenter
            }
            "bottom" -> when (textAlignKey) {
                "left" -> Alignment.BottomStart
                "right" -> Alignment.BottomEnd
                else -> Alignment.BottomCenter
            }
            else -> when (textAlignKey) {
                "left" -> Alignment.CenterStart
                "right" -> Alignment.CenterEnd
                else -> Alignment.Center
            }
        }
    }
    val parsedCustomBg = remember(customBgColorHex) { parseSafeHexColor(customBgColorHex) }
    val parsedCustomFg = remember(customTextColorHex) { parseSafeHexColor(customTextColorHex) }

    val basePadXPx = with(density) { clampedInnerPaddingDp.dp.toPx() }
    val basePadYDp = if (abs(clampedInnerPaddingDp - 3.0f) < 0.05f) {
        2.0f
    } else {
        (clampedInnerPaddingDp * 0.67f).coerceIn(0f, 10f)
    }
    val basePadYPx = with(density) { basePadYDp.dp.toPx() }

    val renderItems = remember(
        pageResult,
        bounds,
        colorMode,
        clampedFontScale,
        clampedLineHeightMult,
        basePadXPx,
        basePadYPx,
        resolvedFontFamily,
        fontWeightKey,
        resolvedTextAlign,
        autoFit,
        fixedFontSp,
        parsedCustomBg,
        parsedCustomFg,
        density
    ) {
        val blocks = pageResult?.blocks.orEmpty()
        if (blocks.isEmpty()) {
            emptyList()
        } else {
            val boundsRight = bounds.leftPx + bounds.widthPx
            val boundsBottom = bounds.topPx + bounds.heightPx
            val minGapPx = with(density) { 3.dp.toPx() }.coerceIn(2f, 8f)

            // 1. Anchor each box strictly centered on cleanRect (the exact original text bounds)
            val drafts = blocks.map { block ->
                val blockFontWeight = when (fontWeightKey) {
                    "normal" -> FontWeight.Normal
                    "medium" -> FontWeight.Medium
                    "semibold" -> FontWeight.SemiBold
                    "bold" -> FontWeight.Bold
                    else -> if (block.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.SemiBold
                    }
                }

                val cleanL = (bounds.leftPx + block.cleanLeft * bounds.widthPx)
                    .coerceIn(bounds.leftPx, (boundsRight - 8f).coerceAtLeast(bounds.leftPx))
                val cleanT = (bounds.topPx + block.cleanTop * bounds.heightPx)
                    .coerceIn(bounds.topPx, (boundsBottom - 8f).coerceAtLeast(bounds.topPx))
                val cleanR = (bounds.leftPx + block.cleanRight * bounds.widthPx)
                    .coerceIn(cleanL + 8f, boundsRight)
                val cleanB = (bounds.topPx + block.cleanBottom * bounds.heightPx)
                    .coerceIn(cleanT + 8f, boundsBottom)
                val cleanRect = OverlayLayoutRect(cleanL, cleanT, cleanR, cleanB)

                val safeL = (bounds.leftPx + block.normLeft * bounds.widthPx)
                    .coerceIn(bounds.leftPx, (boundsRight - 8f).coerceAtLeast(bounds.leftPx))
                val safeT = (bounds.topPx + block.normTop * bounds.heightPx)
                    .coerceIn(bounds.topPx, (boundsBottom - 8f).coerceAtLeast(bounds.topPx))
                val safeR = (bounds.leftPx + block.normRight * bounds.widthPx)
                    .coerceIn(safeL + 8f, boundsRight)
                val safeB = (bounds.topPx + block.normBottom * bounds.heightPx)
                    .coerceIn(safeT + 8f, boundsBottom)
                val safeW = (safeR - safeL).coerceAtLeast(8f)
                val safeH = (safeB - safeT).coerceAtLeast(8f)

                val centerX = cleanRect.centerX
                val centerY = cleanRect.centerY
                val origW = cleanRect.width.coerceAtLeast(12f)
                val origH = cleanRect.height.coerceAtLeast(12f)

                val isVerticalColumn = block.isVerticalRegion && origW < origH * 0.78f
                val targetW: Float
                val targetH: Float
                if (isVerticalColumn) {
                    // Vertical CJK column -> expand horizontally symmetrically around original text center
                    // within the bubble interior so Latin words read cleanly without shifting position.
                    val words = block.translatedText.split(Regex("[\\s\\n\\r]+")).filter { it.isNotBlank() }
                    val minWordSp = if (autoFit) {
                        (5.5f * clampedFontScale).coerceAtLeast(2.8f)
                    } else {
                        (fixedFontSp.coerceIn(7f, 24f) * clampedFontScale).coerceIn(6f, 28f)
                    }
                    val maxSingleWordWidth = words.maxOfOrNull { word ->
                        runCatching {
                            textMeasurer.measure(
                                text = word,
                                style = TextStyle(
                                    fontSize = minWordSp.sp,
                                    fontFamily = resolvedFontFamily,
                                    fontWeight = blockFontWeight,
                                    hyphens = Hyphens.None
                                )
                            ).size.width
                        }.getOrDefault(0)
                    } ?: 0
                    val maxAllowedW = max(origW, min(max(origH * 0.75f, safeW), bounds.widthPx * 0.40f))
                    val desiredFromWord = (maxSingleWordWidth + basePadXPx * 2f + 6f).coerceAtLeast(origW)
                    targetW = max(origW, min(maxAllowedW, max(origH * 0.58f, desiredFromWord)))
                        .coerceAtMost((bounds.widthPx - 4f).coerceAtLeast(14f))
                    targetH = max(origH, safeH.coerceAtMost(origH * 1.12f))
                        .coerceAtMost((bounds.heightPx - 4f).coerceAtLeast(12f))
                } else {
                    // Horizontal text -> anchor strictly over the exact original text rect (no drifting!)
                    val baseTargetW = origW.coerceAtMost((bounds.widthPx - 4f).coerceAtLeast(14f))
                    val baseTargetH = origH.coerceAtMost((bounds.heightPx - 4f).coerceAtLeast(12f))
                    val estPadX = min(basePadXPx, baseTargetW * 0.14f)
                    val estPadY = min(basePadYPx, baseTargetH * 0.14f)
                    val estInnerW = (baseTargetW - estPadX * 2f - 2f).toInt().coerceAtLeast(8)
                    val estInnerH = (baseTargetH - estPadY * 2f - 2f).toInt().coerceAtLeast(8)
                    val needsSafeRoom = if (autoFit && (safeW > baseTargetW * 1.05f || safeH > baseTargetH * 1.05f)) {
                        val checkStyle = TextStyle(
                            fontSize = 5.5f.sp,
                            lineHeight = (5.5f * min(clampedLineHeightMult, 1.08f)).sp,
                            fontFamily = resolvedFontFamily,
                            fontWeight = blockFontWeight,
                            textAlign = resolvedTextAlign,
                            lineBreak = LineBreak.Paragraph,
                            hyphens = Hyphens.None
                        )
                        val probe = runCatching {
                            textMeasurer.measure(
                                text = block.translatedText,
                                style = checkStyle,
                                softWrap = true,
                                constraints = Constraints(maxWidth = estInnerW)
                            )
                        }.getOrNull()
                        probe != null && (probe.size.height > estInnerH || probe.size.width > estInnerW)
                    } else {
                        false
                    }
                    if (needsSafeRoom) {
                        targetW = max(baseTargetW, min(safeW, baseTargetW * 1.35f))
                            .coerceAtMost((bounds.widthPx - 4f).coerceAtLeast(14f))
                        targetH = max(baseTargetH, min(safeH, baseTargetH * 1.40f))
                            .coerceAtMost((bounds.heightPx - 4f).coerceAtLeast(12f))
                    } else {
                        targetW = baseTargetW
                        targetH = baseTargetH
                    }
                }

                val desL = (centerX - targetW * 0.5f).coerceIn(bounds.leftPx, (boundsRight - targetW).coerceAtLeast(bounds.leftPx))
                val desT = (centerY - targetH * 0.5f).coerceIn(bounds.topPx, (boundsBottom - targetH).coerceAtLeast(bounds.topPx))
                val desiredRect = OverlayLayoutRect(desL, desT, desL + targetW, desT + targetH)

                val (baseBg, baseFg, borderCol) = when (colorMode) {
                    "light_box" -> Triple(Color.White, Color(0xFF111116), Color(0x33000000))
                    "dark_box" -> Triple(Color(0xFF13131A), Color(0xFFF8FAFC), Color(0x44FFFFFF))
                    "violet_accent" -> Triple(Color(0xFF1F1633), Color(0xFFF3EEFF), kuro.accent.copy(alpha = 0.7f))
                    "custom" -> {
                        val cBg = parsedCustomBg ?: if (block.isDarkBackground) Color(0xFF131318) else Color.White
                        val bgLum = 0.299 * cBg.red + 0.587 * cBg.green + 0.114 * cBg.blue
                        val cFg = parsedCustomFg ?: if (bgLum < 0.5) Color(0xFFF8FAFC) else Color(0xFF111116)
                        val cBd = if (bgLum < 0.5) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.16f)
                        Triple(cBg, cFg, cBd)
                    }
                    else -> {
                        val parsedHex = parseSafeHexColor(block.backgroundColorHex)
                        val bg = parsedHex ?: if (block.isDarkBackground) Color(0xFF131318) else Color.White
                        val isActuallyDark = block.isDarkBackground || (parsedHex != null && (0.299 * parsedHex.red + 0.587 * parsedHex.green + 0.114 * parsedHex.blue) < 0.5)
                        val fg = if (isActuallyDark) Color(0xFFF8FAFC) else Color(0xFF111116)
                        val bd = if (isActuallyDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
                        Triple(bg, fg, bd)
                    }
                }

                DraftOverlayLayoutItem(
                    block = block,
                    cleanRect = cleanRect,
                    desiredRect = desiredRect,
                    blockFontWeight = blockFontWeight,
                    baseBg = baseBg,
                    baseFg = baseFg,
                    borderCol = borderCol
                )
            }

            // 2. Eliminate any overlaps between translated boxes BEFORE measuring final text fit
            val resolvedRects = MangaOverlayCollisionSolver.resolveCollisions(
                desiredRects = drafts.map { it.desiredRect },
                containerLeft = bounds.leftPx,
                containerTop = bounds.topPx,
                containerRight = boundsRight,
                containerBottom = boundsBottom,
                minGapPx = minGapPx,
                minBoxW = 14f,
                minBoxH = 12f
            )

            // 3. Fit text strictly inside each final non-overlapping box
            drafts.mapIndexed { idx, draft ->
                val textRect = resolvedRects.getOrElse(idx) { draft.desiredRect }
                val itemPadX = min(basePadXPx, textRect.width * 0.14f)
                val itemPadY = min(basePadYPx, textRect.height * 0.14f)
                val innerW = (textRect.width - itemPadX * 2f - 2f).toInt().coerceAtLeast(8)
                val innerH = (textRect.height - itemPadY * 2f - 2f).toInt().coerceAtLeast(8)

                val fitResult = if (autoFit) {
                    computeFittedTextLayout(
                        textMeasurer = textMeasurer,
                        text = draft.block.translatedText,
                        maxWidthPx = innerW,
                        maxHeightPx = innerH,
                        fontScale = clampedFontScale,
                        fontFamily = resolvedFontFamily,
                        fontWeight = draft.blockFontWeight,
                        textAlign = resolvedTextAlign,
                        lineHeightMult = clampedLineHeightMult
                    )
                } else {
                    val manualSp = (fixedFontSp.coerceIn(7f, 24f) * clampedFontScale).coerceIn(6f, 28f)
                    val measured = runCatching {
                        textMeasurer.measure(
                            text = draft.block.translatedText,
                            style = TextStyle(
                                fontSize = manualSp.sp,
                                lineHeight = (manualSp * clampedLineHeightMult).sp,
                                fontFamily = resolvedFontFamily,
                                fontWeight = draft.blockFontWeight,
                                textAlign = resolvedTextAlign,
                                lineBreak = LineBreak.Paragraph,
                                hyphens = Hyphens.None
                            ),
                            softWrap = true,
                            constraints = Constraints(maxWidth = innerW)
                        )
                    }.getOrNull()
                    FittedTextResult(
                        fontSizeSp = manualSp,
                        measuredHeightPx = measured?.size?.height?.toFloat() ?: innerH.toFloat(),
                        effectiveLineHeightMult = clampedLineHeightMult
                    )
                }

                ResolvedOverlayRenderItem(
                    block = draft.block,
                    cleanRect = draft.cleanRect,
                    textRect = textRect,
                    baseBg = draft.baseBg,
                    baseFg = draft.baseFg,
                    borderCol = draft.borderCol,
                    fontSizeSp = fitResult.fontSizeSp,
                    lineHeightMult = fitResult.effectiveLineHeightMult,
                    padXPx = itemPadX,
                    padYPx = itemPadY
                )
            }
        }
    }

    val isSolidBox = presentation == "solid_box" || presentation == "outline"
    val isExperimental = presentation == "experimental"
    val effectiveBgAlpha = if (bgOpacity in 0f..1f) {
        bgOpacity
    } else {
        1.0f
    }

    val googleLensPatches = remember(
        renderItems,
        sourceBitmap,
        bounds,
        isSolidBox,
        isExperimental,
        colorMode,
        effectiveBgAlpha,
        density
    ) {
        if (isSolidBox || renderItems.isEmpty()) {
            emptyMap()
        } else {
            val minFeather = with(density) { (if (isExperimental) 6.dp else 4.dp).toPx() }
            val maxFeather = with(density) { (if (isExperimental) 16.dp else 12.dp).toPx() }
            val featherRatio = if (isExperimental) 0.32f else 0.24f
            val boundsRight = bounds.leftPx + bounds.widthPx
            val boundsBottom = bounds.topPx + bounds.heightPx

            buildMap {
                renderItems.forEach { item ->
                    val coreL = min(item.cleanRect.left, item.textRect.left)
                    val coreT = min(item.cleanRect.top, item.textRect.top)
                    val coreR = max(item.cleanRect.right, item.textRect.right)
                    val coreB = max(item.cleanRect.bottom, item.textRect.bottom)
                    val coreRect = OverlayLayoutRect(coreL, coreT, coreR, coreB)
                    val featherPx = (min(coreRect.width, coreRect.height) * featherRatio)
                        .coerceIn(minFeather, maxFeather)
                    val patchRect = OverlayLayoutRect(
                        left = (coreL - featherPx).coerceAtLeast(bounds.leftPx),
                        top = (coreT - featherPx).coerceAtLeast(bounds.topPx),
                        right = (coreR + featherPx).coerceAtMost(boundsRight),
                        bottom = (coreB + featherPx).coerceAtMost(boundsBottom)
                    )
                    val patch = if (isExperimental) {
                        buildExperimentalSeamlessPatchData(
                            sourceBitmap = sourceBitmap,
                            bounds = bounds,
                            patchRect = patchRect,
                            coreRect = coreRect,
                            isDarkHint = item.block.isDarkBackground,
                            overrideBgColor = if (colorMode == "auto") null else item.baseBg,
                            fallbackBgColor = item.baseBg,
                            effectiveAlpha = effectiveBgAlpha
                        )
                    } else {
                        buildGoogleLensPatchData(
                            sourceBitmap = sourceBitmap,
                            bounds = bounds,
                            patchRect = patchRect,
                            coreRect = coreRect,
                            isDarkHint = item.block.isDarkBackground,
                            overrideBgColor = if (colorMode == "auto") null else item.baseBg,
                            fallbackBgColor = item.baseBg,
                            effectiveAlpha = effectiveBgAlpha
                        )
                    }
                    if (patch != null) {
                        put(item.block.id, patch)
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        if (renderItems.isNotEmpty()) {
            // LAYER 1: Erase/blend original text cleanly FIRST so NO background patch ever covers rendered text
            renderItems.forEach { item ->
                val shapeCorner = if (item.block.regionType == MangaTextRegionType.NARRATION_BOX) 4.dp else 10.dp
                val effectiveRotationDeg = if (item.block.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA) {
                    item.block.rotationDeg
                } else {
                    0f
                }

                if (isSolidBox) {
                    val cleanBg = item.baseBg.copy(alpha = effectiveBgAlpha)
                    val cleanExceedsTextBox =
                        item.cleanRect.left < item.textRect.left - 1.5f ||
                            item.cleanRect.top < item.textRect.top - 1.5f ||
                            item.cleanRect.right > item.textRect.right + 1.5f ||
                            item.cleanRect.bottom > item.textRect.bottom + 1.5f

                    if (cleanExceedsTextBox) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(item.cleanRect.left.roundToInt(), item.cleanRect.top.roundToInt()) }
                                .size(
                                    width = with(density) { item.cleanRect.width.toDp() },
                                    height = with(density) { item.cleanRect.height.toDp() }
                                )
                                .graphicsLayer { rotationZ = effectiveRotationDeg }
                                .clip(RoundedCornerShape(shapeCorner))
                                .background(cleanBg)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(item.textRect.left.roundToInt(), item.textRect.top.roundToInt()) }
                            .size(
                                width = with(density) { item.textRect.width.toDp() },
                                height = with(density) { item.textRect.height.toDp() }
                            )
                            .graphicsLayer { rotationZ = effectiveRotationDeg }
                            .clip(RoundedCornerShape(shapeCorner))
                            .background(cleanBg)
                    )
                } else {
                    val patch = googleLensPatches[item.block.id]
                    if (patch != null) {
                        Image(
                            bitmap = patch.imageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .offset { IntOffset(patch.patchRect.left.roundToInt(), patch.patchRect.top.roundToInt()) }
                                .size(
                                    width = with(density) { patch.patchRect.width.toDp() },
                                    height = with(density) { patch.patchRect.height.toDp() }
                                )
                        )
                    } else {
                        val blendAlpha = effectiveBgAlpha.coerceIn(0.2f, 1f)
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(item.textRect.left.roundToInt(), item.textRect.top.roundToInt()) }
                                .size(
                                    width = with(density) { item.textRect.width.toDp() },
                                    height = with(density) { item.textRect.height.toDp() }
                                )
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            item.baseBg.copy(alpha = blendAlpha),
                                            item.baseBg.copy(alpha = blendAlpha * 0.90f),
                                            item.baseBg.copy(alpha = blendAlpha * 0.35f),
                                            item.baseBg.copy(alpha = 0f)
                                        )
                                    )
                                )
                        )
                    }
                }
            }

            // LAYER 2: Render crisp, non-overlapping, auto-fitted translated text strictly ON TOP
            renderItems.forEach { item ->
                val shapeCorner = if (item.block.regionType == MangaTextRegionType.NARRATION_BOX) 4.dp else 8.dp
                val borderWidth = if (presentation == "outline") 1.1.dp else 0.dp
                val blockWeight = when (fontWeightKey) {
                    "normal" -> FontWeight.Normal
                    "medium" -> FontWeight.Medium
                    "semibold" -> FontWeight.SemiBold
                    "bold" -> FontWeight.Bold
                    else -> if (item.block.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.SemiBold
                    }
                }
                val patch = googleLensPatches[item.block.id]
                val effectiveFg = if (!isSolidBox && colorMode == "auto" && patch != null) {
                    if (patch.detectedIsDark) Color(0xFFF8FAFC) else Color(0xFF111116)
                } else {
                    item.baseFg
                }
                val textShadow = if (!isSolidBox) {
                    val haloBase = if (colorMode == "auto" && patch != null) {
                        if (patch.detectedIsDark) Color(0xFF101016) else Color.White
                    } else {
                        item.baseBg
                    }
                    Shadow(
                        color = haloBase.copy(alpha = if (isExperimental) 0.85f else 0.72f),
                        offset = Offset.Zero,
                        blurRadius = if (isExperimental) 5.5f else 4f
                    )
                } else null

                val effectiveRotationDeg = if (item.block.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA) {
                    item.block.rotationDeg
                } else {
                    0f
                }

                Box(
                    contentAlignment = boxContentAlignment,
                    modifier = Modifier
                        .offset { IntOffset(item.textRect.left.roundToInt(), item.textRect.top.roundToInt()) }
                        .size(
                            width = with(density) { item.textRect.width.toDp() },
                            height = with(density) { item.textRect.height.toDp() }
                        )
                        .graphicsLayer { rotationZ = effectiveRotationDeg }
                        .then(
                            if (borderWidth > 0.dp) {
                                Modifier
                                    .clip(RoundedCornerShape(shapeCorner))
                                    .border(borderWidth, item.borderCol, RoundedCornerShape(shapeCorner))
                            } else {
                                Modifier
                            }
                        )
                        .then(
                            if (onEditBlock != null) {
                                Modifier.clickable { onEditBlock(item.block) }
                            } else {
                                Modifier
                            }
                        )
                        .padding(
                            horizontal = with(density) { item.padXPx.toDp() },
                            vertical = with(density) { item.padYPx.toDp() }
                        )
                ) {
                    Text(
                        text = item.block.translatedText,
                        color = effectiveFg,
                        fontSize = item.fontSizeSp.sp,
                        lineHeight = (item.fontSizeSp * item.lineHeightMult).sp,
                        fontFamily = resolvedFontFamily,
                        fontWeight = blockWeight,
                        textAlign = resolvedTextAlign,
                        overflow = TextOverflow.Visible,
                        softWrap = true,
                        style = TextStyle(
                            lineBreak = LineBreak.Paragraph,
                            hyphens = Hyphens.None,
                            shadow = textShadow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (item.block.isManuallyEdited) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(kuro.accent)
                        )
                    }
                }
            }
        }

        if (pageResult?.status == PageTranslationStatus.ERROR) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.85f))
                    .border(1.dp, kuro.danger.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.clickable(onClick = onRetryPage)
                ) {
                    Icon(Icons.Default.Refresh, "Reintentar", tint = kuro.danger, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Reintentar",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (onSkipPage != null) {
                    Text(
                        text = "· Omitir",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.clickable(onClick = onSkipPage)
                    )
                }
            }
        }
    }
}

private fun buildGoogleLensPatchData(
    sourceBitmap: Bitmap?,
    bounds: RenderedBitmapBounds,
    patchRect: OverlayLayoutRect,
    coreRect: OverlayLayoutRect,
    isDarkHint: Boolean,
    overrideBgColor: Color?,
    fallbackBgColor: Color,
    effectiveAlpha: Float
): GoogleLensPatchData? {
    val pw = (patchRect.width * 0.5f).roundToInt().coerceIn(20, 88)
    val ph = (patchRect.height * 0.5f).roundToInt().coerceIn(16, 72)
    if (pw < 8 || ph < 8 || bounds.widthPx <= 1f || bounds.heightPx <= 1f) return null

    val coreLeftF = (((coreRect.left - patchRect.left) / patchRect.width) * (pw - 1)).coerceIn(0f, (pw - 2).toFloat())
    val coreTopF = (((coreRect.top - patchRect.top) / patchRect.height) * (ph - 1)).coerceIn(0f, (ph - 2).toFloat())
    val coreRightF = (((coreRect.right - patchRect.left) / patchRect.width) * (pw - 1)).coerceIn(coreLeftF + 1f, (pw - 1).toFloat())
    val coreBottomF = (((coreRect.bottom - patchRect.top) / patchRect.height) * (ph - 1)).coerceIn(coreTopF + 1f, (ph - 1).toFloat())

    val rgbPixels = IntArray(pw * ph)
    val canSampleSource = sourceBitmap != null &&
        !sourceBitmap.isRecycled &&
        sourceBitmap.width > 2 &&
        sourceBitmap.height > 2 &&
        !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && sourceBitmap.config == Bitmap.Config.HARDWARE)

    var centerLuminanceSum = 0.0
    var centerCount = 0

    if (overrideBgColor == null && canSampleSource && sourceBitmap != null) {
        val rawPixels = IntArray(pw * ph)
        var work: Bitmap? = null
        val sampledOk = try {
            if (sourceBitmap.isRecycled) false else {
                work = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
                val scaleX = sourceBitmap.width / bounds.widthPx
                val scaleY = sourceBitmap.height / bounds.heightPx
                val srcL = ((patchRect.left - bounds.leftPx) * scaleX).roundToInt().coerceIn(0, sourceBitmap.width - 2)
                val srcT = ((patchRect.top - bounds.topPx) * scaleY).roundToInt().coerceIn(0, sourceBitmap.height - 2)
                val srcR = ((patchRect.right - bounds.leftPx) * scaleX).roundToInt().coerceIn(srcL + 2, sourceBitmap.width)
                val srcB = ((patchRect.bottom - bounds.topPx) * scaleY).roundToInt().coerceIn(srcT + 2, sourceBitmap.height)

                val canvas = AndroidCanvas(work)
                val paint = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    sourceBitmap,
                    AndroidRect(srcL, srcT, srcR, srcB),
                    AndroidRect(0, 0, pw, ph),
                    paint
                )
                work.getPixels(rawPixels, 0, pw, 0, 0, pw, ph)
                true
            }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { if (work != null && !work.isRecycled) work.recycle() }
        }
        if (!sampledOk) return null

        val hasTopMargin = coreRect.top - patchRect.top >= 1.5f
        val hasBottomMargin = patchRect.bottom - coreRect.bottom >= 1.5f
        val hasLeftMargin = coreRect.left - patchRect.left >= 1.5f
        val hasRightMargin = patchRect.right - coreRect.right >= 1.5f
        val useAllMargins = !hasTopMargin && !hasBottomMargin && !hasLeftMargin && !hasRightMargin

        val topStripEnd = coreTopF.roundToInt().coerceIn(1, max(1, ph / 3))
        val bottomStripStart = coreBottomF.roundToInt().coerceIn(min(ph - 2, (ph * 2) / 3), ph - 1)
        val leftStripEnd = coreLeftF.roundToInt().coerceIn(1, max(1, pw / 3))
        val rightStripStart = coreRightF.roundToInt().coerceIn(min(pw - 2, (pw * 2) / 3), pw - 1)

        val topEdgeColors = IntArray(pw) { x ->
            sampleCleanEdgeColor(rawPixels, pw, ph, x, x, 0, topStripEnd, isDarkHint)
        }
        val bottomEdgeColors = IntArray(pw) { x ->
            sampleCleanEdgeColor(rawPixels, pw, ph, x, x, bottomStripStart, ph - 1, isDarkHint)
        }
        val leftEdgeColors = IntArray(ph) { y ->
            sampleCleanEdgeColor(rawPixels, pw, ph, 0, leftStripEnd, y, y, isDarkHint)
        }
        val rightEdgeColors = IntArray(ph) { y ->
            sampleCleanEdgeColor(rawPixels, pw, ph, rightStripStart, pw - 1, y, y, isDarkHint)
        }

        val reconstructed = IntArray(pw * ph)
        for (y in 0 until ph) {
            val dyT = (y + 1).toFloat()
            val dyB = (ph - y).toFloat()
            val lCol = leftEdgeColors[y]
            val rCol = rightEdgeColors[y]
            for (x in 0 until pw) {
                val dxL = (x + 1).toFloat()
                val dxR = (pw - x).toFloat()
                val tCol = topEdgeColors[x]
                val bCol = bottomEdgeColors[x]

                var wSum = 0f
                var rAcc = 0f
                var gAcc = 0f
                var bAcc = 0f

                if (hasTopMargin || useAllMargins) {
                    val w = 1f / (dyT * dyT)
                    wSum += w
                    rAcc += ((tCol ushr 16) and 0xFF) * w
                    gAcc += ((tCol ushr 8) and 0xFF) * w
                    bAcc += (tCol and 0xFF) * w
                }
                if (hasBottomMargin || useAllMargins) {
                    val w = 1f / (dyB * dyB)
                    wSum += w
                    rAcc += ((bCol ushr 16) and 0xFF) * w
                    gAcc += ((bCol ushr 8) and 0xFF) * w
                    bAcc += (bCol and 0xFF) * w
                }
                if (hasLeftMargin || useAllMargins) {
                    val w = 1f / (dxL * dxL)
                    wSum += w
                    rAcc += ((lCol ushr 16) and 0xFF) * w
                    gAcc += ((lCol ushr 8) and 0xFF) * w
                    bAcc += (lCol and 0xFF) * w
                }
                if (hasRightMargin || useAllMargins) {
                    val w = 1f / (dxR * dxR)
                    wSum += w
                    rAcc += ((rCol ushr 16) and 0xFF) * w
                    gAcc += ((rCol ushr 8) and 0xFF) * w
                    bAcc += (rCol and 0xFF) * w
                }

                val invW = if (wSum > 1e-6f) 1f / wSum else 1f
                val r = (rAcc * invW).roundToInt().coerceIn(0, 255)
                val g = (gAcc * invW).roundToInt().coerceIn(0, 255)
                val b = (bAcc * invW).roundToInt().coerceIn(0, 255)
                reconstructed[y * pw + x] = (r shl 16) or (g shl 8) or b
            }
        }

        // Smooth 3x3 box pass so perimeter transitions meld like Google Lens inpainting
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                var cnt = 0
                for (ky in (y - 1).coerceAtLeast(0)..(y + 1).coerceAtMost(ph - 1)) {
                    for (kx in (x - 1).coerceAtLeast(0)..(x + 1).coerceAtMost(pw - 1)) {
                        val c = reconstructed[ky * pw + kx]
                        rSum += (c ushr 16) and 0xFF
                        gSum += (c ushr 8) and 0xFF
                        bSum += c and 0xFF
                        cnt++
                    }
                }
                val r = rSum / cnt
                val g = gSum / cnt
                val b = bSum / cnt
                rgbPixels[y * pw + x] = (r shl 16) or (g shl 8) or b
                if (x in (pw / 4)..(pw * 3 / 4) && y in (ph / 4)..(ph * 3 / 4)) {
                    centerLuminanceSum += 0.299 * r + 0.587 * g + 0.114 * b
                    centerCount++
                }
            }
        }
    } else {
        val fillColor = overrideBgColor ?: fallbackBgColor
        val rgb = fillColor.toArgb() and 0x00FFFFFF
        rgbPixels.fill(rgb)
        val r = (rgb ushr 16) and 0xFF
        val g = (rgb ushr 8) and 0xFF
        val b = rgb and 0xFF
        centerLuminanceSum = 0.299 * r + 0.587 * g + 0.114 * b
        centerCount = 1
    }

    val clampedAlpha = effectiveAlpha.coerceIn(0f, 1f)
    val leftSpan = coreLeftF.coerceAtLeast(1f)
    val rightSpan = ((pw - 1f) - coreRightF).coerceAtLeast(1f)
    val topSpan = coreTopF.coerceAtLeast(1f)
    val bottomSpan = ((ph - 1f) - coreBottomF).coerceAtLeast(1f)

    for (y in 0 until ph) {
        val ny = when {
            y < coreTopF -> (coreTopF - y) / topSpan
            y > coreBottomF -> (y - coreBottomF) / bottomSpan
            else -> 0f
        }
        for (x in 0 until pw) {
            val nx = when {
                x < coreLeftF -> (coreLeftF - x) / leftSpan
                x > coreRightF -> (x - coreRightF) / rightSpan
                else -> 0f
            }
            val t = hypot(nx, ny).coerceIn(0f, 1f)
            // Core original-text region gets 100% mask (covers original ink completely),
            // while outer margin smoothsteps cleanly into the original manga artwork.
            val featherMask = 1f - (3f * t * t - 2f * t * t * t)
            val a = (featherMask * clampedAlpha * 255f).roundToInt().coerceIn(0, 255)
            rgbPixels[y * pw + x] = (a shl 24) or (rgbPixels[y * pw + x] and 0x00FFFFFF)
        }
    }

    val patchBitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
    patchBitmap.setPixels(rgbPixels, 0, pw, 0, 0, pw, ph)
    val avgLum = if (centerCount > 0) centerLuminanceSum / centerCount else 255.0
    return GoogleLensPatchData(
        patchRect = patchRect,
        imageBitmap = patchBitmap.asImageBitmap(),
        detectedIsDark = avgLum < 138.0
    )
}

private fun sampleCleanEdgeColor(
    pixels: IntArray,
    width: Int,
    height: Int,
    xCenterStart: Int,
    xCenterEnd: Int,
    yCenterStart: Int,
    yCenterEnd: Int,
    isDarkHint: Boolean
): Int {
    val x0 = (xCenterStart - 1).coerceIn(0, width - 1)
    val x1 = (xCenterEnd + 1).coerceIn(x0, width - 1)
    val y0 = (yCenterStart - 1).coerceIn(0, height - 1)
    val y1 = (yCenterEnd + 1).coerceIn(y0, height - 1)

    val samples = ArrayList<Pair<Double, Int>>((x1 - x0 + 1) * (y1 - y0 + 1))
    for (y in y0..y1) {
        val rowOffset = y * width
        for (x in x0..x1) {
            val c = pixels[rowOffset + x]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = 0.299 * r + 0.587 * g + 0.114 * b
            samples.add(lum to c)
        }
    }
    if (samples.isEmpty()) return 0xFFFFFF
    samples.sortBy { it.first }
    // Reject outlier text ink along the perimeter (prefer background-side percentile)
    val targetIdx = if (isDarkHint) {
        ((samples.size - 1) * 0.30).roundToInt()
    } else {
        ((samples.size - 1) * 0.72).roundToInt()
    }.coerceIn(0, samples.lastIndex)
    return samples[targetIdx].second
}

/**
 * Experimental seamless inpainting & superellipse diffusion patch builder.
 * Combines:
 * 1. Trimmed-median outlier-rejected perimeter ring sampling (drops dark bubble borders & ink).
 * 2. Coons-patch bilinear + inverse-distance harmonic reconstruction (zero cross-streak artifacts).
 * 3. Two-pass separable Gaussian-like smooth (`1-2-1` x 2) for velvet-smooth gradients.
 * 4. Superellipse (squircle) feather alpha using quintic smootherstep (`6t^5 - 15t^4 + 10t^3`)
 *    so translated blocks dissolve invisibly into curved balloons and narration boxes alike.
 * 5. Subtle deterministic luminance dithering (±1) to eliminate OLED gradient banding.
 */
private fun buildExperimentalSeamlessPatchData(
    sourceBitmap: Bitmap?,
    bounds: RenderedBitmapBounds,
    patchRect: OverlayLayoutRect,
    coreRect: OverlayLayoutRect,
    isDarkHint: Boolean,
    overrideBgColor: Color?,
    fallbackBgColor: Color,
    effectiveAlpha: Float
): GoogleLensPatchData? {
    val pw = (patchRect.width * 0.65f).roundToInt().coerceIn(28, 120)
    val ph = (patchRect.height * 0.65f).roundToInt().coerceIn(22, 96)
    if (pw < 10 || ph < 10 || bounds.widthPx <= 1f || bounds.heightPx <= 1f) return null

    val coreLeftF = (((coreRect.left - patchRect.left) / patchRect.width) * (pw - 1)).coerceIn(0f, (pw - 2).toFloat())
    val coreTopF = (((coreRect.top - patchRect.top) / patchRect.height) * (ph - 1)).coerceIn(0f, (ph - 2).toFloat())
    val coreRightF = (((coreRect.right - patchRect.left) / patchRect.width) * (pw - 1)).coerceIn(coreLeftF + 1f, (pw - 1).toFloat())
    val coreBottomF = (((coreRect.bottom - patchRect.top) / patchRect.height) * (ph - 1)).coerceIn(coreTopF + 1f, (ph - 1).toFloat())

    val rgbPixels = IntArray(pw * ph)
    val canSampleSource = sourceBitmap != null &&
        !sourceBitmap.isRecycled &&
        sourceBitmap.width > 2 &&
        sourceBitmap.height > 2 &&
        !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && sourceBitmap.config == Bitmap.Config.HARDWARE)

    var centerLuminanceSum = 0.0
    var centerCount = 0

    if (overrideBgColor == null && canSampleSource && sourceBitmap != null) {
        val rawPixels = IntArray(pw * ph)
        var work: Bitmap? = null
        val sampledOk = try {
            if (sourceBitmap.isRecycled) false else {
                work = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
                val scaleX = sourceBitmap.width / bounds.widthPx
                val scaleY = sourceBitmap.height / bounds.heightPx
                val srcL = ((patchRect.left - bounds.leftPx) * scaleX).roundToInt().coerceIn(0, sourceBitmap.width - 2)
                val srcT = ((patchRect.top - bounds.topPx) * scaleY).roundToInt().coerceIn(0, sourceBitmap.height - 2)
                val srcR = ((patchRect.right - bounds.leftPx) * scaleX).roundToInt().coerceIn(srcL + 2, sourceBitmap.width)
                val srcB = ((patchRect.bottom - bounds.topPx) * scaleY).roundToInt().coerceIn(srcT + 2, sourceBitmap.height)

                val canvas = AndroidCanvas(work)
                val paint = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    sourceBitmap,
                    AndroidRect(srcL, srcT, srcR, srcB),
                    AndroidRect(0, 0, pw, ph),
                    paint
                )
                work.getPixels(rawPixels, 0, pw, 0, 0, pw, ph)
                true
            }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { if (work != null && !work.isRecycled) work.recycle() }
        }
        if (!sampledOk) return null

        val topStripEnd = coreTopF.roundToInt().coerceIn(2, max(2, ph / 3))
        val bottomStripStart = coreBottomF.roundToInt().coerceIn(min(ph - 3, (ph * 2) / 3), ph - 2)
        val leftStripEnd = coreLeftF.roundToInt().coerceIn(2, max(2, pw / 3))
        val rightStripStart = coreRightF.roundToInt().coerceIn(min(pw - 3, (pw * 2) / 3), pw - 2)

        val topEdge = IntArray(pw) { x -> sampleRobustPaperColor(rawPixels, pw, ph, x - 1, x + 1, 0, topStripEnd, isDarkHint) }
        val botEdge = IntArray(pw) { x -> sampleRobustPaperColor(rawPixels, pw, ph, x - 1, x + 1, bottomStripStart, ph - 1, isDarkHint) }
        val leftEdge = IntArray(ph) { y -> sampleRobustPaperColor(rawPixels, pw, ph, 0, leftStripEnd, y - 1, y + 1, isDarkHint) }
        val rightEdge = IntArray(ph) { y -> sampleRobustPaperColor(rawPixels, pw, ph, rightStripStart, pw - 1, y - 1, y + 1, isDarkHint) }

        val cTL = sampleRobustPaperColor(rawPixels, pw, ph, 0, leftStripEnd, 0, topStripEnd, isDarkHint)
        val cTR = sampleRobustPaperColor(rawPixels, pw, ph, rightStripStart, pw - 1, 0, topStripEnd, isDarkHint)
        val cBL = sampleRobustPaperColor(rawPixels, pw, ph, 0, leftStripEnd, bottomStripStart, ph - 1, isDarkHint)
        val cBR = sampleRobustPaperColor(rawPixels, pw, ph, rightStripStart, pw - 1, bottomStripStart, ph - 1, isDarkHint)

        val reconstructed = IntArray(pw * ph)
        val invPm1 = 1f / (pw - 1).coerceAtLeast(1).toFloat()
        val invHm1 = 1f / (ph - 1).coerceAtLeast(1).toFloat()
        for (y in 0 until ph) {
            val v = y * invHm1
            val oneMinusV = 1f - v
            val lCol = leftEdge[y]
            val rCol = rightEdge[y]
            val dyT = (y + 1.5f)
            val dyB = (ph - y + 0.5f)
            val rowOff = y * pw
            for (x in 0 until pw) {
                val u = x * invPm1
                val oneMinusU = 1f - u
                val tCol = topEdge[x]
                val bCol = botEdge[x]

                // Coons patch bilinear surface interpolation
                val cR = (
                    oneMinusV * ((tCol ushr 16) and 0xFF) + v * ((bCol ushr 16) and 0xFF) +
                        oneMinusU * ((lCol ushr 16) and 0xFF) + u * ((rCol ushr 16) and 0xFF) -
                        (oneMinusU * oneMinusV * ((cTL ushr 16) and 0xFF) + u * oneMinusV * ((cTR ushr 16) and 0xFF) +
                            oneMinusU * v * ((cBL ushr 16) and 0xFF) + u * v * ((cBR ushr 16) and 0xFF))
                    )
                val cG = (
                    oneMinusV * ((tCol ushr 8) and 0xFF) + v * ((bCol ushr 8) and 0xFF) +
                        oneMinusU * ((lCol ushr 8) and 0xFF) + u * ((rCol ushr 8) and 0xFF) -
                        (oneMinusU * oneMinusV * ((cTL ushr 8) and 0xFF) + u * oneMinusV * ((cTR ushr 8) and 0xFF) +
                            oneMinusU * v * ((cBL ushr 8) and 0xFF) + u * v * ((cBR ushr 8) and 0xFF))
                    )
                val cB = (
                    oneMinusV * (tCol and 0xFF) + v * (bCol and 0xFF) +
                        oneMinusU * (lCol and 0xFF) + u * (rCol and 0xFF) -
                        (oneMinusU * oneMinusV * (cTL and 0xFF) + u * oneMinusV * (cTR and 0xFF) +
                            oneMinusU * v * (cBL and 0xFF) + u * v * (cBR and 0xFF))
                    )

                // Harmonic IDW blend (dampens corner overshoots on sharp curved balloons)
                val dxL = x + 1.5f
                val dxR = pw - x + 0.5f
                val wT = 1f / (dyT * dyT)
                val wB = 1f / (dyB * dyB)
                val wL = 1f / (dxL * dxL)
                val wR = 1f / (dxR * dxR)
                val wSum = wT + wB + wL + wR
                val hR = (((tCol ushr 16) and 0xFF) * wT + ((bCol ushr 16) and 0xFF) * wB +
                    ((lCol ushr 16) and 0xFF) * wL + ((rCol ushr 16) and 0xFF) * wR) / wSum
                val hG = (((tCol ushr 8) and 0xFF) * wT + ((bCol ushr 8) and 0xFF) * wB +
                    ((lCol ushr 8) and 0xFF) * wL + ((rCol ushr 8) and 0xFF) * wR) / wSum
                val hB = ((tCol and 0xFF) * wT + (bCol and 0xFF) * wB +
                    (lCol and 0xFF) * wL + (rCol and 0xFF) * wR) / wSum

                val r = (cR * 0.58f + hR * 0.42f).roundToInt().coerceIn(0, 255)
                val g = (cG * 0.58f + hG * 0.42f).roundToInt().coerceIn(0, 255)
                val b = (cB * 0.58f + hB * 0.42f).roundToInt().coerceIn(0, 255)
                reconstructed[rowOff + x] = (r shl 16) or (g shl 8) or b
            }
        }

        // Two-pass separable 1-2-1 Gaussian-like smoothing (eliminates any subtle edge streaks)
        var srcBuf = reconstructed
        var dstBuf = rgbPixels
        repeat(2) {
            val tmp = IntArray(pw * ph)
            for (y in 0 until ph) {
                val off = y * pw
                for (x in 0 until pw) {
                    val pL = srcBuf[off + (x - 1).coerceAtLeast(0)]
                    val pC = srcBuf[off + x]
                    val pR = srcBuf[off + (x + 1).coerceAtMost(pw - 1)]
                    val r = (((pL ushr 16) and 0xFF) + (((pC ushr 16) and 0xFF) shl 1) + ((pR ushr 16) and 0xFF)) ushr 2
                    val g = (((pL ushr 8) and 0xFF) + (((pC ushr 8) and 0xFF) shl 1) + ((pR ushr 8) and 0xFF)) ushr 2
                    val b = ((pL and 0xFF) + ((pC and 0xFF) shl 1) + (pR and 0xFF)) ushr 2
                    tmp[off + x] = (r shl 16) or (g shl 8) or b
                }
            }
            for (y in 0 until ph) {
                val yU = (y - 1).coerceAtLeast(0) * pw
                val yC = y * pw
                val yD = (y + 1).coerceAtMost(ph - 1) * pw
                for (x in 0 until pw) {
                    val pU = tmp[yU + x]
                    val pC = tmp[yC + x]
                    val pD = tmp[yD + x]
                    val r = (((pU ushr 16) and 0xFF) + (((pC ushr 16) and 0xFF) shl 1) + ((pD ushr 16) and 0xFF)) ushr 2
                    val g = (((pU ushr 8) and 0xFF) + (((pC ushr 8) and 0xFF) shl 1) + ((pD ushr 8) and 0xFF)) ushr 2
                    val b = ((pU and 0xFF) + ((pC and 0xFF) shl 1) + (pD and 0xFF)) ushr 2
                    dstBuf[yC + x] = (r shl 16) or (g shl 8) or b
                }
            }
            if (it == 0) srcBuf = dstBuf
        }

        // Measure clean interior luminance for optimal text contrast
        for (y in (ph / 4)..(ph * 3 / 4)) {
            val off = y * pw
            for (x in (pw / 4)..(pw * 3 / 4)) {
                val c = rgbPixels[off + x]
                centerLuminanceSum += 0.299 * ((c ushr 16) and 0xFF) +
                    0.587 * ((c ushr 8) and 0xFF) +
                    0.114 * (c and 0xFF)
                centerCount++
            }
        }
    } else {
        val fillColor = overrideBgColor ?: fallbackBgColor
        val rgb = fillColor.toArgb() and 0x00FFFFFF
        rgbPixels.fill(rgb)
        centerLuminanceSum = 0.299 * ((rgb ushr 16) and 0xFF) +
            0.587 * ((rgb ushr 8) and 0xFF) +
            0.114 * (rgb and 0xFF)
        centerCount = 1
    }

    val clampedAlpha = effectiveAlpha.coerceIn(0f, 1f)
    val leftSpan = coreLeftF.coerceAtLeast(1f)
    val rightSpan = ((pw - 1f) - coreRightF).coerceAtLeast(1f)
    val topSpan = coreTopF.coerceAtLeast(1f)
    val bottomSpan = ((ph - 1f) - coreBottomF).coerceAtLeast(1f)

    // Superellipse (p=2.6) quintic smootherstep feather + subtle anti-banding dither
    for (y in 0 until ph) {
        val ny = when {
            y < coreTopF -> (coreTopF - y) / topSpan
            y > coreBottomF -> (y - coreBottomF) / bottomSpan
            else -> 0f
        }
        val rowOff = y * pw
        for (x in 0 until pw) {
            val nx = when {
                x < coreLeftF -> (coreLeftF - x) / leftSpan
                x > coreRightF -> (x - coreRightF) / rightSpan
                else -> 0f
            }
            val t = if (nx == 0f && ny == 0f) {
                0f
            } else {
                (nx.toDouble().pow(2.6) + ny.toDouble().pow(2.6))
                    .pow(1.0 / 2.6)
                    .toFloat().coerceIn(0f, 1f)
            }
            // Quintic smootherstep: zero first AND second derivative at both ends -> invisible seam!
            val s = t * t * t * (t * (t * 6f - 15f) + 10f)
            val featherMask = 1f - s
            val a = (featherMask * clampedAlpha * 255f).roundToInt().coerceIn(0, 255)
            val base = rgbPixels[rowOff + x]
            // Subtle ±1 deterministic grain eliminates gradient banding on OLED screens
            val dither = (((x * 37 + y * 17) and 3) - 1)
            val r = (((base ushr 16) and 0xFF) + dither).coerceIn(0, 255)
            val g = (((base ushr 8) and 0xFF) + dither).coerceIn(0, 255)
            val b = ((base and 0xFF) + dither).coerceIn(0, 255)
            rgbPixels[rowOff + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    val patchBitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
    patchBitmap.setPixels(rgbPixels, 0, pw, 0, 0, pw, ph)
    val avgLum = if (centerCount > 0) centerLuminanceSum / centerCount else 255.0
    return GoogleLensPatchData(
        patchRect = patchRect,
        imageBitmap = patchBitmap.asImageBitmap(),
        detectedIsDark = avgLum < 138.0
    )
}

private fun sampleRobustPaperColor(
    pixels: IntArray,
    width: Int,
    height: Int,
    xStart: Int,
    xEnd: Int,
    yStart: Int,
    yEnd: Int,
    isDarkHint: Boolean
): Int {
    val x0 = xStart.coerceIn(0, width - 1)
    val x1 = xEnd.coerceIn(x0, width - 1)
    val y0 = yStart.coerceIn(0, height - 1)
    val y1 = yEnd.coerceIn(y0, height - 1)
    val samples = ArrayList<Pair<Int, Int>>((x1 - x0 + 1) * (y1 - y0 + 1))
    for (y in y0..y1) {
        val off = y * width
        for (x in x0..x1) {
            val c = pixels[off + x]
            val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
            samples.add(lum to c)
        }
    }
    if (samples.isEmpty()) return 0xFFFFFF
    samples.sortBy { it.first }
    // Pick the background-side trimmed mean (rejects both dark outlines and bright specular noise)
    val loIdx: Int
    val hiIdx: Int
    if (isDarkHint) {
        loIdx = ((samples.size - 1) * 0.12).roundToInt()
        hiIdx = ((samples.size - 1) * 0.45).roundToInt()
    } else {
        loIdx = ((samples.size - 1) * 0.52).roundToInt()
        hiIdx = ((samples.size - 1) * 0.88).roundToInt()
    }
    var rSum = 0
    var gSum = 0
    var bSum = 0
    var cnt = 0
    for (i in loIdx.coerceIn(0, samples.lastIndex)..hiIdx.coerceIn(loIdx.coerceIn(0, samples.lastIndex), samples.lastIndex)) {
        val c = samples[i].second
        rSum += (c ushr 16) and 0xFF
        gSum += (c ushr 8) and 0xFF
        bSum += c and 0xFF
        cnt++
    }
    if (cnt == 0) return samples[samples.size / 2].second
    return ((rSum / cnt) shl 16) or ((gSum / cnt) shl 8) or (bSum / cnt)
}

private fun parseSafeHexColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val cleanHex = hex.trim().removePrefix("#")
    return runCatching {
        when (cleanHex.length) {
            6 -> {
                val r = cleanHex.substring(0, 2).toInt(16)
                val g = cleanHex.substring(2, 4).toInt(16)
                val b = cleanHex.substring(4, 6).toInt(16)
                Color(r, g, b)
            }
            8 -> {
                val a = cleanHex.substring(0, 2).toInt(16)
                val r = cleanHex.substring(2, 4).toInt(16)
                val g = cleanHex.substring(4, 6).toInt(16)
                val b = cleanHex.substring(6, 8).toInt(16)
                Color(r, g, b, a)
            }
            else -> null
        }
    }.getOrNull()
}

data class FittedTextResult(
    val fontSizeSp: Float,
    val measuredHeightPx: Float,
    val effectiveLineHeightMult: Float = 1.25f
)

private fun computeFittedTextLayout(
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    text: String,
    maxWidthPx: Int,
    maxHeightPx: Int,
    fontScale: Float = 1.0f,
    fontFamily: FontFamily = FontFamily.Default,
    fontWeight: FontWeight = FontWeight.SemiBold,
    textAlign: TextAlign = TextAlign.Center,
    lineHeightMult: Float = 1.25f
): FittedTextResult {
    val words = text.split(Regex("[\\s\\n\\r]+")).filter { it.isNotBlank() }
    val scaledCandidates = buildList {
        val raw = floatArrayOf(
            15.5f, 14.5f, 13.5f, 12.5f, 11.5f, 10.6f, 9.8f, 9.0f, 8.2f, 7.5f,
            6.8f, 6.2f, 5.6f, 5.0f, 4.5f, 4.0f, 3.6f, 3.2f, 2.8f, 2.4f, 2.0f
        )
        for (c in raw) {
            add((c * fontScale).coerceIn(2.0f, 22f))
        }
        // Ensure micro sizes stay reachable even when fontScale > 1.0 so text never overflows
        if (fontScale > 1.02f) {
            add(2.4f)
            add(2.0f)
        }
        add(1.75f)
        add(1.5f)
    }.distinct()
    var fallback: FittedTextResult? = null

    fun tryFitPass(lhMult: Float, enforceWordWidth: Boolean): FittedTextResult? {
        for (spSize in scaledCandidates) {
            val style = TextStyle(
                fontSize = spSize.sp,
                lineHeight = (spSize * lhMult).sp,
                fontFamily = fontFamily,
                fontWeight = fontWeight,
                textAlign = textAlign,
                lineBreak = LineBreak.Paragraph,
                hyphens = Hyphens.None
            )

            if (enforceWordWidth) {
                val maxWordWidth = words.maxOfOrNull { word ->
                    runCatching { textMeasurer.measure(word, style = style).size.width }.getOrDefault(0)
                } ?: 0
                if (maxWordWidth > maxWidthPx) {
                    continue
                }
            }

            val result = runCatching {
                textMeasurer.measure(
                    text = text,
                    style = style,
                    softWrap = true,
                    constraints = Constraints(maxWidth = maxWidthPx)
                )
            }.getOrNull() ?: continue

            val h = result.size.height.toFloat()
            val w = result.size.width.toFloat()
            fallback = FittedTextResult(
                fontSizeSp = spSize,
                measuredHeightPx = h,
                effectiveLineHeightMult = lhMult
            )

            if (h <= maxHeightPx &&
                w <= maxWidthPx &&
                !result.hasVisualOverflow &&
                !result.didOverflowHeight &&
                !result.didOverflowWidth
            ) {
                return FittedTextResult(
                    fontSizeSp = spSize,
                    measuredHeightPx = h,
                    effectiveLineHeightMult = lhMult
                )
            }
        }
        return null
    }

    tryFitPass(lhMult = lineHeightMult, enforceWordWidth = true)?.let { return it }

    val tightenedLh = min(lineHeightMult, 1.05f)
    if (tightenedLh < lineHeightMult - 0.01f) {
        tryFitPass(lhMult = tightenedLh, enforceWordWidth = true)?.let { return it }
    }

    tryFitPass(lhMult = tightenedLh, enforceWordWidth = false)?.let { return it }

    return fallback ?: FittedTextResult(
        fontSizeSp = 1.8f,
        measuredHeightPx = maxHeightPx.toFloat(),
        effectiveLineHeightMult = tightenedLh
    )
}

@Composable
fun MangaTranslationProgressWindow(
    visible: Boolean,
    progress: ChapterTranslationProgress,
    onCloseModal: () -> Unit,
    onCancelTranslation: () -> Unit,
    onResumeTranslation: () -> Unit = {},
    onRetryFailedPages: () -> Unit = {},
    onSkipFailedPages: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Surface(
                color = Color(0xFF12121A).copy(alpha = 0.90f),
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 350.dp)
                    .padding(horizontal = 20.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .testTag("manga_translation_progress_window")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (progress.isActivelyWorking) {
                                CircularProgressIndicator(
                                    color = kuro.accent,
                                    strokeWidth = 2.4.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Translate,
                                    contentDescription = null,
                                    tint = kuro.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = when {
                                    progress.isCancelled -> "Traducción pausada (${progress.completedPages}/${progress.totalPages})"
                                    else -> progress.currentStage.labelEs
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${progress.percentProgress}%",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent
                            )
                            IconButton(
                                onClick = onCloseModal,
                                modifier = Modifier.size(32.dp).testTag("manga_progress_close_modal_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Minimizar ventana a barra superior",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress.progressFraction.coerceAtLeast(0.03f) },
                        color = kuro.accent,
                        trackColor = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ProgressStatRow(
                            label = "Páginas analizadas",
                            value = "${progress.analyzedPages} / ${progress.totalPages.coerceAtLeast(1)}"
                        )
                        ProgressStatRow(
                            label = "Bloques de texto detectados",
                            value = "${progress.detectedBlocksCount}"
                        )
                        ProgressStatRow(
                            label = "Bloques traducidos",
                            value = "${progress.translatedBlocksCount}"
                        )
                        if (progress.activeProviderLabel.isNotBlank()) {
                            ProgressStatRow(
                                label = "Motor y tareas",
                                value = "${progress.activeProviderLabel} · ${progress.activeConcurrency}x"
                            )
                        }
                        if (progress.errorPages > 0) {
                            ProgressStatRow(
                                label = "Páginas con fallo",
                                value = "${progress.errorPages}"
                            )
                        }
                    }

                    if (!progress.lastError.isNullOrBlank()) {
                        Text(
                            text = progress.lastError,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (progress.errorPages > 0) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = onRetryFailedPages,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 38.dp)
                            ) {
                                Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reintentar (${progress.errorPages})", color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onSkipFailedPages,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) {
                                Text("Omitir", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (progress.isCancelled) {
                            Button(
                                onClick = onResumeTranslation,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reanudar", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onCancelTranslation,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp).testTag("manga_progress_cancel_button")
                            ) {
                                Text("Cancelar pendientes", color = kuro.danger, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        TextButton(
                            onClick = onCloseModal,
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("Segundo plano", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MangaTranslationCompactTopBar(
    visible: Boolean,
    progress: ChapterTranslationProgress,
    onExpandModal: () -> Unit,
    onHideBar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            color = Color(0xFF12121A).copy(alpha = 0.90f),
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .clickable(onClick = onExpandModal)
                .testTag("manga_translation_compact_bar")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (progress.isActivelyWorking) {
                            CircularProgressIndicator(
                                color = kuro.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                        }
                        Text(
                            text = "${progress.currentStage.labelEs} · ${progress.completedPages}/${progress.totalPages} págs.",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${progress.percentProgress}%",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        IconButton(
                            onClick = onHideBar,
                            modifier = Modifier.size(28.dp).testTag("manga_compact_bar_hide_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Ocultar barra de progreso",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = { progress.progressFraction.coerceAtLeast(0.03f) },
                    color = kuro.accent,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }
    }
}

@Composable
fun MangaTranslationHiddenIndicatorPill(
    visible: Boolean,
    progress: ChapterTranslationProgress,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            color = Color(0xFF14141C).copy(alpha = 0.86f),
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 4.dp,
            modifier = Modifier
                .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onRestore)
                .testTag("manga_translation_hidden_indicator")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                if (progress.isActivelyWorking) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(13.dp)
                    )
                } else {
                    Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = "${progress.percentProgress}%",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ProgressStatRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.72f)
        )
        Text(
            text = value,
            fontFamily = KuroMonoFont,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@Composable
fun MangaTranslateFloatingButton(
    isEnabled: Boolean,
    progress: ChapterTranslationProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val isWorking = isEnabled && progress.isActivelyWorking
    val hasError = isEnabled && (progress.errorPages > 0 || progress.missingModelCodes.isNotEmpty())

    Surface(
        color = if (isEnabled) kuro.accent else Color(0xFF14141B).copy(alpha = 0.90f),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 6.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(
                width = 1.dp,
                color = when {
                    hasError -> kuro.danger
                    isEnabled -> Color.White.copy(alpha = 0.35f)
                    else -> Color.White.copy(alpha = 0.24f)
                },
                shape = RoundedCornerShape(24.dp)
            )
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("reader_translate_manga_fab")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            if (isWorking) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Translate,
                    contentDescription = "Traducir manga",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = if (isEnabled) "Traducción activa" else "Traducir manga",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                softWrap = false
            )
            if (isEnabled && progress.totalPages > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${progress.completedPages}/${progress.totalPages}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private data class TranslatorSubTabEntry(
    val label: String,
    val icon: ImageVector
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaTranslatorSettingsContent(
    settings: ReaderSettings,
    providers: List<TranslationProviderProfile>,
    credentialStore: SecureTranslationCredentialStore,
    providerAvailability: ProviderAvailabilityState,
    modelStatuses: Map<String, LanguageModelStatus>,
    cacheInventory: MangaCacheInventorySummary,
    progress: ChapterTranslationProgress,
    onUpdateReaderSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onSelectProvider: (String) -> Unit,
    onSaveProvider: (TranslationProviderProfile, String?) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onDownloadModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onDeleteChapterCache: (mangaId: String, chapterKey: String, targetLang: String) -> Unit,
    onDeleteMangaCache: (mangaId: String) -> Unit,
    onClearAllCache: () -> Unit,
    onReprocessChapter: () -> Unit,
    localProseStates: Map<String, LocalProseDownloadState> = emptyMap(),
    activeLocalProseModelId: String = "",
    localProseAutoFallback: Boolean = true,
    localProsePreferGpu: Boolean = true,
    onSelectLocalProseModel: (String) -> Unit = {},
    onDownloadLocalProseModel: (String) -> Unit = {},
    onCancelLocalProseDownload: (String) -> Unit = {},
    onDeleteLocalProseModel: (String) -> Unit = {},
    onToggleLocalProseAutoFallback: (Boolean) -> Unit = {},
    onToggleLocalProsePreferGpu: (Boolean) -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val deviceSnapshot = remember(context) {
        LocalProseTranslationManager.inspectDeviceSnapshot(context.applicationContext)
    }
    val allLanguages = remember { MangaTranslationCatalog.getAllAvailableLanguages() }
    val mergedProviders = remember(providers) {
        SecureTranslationCredentialStore.ensureBuiltInProviders(providers)
    }
    val activeProvider = remember(mergedProviders, settings.mangaTranslationProviderId) {
        SecureTranslationCredentialStore.resolveProvider(mergedProviders, settings.mangaTranslationProviderId)
    }

    val activeLocalSpec = remember(activeLocalProseModelId) {
        LocalProseModelCatalog.findById(activeLocalProseModelId)
    }
    val activeLocalReady = activeLocalSpec != null &&
        localProseStates[activeLocalSpec.id]?.status == LocalProseDownloadStatus.READY
    val readyLocalProseCount = remember(localProseStates) {
        localProseStates.values.count { it.status == LocalProseDownloadStatus.READY }
    }
    val downloadedMlKitCount = remember(modelStatuses) {
        modelStatuses.values.count { it.isDownloaded }
    }

    var subTab by remember { mutableIntStateOf(0) }
    var modelsSubTab by remember { mutableIntStateOf(0) }
    var showAllSourceLangs by remember { mutableStateOf(false) }
    var showAllTargetLangs by remember { mutableStateOf(false) }
    var showAllMlModels by remember { mutableStateOf(false) }
    var showProviderManager by remember { mutableStateOf(false) }
    var showApiExplainer by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var expandedMangaIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var styleTextExpanded by remember { mutableStateOf(true) }
    var styleLayoutExpanded by remember { mutableStateOf(true) }
    var styleColorsExpanded by remember { mutableStateOf(true) }
    var manualModelDraft by remember(settings.mangaTranslationModelOverride) {
        mutableStateOf(settings.mangaTranslationModelOverride)
    }

    val subTabs = remember(readyLocalProseCount) {
        listOf(
            TranslatorSubTabEntry("Motor", Icons.Default.Bolt),
            TranslatorSubTabEntry("Idiomas", Icons.Default.Language),
            TranslatorSubTabEntry(
                label = if (readyLocalProseCount > 0) "Modelos ($readyLocalProseCount)" else "Modelos",
                icon = Icons.Default.Download
            ),
            TranslatorSubTabEntry("Lectura IA", Icons.Default.AutoAwesome),
            TranslatorSubTabEntry("Estilo", Icons.Default.Palette),
            TranslatorSubTabEntry("Caché", Icons.Default.Storage)
        )
    }

    val statusColor = when (providerAvailability) {
        ProviderAvailabilityState.READY_FREE,
        ProviderAvailabilityState.READY_EXTERNAL,
        ProviderAvailabilityState.READY_OFFLINE -> Color(0xFF10B981)
        ProviderAvailabilityState.MISSING_KEY,
        ProviderAvailabilityState.MISSING_MODEL,
        ProviderAvailabilityState.BAD_URL -> kuro.warning
        ProviderAvailabilityState.NO_INTERNET -> kuro.danger
    }
    val statusIcon = when {
        providerAvailability == ProviderAvailabilityState.NO_INTERNET -> Icons.Default.WifiOff
        activeProvider.id == MLKIT_OFFLINE_PROVIDER_ID -> Icons.Default.PhoneAndroid
        else -> Icons.Default.Wifi
    }
    val activeEngineLabel = when (activeProvider.id) {
        MLKIT_OFFLINE_PROVIDER_ID -> "Local · ${if (activeLocalReady) activeLocalSpec!!.shortName else "ML Kit nativo"}"
        FREE_BUILTIN_PROVIDER_ID -> "Gratuito"
        GEMINI_BUILTIN_PROVIDER_ID -> "Gemini"
        else -> activeProvider.name
    }
    val sourceShort = if (settings.mangaTranslationSourceLang == "auto") {
        val det = progress.detectedChapterLanguage
        if (!det.isNullOrBlank()) "Auto (${det.uppercase(Locale.ROOT)})" else "Auto"
    } else {
        MangaTranslationCatalog.labelForCode(settings.mangaTranslationSourceLang)
    }
    val targetShort = MangaTranslationCatalog.labelForCode(settings.mangaTranslationTargetLang)

    val activePresentationKey = when (settings.mangaTranslationPresentation) {
        "experimental" -> "experimental"
        "blurred_bg", "inpaint", "soft_blend", "soft_blur", "translucent" -> "blurred_bg"
        else -> "solid_box"
    }
    val activePresentationHint = when (activePresentationKey) {
        "experimental" -> "Fusión suave sin bordes con coherencia entre burbujas."
        "blurred_bg" -> "Degradado translúcido que atenúa el texto original."
        else -> "Recuadro uniforme con contraste limpio y lectura rápida."
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        // Active Engine & Language Summary Banner
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(kuro.accentSubtle)
                        .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(17.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeEngineLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$sourceShort → $targetShort",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(statusColor.copy(alpha = 0.14f))
                    .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(13.dp))
                Text(
                    text = providerAvailability.labelEs,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Always-Visible Quick Overlay Mode Selector (Zero scrolling, zero buried tabs)
        TranslatorCard(borderColor = kuro.accent.copy(alpha = 0.32f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(Icons.Default.Layers, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                    Text(
                        text = "Modo de superposición",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(kuro.accentSubtle)
                        .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = when (activePresentationKey) {
                            "experimental" -> "EXPERIMENTAL"
                            "blurred_bg" -> "DIFUMINADO"
                            else -> "SÓLIDO"
                        },
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PresentationModeTile(
                    modeKey = "solid_box",
                    title = "Sólido",
                    subtitle = "Borde limpio",
                    selected = activePresentationKey == "solid_box",
                    onClick = { onUpdateReaderSettings { it.copy(mangaTranslationPresentation = "solid_box") } },
                    modifier = Modifier.weight(1f).testTag("manga_presentation_solid_box")
                )
                PresentationModeTile(
                    modeKey = "blurred_bg",
                    title = "Difuminado",
                    subtitle = "Degradado",
                    selected = activePresentationKey == "blurred_bg",
                    onClick = { onUpdateReaderSettings { it.copy(mangaTranslationPresentation = "blurred_bg") } },
                    modifier = Modifier.weight(1f).testTag("manga_presentation_blurred_bg")
                )
                PresentationModeTile(
                    modeKey = "experimental",
                    title = "Experimental",
                    subtitle = "Fusión total",
                    selected = activePresentationKey == "experimental",
                    onClick = { onUpdateReaderSettings { it.copy(mangaTranslationPresentation = "experimental") } },
                    modifier = Modifier.weight(1f).testTag("manga_presentation_experimental")
                )
            }

            Text(
                text = activePresentationHint,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted
            )
        }

        // 6-item Segmented Sub-Tab Bar
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                .horizontalScroll(rememberScrollState())
                .padding(4.dp)
        ) {
            subTabs.forEachIndexed { idx, entry ->
                val sel = subTab == idx
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) kuro.accent else Color.Transparent)
                        .clickable { subTab = idx }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                        .testTag("manga_translator_subtab_$idx")
                ) {
                    Icon(
                        imageVector = entry.icon,
                        contentDescription = null,
                        tint = if (sel) Color.White else kuro.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) Color.White else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        when (subTab) {
            // MINI-SECTION 0: MOTOR
            0 -> {
                TranslatorCard {
                    Text(
                        text = "Motor principal",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    val isFreeSel = activeProvider.id == FREE_BUILTIN_PROVIDER_ID
                    val isOfflineSel = activeProvider.id == MLKIT_OFFLINE_PROVIDER_ID
                    val isGeminiSel = activeProvider.id == GEMINI_BUILTIN_PROVIDER_ID
                    val localSubtitle = if (activeLocalReady) activeLocalSpec!!.shortName else "ML Kit"

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineChoiceTile(
                            title = "Gratuito",
                            subtitle = "Sin API",
                            selected = isFreeSel,
                            onClick = { onSelectProvider(FREE_BUILTIN_PROVIDER_ID) },
                            modifier = Modifier.weight(1f).testTag("translator_provider_free")
                        )
                        EngineChoiceTile(
                            title = "Local",
                            subtitle = localSubtitle,
                            selected = isOfflineSel,
                            onClick = { onSelectProvider(MLKIT_OFFLINE_PROVIDER_ID) },
                            modifier = Modifier.weight(1f).testTag("translator_provider_mlkit")
                        )
                        EngineChoiceTile(
                            title = "Gemini",
                            subtitle = "Con API",
                            selected = isGeminiSel,
                            onClick = { onSelectProvider(GEMINI_BUILTIN_PROVIDER_ID) },
                            modifier = Modifier.weight(1f).testTag("translator_provider_gemini")
                        )
                    }

                    when {
                        isFreeSel -> {
                            Text(
                                text = "Listo sin claves ni cuentas. Sujeto a límites de frecuencia y tamaño por bloque en línea.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        isOfflineSel -> {
                            Text(
                                text = if (activeLocalReady) {
                                    "Usa ${activeLocalSpec!!.shortName} directamente en tu dispositivo, sin internet."
                                } else {
                                    "Traduce sin internet con ML Kit nativo o descarga un modelo IA de texto para mejor contexto."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                            OutlinedButton(
                                onClick = {
                                    modelsSubTab = 0
                                    subTab = 2
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Download, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Descargar o cambiar modelo IA", color = kuro.accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        isGeminiSel -> {
                            val needsKey = providerAvailability == ProviderAvailabilityState.MISSING_KEY
                            Text(
                                text = if (needsKey) {
                                    "Activa el modo avanzado abajo para añadir tu clave API de Gemini."
                                } else {
                                    "Traducción de mayor calidad con mejor comprensión de diálogos y contexto entre páginas."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (needsKey) kuro.warning else kuro.textMuted
                            )
                        }
                        !activeProvider.isBuiltIn -> {
                            Text(
                                text = "Proveedor externo activo: ${activeProvider.name}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.accent
                            )
                        }
                    }

                    HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

                    TranslatorSwitchRow(
                        title = "Modo avanzado (APIs y modelos)",
                        subtitle = "Opcional: añade proveedores OpenAI, Gemini o endpoints REST propios.",
                        checked = settings.mangaTranslationAdvancedUi,
                        onCheckedChange = { adv ->
                            onUpdateReaderSettings { it.copy(mangaTranslationAdvancedUi = adv) }
                        },
                        testTag = "manga_translator_advanced_toggle"
                    )
                }

                AnimatedVisibility(visible = settings.mangaTranslationAdvancedUi) {
                    TranslatorCard(borderColor = kuro.accent.copy(alpha = 0.4f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Configuración avanzada",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            TextButton(onClick = { showApiExplainer = !showApiExplainer }) {
                                Icon(Icons.Default.HelpOutline, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("¿Qué es una API?", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        AnimatedVisibility(visible = showApiExplainer) {
                            Text(
                                text = "Una API permite usar servicios externos con tu propia clave si buscas otros modelos o mayores límites. No es obligatoria para usar Kuro.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }

                        if (activeProvider.format != TranslationApiFormat.FREE_BUILTIN &&
                            activeProvider.format != TranslationApiFormat.MLKIT_OFFLINE
                        ) {
                            OutlinedTextField(
                                value = manualModelDraft,
                                onValueChange = { raw ->
                                    manualModelDraft = raw
                                    onUpdateReaderSettings {
                                        it.copy(
                                            mangaTranslationModelOverride = raw.trim(),
                                            mangaTranslationGeminiModel = raw.trim()
                                        )
                                    }
                                },
                                label = { Text("Modelo manual para este lector (opcional)") },
                                placeholder = { Text(activeProvider.modelId.ifBlank { "Escribe el ID exacto del modelo" }) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("manga_manual_model_input")
                            )
                        }

                        Button(
                            onClick = { showProviderManager = true },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("manga_open_provider_manager_button")
                        ) {
                            Icon(Icons.Default.Tune, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Gestionar proveedores y APIs (${mergedProviders.size})")
                        }
                    }
                }
            }

            // MINI-SECTION 1: IDIOMAS
            1 -> {
                TranslatorCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Idioma de origen",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            if (!progress.detectedChapterLanguage.isNullOrBlank() && settings.mangaTranslationSourceLang == "auto") {
                                Text(
                                    text = "Detectado: ${MangaTranslationCatalog.labelForCode(progress.detectedChapterLanguage)}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.accent
                                )
                            }
                        }
                        TextButton(onClick = { showAllSourceLangs = !showAllSourceLangs }) {
                            Text(if (showAllSourceLangs) "Ver principales" else "Ver todos (${allLanguages.size})", color = kuro.accent)
                        }
                    }
                    val sourceChoices = remember(allLanguages, showAllSourceLangs, settings.mangaTranslationSourceLang) {
                        if (showAllSourceLangs) allLanguages else allLanguages.filter {
                            it.isCommonMangaLanguage || it.code == settings.mangaTranslationSourceLang
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LangChoiceChip(
                            label = "Detectar (Auto)",
                            selected = settings.mangaTranslationSourceLang == "auto",
                            onClick = { onUpdateReaderSettings { it.copy(mangaTranslationSourceLang = "auto") } }
                        )
                        sourceChoices.forEach { lang ->
                            LangChoiceChip(
                                label = lang.labelEs,
                                selected = settings.mangaTranslationSourceLang == lang.code,
                                onClick = { onUpdateReaderSettings { it.copy(mangaTranslationSourceLang = lang.code) } }
                            )
                        }
                    }
                }

                TranslatorCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Idioma de destino",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        TextButton(onClick = { showAllTargetLangs = !showAllTargetLangs }) {
                            Text(if (showAllTargetLangs) "Ver principales" else "Ver todos (${allLanguages.size})", color = kuro.accent)
                        }
                    }
                    val targetChoices = remember(allLanguages, showAllTargetLangs, settings.mangaTranslationTargetLang) {
                        if (showAllTargetLangs) allLanguages else allLanguages.filter {
                            it.isCommonMangaLanguage || it.code == settings.mangaTranslationTargetLang
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        targetChoices.forEach { lang ->
                            LangChoiceChip(
                                label = lang.labelEs,
                                selected = settings.mangaTranslationTargetLang == lang.code,
                                onClick = { onUpdateReaderSettings { it.copy(mangaTranslationTargetLang = lang.code) } }
                            )
                        }
                    }
                }
            }

            // MINI-SECTION 2: MODELOS OFFLINE
            2 -> {
                if (activeProvider.id != MLKIT_OFFLINE_PROVIDER_ID) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(kuro.accentSubtle)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Activa el motor Local para traducir sin internet.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textPrimary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        TextButton(
                            onClick = { onSelectProvider(MLKIT_OFFLINE_PROVIDER_ID) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Activar Local", color = kuro.accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // 2-pill switcher: Local AI Models vs ML Kit Language Packs
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(11.dp))
                        .padding(4.dp)
                ) {
                    listOf(
                        0 to "Modelos IA ($readyLocalProseCount)",
                        1 to "Idiomas ML Kit ($downloadedMlKitCount)"
                    ).forEach { (idx, label) ->
                        val sel = modelsSubTab == idx
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) kuro.accent else Color.Transparent)
                                .clickable { modelsSubTab = idx }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (modelsSubTab == 0) {
                    LocalProseModelsSection(
                        downloadStates = localProseStates,
                        activeModelId = activeLocalProseModelId,
                        autoFallbackEnabled = localProseAutoFallback,
                        preferGpuBackend = localProsePreferGpu,
                        deviceSnapshot = deviceSnapshot,
                        selectedSourceLang = settings.mangaTranslationSourceLang,
                        selectedTargetLang = settings.mangaTranslationTargetLang,
                        onSelectModel = onSelectLocalProseModel,
                        onDownloadModel = onDownloadLocalProseModel,
                        onCancelDownload = onCancelLocalProseDownload,
                        onDeleteModel = onDeleteLocalProseModel,
                        onToggleAutoFallback = onToggleLocalProseAutoFallback,
                        onTogglePreferGpu = onToggleLocalProsePreferGpu
                    )
                } else {
                    TranslatorCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Paquetes de idioma (ML Kit)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = "Ligeros (~30 MB cada uno) para modo sin conexión o respaldo rápido.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                            }
                            IconButton(onClick = onRefreshModels) {
                                Icon(Icons.Default.Refresh, "Actualizar paquetes", tint = kuro.accent)
                            }
                        }

                        val relevantModelCodes = remember(
                            settings.mangaTranslationSourceLang,
                            settings.mangaTranslationTargetLang,
                            progress.detectedChapterLanguage,
                            showAllMlModels,
                            modelStatuses
                        ) {
                            val priority = linkedSetOf<String>()
                            MangaTranslationCatalog.normalizeMlKitCode(settings.mangaTranslationTargetLang)?.let { priority.add(it) }
                            MangaTranslationCatalog.normalizeMlKitCode(settings.mangaTranslationSourceLang)?.let { priority.add(it) }
                            MangaTranslationCatalog.normalizeMlKitCode(progress.detectedChapterLanguage)?.let { priority.add(it) }
                            MangaTranslationCatalog.POPULAR_MANGA_LANGUAGES.forEach { priority.add(it.code) }
                            modelStatuses.values.filter { it.isDownloaded || it.isDownloading }.forEach { priority.add(it.code) }
                            if (showAllMlModels) {
                                allLanguages.forEach { priority.add(it.code) }
                            }
                            priority.toList()
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            relevantModelCodes.forEach { code ->
                                val status = modelStatuses[code] ?: LanguageModelStatus(
                                    code = code,
                                    labelEs = MangaTranslationCatalog.labelForCode(code)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgCard)
                                        .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = status.labelEs,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = when {
                                                status.isDownloading -> "Descargando..."
                                                status.isDownloaded -> "Descargado"
                                                !status.error.isNullOrBlank() -> status.error
                                                else -> "Disponible (~30 MB)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                status.isDownloading -> kuro.accent
                                                status.isDownloaded -> Color(0xFF10B981)
                                                !status.error.isNullOrBlank() -> kuro.danger
                                                else -> kuro.textMuted
                                            }
                                        )
                                    }
                                    when {
                                        status.isDownloading -> {
                                            CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                        }
                                        status.isDownloaded -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.CheckCircle, "Descargado", tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                                                if (code != settings.mangaTranslationTargetLang && code != settings.mangaTranslationSourceLang) {
                                                    IconButton(onClick = { onDeleteModel(code) }) {
                                                        Icon(Icons.Default.DeleteOutline, "Eliminar modelo", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        }
                                        else -> {
                                            OutlinedButton(
                                                onClick = { onDownloadModel(code) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.heightIn(min = 36.dp)
                                            ) {
                                                Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text("Descargar", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = { showAllMlModels = !showAllMlModels },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = if (showAllMlModels) "Mostrar menos idiomas" else "Ver todos los idiomas (${allLanguages.size})",
                                color = kuro.accent
                            )
                        }
                    }
                }
            }

            // MINI-SECTION 3: LECTURA IA
            3 -> {
                val activeMergeMode = MangaBubbleMergeMode.fromSetting(
                    settings.mangaTranslationBubbleMergeMode,
                    settings.mangaTranslationStrictBubbleSplit
                )

                TranslatorCard {
                    Text(
                        text = "Bloques por lectura de la IA",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            16 to "16",
                            32 to "32",
                            60 to "60",
                            120 to "120"
                        ).forEach { (count, lbl) ->
                            val isRec = count == 32
                            val sel = settings.mangaTranslationBlocksPerBatch == count
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                    .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUpdateReaderSettings { it.copy(mangaTranslationBlocksPerBatch = count) }
                                    }
                                    .padding(vertical = 7.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = lbl,
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) kuro.accent else kuro.textPrimary
                                )
                                Text(
                                    text = if (isRec) "Rec." else "bloques",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) kuro.accent else kuro.textMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = "Más bloques juntos ayudan a que la IA entienda el diálogo completo y mantenga coherencia entre burbujas. En modelos locales y el motor gratuito el tamaño se ajusta a su límite seguro.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )

                    HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

                    Text(
                        text = "Agrupación de burbujas",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        MangaBubbleMergeMode.entries.forEach { mode ->
                            LangChoiceChip(
                                label = mode.labelEs,
                                selected = activeMergeMode == mode,
                                onClick = {
                                    onUpdateReaderSettings {
                                        it.copy(
                                            mangaTranslationBubbleMergeMode = mode.id,
                                            mangaTranslationStrictBubbleSplit = mode == MangaBubbleMergeMode.STRICT
                                        )
                                    }
                                }
                            )
                        }
                    }
                    Text(
                        text = activeMergeMode.summaryEs,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }

                TranslatorCard {
                    Text(
                        text = "Contexto y flujo",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    TranslatorSwitchRow(
                        title = "Contexto entre páginas",
                        subtitle = "Comparte las últimas líneas de la página anterior como referencia para evitar cambios de tono o género.",
                        checked = settings.mangaTranslationContextPages,
                        onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationContextPages = v) } }
                    )
                    TranslatorSwitchRow(
                        title = "Traducir todo el capítulo automáticamente",
                        subtitle = "Prioriza la página visible y preprocesa las siguientes del capítulo.",
                        checked = settings.mangaTranslationAutoEnabled,
                        onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationAutoEnabled = v) } }
                    )
                    TranslatorSwitchRow(
                        title = "Incluir onomatopeyas y texto libre",
                        subtitle = "Detecta SFX y rótulos fuera de bocadillos.",
                        checked = settings.mangaTranslationTranslateSfx,
                        onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationTranslateSfx = v) } }
                    )
                    TranslatorSwitchRow(
                        title = "Respaldo sin conexión",
                        subtitle = "Si el servicio en línea falla, usa tu modelo IA local o paquetes ML Kit descargados.",
                        checked = settings.mangaTranslationFallbackOffline,
                        onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationFallbackOffline = v) } }
                    )
                    OutlinedButton(
                        onClick = onReprocessChapter,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reanalizar y volver a traducir capítulo", color = kuro.textPrimary)
                    }
                }
            }

            // MINI-SECTION 4: ESTILO
            4 -> {
                // Live Mini Bubble Preview inside Estilo
                MangaBubbleStylePreviewCard(
                    settings = settings,
                    activePresentationKey = activePresentationKey
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = "Toca cualquier burbuja traducida para editarla.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    TextButton(
                        onClick = {
                            onUpdateReaderSettings { cur ->
                                cur.copy(
                                    mangaTranslationFontScale = 1.0f,
                                    mangaTranslationColorMode = "auto",
                                    mangaTranslationPresentation = "solid_box",
                                    mangaTranslationFontFamily = "default",
                                    mangaTranslationFontWeight = "default",
                                    mangaTranslationTextAlign = "center",
                                    mangaTranslationLineHeightMult = 1.25f,
                                    mangaTranslationAutoFit = true,
                                    mangaTranslationFixedFontSp = 12f,
                                    mangaTranslationTextColorHex = "",
                                    mangaTranslationBgColorHex = "",
                                    mangaTranslationBgOpacity = -1f,
                                    mangaTranslationInnerPaddingDp = 3.0f,
                                    mangaTranslationVerticalPos = "center"
                                )
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.RestartAlt, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restaurar", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                    }
                }

                CollapsibleStyleCard(
                    title = "Texto y tamaño",
                    summary = if (settings.mangaTranslationAutoFit) {
                        "Auto · ${(settings.mangaTranslationFontScale * 100).roundToInt()}%"
                    } else {
                        "Fijo · ${String.format(Locale.US, "%.0f", settings.mangaTranslationFixedFontSp.coerceIn(7f, 24f))} sp"
                    },
                    icon = Icons.Default.TextFields,
                    expanded = styleTextExpanded,
                    onToggle = { styleTextExpanded = !styleTextExpanded }
                ) {
                    TranslatorSwitchRow(
                        title = "Ajuste automático a la burbuja",
                        subtitle = "Adapta cada texto a su globo (desactívalo para tamaño fijo).",
                        checked = settings.mangaTranslationAutoFit,
                        onCheckedChange = { fit -> onUpdateReaderSettings { it.copy(mangaTranslationAutoFit = fit) } }
                    )

                    if (settings.mangaTranslationAutoFit) {
                        TranslatorSliderHeader(
                            label = "Escala de texto",
                            valueLabel = "${(settings.mangaTranslationFontScale * 100).roundToInt()}%"
                        )
                        Slider(
                            value = settings.mangaTranslationFontScale.coerceIn(0.75f, 1.45f),
                            onValueChange = { scale ->
                                onUpdateReaderSettings { it.copy(mangaTranslationFontScale = scale.coerceIn(0.75f, 1.45f)) }
                            },
                            valueRange = 0.75f..1.45f,
                            colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                        )
                    } else {
                        val effSp = settings.mangaTranslationFixedFontSp.coerceIn(7f, 24f) *
                            settings.mangaTranslationFontScale.coerceIn(0.75f, 1.45f)
                        TranslatorSliderHeader(
                            label = "Tamaño fijo",
                            valueLabel = "${String.format(Locale.US, "%.1f", effSp)} sp"
                        )
                        Slider(
                            value = settings.mangaTranslationFixedFontSp.coerceIn(7f, 24f),
                            onValueChange = { spVal ->
                                onUpdateReaderSettings { it.copy(mangaTranslationFixedFontSp = spVal.coerceIn(7f, 24f)) }
                            },
                            valueRange = 7f..24f,
                            colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                        )
                    }

                    Text("Tipo de fuente", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "default" to "Predeterminada",
                            "sans" to "Sans Serif",
                            "serif" to "Serif",
                            "mono" to "Monoespacio"
                        ).forEach { (key, lbl) ->
                            LangChoiceChip(
                                label = lbl,
                                selected = settings.mangaTranslationFontFamily == key,
                                onClick = { onUpdateReaderSettings { it.copy(mangaTranslationFontFamily = key) } }
                            )
                        }
                    }

                    Text("Grosor de letra", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "default" to "Automático",
                            "normal" to "Normal",
                            "medium" to "Medio",
                            "semibold" to "Seminegrita",
                            "bold" to "Negrita"
                        ).forEach { (key, lbl) ->
                            LangChoiceChip(
                                label = lbl,
                                selected = settings.mangaTranslationFontWeight == key,
                                onClick = { onUpdateReaderSettings { it.copy(mangaTranslationFontWeight = key) } }
                            )
                        }
                    }
                }

                CollapsibleStyleCard(
                    title = "Alineación y espaciado",
                    summary = "${String.format(Locale.US, "%.2fx", settings.mangaTranslationLineHeightMult.coerceIn(1.0f, 1.6f))} · ${String.format(Locale.US, "%.0f", settings.mangaTranslationInnerPaddingDp.coerceIn(0f, 10f))} dp",
                    icon = Icons.Default.Subtitles,
                    expanded = styleLayoutExpanded,
                    onToggle = { styleLayoutExpanded = !styleLayoutExpanded }
                ) {
                    Text("Alineación del texto", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "left" to "Izquierda",
                            "center" to "Centrado",
                            "right" to "Derecha"
                        ).forEach { (key, lbl) ->
                            LangChoiceChip(
                                label = lbl,
                                selected = settings.mangaTranslationTextAlign == key,
                                onClick = { onUpdateReaderSettings { it.copy(mangaTranslationTextAlign = key) } }
                            )
                        }
                    }

                    Text("Posición dentro de la burbuja", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "top" to "Arriba",
                            "center" to "Centro",
                            "bottom" to "Abajo"
                        ).forEach { (key, lbl) ->
                            LangChoiceChip(
                                label = lbl,
                                selected = settings.mangaTranslationVerticalPos == key,
                                onClick = { onUpdateReaderSettings { it.copy(mangaTranslationVerticalPos = key) } }
                            )
                        }
                    }

                    TranslatorSliderHeader(
                        label = "Interlineado",
                        valueLabel = String.format(Locale.US, "%.2fx", settings.mangaTranslationLineHeightMult.coerceIn(1.0f, 1.6f))
                    )
                    Slider(
                        value = settings.mangaTranslationLineHeightMult.coerceIn(1.0f, 1.6f),
                        onValueChange = { lh ->
                            onUpdateReaderSettings { it.copy(mangaTranslationLineHeightMult = lh.coerceIn(1.0f, 1.6f)) }
                        },
                        valueRange = 1.0f..1.6f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    TranslatorSliderHeader(
                        label = "Márgenes internos",
                        valueLabel = "${String.format(Locale.US, "%.1f", settings.mangaTranslationInnerPaddingDp.coerceIn(0f, 10f))} dp"
                    )
                    Slider(
                        value = settings.mangaTranslationInnerPaddingDp.coerceIn(0f, 10f),
                        onValueChange = { pad ->
                            onUpdateReaderSettings { it.copy(mangaTranslationInnerPaddingDp = pad.coerceIn(0f, 10f)) }
                        },
                        valueRange = 0f..10f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )
                }

                CollapsibleStyleCard(
                    title = "Colores y fondo",
                    summary = when (settings.mangaTranslationColorMode) {
                        "light_box" -> "Fondo blanco"
                        "dark_box" -> "Fondo oscuro"
                        "violet_accent" -> "Violeta"
                        "custom" -> "Personalizado"
                        else -> "Automático"
                    },
                    icon = Icons.Default.Palette,
                    expanded = styleColorsExpanded,
                    onToggle = { styleColorsExpanded = !styleColorsExpanded }
                ) {
                    Text("Color de burbuja y texto", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            Triple("auto", "Automático", Color(0xFF8B8E98)),
                            Triple("light_box", "Blanco", Color(0xFFFFFFFF)),
                            Triple("dark_box", "Oscuro", Color(0xFF17171F)),
                            Triple("violet_accent", "Violeta", Color(0xFF7C3AED)),
                            Triple("custom", "Personalizado", parseHexColor(settings.mangaTranslationBgColorHex.ifBlank { "#3B82F6" }, kuro.accent))
                        ).forEach { (key, lbl, swatch) ->
                            val sel = settings.mangaTranslationColorMode == key
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                    .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateReaderSettings { it.copy(mangaTranslationColorMode = key) } }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(1.dp, kuro.border, CircleShape)
                                )
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) kuro.accent else kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = settings.mangaTranslationColorMode == "custom") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            var textHexDraft by remember(settings.mangaTranslationTextColorHex) {
                                mutableStateOf(settings.mangaTranslationTextColorHex.ifBlank { "#111116" })
                            }
                            var bgHexDraft by remember(settings.mangaTranslationBgColorHex) {
                                mutableStateOf(settings.mangaTranslationBgColorHex.ifBlank { "#FFFFFF" })
                            }
                            Text("Color rápido de texto", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("#111116" to "Negro", "#FFFFFF" to "Blanco", "#FEF08A" to "Crema", "#C4B5FD" to "Lavanda", "#38BDF8" to "Cian").forEach { (hex, lbl) ->
                                    val sel = settings.mangaTranslationTextColorHex.equals(hex, ignoreCase = true)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                            .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                            .clickable {
                                                textHexDraft = hex
                                                onUpdateReaderSettings { it.copy(mangaTranslationTextColorHex = hex) }
                                            }
                                            .padding(horizontal = 9.dp, vertical = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(parseHexColor(hex, Color.Black))
                                                .border(1.dp, kuro.border, CircleShape)
                                        )
                                        Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = textHexDraft,
                                onValueChange = { hex ->
                                    textHexDraft = hex
                                    if (hex.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                        onUpdateReaderSettings { it.copy(mangaTranslationTextColorHex = hex) }
                                    }
                                },
                                label = { Text("Color texto (#HEX)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text("Color rápido de fondo", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("#FFFFFF" to "Blanco", "#13131A" to "Oscuro", "#1F1633" to "Violeta", "#FEF9C3" to "Marfil", "#0F172A" to "Marino").forEach { (hex, lbl) ->
                                    val sel = settings.mangaTranslationBgColorHex.equals(hex, ignoreCase = true)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                            .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                            .clickable {
                                                bgHexDraft = hex
                                                onUpdateReaderSettings { it.copy(mangaTranslationBgColorHex = hex) }
                                            }
                                            .padding(horizontal = 9.dp, vertical = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(parseHexColor(hex, Color.White))
                                                .border(1.dp, kuro.border, CircleShape)
                                        )
                                        Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = bgHexDraft,
                                onValueChange = { hex ->
                                    bgHexDraft = hex
                                    if (hex.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                        onUpdateReaderSettings { it.copy(mangaTranslationBgColorHex = hex) }
                                    }
                                },
                                label = { Text("Color fondo (#HEX)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val opLabel = if (settings.mangaTranslationBgOpacity < 0f) {
                            "Auto"
                        } else {
                            "${(settings.mangaTranslationBgOpacity.coerceIn(0f, 1f) * 100).roundToInt()}%"
                        }
                        TranslatorSliderHeader(
                            label = "Opacidad de fondo",
                            valueLabel = opLabel,
                            modifier = Modifier.weight(1f)
                        )
                        if (settings.mangaTranslationBgOpacity >= 0f) {
                            TextButton(onClick = { onUpdateReaderSettings { it.copy(mangaTranslationBgOpacity = -1f) } }) {
                                Text("Auto", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Slider(
                        value = if (settings.mangaTranslationBgOpacity < 0f) 1.0f else settings.mangaTranslationBgOpacity.coerceIn(0f, 1f),
                        onValueChange = { op ->
                            onUpdateReaderSettings { it.copy(mangaTranslationBgOpacity = op.coerceIn(0f, 1f)) }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )
                    Text(
                        text = "El modo Sólido / Difuminado / Experimental siempre está disponible arriba.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
            }

            // MINI-SECTION 5: CACHÉ
            5 -> {
                TranslatorCard {
                    TranslatorSwitchRow(
                        title = "Guardar traducciones en caché",
                        subtitle = "Guarda únicamente textos, IDs y coordenadas por idioma sin duplicar imágenes.",
                        checked = settings.mangaTranslationOfflineCacheEnabled,
                        onCheckedChange = { v ->
                            onUpdateReaderSettings { it.copy(mangaTranslationOfflineCacheEnabled = v) }
                        },
                        testTag = "manga_offline_cache_toggle"
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.bgCard)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Storage, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Column {
                                Text(
                                    text = "Espacio en caché: ${formatByteSize(cacheInventory.totalBytes)}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = "${cacheInventory.mangas.size} manga(s) · ${cacheInventory.totalChapters} cap. · ${cacheInventory.totalPages} págs.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                            }
                        }
                        if (cacheInventory.totalChapters > 0) {
                            TextButton(onClick = { confirmClearCache = true }) {
                                Icon(Icons.Default.DeleteSweep, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Borrar toda", color = kuro.danger, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (cacheInventory.mangas.isNotEmpty()) {
                        cacheInventory.mangas.forEach { mangaEntry ->
                            val expanded = mangaEntry.mangaId in expandedMangaIds
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            expandedMangaIds = if (expanded) {
                                                expandedMangaIds - mangaEntry.mangaId
                                            } else {
                                                expandedMangaIds + mangaEntry.mangaId
                                            }
                                        }
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = mangaEntry.mangaTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${mangaEntry.chapters.size} capítulo(s) · ${formatByteSize(mangaEntry.totalSizeBytes)}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteMangaCache(mangaEntry.mangaId) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, "Borrar caché del manga", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    }
                                }

                                if (expanded) {
                                    mangaEntry.chapters.forEach { ch ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(kuro.bgElevated)
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${ch.chapterTitle} · ${MangaTranslationCatalog.labelForCode(ch.targetLang)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${ch.cachedPageCount} págs. · ${formatByteSize(ch.sizeBytes)}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textMuted
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteChapterCache(ch.mangaId, ch.chapterKey, ch.targetLang) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.DeleteOutline, "Borrar capítulo en caché", tint = kuro.danger, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Todavía no hay capítulos guardados en caché.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
            }
        }
    }

    if (showProviderManager) {
        TranslationProviderManagerSheet(
            providers = mergedProviders,
            mangaProviderId = activeProvider.id,
            bookProviderId = activeProvider.id,
            moduleScope = ProviderModuleTarget.MANGA,
            credentialStore = credentialStore,
            onSelectMangaProvider = onSelectProvider,
            onSelectBookProvider = {},
            onSaveProvider = onSaveProvider,
            onDeleteProvider = onDeleteProvider,
            onDismiss = { showProviderManager = false }
        )
    }

    if (confirmClearCache) {
        AlertDialog(
            onDismissRequest = { confirmClearCache = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Vaciar toda la caché?", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se eliminarán todas las traducciones guardadas (${formatByteSize(cacheInventory.totalBytes)}). Las imágenes originales de tus mangas no se verán afectadas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllCache()
                        confirmClearCache = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Vaciar caché") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearCache = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun TranslatorCard(
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(kuro.bgElevated)
            .border(1.dp, borderColor ?: kuro.border, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        content = content
    )
}

@Composable
private fun PresentationModeTile(
    modeKey: String,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val borderColor = if (selected) kuro.accent else kuro.border
    val bgColor = if (selected) kuro.accentSubtle else kuro.bgCard

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(if (selected) 1.75.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF2B2D38), Color(0xFF45495B))
                    )
                )
        ) {
            // Subtle halftone panel lines
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.14f))
            )
            when (modeKey) {
                "solid_box" -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.White)
                            .border(0.75.dp, Color(0xFFCBD5E1), RoundedCornerShape(5.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Aa",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827)
                        )
                    }
                }
                "blurred_bg" -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.88f),
                                        Color.White.copy(alpha = 0.35f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Aa",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827)
                        )
                    }
                }
                else -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.92f),
                                        Color(0xFFDDD6FE).copy(alpha = 0.42f),
                                        Color.Transparent
                                    )
                                )
                            )
                    ) {
                        Text(
                            text = "Aa",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF1E1B4B)
                        )
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = kuro.accent,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 4.dp, bottom = 3.dp)
                                .size(11.dp)
                        )
                    }
                }
            }
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(kuro.accent)
                ) {
                    Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) kuro.accent else kuro.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = if (selected) kuro.accent.copy(alpha = 0.85f) else kuro.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MangaBubbleStylePreviewCard(
    settings: ReaderSettings,
    activePresentationKey: String
) {
    val kuro = LocalKuroColors.current
    val previewFontFamily = when (settings.mangaTranslationFontFamily) {
        "sans" -> FontFamily.SansSerif
        "serif" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        else -> FontFamily.Default
    }
    val previewFontWeight = when (settings.mangaTranslationFontWeight) {
        "normal" -> FontWeight.Normal
        "medium" -> FontWeight.Medium
        "semibold" -> FontWeight.SemiBold
        "bold" -> FontWeight.Bold
        else -> FontWeight.SemiBold
    }
    val previewAlign = when (settings.mangaTranslationTextAlign) {
        "left" -> TextAlign.Start
        "right" -> TextAlign.End
        else -> TextAlign.Center
    }
    val previewVertical = when (settings.mangaTranslationVerticalPos) {
        "top" -> Alignment.TopCenter
        "bottom" -> Alignment.BottomCenter
        else -> Alignment.Center
    }
    val baseBg = when (settings.mangaTranslationColorMode) {
        "dark_box" -> Color(0xFF15151E)
        "violet_accent" -> Color(0xFF2E1065)
        "custom" -> parseHexColor(settings.mangaTranslationBgColorHex.ifBlank { "#FFFFFF" }, Color.White)
        else -> Color.White
    }
    val textColor = when (settings.mangaTranslationColorMode) {
        "dark_box" -> Color(0xFFF8FAFC)
        "violet_accent" -> Color(0xFFEDE9FE)
        "custom" -> parseHexColor(settings.mangaTranslationTextColorHex.ifBlank { "#111116" }, Color(0xFF111116))
        else -> Color(0xFF111116)
    }
    val alpha = if (settings.mangaTranslationBgOpacity < 0f) {
        if (activePresentationKey == "solid_box") 0.96f else 0.86f
    } else {
        settings.mangaTranslationBgOpacity.coerceIn(0f, 1f)
    }
    val effScale = settings.mangaTranslationFontScale.coerceIn(0.75f, 1.45f)
    val previewSp = (if (settings.mangaTranslationAutoFit) 12f * effScale else settings.mangaTranslationFixedFontSp.coerceIn(7f, 24f) * effScale).coerceIn(9f, 20f)
    val innerPad = settings.mangaTranslationInnerPaddingDp.coerceIn(0f, 10f)

    Box(
        contentAlignment = previewVertical,
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(listOf(Color(0xFF2A2D39), Color(0xFF1B1E28), Color(0xFF343849)))
            )
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        val bubbleBgModifier = when (activePresentationKey) {
            "experimental" -> Modifier.background(
                Brush.radialGradient(
                    listOf(baseBg.copy(alpha = alpha), baseBg.copy(alpha = alpha * 0.58f), Color.Transparent)
                ),
                RoundedCornerShape(14.dp)
            )
            "blurred_bg" -> Modifier.background(
                baseBg.copy(alpha = (alpha * 0.8f).coerceIn(0f, 1f)),
                RoundedCornerShape(12.dp)
            )
            else -> Modifier
                .background(baseBg.copy(alpha = alpha), RoundedCornerShape(8.dp))
                .border(1.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = bubbleBgModifier
                .fillMaxWidth(0.84f)
                .padding(horizontal = (8f + innerPad).dp, vertical = (4f + innerPad * 0.5f).dp)
        ) {
            Text(
                text = "¡Vista previa de tu burbuja traducida!",
                color = textColor,
                fontFamily = previewFontFamily,
                fontWeight = previewFontWeight,
                fontSize = previewSp.sp,
                lineHeight = (previewSp * settings.mangaTranslationLineHeightMult.coerceIn(1.0f, 1.6f)).sp,
                textAlign = previewAlign,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            text = "VISTA PREVIA",
            fontFamily = KuroMonoFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.align(Alignment.TopStart)
        )
    }
}

@Composable
private fun TranslatorSliderHeader(
    label: String,
    valueLabel: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(kuro.bgCard)
                .border(1.dp, kuro.border, RoundedCornerShape(7.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = valueLabel,
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = kuro.accent
            )
        }
    }
}

@Composable
private fun EngineChoiceTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Box(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        if (selected) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(kuro.accent)
            ) {
                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(9.dp))
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) kuro.accent else kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) kuro.accent.copy(alpha = 0.85f) else kuro.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CollapsibleStyleCard(
    title: String,
    summary: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(kuro.bgElevated)
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(kuro.accentSubtle)
                ) {
                    Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    if (!expanded) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = kuro.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                content = content
            )
        }
    }
}

@Composable
private fun TranslatorSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = kuro.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }
}

@Composable
private fun LangChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
            .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
