package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupScope
import com.example.data.model.MangaItem
import com.example.data.model.PRESET_PALETTES
import com.example.data.model.ReadingDirection
import com.example.data.model.ScaleMode
import com.example.data.model.StorageType
import com.example.data.model.SwipeSensitivity
import com.example.data.repository.StorageUsageStats
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedDesc
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.parseHexColor

private val ACCENT_SWATCHES = listOf("#8B5CF6", "#EC4899", "#3B82F6", "#10B981", "#F59E0B", "#E11D48")

@Composable
fun SettingsScreen(
    settings: AppSettings,
    mangas: List<MangaItem>,
    storageStats: StorageUsageStats,
    isDiagnosing: Boolean,
    onRefreshStorage: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onFreeInternalCopies: (Set<String>) -> Unit,
    onExportBackup: (BackupScope, BackupCustomOptions) -> Unit,
    onExportFullZip: () -> Unit,
    onInspectRestore: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onReplayOnboarding: () -> Unit,
    onClearAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var activeSubTab by remember { mutableIntStateOf(0) }
    var showFreeModal by remember { mutableStateOf(false) }
    var showCustomBackupModal by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onRefreshStorage() }

    val subTabs = listOf(
        s.settingsTabStorage,
        s.settingsTabBackups,
        s.settingsTabReader,
        s.settingsTabAppearance,
        s.settingsTabMaintenance
    )

    Column(modifier = modifier.fillMaxSize()) {
        // Horizontal sub-tabs
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(kuro.bgSurface)
                .border(0.5.dp, kuro.border)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            subTabs.forEachIndexed { idx, label ->
                val sel = activeSubTab == idx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                        .clickable { activeSubTab = idx }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("settings_subtab_$idx")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) kuro.accent else kuro.textSecondary
                    )
                }
            }
        }

        AnimatedContent(
            targetState = activeSubTab,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "settings_subtab_anim",
            modifier = Modifier.fillMaxSize()
        ) { currentSubTab ->
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                when (currentSubTab) {
                0 -> { // Almacenamiento
                    item {
                        SettingsSectionCard(title = "Espacio del dispositivo y Kuro Library", icon = Icons.Default.Storage) {
                            val availGb = storageStats.availableBytes / (1024f * 1024f * 1024f)
                            val internalMb = storageStats.internalBytes / (1024f * 1024f)
                            val refMb = storageStats.referenceBytes / (1024f * 1024f)

                            Text(
                                text = "Disponible en el dispositivo: ${String.format("%.2f GB", availGb)}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                StorageStatBox(
                                    label = "Copias internas (${storageStats.internalCount})",
                                    value = String.format("%.1f MB", internalMb),
                                    color = kuro.accent,
                                    modifier = Modifier.weight(1f)
                                )
                                StorageStatBox(
                                    label = "Referencias (${storageStats.referenceCount})",
                                    value = String.format("%.1f MB", refMb),
                                    color = kuro.success,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Estrategia predeterminada al importar", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("copy" to "Copia interna", "reference" to "Solo referencia").forEach { (key, title) ->
                                    val sel = settings.defaultImportStrategy == key
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable { onUpdateSettings { it.copy(defaultImportStrategy = key) } }
                                            .padding(10.dp)
                                    ) {
                                        Text(title, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    enabled = !isDiagnosing,
                                    onClick = onRunDiagnostics,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("run_diagnostics_button")
                                ) {
                                    Text(if (isDiagnosing) "Analizando..." else "Diagnosticar archivos")
                                }
                                OutlinedButton(
                                    onClick = { showFreeModal = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("free_copies_button")
                                ) {
                                    Icon(Icons.Default.CleaningServices, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Liberar copias", color = kuro.textPrimary)
                                }
                            }
                        }
                    }

                    if (storageStats.largestFiles.isNotEmpty()) {
                        item {
                            SettingsSectionCard(title = "Archivos más pesados", icon = Icons.Default.Archive) {
                                storageStats.largestFiles.take(5).forEach { f ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(f.title, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
                                            Text(if (f.isInternal) "Copia interna" else "Referencia", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                                        }
                                        Text(
                                            text = String.format("%.1f MB", f.size / (1024f * 1024f)),
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = kuro.accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> { // Copias de Seguridad
                    item {
                        SettingsSectionCard(title = "Exportar copias de seguridad", icon = Icons.Default.Backup) {
                            BackupActionRow(
                                title = "Ajustes y progreso de lectura (.JSON)",
                                subtitle = "Archivo ligero con tus preferencias, marcadores y página actual.",
                                buttonText = "Exportar",
                                onClick = { onExportBackup(BackupScope.CONFIG_PROGRESS, BackupCustomOptions()) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            BackupActionRow(
                                title = "Biblioteca y organización (.JSON)",
                                subtitle = "Incluye fichas, series, colecciones, marcadores y ajustes.",
                                buttonText = "Exportar",
                                onClick = { onExportBackup(BackupScope.LIBRARY_ORG, BackupCustomOptions()) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            BackupActionRow(
                                title = "Copia completa con archivos (.ZIP)",
                                subtitle = "Empaqueta todas tus copias internas físicas + manifiesto completo.",
                                buttonText = "Exportar ZIP",
                                onClick = onExportFullZip
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = { showCustomBackupModal = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Configurar respaldo personalizado...", color = kuro.textPrimary)
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(title = "Restaurar desde archivo", icon = Icons.Default.Restore) {
                            Text(
                                text = "Selecciona un archivo .json o .zip exportado previamente por Kuro Library para inspeccionar su contenido y combinarlo o restaurarlo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = onInspectRestore,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("import_backup_button")
                            ) {
                                Text("Seleccionar respaldo (.json / .zip)")
                            }
                        }
                    }
                }

                2 -> { // Lector & Navegación
                    item {
                        SettingsSectionCard(title = "Preferencias del lector", icon = Icons.Default.MenuBook) {
                            Text("Dirección de lectura predeterminada", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReadingDirection.entries.forEach { dir ->
                                    val sel = settings.defaultReadingDirection == dir
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateSettings {
                                                    it.copy(
                                                        defaultReadingDirection = dir,
                                                        readerSettings = it.readerSettings.copy(readingDirection = dir)
                                                    )
                                                }
                                            }
                                            .padding(vertical = 8.dp, horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(dir.localizedLabel(s), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Ajuste de escala inicial", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                ScaleMode.entries.forEach { sc ->
                                    val sel = settings.readerSettings.scaleMode == sc
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(scaleMode = sc)) }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 7.dp)
                                    ) {
                                        Text(sc.localizedLabel(s), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Sensibilidad de deslizamiento", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SwipeSensitivity.entries.forEach { sw ->
                                    val sel = settings.swipeSensitivity == sw
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateSettings {
                                                    it.copy(
                                                        swipeSensitivity = sw,
                                                        readerSettings = it.readerSettings.copy(swipeSensitivity = sw)
                                                    )
                                                }
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(sw.localizedLabel(s), style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            SettingToggleRow("Auto-guardar progreso de lectura", settings.autoSaveProgress) { v ->
                                onUpdateSettings { it.copy(autoSaveProgress = v) }
                            }
                            SettingToggleRow("Mantener pantalla encendida al leer", settings.keepScreenAwake) { v ->
                                onUpdateSettings { it.copy(keepScreenAwake = v) }
                            }
                            SettingToggleRow("Zoom con doble toque", settings.readerSettings.doubleTapZoom) { v ->
                                onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(doubleTapZoom = v)) }
                            }
                            SettingToggleRow("Mostrar contador de páginas", settings.readerSettings.showPageCounter) { v ->
                                onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(showPageCounter = v)) }
                            }
                            SettingToggleRow("Ocultar barra automáticamente", settings.readerSettings.autoHideControls) { v ->
                                onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(autoHideControls = v)) }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(title = s.adGuardTitle, icon = Icons.Default.Shield) {
                            Text(
                                text = s.adGuardDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            SettingToggleRow(s.adGuardOn, settings.adGuardDnsEnabled) { enabled ->
                                onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) }
                            }
                            SettingToggleRow(s.adGuardBlockPopups, settings.adGuardBlockPopups) { enabled ->
                                onUpdateSettings { it.copy(adGuardBlockPopups = enabled) }
                            }
                        }
                    }
                }

                3 -> { // Apariencia & Temas
                    item {
                        SettingsSectionCard(title = "Tema visual base", icon = Icons.Default.Palette) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppThemeMode.entries.forEach { mode ->
                                    val sel = !settings.useCustomColors && settings.theme == mode
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                            .clickable {
                                                onUpdateSettings { it.copy(theme = mode, useCustomColors = false) }
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Column {
                                            Text(mode.localizedLabel(s), style = MaterialTheme.typography.titleSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                            Text(mode.localizedDesc(s), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            Text("Color de acento", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ACCENT_SWATCHES.forEach { hex ->
                                    val col = parseHexColor(hex, kuro.accent)
                                    val sel = settings.accentColor.equals(hex, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(col)
                                            .border(if (sel) 2.5.dp else 0.dp, Color.White, CircleShape)
                                            .clickable { onUpdateSettings { it.copy(accentColor = hex) } }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(title = "Paletas personalizadas (8 colores)", icon = Icons.Default.Palette) {
                            SettingToggleRow("Activar paleta personalizada", settings.useCustomColors) { enabled ->
                                onUpdateSettings { it.copy(useCustomColors = enabled) }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Preajustes rápidos", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                PRESET_PALETTES.forEach { preset ->
                                    val pColor = parseHexColor(preset.colors.primary, kuro.accent)
                                    Surface(
                                        color = parseHexColor(preset.colors.cards, kuro.bgElevated),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onUpdateSettings {
                                                    it.copy(
                                                        useCustomColors = true,
                                                        customThemeColors = preset.colors,
                                                        accentColor = preset.colors.primary
                                                    )
                                                }
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(pColor))
                                            Text(
                                                text = preset.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = parseHexColor(preset.colors.textPrimary, kuro.textPrimary)
                                            )
                                        }
                                    }
                                }
                            }

                            if (settings.useCustomColors) {
                                Spacer(modifier = Modifier.height(12.dp))
                                val c = settings.customThemeColors
                                HexColorField("Primario / Acento", c.primary) { v ->
                                    onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(primary = v)) }
                                }
                                HexColorField("Fondo base", c.background) { v ->
                                    onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(background = v)) }
                                }
                                HexColorField("Tarjetas", c.cards) { v ->
                                    onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(cards = v)) }
                                }
                                HexColorField("Elementos elevados", c.elevated) { v ->
                                    onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(elevated = v)) }
                                }
                                HexColorField("Texto principal", c.textPrimary) { v ->
                                    onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(textPrimary = v)) }
                                }
                                HexColorField("Bordes", c.borders) { v ->
                                    onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(borders = v)) }
                                }
                            }
                        }
                    }
                    item {
                        SettingsSectionCard(title = s.languageSectionTitle, icon = Icons.Default.Language) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "system" to s.languageAuto,
                                    "es" to s.languageSpanish,
                                    "en" to s.languageEnglish
                                ).forEach { (code, label) ->
                                    val sel = settings.language.equals(code, ignoreCase = true)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                            .clickable { onUpdateSettings { it.copy(language = code) } }
                                            .padding(horizontal = 14.dp, vertical = 12.dp)
                                            .testTag("settings_lang_$code")
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (sel) kuro.accent else kuro.textPrimary
                                        )
                                        if (sel) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(kuro.accent)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                4 -> { // Mantenimiento & Info
                    item {
                        SettingsSectionCard(title = "Kuro Library", icon = Icons.Default.MenuBook) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(kuro.accentSubtle)
                                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                ) {
                                    Text(
                                        text = "讀",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accent
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Kuro Library v2.5.0",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = s.readerSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = s.aboutDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = onReplayOnboarding,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_replay_intro_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.replayIntroBtn, color = kuro.textPrimary)
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(title = s.settingsTabMaintenance, icon = Icons.Default.Build) {
                            Text(
                                text = "Elimina toda tu biblioteca local, copias internas, series, colecciones personalizadas y progreso guardado.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { showResetConfirm = true },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("settings_reset_all_button")
                            ) {
                                Icon(Icons.Default.DeleteForever, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.resetLibraryBtn)
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showFreeModal) {
        FreeInternalCopiesModal(
            internalMangas = mangas.filter { it.storageType == StorageType.INTERNAL },
            onConfirmFree = onFreeInternalCopies,
            onDismiss = { showFreeModal = false }
        )
    }

    if (showCustomBackupModal) {
        CustomBackupModal(
            onConfirm = { opts -> onExportBackup(BackupScope.CUSTOM, opts) },
            onDismiss = { showCustomBackupModal = false }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Restablecer toda la biblioteca?", color = kuro.textPrimary) },
            text = { Text("Se borrarán todas las copias internas, series, marcadores y progreso guardado en Kuro Library.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = { onClearAllData(); showResetConfirm = false },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Sí, borrar todo") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun StorageStatBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(kuro.bgElevated)
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(value, fontFamily = KuroMonoFont, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
    }
}

@Composable
private fun BackupActionRow(title: String, subtitle: String, buttonText: String, onClick: () -> Unit) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(kuro.bgElevated)
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
        }
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(buttonText, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }
}

@Composable
private fun HexColorField(label: String, value: String, onChange: (String) -> Unit) {
    val kuro = LocalKuroColors.current
    var draft by remember(value) { mutableStateOf(value) }
    val preview = parseHexColor(draft, kuro.accent)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(preview)
                .border(1.dp, kuro.border, CircleShape)
        )
        OutlinedTextField(
            value = draft,
            onValueChange = {
                draft = it
                if (it.matches(Regex("^#[0-9a-fA-F]{6}$"))) {
                    onChange(it)
                }
            },
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }
}
