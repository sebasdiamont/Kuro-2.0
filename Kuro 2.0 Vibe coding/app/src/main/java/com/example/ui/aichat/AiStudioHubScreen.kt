package com.example.ui.aichat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.TranslationProviderProfile
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.liquidGlassSurface
import com.example.ui.gen.AiGeneratorScreen
import com.example.ui.gen.GenViewModel
import com.example.ui.theme.LocalKuroColors

private enum class AiStudioModule(val labelEs: String) {
    CHAT("Conversación IA"),
    IMAGES("Imágenes")
}

/**
 * Unified top-level hub for the "Generación con IA" tab, cleanly separating:
 *  - Conversación IA: independent AI character chat module.
 *  - Imágenes: existing local image generation + image enhancement/upscaling.
 *
 * Both ViewModels remain activity-scoped so switching modules never cancels or
 * loses an active image generation or streaming chat reply.
 */
@Composable
fun AiStudioHubScreen(
    genViewModel: GenViewModel,
    aiChatViewModel: AiChatViewModel,
    translationProviders: List<TranslationProviderProfile>,
    onOpenEnhancer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    var activeModule by rememberSaveable { mutableStateOf(AiStudioModule.CHAT) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (liquidGlassActive) Modifier else Modifier.background(kuro.bgBase))
    ) {
        Surface(
            color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    AiStudioModule.entries.forEach { module ->
                        val selected = activeModule == module
                        val pillShape = RoundedCornerShape(if (liquidGlassActive) 14.dp else 10.dp)
                        Surface(
                            color = if (liquidGlassActive) Color.Transparent else if (selected) kuro.accentSubtle else kuro.bgCard,
                            shape = pillShape,
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (liquidGlassActive) {
                                        Modifier.liquidGlassSurface(
                                            active = true,
                                            shape = pillShape,
                                            tintColor = if (selected) kuro.accentSubtle else kuro.bgCard,
                                            borderHighlight = if (selected) kuro.accent else if (kuro.isDark) Color.White else kuro.border,
                                            borderLowlight = if (selected) kuro.accent.copy(alpha = 0.45f) else kuro.borderSubtle,
                                            cornerRadius = 14.dp,
                                            accentGlow = if (selected) kuro.accent else null,
                                            isDark = kuro.isDark,
                                            elevated = selected
                                        )
                                    } else {
                                        Modifier.border(
                                            width = if (selected) 1.25.dp else 0.75.dp,
                                            color = if (selected) kuro.accent else kuro.borderSubtle,
                                            shape = pillShape
                                        )
                                    }
                                )
                                .clip(pillShape)
                                .clickable { activeModule = module }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = if (module == AiStudioModule.IMAGES) Icons.Default.Image else Icons.Default.Forum,
                                    contentDescription = null,
                                    tint = if (selected) kuro.accentSecondary else kuro.textSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = module.labelEs,
                                    style = MaterialTheme.typography.labelLarge,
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
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeModule) {
                AiStudioModule.IMAGES -> AiGeneratorScreen(
                    genViewModel = genViewModel,
                    onOpenEnhancer = onOpenEnhancer,
                    modifier = Modifier.fillMaxSize()
                )
                AiStudioModule.CHAT -> AiChatScreen(
                    aiChatViewModel = aiChatViewModel,
                    genViewModel = genViewModel,
                    translationProviders = translationProviders,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
