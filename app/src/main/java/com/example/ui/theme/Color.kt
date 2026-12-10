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
    val infoAccent: Color = Color(0xFF38BDF8),
    val success: Color = Color(0xFF10B981),
    val warning: Color = Color(0xFFF59E0B),
    val danger: Color = Color(0xFFF43F5E),
    val isDark: Boolean = true
)

val DarkKuroColors = KuroColors(
    bgBase = Color(0xFF0B0C10),
    bgSurface = Color(0xFF13151C),
    bgCard = Color(0xFF191B24),
    bgElevated = Color(0xFF222532),
    bgInput = Color(0xFF101218),
    border = Color(0xFF282B38),
    borderSubtle = Color(0xFF3B4054),
    textPrimary = Color(0xFFF4F5F8),
    textSecondary = Color(0xFFA6ACBE),
    textMuted = Color(0xFF72788D),
    accent = Color(0xFF8B5CF6),
    accentSecondary = Color(0xFFA78BFA),
    accentSubtle = Color(0x288B5CF6),
    infoAccent = Color(0xFF38BDF8),
    isDark = true
)

val AmoledKuroColors = KuroColors(
    bgBase = Color(0xFF000000),
    bgSurface = Color(0xFF08090D),
    bgCard = Color(0xFF0E0F15),
    bgElevated = Color(0xFF171923),
    bgInput = Color(0xFF07080B),
    border = Color(0xFF20222D),
    borderSubtle = Color(0xFF2C2F3E),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA6ACBE),
    textMuted = Color(0xFF747A8F),
    accent = Color(0xFF8B5CF6),
    accentSecondary = Color(0xFFA78BFA),
    accentSubtle = Color(0x338B5CF6),
    infoAccent = Color(0xFF38BDF8),
    isDark = true
)

val LightKuroColors = KuroColors(
    bgBase = Color(0xFFF6F7FB),
    bgSurface = Color(0xFFFFFFFF),
    bgCard = Color(0xFFFFFFFF),
    bgElevated = Color(0xFFEDEFF5),
    bgInput = Color(0xFFF8F9FC),
    border = Color(0xFFE0E4EE),
    borderSubtle = Color(0xFFC9D0E0),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF334155),
    textMuted = Color(0xFF64748B),
    accent = Color(0xFF7C3AED),
    accentSecondary = Color(0xFF6D28D9),
    accentSubtle = Color(0x1F7C3AED),
    infoAccent = Color(0xFF0284C7),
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
