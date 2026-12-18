package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tune
import com.example.ui.reader.LocalProseModelsSection
import com.example.ui.reader.OfflineLanguageModelsSection
import com.example.ui.reader.ProviderModuleTarget
import com.example.ui.reader.TranslationProviderManagerSheet
import com.example.data.ai.LocalAiModelSpec
import com.example.data.ai.LocalAiModelState
import com.example.data.audio.AudiobookTtsController
import com.example.data.model.AppSettings
import com.example.data.model.AppThemeMode
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupExportFormat
import com.example.data.model.BackupScope
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.MangaItem
import com.example.data.model.PRESET_PALETTES
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.ReadingDirection
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedCustomFont
import com.example.data.model.ScaleMode
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.SwipeSensitivity
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.parser.FileParserService
import com.example.data.reader.BookCacheStats
import com.example.data.reader.BookTranslationCoordinator
import com.example.data.reader.BookTranslationCoordinatorRegistry
import com.example.data.reader.LocalProseDownloadStatus
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseTranslationManager
import com.example.data.reader.MlKitLocalTranslationManager
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.resolveBookProvider
import com.example.data.reader.resolveMangaProvider
import com.example.data.repository.DownloadedStorageCategory
import com.example.data.repository.StorageUsageStats
import com.example.data.web.MangaCompressionPreset
import com.example.data.web.MangaStorageOptimizer
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticEvent
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import com.example.data.system.KuroErrorCategory
import com.example.ui.NavTab
import com.example.ui.component.AiModelDownloadList
import com.example.ui.component.AiRamBudgetSelector
import com.example.ui.components.KuroActionTile
import com.example.ui.components.KuroSectionHeader
import com.example.ui.components.KuroStatMetricTile
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedDesc
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ACCENT_SWATCHES = listOf("#8B5CF6", "#EC4899", "#3B82F6", "#10B981", "#F59E0B", "#E11D48")

