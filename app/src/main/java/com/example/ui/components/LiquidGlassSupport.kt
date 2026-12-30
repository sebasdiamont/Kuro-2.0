package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LocalLiquidGlassActive = staticCompositionLocalOf { false }

object LiquidGlassSupport {
    private val XIAOMI_BRANDS = setOf("xiaomi", "redmi", "poco")

    fun isXiaomiOrHyperOs(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        if (manufacturer in XIAOMI_BRANDS || brand in XIAOMI_BRANDS) {
            return true
        }
        val hyperOsVersion = readSystemProperty("ro.mi.os.version.name")
        val miuiVersion = readSystemProperty("ro.miui.ui.version.name")
        return hyperOsVersion.isNotBlank() || miuiVersion.isNotBlank()
    }

    fun isCrossWindowBlurEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            val windowManager = context.getSystemService(WindowManager::class.java)
            windowManager?.isCrossWindowBlurEnabled == true
        } catch (_: Throwable) {
            false
        }
    }

    fun isNativelySupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            isCrossWindowBlurEnabled(context) || isXiaomiOrHyperOs()
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String {
        return try {
            val systemProperties = Class.forName("android.os.SystemProperties")
            val getMethod = systemProperties.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String).orEmpty().trim()
        } catch (_: Throwable) {
            ""
        }
    }
}

@Composable
fun rememberLiquidGlassActive(manualOverride: Boolean): Boolean {
    val context = LocalContext.current
    val nativelySupported = remember(context) {
        LiquidGlassSupport.isNativelySupported(context)
    }
    return manualOverride || nativelySupported
}

fun Modifier.liquidGlassSurface(
    active: Boolean,
    shape: Shape,
    tintColor: Color,
    borderHighlight: Color,
    borderLowlight: Color,
    cornerRadius: Dp = 18.dp
): Modifier {
    if (!active) {
        return this
            .clip(shape)
            .background(color = tintColor.copy(alpha = 0.96f), shape = shape)
            .border(
                width = 1.dp,
                color = borderLowlight.copy(alpha = 0.45f),
                shape = shape
            )
    }

    // En Build.VERSION.SDK_INT >= Build.VERSION_CODES.S se mantiene esta capa segura
    // sin desenfocar texto hijo. Si se desea desenfoque óptico real con
    // RenderEffect.createBlurEffect, debe aplicarse únicamente sobre una capa de fondo
    // independiente detrás del contenido.
    val surfaceAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.72f else 0.84f
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            borderHighlight.copy(alpha = 0.85f),
            borderLowlight.copy(alpha = 0.30f),
            borderHighlight.copy(alpha = 0.40f)
        )
    )
    return this
        .clip(shape)
        .background(color = tintColor.copy(alpha = surfaceAlpha), shape = shape)
        .border(
            width = 1.dp,
            brush = borderBrush,
            shape = shape
        )
}
