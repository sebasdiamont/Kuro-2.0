package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.AppSettings

val KuroShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun KuroTheme(
    settings: AppSettings,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val kuroColors = resolveKuroColors(
        themeMode = settings.theme,
        systemIsDark = systemDark,
        useCustomColors = settings.useCustomColors,
        customColors = settings.customThemeColors,
        accentHex = settings.accentColor
    )

    val onAccent = if (kuroColors.accent.relativeLuminance() > 0.6f) Color.Black else Color.White

    val m3Scheme = if (kuroColors.isDark) {
        darkColorScheme(
            primary = kuroColors.accent,
            onPrimary = onAccent,
            primaryContainer = kuroColors.accentSubtle,
            onPrimaryContainer = kuroColors.accentSecondary,
            secondary = kuroColors.accentSecondary,
            onSecondary = onAccent,
            background = kuroColors.bgBase,
            onBackground = kuroColors.textPrimary,
            surface = kuroColors.bgSurface,
            onSurface = kuroColors.textPrimary,
            surfaceVariant = kuroColors.bgElevated,
            onSurfaceVariant = kuroColors.textSecondary,
            outline = kuroColors.border,
            outlineVariant = kuroColors.borderSubtle,
            error = kuroColors.danger,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = kuroColors.accent,
            onPrimary = onAccent,
            primaryContainer = kuroColors.accentSubtle,
            onPrimaryContainer = kuroColors.accent,
            secondary = kuroColors.accentSecondary,
            onSecondary = Color.White,
            background = kuroColors.bgBase,
            onBackground = kuroColors.textPrimary,
            surface = kuroColors.bgSurface,
            onSurface = kuroColors.textPrimary,
            surfaceVariant = kuroColors.bgElevated,
            onSurfaceVariant = kuroColors.textSecondary,
            outline = kuroColors.border,
            outlineVariant = kuroColors.borderSubtle,
            error = kuroColors.danger,
            onError = Color.White
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !kuroColors.isDark
                isAppearanceLightNavigationBars = !kuroColors.isDark
            }
        }
    }

    val kuroStrings = resolveKuroStrings(settings.language)

    CompositionLocalProvider(
        LocalKuroColors provides kuroColors,
        LocalKuroStrings provides kuroStrings
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = KuroTypography,
            shapes = KuroShapes,
            content = content
        )
    }
}
