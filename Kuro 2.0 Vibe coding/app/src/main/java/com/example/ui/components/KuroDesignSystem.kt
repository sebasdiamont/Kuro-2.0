package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@Composable
fun KuroSectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (subtitle.isNullOrBlank()) 18.dp else 28.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(kuro.accent, kuro.accentSecondary, kuro.infoAccent.copy(alpha = 0.7f))
                        )
                    )
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            val liquidGlassActive = LocalLiquidGlassActive.current
            val pillShape = RoundedCornerShape(999.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .then(
                        if (liquidGlassActive) {
                            Modifier.liquidGlassSurface(
                                active = true,
                                shape = pillShape,
                                tintColor = kuro.accentSubtle,
                                borderHighlight = Color.White,
                                borderLowlight = kuro.accent.copy(alpha = 0.38f),
                                cornerRadius = 999.dp,
                                accentGlow = kuro.infoAccent,
                                isDark = kuro.isDark
                            )
                        } else {
                            Modifier
                                .clip(pillShape)
                                .background(kuro.accentSubtle)
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.38f), pillShape)
                        }
                    )
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accentSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accentSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun KuroSurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlighted: Boolean = false,
    accentColor: Color? = null,
    cornerRadius: Dp = 20.dp,
    containerColor: Color? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val resolvedAccent = accentColor ?: kuro.accent
    val shape = RoundedCornerShape(cornerRadius)
    val bg = containerColor ?: if (highlighted) kuro.bgElevated else kuro.bgSurface
    val borderBrush = if (highlighted) {
        Brush.linearGradient(
            listOf(resolvedAccent.copy(alpha = 0.65f), kuro.infoAccent.copy(alpha = 0.28f), kuro.border)
        )
    } else {
        Brush.linearGradient(
            listOf(kuro.borderSubtle.copy(alpha = 0.65f), kuro.border.copy(alpha = 0.55f))
        )
    }

    Surface(
        color = if (liquidGlassActive) Color.Transparent else bg,
        shape = shape,
        shadowElevation = if (liquidGlassActive) 0.dp else if (highlighted) 8.dp else 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = shape,
                        tintColor = bg,
                        borderHighlight = Color.White,
                        borderLowlight = if (highlighted) resolvedAccent.copy(alpha = 0.55f) else kuro.border,
                        cornerRadius = cornerRadius,
                        accentGlow = if (highlighted) resolvedAccent else kuro.infoAccent,
                        isDark = kuro.isDark,
                        elevated = highlighted
                    )
                } else {
                    Modifier
                        .border(width = if (highlighted) 1.dp else 0.75.dp, brush = borderBrush, shape = shape)
                        .clip(shape)
                }
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (liquidGlassActive) {
                        Modifier
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                if (highlighted) {
                                    listOf(resolvedAccent.copy(alpha = 0.14f), Color.Transparent)
                                } else {
                                    listOf(Color.White.copy(alpha = if (kuro.isDark) 0.035f else 0.25f), Color.Transparent)
                                }
                            )
                        )
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content
            )
        }
    }
}

