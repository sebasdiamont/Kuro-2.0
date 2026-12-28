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
                    .height(if (subtitle.isNullOrBlank()) 20.dp else 30.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(kuro.accent, kuro.accentSecondary.copy(alpha = 0.7f))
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(kuro.bgSurface)
                    .border(0.75.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.accent,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(15.dp)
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
    cornerRadius: Dp = 18.dp,
    containerColor: Color? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    val resolvedAccent = accentColor ?: kuro.accent
    val shape = RoundedCornerShape(cornerRadius)
    val bg = containerColor ?: if (highlighted) kuro.bgElevated else kuro.bgSurface
    val borderColor = if (highlighted) resolvedAccent.copy(alpha = 0.52f) else kuro.border.copy(alpha = 0.72f)

    Surface(
        color = bg,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(width = if (highlighted) 1.dp else 0.75.dp, color = borderColor, shape = shape)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (highlighted) {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(resolvedAccent.copy(alpha = 0.08f), Color.Transparent)
                            )
                        )
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(kuro.bgElevated.copy(alpha = 0.25f), Color.Transparent)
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
    val resolvedAccent = accent ?: kuro.accent
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = kuro.bgSurface,
        shape = shape,
        modifier = modifier
            .border(0.75.dp, kuro.border.copy(alpha = 0.72f), shape)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(resolvedAccent.copy(alpha = 0.09f), Color.Transparent)
                    )
                )
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(resolvedAccent)
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(resolvedAccent.copy(alpha = 0.55f))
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
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted,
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
    val resolvedAccent = accent ?: kuro.accent
    val shape = RoundedCornerShape(22.dp)
    Surface(
        color = kuro.bgSurface,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.border.copy(alpha = 0.72f), shape)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(resolvedAccent.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
                .padding(horizontal = 24.dp, vertical = 34.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(resolvedAccent.copy(alpha = 0.2f), resolvedAccent.copy(alpha = 0.08f))
                        )
                    )
                    .border(0.75.dp, resolvedAccent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            ) {
                Icon(icon, contentDescription = null, tint = resolvedAccent, modifier = Modifier.size(27.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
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
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(primaryLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
            if (!secondaryLabel.isNullOrBlank() && onSecondary != null) {
                OutlinedButton(
                    onClick = onSecondary,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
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
    val resolvedAccent = accent ?: kuro.accent
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = kuro.bgSurface,
        shape = shape,
        modifier = modifier
            .heightIn(min = 62.dp)
            .border(0.75.dp, kuro.border.copy(alpha = 0.72f), shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(resolvedAccent.copy(alpha = 0.06f), Color.Transparent)
                    )
                )
                .padding(horizontal = 13.dp, vertical = 11.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(resolvedAccent.copy(alpha = 0.22f), resolvedAccent.copy(alpha = 0.08f))
                        )
                    )
                    .border(0.5.dp, resolvedAccent.copy(alpha = 0.28f), RoundedCornerShape(11.dp))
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
    val resolvedAccent = accentColor ?: kuro.accent
    val shape = RoundedCornerShape(11.dp)
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> kuro.bgSurface.copy(alpha = 0.55f)
            selected -> resolvedAccent.copy(alpha = 0.16f)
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
        selected -> resolvedAccent
        else -> kuro.textSecondary
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.dp else 0.75.dp, border, shape)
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
