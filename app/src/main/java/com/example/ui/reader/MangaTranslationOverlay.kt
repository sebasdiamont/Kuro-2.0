package com.example.ui.reader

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.reader.ChapterTranslationProgress
import com.example.data.reader.LanguageModelStatus
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.PageTranslationResult
import com.example.data.reader.PageTranslationStatus
import com.example.data.reader.TranslatedTextBlockOverlay
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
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

@Composable
fun MangaPageTranslationOverlay(
    pageResult: PageTranslationResult?,
    containerSize: IntSize,
    bitmapWidth: Int,
    bitmapHeight: Int,
    contentScale: ContentScale,
    onRetryPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val bounds = remember(containerSize, bitmapWidth, bitmapHeight, contentScale) {
        computeRenderedImageBounds(containerSize, bitmapWidth, bitmapHeight, contentScale)
    } ?: return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        if (pageResult != null && pageResult.blocks.isNotEmpty()) {
            val minBubbleW = with(density) { 56.dp.toPx() }
            val minBubbleH = with(density) { 26.dp.toPx() }
            val padPx = with(density) { 6.dp.toPx() }

            pageResult.blocks.forEach { block ->
                val rawL = bounds.leftPx + block.normLeft * bounds.widthPx
                val rawT = bounds.topPx + block.normTop * bounds.heightPx
                val rawW = ((block.normRight - block.normLeft) * bounds.widthPx).coerceAtLeast(minBubbleW)
                val rawH = ((block.normBottom - block.normTop) * bounds.heightPx).coerceAtLeast(minBubbleH)

                // When narrow vertical speech bubble has horizontal translation, expand width comfortably
                val targetW = if (rawW < minBubbleW * 1.25f) {
                    min(minBubbleW * 1.35f, bounds.widthPx * 0.45f)
                } else {
                    rawW
                }
                val centerX = rawL + rawW / 2f
                val maxRight = bounds.leftPx + bounds.widthPx
                val adjustedL = (centerX - targetW / 2f)
                    .coerceIn(bounds.leftPx, (maxRight - targetW).coerceAtLeast(bounds.leftPx))
                val maxW = targetW.coerceAtMost(maxRight - adjustedL).coerceAtLeast(minBubbleW)

                val innerW = (maxW - padPx * 2f).roundToInt().coerceAtLeast(20)
                val innerH = (rawH - padPx * 2f).roundToInt().coerceAtLeast(16)

                val fitResult = remember(block.id, block.translatedText, innerW, innerH) {
                    computeFittedTextLayout(
                        textMeasurer = textMeasurer,
                        text = block.translatedText,
                        maxWidthPx = innerW,
                        maxHeightPx = innerH
                    )
                }

                // Dynamically adapt height if text requires a tiny bit more room so it NEVER clips
                val adjustedH = max(rawH, fitResult.measuredHeightPx + padPx * 2f)
                    .coerceAtMost(bounds.heightPx * 0.65f)
                val centerY = rawT + rawH / 2f
                val maxBottom = bounds.topPx + bounds.heightPx
                val adjustedT = (centerY - adjustedH / 2f)
                    .coerceIn(bounds.topPx, (maxBottom - adjustedH).coerceAtLeast(bounds.topPx))

                // Solid opaque inpainting like Google Lens (no transparent bleed-through, no ugly borders)
                val patchBg = if (block.isDarkBackground) {
                    Color(0xFF131318)
                } else {
                    Color.White
                }
                val patchFg = if (block.isDarkBackground) Color(0xFFF8FAFC) else Color(0xFF111116)

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset { IntOffset(adjustedL.roundToInt(), adjustedT.roundToInt()) }
                        .size(
                            width = with(density) { maxW.toDp() },
                            height = with(density) { adjustedH.toDp() }
                        )
                        .graphicsLayer {
                            rotationZ = block.rotationDeg
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(patchBg)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = block.translatedText,
                        color = patchFg,
                        fontSize = fitResult.fontSizeSp.sp,
                        lineHeight = (fitResult.fontSizeSp * 1.15f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Clip,
                        softWrap = true,
                        style = TextStyle(letterSpacing = (-0.15).sp)
                    )
                }
            }
        }

        // Non-intrusive status chip in corner while processing or on error
        when (pageResult?.status) {
            PageTranslationStatus.PROCESSING -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Traduciendo...",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            PageTranslationStatus.ERROR -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.80f))
                        .border(1.dp, kuro.danger.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onRetryPage)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Refresh, "Reintentar", tint = kuro.danger, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Reintentar trad.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            else -> Unit
        }
    }
}

