package com.example.ui.aichat

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.aichat.AI_CHAT_THEME_PRESETS
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatGenerationParams
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatTextBlock
import com.example.data.aichat.AiChatTextParser
import com.example.data.aichat.AiChatTextSpan
import com.example.data.aichat.AiChatTextSpanKind
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.aichat.applyingPreset
import com.example.ui.theme.KuroColors
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun kuroTextFieldColors(kuro: KuroColors) = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = kuro.bgInput,
    unfocusedContainerColor = kuro.bgInput,
    disabledContainerColor = kuro.bgInput.copy(alpha = 0.5f),
    focusedBorderColor = kuro.accent,
    unfocusedBorderColor = kuro.border,
    disabledBorderColor = kuro.border.copy(alpha = 0.5f),
    focusedTextColor = kuro.textPrimary,
    unfocusedTextColor = kuro.textPrimary,
    disabledTextColor = kuro.textMuted,
    focusedLabelColor = kuro.accentSecondary,
    unfocusedLabelColor = kuro.textSecondary,
    focusedPlaceholderColor = kuro.textMuted,
    unfocusedPlaceholderColor = kuro.textMuted,
    cursorColor = kuro.accent
)

@Composable
fun CharacterAvatarBadge(
    name: String,
    avatarPath: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    highlightBorder: Boolean = false
) {
    val kuro = LocalKuroColors.current
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val hasFile = remember(avatarPath) {
        !avatarPath.isNullOrBlank() && File(avatarPath).exists()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(kuro.accentSubtle)
            .border(
                width = if (highlightBorder) 1.25.dp else 0.75.dp,
                color = if (highlightBorder) kuro.accent else kuro.borderSubtle,
                shape = CircleShape
            )
    ) {
        if (hasFile) {
            AsyncImage(
                model = File(avatarPath!!),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (name.isBlank()) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = kuro.accentSecondary,
                modifier = Modifier.size(size * 0.55f)
            )
        } else {
            Text(
                text = initial,
                color = kuro.accentSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

@Composable
fun AiChatRichMessageContent(
    text: String,
    appearance: AiChatAppearance,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val blocks = remember(text) { AiChatTextParser.parseBlocks(text) }
    val highlight = appearance.highlightColorsEnabled
    val normalColor = parseHexColor(appearance.normalTextHex, kuro.textPrimary)
    val italicColor = if (highlight) parseHexColor(appearance.italicTextHex, kuro.textSecondary) else normalColor
    val boldColor = if (highlight) parseHexColor(appearance.boldTextHex, kuro.textPrimary) else normalColor
    val codeColor = if (highlight) parseHexColor(appearance.codeTextHex, kuro.infoAccent) else normalColor
    val dialogueColor = if (highlight) parseHexColor(appearance.dialogueTextHex, kuro.accentSecondary) else normalColor
    val fontSize = appearance.fontSizeSp.sp
    val lineHeight = (appearance.fontSizeSp * 1.46f).sp

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        blocks.forEachIndexed { idx, block ->
            val isLast = idx == blocks.lastIndex
            when (block) {
                is AiChatTextBlock.Paragraph -> {
                    val annotated = remember(block.spans, highlight, appearance, isStreaming && isLast) {
                        buildSpansAnnotatedString(
                            spans = block.spans,
                            normalColor = normalColor,
                            italicColor = italicColor,
                            boldColor = boldColor,
                            codeColor = codeColor,
                            dialogueColor = dialogueColor,
                            inlineCodeBg = kuro.bgBase.copy(alpha = 0.65f),
                            appendCursor = isStreaming && isLast,
                            cursorColor = kuro.accent
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        color = normalColor
                    )
                }

                is AiChatTextBlock.Heading -> {
                    val headingBoost = when (block.level) {
                        1 -> 4.5f
                        2 -> 2.8f
                        3 -> 1.4f
                        else -> 0.5f
                    }
                    val annotated = remember(block.spans, highlight, appearance, isStreaming && isLast) {
                        buildSpansAnnotatedString(
                            spans = block.spans,
                            normalColor = kuro.textPrimary,
                            italicColor = italicColor,
                            boldColor = kuro.textPrimary,
                            codeColor = codeColor,
                            dialogueColor = dialogueColor,
                            inlineCodeBg = kuro.bgBase.copy(alpha = 0.72f),
                            appendCursor = isStreaming && isLast,
                            cursorColor = kuro.accent
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = (appearance.fontSizeSp + headingBoost).sp,
                        lineHeight = ((appearance.fontSizeSp + headingBoost) * 1.28f).sp,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        modifier = Modifier.padding(top = if (idx == 0) 0.dp else 4.dp)
                    )
                }

                is AiChatTextBlock.BulletItem -> {
                    val annotated = remember(block.spans, highlight, appearance, isStreaming && isLast) {
                        buildSpansAnnotatedString(
                            spans = block.spans,
                            normalColor = normalColor,
                            italicColor = italicColor,
                            boldColor = boldColor,
                            codeColor = codeColor,
                            dialogueColor = dialogueColor,
                            inlineCodeBg = kuro.bgBase.copy(alpha = 0.72f),
                            appendCursor = isStreaming && isLast,
                            cursorColor = kuro.accent
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp)
                    ) {
                        Text(
                            text = "•",
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accentSecondary
                        )
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = normalColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is AiChatTextBlock.NumberedItem -> {
                    val annotated = remember(block.spans, highlight, appearance, isStreaming && isLast) {
                        buildSpansAnnotatedString(
                            spans = block.spans,
                            normalColor = normalColor,
                            italicColor = italicColor,
                            boldColor = boldColor,
                            codeColor = codeColor,
                            dialogueColor = dialogueColor,
                            inlineCodeBg = kuro.bgBase.copy(alpha = 0.72f),
                            appendCursor = isStreaming && isLast,
                            cursorColor = kuro.accent
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth().padding(start = 2.dp)
                    ) {
                        Text(
                            text = block.marker,
                            fontSize = (appearance.fontSizeSp - 0.5f).coerceAtLeast(11f).sp,
                            lineHeight = lineHeight,
                            fontFamily = KuroMonoFont,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.accentSecondary
                        )
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = normalColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is AiChatTextBlock.Blockquote -> {
                    val annotated = remember(block.spans, highlight, appearance, isStreaming && isLast) {
                        buildSpansAnnotatedString(
                            spans = block.spans,
                            normalColor = kuro.textSecondary,
                            italicColor = kuro.textSecondary,
                            boldColor = kuro.textPrimary,
                            codeColor = codeColor,
                            dialogueColor = dialogueColor,
                            inlineCodeBg = kuro.bgBase.copy(alpha = 0.72f),
                            appendCursor = isStreaming && isLast,
                            cursorColor = kuro.accent
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp))
                            .background(kuro.bgBase.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(kuro.accent)
                        )
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            fontStyle = FontStyle.Italic,
                            color = kuro.textSecondary,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                AiChatTextBlock.HorizontalRule -> {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = kuro.borderSubtle,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                is AiChatTextBlock.CodeBlock -> {
                    @Suppress("DEPRECATION")
                    val clipboard = LocalClipboardManager.current
                    var codeCopied by remember(block.code) { mutableStateOf(false) }
                    LaunchedEffect(codeCopied) {
                        if (codeCopied) {
                            delay(1400L)
                            codeCopied = false
                        }
                    }
                    Surface(
                        color = kuro.bgBase,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(kuro.bgElevated)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = block.language.ifBlank { "código" },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = KuroMonoFont,
                                    color = kuro.textMuted
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            clipboard.setText(AnnotatedString(block.code))
                                            codeCopied = true
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = if (codeCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = "Copiar código",
                                        tint = if (codeCopied) kuro.success else kuro.textSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (codeCopied) "Copiado" else "Copiar",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (codeCopied) kuro.success else kuro.textSecondary
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = block.code,
                                    fontFamily = KuroMonoFont,
                                    fontSize = (appearance.fontSizeSp - 2f).coerceAtLeast(11f).sp,
                                    lineHeight = ((appearance.fontSizeSp - 2f).coerceAtLeast(11f) * 1.45f).sp,
                                    color = codeColor
                                )
                            }
                        }
                    }
                }
            }
        }
        if (isStreaming && blocks.isEmpty()) {
            Text(
                text = "▍",
                color = kuro.accent,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun buildSpansAnnotatedString(
    spans: List<AiChatTextSpan>,
    normalColor: Color,
    italicColor: Color,
    boldColor: Color,
    codeColor: Color,
    dialogueColor: Color,
    inlineCodeBg: Color,
    appendCursor: Boolean,
    cursorColor: Color
): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        when (span.kind) {
            AiChatTextSpanKind.NORMAL -> withStyle(SpanStyle(color = normalColor)) {
                append(span.text)
            }
            AiChatTextSpanKind.ITALIC -> withStyle(SpanStyle(color = italicColor, fontStyle = FontStyle.Italic)) {
                append(span.text)
            }
            AiChatTextSpanKind.BOLD -> withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.Bold)) {
                append(span.text)
            }
            AiChatTextSpanKind.BOLD_ITALIC -> withStyle(
                SpanStyle(color = boldColor, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
            ) {
                append(span.text)
            }
            AiChatTextSpanKind.INLINE_CODE -> withStyle(
                SpanStyle(color = codeColor, fontFamily = KuroMonoFont, background = inlineCodeBg)
            ) {
                append(" ${span.text} ")
            }
            AiChatTextSpanKind.DIALOGUE -> withStyle(SpanStyle(color = dialogueColor)) {
                append(span.text)
            }
        }
    }
    if (appendCursor) {
        withStyle(SpanStyle(color = cursorColor, fontWeight = FontWeight.Bold)) {
            append(" ▍")
        }
    }
}

@Composable
fun AiChatSectionEyebrow(
    text: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
        fontWeight = FontWeight.SemiBold,
        color = kuro.textMuted,
        modifier = modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
    )
}

@Composable
fun AiChatSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgInput,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = selectedIndex == idx
                Surface(
                    color = if (selected) kuro.bgElevated else Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    1.25.dp,
                                    kuro.accent,
                                    RoundedCornerShape(8.dp)
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(idx) }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) kuro.textPrimary else kuro.textSecondary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AiChatExpandableCard(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Surface(
        color = kuro.bgCard.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 15.dp, vertical = 13.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = kuro.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!badge.isNullOrBlank()) {
                            Text(
                                text = "· $badge",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = KuroMonoFont,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.accentSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            maxLines = if (expanded) 3 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Contraer" else "Expandir",
                    tint = kuro.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 15.dp, end = 15.dp, bottom = 15.dp)
                ) {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    content()
                }
            }
        }
    }
}

@Composable
fun AiChatSectionCard(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(11.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(15.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                }
            }
            content()
        }
    }
}

@Composable
fun AiChatToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) kuro.textPrimary else kuro.textMuted,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = kuro.accent,
                uncheckedThumbColor = kuro.textMuted,
                uncheckedTrackColor = kuro.bgInput,
                uncheckedBorderColor = kuro.border
            )
        )
    }
}

