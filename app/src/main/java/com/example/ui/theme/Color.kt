package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.AppThemeMode
import com.example.data.model.CustomThemeColors

@Immutable
data class KuroColors(
    val bgBase: Color,
    val bgSurface: Color,
    val bgCard: Color,
    val bgElevated: Color,
    val bgInput: Color,
    val border: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSecondary: Color,
    val accentSubtle: Color,
    val infoAccent: Color = Color(0xFF5B9BD5),
    val success: Color = Color(0xFF2EA075),
    val warning: Color = Color(0xFFD99526),
    val danger: Color = Color(0xFFDC4C64),
    val isDark: Boolean = true
)

val DarkKuroColors = KuroColors(
    bgBase = Color(0xFF0C0C0F),
    bgSurface = Color(0xFF141418),
    bgCard = Color(0xFF1A1A20),
    bgElevated = Color(0xFF23232B),
    bgInput = Color(0xFF101014),
    border = Color(0xFF272730),
    borderSubtle = Color(0xFF353542),
    textPrimary = Color(0xFFF2F1EE),
    textSecondary = Color(0xFFA8A7B0),
    textMuted = Color(0xFF73727D),
    accent = Color(0xFF7C6CF0),
    accentSecondary = Color(0xFF9D92F4),
    accentSubtle = Color(0x1F7C6CF0),
    infoAccent = Color(0xFF5B9BD5),
    success = Color(0xFF2EA075),
    warning = Color(0xFFD99526),
    danger = Color(0xFFDC4C64),
    isDark = true
)

val AmoledKuroColors = KuroColors(
    bgBase = Color(0xFF000000),
    bgSurface = Color(0xFF0B0B0E),
    bgCard = Color(0xFF121216),
    bgElevated = Color(0xFF1B1B22),
    bgInput = Color(0xFF08080A),
    border = Color(0xFF23232B),
    borderSubtle = Color(0xFF31313D),
    textPrimary = Color(0xFFF7F6F3),
    textSecondary = Color(0xFFA9A8B2),
    textMuted = Color(0xFF74737E),
    accent = Color(0xFF7C6CF0),
    accentSecondary = Color(0xFF9D92F4),
    accentSubtle = Color(0x227C6CF0),
    infoAccent = Color(0xFF5B9BD5),
    success = Color(0xFF2EA075),
    warning = Color(0xFFD99526),
    danger = Color(0xFFDC4C64),
    isDark = true
)

val LightKuroColors = KuroColors(
    bgBase = Color(0xFFF7F6F2),
    bgSurface = Color(0xFFFFFFFF),
    bgCard = Color(0xFFFFFFFF),
    bgElevated = Color(0xFFEAE8E1),
    bgInput = Color(0xFFF3F2ED),
    border = Color(0xFFE2DFD7),
    borderSubtle = Color(0xFFCEC9BE),
    textPrimary = Color(0xFF18181B),
    textSecondary = Color(0xFF47464F),
    textMuted = Color(0xFF6F6D78),
    accent = Color(0xFF6254C9),
    accentSecondary = Color(0xFF5244B5),
    accentSubtle = Color(0x166254C9),
    infoAccent = Color(0xFF2B6CB0),
    success = Color(0xFF1F7A59),
    warning = Color(0xFFB7791F),
    danger = Color(0xFFC5304F),
    isDark = false
)

val LocalKuroColors = staticCompositionLocalOf { AmoledKuroColors }

fun parseHexColor(hex: String, fallback: Color): Color {
    val clean = hex.trim().removePrefix("#")
    return try {
        when (clean.length) {
            6 -> Color(("FF$clean").toLong(16))
            8 -> Color(clean.toLong(16))
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

fun Color.relativeLuminance(): Float {
    return 0.2126f * red + 0.7152f * green + 0.0722f * blue
}

fun resolveKuroColors(
    themeMode: AppThemeMode,
    systemIsDark: Boolean,
    useCustomColors: Boolean,
    customColors: CustomThemeColors,
    accentHex: String
): KuroColors {
    if (useCustomColors) {
        val bg = parseHexColor(customColors.background, AmoledKuroColors.bgBase)
        val cards = parseHexColor(customColors.cards, AmoledKuroColors.bgCard)
        val elevated = parseHexColor(customColors.elevated, AmoledKuroColors.bgElevated)
        val primary = parseHexColor(customColors.primary, AmoledKuroColors.accent)
        val secondary = parseHexColor(customColors.secondary, AmoledKuroColors.accentSecondary)
        val textPrim = parseHexColor(customColors.textPrimary, AmoledKuroColors.textPrimary)
        val textSec = parseHexColor(customColors.textSecondary, AmoledKuroColors.textSecondary)
        val borders = parseHexColor(customColors.borders, AmoledKuroColors.border)
        val isDark = bg.relativeLuminance() < 0.45f
        return KuroColors(
            bgBase = bg,
            bgSurface = cards,
            bgCard = cards,
            bgElevated = elevated,
            bgInput = cards,
            border = borders,
            borderSubtle = borders,
            textPrimary = textPrim,
            textSecondary = textSec,
            textMuted = textSec.copy(alpha = 0.75f),
            accent = primary,
            accentSecondary = secondary,
            accentSubtle = primary.copy(alpha = 0.16f),
            infoAccent = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
            isDark = isDark
        )
    }

    val base = when (themeMode) {
        AppThemeMode.AMOLED -> AmoledKuroColors
        AppThemeMode.DARK -> DarkKuroColors
        AppThemeMode.LIGHT -> LightKuroColors
        AppThemeMode.SYSTEM -> if (systemIsDark) DarkKuroColors else LightKuroColors
    }
    val customAccent = parseHexColor(accentHex, base.accent)
    return base.copy(
        accent = customAccent,
        accentSubtle = customAccent.copy(alpha = if (base.isDark) 0.18f else 0.12f)
    )
}
