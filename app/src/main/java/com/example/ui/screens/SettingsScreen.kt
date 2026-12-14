package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import com.example.data.audio.AudiobookTtsController
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupExportFormat
import com.example.data.model.BackupScope
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.MangaItem
import com.example.data.model.PRESET_PALETTES
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.ReadingDirection
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedCustomFont
import com.example.data.model.ScaleMode
import com.example.data.model.StorageType
import com.example.data.model.SwipeSensitivity
import com.example.data.parser.FileParserService
import com.example.data.repository.StorageUsageStats
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticEvent
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import com.example.data.system.KuroErrorCategory
import com.example.ui.component.AiRamBudgetSelector
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedDesc
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.parseHexColor
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ACCENT_SWATCHES = listOf("#8B5CF6", "#EC4899", "#3B82F6", "#10B981", "#F59E0B", "#E11D48")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    mangas: List<MangaItem>,
    storageStats: StorageUsageStats,
    isDiagnosing: Boolean,
    systemDiagnostics: List<DiagnosticEvent> = emptyList(),
    onRefreshStorage: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onFreeInternalCopies: (Set<String>) -> Unit,
    onExportBackup: (BackupScope, BackupCustomOptions) -> Unit,
    onExportFullZip: () -> Unit,
    onExportSelective: (Set<String>, BackupExportFormat) -> Unit,
    onInspectRestore: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onReplayOnboarding: () -> Unit,
    onClearAllData: (includeVault: Boolean) -> Unit,
    onClearSystemDiagnostics: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    activeBackgroundTasksCount: Int = 0,
    getIncompleteExportWarnings: (Set<String>) -> List<String> = { emptyList() },
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultItems: List<PrivateVaultItemMeta> = emptyList(),
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onVerifyVaultPassword: suspend (CharArray) -> Boolean = { false },
    onLockVault: () -> Unit = {},
    onChangeVaultPassword: suspend (CharArray, CharArray, CharArray) -> Result<Unit> = { _, _, _ -> Result.failure(Exception()) },
    onExportDecryptedVault: suspend (Uri, Set<String>) -> Pair<Int, Int> = { _, _ -> 0 to 0 },
    audiobookController: AudiobookTtsController? = null,
    onPersistTtsPrefs: (String, String, Float, Float) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeSubTab by remember { mutableIntStateOf(0) }
    var showFreeModal by remember { mutableStateOf(false) }
    var showCustomBackupModal by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var resetIncludeVault by remember { mutableStateOf(false) }
    var resetVaultPassword by remember { mutableStateOf("") }
    var resetVaultError by remember { mutableStateOf<String?>(null) }
    var showStorageVaultAuthDialog by remember { mutableStateOf(false) }
    var storageVaultPwInput by remember { mutableStateOf("") }
    var storageVaultPwError by remember { mutableStateOf<String?>(null) }
    var showStorageVaultDetailsDialog by remember { mutableStateOf(false) }
    var selectedDiagnosticCategory by remember { mutableStateOf<KuroErrorCategory?>(null) }
    var pendingIncompleteWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingIncompleteExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val selectedExportIds = remember { mutableStateListOf<String>() }
    var selectedExportFormat by remember { mutableStateOf(BackupExportFormat.KUROBACKUP) }

    val settingsFontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val (displayName, _) = FileParserService.queryUriDisplayNameAndSize(context, uri)
                val ext = if (displayName.lowercase().endsWith(".otf")) "otf" else "ttf"
                val cleanName = displayName.substringBeforeLast('.').ifBlank { "Fuente personalizada" }
                val fontsDir = File(context.filesDir, "kuro_fonts").apply { mkdirs() }
                val dest = File(fontsDir, "custom_epub_${System.currentTimeMillis()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                onUpdateSettings { st ->
                    val existing = st.readerSettings.savedCustomFonts.filter {
                        File(it.filePath).exists() && it.filePath != dest.absolutePath
                    }
                    val updatedList = (listOf(SavedCustomFont(name = cleanName, filePath = dest.absolutePath)) + existing).take(10)
                    st.copy(
                        readerSettings = st.readerSettings.copy(
                            epubCustomFontPath = dest.absolutePath,
                            epubFontFamily = "'KuroCustomFont', serif",
                            savedCustomFonts = updatedList
                        )
                    )
                }
            }
        }
    }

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
            Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                when (currentSubTab) {
                0 -> { // Almacenamiento
                    item {
                        SettingsSectionCard(title = "Espacio del dispositivo y Kuro Library", icon = Icons.Default.Storage) {
                            val availGb = storageStats.availableBytes / (1024f * 1024f * 1024f)
                            val internalMb = storageStats.internalBytes / (1024f * 1024f)
                            val refMb = storageStats.referenceBytes / (1024f * 1024f)
                            val videosMb = storageStats.videosInternalBytes / (1024f * 1024f)
                            val vaultMb = storageStats.vaultBytes / (1024f * 1024f)
                            val totalKuroMb = internalMb + videosMb + vaultMb

                            Text(
                                text = "Disponible: ${String.format("%.2f GB", availGb)} · Ocupado por Kuro: ${String.format("%.1f MB", totalKuroMb)}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                StorageStatBox(
                                    label = "Biblioteca (${storageStats.internalCount})",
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
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                StorageStatBox(
                                    label = "Vídeos locales (${storageStats.videosInternalCount})",
                                    value = String.format("%.1f MB", videosMb),
                                    color = kuro.infoAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                StorageStatBox(
                                    label = "Baúl Privado (${storageStats.vaultCount})",
                                    value = String.format("%.1f MB", vaultMb),
                                    color = kuro.accentSecondary,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_vault_storage_box")
                                )
                            }
                            if (vaultConfigured || storageStats.vaultBytes > 0L || storageStats.vaultCount > 0) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgElevated)
                                        .border(1.dp, kuro.accentSecondary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (vaultUnlocked) {
                                                showStorageVaultDetailsDialog = true
                                            } else {
                                                storageVaultPwInput = ""
                                                storageVaultPwError = null
                                                showStorageVaultAuthDialog = true
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("settings_vault_storage_inspect_row")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            if (vaultUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = kuro.accentSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = if (vaultUnlocked) "Detalle de Baúl Privado (${vaultItems.size} elementos)" else "Baúl Privado protegido (${storageStats.vaultCount} archivos cifrados)",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary
                                            )
                                            Text(
                                                text = if (vaultUnlocked) "Toca para inspeccionar desglose descifrado" else "Introduce la contraseña maestra para ver detalles o gestionar",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textMuted
                                            )
                                        }
                                    }
                                }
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
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    enabled = !isDiagnosing,
                                    onClick = onRunDiagnostics,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("run_diagnostics_button")
                                ) {
                                    Text(if (isDiagnosing) "Analizando..." else "Diagnosticar archivos", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { showFreeModal = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("free_copies_button")
                                ) {
                                    Icon(Icons.Default.CleaningServices, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Liberar copias", color = kuro.textPrimary, maxLines = 1, softWrap = false)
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

                1 -> { // Copias de Seguridad, Exportación Selectiva & Recuperación
                    item {
                        SettingsSectionCard(title = "Exportación independiente al dispositivo", icon = Icons.Default.FileDownload) {
                            Text(
                                text = "Selecciona uno, varios o todos tus mangas, libros y novelas para guardarlos fuera de la aplicación y conservarlos incluso si la desinstalas.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Contenidos (${selectedExportIds.size} / ${mangas.size})",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.accent
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = {
                                            selectedExportIds.clear()
                                            selectedExportIds.addAll(mangas.map { it.id })
                                        },
                                        modifier = Modifier.testTag("export_select_all_button")
                                    ) {
                                        Icon(Icons.Default.DoneAll, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Todos", color = kuro.accent)
                                    }
                                    if (selectedExportIds.isNotEmpty()) {
                                        TextButton(onClick = { selectedExportIds.clear() }) {
                                            Text("Ninguno", color = kuro.textSecondary)
                                        }
                                    }
                                }
                            }

                            if (mangas.isEmpty()) {
                                Text(
                                    text = "No tienes mangas ni libros descargados en tu biblioteca.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textMuted,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            } else {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 230.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    mangas.forEach { m ->
                                        val checked = selectedExportIds.contains(m.id)
                                        val mb = m.fileSize / (1024f * 1024f)
                                        val chLabel = if (m.chapters.isNotEmpty()) "${m.chapters.size} caps." else "${m.pageCount} págs."
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (checked) kuro.accentSubtle.copy(alpha = 0.45f) else kuro.bgElevated)
                                                .border(
                                                    1.dp,
                                                    if (checked) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .clickable {
                                                    if (checked) selectedExportIds.remove(m.id) else selectedExportIds.add(m.id)
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = {
                                                    if (checked) selectedExportIds.remove(m.id) else selectedExportIds.add(m.id)
                                                },
                                                colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = m.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${m.format.ext.uppercase()} · $chLabel · ${String.format("%.1f MB", mb)}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Formato de exportación:", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                BackupExportFormat.entries.forEach { fmt ->
                                    val sel = selectedExportFormat == fmt
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable { selectedExportFormat = fmt }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("export_format_${fmt.ext}")
                                    ) {
                                        Text(
                                            text = ".${fmt.ext}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sel) kuro.accent else kuro.textPrimary
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            val formatNote = when (selectedExportFormat) {
                                BackupExportFormat.KUROBACKUP -> "Respaldo integral Kuro: conserva título, autor, metadatos, capítulos, imágenes originales y textos completos para restaurar la app tal cual."
                                BackupExportFormat.ZIP -> "Carpetas por obra y capítulo (Obra/Capítulo 1/...) con imágenes originales sin compresión ni pérdida y textos de libros."
                                BackupExportFormat.PDF -> "Documento portable de lectura universal en calidad original. Si eliges varios títulos, se guardarán uno a uno en la carpeta que elijas."
                                BackupExportFormat.EPUB -> "Estándar para lectores externos: conserva estructura de capítulos en libros y crea cómics EPUB con imágenes por capítulos."
                            }
                            Text(
                                text = formatNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                enabled = selectedExportIds.isNotEmpty(),
                                onClick = {
                                    val ids = selectedExportIds.toSet()
                                    val fmt = selectedExportFormat
                                    val warnings = getIncompleteExportWarnings(ids)
                                    if (warnings.isNotEmpty()) {
                                        pendingIncompleteWarnings = warnings
                                        pendingIncompleteExportAction = { onExportSelective(ids, fmt) }
                                    } else {
                                        onExportSelective(ids, fmt)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_selective_export_button")
                            ) {
                                Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Exportar (${selectedExportIds.size}) en .${selectedExportFormat.ext}")
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(title = "Copias de seguridad rápidas", icon = Icons.Default.Backup) {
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
                        SettingsSectionCard(title = "Importar y recuperar respaldo", icon = Icons.Default.Restore) {
                            Text(
                                text = "Selecciona un archivo .kurobackup, .zip (respaldo Kuro o carpetas por capítulos) o .json para inspeccionarlo, detectar duplicados y restaurar tus libros y mangas.",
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
                                Text("Importar respaldo (.kurobackup / .zip / .json)")
                            }
                        }
                    }
                }

                2 -> { // Lector & Navegación
                    item {
                        SettingsSectionCard(title = "Preferencias del lector", icon = Icons.Default.MenuBook) {
                            Text("Dirección de lectura predeterminada", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReadingDirection.entries.forEach { dir ->
                                    val sel = settings.defaultReadingDirection == dir
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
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
                                            .padding(vertical = 8.dp, horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(dir.localizedLabel(s), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Ajuste de escala inicial", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScaleMode.entries.forEach { sc ->
                                    val sel = settings.readerSettings.scaleMode == sc
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(scaleMode = sc)) }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(sc.localizedLabel(s), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Sensibilidad de deslizamiento", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SwipeSensitivity.entries.forEach { sw ->
                                    val sel = settings.swipeSensitivity == sw
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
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
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(sw.localizedLabel(s), style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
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
                        SettingsSectionCard(title = "Fuentes tipográficas (EPUB / Novelas)", icon = Icons.Default.TextFields) {
                            Text(
                                text = "La fuente que elijas aquí o dentro del lector permanecerá guardada al cerrar y volver a abrir la aplicación.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                val builtInFonts = listOf(
                                    "Georgia, serif" to "Serif",
                                    "sans-serif" to "Sans",
                                    "monospace" to "Mono",
                                    "'Palatino Linotype', serif" to "Clásica"
                                )
                                builtInFonts.forEach { (css, label) ->
                                    val sel = settings.readerSettings.epubCustomFontPath == null &&
                                        settings.readerSettings.epubFontFamily == css
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                onUpdateSettings { st ->
                                                    st.copy(
                                                        readerSettings = st.readerSettings.copy(
                                                            epubFontFamily = css,
                                                            epubCustomFontPath = null
                                                        )
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                                    }
                                }
                                settings.readerSettings.savedCustomFonts
                                    .filter { File(it.filePath).exists() }
                                    .forEach { savedFont ->
                                        val sel = settings.readerSettings.epubCustomFontPath == savedFont.filePath
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onUpdateSettings { st ->
                                                        st.copy(
                                                            readerSettings = st.readerSettings.copy(
                                                                epubCustomFontPath = savedFont.filePath,
                                                                epubFontFamily = "'KuroCustomFont', serif"
                                                            )
                                                        )
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(savedFont.name, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1)
                                        }
                                    }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = { settingsFontPicker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_import_font_button")
                            ) {
                                Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Importar fuente (.ttf / .otf)", color = kuro.textPrimary)
                            }
                        }
                    }

                    item {
                        SettingsTtsAudiobookCard(
                            settings = settings,
                            controller = audiobookController,
                            onPersistTtsPrefs = onPersistTtsPrefs,
                            onShowMessage = onShowMessage
                        )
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
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (s.isEnglish) {
                                    "Concurrent web extractors (${settings.offscreenWebViewConcurrency})"
                                } else {
                                    "Extractores web simultáneos (${settings.offscreenWebViewConcurrency})"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = if (s.isEnglish) {
                                    "Hidden WebViews used when downloading chapters from links. Default: 4."
                                } else {
                                    "WebViews ocultos simultáneos al descargar capítulos por enlace. Por defecto: 4."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(2, 3, 4, 5, 6).forEach { conc ->
                                    val selected = settings.offscreenWebViewConcurrency.coerceIn(2, 6) == conc
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                            .border(
                                                1.dp,
                                                if (selected) kuro.accent else kuro.border,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clickable {
                                                onUpdateSettings { it.copy(offscreenWebViewConcurrency = conc) }
                                            }
                                            .testTag("settings_webview_concurrency_$conc")
                                    ) {
                                        Text(
                                            text = "${conc}x",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) kuro.accent else kuro.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SettingsDocumentTranslatorCard(
                            settings = settings,
                            onUpdateSettings = onUpdateSettings,
                            onShowMessage = onShowMessage
                        )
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
                        SettingsVaultManagerCard(
                            settings = settings,
                            vaultConfigured = vaultConfigured,
                            vaultUnlocked = vaultUnlocked,
                            vaultItems = vaultItems,
                            vaultDiskBytes = storageStats.vaultBytes,
                            vaultDiskCount = storageStats.vaultCount,
                            onUnlockVault = onUnlockVault,
                            onLockVault = onLockVault,
                            onChangeVaultPassword = onChangeVaultPassword,
                            onExportDecryptedVault = onExportDecryptedVault,
                            onUpdateSettings = onUpdateSettings,
                            onShowMessage = onShowMessage
                        )
                    }

                    item {
                        SettingsSectionCard(
                            title = if (s.isEnglish) "Allowed RAM & AI acceleration" else "Memoria RAM permitida (IA y proceso)",
                            icon = Icons.Default.Memory
                        ) {
                            Text(
                                text = if (s.isEnglish) {
                                    "Choose how much RAM Kuro can allocate for local AI upscaling and batch processing. Higher RAM enables larger neural blocks, dual workers, and faster page pipelining."
                                } else {
                                    "Decide cuánta memoria RAM puede usar Kuro al mejorar imágenes con IA local y procesar lotes. Más RAM permite bloques neuronales más grandes, doble sesión y precarga rápida."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            AiRamBudgetSelector(
                                configuredRamMb = settings.aiMaxRamMb,
                                onSelectRamMb = { chosenMb ->
                                    onUpdateSettings { it.copy(aiMaxRamMb = chosenMb) }
                                    val label = if (chosenMb <= 0) {
                                        if (s.isEnglish) "Auto" else "Automático"
                                    } else if (chosenMb >= 1024 && chosenMb % 1024 == 0) {
                                        "${chosenMb / 1024} GB"
                                    } else {
                                        "$chosenMb MB"
                                    }
                                    onShowMessage(
                                        if (s.isEnglish) "RAM limit updated: $label"
                                        else "Límite de RAM actualizado: $label"
                                    )
                                }
                            )
                        }
                    }

                    item {
                        SettingsSectionCard(title = "Diagnóstico interno y rendimiento", icon = Icons.Default.Memory) {
                            val profile = remember(currentSubTab, systemDiagnostics.size) {
                                AdaptiveResourceManager.recommendProfile(context)
                            }
                            val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                            val errorCounts = remember(systemDiagnostics) {
                                systemDiagnostics.mapNotNull { it.category }.groupingBy { it }.eachCount()
                            }
                            val filteredDiagnostics = remember(systemDiagnostics, selectedDiagnosticCategory) {
                                val cat = selectedDiagnosticCategory
                                if (cat == null) systemDiagnostics else systemDiagnostics.filter { it.category == cat }
                            }

                            Text(
                                text = "Perfil adaptativo en tiempo real según memoria y espacio libre del dispositivo (registro sanitizado sin enlaces privados ni cookies).",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                StorageStatBox(
                                    label = "RAM disp. / total",
                                    value = "${profile.availableRamMb}/${profile.totalRamMb} MB",
                                    color = if (profile.isLowRamDevice) kuro.warning else kuro.infoAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                StorageStatBox(
                                    label = "Hilos novela / manga",
                                    value = "${profile.novelExtractConcurrency}x · ${profile.mangaImageConcurrency}x",
                                    color = kuro.accent,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                StorageStatBox(
                                    label = "Lote · Tareas activas",
                                    value = "${profile.translationBatchChars} · $activeBackgroundTasksCount",
                                    color = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.accentSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                StorageStatBox(
                                    label = "Eventos guardados",
                                    value = "${systemDiagnostics.size}",
                                    color = if (errorCounts.isNotEmpty()) kuro.warning else kuro.success,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                FilterChip(
                                    selected = selectedDiagnosticCategory == null,
                                    onClick = { selectedDiagnosticCategory = null },
                                    label = { Text("Todas (${systemDiagnostics.size})") }
                                )
                                KuroErrorCategory.entries.forEach { cat ->
                                    val cnt = errorCounts[cat] ?: 0
                                    if (cnt > 0 || selectedDiagnosticCategory == cat) {
                                        FilterChip(
                                            selected = selectedDiagnosticCategory == cat,
                                            onClick = {
                                                selectedDiagnosticCategory = if (selectedDiagnosticCategory == cat) null else cat
                                            },
                                            label = { Text("${cat.labelEs} ($cnt)") }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            if (filteredDiagnostics.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgElevated)
                                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = "Sin eventos registrados en esta categoría.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted
                                    )
                                }
                            } else {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgBase)
                                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                        .verticalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    filteredDiagnostics.take(40).forEach { ev ->
                                        val sevColor = when (ev.severity) {
                                            DiagnosticSeverity.ERROR -> kuro.danger
                                            DiagnosticSeverity.WARN -> kuro.warning
                                            DiagnosticSeverity.INFO -> kuro.success
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(kuro.bgCard)
                                                .padding(8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "${ev.severity.name} · ${ev.operation} :: ${ev.stage}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = sevColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = buildString {
                                                        append(timeFmt.format(Date(ev.timestampMs)))
                                                        ev.durationMs?.let { append(" · ${it}ms") }
                                                    },
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textMuted
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = ev.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val report = KuroDiagnostics.formatExportReport()
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Kuro Diagnostics", report))
                                        onShowMessage("Reporte técnico sanitizado copiado al portapapeles")
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_copy_diagnostics_button")
                                ) {
                                    Icon(Icons.Default.ContentCopy, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copiar reporte", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    enabled = systemDiagnostics.isNotEmpty(),
                                    onClick = onClearSystemDiagnostics,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_clear_diagnostics_button")
                                ) {
                                    Icon(Icons.Default.CleaningServices, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Limpiar log", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_reset_all_button")
                            ) {
                                Icon(Icons.Default.DeleteForever, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.resetLibraryBtn, maxLines = 1, softWrap = false)
                            }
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
        val hasVaultContent = vaultConfigured || storageStats.vaultCount > 0 || storageStats.vaultBytes > 0L
        val vaultMbStr = String.format("%.1f MB", storageStats.vaultBytes / (1024f * 1024f))
        AlertDialog(
            onDismissRequest = {
                showResetConfirm = false
                resetIncludeVault = false
                resetVaultPassword = ""
                resetVaultError = null
            },
            containerColor = kuro.bgCard,
            title = { Text("¿Restablecer toda la biblioteca?", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Se borrarán todas las copias internas de biblioteca, series, marcadores y progreso guardado en Kuro Library.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    if (hasVaultContent) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgElevated)
                                .clickable {
                                    resetIncludeVault = !resetIncludeVault
                                    resetVaultError = null
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Checkbox(
                                checked = resetIncludeVault,
                                onCheckedChange = {
                                    resetIncludeVault = it
                                    resetVaultError = null
                                },
                                colors = CheckboxDefaults.colors(checkedColor = kuro.danger)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "También eliminar la Bóveda Privada",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.danger
                                )
                                Text(
                                    "${storageStats.vaultCount} archivo(s) cifrado(s) · $vaultMbStr",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                            }
                        }
                        if (resetIncludeVault && vaultConfigured) {
                            OutlinedTextField(
                                value = resetVaultPassword,
                                onValueChange = {
                                    resetVaultPassword = it
                                    resetVaultError = null
                                },
                                label = { Text("Contraseña de la Bóveda Privada") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reset_vault_password_input")
                            )
                            resetVaultError?.let { err ->
                                Text(err, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (resetIncludeVault && vaultConfigured) {
                            scope.launch {
                                val chars = resetVaultPassword.toCharArray()
                                val ok = onVerifyVaultPassword(chars)
                                chars.fill('\u0000')
                                if (ok) {
                                    resetVaultPassword = ""
                                    resetVaultError = null
                                    showResetConfirm = false
                                    val wipeVault = resetIncludeVault
                                    resetIncludeVault = false
                                    onClearAllData(wipeVault)
                                } else {
                                    resetVaultError = "Contraseña de bóveda incorrecta"
                                }
                            }
                        } else {
                            val wipeVault = resetIncludeVault
                            resetIncludeVault = false
                            resetVaultPassword = ""
                            showResetConfirm = false
                            onClearAllData(wipeVault)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                    modifier = Modifier.testTag("confirm_reset_all_btn")
                ) { Text(if (resetIncludeVault) "Borrar todo + Bóveda" else "Sí, borrar biblioteca") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        resetIncludeVault = false
                        resetVaultPassword = ""
                        resetVaultError = null
                    }
                ) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    if (showStorageVaultAuthDialog) {
        AlertDialog(
            onDismissRequest = { showStorageVaultAuthDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Contraseña del Baúl Privado", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Ingresa la contraseña maestra para inspeccionar el desglose detallado de la Bóveda Privada (${String.format("%.1f MB", storageStats.vaultBytes / (1024f * 1024f))}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = storageVaultPwInput,
                        onValueChange = {
                            storageVaultPwInput = it
                            storageVaultPwError = null
                        },
                        label = { Text("Contraseña maestra") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("storage_vault_password_input")
                    )
                    storageVaultPwError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val chars = storageVaultPwInput.toCharArray()
                            val ok = onUnlockVault(chars)
                            chars.fill('\u0000')
                            if (ok) {
                                storageVaultPwInput = ""
                                storageVaultPwError = null
                                showStorageVaultAuthDialog = false
                                showStorageVaultDetailsDialog = true
                            } else {
                                storageVaultPwError = "Contraseña incorrecta"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Verificar") }
            },
            dismissButton = {
                TextButton(onClick = { showStorageVaultAuthDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showStorageVaultDetailsDialog && vaultUnlocked) {
        AlertDialog(
            onDismissRequest = { showStorageVaultDetailsDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Desglose del Baúl Privado", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Peso total cifrado: ${String.format("%.2f MB", storageStats.vaultBytes / (1024f * 1024f))} · ${vaultItems.size} elementos",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.accentSecondary
                    )
                    if (vaultItems.isEmpty()) {
                        Text("No hay elementos cifrados actualmente.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            vaultItems.sortedByDescending { it.originalSizeBytes }.forEach { item ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(kuro.bgElevated)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.contentType.name} · .${item.formatExt}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                    Text(
                                        text = String.format("%.1f MB", item.originalSizeBytes / (1024f * 1024f)),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showStorageVaultDetailsDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Cerrar") }
            }
        )
    }

    if (pendingIncompleteWarnings.isNotEmpty() && pendingIncompleteExportAction != null) {
        IncompleteExportWarningDialog(
            warnings = pendingIncompleteWarnings,
            onConfirmAnyway = {
                val act = pendingIncompleteExportAction
                pendingIncompleteWarnings = emptyList()
                pendingIncompleteExportAction = null
                act?.invoke()
            },
            onDismiss = {
                pendingIncompleteWarnings = emptyList()
                pendingIncompleteExportAction = null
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDocumentTranslatorCard(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val selectedProvider = DocumentTranslationProvider.fromId(settings.translatorProviderId)

    SettingsSectionCard(title = "Traductor de libros y documentos", icon = Icons.Default.Translate) {
        Text(
            text = "Traducción invisible dentro de Kuro sin abrir navegadores externos. Elige el traductor predeterminado para descargar e importar el documento traducido directo en la app.",
            style = MaterialTheme.typography.bodySmall,
            color = kuro.textSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))

        Text("Traductor predeterminado", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DocumentTranslationProvider.entries.forEach { provider ->
                FilterChip(
                    selected = selectedProvider == provider,
                    onClick = {
                        onUpdateSettings { it.copy(translatorProviderId = provider.id) }
                        onShowMessage("Traductor predeterminado: ${provider.labelEs}")
                    },
                    label = { Text(provider.labelEs, maxLines = 1, softWrap = false) }
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = selectedProvider.descriptionEs,
            style = MaterialTheme.typography.bodySmall,
            color = kuro.textMuted
        )

        Spacer(modifier = Modifier.height(12.dp))
        Text("Idioma de destino predeterminado", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { lang ->
                FilterChip(
                    selected = settings.webTranslationTargetLang == lang.code,
                    onClick = { onUpdateSettings { it.copy(webTranslationTargetLang = lang.code) } },
                    label = { Text(lang.labelEs, maxLines = 1, softWrap = false) }
                )
            }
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