@Composable
fun AiChatSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0,
    helper: String? = null,
    enabled: Boolean = true
) {
    val kuro = LocalKuroColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) kuro.textPrimary else kuro.textMuted
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = KuroMonoFont,
                color = if (enabled) kuro.accentSecondary else kuro.textMuted
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = kuro.accent,
                activeTrackColor = kuro.accent,
                inactiveTrackColor = kuro.border
            )
        )
        if (!helper.isNullOrBlank()) {
            Text(
                text = helper,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiChatAppearanceEditorContent(
    appearance: AiChatAppearance,
    onChange: (AiChatAppearance) -> Unit,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onResetDefaults: () -> Unit,
    enabled: Boolean = true
) {
    val kuro = LocalKuroColors.current
    var pickerTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pickerKey by remember { mutableStateOf("") }
    var appearanceTab by remember { mutableIntStateOf(0) } // 0 = Temas y colores, 1 = Fondo, 2 = Lectura

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        // Compact live preview card always visible at top
        val hasBg = !appearance.backgroundImagePath.isNullOrBlank() && File(appearance.backgroundImagePath).exists()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(kuro.bgBase)
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
        ) {
            if (hasBg) {
                val bgMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appearance.backgroundBlurDp > 0.5f) {
                    Modifier.matchParentSize().alpha(appearance.backgroundOpacity).blur(appearance.backgroundBlurDp.dp)
                } else {
                    Modifier.matchParentSize().alpha(appearance.backgroundOpacity)
                }
                AsyncImage(
                    model = File(appearance.backgroundImagePath!!),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = bgMod
                )
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && appearance.backgroundBlurDp > 0.5f) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(kuro.bgBase.copy(alpha = (appearance.backgroundBlurDp / 24f) * 0.45f))
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Surface(
                    color = parseHexColor(appearance.assistantBubbleHex, kuro.bgCard).copy(alpha = 0.94f),
                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
                    modifier = Modifier.fillMaxWidth(0.9f)
                ) {
                    AiChatRichMessageContent(
                        text = "*Observa la ventana.* \"¿Listo para **continuar**?\" `chat.ok`",
                        appearance = appearance,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(
                        color = parseHexColor(appearance.userBubbleHex, kuro.accentSubtle).copy(alpha = 0.95f),
                        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 6.dp)
                    ) {
                        Text(
                            text = "\"Sí, sigamos desde aquí.\"",
                            color = if (appearance.highlightColorsEnabled) {
                                parseHexColor(appearance.dialogueTextHex, kuro.textPrimary)
                            } else {
                                parseHexColor(appearance.normalTextHex, kuro.textPrimary)
                            },
                            fontSize = appearance.fontSizeSp.sp,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Focused switcher keeps controls uncluttered below live preview
        AiChatSegmentedTabs(
            options = listOf("Colores", "Fondo", "Lectura"),
            selectedIndex = appearanceTab,
            onSelect = { appearanceTab = it }
        )

        when (appearanceTab) {
            0 -> {
                AiChatSectionCard(title = "Temas rápidos") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AI_CHAT_THEME_PRESETS.forEach { preset ->
                            val selected = appearance.themeId == preset.id
                            Surface(
                                color = if (selected) kuro.accentSubtle else kuro.bgElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(
                                        if (selected) 1.25.dp else 0.75.dp,
                                        if (selected) kuro.accent else kuro.borderSubtle,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = enabled) { onChange(appearance.applyingPreset(preset)) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(preset.dialogueTextHex, kuro.accent))
                                    )
                                    Text(
                                        text = preset.labelEs,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) kuro.textPrimary else kuro.textSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                AiChatSectionCard(title = "Colores personalizados") {
                    val entries = listOf(
                        Triple("normal", "Texto normal", appearance.normalTextHex),
                        Triple("dialogue", "Diálogos (\"...\" «...»)", appearance.dialogueTextHex),
                        Triple("italic", "Texto en cursiva", appearance.italicTextHex),
                        Triple("bold", "Texto en negrita", appearance.boldTextHex),
                        Triple("code", "Código", appearance.codeTextHex),
                        Triple("userBubble", "Burbuja del usuario", appearance.userBubbleHex),
                        Triple("assistantBubble", "Burbuja del personaje", appearance.assistantBubbleHex)
                    )
                    entries.forEachIndexed { i, (key, label, hex) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled) {
                                    pickerKey = key
                                    pickerTarget = label to hex
                                }
                                .padding(vertical = 7.dp, horizontal = 2.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(hex, style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textMuted)
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(hex, kuro.accent))
                                        .border(0.75.dp, kuro.borderSubtle, CircleShape)
                                )
                            }
                        }
                        if (i < entries.lastIndex) HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    }
                }
            }

            1 -> {
                AiChatSectionCard(title = "Imagen y ambiente del fondo") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onPickBackground,
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (appearance.backgroundImagePath.isNullOrBlank()) "Elegir imagen" else "Cambiar imagen", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        if (!appearance.backgroundImagePath.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = onClearBackground,
                                enabled = enabled,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Quitar fondo", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    AiChatSliderRow(
                        label = "Opacidad del fondo",
                        valueLabel = "${(appearance.backgroundOpacity * 100).roundToInt()}%",
                        value = appearance.backgroundOpacity,
                        valueRange = 0f..0.90f,
                        onValueChange = { onChange(appearance.copy(backgroundOpacity = it)) },
                        enabled = enabled
                    )
                    AiChatSliderRow(
                        label = "Desenfoque del fondo",
                        valueLabel = "${appearance.backgroundBlurDp.roundToInt()} dp",
                        value = appearance.backgroundBlurDp,
                        valueRange = 0f..24f,
                        steps = 23,
                        onValueChange = { onChange(appearance.copy(backgroundBlurDp = it.roundToInt().toFloat())) },
                        helper = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            "En Android 8–11 se aplica un velo oscuro suave en lugar de desenfoque nativo."
                        } else null,
                        enabled = enabled
                    )
                }
            }

            else -> {
                AiChatSectionCard(title = "Tipografía y lectura") {
                    AiChatSliderRow(
                        label = "Tamaño de fuente",
                        valueLabel = "${appearance.fontSizeSp.roundToInt()} sp",
                        value = appearance.fontSizeSp,
                        valueRange = 12f..22f,
                        steps = 9,
                        onValueChange = { onChange(appearance.copy(fontSizeSp = it.roundToInt().toFloat())) },
                        enabled = enabled
                    )
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    AiChatToggleRow(
                        title = "Resaltado de colores del texto",
                        subtitle = "Diferencia diálogos, cursivas, negritas y código.",
                        checked = appearance.highlightColorsEnabled,
                        onCheckedChange = { onChange(appearance.copy(highlightColorsEnabled = it)) },
                        enabled = enabled
                    )
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    AiChatToggleRow(
                        title = "Desplazamiento automático",
                        subtitle = "Sigue los mensajes nuevos mientras se generan.",
                        checked = appearance.autoScroll,
                        onCheckedChange = { onChange(appearance.copy(autoScroll = it)) },
                        enabled = enabled
                    )
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    AiChatToggleRow(
                        title = "Transmisión progresiva (streaming)",
                        subtitle = "Muestra la respuesta palabra por palabra.",
                        checked = appearance.streamingEnabled,
                        onCheckedChange = { onChange(appearance.copy(streamingEnabled = it)) },
                        enabled = enabled
                    )
                }
            }
        }

        TextButton(
            onClick = onResetDefaults,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Restore, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Restaurar apariencia predeterminada", color = kuro.textSecondary)
        }
    }

    pickerTarget?.let { (label, initialHex) ->
        AiChatColorPickerDialog(
            title = label,
            initialHex = initialHex,
            onDismiss = { pickerTarget = null },
            onConfirm = { newHex ->
                val updated = when (pickerKey) {
                    "normal" -> appearance.copy(themeId = "custom", normalTextHex = newHex)
                    "dialogue" -> appearance.copy(themeId = "custom", dialogueTextHex = newHex)
                    "italic" -> appearance.copy(themeId = "custom", italicTextHex = newHex)
                    "bold" -> appearance.copy(themeId = "custom", boldTextHex = newHex)
                    "code" -> appearance.copy(themeId = "custom", codeTextHex = newHex)
                    "userBubble" -> appearance.copy(themeId = "custom", userBubbleHex = newHex)
                    "assistantBubble" -> appearance.copy(themeId = "custom", assistantBubbleHex = newHex)
                    else -> appearance
                }
                onChange(updated)
                pickerTarget = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiChatColorPickerDialog(
    title: String,
    initialHex: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val initialColor = remember(initialHex) { parseHexColor(initialHex, kuro.accent) }
    var red by remember(initialHex) { mutableFloatStateOf(initialColor.red * 255f) }
    var green by remember(initialHex) { mutableFloatStateOf(initialColor.green * 255f) }
    var blue by remember(initialHex) { mutableFloatStateOf(initialColor.blue * 255f) }
    var hexInput by remember(initialHex) { mutableStateOf(AiChatUrlValidator.normalizeHexColor(initialHex, "#8B5CF6")) }

    val previewColor = Color(red.roundToInt(), green.roundToInt(), blue.roundToInt())
    val swatches = listOf(
        "#F4F5FA", "#FFFFFF", "#AEB5C9", "#94A3B8", "#C4B5FD", "#8B5CF6",
        "#38BDF8", "#67E8F9", "#6EE7B7", "#FBBF24", "#FB7185", "#F43F5E",
        "#2A1F4D", "#1E1B2E", "#161822", "#0D0E14", "#332618", "#16302B"
    )

    fun syncHex(r: Float, g: Float, b: Float) {
        hexInput = String.format(Locale.US, "#%02X%02X%02X", r.roundToInt(), g.roundToInt(), b.roundToInt())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = { Text(title, color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(previewColor)
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        hexInput = raw.uppercase().take(7)
                        val normalized = AiChatUrlValidator.normalizeHexColor(hexInput, "")
                        if (normalized.length == 7) {
                            val c = parseHexColor(normalized, previewColor)
                            red = c.red * 255f
                            green = c.green * 255f
                            blue = c.blue * 255f
                        }
                    },
                    label = { Text("Código HEX") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
                AiChatSliderRow(
                    label = "Rojo (R)",
                    valueLabel = red.roundToInt().toString(),
                    value = red,
                    valueRange = 0f..255f,
                    onValueChange = { red = it; syncHex(it, green, blue) }
                )
                AiChatSliderRow(
                    label = "Verde (G)",
                    valueLabel = green.roundToInt().toString(),
                    value = green,
                    valueRange = 0f..255f,
                    onValueChange = { green = it; syncHex(red, it, blue) }
                )
                AiChatSliderRow(
                    label = "Azul (B)",
                    valueLabel = blue.roundToInt().toString(),
                    value = blue,
                    valueRange = 0f..255f,
                    onValueChange = { blue = it; syncHex(red, green, it) }
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    swatches.forEach { sw ->
                        val c = parseHexColor(sw, kuro.accent)
                        val isSel = sw.equals(hexInput, ignoreCase = true)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(if (isSel) 1.25.dp else 0.75.dp, if (isSel) kuro.accent else kuro.borderSubtle, CircleShape)
                                .clickable {
                                    hexInput = sw
                                    red = ((c.toArgb() shr 16) and 0xFF).toFloat()
                                    green = ((c.toArgb() shr 8) and 0xFF).toFloat()
                                    blue = (c.toArgb() and 0xFF).toFloat()
                                }
                        ) {
                            if (isSel) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(AiChatUrlValidator.normalizeHexColor(hexInput, initialHex)) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Aplicar", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false) }
        }
    )
}

@Composable
fun AiChatGenerationParamsEditorContent(
    format: AiChatProviderFormat,
    params: AiChatGenerationParams,
    onChange: (AiChatGenerationParams) -> Unit,
    onReset: () -> Unit,
    enabled: Boolean = true
) {
    val kuro = LocalKuroColors.current
    val caps = format.capabilities
    val validated = remember(params, format) { params.validatedFor(format) }
    var maxTokensText by remember(params.maxOutputTokens) { mutableStateOf(params.maxOutputTokens.toString()) }
    var stopText by remember(params.stopSequences) { mutableStateOf(params.stopSequences.joinToString("\n")) }

    val hasAdvancedCustom = params.topK != null ||
        params.frequencyPenalty != null ||
        params.presencePenalty != null ||
        params.stopSequences.isNotEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Compatible con ${format.labelEs}. Los campos no soportados se omiten automáticamente.",
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        AiChatSectionCard(title = "Creatividad y longitud") {
            if (caps.supportsTemperature) {
                AiChatSliderRow(
                    label = "Temperatura",
                    valueLabel = String.format(Locale.US, "%.2f", validated.temperature),
                    value = validated.temperature,
                    valueRange = caps.minTemperature..caps.maxTemperature,
                    onValueChange = { onChange(params.copy(temperature = it)) },
                    helper = "Valores bajos = más coherente; valores altos = más creativo.",
                    enabled = enabled
                )
            }
            if (caps.supportsMaxOutputTokens) {
                OutlinedTextField(
                    value = maxTokensText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(6)
                        maxTokensText = digits
                        digits.toIntOrNull()?.let { n ->
                            onChange(params.copy(maxOutputTokens = n.coerceIn(32, caps.maxOutputTokensLimit)))
                        }
                    },
                    label = { Text("Máximo de tokens de respuesta (32–${caps.maxOutputTokensLimit})") },
                    singleLine = true,
                    enabled = enabled,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (caps.supportsTopP || caps.supportsTopK || caps.supportsFrequencyPenalty || caps.supportsPresencePenalty || caps.supportsStopSequences) {
            AiChatExpandableCard(
                title = "Muestreo avanzado y parada",
                subtitle = "Top P, Top K, penalizaciones y secuencias",
                badge = if (hasAdvancedCustom) "Personalizado" else null,
                initiallyExpanded = false
            ) {
                if (caps.supportsTopP) {
                    AiChatSliderRow(
                        label = "Top P",
                        valueLabel = String.format(Locale.US, "%.2f", validated.topP),
                        value = validated.topP,
                        valueRange = 0.05f..1.0f,
                        onValueChange = { onChange(params.copy(topP = it)) },
                        enabled = enabled
                    )
                }
                if (caps.supportsTopK) {
                    val topKEnabled = params.topK != null
                    AiChatToggleRow(
                        title = "Enviar Top K",
                        checked = topKEnabled,
                        onCheckedChange = { onChange(params.copy(topK = if (it) 40 else null)) },
                        enabled = enabled
                    )
                    if (topKEnabled) {
                        AiChatSliderRow(
                            label = "Top K",
                            valueLabel = (validated.topK ?: 40).toString(),
                            value = (validated.topK ?: 40).toFloat(),
                            valueRange = 1f..caps.maxTopK.toFloat(),
                            onValueChange = { onChange(params.copy(topK = it.roundToInt())) },
                            enabled = enabled
                        )
                    }
                }
                if (caps.supportsFrequencyPenalty) {
                    val freqOn = params.frequencyPenalty != null
                    AiChatToggleRow(
                        title = "Penalización de frecuencia",
                        checked = freqOn,
                        onCheckedChange = { onChange(params.copy(frequencyPenalty = if (it) 0.2f else null)) },
                        enabled = enabled
                    )
                    if (freqOn) {
                        AiChatSliderRow(
                            label = "Frecuencia",
                            valueLabel = String.format(Locale.US, "%.2f", validated.frequencyPenalty ?: 0f),
                            value = validated.frequencyPenalty ?: 0f,
                            valueRange = -2.0f..2.0f,
                            onValueChange = { onChange(params.copy(frequencyPenalty = it)) },
                            enabled = enabled
                        )
                    }
                }
                if (caps.supportsPresencePenalty) {
                    val presOn = params.presencePenalty != null
                    AiChatToggleRow(
                        title = "Penalización de presencia",
                        checked = presOn,
                        onCheckedChange = { onChange(params.copy(presencePenalty = if (it) 0.2f else null)) },
                        enabled = enabled
                    )
                    if (presOn) {
                        AiChatSliderRow(
                            label = "Presencia",
                            valueLabel = String.format(Locale.US, "%.2f", validated.presencePenalty ?: 0f),
                            value = validated.presencePenalty ?: 0f,
                            valueRange = -2.0f..2.0f,
                            onValueChange = { onChange(params.copy(presencePenalty = it)) },
                            enabled = enabled
                        )
                    }
                }
                if (caps.supportsStopSequences) {
                    OutlinedTextField(
                        value = stopText,
                        onValueChange = { raw ->
                            stopText = raw
                            val list = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(caps.maxStopSequences)
                            onChange(params.copy(stopSequences = list))
                        },
                        label = { Text("Secuencias de parada (una por línea, máx. ${caps.maxStopSequences})") },
                        minLines = 2,
                        maxLines = 4,
                        enabled = enabled,
                        colors = kuroTextFieldColors(kuro),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        TextButton(onClick = onReset, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Restore, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Restaurar parámetros", color = kuro.textSecondary)
        }
    }
}

fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
