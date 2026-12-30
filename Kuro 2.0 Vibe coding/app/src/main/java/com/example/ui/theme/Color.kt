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
    val infoAccent: Color = Color(0xFF5EEAD4),
    val success: Color = Color(0xFF34D399),
    val warning: Color = Color(0xFFFBBF24),
    val danger: Color = Color(0xFFFB7185),
    val glassHighlight: Color = Color(0x26FFFFFF),
    val isDark: Boolean = true
)

val DarkKuroColors = KuroColors(
    bgBase = Color(0xFF070811),
    bgSurface = Color(0xFF101222),
    bgCard = Color(0xFF15182D),
    bgElevated = Color(0xFF1E2240),
    bgInput = Color(0xFF0B0D18),
    border = Color(0xFF282D50),
    borderSubtle = Color(0xFF3A4170),
    textPrimary = Color(0xFFF5F6FF),
    textSecondary = Color(0xFFB4B9D9),
    textMuted = Color(0xFF7A81AC),
    accent = Color(0xFF8E7BFF),
    accentSecondary = Color(0xFF67E8F9),
    accentSubtle = Color(0x2B8E7BFF),
    infoAccent = Color(0xFF5EEAD4),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFB7185),
    glassHighlight = Color(0x26FFFFFF),
    isDark = true
)

val AmoledKuroColors = KuroColors(
    bgBase = Color(0xFF000000),
    bgSurface = Color(0xFF0A0B16),
    bgCard = Color(0xFF111326),
    bgElevated = Color(0xFF1A1E38),
    bgInput = Color(0xFF06070E),
    border = Color(0xFF24294A),
    borderSubtle = Color(0xFF343B68),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFB8BDE0),
    textMuted = Color(0xFF7D85B2),
    accent = Color(0xFF9482FF),
    accentSecondary = Color(0xFF67E8F9),
    accentSubtle = Color(0x309482FF),
    infoAccent = Color(0xFF5EEAD4),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFB7185),
    glassHighlight = Color(0x26FFFFFF),
    isDark = true
)

val LightKuroColors = KuroColors(
    bgBase = Color(0xFFF4F3FB),
    bgSurface = Color(0xFFFFFFFF),
    bgCard = Color(0xFFFFFFFF),
    bgElevated = Color(0xFFE9E7F7),
    bgInput = Color(0xFFF1EFFA),
    border = Color(0xFFDCD8F0),
    borderSubtle = Color(0xFFC8C2E6),
    textPrimary = Color(0xFF14122B),
    textSecondary = Color(0xFF423E66),
    textMuted = Color(0xFF6D6894),
    accent = Color(0xFF6D58F5),
    accentSecondary = Color(0xFF0EA5E9),
    accentSubtle = Color(0x1E6D58F5),
    infoAccent = Color(0xFF0D9488),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFE11D48),
    glassHighlight = Color(0xB3FFFFFF),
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
            glassHighlight = if (isDark) Color(0x26FFFFFF) else Color(0xB3FFFFFF),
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
