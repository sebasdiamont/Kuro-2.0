package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ChromeReaderMode
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.MangaReadingProfile
import com.example.data.model.ReaderBackgroundColor
import com.example.data.model.ReaderSettings
import com.example.data.model.ReadingDirection
import com.example.data.model.ScaleMode
import com.example.data.model.SwipeSensitivity
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.ChapterTranslationProgress
import com.example.data.reader.LanguageModelStatus
import com.example.data.reader.LocalProseDownloadState
import com.example.data.reader.MangaCacheInventorySummary
import com.example.data.reader.ProviderAvailabilityState
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import java.util.Locale

private data class ReaderTabEntry(
    val title: String,
    val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsSheet(
    settings: ReaderSettings,
    mangaProfiles: List<MangaReadingProfile>,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onApplyProfile: (MangaReadingProfile) -> Unit,
    onSaveCustomProfile: (String) -> Unit,
    onDeleteCustomProfile: (String) -> Unit,
    onDismiss: () -> Unit,
    initialTab: Int = 0,
    translationProviders: List<TranslationProviderProfile> = DEFAULT_TRANSLATION_PROVIDERS,
    credentialStore: SecureTranslationCredentialStore? = null,
    providerAvailability: ProviderAvailabilityState = ProviderAvailabilityState.READY_FREE,
    modelStatuses: Map<String, LanguageModelStatus> = emptyMap(),
    cacheInventory: MangaCacheInventorySummary = MangaCacheInventorySummary(0L, 0, 0, emptyList()),
    translationProgress: ChapterTranslationProgress = ChapterTranslationProgress(),
    localProseStates: Map<String, LocalProseDownloadState> = emptyMap(),
    activeLocalProseModelId: String = "",
    localProseAutoFallback: Boolean = true,
    localProsePreferGpu: Boolean = true,
    onSelectTranslationProvider: (String) -> Unit = {},
    onSaveTranslationProvider: (TranslationProviderProfile, String?) -> Unit = { _, _ -> },
    onDeleteTranslationProvider: (String) -> Unit = {},
    onRefreshModels: () -> Unit = {},
    onDownloadModel: (String) -> Unit = {},
    onDeleteModel: (String) -> Unit = {},
    onSelectLocalProseModel: (String) -> Unit = {},
    onDownloadLocalProseModel: (String) -> Unit = {},
    onCancelLocalProseDownload: (String) -> Unit = {},
    onDeleteLocalProseModel: (String) -> Unit = {},
    onToggleLocalProseAutoFallback: (Boolean) -> Unit = {},
    onToggleLocalProsePreferGpu: (Boolean) -> Unit = {},
    onDeleteChapterCache: (mangaId: String, chapterKey: String, targetLang: String) -> Unit = { _, _, _ -> },
    onDeleteMangaCache: (mangaId: String) -> Unit = {},
    onClearAllCache: () -> Unit = {},
    onReprocessChapter: () -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val resolvedCredStore = remember(credentialStore, context) {
        credentialStore ?: SecureTranslationCredentialStore(context.applicationContext)
    }
    var tab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 5)) }
    val tabs = remember {
        listOf(
            ReaderTabEntry("Lectura", Icons.AutoMirrored.Filled.ChromeReaderMode),
            ReaderTabEntry("Imagen", Icons.Default.Image),
            ReaderTabEntry("Pantalla", Icons.Default.Brightness6),
            ReaderTabEntry("Controles", Icons.Default.TouchApp),
            ReaderTabEntry("Perfiles", Icons.Default.AutoAwesome),
            ReaderTabEntry("Traductor", Icons.Default.Translate)
        )
    }
    val tabScrollState = rememberScrollState()
    val bodyScrollState = rememberScrollState()
    LaunchedEffect(initialTab) {
        if (initialTab.coerceIn(0, 5) >= 4) {
            tabScrollState.scrollTo(tabScrollState.maxValue)
        }
    }
    LaunchedEffect(tab) {
        bodyScrollState.scrollTo(0)
    }

    var showNewProfileDialog by remember { mutableStateOf(false) }
    var confirmDeleteProfile by remember { mutableStateOf<MangaReadingProfile?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(kuro.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Pinned Header & Section Tabs
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                                .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        ) {
                            Icon(Icons.Default.Tune, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text(
                                text = "Ajustes del lector",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "${tabs[tab].title} · ${settings.readingDirection.label}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.bgElevated)
                    ) {
                        Icon(Icons.Default.Close, "Cerrar ajustes", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                // Compact live summary strip
                val activeModeBadge = when (settings.mangaTranslationPresentation) {
                    "experimental" -> "Experimental"
                    "blurred_bg", "inpaint", "soft_blend", "soft_blur", "translucent" -> "Difuminado"
                    else -> "Sólido"
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    ReaderQuickStatChip(label = "Dirección", value = settings.readingDirection.label)
                    ReaderQuickStatChip(label = "Escala", value = settings.scaleMode.label)
                    ReaderQuickStatChip(label = "Brillo", value = "${settings.brightness}%")
                    ReaderQuickStatChip(label = "Traductor", value = activeModeBadge, accent = true)
                }

                // Segmented Pinned Tab Bar
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .horizontalScroll(tabScrollState)
                        .padding(4.dp)
                ) {
                    tabs.forEachIndexed { idx, entry ->
                        val sel = tab == idx
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) kuro.accent else Color.Transparent)
                                .clickable { tab = idx }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("manga_settings_tab_$idx")
                        ) {
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                tint = if (sel) Color.White else kuro.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else kuro.textSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

            // Scrollable Active Section Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(bodyScrollState)
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    // TAB 0: LECTURA
                    0 -> {
                        ReaderSettingsSectionCard(
                            title = "Dirección de lectura",
                            subtitle = "Elige cómo pasar o desplazar las páginas.",
                            icon = Icons.AutoMirrored.Filled.ChromeReaderMode
                        ) {
                            val dirEntries = ReadingDirection.entries.toList()
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                dirEntries.chunked(2).forEach { pair ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        pair.forEach { dir ->
                                            val dirIcon = when (dir) {
                                                ReadingDirection.WEBTOON -> Icons.Default.SwapVert
                                                else -> Icons.Default.SwapHoriz
                                            }
                                            ReaderTileOption(
                                                label = dir.label,
                                                icon = dirIcon,
                                                selected = settings.readingDirection == dir,
                                                onClick = {
                                                    onUpdate {
                                                        it.copy(
                                                            readingDirection = dir,
                                                            cascadeAutoScrollEnabled = if (dir == ReadingDirection.WEBTOON) it.cascadeAutoScrollEnabled else false
                                                        )
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        ReaderSettingsSectionCard(
                            title = if (settings.readingDirection == ReadingDirection.WEBTOON) "Flujo en cascada" else "Paginación y ritmo",
                            subtitle = if (settings.readingDirection == ReadingDirection.WEBTOON) {
                                "Controla el espacio vertical y desplazamiento continuo."
                            } else {
                                "Ajusta vista doble y avance automático."
                            },
                            icon = Icons.Default.DisplaySettings
                        ) {
                            if (settings.readingDirection != ReadingDirection.WEBTOON) {
                                ToggleLine("Doble página (apaisado / tablet)", settings.isDoubleSpread) { v ->
                                    onUpdate { it.copy(isDoubleSpread = v) }
                                }
                                HorizontalDivider(color = kuro.border.copy(alpha = 0.4f))
                                ToggleLine("Avance automático de página", settings.autoPageAdvanceEnabled) { v ->
                                    onUpdate { it.copy(autoPageAdvanceEnabled = v) }
                                }
                                if (settings.autoPageAdvanceEnabled) {
                                    LabeledSliderHeader("Intervalo de paso", "${settings.autoPageAdvanceSeconds} s")
                                    Slider(
                                        value = settings.autoPageAdvanceSeconds.toFloat(),
                                        onValueChange = { sec -> onUpdate { it.copy(autoPageAdvanceSeconds = sec.toInt().coerceIn(2, 30)) } },
                                        valueRange = 2f..30f,
                                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                                    )
                                }
                            } else {
                                LabeledSliderHeader("Separación entre imágenes", "${settings.mangaPageGapDp} dp")
                                Slider(
                                    value = settings.mangaPageGapDp.toFloat(),
                                    onValueChange = { gap -> onUpdate { it.copy(mangaPageGapDp = gap.toInt().coerceIn(0, 36)) } },
                                    valueRange = 0f..36f,
                                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                                )
                                HorizontalDivider(color = kuro.border.copy(alpha = 0.4f))
                                ToggleLine("Desplazamiento automático en Cascada", settings.cascadeAutoScrollEnabled) { v ->
                                    onUpdate { it.copy(cascadeAutoScrollEnabled = v) }
                                }
                                if (settings.cascadeAutoScrollEnabled) {
                                    LabeledSliderHeader(
                                        label = "Velocidad de cascada",
                                        valueLabel = String.format(Locale.US, "%.1fx", settings.cascadeAutoScrollSpeed)
                                    )
                                    Slider(
                                        value = settings.cascadeAutoScrollSpeed,
                                        onValueChange = { spd -> onUpdate { it.copy(cascadeAutoScrollSpeed = spd.coerceIn(0.3f, 3.0f)) } },
                                        valueRange = 0.3f..3.0f,
                                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                                    )
                                }
                            }
                        }
                    }

                    // TAB 1: IMAGEN
                    1 -> {
                        ReaderSettingsSectionCard(
                            title = "Escala y rotación",
                            subtitle = "Adapta cada viñeta al tamaño de tu pantalla.",
                            icon = Icons.Default.AspectRatio
                        ) {
                            Text("Escala de ajuste", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            val scaleEntries = ScaleMode.entries.toList()
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                scaleEntries.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        pair.forEach { sc ->
                                            ReaderTileOption(
                                                label = sc.label,
                                                icon = Icons.Default.AspectRatio,
                                                selected = settings.scaleMode == sc,
                                                onClick = { onUpdate { it.copy(scaleMode = sc) } },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }

                            Spacer(Modifier.height(2.dp))
                            LabeledSliderHeader("Rotación de páginas", "${settings.mangaRotationDeg}°")
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(0, 90, 180, 270).forEach { deg ->
                                    val sel = settings.mangaRotationDeg == deg
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                            .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable { onUpdate { it.copy(mangaRotationDeg = deg) } }
                                    ) {
                                        Text(
                                            text = "${deg}°",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (sel) kuro.accent else kuro.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        ReaderSettingsSectionCard(
                            title = "Fondo del lienzo",
                            subtitle = "Color alrededor de las páginas fuera de proporción.",
                            icon = Icons.Default.Palette
                        ) {
                            val isCustomBgActive = ReaderBackgroundColor.entries.none {
                                settings.backgroundColor == it && settings.mangaCustomBgHex.equals(it.hex, ignoreCase = true)
                            }
                            var showCustomBg by remember { mutableStateOf(isCustomBgActive) }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ReaderBackgroundColor.entries.forEach { bg ->
                                    val sel = settings.backgroundColor == bg && settings.mangaCustomBgHex.equals(bg.hex, ignoreCase = true)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .heightIn(min = 44.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                            .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(11.dp))
                                            .clickable {
                                                onUpdate { it.copy(backgroundColor = bg, mangaCustomBgHex = bg.hex) }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(parseHexColor(bg.hex, Color.Black))
                                                .border(1.dp, kuro.border, CircleShape)
                                        )
                                        Text(
                                            text = bg.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (sel) kuro.accent else kuro.textPrimary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, if (isCustomBgActive) kuro.accent.copy(alpha = 0.6f) else kuro.border, RoundedCornerShape(11.dp))
                                    .clickable { showCustomBg = !showCustomBg }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(settings.mangaCustomBgHex, Color.Black))
                                            .border(1.dp, kuro.border, CircleShape)
                                    )
                                    Text(
                                        text = "Color personalizado (#HEX)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isCustomBgActive) kuro.accent else kuro.textPrimary
                                    )
                                }
                                Icon(
                                    imageVector = if (showCustomBg) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            AnimatedVisibility(visible = showCustomBg) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    var customBg by remember(settings.mangaCustomBgHex) { mutableStateOf(settings.mangaCustomBgHex) }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        listOf("#0E0A16" to "Noche Violeta", "#141D26" to "Azul Marino", "#2B2620" to "Papel Tostado").forEach { (hex, lbl) ->
                                            val sel = settings.mangaCustomBgHex.equals(hex, ignoreCase = true)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(parseHexColor(hex, Color.Black))
                                                    .border(if (sel) 2.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        customBg = hex
                                                        onUpdate { it.copy(backgroundColor = ReaderBackgroundColor.BLACK, mangaCustomBgHex = hex) }
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                                            ) {
                                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = customBg,
                                        onValueChange = { hex ->
                                            customBg = hex
                                            if (hex.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                                onUpdate { it.copy(backgroundColor = ReaderBackgroundColor.BLACK, mangaCustomBgHex = hex) }
                                            }
                                        },
                                        label = { Text("Color fondo (#HEX)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    // TAB 2: PANTALLA
                    2 -> {
                        ReaderSettingsSectionCard(
                            title = "Brillo de lectura",
                            subtitle = "Ajusta la intensidad de imagen o el brillo temporal.",
                            icon = Icons.Default.Brightness6
                        ) {
                            LabeledSliderHeader("Brillo de imagen", "${settings.brightness}%")
                            Slider(
                                value = settings.brightness.toFloat(),
                                onValueChange = { onUpdate { s -> s.copy(brightness = it.toInt()) } },
                                valueRange = 40f..150f,
                                colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(60, 85, 100, 125).forEach { pct ->
                                    val sel = settings.brightness == pct
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                            .border(if (sel) 1.5.dp else 1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                            .clickable { onUpdate { it.copy(brightness = pct) } }
                                            .padding(vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "$pct%",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (sel) kuro.accent else kuro.textSecondary
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = kuro.border.copy(alpha = 0.45f))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val bLabel = if (settings.tempWindowBrightness < 0f) "Sistema" else "${(settings.tempWindowBrightness * 100).toInt()}%"
                                LabeledSliderHeader("Brillo temporal ventana", bLabel, modifier = Modifier.weight(1f))
                                if (settings.tempWindowBrightness >= 0f) {
                                    TextButton(onClick = { onUpdate { it.copy(tempWindowBrightness = -1f) } }) {
                                        Text("Usar sistema", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Slider(
                                value = if (settings.tempWindowBrightness < 0f) 0.55f else settings.tempWindowBrightness,
                                onValueChange = { v -> onUpdate { it.copy(tempWindowBrightness = v.coerceIn(0.05f, 1.0f)) } },
                                valueRange = 0.05f..1.0f,
                                colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                            )
                        }

                        ReaderSettingsSectionCard(
                            title = "Orientación y visibilidad",
                            icon = Icons.Default.ScreenLockRotation
                        ) {
                            Text("Orientación de pantalla (al salir restaura)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf("auto" to "Auto", "portrait" to "Vertical", "landscape" to "Horizontal").forEach { (key, lbl) ->
                                    ReaderTileOption(
                                        label = lbl,
                                        selected = settings.orientationLock == key,
                                        onClick = { onUpdate { it.copy(orientationLock = key) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            HorizontalDivider(color = kuro.border.copy(alpha = 0.45f))

                            ToggleLine("Invertir colores (modo nocturno páginas)", settings.invertColors) { v ->
                                onUpdate { it.copy(invertColors = v) }
                            }
                            ToggleLine("Mostrar contador de página", settings.showPageCounter) { v ->
                                onUpdate { it.copy(showPageCounter = v) }
                            }
                        }
                    }

                    // TAB 3: CONTROLES
                    3 -> {
                        ReaderSettingsSectionCard(
                            title = "Interacción y toques",
                            subtitle = "Personaliza gestos y comportamiento de la barra.",
                            icon = Icons.Default.TouchApp
                        ) {
                            ToggleLine("Zoom con doble toque", settings.doubleTapZoom) { v ->
                                onUpdate { it.copy(doubleTapZoom = v) }
                            }
                            HorizontalDivider(color = kuro.border.copy(alpha = 0.45f))
                            ToggleLine("Ocultar controles automáticamente", settings.autoHideControls) { v ->
                                onUpdate { it.copy(autoHideControls = v) }
                            }
                        }

                        ReaderSettingsSectionCard(
                            title = "Sensibilidad de gesto",
                            subtitle = "Define qué tan rápido responde el deslizamiento.",
                            icon = Icons.Default.Visibility
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SwipeSensitivity.entries.forEach { sw ->
                                    ReaderTileOption(
                                        label = sw.label,
                                        selected = settings.swipeSensitivity == sw,
                                        onClick = { onUpdate { it.copy(swipeSensitivity = sw) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // TAB 4: PERFILES
                    4 -> {
                        ReaderSettingsSectionCard(
                            title = "Perfiles de lectura",
                            subtitle = "Cambia al instante entre estilos o guarda tu combinación actual.",
                            icon = Icons.Default.AutoAwesome,
                            trailingContent = {
                                OutlinedButton(
                                    onClick = { showNewProfileDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("manga_save_profile_button")
                                ) {
                                    Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Guardar actual", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                mangaProfiles.forEach { prof ->
                                    val isActive = settings.activeMangaProfileId == prof.id
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isActive) kuro.accentSubtle else kuro.bgCard)
                                            .border(
                                                width = if (isActive) 1.5.dp else 1.dp,
                                                color = if (isActive) kuro.accent else kuro.border,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onApplyProfile(prof) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("manga_profile_${prof.id}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isActive) kuro.accent else kuro.bgElevated)
                                                    .border(1.dp, if (isActive) kuro.accent else kuro.border, CircleShape)
                                            ) {
                                                if (isActive) {
                                                    Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(13.dp))
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = prof.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isActive) kuro.accent else kuro.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (isActive) {
                                                        Text(
                                                            text = "ACTIVO",
                                                            fontFamily = KuroMonoFont,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = kuro.accent
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "${prof.readingDirection.label} · ${prof.scaleMode.label} · Brillo ${prof.brightness}%",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textMuted
                                                )
                                            }
                                        }
                                        if (!prof.isBuiltIn) {
                                            IconButton(
                                                onClick = { confirmDeleteProfile = prof },
                                                modifier = Modifier.defaultMinSize(44.dp, 44.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, "Eliminar perfil", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TAB 5: TRADUCTOR
                    5 -> {
                        MangaTranslatorSettingsContent(
                            settings = settings,
                            providers = translationProviders,
                            credentialStore = resolvedCredStore,
                            providerAvailability = providerAvailability,
                            modelStatuses = modelStatuses,
                            cacheInventory = cacheInventory,
                            progress = translationProgress,
                            onUpdateReaderSettings = onUpdate,
                            onSelectProvider = onSelectTranslationProvider,
                            onSaveProvider = onSaveTranslationProvider,
                            onDeleteProvider = onDeleteTranslationProvider,
                            onRefreshModels = onRefreshModels,
                            onDownloadModel = onDownloadModel,
                            onDeleteModel = onDeleteModel,
                            onDeleteChapterCache = onDeleteChapterCache,
                            onDeleteMangaCache = onDeleteMangaCache,
                            onClearAllCache = onClearAllCache,
                            onReprocessChapter = onReprocessChapter,
                            localProseStates = localProseStates,
                            activeLocalProseModelId = activeLocalProseModelId,
                            localProseAutoFallback = localProseAutoFallback,
                            localProsePreferGpu = localProsePreferGpu,
                            onSelectLocalProseModel = onSelectLocalProseModel,
                            onDownloadLocalProseModel = onDownloadLocalProseModel,
                            onCancelLocalProseDownload = onCancelLocalProseDownload,
                            onDeleteLocalProseModel = onDeleteLocalProseModel,
                            onToggleLocalProseAutoFallback = onToggleLocalProseAutoFallback,
                            onToggleLocalProsePreferGpu = onToggleLocalProsePreferGpu
                        )
                    }
                }
            }
        }
    }

    if (showNewProfileDialog) {
        var name by remember { mutableStateOf("Mi perfil manga") }
        AlertDialog(
            onDismissRequest = { showNewProfileDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Guardar perfil de manga", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Nombre del perfil") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = name.trim().isNotEmpty(),
                    onClick = {
                        onSaveCustomProfile(name.trim())
                        showNewProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProfileDialog = false }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    confirmDeleteProfile?.let { prof ->
        AlertDialog(
            onDismissRequest = { confirmDeleteProfile = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar perfil?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Se eliminará el perfil personalizado «${prof.name}».", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCustomProfile(prof.id)
                        confirmDeleteProfile = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteProfile = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ReaderSettingsSectionCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(kuro.bgElevated)
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(kuro.accentSubtle)
                ) {
                    Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
        content()
    }
}

@Composable
private fun ReaderQuickStatChip(
    label: String,
    value: String,
    accent: Boolean = false
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (accent) kuro.accentSubtle else kuro.bgElevated)
            .border(1.dp, if (accent) kuro.accent.copy(alpha = 0.4f) else kuro.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = if (accent) kuro.accent else kuro.textMuted,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            fontFamily = KuroMonoFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (accent) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ReaderTileOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val kuro = LocalKuroColors.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().align(Alignment.Center)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) kuro.accent else kuro.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) kuro.accent else kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (selected) {
                Spacer(Modifier.width(5.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun LabeledSliderHeader(
    label: String,
    valueLabel: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(kuro.bgCard)
                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = valueLabel,
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = kuro.accent
            )
        }
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onChange(!checked) }
            .padding(vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = kuro.textPrimary,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }
}