data class FittedTextResult(
    val fontSizeSp: Float,
    val measuredHeightPx: Float
)

private fun computeFittedTextLayout(
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    text: String,
    maxWidthPx: Int,
    maxHeightPx: Int
): FittedTextResult {
    // Step down smoothly from prominent dialogue font size down to compact readable sizes
    val candidates = floatArrayOf(
        15f, 14f, 13f, 12f, 11.2f, 10.4f, 9.6f, 8.8f, 8.0f, 7.4f, 6.8f, 6.2f
    )
    var fallback: FittedTextResult? = null

    for (spSize in candidates) {
        val result = runCatching {
            textMeasurer.measure(
                text = text,
                style = TextStyle(
                    fontSize = spSize.sp,
                    lineHeight = (spSize * 1.15f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    letterSpacing = (-0.15).sp
                ),
                constraints = Constraints(maxWidth = maxWidthPx)
            )
        }.getOrNull() ?: continue

        val h = result.size.height.toFloat()
        if (fallback == null) {
            fallback = FittedTextResult(fontSizeSp = spSize, measuredHeightPx = h)
        }

        if (h <= maxHeightPx && !result.hasVisualOverflow) {
            return FittedTextResult(fontSizeSp = spSize, measuredHeightPx = h)
        }
        fallback = FittedTextResult(fontSizeSp = spSize, measuredHeightPx = h)
    }

    return fallback ?: FittedTextResult(fontSizeSp = 7.5f, measuredHeightPx = maxHeightPx.toFloat())
}

@Composable
fun MangaTranslateFloatingButton(
    isEnabled: Boolean,
    progress: ChapterTranslationProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val isWorking = isEnabled && progress.processingPages > 0
    val hasError = isEnabled && (progress.errorPages > 0 || progress.missingModelCodes.isNotEmpty())

    Surface(
        color = if (isEnabled) kuro.bgCard.copy(alpha = 0.94f) else Color(0xFF14141B).copy(alpha = 0.88f),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 6.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(
                width = 1.dp,
                color = when {
                    hasError -> kuro.danger.copy(alpha = 0.85f)
                    isEnabled -> kuro.accent.copy(alpha = 0.90f)
                    else -> Color.White.copy(alpha = 0.22f)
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
                    color = kuro.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Translate,
                    contentDescription = "Traducir manga",
                    tint = if (isEnabled) kuro.accent else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = "Traducir manga",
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
                        .background(
                            if (hasError) kuro.danger.copy(alpha = 0.24f) else kuro.accent.copy(alpha = 0.24f)
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${progress.completedPages}/${progress.totalPages}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasError) kuro.danger else kuro.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaTranslationConfigSheet(
    isEnabled: Boolean,
    autoTranslate: Boolean,
    sourceLang: String,
    targetLang: String,
    currentPage: Int,
    progress: ChapterTranslationProgress,
    modelStatuses: Map<String, LanguageModelStatus>,
    onSetEnabled: (Boolean) -> Unit,
    onSetAutoTranslate: (Boolean) -> Unit,
    onSelectSourceLang: (String) -> Unit,
    onSelectTargetLang: (String) -> Unit,
    onDownloadModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onTranslateCurrentPage: (Int) -> Unit,
    onRetryErrors: () -> Unit,
    onReprocessChapter: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val allLanguages = remember { MangaTranslationCatalog.getAllAvailableLanguages() }
    var showAllSourceLangs by remember { mutableStateOf(false) }
    var showAllTargetLangs by remember { mutableStateOf(false) }
    var showAllModels by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(
                            text = "Traducir manga",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "OCR local (JA/KO/ZH/Latino) + ML Kit",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, "Cerrar", tint = kuro.textSecondary)
                }
            }

            // Main Activation + Auto Chapter Translation Toggles
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSetEnabled(!isEnabled) }
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Activar traducción superpuesta",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Muestra las burbujas traducidas sobre la página sin alterar el archivo.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = onSetEnabled,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSetAutoTranslate(!autoTranslate) }
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Traducción automática del capítulo",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Analiza y traduce solo el capítulo actual en segundo plano; al pasar de capítulo se reinicia para el nuevo.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                    Switch(
                        checked = autoTranslate,
                        onCheckedChange = onSetAutoTranslate,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                    )
                }
            }

            // Chapter Analysis & Progress Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = progress.chapterTitle.ifBlank { "Capítulo actual" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!progress.detectedChapterLanguage.isNullOrBlank() && sourceLang == "auto") {
                        Text(
                            text = "Detectado: ${MangaTranslationCatalog.labelForCode(progress.detectedChapterLanguage)}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress.progressFraction },
                    color = if (progress.errorPages > 0) kuro.danger else kuro.accent,
                    trackColor = kuro.bgBase,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Traducidas: ${progress.completedPages}/${progress.totalPages}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                    Text(
                        text = "En curso: ${progress.processingPages}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Pendientes: ${progress.pendingPages}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                    if (progress.errorPages > 0) {
                        Text(
                            text = "Errores: ${progress.errorPages}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger
                        )
                    }
                }

                if (!progress.lastError.isNullOrBlank()) {
                    Text(
                        text = progress.lastError,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.danger
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!isEnabled) onSetEnabled(true)
                            onTranslateCurrentPage(currentPage)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Traducir pág. $currentPage", maxLines = 1, softWrap = false)
                    }

                    if (progress.errorPages > 0) {
                        OutlinedButton(
                            onClick = onRetryErrors,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 42.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reintentar errores", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (!isEnabled) onSetEnabled(true)
                            onReprocessChapter()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reanalizar capítulo", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                    }
                }
            }

            // Source Language Selector
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Idioma de origen", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                TextButton(onClick = { showAllSourceLangs = !showAllSourceLangs }) {
                    Text(if (showAllSourceLangs) "Ver principales" else "Ver todos (${allLanguages.size})", color = kuro.accent)
                }
            }
            val sourceChoices = remember(allLanguages, showAllSourceLangs, sourceLang) {
                val base = if (showAllSourceLangs) allLanguages else allLanguages.filter {
                    it.isCommonMangaLanguage || it.code == sourceLang
                }
                base
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val autoSelected = sourceLang == "auto"
                LangChoiceChip(
                    label = "Detectar idioma (Auto)",
                    selected = autoSelected,
                    onClick = { onSelectSourceLang("auto") }
                )
                sourceChoices.forEach { lang ->
                    LangChoiceChip(
                        label = lang.labelEs,
                        selected = sourceLang == lang.code,
                        onClick = { onSelectSourceLang(lang.code) }
                    )
                }
            }

            // Target Language Selector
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
            val targetChoices = remember(allLanguages, showAllTargetLangs, targetLang) {
                if (showAllTargetLangs) allLanguages else allLanguages.filter {
                    it.isCommonMangaLanguage || it.code == targetLang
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
                        selected = targetLang == lang.code,
                        onClick = { onSelectTargetLang(lang.code) }
                    )
                }
            }

            // Offline Translation Models Manager
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Modelos sin conexión (ML Kit)",
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textSecondary
                    )
                    Text(
                        text = "El OCR (JA/KO/ZH/Latino) ya viene integrado. Descarga los paquetes de traducción para usarlos sin internet.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
                IconButton(onClick = onRefreshModels) {
                    Icon(Icons.Default.Refresh, "Actualizar modelos", tint = kuro.accent)
                }
            }

            val relevantModelCodes = remember(sourceLang, targetLang, progress.detectedChapterLanguage, showAllModels, modelStatuses) {
                val priority = linkedSetOf<String>()
                MangaTranslationCatalog.normalizeMlKitCode(targetLang)?.let { priority.add(it) }
                MangaTranslationCatalog.normalizeMlKitCode(sourceLang)?.let { priority.add(it) }
                MangaTranslationCatalog.normalizeMlKitCode(progress.detectedChapterLanguage)?.let { priority.add(it) }
                MangaTranslationCatalog.POPULAR_MANGA_LANGUAGES.forEach { priority.add(it.code) }
                modelStatuses.values.filter { it.isDownloaded || it.isDownloading }.forEach { priority.add(it.code) }
                if (showAllModels) {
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
                                    status.isDownloading -> "Descargando modelo..."
                                    status.isDownloaded -> "Descargado (disponible sin conexión)"
                                    !status.error.isNullOrBlank() -> status.error
                                    else -> "Disponible para descarga (~30 MB)"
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
                                CircularProgressIndicator(
                                    color = kuro.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            status.isDownloaded -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Descargado",
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    if (code != targetLang && code != sourceLang) {
                                        IconButton(onClick = { onDeleteModel(code) }) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Eliminar modelo",
                                                tint = kuro.textMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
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
                onClick = { showAllModels = !showAllModels },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    text = if (showAllModels) "Mostrar menos modelos" else "Ver todos los modelos (${allLanguages.size})",
                    color = kuro.accent
                )
            }
        }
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