private enum class SettingsCategory(
    val shortLabel: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val group: Int,
    val icon: ImageVector
) {
    APARIENCIA(
        shortLabel = "Apariencia",
        title = "Apariencia e idioma",
        subtitle = "Tema oscuro o claro, colores y lengua de la app",
        keywords = "tema oscuro claro amoled color paleta acento idioma español english",
        group = 0,
        icon = Icons.Default.Palette
    ),
    LECTURA(
        shortLabel = "Lectura",
        title = "Lectura y voz",
        subtitle = "Cómo pasar páginas, tamaño de letra y audio",
        keywords = "lector pagina direccion escala fuente epub novela pdf tts voz audiolibro",
        group = 0,
        icon = Icons.Default.MenuBook
    ),
    BIBLIOTECA(
        shortLabel = "Biblioteca",
        title = "Biblioteca y series",
        subtitle = "Cómo guardar archivos y ordenar tus colecciones",
        keywords = "importar libros mangas series colecciones docx epub estanteria historial",
        group = 0,
        icon = Icons.AutoMirrored.Filled.LibraryBooks
    ),
    NAVEGADOR(
        shortLabel = "Navegador",
        title = "Navegador web",
        subtitle = "Buscador, página inicial y cookies",
        keywords = "web navegador buscador google inicio sesion cookies pagina captura",
        group = 1,
        icon = Icons.Default.Public
    ),
    DESCARGAS(
        shortLabel = "Descargas",
        title = "Descargas",
        subtitle = "Cola en segundo plano y ahorro de espacio",
        keywords = "descargas cola video manga compresion ahorrar espacio optimizar",
        group = 1,
        icon = Icons.Default.CloudDownload
    ),
    TRADUCCION(
        shortLabel = "Traducción",
        title = "Traducción",
        subtitle = "Idioma y motor para traducir libros y mangas",
        keywords = "traducir traduccion idioma motor offline api libros manga documentos",
        group = 2,
        icon = Icons.Default.Translate
    ),
    INTELIGENCIA_ARTIFICIAL(
        shortLabel = "IA",
        title = "Mejora con IA",
        subtitle = "Modelos para mejorar calidad de imágenes",
        keywords = "ia inteligencia artificial onnx ram memoria modelo hd super resolucion",
        group = 2,
        icon = Icons.Default.AutoAwesome
    ),
    PRIVACIDAD(
        shortLabel = "Privacidad",
        title = "Privacidad y seguridad",
        subtitle = "Bloquear anuncios y proteger tu bóveda con clave",
        keywords = "privacidad anuncios adguard dns ventanas emergentes boveda clave pin contraseña",
        group = 3,
        icon = Icons.Default.Shield
    ),
    ALMACENAMIENTO(
        shortLabel = "Almacenamiento",
        title = "Espacio y copias",
        subtitle = "Ver cuánto ocupa todo, limpiar y respaldar",
        keywords = "espacio almacenamiento limpiar basura copia seguridad respaldo backup zip json exportar restaurar",
        group = 3,
        icon = Icons.Default.Storage
    ),
    SISTEMA(
        shortLabel = "Sistema",
        title = "Acerca de y sistema",
        subtitle = "Versión, diagnóstico, tutorial y restablecer",
        keywords = "sistema version diagnostico logs errores tutorial inicio restablecer borrar todo",
        group = 3,
        icon = Icons.Default.Memory
    )
}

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
    onWipeVault: suspend (CharArray) -> Boolean = { false },
    onDeleteVaultItems: (Set<String>) -> Unit = {},
    audiobookController: AudiobookTtsController? = null,
    onPersistTtsPrefs: (String, String, Float, Float) -> Unit = { _, _, _, _ -> },
    aiModelStates: List<LocalAiModelState> = emptyList(),
    downloadingAiModelId: String? = null,
    onDownloadAiModel: (LocalAiModelSpec) -> Unit = {},
    onCancelAiModelDownload: () -> Unit = {},
    onDeleteAiModel: (LocalAiModelSpec) -> Unit = {},
    onNavigateTab: (NavTab) -> Unit = {},
    onClearWebCookies: () -> Unit = {},
    translationCredentialStore: SecureTranslationCredentialStore? = null,
    onSaveTranslationProvider: (TranslationProviderProfile, String?) -> Unit = { _, _ -> },
    onDeleteTranslationProvider: (String) -> Unit = {},
    isOptimizingStorage: Boolean = false,
    storageOptimizeProgress: Pair<Int, Int>? = null,
    storageOptimizeDetail: String = "",
    isCleaningResidualStorage: Boolean = false,
    onOptimizeMangasStorage: (Set<String>, MangaCompressionPreset) -> Unit = { _, _ -> },
    onCleanResidualStorage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeCategoryIndex by remember { mutableStateOf<Int?>(null) }
    var settingsSearchQuery by remember { mutableStateOf("") }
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
    var showWipeVaultPinDialog by remember { mutableStateOf(false) }
    var wipeVaultPinInput by remember { mutableStateOf("") }
    var wipeVaultPinError by remember { mutableStateOf<String?>(null) }
    var wipeVaultBusy by remember { mutableStateOf(false) }
    var pendingDeleteVaultIds by remember { mutableStateOf<Set<String>?>(null) }
    var deleteVaultItemsPinInput by remember { mutableStateOf("") }
    var deleteVaultItemsPinError by remember { mutableStateOf<String?>(null) }
    var selectedDownloadFilter by remember { mutableStateOf<DownloadedStorageCategory?>(null) }
    var selectedDiagnosticCategory by remember { mutableStateOf<KuroErrorCategory?>(null) }
    var pendingIncompleteWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingIncompleteExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var homepageUrlDraft by remember(settings.webHomepageUrl) { mutableStateOf(settings.webHomepageUrl) }

    val selectedExportIds = remember { mutableStateListOf<String>() }
    val selectedOptimizeIds = remember { mutableStateListOf<String>() }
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

    val categories = SettingsCategory.entries
    val activeCategory = activeCategoryIndex?.let { categories[it.coerceIn(0, categories.lastIndex)] }

    BackHandler(enabled = activeCategory != null) {
        activeCategoryIndex = null
    }

    Column(modifier = modifier.fillMaxSize().background(kuro.bgBase)) {
        AnimatedContent(
            targetState = activeCategory,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
            label = "settings_category_anim",
            modifier = Modifier.fillMaxSize()
        ) { category ->
            if (category == null) {
                val query = settingsSearchQuery.trim().lowercase(Locale.ROOT)
                val filteredCategories = if (query.isBlank()) {
                    categories
                } else {
                    categories.filter { cat ->
                        cat.title.lowercase(Locale.ROOT).contains(query) ||
                            cat.shortLabel.lowercase(Locale.ROOT).contains(query) ||
                            cat.subtitle.lowercase(Locale.ROOT).contains(query) ||
                            cat.keywords.contains(query)
                    }
                }
                val groupTitles = listOf(
                    "Personalizar",
                    "Web y descargas",
                    "Funciones inteligentes",
                    "Seguridad y sistema"
                )
                val quickThemeNext = when (settings.theme) {
                    AppThemeMode.AMOLED -> AppThemeMode.DARK
                    AppThemeMode.DARK -> AppThemeMode.LIGHT
                    AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
                    AppThemeMode.SYSTEM -> AppThemeMode.AMOLED
                }
                Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (s.isEnglish) "Settings" else "Ajustes",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = if (s.isEnglish) {
                                        "Everything organized simply in one place"
                                    } else {
                                        "Todo organizado de forma simple para encontrarlo rápido"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = settingsSearchQuery,
                                onValueChange = { settingsSearchQuery = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = if (s.isEnglish) "Search theme, backups, voice…" else "Buscar tema, idioma, copias, descargas…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = kuro.textMuted, modifier = Modifier.size(20.dp))
                                },
                                trailingIcon = {
                                    if (settingsSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { settingsSearchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (query.isBlank()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (s.isEnglish) "Quick controls" else "Lo más usado",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textSecondary,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                    KuroSurfaceCard(cornerRadius = 20.dp, contentPadding = 12.dp) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    onUpdateSettings {
                                                        it.copy(useCustomColors = false, theme = quickThemeNext)
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(kuro.accentSubtle)
                                            ) {
                                                Icon(Icons.Default.Palette, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (s.isEnglish) "Theme" else "Tema de la app",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary
                                                )
                                                Text(
                                                    text = if (settings.useCustomColors) "Personalizado" else settings.theme.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            Text(
                                                text = if (s.isEnglish) "Change" else "Cambiar",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.accent
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                                .height(1.dp)
                                                .background(kuro.border.copy(alpha = 0.6f))
                                        )

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    val nextLang = when (settings.language.lowercase(Locale.ROOT)) {
                                                        "es" -> "en"
                                                        "en" -> "system"
                                                        else -> "es"
                                                    }
                                                    onUpdateSettings { it.copy(language = nextLang) }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(kuro.infoAccent.copy(alpha = 0.14f))
                                            ) {
                                                Icon(Icons.Default.Language, null, tint = kuro.infoAccent, modifier = Modifier.size(18.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (s.isEnglish) "Language" else "Idioma",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary
                                                )
                                                Text(
                                                    text = when (settings.language.lowercase(Locale.ROOT)) {
                                                        "es" -> "Español"
                                                        "en" -> "English"
                                                        else -> s.languageAuto
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            Text(
                                                text = if (s.isEnglish) "Change" else "Cambiar",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.accent
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                                .height(1.dp)
                                                .background(kuro.border.copy(alpha = 0.6f))
                                        )

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(kuro.success.copy(alpha = 0.14f))
                                            ) {
                                                Icon(Icons.Default.Shield, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (s.isEnglish) "Ad blocker" else "Bloquear anuncios",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary
                                                )
                                                Text(
                                                    text = if (s.isEnglish) "Cleaner web browsing" else "Navega sin publicidad molesta",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            Switch(
                                                checked = settings.adGuardDnsEnabled,
                                                onCheckedChange = { enabled ->
                                                    onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) }
                                                },
                                                colors = SwitchDefaults.colors(checkedTrackColor = kuro.accent)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (query.isNotBlank()) {
                            item {
                                if (filteredCategories.isEmpty()) {
                                    Text(
                                        text = "No encontramos ningún ajuste para \"$settingsSearchQuery\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 20.dp)
                                    )
                                } else {
                                    KuroSurfaceCard(cornerRadius = 20.dp, contentPadding = 8.dp) {
                                        filteredCategories.forEachIndexed { rowIdx, cat ->
                                            val originalIdx = categories.indexOf(cat)
                                            SettingsHubRow(
                                                icon = cat.icon,
                                                title = cat.title,
                                                subtitle = cat.subtitle,
                                                onClick = { activeCategoryIndex = originalIdx },
                                                testTag = "settings_subtab_$originalIdx"
                                            )
                                            if (rowIdx < filteredCategories.lastIndex) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 58.dp, end = 12.dp)
                                                        .height(1.dp)
                                                        .background(kuro.border.copy(alpha = 0.55f))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            groupTitles.forEachIndexed { groupIdx, groupTitle ->
                                val groupItems = categories.filter { it.group == groupIdx }
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = groupTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textSecondary,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                        KuroSurfaceCard(cornerRadius = 20.dp, contentPadding = 8.dp) {
                                            groupItems.forEachIndexed { rowIdx, cat ->
                                                val originalIdx = categories.indexOf(cat)
                                                SettingsHubRow(
                                                    icon = cat.icon,
                                                    title = cat.title,
                                                    subtitle = cat.subtitle,
                                                    onClick = { activeCategoryIndex = originalIdx },
                                                    testTag = "settings_subtab_$originalIdx"
                                                )
                                                if (rowIdx < groupItems.lastIndex) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(start = 58.dp, end = 12.dp)
                                                            .height(1.dp)
                                                            .background(kuro.border.copy(alpha = 0.55f))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(color = kuro.bgSurface, modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                IconButton(
                                    onClick = { activeCategoryIndex = null },
                                    modifier = Modifier.testTag("settings_back_to_hub")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Volver a Ajustes",
                                        tint = kuro.textPrimary
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.accentSubtle)
                                ) {
                                    Icon(category.icon, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = category.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = category.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(kuro.border)
                            )
                        }
                    }

                    Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxSize()
                        ) {
                            when (category) {
                        SettingsCategory.APARIENCIA -> {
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
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(mode.localizedLabel(s), style = MaterialTheme.typography.titleSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                                    Text(mode.localizedDesc(s), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                                }
                                                if (sel) {
                                                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(kuro.accent))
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
                                                    .size(34.dp)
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
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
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
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(primary = v), accentColor = v) }
                                        }
                                        HexColorField("Acento secundario", c.secondary) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(secondary = v)) }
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
                                        HexColorField("Texto secundario", c.textSecondary) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(textSecondary = v)) }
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
                                                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(kuro.accent))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.LECTURA -> {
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
                                            .heightIn(min = 48.dp)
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
                        }

                        SettingsCategory.BIBLIOTECA -> {
                            item {
                                SettingsSectionCard(title = "Importación y organización", icon = Icons.AutoMirrored.Filled.LibraryBooks) {
                                    Text("Estrategia predeterminada al importar", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf("copy" to "Copia interna", "reference" to "Solo referencia").forEach { (key, title) ->
                                            val sel = settings.defaultImportStrategy == key
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable { onUpdateSettings { it.copy(defaultImportStrategy = key) } }
                                                    .padding(10.dp)
                                            ) {
                                                Text(title, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    SettingToggleRow(
                                        label = "Limpiar DOCX intermedio tras convertir a EPUB",
                                        checked = settings.cleanIntermediateDocxAfterEpub
                                    ) { v ->
                                        onUpdateSettings { it.copy(cleanIntermediateDocxAfterEpub = v) }
                                    }
                                }
                            }

                            item {
                                KuroSectionHeader(
                                    title = "Secciones de tu biblioteca",
                                    subtitle = "Acceso directo a tus estanterías y vistas organizativas"
                                )
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroActionTile(
                                            icon = Icons.Default.CollectionsBookmark,
                                            title = s.tabSeries,
                                            subtitle = "Sagas y orden de tomos",
                                            accent = kuro.accent,
                                            onClick = { onNavigateTab(NavTab.SERIES) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroActionTile(
                                            icon = Icons.Default.FolderSpecial,
                                            title = s.tabCollections,
                                            subtitle = "Carpetas y categorías",
                                            accent = kuro.accentSecondary,
                                            onClick = { onNavigateTab(NavTab.COLLECTIONS) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroActionTile(
                                            icon = Icons.Default.Lock,
                                            title = s.tabPrivate,
                                            subtitle = if (vaultUnlocked) "Bóveda abierta" else "Bóveda AES-256",
                                            accent = kuro.infoAccent,
                                            onClick = { onNavigateTab(NavTab.PRIVATE) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroActionTile(
                                            icon = Icons.Default.History,
                                            title = s.tabHistory,
                                            subtitle = "Actividad de lectura",
                                            accent = kuro.success,
                                            onClick = { onNavigateTab(NavTab.HISTORY) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        SettingsCategory.NAVEGADOR -> {
                            item {
                                SettingsSectionCard(title = "Buscador y página de inicio", icon = Icons.Default.Public) {
                                    Text("Buscador predeterminado de la barra superior", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            "google" to "Google",
                                            "duckduckgo" to "DuckDuckGo",
                                            "bing" to "Bing",
                                            "brave" to "Brave"
                                        ).forEach { (id, label) ->
                                            val sel = settings.webSearchEngine.equals(id, ignoreCase = true)
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .heightIn(min = 42.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable { onUpdateSettings { it.copy(webSearchEngine = id) } }
                                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (sel) kuro.accent else kuro.textPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text("Pantalla de inicio del navegador", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        listOf("portal" to "Portal Kuro", "custom" to "URL personalizada").forEach { (mode, label) ->
                                            val sel = settings.webHomepageMode == mode
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 44.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable { onUpdateSettings { it.copy(webHomepageMode = mode) } }
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (sel) kuro.accent else kuro.textPrimary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    if (settings.webHomepageMode == "custom") {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedTextField(
                                                value = homepageUrlDraft,
                                                onValueChange = { homepageUrlDraft = it },
                                                label = { Text("URL de inicio") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                enabled = homepageUrlDraft.isNotBlank(),
                                                onClick = {
                                                    val clean = homepageUrlDraft.trim()
                                                    onUpdateSettings { it.copy(webHomepageUrl = clean) }
                                                    onShowMessage("Página de inicio guardada")
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("Guardar")
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = "Portal, captura y datos web", icon = Icons.Default.Build) {
                                    SettingToggleRow("Mostrar iconos en marcadores", settings.webShowFavicons) { v ->
                                        onUpdateSettings { it.copy(webShowFavicons = v) }
                                    }
                                    SettingToggleRow("Distribución compacta de marcadores", settings.webCompactBookmarks) { v ->
                                        onUpdateSettings { it.copy(webCompactBookmarks = v) }
                                    }
                                    SettingToggleRow("Mostrar accesos rápidos en inicio web", settings.webShowQuickAccess) { v ->
                                        onUpdateSettings { it.copy(webShowQuickAccess = v) }
                                    }
                                    SettingToggleRow("Auto-scroll al capturar páginas web", settings.webCaptureAutoScrollEnabled) { v ->
                                        onUpdateSettings { it.copy(webCaptureAutoScrollEnabled = v) }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = {
                                                onClearWebCookies()
                                                onShowMessage("Cookies y caché de sesión limpiadas")
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.CleaningServices, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Limpiar cookies", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                        }
                                        Button(
                                            onClick = { onNavigateTab(NavTab.WEB) },
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Public, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Abrir Web", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.DESCARGAS -> {
                            item {
                                SettingsSectionCard(title = "Cola de descargas y procesos", icon = Icons.Default.CloudDownload) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "Procesos activos",
                                            value = "$activeBackgroundTasksCount",
                                            accent = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = "Extractores web",
                                            value = "${settings.offscreenWebViewConcurrency.coerceIn(2, 6)}x",
                                            accent = kuro.infoAccent,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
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
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (selected) kuro.accent else kuro.textPrimary
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { onNavigateTab(NavTab.DOWNLOADS) },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Abrir gestor de descargas")
                                    }
                                }
                            }

                            item {
                                val currentPreset = MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
                                SettingsSectionCard(title = "Compresión inteligente al descargar", icon = Icons.Default.Compress) {
                                    SettingToggleRow(
                                        label = "Optimizar automáticamente mangas nuevos (sin pérdida visual)",
                                        checked = settings.autoOptimizeMangaStorage
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(autoOptimizeMangaStorage = enabled) }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Convierte páginas pesadas a WebP en su resolución 100% original (ahorra entre 60% y 85% de espacio) y limpia carpetas temporales tras empaquetar.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MangaCompressionPreset.entries.forEach { preset ->
                                            FilterChip(
                                                selected = currentPreset == preset,
                                                onClick = {
                                                    onUpdateSettings { it.copy(mangaOptimizationPreset = preset.id) }
                                                },
                                                label = { Text(preset.shortLabelEs, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentPreset.descriptionEs,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted
                                    )
                                }
                            }
                        }

                        SettingsCategory.INTELIGENCIA_ARTIFICIAL -> {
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
                                SettingsSectionCard(
                                    title = "Modelos locales ONNX (Super-Resolución)",
                                    icon = Icons.Default.AutoAwesome
                                ) {
                                    Text(
                                        text = "Descarga o administra los modelos neuronales sin conexión que mejoran la nitidez de mangas e ilustraciones dentro del dispositivo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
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

                        SettingsCategory.TRADUCCION -> {
                            item {
                                val resolvedStore = translationCredentialStore
                                    ?: remember(context) { SecureTranslationCredentialStore(context.applicationContext) }
                                SettingsDocumentTranslatorCard(
                                    settings = settings,
                                    credentialStore = resolvedStore,
                                    onSaveTranslationProvider = onSaveTranslationProvider,
                                    onDeleteTranslationProvider = onDeleteTranslationProvider,
                                    onUpdateSettings = onUpdateSettings,
                                    onShowMessage = onShowMessage
                                )
                            }
                        }

                        SettingsCategory.PRIVACIDAD -> {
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
                                KuroActionTile(
                                    icon = Icons.Default.Lock,
                                    title = "Ir al Baúl Privado",
                                    subtitle = if (vaultUnlocked) "Bóveda abierta (${vaultItems.size} elementos)" else "Abrir pantalla protegida",
                                    accent = kuro.accentSecondary,
                                    onClick = { onNavigateTab(NavTab.PRIVATE) }
                                )
                            }
                        }

                        SettingsCategory.ALMACENAMIENTO -> {
                            item {
                                SettingsSectionCard(title = "Espacio del dispositivo y Kuro Library", icon = Icons.Default.Storage) {
                                    val totalAccountedKuro = storageStats.internalBytes +
                                        storageStats.videosInternalBytes +
                                        storageStats.musicBytes +
                                        storageStats.aiModelsBytes +
                                        storageStats.aiWorkspaceBytes +
                                        storageStats.libraryMetaBytes +
                                        storageStats.vaultBytes +
                                        storageStats.orphanResidualBytes
                                    val realAppUsed = storageStats.totalAppDiskBytes.coerceAtLeast(totalAccountedKuro)
                                    val otherInternalBytes = (realAppUsed - totalAccountedKuro).coerceAtLeast(0L)

                                    Text(
                                        text = "Disponible: ${MangaStorageOptimizer.formatBytesReadable(storageStats.availableBytes)} · Ocupado real por la app: ${MangaStorageOptimizer.formatBytesReadable(realAppUsed)}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "Biblioteca (${storageStats.internalCount})",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.internalBytes),
                                            accent = kuro.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = "Referencias (${storageStats.referenceCount})",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.referenceBytes),
                                            accent = kuro.success,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "Vídeos (${storageStats.videosInternalCount})",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.videosInternalBytes),
                                            accent = kuro.infoAccent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = "Música (${storageStats.musicCount})",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.musicBytes),
                                            accent = kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "Modelos IA (${storageStats.aiModelsCount})",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.aiModelsBytes),
                                            accent = kuro.warning,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = "Chats, Portadas y Caché Trad.",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.aiWorkspaceBytes + storageStats.libraryMetaBytes),
                                            accent = kuro.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (otherInternalBytes > 2L * 1024L * 1024L) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Otros datos internos (BD, ML Kit, datos Web): ${MangaStorageOptimizer.formatBytesReadable(otherInternalBytes)}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(kuro.bgElevated)
                                            .border(
                                                1.dp,
                                                if (storageStats.orphanResidualBytes > 0L) kuro.warning.copy(alpha = 0.55f) else kuro.border,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .padding(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                            Text(
                                                text = "Temporales, caché y restos basura",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary
                                            )
                                            Text(
                                                text = if (storageStats.orphanResidualBytes > 0L) {
                                                    "${MangaStorageOptimizer.formatBytesReadable(storageStats.orphanResidualBytes)} recuperables (cachés web/imágenes y archivos extraídos)"
                                                } else {
                                                    "Sin caché residual ni carpetas huérfanas"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (storageStats.orphanResidualBytes > 0L) kuro.warning else kuro.textMuted
                                            )
                                        }
                                        OutlinedButton(
                                            enabled = !isCleaningResidualStorage && !isOptimizingStorage,
                                            onClick = onCleanResidualStorage,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 44.dp)
                                                .testTag("settings_clean_residual_button")
                                        ) {
                                            Icon(Icons.Default.CleaningServices, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (isCleaningResidualStorage) "Limpiando..." else "Limpiar",
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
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

                            item {
                                SettingsSectionCard(title = "Bóveda Privada (Sección protegida)", icon = Icons.Default.Lock) {
                                    val hasVaultData = vaultConfigured || storageStats.vaultBytes > 0L || storageStats.vaultCount > 0
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "Archivos cifrados",
                                            value = "${storageStats.vaultCount}",
                                            accent = kuro.accentSecondary,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("settings_vault_storage_box")
                                        )
                                        KuroStatMetricTile(
                                            label = "Espacio ocupado",
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.vaultBytes),
                                            accent = kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (hasVaultData) {
                                            "Protegida con cifrado AES-256. Para inspeccionar su contenido, borrar elementos o eliminar la bóveda completa deberás ingresar tu código de acceso obligatoriamente."
                                        } else {
                                            "No hay archivos cifrados ni una bóveda configurada en este dispositivo."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    if (hasVaultData) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    storageVaultPwInput = ""
                                                    storageVaultPwError = null
                                                    showStorageVaultAuthDialog = true
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 44.dp)
                                                    .testTag("settings_vault_storage_inspect_row")
                                            ) {
                                                Icon(
                                                    if (vaultUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                                    null,
                                                    tint = kuro.accentSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Inspeccionar con código", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                            }
                                            Button(
                                                onClick = {
                                                    wipeVaultPinInput = ""
                                                    wipeVaultPinError = null
                                                    showWipeVaultPinDialog = true
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 44.dp)
                                                    .testTag("settings_vault_wipe_button")
                                            ) {
                                                Icon(Icons.Default.DeleteForever, null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Eliminar bóveda", maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                val allDownloads = storageStats.allDownloadedItems
                                val filteredDownloads = remember(allDownloads, selectedDownloadFilter) {
                                    if (selectedDownloadFilter == null) allDownloads
                                    else allDownloads.filter { it.category == selectedDownloadFilter }
                                }
                                SettingsSectionCard(
                                    title = "Todo lo descargado (${filteredDownloads.size})",
                                    icon = Icons.Default.Archive
                                ) {
                                    if (allDownloads.isEmpty()) {
                                        Text(
                                            text = "No hay elementos internos descargados actualmente (mangas, vídeos, música ni modelos offline).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            FilterChip(
                                                selected = selectedDownloadFilter == null,
                                                onClick = { selectedDownloadFilter = null },
                                                label = { Text("Todos (${allDownloads.size})", maxLines = 1, softWrap = false) }
                                            )
                                            DownloadedStorageCategory.entries.forEach { cat ->
                                                val count = allDownloads.count { it.category == cat }
                                                if (count > 0) {
                                                    FilterChip(
                                                        selected = selectedDownloadFilter == cat,
                                                        onClick = {
                                                            selectedDownloadFilter = if (selectedDownloadFilter == cat) null else cat
                                                        },
                                                        label = { Text("${cat.labelEs} ($count)", maxLines = 1, softWrap = false) }
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 360.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            filteredDownloads.forEach { entry ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(kuro.bgElevated)
                                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                        Text(
                                                            text = entry.title,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.Medium,
                                                            color = kuro.textPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${entry.category.labelEs} · ${entry.subtitle}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = MangaStorageOptimizer.formatBytesReadable(entry.size),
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

                            item {
                                val optimizableMangas = remember(mangas) {
                                    mangas.filter { it.format.isMangaFormat && it.format != SupportedFormat.PDF }
                                        .sortedByDescending { it.fileSize }
                                }
                                val currentPreset = MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)

                                SettingsSectionCard(title = "Compresor de mangas sin pérdida visual", icon = Icons.Default.Compress) {
                                    SettingToggleRow(
                                        label = "Optimizar automáticamente nuevos mangas y descargas",
                                        checked = settings.autoOptimizeMangaStorage
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(autoOptimizeMangaStorage = enabled) }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("Nivel de compresión (resolución 100% original):", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        MangaCompressionPreset.entries.forEach { preset ->
                                            FilterChip(
                                                selected = currentPreset == preset,
                                                onClick = {
                                                    onUpdateSettings { it.copy(mangaOptimizationPreset = preset.id) }
                                                },
                                                label = { Text(preset.shortLabelEs, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentPreset.descriptionEs,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted
                                    )

                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Mangas (${selectedOptimizeIds.size} / ${optimizableMangas.size})",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = kuro.accent
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(
                                                onClick = {
                                                    selectedOptimizeIds.clear()
                                                    selectedOptimizeIds.addAll(
                                                        optimizableMangas.filter { it.fileSize >= 150L * 1024L * 1024L }.map { it.id }
                                                    )
                                                }
                                            ) {
                                                Text(">150 MB", color = kuro.accent)
                                            }
                                            TextButton(
                                                onClick = {
                                                    selectedOptimizeIds.clear()
                                                    selectedOptimizeIds.addAll(optimizableMangas.map { it.id })
                                                },
                                                modifier = Modifier.testTag("optimize_select_all_button")
                                            ) {
                                                Text("Todos", color = kuro.accent)
                                            }
                                            if (selectedOptimizeIds.isNotEmpty()) {
                                                TextButton(onClick = { selectedOptimizeIds.clear() }) {
                                                    Text("Ninguno", color = kuro.textSecondary)
                                                }
                                            }
                                        }
                                    }

                                    if (optimizableMangas.isEmpty()) {
                                        Text(
                                            text = "No tienes mangas de imágenes en tu biblioteca.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 220.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            optimizableMangas.forEach { m ->
                                                val checked = selectedOptimizeIds.contains(m.id)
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
                                                        .clickable(enabled = !isOptimizingStorage) {
                                                            if (checked) selectedOptimizeIds.remove(m.id) else selectedOptimizeIds.add(m.id)
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                ) {
                                                    Checkbox(
                                                        checked = checked,
                                                        enabled = !isOptimizingStorage,
                                                        onCheckedChange = {
                                                            if (checked) selectedOptimizeIds.remove(m.id) else selectedOptimizeIds.add(m.id)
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
                                                            text = "${m.format.ext.uppercase()} · $chLabel · ${MangaStorageOptimizer.formatBytesReadable(m.fileSize)}",
                                                            fontFamily = KuroMonoFont,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textMuted
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (isOptimizingStorage) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        if (storageOptimizeDetail.isNotBlank()) {
                                            Text(
                                                text = storageOptimizeDetail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.accent
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        val prog = storageOptimizeProgress
                                        if (prog != null && prog.second > 0) {
                                            LinearProgressIndicator(
                                                progress = { (prog.first.toFloat() / prog.second.toFloat()).coerceIn(0f, 1f) },
                                                color = kuro.accent,
                                                trackColor = kuro.bgElevated,
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp))
                                            )
                                        } else {
                                            LinearProgressIndicator(
                                                color = kuro.accent,
                                                trackColor = kuro.bgElevated,
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp))
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        enabled = selectedOptimizeIds.isNotEmpty() && !isOptimizingStorage,
                                        onClick = {
                                            onOptimizeMangasStorage(selectedOptimizeIds.toSet(), currentPreset)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_optimize_mangas_button")
                                    ) {
                                        Icon(Icons.Default.Compress, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (isOptimizingStorage) "Optimizando..." else "Optimizar seleccionados (${selectedOptimizeIds.size})"
                                        )
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = "Exportación independiente al dispositivo", icon = Icons.Default.FileDownload) {
                                    Text(
                                        text = "Selecciona uno, varios o todos tus mangas, libros y novelas para guardarlos fuera de la aplicación.",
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
                                                .heightIn(max = 220.dp)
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
                                        BackupExportFormat.KUROBACKUP -> "Respaldo integral Kuro: conserva título, autor, metadatos, capítulos, imágenes originales y textos completos."
                                        BackupExportFormat.ZIP -> "Carpetas por obra y capítulo (Obra/Capítulo 1/...) con imágenes originales y textos."
                                        BackupExportFormat.PDF -> "Documento portable de lectura universal en calidad original."
                                        BackupExportFormat.EPUB -> "Estándar para lectores externos: libros y cómics EPUB por capítulos."
                                    }
                                    Text(text = formatNote, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)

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
                                            .heightIn(min = 48.dp)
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
                                        subtitle = "Preferencias, marcadores y página actual.",
                                        buttonText = "Exportar",
                                        onClick = { onExportBackup(BackupScope.CONFIG_PROGRESS, BackupCustomOptions()) }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    BackupActionRow(
                                        title = "Biblioteca y organización (.JSON)",
                                        subtitle = "Fichas, series, colecciones, marcadores y ajustes.",
                                        buttonText = "Exportar",
                                        onClick = { onExportBackup(BackupScope.LIBRARY_ORG, BackupCustomOptions()) }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    BackupActionRow(
                                        title = "Copia completa con archivos (.ZIP)",
                                        subtitle = "Empaqueta copias internas físicas y manifiesto completo.",
                                        buttonText = "Exportar ZIP",
                                        onClick = onExportFullZip
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { showCustomBackupModal = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text("Configurar respaldo personalizado...", color = kuro.textPrimary)
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = "Importar y recuperar respaldo", icon = Icons.Default.Restore) {
                                    Text(
                                        text = "Selecciona un archivo .kurobackup, .zip o .json para inspeccionarlo, detectar duplicados y restaurar.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = onInspectRestore,
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import_backup_button")
                                    ) {
                                        Text("Importar respaldo (.kurobackup / .zip / .json)")
                                    }
                                }
                            }
                        }

                        SettingsCategory.SISTEMA -> {
                            item {
                                SettingsSectionCard(title = "Kuro Library", icon = Icons.Default.MenuBook) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(48.dp)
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
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_replay_intro_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(s.replayIntroBtn, color = kuro.textPrimary)
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = "Diagnóstico interno y rendimiento", icon = Icons.Default.Memory) {
                                    val profile = remember(activeCategory, systemDiagnostics.size) {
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
                                        text = "Perfil adaptativo en tiempo real según memoria y espacio libre (registro sanitizado sin enlaces ni cookies).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "RAM disp. / total",
                                            value = "${profile.availableRamMb}/${profile.totalRamMb} MB",
                                            accent = if (profile.isLowRamDevice) kuro.warning else kuro.infoAccent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = "Hilos novela / manga",
                                            value = "${profile.novelExtractConcurrency}x · ${profile.mangaImageConcurrency}x",
                                            accent = kuro.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = "Lote · Tareas activas",
                                            value = "${profile.translationBatchChars} · $activeBackgroundTasksCount",
                                            accent = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = "Eventos guardados",
                                            value = "${systemDiagnostics.size}",
                                            accent = if (errorCounts.isNotEmpty()) kuro.warning else kuro.success,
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

                    item { Spacer(Modifier.height(20.dp)) }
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
                                        text = MangaStorageOptimizer.formatBytesReadable(item.originalSizeBytes),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                    IconButton(
                                        onClick = {
                                            deleteVaultItemsPinInput = ""
                                            deleteVaultItemsPinError = null
                                            pendingDeleteVaultIds = setOf(item.id)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Eliminar del baúl",
                                            tint = kuro.danger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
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

    if (pendingDeleteVaultIds != null) {
        val idsToDelete = pendingDeleteVaultIds!!
        AlertDialog(
            onDismissRequest = {
                pendingDeleteVaultIds = null
                deleteVaultItemsPinInput = ""
                deleteVaultItemsPinError = null
            },
            containerColor = kuro.bgCard,
            title = { Text("Confirmar eliminación con código", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Ingresa el código de la Bóveda Privada para eliminar permanentemente ${idsToDelete.size} elemento(s) cifrado(s).",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    if (vaultConfigured) {
                        OutlinedTextField(
                            value = deleteVaultItemsPinInput,
                            onValueChange = {
                                deleteVaultItemsPinInput = it
                                deleteVaultItemsPinError = null
                            },
                            label = { Text("Código / Contraseña maestra") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                        deleteVaultItemsPinError?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            if (vaultConfigured) {
                                val chars = deleteVaultItemsPinInput.toCharArray()
                                val ok = onVerifyVaultPassword(chars)
                                chars.fill('\u0000')
                                if (ok) {
                                    deleteVaultItemsPinInput = ""
                                    deleteVaultItemsPinError = null
                                    pendingDeleteVaultIds = null
                                    onDeleteVaultItems(idsToDelete)
                                } else {
                                    deleteVaultItemsPinError = "Código incorrecto"
                                }
                            } else {
                                pendingDeleteVaultIds = null
                                onDeleteVaultItems(idsToDelete)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingDeleteVaultIds = null
                        deleteVaultItemsPinInput = ""
                        deleteVaultItemsPinError = null
                    }
                ) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    if (showWipeVaultPinDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!wipeVaultBusy) {
                    showWipeVaultPinDialog = false
                    wipeVaultPinInput = ""
                    wipeVaultPinError = null
                }
            },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar toda la Bóveda Privada?", color = kuro.danger) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se destruirán permanentemente todos los ${storageStats.vaultCount} archivo(s) cifrado(s) (${MangaStorageOptimizer.formatBytesReadable(storageStats.vaultBytes)}) y su clave maestra.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    if (vaultConfigured) {
                        OutlinedTextField(
                            value = wipeVaultPinInput,
                            onValueChange = {
                                wipeVaultPinInput = it
                                wipeVaultPinError = null
                            },
                            label = { Text("Código / Contraseña maestra obligatoria") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wipe_vault_pin_input")
                        )
                        wipeVaultPinError?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !wipeVaultBusy && (!vaultConfigured || wipeVaultPinInput.isNotEmpty()),
                    onClick = {
                        scope.launch {
                            wipeVaultBusy = true
                            val chars = wipeVaultPinInput.toCharArray()
                            val ok = onWipeVault(chars)
                            chars.fill('\u0000')
                            wipeVaultBusy = false
                            if (ok) {
                                wipeVaultPinInput = ""
                                wipeVaultPinError = null
                                showWipeVaultPinDialog = false
                                showStorageVaultDetailsDialog = false
                            } else {
                                wipeVaultPinError = "Código incorrecto"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                    modifier = Modifier.testTag("confirm_wipe_vault_btn")
                ) { Text(if (wipeVaultBusy) "Eliminando..." else "Eliminar bóveda") }
            },
            dismissButton = {
                TextButton(
                    enabled = !wipeVaultBusy,
                    onClick = {
                        showWipeVaultPinDialog = false
                        wipeVaultPinInput = ""
                        wipeVaultPinError = null
                    }
                ) { Text("Cancelar", color = kuro.textSecondary) }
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
private fun SettingsHubRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.accentSubtle)
        ) {
            Icon(icon, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = kuro.textMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    val kuro = LocalKuroColors.current
    KuroSurfaceCard(
        cornerRadius = 18.dp,
        contentPadding = 16.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDocumentTranslatorCard(
    settings: AppSettings,
    credentialStore: SecureTranslationCredentialStore,
    onSaveTranslationProvider: (TranslationProviderProfile, String?) -> Unit,
    onDeleteTranslationProvider: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coordinator = remember(context) { BookTranslationCoordinatorRegistry.getOrCreate(context.applicationContext) }
    val mlKitStatuses by MlKitLocalTranslationManager.modelStatuses.collectAsState()
    val isRefreshingMlKit by MlKitLocalTranslationManager.isRefreshing.collectAsState()
    val localProseStates by LocalProseTranslationManager.downloadStates.collectAsState()
    val activeLocalProseModelId by LocalProseTranslationManager.activeModelId.collectAsState()
    val localProseAutoFallback by LocalProseTranslationManager.autoFallbackEnabled.collectAsState()
    val localProsePreferGpu by LocalProseTranslationManager.preferGpuBackend.collectAsState()
    val activeLocalProseSpec = remember(activeLocalProseModelId, localProseStates) {
        if (activeLocalProseModelId.isBlank()) null
        else if (localProseStates[activeLocalProseModelId]?.status == LocalProseDownloadStatus.READY) {
            LocalProseModelCatalog.findById(activeLocalProseModelId)
        } else null
    }
    val readyProseCount = remember(localProseStates) {
        localProseStates.values.count { it.status == LocalProseDownloadStatus.READY }
    }
    val selectedWebProvider = DocumentTranslationProvider.fromId(settings.translatorProviderId)
    val mangaProvider = remember(settings.translationProviders, settings.readerSettings.mangaTranslationProviderId) {
        settings.resolveMangaProvider()
    }
    val bookProvider = remember(settings.translationProviders, settings.bookTranslationProviderId) {
        settings.resolveBookProvider()
    }
    var showProviderManager by remember { mutableStateOf(false) }
    var showApiHelp by remember { mutableStateOf(false) }
    var showOfflineModels by remember { mutableStateOf(false) }
    var cacheStats by remember { mutableStateOf<BookCacheStats?>(null) }
    var mangaModelOverrideDraft by remember(settings.readerSettings.mangaTranslationModelOverride) {
        mutableStateOf(settings.readerSettings.mangaTranslationModelOverride)
    }
    var bookModelOverrideDraft by remember(settings.bookTranslationModelOverride) {
        mutableStateOf(settings.bookTranslationModelOverride)
    }
    val preferredGemini = remember(settings.translationProviders, showProviderManager) {
        SecureTranslationCredentialStore.resolvePreferredGeminiProvider(settings.translationProviders) {
            credentialStore.hasApiKey(it)
        }
    }
    val geminiHasKey = remember(preferredGemini.id, showProviderManager) {
        credentialStore.hasApiKey(preferredGemini.id)
    }

    LaunchedEffect(showOfflineModels) {
        if (showOfflineModels) {
            MlKitLocalTranslationManager.refreshDownloadedModels()
            LocalProseTranslationManager.refreshInstalledStates(context.applicationContext)
        }
    }
    LaunchedEffect(Unit) {
        cacheStats = withContext(Dispatchers.IO) { coordinator.cache.getStats() }
    }

    SettingsSectionCard(title = "Traductor de libros, manga y documentos", icon = Icons.Default.Translate) {
        // Simple Mode vs Advanced Mode selector
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Modo avanzado (APIs externas)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Text(
                    text = if (settings.translatorUiAdvancedMode) {
                        "Configura OpenAI, Gemini, DeepSeek u otros endpoints."
                    } else {
                        "Modo simple activo: traductor gratuito listo sin claves."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            }
            Switch(
                checked = settings.translatorUiAdvancedMode,
                onCheckedChange = { adv ->
                    onUpdateSettings {
                        it.copy(
                            translatorUiAdvancedMode = adv,
                            readerSettings = it.readerSettings.copy(mangaTranslationAdvancedUi = adv)
                        )
                    }
                },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent),
                modifier = Modifier.testTag("settings_translator_advanced_switch")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Simple mode card: ready out-of-the-box with zero technical steps
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.bgElevated)
                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                Text(
                    text = "Servicio gratuito integrado disponible desde el inicio",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF10B981)
                )
            }
            Text(
                text = "Manga y libros funcionan sin crear cuentas ni introducir API Keys. Límites reales: requiere conexión, procesa bloques acotados y puede aplicar pausas automáticas breves si hay muchas solicitudes seguidas (HTTP 429).",
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            if (!settings.translatorUiAdvancedMode) {
                Text(
                    text = "Motor actual · Manga: ${mangaProvider.name} · Libros: ${bookProvider.name}",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent
                )
                if (mangaProvider.id != FREE_BUILTIN_PROVIDER_ID || bookProvider.id != FREE_BUILTIN_PROVIDER_ID) {
                    TextButton(
                        onClick = {
                            onUpdateSettings {
                                it.copy(
                                    bookTranslationProviderId = FREE_BUILTIN_PROVIDER_ID,
                                    readerSettings = it.readerSettings.copy(
                                        mangaTranslationProviderId = FREE_BUILTIN_PROVIDER_ID,
                                        mangaTranslationProvider = "free_builtin"
                                    )
                                )
                            }
                            onShowMessage("Restaurado el traductor gratuito integrado para Manga y Libros")
                        }
                    ) {
                        Text("Volver al servicio gratuito predeterminado", color = kuro.accent)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "Motor rápido para libros y novelas",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = bookProvider.id == FREE_BUILTIN_PROVIDER_ID,
                    onClick = {
                        onUpdateSettings { it.copy(bookTranslationProviderId = FREE_BUILTIN_PROVIDER_ID) }
                        onShowMessage("Motor de libros: Gratuito integrado")
                    },
                    label = { Text("Gratuito", maxLines = 1, softWrap = false) }
                )
                FilterChip(
                    selected = bookProvider.format == TranslationApiFormat.MLKIT_OFFLINE,
                    onClick = {
                        onUpdateSettings { it.copy(bookTranslationProviderId = MLKIT_OFFLINE_PROVIDER_ID) }
                        showOfflineModels = true
                        val activeLabel = activeLocalProseSpec?.shortName ?: "ML Kit nativo"
                        onShowMessage("Motor de libros: Local ($activeLabel)")
                    },
                    leadingIcon = {
                        Icon(Icons.Default.PhoneAndroid, null, modifier = Modifier.size(15.dp))
                    },
                    label = { Text("Local", maxLines = 1, softWrap = false) }
                )
                FilterChip(
                    selected = bookProvider.format == TranslationApiFormat.GEMINI_API,
                    onClick = {
                        onUpdateSettings { it.copy(bookTranslationProviderId = preferredGemini.id) }
                        if (!geminiHasKey) {
                            showProviderManager = true
                        }
                        onShowMessage("Motor de libros: ${preferredGemini.name}")
                    },
                    leadingIcon = {
                        Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(15.dp))
                    },
                    label = { Text("Gemini", maxLines = 1, softWrap = false) }
                )
            }
            Text(
                text = when (bookProvider.format) {
                    TranslationApiFormat.GEMINI_API ->
                        if (geminiHasKey) "Gemini ofrece la mayor calidad literaria y coherencia usando bloques y contexto."
                        else "Gemini ofrece la mayor calidad literaria, pero requiere configurar tu clave API en Proveedores."
                    TranslationApiFormat.MLKIT_OFFLINE ->
                        if (activeLocalProseSpec != null) {
                            "Modelo local activo: ${activeLocalProseSpec.displayName} (sin internet ni API, con respaldo automático ${if (localProseAutoFallback) "activo" else "desactivado"})."
                        } else {
                            "Traducción sin internet en el dispositivo. Usa ML Kit (instantáneo) o descarga abajo un modelo abierto de prosa para mejorar la calidad."
                        }
                    TranslationApiFormat.FREE_BUILTIN ->
                        "Opción sencilla sin claves ni cuentas (requiere internet)."
                    else -> "Proveedor personalizado activo: ${bookProvider.name}."
                },
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            if (bookProvider.format == TranslationApiFormat.GEMINI_API && !geminiHasKey) {
                OutlinedButton(
                    onClick = { showProviderManager = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Key, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Configurar clave API de Gemini", color = kuro.accent)
                }
            }
        }

        if (settings.translatorUiAdvancedMode) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Motores activos y modelos", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        Text(
                            text = "Manga: ${mangaProvider.name}\nLibros: ${bookProvider.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    TextButton(onClick = { showApiHelp = !showApiHelp }) {
                        Icon(Icons.Default.HelpOutline, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("¿Qué es una API?", color = kuro.accent)
                    }
                }

                if (showApiHelp) {
                    Text(
                        text = "Una API conecta Kuro con un proveedor externo (OpenAI, Gemini o cualquier endpoint compatible) mediante tu propia clave cifrada en Android Keystore. Escribe manualmente el identificador exacto del modelo si tu proveedor requiere uno.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                }

                if (!mangaProvider.isBuiltIn || mangaProvider.requiresManualModelId) {
                    OutlinedTextField(
                        value = mangaModelOverrideDraft,
                        onValueChange = {
                            mangaModelOverrideDraft = it
                            onUpdateSettings { s ->
                                s.copy(readerSettings = s.readerSettings.copy(mangaTranslationModelOverride = it.trim()))
                            }
                        },
                        label = { Text("Modelo manual para Manga (opcional)") },
                        placeholder = { Text(mangaProvider.modelId.ifBlank { "Ej: gpt-4o-mini o gemini-2.5-flash" }) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_manga_manual_model_input")
                    )
                }

                if (!bookProvider.isBuiltIn || bookProvider.requiresManualModelId) {
                    OutlinedTextField(
                        value = bookModelOverrideDraft,
                        onValueChange = {
                            bookModelOverrideDraft = it
                            onUpdateSettings { s ->
                                s.copy(bookTranslationModelOverride = it.trim())
                            }
                        },
                        label = { Text("Modelo manual para Libros (opcional)") },
                        placeholder = { Text(bookProvider.modelId.ifBlank { "Ej: gpt-4o-mini o deepseek-chat" }) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_book_manual_model_input")
                    )
                }

                Button(
                    onClick = { showProviderManager = true },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_manage_providers_button")
                ) {
                    Icon(Icons.Default.Tune, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Gestionar proveedores y APIs externas", maxLines = 1, softWrap = false)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            val downloadedCount = mlKitStatuses.values.count { it.isDownloaded }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showOfflineModels = !showOfflineModels }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhoneAndroid, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = "Traducción sin conexión (prosa y ML Kit)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = if (readyProseCount > 0 || downloadedCount > 0) {
                                "$readyProseCount modelo(s) de prosa · $downloadedCount idioma(s) ML Kit"
                            } else {
                                "Descarga modelos de prosa abiertos o idiomas ML Kit (sin API)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }
                Icon(
                    if (showOfflineModels) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (showOfflineModels) "Ocultar modelos" else "Mostrar modelos",
                    tint = kuro.textSecondary
                )
            }
            AnimatedVisibility(visible = showOfflineModels) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LocalProseModelsSection(
                        downloadStates = localProseStates,
                        activeModelId = activeLocalProseModelId,
                        autoFallbackEnabled = localProseAutoFallback,
                        preferGpuBackend = localProsePreferGpu,
                        onSelectModel = { id ->
                            if (LocalProseTranslationManager.setActiveModelId(id)) {
                                val label = LocalProseModelCatalog.findById(id)?.shortName ?: "ML Kit nativo"
                                onShowMessage("Motor local activo: $label")
                            }
                        },
                        onDownloadModel = { id ->
                            LocalProseTranslationManager.startDownload(
                                context = context.applicationContext,
                                modelId = id,
                                onError = { msg -> onShowMessage(msg) }
                            )
                        },
                        onCancelDownload = { id -> LocalProseTranslationManager.cancelDownload(id) },
                        onDeleteModel = { id ->
                            scope.launch {
                                LocalProseTranslationManager.deleteModel(context.applicationContext, id).fold(
                                    onSuccess = { freed ->
                                        onShowMessage("Modelo eliminado (${LocalProseModelCatalog.formatSizeEs(freed)} liberados)")
                                    },
                                    onFailure = { err ->
                                        onShowMessage(err.message ?: "Error eliminando modelo de prosa")
                                    }
                                )
                            }
                        },
                        onToggleAutoFallback = { LocalProseTranslationManager.setAutoFallbackEnabled(it) },
                        onTogglePreferGpu = { LocalProseTranslationManager.setPreferGpuBackend(it) }
                    )
                    OfflineLanguageModelsSection(
                        modelStatuses = mlKitStatuses,
                        isRefreshing = isRefreshingMlKit,
                        onRefresh = { scope.launch { MlKitLocalTranslationManager.refreshDownloadedModels() } },
                        onDownload = { code ->
                            scope.launch {
                                MlKitLocalTranslationManager.downloadLanguageModel(code).onFailure { err ->
                                    onShowMessage(err.message ?: "Error descargando modelo de idioma")
                                }
                            }
                        },
                        onDelete = { code ->
                            scope.launch {
                                MlKitLocalTranslationManager.deleteLanguageModel(code).onFailure { err ->
                                    onShowMessage(err.message ?: "Error eliminando modelo de idioma")
                                }
                            }
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Caché de traducciones de libros",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary
                )
                val stats = cacheStats
                Text(
                    text = if (stats == null) {
                        "Calculando uso en disco..."
                    } else {
                        val base = "${stats.entryCount} bloques · ${BookTranslationCoordinator.formatBytesEs(stats.totalBytes)}"
                        if (stats.resumableJobCount > 0) "$base · ${stats.resumableJobCount} pendiente(s)" else base
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { coordinator.cache.clearSegmentCache() }
                        cacheStats = withContext(Dispatchers.IO) { coordinator.cache.getStats() }
                        onShowMessage("Caché de traducciones de libros limpiada")
                    }
                },
                enabled = (cacheStats?.entryCount ?: 0) > 0,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.CleaningServices, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Limpiar", color = kuro.textPrimary, style = MaterialTheme.typography.labelSmall)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text("Traductor de documentos web", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DocumentTranslationProvider.entries.forEach { provider ->
                FilterChip(
                    selected = selectedWebProvider == provider,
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
            text = selectedWebProvider.descriptionEs,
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
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                webTranslationTargetLang = lang.code,
                                bookTranslationTargetLang = lang.code,
                                readerSettings = it.readerSettings.copy(mangaTranslationTargetLang = lang.code)
                            )
                        }
                    },
                    label = { Text(lang.labelEs, maxLines = 1, softWrap = false) }
                )
            }
        }
    }

    if (showProviderManager) {
        TranslationProviderManagerSheet(
            providers = settings.translationProviders,
            mangaProviderId = settings.readerSettings.mangaTranslationProviderId,
            bookProviderId = settings.bookTranslationProviderId,
            moduleScope = ProviderModuleTarget.BOTH,
            credentialStore = credentialStore,
            onSelectMangaProvider = { id ->
                onUpdateSettings { s ->
                    s.copy(
                        readerSettings = s.readerSettings.copy(
                            mangaTranslationProviderId = id,
                            mangaTranslationProvider = id
                        )
                    )
                }
            },
            onSelectBookProvider = { id ->
                onUpdateSettings { s ->
                    s.copy(bookTranslationProviderId = id)
                }
            },
            onSaveProvider = onSaveTranslationProvider,
            onDeleteProvider = onDeleteTranslationProvider,
            onDismiss = { showProviderManager = false }
        )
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
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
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
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 42.dp)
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = kuro.textPrimary,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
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
