package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.resolveLanguageCode
import kotlinx.coroutines.launch

private data class OnboardingSlide(
    val badge: String,
    val title: String,
    val body: String,
    val icon: ImageVector?,
    val glyphText: String?,
    val highlights: List<String>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    currentLanguagePref: String,
    onSelectLanguage: (String) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()
    var showLangMenu by remember { mutableStateOf(false) }
    val resolvedCode = resolveLanguageCode(currentLanguagePref)

    val slides = remember(s) {
        listOf(
            OnboardingSlide(
                badge = s.slide1Subtitle,
                title = s.slide1Title,
                body = s.slide1Body,
                icon = null,
                glyphText = "讀",
                highlights = if (s.isEnglish) {
                    listOf("100% Offline", "No Accounts", "Zero Tracking")
                } else {
                    listOf("100% Offline", "Sin cuentas", "Privacidad total")
                }
            ),
            OnboardingSlide(
                badge = s.slide2Subtitle,
                title = s.slide2Title,
                body = s.slide2Body,
                icon = Icons.Default.FolderCopy,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("1. Open Chapter", "2. Capture Images", "3. + Add Chapter", "4. Finish Manga")
                } else {
                    listOf("1. Abrir Capítulo", "2. Capturar Imágenes", "3. + Añadir capítulo", "4. Finalizar manga")
                }
            ),
            OnboardingSlide(
                badge = s.slide3Subtitle,
                title = s.slide3Title,
                body = s.slide3Body,
                icon = Icons.AutoMirrored.Filled.MenuBook,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("Webtoon / RTL / LTR", "PDF & EPUB Fonts", "Bookmarks & Zoom")
                } else {
                    listOf("Cascada / RTL / LTR", "PDF y Fuentes EPUB", "Marcadores y Zoom")
                }
            ),
            OnboardingSlide(
                badge = s.slide4Subtitle,
                title = s.slide4Title,
                body = s.slide4Body,
                icon = Icons.Default.CollectionsBookmark,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("Series & Volumes", "Custom Collections", "Reading History")
                } else {
                    listOf("Series y Tomos", "Colecciones", "Historial y Estadísticas")
                }
            ),
            OnboardingSlide(
                badge = s.slide5Subtitle,
                title = s.slide5Title,
                body = s.slide5Body,
                icon = Icons.Default.Backup,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("JSON & Full ZIP", "AMOLED Themes", "8-Color Editor")
                } else {
                    listOf("JSON y ZIP Completo", "Temas AMOLED", "Editor 8 Colores")
                }
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val isLastPage = pagerState.currentPage == slides.lastIndex

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(kuro.bgBase)
            .background(
                Brush.radialGradient(
                    listOf(kuro.accent.copy(alpha = 0.2f), Color.Transparent),
                    radius = 900f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top bar with Language selector button & step badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(kuro.bgCard)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable { showLangMenu = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("onboarding_language_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = s.languageSectionTitle,
                            tint = kuro.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = when (currentLanguagePref.lowercase()) {
                                "es" -> "Español"
                                "en" -> "English"
                                else -> if (resolvedCode == "en") "Auto (English)" else "Auto (Español)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                    }

                    DropdownMenu(
                        expanded = showLangMenu,
                        onDismissRequest = { showLangMenu = false },
                        containerColor = kuro.bgCard
                    ) {
                        DropdownMenuItem(
                            text = { Text(s.languageAuto, color = if (currentLanguagePref == "system") kuro.accent else kuro.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Language, null, tint = kuro.accent) },
                            onClick = { onSelectLanguage("system"); showLangMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Español", color = if (currentLanguagePref == "es") kuro.accent else kuro.textPrimary) },
                            onClick = { onSelectLanguage("es"); showLangMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("English", color = if (currentLanguagePref == "en") kuro.accent else kuro.textPrimary) },
                            onClick = { onSelectLanguage("en"); showLangMenu = false }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(kuro.bgCard)
                        .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${slides.size}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
            }

            // Central Pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { index ->
                val slide = slides[index]
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                    ) {
                        // Hero Emblem Card
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(124.dp)
                                .clip(RoundedCornerShape(30.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            kuro.accent.copy(alpha = 0.28f),
                                            kuro.bgCard
                                        )
                                    )
                                )
                                .border(
                                    1.5.dp,
                                    Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary.copy(alpha = 0.35f))),
                                    RoundedCornerShape(30.dp)
                                )
                        ) {
                            if (slide.glyphText != null) {
                                Text(
                                    text = slide.glyphText,
                                    fontSize = 58.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                            } else if (slide.icon != null) {
                                Icon(
                                    imageVector = slide.icon,
                                    contentDescription = slide.title,
                                    tint = kuro.accent,
                                    modifier = Modifier.size(54.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Subtitle Pill
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(kuro.accentSubtle)
                                .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                                .padding(horizontal = 14.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = slide.badge,
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Surface(
                            color = kuro.bgCard.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                            ) {
                                Text(
                                    text = slide.body,
                                    style = MaterialTheme.typography.bodyMedium,
                                    lineHeight = 22.sp,
                                    color = kuro.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    slide.highlights.forEach { tag ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(kuro.bgElevated)
                                                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = tag,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (index == 0) {
                            Spacer(modifier = Modifier.height(16.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(
                                    "system" to s.languageAuto,
                                    "es" to "Español",
                                    "en" to "English"
                                ).forEach { (code, label) ->
                                    val selected = currentLanguagePref.equals(code, ignoreCase = true)
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
                                            .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable { onSelectLanguage(code) }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) kuro.accent else kuro.textSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Navigation Bar: Skip (left) | Dots (center) | Continue (right)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                // Bottom-Left Skip Button
                TextButton(
                    onClick = onFinish,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_skip_button")
                ) {
                    Text(
                        text = s.skipBtn,
                        style = MaterialTheme.typography.labelLarge,
                        color = kuro.textSecondary
                    )
                }

                // Animated Dot Indicators
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(slides.size) { i ->
                        val active = i == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 22.dp else 7.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "onboarding_dot"
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(if (active) kuro.accent else kuro.borderSubtle)
                        )
                    }
                }

                // Bottom-Right Continue / Start Button
                Button(
                    onClick = {
                        if (isLastPage) {
                            onFinish()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_continue_button")
                ) {
                    AnimatedContent(
                        targetState = if (isLastPage) s.startBtn else s.continueBtn,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "onboarding_cta"
                    ) { cta ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = cta,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
