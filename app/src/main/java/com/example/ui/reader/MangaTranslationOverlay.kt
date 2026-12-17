package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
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
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.ReaderSettings
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.ChapterTranslationProgress
import com.example.data.reader.LanguageModelStatus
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
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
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
    val fontSizeSp: Float
)

@Composable
fun MangaPageTranslationOverlay(
    pageResult: PageTranslationResult?,
    containerSize: IntSize,
    bitmapWidth: Int,
    bitmapHeight: Int,
    contentScale: ContentScale,
    fontScale: Float = 1.0f,
    colorMode: String = "auto",
    presentation: String = "soft_blend",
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

    val renderItems = remember(
        pageResult,
        bounds,
        colorMode,
        clampedFontScale,
        clampedLineHeightMult,
        clampedInnerPaddingDp,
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
            val padPx = with(density) { clampedInnerPaddingDp.dp.toPx() }
            val boundsRight = bounds.leftPx + bounds.widthPx
            val boundsBottom = bounds.topPx + bounds.heightPx

            blocks.map { block ->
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

                val cleanL = (bounds.leftPx + block.cleanLeft * bounds.widthPx).coerceIn(bounds.leftPx, boundsRight - 4f)
                val cleanT = (bounds.topPx + block.cleanTop * bounds.heightPx).coerceIn(bounds.topPx, boundsBottom - 4f)
                val cleanR = (bounds.leftPx + block.cleanRight * bounds.widthPx).coerceIn(cleanL + 4f, boundsRight)
                val cleanB = (bounds.topPx + block.cleanBottom * bounds.heightPx).coerceIn(cleanT + 4f, boundsBottom)
                val cleanRect = OverlayLayoutRect(cleanL, cleanT, cleanR, cleanB)

                val origL = bounds.leftPx + block.normLeft * bounds.widthPx
                val origT = bounds.topPx + block.normTop * bounds.heightPx
                val origR = bounds.leftPx + block.normRight * bounds.widthPx
                val origB = bounds.topPx + block.normBottom * bounds.heightPx
                val origW = (origR - origL).coerceAtLeast(8f)
                val origH = (origB - origT).coerceAtLeast(8f)

                // EXACT geometric center of the original dialogue text: NEVER shifted sideways
                val centerX = (origL + origR) * 0.5f
                val centerY = (origT + origB) * 0.5f

                val words = block.translatedText.split(Regex("[\\s\\n\r]+")).filter { it.isNotBlank() }

                // Measure the widest individual word at minimum legible scale to guarantee it never splits in half
                val minWordSp = if (autoFit) {
                    (6.5f * clampedFontScale).coerceAtLeast(3.2f)
                } else {
                    (fixedFontSp.coerceIn(7f, 24f) * clampedFontScale).coerceIn(6f, 28f)
                }
                val maxSingleWordWidth = words.maxOfOrNull { word ->
                    textMeasurer.measure(
                        text = word,
                        style = TextStyle(
                            fontSize = minWordSp.sp,
                            fontFamily = resolvedFontFamily,
                            fontWeight = blockFontWeight,
                            hyphens = Hyphens.None
                        )
                    ).size.width
                } ?: 0

                val minRequiredInnerW = max(origW - padPx * 2f, (maxSingleWordWidth + 4).toFloat()).coerceAtLeast(16f)

                // If original text was vertical CJK, adapt width symmetrically around centerX so Spanish horizontal words fit comfortably
                val targetW = if (block.isVerticalRegion && origW < origH * 0.75f) {
                    min(max(minRequiredInnerW + padPx * 2f, origH * 0.80f), bounds.widthPx * 0.45f)
                } else {
                    max(origW, minRequiredInnerW + padPx * 2f)
                }

                val clampedW = targetW.coerceAtMost(bounds.widthPx - 8f)
                val innerW = (clampedW - padPx * 2f).roundToInt().coerceAtLeast(16)
                val preInnerH = (origH - padPx * 2f).roundToInt().coerceAtLeast(14)

                val fitResult = if (autoFit) {
                    computeFittedTextLayout(
                        textMeasurer = textMeasurer,
                        text = block.translatedText,
                        maxWidthPx = innerW,
                        maxHeightPx = preInnerH,
                        fontScale = clampedFontScale,
                        fontFamily = resolvedFontFamily,
                        fontWeight = if (fontWeightKey == "default") FontWeight.SemiBold else blockFontWeight,
                        textAlign = resolvedTextAlign,
                        lineHeightMult = clampedLineHeightMult
                    )
                } else {
                    val manualSp = (fixedFontSp.coerceIn(7f, 24f) * clampedFontScale).coerceIn(6f, 28f)
                    val measured = runCatching {
                        textMeasurer.measure(
                            text = block.translatedText,
                            style = TextStyle(
                                fontSize = manualSp.sp,
                                lineHeight = (manualSp * clampedLineHeightMult).sp,
                                fontFamily = resolvedFontFamily,
                                fontWeight = blockFontWeight,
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
                        measuredHeightPx = measured?.size?.height?.toFloat() ?: preInnerH.toFloat()
                    )
                }

                val neededH = fitResult.measuredHeightPx + padPx * 2f
                val targetH = if (neededH > origH) {
                    min(neededH, max(origH * 1.30f, with(density) { 24.dp.toPx() }))
                } else {
                    origH
                }
                val clampedH = targetH.coerceAtMost(bounds.heightPx - 8f)

                // Anchor box centered STRICTLY on (centerX, centerY) directly over the original text
                val adjL = (centerX - clampedW * 0.5f).coerceIn(bounds.leftPx, (boundsRight - clampedW).coerceAtLeast(bounds.leftPx))
                val adjT = (centerY - clampedH * 0.5f).coerceIn(bounds.topPx, (boundsBottom - clampedH).coerceAtLeast(bounds.topPx))
                val textBox = OverlayLayoutRect(adjL, adjT, adjL + clampedW, adjT + clampedH)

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

                ResolvedOverlayRenderItem(
                    block = block,
                    cleanRect = cleanRect,
                    textRect = textBox,
                    baseBg = baseBg,
                    baseFg = baseFg,
                    borderCol = borderCol,
                    fontSizeSp = fitResult.fontSizeSp
                )
            }
        }
    }

    val effectiveBgAlpha = if (bgOpacity in 0f..1f) {
        bgOpacity
    } else {
        when (presentation) {
            "soft_blur", "translucent" -> 0.85f
            "soft_blend", "inpaint" -> 0.95f
            "solid_box", "outline" -> 1.0f
            else -> 0.95f
        }
    }
    val horizontalPadDp = clampedInnerPaddingDp.dp
    val verticalPadDp = if (kotlin.math.abs(clampedInnerPaddingDp - 3.0f) < 0.05f) {
        2.dp
    } else {
        (clampedInnerPaddingDp * 0.67f).coerceIn(0f, 10f).dp
    }

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        if (renderItems.isNotEmpty()) {
            // LAYER 1: Erase original text cleanly FIRST so NO background patch can ever cover rendered text!
            renderItems.forEach { item ->
                val isSolidBox = presentation == "solid_box" || presentation == "outline"
                val isSoftBlur = presentation == "soft_blur" || presentation == "translucent"
                val shapeCorner = if (item.block.regionType == MangaTextRegionType.NARRATION_BOX) 4.dp else 12.dp

                if (isSolidBox) {
                    val cleanBg = item.baseBg.copy(alpha = effectiveBgAlpha)
                    // Original-text ink erasure patch
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(item.cleanRect.left.roundToInt(), item.cleanRect.top.roundToInt()) }
                            .size(
                                width = with(density) { item.cleanRect.width.toDp() },
                                height = with(density) { item.cleanRect.height.toDp() }
                            )
                            .graphicsLayer { rotationZ = item.block.rotationDeg }
                            .clip(RoundedCornerShape(shapeCorner))
                            .background(cleanBg)
                    )

                    // Safe backdrop under the non-overlapping typesetting zone
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(item.textRect.left.roundToInt(), item.textRect.top.roundToInt()) }
                            .size(
                                width = with(density) { item.textRect.width.toDp() },
                                height = with(density) { item.textRect.height.toDp() }
                            )
                            .graphicsLayer { rotationZ = item.block.rotationDeg }
                            .clip(RoundedCornerShape(shapeCorner))
                            .background(cleanBg)
                    )
                } else if (isSoftBlur) {
                    // Soft blur / diffused feather mask localized tightly on cleanRect
                    val diffuseAlpha = (effectiveBgAlpha * 0.95f).coerceIn(0.15f, 1f)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(item.cleanRect.left.roundToInt(), item.cleanRect.top.roundToInt()) }
                            .size(
                                width = with(density) { item.cleanRect.width.toDp() },
                                height = with(density) { item.cleanRect.height.toDp() }
                            )
                            .graphicsLayer { rotationZ = item.block.rotationDeg }
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        item.baseBg.copy(alpha = diffuseAlpha),
                                        item.baseBg.copy(alpha = diffuseAlpha * 0.85f),
                                        item.baseBg.copy(alpha = diffuseAlpha * 0.35f),
                                        item.baseBg.copy(alpha = 0f)
                                    )
                                )
                            )
                    )
                } else {
                    // "soft_blend" (Google Lens style default):
                    // Organic localized mask covering ONLY the original characters with softened pill/rounded edges and smooth gradient feathering.
                    val blendAlpha = effectiveBgAlpha.coerceIn(0.2f, 1f)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(item.cleanRect.left.roundToInt(), item.cleanRect.top.roundToInt()) }
                            .size(
                                width = with(density) { item.cleanRect.width.toDp() },
                                height = with(density) { item.cleanRect.height.toDp() }
                            )
                            .graphicsLayer { rotationZ = item.block.rotationDeg }
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        item.baseBg.copy(alpha = blendAlpha),
                                        item.baseBg.copy(alpha = blendAlpha * 0.96f),
                                        item.baseBg.copy(alpha = blendAlpha)
                                    )
                                )
                            )
                    )
                }
            }

            // LAYER 2: Render crisp, non-overlapping, auto-fitted translated text strictly ON TOP
            renderItems.forEach { item ->
                val shapeCorner = if (item.block.regionType == MangaTextRegionType.NARRATION_BOX) 4.dp else 8.dp
                val isSolidBox = presentation == "solid_box" || presentation == "outline"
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
                val textShadow = if (!isSolidBox) {
                    Shadow(
                        color = item.baseBg.copy(alpha = 0.95f),
                        offset = Offset.Zero,
                        blurRadius = 6f
                    )
                } else null

                Box(
                    contentAlignment = boxContentAlignment,
                    modifier = Modifier
                        .offset { IntOffset(item.textRect.left.roundToInt(), item.textRect.top.roundToInt()) }
                        .size(
                            width = with(density) { item.textRect.width.toDp() },
                            height = with(density) { item.textRect.height.toDp() }
                        )
                        .graphicsLayer { rotationZ = item.block.rotationDeg }
                        .clip(RoundedCornerShape(shapeCorner))
                        .then(
                            if (borderWidth > 0.dp) {
                                Modifier.border(borderWidth, item.borderCol, RoundedCornerShape(shapeCorner))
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
                        .padding(horizontal = horizontalPadDp, vertical = verticalPadDp)
                ) {
                    Text(
                        text = item.block.translatedText,
                        color = item.baseFg,
                        fontSize = item.fontSizeSp.sp,
                        lineHeight = (item.fontSizeSp * clampedLineHeightMult).sp,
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
    val measuredHeightPx: Float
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
    val words = text.split(Regex("[\\s\\n\r]+")).filter { it.isNotBlank() }
    val baseCandidates = floatArrayOf(
        15.5f, 14.5f, 13.5f, 12.5f, 11.5f, 10.6f, 9.8f, 9.0f, 8.2f, 7.5f, 6.8f, 6.2f, 5.6f, 5.0f, 4.5f, 4.0f, 3.6f, 3.2f, 2.8f
    )
    var fallback: FittedTextResult? = null

    for (rawSp in baseCandidates) {
        val spSize = (rawSp * fontScale).coerceIn(2.8f, 22f)
        val style = TextStyle(
            fontSize = spSize.sp,
            lineHeight = (spSize * lineHeightMult).sp,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            textAlign = textAlign,
            lineBreak = LineBreak.Paragraph,
            hyphens = Hyphens.None
        )

        // Ensure NO single word exceeds maxWidthPx so no word is ever broken across lines
        val maxWordWidth = words.maxOfOrNull { word ->
            textMeasurer.measure(word, style = style).size.width
        } ?: 0

        if (maxWordWidth > maxWidthPx) {
            continue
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
        fallback = FittedTextResult(fontSizeSp = spSize, measuredHeightPx = h)

        if (h <= maxHeightPx &&
            w <= maxWidthPx &&
            !result.hasVisualOverflow &&
            !result.didOverflowHeight &&
            !result.didOverflowWidth
        ) {
            return FittedTextResult(fontSizeSp = spSize, measuredHeightPx = h)
        }
    }

    return fallback ?: FittedTextResult(fontSizeSp = 4.0f * fontScale, measuredHeightPx = maxHeightPx.toFloat())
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
    onReprocessChapter: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val allLanguages = remember { MangaTranslationCatalog.getAllAvailableLanguages() }
    val mergedProviders = remember(providers) {
        SecureTranslationCredentialStore.ensureBuiltInProviders(providers)
    }
    val activeProvider = remember(mergedProviders, settings.mangaTranslationProviderId) {
        SecureTranslationCredentialStore.resolveProvider(mergedProviders, settings.mangaTranslationProviderId)
    }

    var showAllSourceLangs by remember { mutableStateOf(false) }
    var showAllTargetLangs by remember { mutableStateOf(false) }
    var showAllMlModels by remember { mutableStateOf(false) }
    var showProviderManager by remember { mutableStateOf(false) }
    var showApiExplainer by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var expandedMangaIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var manualModelDraft by remember(settings.mangaTranslationModelOverride) {
        mutableStateOf(settings.mangaTranslationModelOverride)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {

        // 1. Built-in Free Status + Simple / Advanced Mode
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Motor de traducción", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                val statusColor = when (providerAvailability) {
                    ProviderAvailabilityState.READY_FREE,
                    ProviderAvailabilityState.READY_EXTERNAL,
                    ProviderAvailabilityState.READY_OFFLINE -> Color(0xFF10B981)
                    ProviderAvailabilityState.MISSING_KEY,
                    ProviderAvailabilityState.MISSING_MODEL,
                    ProviderAvailabilityState.BAD_URL -> kuro.warning
                    ProviderAvailabilityState.NO_INTERNET -> kuro.danger
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        if (providerAvailability == ProviderAvailabilityState.NO_INTERNET) Icons.Default.WifiOff else Icons.Default.Wifi,
                        null,
                        tint = statusColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = providerAvailability.labelEs,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
            }

            // Simple quick selector between Built-in Free & Offline ML Kit (always accessible without technical setup)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val isFreeSel = activeProvider.id == FREE_BUILTIN_PROVIDER_ID
                val isOfflineSel = activeProvider.id == MLKIT_OFFLINE_PROVIDER_ID
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isFreeSel) kuro.accentSubtle else kuro.bgCard)
                        .border(1.dp, if (isFreeSel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                        .clickable { onSelectProvider(FREE_BUILTIN_PROVIDER_ID) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("translator_provider_free")
                ) {
                    Text(
                        text = "Gratuito integrado",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isFreeSel) FontWeight.Bold else FontWeight.Normal,
                        color = if (isFreeSel) kuro.accent else kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isOfflineSel) kuro.accentSubtle else kuro.bgCard)
                        .border(1.dp, if (isOfflineSel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                        .clickable { onSelectProvider(MLKIT_OFFLINE_PROVIDER_ID) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("translator_provider_mlkit")
                ) {
                    Text(
                        text = "ML Kit (Offline)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isOfflineSel) FontWeight.Bold else FontWeight.Normal,
                        color = if (isOfflineSel) kuro.accent else kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (activeProvider.format == TranslationApiFormat.FREE_BUILTIN) {
                Text(
                    text = "Listo sin claves API ni cuentas. Sujeto a límites de frecuencia y tamaño por bloque en línea.",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
            } else if (!activeProvider.isBuiltIn) {
                Text(
                    text = "Proveedor externo activo: ${activeProvider.name}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.accent
                )
            }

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

        // 2. Advanced Mode: Custom API Manager & Manual Model Override (no preset model chips)
        AnimatedVisibility(visible = settings.mangaTranslationAdvancedUi) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Configuración avanzada (opcional)",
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

        // 3. Source & Target Languages
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text("Idioma de origen", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Idioma de destino", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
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

        // 4. Typography, Colors, Opacity, Margins & Bubble Presentation
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tipografía y presentación del traductor",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Toca cualquier burbuja traducida en el manga para editar su texto.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
                TextButton(
                    onClick = {
                        onUpdateReaderSettings { cur ->
                            cur.copy(
                                mangaTranslationFontScale = 1.0f,
                                mangaTranslationColorMode = "auto",
                                mangaTranslationPresentation = "soft_blend",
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
                                mangaTranslationVerticalPos = "center",
                                mangaTranslationAutoEnabled = true,
                                mangaTranslationStrictBubbleSplit = true,
                                mangaTranslationTranslateSfx = true,
                                mangaTranslationFallbackOffline = true
                            )
                        }
                    }
                ) {
                    Icon(Icons.Default.RestartAlt, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Restaurar", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                }
            }

            TranslatorSwitchRow(
                title = "Ajuste automático al tamaño de la burbuja",
                subtitle = "Adapta cada texto a su globo automáticamente (desactívalo para tamaño fijo).",
                checked = settings.mangaTranslationAutoFit,
                onCheckedChange = { fit -> onUpdateReaderSettings { it.copy(mangaTranslationAutoFit = fit) } }
            )

            if (settings.mangaTranslationAutoFit) {
                Text(
                    text = "Escala de texto traducido (${(settings.mangaTranslationFontScale * 100).roundToInt()}%)",
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.textSecondary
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
                val effSp = (settings.mangaTranslationFixedFontSp.coerceIn(7f, 24f) * settings.mangaTranslationFontScale.coerceIn(0.75f, 1.45f))
                Text(
                    text = "Tamaño fijo (${String.format(Locale.US, "%.1f", effSp)} sp)",
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.textSecondary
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

            Text(
                text = "Interlineado (${String.format(Locale.US, "%.2fx", settings.mangaTranslationLineHeightMult.coerceIn(1.0f, 1.6f))})",
                style = MaterialTheme.typography.labelMedium,
                color = kuro.textSecondary
            )
            Slider(
                value = settings.mangaTranslationLineHeightMult.coerceIn(1.0f, 1.6f),
                onValueChange = { lh ->
                    onUpdateReaderSettings { it.copy(mangaTranslationLineHeightMult = lh.coerceIn(1.0f, 1.6f)) }
                },
                valueRange = 1.0f..1.6f,
                colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
            )

            Text(
                text = "Márgenes internos (${String.format(Locale.US, "%.1f", settings.mangaTranslationInnerPaddingDp.coerceIn(0f, 10f))} dp)",
                style = MaterialTheme.typography.labelMedium,
                color = kuro.textSecondary
            )
            Slider(
                value = settings.mangaTranslationInnerPaddingDp.coerceIn(0f, 10f),
                onValueChange = { pad ->
                    onUpdateReaderSettings { it.copy(mangaTranslationInnerPaddingDp = pad.coerceIn(0f, 10f)) }
                },
                valueRange = 0f..10f,
                colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
            )

            Text("Color de burbuja y texto", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    "auto" to "Automático",
                    "light_box" to "Fondo blanco",
                    "dark_box" to "Fondo oscuro",
                    "violet_accent" to "Acento violeta",
                    "custom" to "Personalizado"
                ).forEach { (key, lbl) ->
                    LangChoiceChip(
                        label = lbl,
                        selected = settings.mangaTranslationColorMode == key,
                        onClick = { onUpdateReaderSettings { it.copy(mangaTranslationColorMode = key) } }
                    )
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
                            LangChoiceChip(
                                label = lbl,
                                selected = settings.mangaTranslationTextColorHex.equals(hex, ignoreCase = true),
                                onClick = {
                                    textHexDraft = hex
                                    onUpdateReaderSettings { it.copy(mangaTranslationTextColorHex = hex) }
                                }
                            )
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
                            LangChoiceChip(
                                label = lbl,
                                selected = settings.mangaTranslationBgColorHex.equals(hex, ignoreCase = true),
                                onClick = {
                                    bgHexDraft = hex
                                    onUpdateReaderSettings { it.copy(mangaTranslationBgColorHex = hex) }
                                }
                            )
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

            Text("Presentación superpuesta", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    "soft_blend" to "Integración suave",
                    "soft_blur" to "Difuminado suave",
                    "solid_box" to "Fondo sólido"
                ).forEach { (key, lbl) ->
                    val isSelected = settings.mangaTranslationPresentation == key ||
                        (key == "soft_blend" && settings.mangaTranslationPresentation == "inpaint") ||
                        (key == "soft_blur" && settings.mangaTranslationPresentation == "translucent") ||
                        (key == "solid_box" && settings.mangaTranslationPresentation == "outline")
                    LangChoiceChip(
                        label = lbl,
                        selected = isSelected,
                        onClick = { onUpdateReaderSettings { it.copy(mangaTranslationPresentation = key) } }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                val opLabel = if (settings.mangaTranslationBgOpacity < 0f) {
                    "Automática"
                } else {
                    "${(settings.mangaTranslationBgOpacity.coerceIn(0f, 1f) * 100).roundToInt()}%"
                }
                Text("Opacidad de fondo ($opLabel)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                if (settings.mangaTranslationBgOpacity >= 0f) {
                    TextButton(onClick = { onUpdateReaderSettings { it.copy(mangaTranslationBgOpacity = -1f) } }) {
                        Text("Usar automática", color = kuro.accent)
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
        }

        // 5. Processing options
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Opciones de procesamiento", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
            TranslatorSwitchRow(
                title = "Traducir todo el capítulo automáticamente",
                subtitle = "Prioriza la página visible y preprocesa las siguientes del capítulo.",
                checked = settings.mangaTranslationAutoEnabled,
                onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationAutoEnabled = v) } }
            )
            TranslatorSwitchRow(
                title = "Separación estricta de burbujas",
                subtitle = "Evita combinar diálogos cercanos o burbujas que se tocan.",
                checked = settings.mangaTranslationStrictBubbleSplit,
                onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationStrictBubbleSplit = v) } }
            )
            TranslatorSwitchRow(
                title = "Incluir onomatopeyas y texto libre",
                subtitle = "Detecta SFX y rótulos fuera de bocadillos.",
                checked = settings.mangaTranslationTranslateSfx,
                onCheckedChange = { v -> onUpdateReaderSettings { it.copy(mangaTranslationTranslateSfx = v) } }
            )
            TranslatorSwitchRow(
                title = "Respaldo sin conexión con ML Kit",
                subtitle = "Si el servicio en línea falla, intenta usar paquetes descargados.",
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

        // 6. Optional Offline Cache Toggle + Management UI
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TranslatorSwitchRow(
                title = "Guardar traducciones en caché para lectura sin conexión",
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
            }
        }

        // 7. ML Kit Offline Language Packs
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Paquetes sin conexión (ML Kit)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                Text(
                    text = "Útiles si usas el modo sin conexión o respaldo automático.",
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
                        .background(kuro.bgElevated)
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
                text = if (showAllMlModels) "Mostrar menos modelos" else "Ver todos los modelos (${allLanguages.size})",
                color = kuro.accent
            )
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
            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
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