@Composable
fun KuroStatMetricTile(
    label: String,
    value: String,
    accent: Color? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val resolvedAccent = accent ?: kuro.accent
    val shape = RoundedCornerShape(18.dp)
    Surface(
        color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface,
        shape = shape,
        shadowElevation = if (liquidGlassActive) 0.dp else 2.dp,
        modifier = modifier
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = shape,
                        tintColor = kuro.bgSurface,
                        borderHighlight = Color.White,
                        borderLowlight = kuro.border,
                        cornerRadius = 18.dp,
                        accentGlow = resolvedAccent,
                        isDark = kuro.isDark
                    )
                } else {
                    Modifier
                        .border(
                            0.75.dp,
                            Brush.linearGradient(listOf(resolvedAccent.copy(alpha = 0.45f), kuro.border)),
                            shape
                        )
                        .clip(shape)
                }
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(resolvedAccent.copy(alpha = if (liquidGlassActive) 0.16f else 0.14f), Color.Transparent)
                    )
                )
                .padding(horizontal = 13.dp, vertical = 13.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(resolvedAccent)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun KuroEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    accent: Color? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val resolvedAccent = accent ?: kuro.accent
    val shape = RoundedCornerShape(if (liquidGlassActive) 22.dp else 18.dp)
    Surface(
        color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = shape,
                        tintColor = kuro.bgSurface,
                        borderHighlight = Color.White,
                        borderLowlight = kuro.border,
                        cornerRadius = 22.dp,
                        accentGlow = resolvedAccent,
                        isDark = kuro.isDark
                    )
                } else {
                    Modifier.border(0.75.dp, kuro.border.copy(alpha = 0.85f), shape)
                }
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(resolvedAccent.copy(alpha = 0.12f))
                    .border(0.75.dp, resolvedAccent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            ) {
                Icon(icon, contentDescription = null, tint = resolvedAccent, modifier = Modifier.size(26.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary,
                textAlign = TextAlign.Center
            )
            if (!primaryLabel.isNullOrBlank() && onPrimary != null) {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onPrimary,
                    colors = ButtonDefaults.buttonColors(containerColor = resolvedAccent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Text(primaryLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
            if (!secondaryLabel.isNullOrBlank() && onSecondary != null) {
                OutlinedButton(
                    onClick = onSecondary,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Text(secondaryLabel, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun KuroActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    accent: Color? = null,
    badgeCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val resolvedAccent = accent ?: kuro.accent
    val shape = RoundedCornerShape(if (liquidGlassActive) 18.dp else 14.dp)
    Surface(
        color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface,
        shape = shape,
        modifier = modifier
            .heightIn(min = 60.dp)
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = shape,
                        tintColor = kuro.bgSurface,
                        borderHighlight = Color.White,
                        borderLowlight = kuro.border,
                        cornerRadius = 18.dp,
                        accentGlow = resolvedAccent,
                        isDark = kuro.isDark
                    )
                } else {
                    Modifier
                        .border(0.75.dp, kuro.border.copy(alpha = 0.85f), shape)
                        .clip(shape)
                }
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(resolvedAccent.copy(alpha = 0.12f))
            ) {
                Icon(icon, contentDescription = null, tint = resolvedAccent, modifier = Modifier.size(19.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (badgeCount > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(resolvedAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeCount.toString(),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = resolvedAccent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun KuroHairlineChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color? = null
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val resolvedAccent = accentColor ?: kuro.accent
    val shape = RoundedCornerShape(if (liquidGlassActive) 999.dp else 11.dp)
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> kuro.bgSurface.copy(alpha = 0.55f)
            selected -> resolvedAccent.copy(alpha = if (liquidGlassActive) 0.24f else 0.16f)
            else -> kuro.bgSurface
        },
        animationSpec = tween(160),
        label = "chip_bg"
    )
    val border by animateColorAsState(
        targetValue = when {
            !enabled -> kuro.border.copy(alpha = 0.35f)
            selected -> resolvedAccent.copy(alpha = 0.85f)
            else -> kuro.border.copy(alpha = 0.72f)
        },
        animationSpec = tween(160),
        label = "chip_border"
    )
    val textColor = when {
        !enabled -> kuro.textMuted
        selected -> if (liquidGlassActive && kuro.isDark) Color.White else resolvedAccent
        else -> kuro.textSecondary
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 42.dp)
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = shape,
                        tintColor = bg,
                        borderHighlight = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
                        borderLowlight = border,
                        cornerRadius = 999.dp,
                        accentGlow = if (selected) resolvedAccent else null,
                        isDark = kuro.isDark,
                        elevated = selected
                    )
                } else {
                    Modifier
                        .clip(shape)
                        .background(bg)
                        .border(if (selected) 1.dp else 0.75.dp, border, shape)
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
