package com.example.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.example.data.reader.MangaCacheInventorySummary
import com.example.data.reader.ProviderAvailabilityState
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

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
    translationProviders: List<TranslationProviderProfile> = DEFAULT_TRANSLATION_PROVIDERS,
    credentialStore: SecureTranslationCredentialStore? = null,
    providerAvailability: ProviderAvailabilityState = ProviderAvailabilityState.READY_FREE,
    modelStatuses: Map<String, LanguageModelStatus> = emptyMap(),
    cacheInventory: MangaCacheInventorySummary = MangaCacheInventorySummary(0L, 0, 0, emptyList()),
    translationProgress: ChapterTranslationProgress = ChapterTranslationProgress(),
    onSelectTranslationProvider: (String) -> Unit = {},
    onSaveTranslationProvider: (TranslationProviderProfile, String?) -> Unit = { _, _ -> },
    onDeleteTranslationProvider: (String) -> Unit = {},
    onRefreshModels: () -> Unit = {},
    onDownloadModel: (String) -> Unit = {},
    onDeleteModel: (String) -> Unit = {},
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
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Perfiles", "Modo", "Visual", "Pantalla", "Avanzado", "Traductor")
    var showNewProfileDialog by remember { mutableStateOf(false) }
    var confirmDeleteProfile by remember { mutableStateOf<MangaReadingProfile?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Ajustes del lector (Manga / PDF)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                tabs.forEachIndexed { idx, title ->
                    val sel = tab == idx
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clickable { tab = idx }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("manga_settings_tab_$idx")
                    ) {
                        Text(
                            title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) kuro.accent else kuro.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            when (tab) {
                0 -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Perfiles de lectura (Manga)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        TextButton(
                            onClick = { showNewProfileDialog = true },
                            modifier = Modifier.testTag("manga_save_profile_button")
                        ) {
                            Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Guardar actual", color = kuro.accent)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        mangaProfiles.forEach { prof ->
                            val isActive = settings.activeMangaProfileId == prof.id
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (isActive) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                    .clickable { onApplyProfile(prof) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("manga_profile_${prof.id}")
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        prof.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isActive) kuro.accent else kuro.textPrimary
                                    )
                                    Text(
                                        "${prof.readingDirection.label} · ${prof.scaleMode.label} · Brillo ${prof.brightness}%",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                                if (!prof.isBuiltIn) {
                                    IconButton(
                                        onClick = { confirmDeleteProfile = prof },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, "Eliminar perfil", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Text("Dirección de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ReadingDirection.entries.forEach { dir ->
                            val sel = settings.readingDirection == dir
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUpdate {
                                            it.copy(
                                                readingDirection = dir,
                                                cascadeAutoScrollEnabled = if (dir == ReadingDirection.WEBTOON) it.cascadeAutoScrollEnabled else false
                                            )
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = dir.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) kuro.accent else kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (settings.readingDirection != ReadingDirection.WEBTOON) {
                        ToggleLine("Doble página (apaisado / tablet)", settings.isDoubleSpread) { v ->
                            onUpdate { it.copy(isDoubleSpread = v) }
                        }
                        ToggleLine("Avance automático de página", settings.autoPageAdvanceEnabled) { v ->
                            onUpdate { it.copy(autoPageAdvanceEnabled = v) }
                        }
                        if (settings.autoPageAdvanceEnabled) {
                            Text("Intervalo de paso (${settings.autoPageAdvanceSeconds} s)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Slider(
                                value = settings.autoPageAdvanceSeconds.toFloat(),
                                onValueChange = { sec -> onUpdate { it.copy(autoPageAdvanceSeconds = sec.toInt().coerceIn(2, 30)) } },
                                valueRange = 2f..30f,
                                colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                            )
                        }
                    } else {
                        Text("Separación entre imágenes (${settings.mangaPageGapDp} dp)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        Slider(
                            value = settings.mangaPageGapDp.toFloat(),
                            onValueChange = { gap -> onUpdate { it.copy(mangaPageGapDp = gap.toInt().coerceIn(0, 36)) } },
                            valueRange = 0f..36f,
                            colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                        )
                        ToggleLine("Desplazamiento automático en Cascada", settings.cascadeAutoScrollEnabled) { v ->
                            onUpdate { it.copy(cascadeAutoScrollEnabled = v) }
                        }
                        if (settings.cascadeAutoScrollEnabled) {
                            Text(
                                "Velocidad de cascada (${String.format(Locale.US, "%.1fx", settings.cascadeAutoScrollSpeed)})",
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.textSecondary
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

                2 -> {
                    Text("Escala de página", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ScaleMode.entries.forEach { sc ->
                            val sel = settings.scaleMode == sc
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(scaleMode = sc) } }
                                    .padding(10.dp)
                            ) {
                                Text(sc.label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }

                    Text("Rotación de páginas (${settings.mangaRotationDeg}°)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(0, 90, 180, 270).forEach { deg ->
                            val sel = settings.mangaRotationDeg == deg
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(mangaRotationDeg = deg) } }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text("${deg}°", style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Text("Color de fondo", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ReaderBackgroundColor.entries.forEach { bg ->
                            val sel = settings.backgroundColor == bg && settings.mangaCustomBgHex.equals(bg.hex, ignoreCase = true)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUpdate { it.copy(backgroundColor = bg, mangaCustomBgHex = bg.hex) }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(bg.label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    var customBg by remember(settings.mangaCustomBgHex) { mutableStateOf(settings.mangaCustomBgHex) }
                    OutlinedTextField(
                        value = customBg,
                        onValueChange = { hex ->
                            customBg = hex
                            if (hex.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                onUpdate { it.copy(backgroundColor = ReaderBackgroundColor.BLACK, mangaCustomBgHex = hex) }
                            }
                        },
                        label = { Text("Color fondo personalizado (#HEX)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf("#0E0A16" to "Noche Violeta", "#141D26" to "Azul Marino", "#2B2620" to "Papel Tostado").forEach { (hex, lbl) ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(parseHexColor(hex, Color.Black))
                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        customBg = hex
                                        onUpdate { it.copy(backgroundColor = ReaderBackgroundColor.BLACK, mangaCustomBgHex = hex) }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                3 -> {
                    Text("Brillo de imagen (${settings.brightness}%)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Slider(
                        value = settings.brightness.toFloat(),
                        onValueChange = { onUpdate { s -> s.copy(brightness = it.toInt()) } },
                        valueRange = 40f..150f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val bLabel = if (settings.tempWindowBrightness < 0f) "Sistema" else "${(settings.tempWindowBrightness * 100).toInt()}%"
                        Text("Brillo temporal ventana ($bLabel)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        if (settings.tempWindowBrightness >= 0f) {
                            TextButton(onClick = { onUpdate { it.copy(tempWindowBrightness = -1f) } }) {
                                Text("Usar sistema", color = kuro.accent)
                            }
                        }
                    }
                    Slider(
                        value = if (settings.tempWindowBrightness < 0f) 0.55f else settings.tempWindowBrightness,
                        onValueChange = { v -> onUpdate { it.copy(tempWindowBrightness = v.coerceIn(0.05f, 1.0f)) } },
                        valueRange = 0.05f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    Text("Orientación de pantalla (al salir restaura)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf("auto" to "Auto", "portrait" to "Vertical", "landscape" to "Horizontal").forEach { (key, lbl) ->
                            val sel = settings.orientationLock == key
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(orientationLock = key) } }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    ToggleLine("Invertir colores (modo nocturno páginas)", settings.invertColors) { v ->
                        onUpdate { it.copy(invertColors = v) }
                    }
                    ToggleLine("Mostrar contador de página", settings.showPageCounter) { v ->
                        onUpdate { it.copy(showPageCounter = v) }
                    }
                }

                4 -> {
                    ToggleLine("Zoom con doble toque", settings.doubleTapZoom) { v ->
                        onUpdate { it.copy(doubleTapZoom = v) }
                    }
                    ToggleLine("Ocultar controles automáticamente", settings.autoHideControls) { v ->
                        onUpdate { it.copy(autoHideControls = v) }
                    }
                    Text("Sensibilidad de gesto", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SwipeSensitivity.entries.forEach { sw ->
                            val sel = settings.swipeSensitivity == sw
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(swipeSensitivity = sw) } }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(sw.label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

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
                        onReprocessChapter = onReprocessChapter
                    )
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
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }
}
