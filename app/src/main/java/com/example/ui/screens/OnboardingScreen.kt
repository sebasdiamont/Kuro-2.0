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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import android.net.Uri
import androidx.compose.material.icons.filled.AccountCircle
import com.example.data.account.AccountSyncPreferences
import com.example.data.account.AccountTransparencySummary
import com.example.data.ai.LocalAiModelSpec
import com.example.data.ai.LocalAiModelState
import com.example.ui.component.AiModelDownloadList
import com.example.ui.component.AiRamBudgetSelector
import com.example.ui.components.KuroAccountModalDialog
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

private const val AI_SLIDE_INDEX = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    currentLanguagePref: String,
    onSelectLanguage: (String) -> Unit,
    currentAiMaxRamMb: Int = 0,
    onSelectAiMaxRamMb: (Int) -> Unit = {},
    aiModelStates: List<LocalAiModelState> = emptyList(),
    downloadingAiModelId: String? = null,
    onDownloadAiModel: (LocalAiModelSpec) -> Unit = {},
    onCancelAiModelDownload: () -> Unit = {},
    onDeleteAiModel: (LocalAiModelSpec) -> Unit = {},
    accountState: AccountTransparencySummary = AccountTransparencySummary(),
    accountBusy: Boolean = false,
    accountAuthError: String? = null,
    onClearAccountAuthError: () -> Unit = {},
    onSignInOrCreateAccount: (String, String, String, Boolean, AccountSyncPreferences) -> Unit = { _, _, _, _, _ -> },
    onSwitchAccount: (String, String) -> Unit = { _, _ -> },
    onVerifySignInCode: (String) -> Unit = {},
    onResendSignInCode: () -> Unit = {},
    onCancelPendingSignIn: () -> Unit = {},
    onSignOutAccount: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    onUpdateAccountSyncPrefs: (AccountSyncPreferences) -> Unit = {},
    onSyncAccountNow: () -> Unit = {},
    onLinkAccountSyncFolder: (Uri) -> Unit = {},
    onUnlinkAccountSyncFolder: () -> Unit = {},
    onExportAccountSnapshot: (Uri) -> Unit = {},
    onImportAccountSnapshot: (Uri, String, String) -> Unit = { _, _, _ -> },
    onSaveAccountVerificationEndpoint: (String) -> Unit = {},
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()
    var showLangMenu by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var aiSlideTab by remember { mutableIntStateOf(0) }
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
                    listOf("100% Offline", "All Formats", "AES-256 Vault")
                } else {
                    listOf("100% Offline", "Todos los formatos", "Baúl AES-256")
                }
            ),
            OnboardingSlide(
                badge = s.slide2Subtitle,
                title = s.slide2Title,
                body = s.slide2Body,
                icon = Icons.Default.FolderCopy,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("AdGuard DNS", "Manga Capture", "URL Novels", "Web Videos")
                } else {
                    listOf("AdGuard DNS", "Captura Manga", "Novelas URL", "Vídeos Web")
                }
            ),
            OnboardingSlide(
                badge = s.slide3Subtitle,
                title = s.slide3Title,
                body = s.slide3Body,
                icon = Icons.Default.Translate,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("Free Built-in", "Bubble Split OCR", "Optional APIs")
                } else {
                    listOf("Gratis sin clave", "Separación OCR", "APIs opcionales")
                }
            ),
            OnboardingSlide(
                badge = s.slide4Subtitle,
                title = s.slide4Title,
                body = s.slide4Body,
                icon = Icons.AutoMirrored.Filled.MenuBook,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("Paginated Mode", "Free Built-in", "Recoverable Backup")
                } else {
                    listOf("Modo Paginado", "Gratis sin clave", "Respaldo Recuperable")
                }
            ),
            OnboardingSlide(
                badge = s.slide5Subtitle,
                title = s.slide5Title,
                body = s.slide5Body,
                icon = Icons.Default.Backup,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("Series & Vault", "Downloads & Videos", "JSON / ZIP & Themes")
                } else {
                    listOf("Series y Baúl", "Descargas y Vídeos", "Copias y Temas")
                }
            ),
            OnboardingSlide(
                badge = s.slide6Subtitle,
                title = s.slide6Title,
                body = s.slide6Body,
                icon = Icons.Default.AutoAwesome,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("2× / 4× RealESRGAN", "Custom RAM Budget", "100% On-Device")
                } else {
                    listOf("RealESRGAN 2× / 4×", "RAM Configurable", "100% Local")
                }
            ),
            OnboardingSlide(
                badge = s.slide7Subtitle,
                title = s.slide7Title,
                body = s.slide7Body,
                icon = Icons.Default.Headphones,
                glyphText = null,
                highlights = if (s.isEnglish) {
                    listOf("Local AI Generator", "TTS Audiobooks", "Private & Offline")
                } else {
                    listOf("Generador IA Local", "Audiolibro TTS", "Privado y Offline")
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
                    listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent),
                    radius = 850f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            // Top bar with Language selector button & step counter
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
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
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
                                else -> if (resolvedCode == "en") "Auto (EN)" else "Auto (ES)"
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgCard)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${slides.size}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
            }

            // Central Pager with safe scrolling & clean spatial hierarchy
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { index ->
                val slide = slides[index]
                val bodyLines = remember(slide.body) {
                    slide.body.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                }
                val isAiConfigTabActive = index == AI_SLIDE_INDEX && aiSlideTab == 1
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (isAiConfigTabActive) Arrangement.Top else Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 14.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                    ) {
                        if (!isAiConfigTabActive) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                kuro.accent.copy(alpha = 0.22f),
                                                kuro.bgCard
                                            )
                                        )
                                    )
                                    .border(
                                        1.2.dp,
                                        kuro.accent.copy(alpha = 0.48f),
                                        RoundedCornerShape(26.dp)
                                    )
                            ) {
                                if (slide.glyphText != null) {
                                    Text(
                                        text = slide.glyphText,
                                        fontSize = 46.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                } else if (slide.icon != null) {
                                    Icon(
                                        imageVector = slide.icon,
                                        contentDescription = slide.title,
                                        tint = kuro.accent,
                                        modifier = Modifier.size(44.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        Text(
                            text = slide.badge,
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        if (index == AI_SLIDE_INDEX) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                    .padding(5.dp)
                            ) {
                                val tabLabels = if (s.isEnglish) {
                                    listOf("Overview", "RAM & AI Models")
                                } else {
                                    listOf("Resumen IA", "RAM y Modelos IA")
                                }
                                tabLabels.forEachIndexed { tIdx, label ->
                                    val sel = aiSlideTab == tIdx
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (sel) kuro.accent else Color.Transparent)
                                            .clickable { aiSlideTab = tIdx }
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                            .testTag(if (tIdx == 0) "onboarding_ai_tab_summary" else "onboarding_ai_tab_setup")
                                    ) {
                                        Icon(
                                            imageVector = if (tIdx == 0) Icons.Default.AutoAwesome else Icons.Default.Tune,
                                            contentDescription = null,
                                            tint = if (sel) Color.White else kuro.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (sel) Color.White else kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (isAiConfigTabActive) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    color = kuro.bgCard,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                                        .testTag("onboarding_ai_ram_card")
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(14.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Memory,
                                                contentDescription = null,
                                                tint = kuro.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (s.isEnglish) {
                                                    "How much RAM can Kuro use?"
                                                } else {
                                                    "¿Cuánta RAM dejar usar a la app?"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary
                                            )
                                        }
                                        Text(
                                            text = if (s.isEnglish) {
                                                "Allocating more RAM enables larger AI blocks and parallel workers to finish much faster."
                                            } else {
                                                "Más RAM permite bloques neuronales más grandes y doble sesión para mejorar páginas mucho más rápido."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                        AiRamBudgetSelector(
                                            configuredRamMb = currentAiMaxRamMb,
                                            onSelectRamMb = onSelectAiMaxRamMb,
                                            compact = true
                                        )
                                    }
                                }

                                Surface(
                                    color = kuro.bgCard,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                                        .testTag("onboarding_ai_models_card")
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(14.dp)
                                    ) {
                                        Text(
                                            text = if (s.isEnglish) {
                                                "Download local AI models (ONNX)"
                                            } else {
                                                "Descargar modelos de IA local (ONNX)"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = if (s.isEnglish) {
                                                "Optional now — you can download the neural models right here or later from the Enhancer."
                                            } else {
                                                "Descárgalos ahora si quieres tener la IA lista al instante, o más tarde desde el Mejorador."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                        AiModelDownloadList(
                                            modelStates = aiModelStates,
                                            downloadingModelId = downloadingAiModelId,
                                            onDownloadModel = onDownloadAiModel,
                                            onCancelDownload = onCancelAiModelDownload,
                                            onDeleteModel = onDeleteAiModel
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)
                                ) {
                                    if (bodyLines.size <= 1) {
                                        Text(
                                            text = slide.body,
                                            style = MaterialTheme.typography.bodyMedium,
                                            lineHeight = 22.sp,
                                            color = kuro.textSecondary,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        bodyLines.forEach { line ->
                                            Text(
                                                text = line,
                                                style = MaterialTheme.typography.bodyMedium,
                                                lineHeight = 20.sp,
                                                color = kuro.textSecondary,
                                                textAlign = TextAlign.Start,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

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
                                                    .padding(horizontal = 11.dp, vertical = 6.dp)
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

                                    if (index == AI_SLIDE_INDEX) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        OutlinedButton(
                                            onClick = { aiSlideTab = 1 },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("onboarding_open_ai_setup_tab_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = null,
                                                tint = kuro.accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (s.isEnglish) {
                                                    "Configure RAM & download AI models"
                                                } else {
                                                    "Configurar RAM y descargar modelos IA"
                                                },
                                                color = kuro.accent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (index == 1) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                color = kuro.warning.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.2.dp, kuro.warning.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                    .testTag("onboarding_adguard_url_tip")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(kuro.warning.copy(alpha = 0.2f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = s.slide2AdGuardTipTitle,
                                            tint = kuro.warning,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = s.slide2AdGuardTipTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.warning
                                        )
                                        Text(
                                            text = s.slide2AdGuardTipBody,
                                            style = MaterialTheme.typography.bodySmall,
                                            lineHeight = 19.sp,
                                            color = kuro.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        if (index == 0) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (accountState.isSignedIn) kuro.success.copy(alpha = 0.5f) else kuro.border,
                                        RoundedCornerShape(18.dp)
                                    )
                                    .testTag("onboarding_optional_signin_card")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (accountState.isSignedIn) kuro.success.copy(alpha = 0.16f) else kuro.accentSubtle)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AccountCircle,
                                                contentDescription = null,
                                                tint = if (accountState.isSignedIn) kuro.success else kuro.accent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (accountState.isSignedIn) {
                                                    if (s.isEnglish) "Signed in: ${accountState.activeEmail}" else "Sesión activa: ${accountState.activeEmail}"
                                                } else {
                                                    if (s.isEnglish) "Works 100% without signing in" else "Funciona sin iniciar sesión"
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (s.isEnglish) {
                                                    "Optional: sign in with email to keep basic reading progress, bookmarks & preferences — you choose every category saved."
                                                } else {
                                                    "Opcional: puedes iniciar sesión con tu correo para guardar tu progreso de lectura, marcadores y preferencias eligiendo exactamente qué se guarda."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { showAccountDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 44.dp)
                                            .testTag("onboarding_open_signin_button")
                                    ) {
                                        Text(
                                            text = if (accountState.isSignedIn) {
                                                if (s.isEnglish) "Manage saved progress & email" else "Gestionar cuenta y qué guardar"
                                            } else {
                                                if (s.isEnglish) "Optional email sign-in" else "Iniciar sesión o crear cuenta (opcional)"
                                            },
                                            color = kuro.accent,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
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
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
                                            .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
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

    if (showAccountDialog) {
        KuroAccountModalDialog(
            accountState = accountState,
            isBusy = accountBusy,
            authError = accountAuthError,
            onClearError = onClearAccountAuthError,
            onSignInOrCreate = onSignInOrCreateAccount,
            onSwitchAccount = onSwitchAccount,
            onVerifySignInCode = onVerifySignInCode,
            onResendSignInCode = onResendSignInCode,
            onCancelPendingSignIn = onCancelPendingSignIn,
            onSignOut = onSignOutAccount,
            onDeleteAccount = onDeleteAccount,
            onUpdateSyncPrefs = onUpdateAccountSyncPrefs,
            onSyncNow = onSyncAccountNow,
            onLinkSyncFolder = onLinkAccountSyncFolder,
            onUnlinkSyncFolder = onUnlinkAccountSyncFolder,
            onExportAccountFile = onExportAccountSnapshot,
            onImportAccountFile = onImportAccountSnapshot,
            onSaveVerificationEndpoint = onSaveAccountVerificationEndpoint,
            onDismiss = { showAccountDialog = false }
        )
    }
}
