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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.material.icons.filled.Movie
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
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tune
import com.example.data.account.AccountSyncPreferences
import com.example.data.account.AccountTransparencySummary
import com.example.ui.components.KuroAccountManagerContent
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
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.data.parser.FileParserService
import com.example.data.reader.BookCacheStats
import com.example.data.reader.BookTranslationCoordinator
import com.example.data.reader.BookTranslationCoordinatorRegistry
import com.example.data.reader.LocalProseDownloadStatus
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseTranslationManager
import com.example.data.reader.MlKitLocalTranslationManager
import com.example.data.web.BraveShieldsEngine
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.resolveBookProvider
import com.example.data.reader.resolveMangaProvider
import com.example.data.repository.DownloadedStorageCategory
import com.example.data.repository.StorageUsageStats
import com.example.data.video.VideoCompressionPreset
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
import com.example.ui.components.LiquidGlassSupport
import com.example.ui.components.LiquidGlassTier
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.liquidGlassSurface
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedDesc
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.localizedName
import com.example.ui.theme.localizedShortLabel
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.t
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
    val shortLabelEs: String,
    val shortLabelEn: String,
    val titleEs: String,
    val titleEn: String,
    val subtitleEs: String,
    val subtitleEn: String,
    val keywords: String,
    val group: Int,
    val icon: ImageVector
) {
    CUENTA(
        shortLabelEs = "Cuenta",
        shortLabelEn = "Account",
        titleEs = "Cuenta por correo y progreso",
        titleEn = "Email account & progress sync",
        subtitleEs = "Inicia sesión opcionalmente y elige qué guardar",
        subtitleEn = "Optional sign-in & transparent sync controls",
        keywords = "cuenta sesion correo email login signin progreso guardar sincronizar drive kuroacct",
        group = 0,
        icon = Icons.Default.AccountCircle
    ),
    APARIENCIA(
        shortLabelEs = "Apariencia",
        shortLabelEn = "Appearance",
        titleEs = "Apariencia e idioma",
        titleEn = "Appearance & language",
        subtitleEs = "Tema oscuro o claro, colores y lengua de la app",
        subtitleEn = "Dark/light theme, accent colors & app language",
        keywords = "tema oscuro claro amoled color paleta acento idioma español english language theme",
        group = 0,
        icon = Icons.Default.Palette
    ),
    LECTURA(
        shortLabelEs = "Lectura",
        shortLabelEn = "Reading",
        titleEs = "Lectura y voz",
        titleEn = "Reading & audiobooks",
        subtitleEs = "Cómo pasar páginas, tamaño de letra y audio",
        subtitleEn = "Page navigation, typography & TTS voice",
        keywords = "lector pagina direccion escala fuente epub novela pdf tts voz audiolibro reader font",
        group = 0,
        icon = Icons.Default.MenuBook
    ),
    BIBLIOTECA(
        shortLabelEs = "Biblioteca",
        shortLabelEn = "Library",
        titleEs = "Biblioteca y series",
        titleEn = "Library & series",
        subtitleEs = "Cómo guardar archivos y ordenar tus colecciones",
        subtitleEn = "Import behavior, shelves & collections",
        keywords = "importar libros mangas series colecciones docx epub estanteria historial library",
        group = 0,
        icon = Icons.AutoMirrored.Filled.LibraryBooks
    ),
    NAVEGADOR(
        shortLabelEs = "Navegador",
        shortLabelEn = "Browser",
        titleEs = "Navegador web",
        titleEn = "Web browser",
        subtitleEs = "Buscador, página inicial y cookies",
        subtitleEn = "Search engine, homepage & web cookies",
        keywords = "web navegador buscador google inicio sesion cookies pagina captura browser",
        group = 1,
        icon = Icons.Default.Public
    ),
    DESCARGAS(
        shortLabelEs = "Descargas",
        shortLabelEn = "Downloads",
        titleEs = "Descargas",
        titleEn = "Downloads",
        subtitleEs = "Cola en segundo plano y ahorro de espacio",
        subtitleEn = "Background queue & smart compression",
        keywords = "descargas cola video manga compresion ahorrar espacio optimizar downloads",
        group = 1,
        icon = Icons.Default.CloudDownload
    ),
    TRADUCCION(
        shortLabelEs = "Traducción",
        shortLabelEn = "Translation",
        titleEs = "Traducción",
        titleEn = "Translation",
        subtitleEs = "Idioma y motor para traducir libros y mangas",
        subtitleEn = "Target language & engines for books & manga",
        keywords = "traducir traduccion idioma motor offline api libros manga documentos translate",
        group = 2,
        icon = Icons.Default.Translate
    ),
    INTELIGENCIA_ARTIFICIAL(
        shortLabelEs = "IA",
        shortLabelEn = "AI",
        titleEs = "Mejora con IA",
        titleEn = "AI Enhancement",
        subtitleEs = "Modelos para mejorar calidad de imágenes",
        subtitleEn = "RAM budget & local ONNX upscaling models",
        keywords = "ia inteligencia artificial onnx ram memoria modelo hd super resolucion ai",
        group = 2,
        icon = Icons.Default.AutoAwesome
    ),
    PRIVACIDAD(
        shortLabelEs = "Privacidad",
        shortLabelEn = "Privacy",
        titleEs = "Privacidad y seguridad",
        titleEn = "Privacy & security",
        subtitleEs = "Bloquear anuncios y proteger tu bóveda con clave",
        subtitleEn = "Ad blocking & AES-256 vault password",
        keywords = "privacidad anuncios adguard dns ventanas emergentes boveda clave pin contraseña vault",
        group = 3,
        icon = Icons.Default.Shield
    ),
    ALMACENAMIENTO(
        shortLabelEs = "Almacenamiento",
        shortLabelEn = "Storage",
        titleEs = "Espacio y copias",
        titleEn = "Storage & backups",
        subtitleEs = "Ver cuánto ocupa todo, limpiar y respaldar",
        subtitleEn = "Disk usage, cleanup, exports & backups",
        keywords = "espacio almacenamiento limpiar basura copia seguridad respaldo backup zip json exportar restaurar storage",
        group = 3,
        icon = Icons.Default.Storage
    ),
    SISTEMA(
        shortLabelEs = "Sistema",
        shortLabelEn = "System",
        titleEs = "Acerca de y sistema",
        titleEn = "About & system",
        subtitleEs = "Versión, diagnóstico, tutorial y restablecer",
        subtitleEn = "App version, diagnostics, onboarding & reset",
        keywords = "sistema version diagnostico logs errores tutorial inicio restablecer borrar todo about",
        group = 3,
        icon = Icons.Default.Memory
    );

    fun localizedTitle(isEnglish: Boolean): String = if (isEnglish) titleEn else titleEs
    fun localizedSubtitle(isEnglish: Boolean): String = if (isEnglish) subtitleEn else subtitleEs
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
    videos: List<VideoItem> = emptyList(),
    isOptimizingVideoStorage: Boolean = false,
    videoOptimizeProgress: Pair<Int, Int>? = null,
    videoOptimizeDetail: String = "",
    isCleaningResidualStorage: Boolean = false,
    onOptimizeMangasStorage: (Set<String>, MangaCompressionPreset) -> Unit = { _, _ -> },
    onOptimizeVideosStorage: (Set<String>, VideoCompressionPreset) -> Unit = { _, _ -> },
    onCleanResidualStorage: () -> Unit = {},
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
    val selectedVideoOptimizeIds = remember { mutableStateListOf<String>() }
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

    Column(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = activeCategory,
            transitionSpec = {
                val forward = targetState != null
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { if (forward) (it * 0.22f).toInt() else -(it * 0.18f).toInt() } +
                    fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.95f, animationSpec = tween(300, easing = FastOutSlowInEasing))) togetherWith
                    (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { if (forward) -(it * 0.14f).toInt() else (it * 0.18f).toInt() } +
                        fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                        scaleOut(targetScale = 1.02f, animationSpec = tween(220, easing = FastOutSlowInEasing)))
            },
            label = "settings_category_anim",
            modifier = Modifier.fillMaxSize()
        ) { category ->
            if (category == null) {
                val query = settingsSearchQuery.trim().lowercase(Locale.ROOT)
                val filteredCategories = if (query.isBlank()) {
                    categories
                } else {
                    categories.filter { cat ->
                        cat.localizedTitle(s.isEnglish).lowercase(Locale.ROOT).contains(query) ||
                            cat.titleEs.lowercase(Locale.ROOT).contains(query) ||
                            cat.titleEn.lowercase(Locale.ROOT).contains(query) ||
                            cat.localizedSubtitle(s.isEnglish).lowercase(Locale.ROOT).contains(query) ||
                            cat.keywords.contains(query)
                    }
                }
                val groupTitles = if (s.isEnglish) {
                    listOf(
                        "Account & customization",
                        "Web & downloads",
                        "Smart tools",
                        "Security & system"
                    )
                } else {
                    listOf(
                        "Cuenta y personalización",
                        "Web y descargas",
                        "Funciones inteligentes",
                        "Seguridad y sistema"
                    )
                }
                val quickThemeNext = when (settings.theme) {
                    AppThemeMode.AMOLED -> AppThemeMode.DARK
                    AppThemeMode.DARK -> AppThemeMode.LIGHT
                    AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
                    AppThemeMode.SYSTEM -> AppThemeMode.AMOLED
                }
                Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                    ) {
                        item {
                            Surface(
                                color = kuro.bgSurface,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.8.dp, kuro.accent.copy(alpha = 0.24f), RoundedCornerShape(20.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(kuro.accent.copy(alpha = 0.12f), Color.Transparent)
                                            )
                                        )
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(34.dp)
                                            .clip(CircleShape)
                                            .background(Brush.verticalGradient(listOf(kuro.accent, kuro.accentSecondary)))
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = if (s.isEnglish) "Settings" else "Ajustes",
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = if (s.isEnglish) {
                                                "EVERYTHING ORGANIZED IN ONE PLACE"
                                            } else {
                                                "TODO ORGANIZADO EN UN SOLO LUGAR"
                                            },
                                            fontFamily = KuroMonoFont,
                                            fontSize = 10.sp,
                                            letterSpacing = 0.6.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.accent.copy(alpha = 0.85f)
                                        )
                                    }
                                }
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
                                    Icon(Icons.Default.Search, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                },
                                trailingIcon = {
                                    if (settingsSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { settingsSearchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = s.clearLabel, tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (query.isBlank()) {
                            item {
                                val cardAccent = if (accountState.isSignedIn) kuro.success else kuro.accent
                                Surface(
                                    color = kuro.bgSurface,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            0.85.dp,
                                            cardAccent.copy(alpha = 0.42f),
                                            RoundedCornerShape(20.dp)
                                        )
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { activeCategoryIndex = categories.indexOf(SettingsCategory.CUENTA) }
                                        .testTag("settings_account_card")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .background(
                                                Brush.horizontalGradient(
                                                    colors = listOf(cardAccent.copy(alpha = 0.14f), Color.Transparent)
                                                )
                                            )
                                            .padding(16.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(cardAccent.copy(alpha = 0.16f))
                                                .border(0.75.dp, cardAccent.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AccountCircle,
                                                contentDescription = null,
                                                tint = cardAccent,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = if (accountState.isSignedIn) {
                                                    accountState.activeDisplayName.ifBlank { accountState.activeEmail.orEmpty() }
                                                } else {
                                                    s.t("Iniciar sesión por correo (Opcional)", "Email Sign-In (Optional)")
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (accountState.isSignedIn) {
                                                    val folderTag = if (accountState.syncFolderLabel != null) {
                                                        " · ${accountState.syncFolderLabel}"
                                                    } else ""
                                                    "${accountState.activeEmail}$folderTag"
                                                } else {
                                                    s.t(
                                                        "Sin servidor de pago · Elige qué progreso, series y ajustes guardar",
                                                        "Zero paid servers · Choose exactly what progress & settings to save"
                                                    )
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (accountState.isSignedIn) kuro.bgElevated else kuro.accent)
                                                .then(
                                                    if (accountState.isSignedIn) Modifier.border(0.75.dp, kuro.border, RoundedCornerShape(12.dp))
                                                    else Modifier
                                                )
                                                .padding(horizontal = 13.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = if (accountState.isSignedIn) {
                                                    s.t("Gestionar", "Manage")
                                                } else {
                                                    s.t("Entrar", "Sign in")
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (accountState.isSignedIn) kuro.accent else Color.White,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (query.isBlank()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (s.isEnglish) "Quick controls" else "Lo más usado",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textSecondary,
                                        modifier = Modifier.padding(start = 2.dp)
                                    )
                                    KuroSurfaceCard(cornerRadius = 18.dp, contentPadding = 8.dp) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 54.dp)
                                                .clip(RoundedCornerShape(13.dp))
                                                .clickable {
                                                    onUpdateSettings {
                                                        it.copy(useCustomColors = false, theme = quickThemeNext)
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(kuro.accent.copy(alpha = 0.14f))
                                                    .border(0.7.dp, kuro.accent.copy(alpha = 0.30f), RoundedCornerShape(11.dp))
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
                                                    text = if (settings.useCustomColors) s.t("Personalizado", "Custom") else settings.theme.localizedLabel(s),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(kuro.accent.copy(alpha = 0.12f))
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = if (s.isEnglish) "Change" else "Cambiar",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = kuro.accent,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            thickness = 0.75.dp,
                                            color = kuro.borderSubtle.copy(alpha = 0.6f),
                                            modifier = Modifier.padding(start = 58.dp, end = 10.dp)
                                        )

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 54.dp)
                                                .clip(RoundedCornerShape(13.dp))
                                                .clickable {
                                                    val nextLang = when (settings.language.lowercase(Locale.ROOT)) {
                                                        "es" -> "en"
                                                        "en" -> "system"
                                                        else -> "es"
                                                    }
                                                    onUpdateSettings { it.copy(language = nextLang) }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(kuro.infoAccent.copy(alpha = 0.14f))
                                                    .border(0.7.dp, kuro.infoAccent.copy(alpha = 0.30f), RoundedCornerShape(11.dp))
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
                                                color = kuro.accent,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }

                                        HorizontalDivider(
                                            thickness = 0.75.dp,
                                            color = kuro.borderSubtle,
                                            modifier = Modifier.padding(start = 42.dp, end = 10.dp)
                                        )

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.Shield, null, tint = kuro.success, modifier = Modifier.size(20.dp))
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
                                        text = s.t(
                                            "No encontramos ningún ajuste para \"$settingsSearchQuery\".",
                                            "No settings match \"$settingsSearchQuery\"."
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 20.dp)
                                    )
                                } else {
                                    KuroSurfaceCard(cornerRadius = 14.dp, contentPadding = 6.dp) {
                                        filteredCategories.forEachIndexed { rowIdx, cat ->
                                            val originalIdx = categories.indexOf(cat)
                                            SettingsHubRow(
                                                icon = cat.icon,
                                                title = cat.localizedTitle(s.isEnglish),
                                                subtitle = cat.localizedSubtitle(s.isEnglish),
                                                onClick = { activeCategoryIndex = originalIdx },
                                                testTag = "settings_subtab_$originalIdx"
                                            )
                                            if (rowIdx < filteredCategories.lastIndex) {
                                                HorizontalDivider(
                                                    thickness = 0.75.dp,
                                                    color = kuro.borderSubtle,
                                                    modifier = Modifier.padding(start = 42.dp, end = 10.dp)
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
                                            modifier = Modifier.padding(start = 2.dp)
                                        )
                                        KuroSurfaceCard(cornerRadius = 14.dp, contentPadding = 6.dp) {
                                            groupItems.forEachIndexed { rowIdx, cat ->
                                                val originalIdx = categories.indexOf(cat)
                                                SettingsHubRow(
                                                    icon = cat.icon,
                                                    title = cat.localizedTitle(s.isEnglish),
                                                    subtitle = cat.localizedSubtitle(s.isEnglish),
                                                    onClick = { activeCategoryIndex = originalIdx },
                                                    testTag = "settings_subtab_$originalIdx"
                                                )
                                                if (rowIdx < groupItems.lastIndex) {
                                                    HorizontalDivider(
                                                        thickness = 0.75.dp,
                                                        color = kuro.borderSubtle,
                                                        modifier = Modifier.padding(start = 42.dp, end = 10.dp)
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
                                        contentDescription = s.t("Volver a Ajustes", "Back to Settings"),
                                        tint = kuro.textPrimary
                                    )
                                }
                                Icon(category.icon, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = category.localizedTitle(s.isEnglish),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = category.localizedSubtitle(s.isEnglish),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                        SettingsCategory.CUENTA -> {
                            item {
                                KuroAccountManagerContent(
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
                                    onSaveVerificationEndpoint = onSaveAccountVerificationEndpoint
                                )
                            }
                        }

                        SettingsCategory.APARIENCIA -> {
                            item {
                                SettingsSectionCard(title = s.t("Tema visual base", "Base visual theme"), icon = Icons.Default.Palette) {
                                    Surface(
                                        color = kuro.bgElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            AppThemeMode.entries.forEachIndexed { idx, mode ->
                                                val sel = !settings.useCustomColors && settings.theme == mode
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (sel) kuro.accentSubtle else Color.Transparent)
                                                        .clickable {
                                                            onUpdateSettings { it.copy(theme = mode, useCustomColors = false) }
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 11.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(mode.localizedLabel(s), style = MaterialTheme.typography.titleSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                                                        Text(mode.localizedDesc(s), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                                    }
                                                    if (sel) {
                                                        Icon(Icons.Default.Check, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                if (idx < AppThemeMode.entries.lastIndex) {
                                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(s.t("Color de acento", "Accent color"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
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
                                SettingsSectionCard(title = s.t("Liquid Glass", "Liquid Glass"), icon = Icons.Default.Palette) {
                                    val glassTier = remember { LiquidGlassSupport.currentTier() }
                                    SettingToggleRow(
                                        label = s.t("Activar Liquid Glass (experimental)", "Enable Liquid Glass (experimental)"),
                                        checked = settings.liquidGlassEnabled
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(liquidGlassEnabled = enabled) }
                                    }
                                    val tierLabel = when (glassTier) {
                                        LiquidGlassTier.AGSL_REFRACTION -> s.t(
                                            "Motor óptico AGSL + blur + refracción (API 33+)",
                                            "AGSL optical engine + blur + refraction (API 33+)"
                                        )
                                        LiquidGlassTier.RENDER_EFFECT_BLUR -> s.t(
                                            "Motor RenderEffect blur + saturación (API 31–32)",
                                            "RenderEffect blur + saturation engine (API 31–32)"
                                        )
                                        LiquidGlassTier.OPTICAL_FALLBACK -> s.t(
                                            "Cristal esmerilado multicapa (API 26–30)",
                                            "Multi-layer frosted optical glass (API 26–30)"
                                        )
                                    }
                                    Text(
                                        text = if (settings.liquidGlassEnabled) {
                                            s.t("Estado: ACTIVADO · $tierLabel", "Status: ON · $tierLabel")
                                        } else {
                                            s.t("Estado: DESACTIVADO (solo se activa con este botón) · $tierLabel", "Status: OFF (controlled only by this switch) · $tierLabel")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (settings.liquidGlassEnabled) kuro.accent else kuro.textSecondary
                                    )
                                }
                            }

                            item {
                                SettingsSectionCard(title = s.t("Paletas personalizadas (8 colores)", "Custom palettes (8 colors)"), icon = Icons.Default.Palette) {
                                    SettingToggleRow(s.t("Activar paleta personalizada", "Enable custom palette"), settings.useCustomColors) { enabled ->
                                        onUpdateSettings { it.copy(useCustomColors = enabled) }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(s.t("Preajustes rápidos", "Quick presets"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        PRESET_PALETTES.forEach { preset ->
                                            val pColor = parseHexColor(preset.colors.primary, kuro.accent)
                                            Surface(
                                                color = parseHexColor(preset.colors.cards, kuro.bgElevated),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                                    .clip(RoundedCornerShape(10.dp))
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
                                                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(pColor))
                                                    Text(
                                                        text = preset.localizedName(s),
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
                                        HexColorField(s.t("Primario / Acento", "Primary / Accent"), c.primary) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(primary = v), accentColor = v) }
                                        }
                                        HexColorField(s.t("Acento secundario", "Secondary accent"), c.secondary) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(secondary = v)) }
                                        }
                                        HexColorField(s.t("Fondo base", "Base background"), c.background) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(background = v)) }
                                        }
                                        HexColorField(s.t("Tarjetas", "Cards"), c.cards) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(cards = v)) }
                                        }
                                        HexColorField(s.t("Elementos elevados", "Elevated surfaces"), c.elevated) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(elevated = v)) }
                                        }
                                        HexColorField(s.t("Texto principal", "Primary text"), c.textPrimary) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(textPrimary = v)) }
                                        }
                                        HexColorField(s.t("Texto secundario", "Secondary text"), c.textSecondary) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(textSecondary = v)) }
                                        }
                                        HexColorField(s.t("Bordes", "Borders"), c.borders) { v ->
                                            onUpdateSettings { it.copy(customThemeColors = it.customThemeColors.copy(borders = v)) }
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = s.languageSectionTitle, icon = Icons.Default.Language) {
                                    val langs = listOf(
                                        "system" to s.languageAuto,
                                        "es" to s.languageSpanish,
                                        "en" to s.languageEnglish
                                    )
                                    Surface(
                                        color = kuro.bgElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            langs.forEachIndexed { idx, (code, label) ->
                                                val sel = settings.language.equals(code, ignoreCase = true)
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (sel) kuro.accentSubtle else Color.Transparent)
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
                                                        Icon(Icons.Default.Check, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                if (idx < langs.lastIndex) {
                                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.LECTURA -> {
                            item {
                                SettingsSectionCard(title = s.t("Preferencias del lector", "Reader preferences"), icon = Icons.Default.MenuBook) {
                                    Text(s.t("Dirección de lectura predeterminada", "Default reading direction"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ReadingDirection.entries.forEach { dir ->
                                            val sel = settings.defaultReadingDirection == dir
                                            SettingsHairlineOption(
                                                label = dir.localizedLabel(s),
                                                selected = sel,
                                                onClick = {
                                                    onUpdateSettings {
                                                        it.copy(
                                                            defaultReadingDirection = dir,
                                                            readerSettings = it.readerSettings.copy(readingDirection = dir)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(s.t("Ajuste de escala inicial", "Default scale mode"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ScaleMode.entries.forEach { sc ->
                                            val sel = settings.readerSettings.scaleMode == sc
                                            SettingsHairlineOption(
                                                label = sc.localizedLabel(s),
                                                selected = sel,
                                                onClick = {
                                                    onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(scaleMode = sc)) }
                                                }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(s.t("Sensibilidad de deslizamiento", "Swipe sensitivity"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SwipeSensitivity.entries.forEach { sw ->
                                            val sel = settings.swipeSensitivity == sw
                                            SettingsHairlineOption(
                                                label = sw.localizedLabel(s),
                                                selected = sel,
                                                onClick = {
                                                    onUpdateSettings {
                                                        it.copy(
                                                            swipeSensitivity = sw,
                                                            readerSettings = it.readerSettings.copy(swipeSensitivity = sw)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))
                                    SettingToggleRow(s.t("Auto-guardar progreso de lectura", "Auto-save reading progress"), settings.autoSaveProgress) { v ->
                                        onUpdateSettings { it.copy(autoSaveProgress = v) }
                                    }
                                    SettingToggleRow(s.t("Mantener pantalla encendida al leer", "Keep screen awake while reading"), settings.keepScreenAwake) { v ->
                                        onUpdateSettings { it.copy(keepScreenAwake = v) }
                                    }
                                    SettingToggleRow(s.t("Zoom con doble toque", "Double-tap to zoom"), settings.readerSettings.doubleTapZoom) { v ->
                                        onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(doubleTapZoom = v)) }
                                    }
                                    SettingToggleRow(s.t("Mostrar contador de páginas", "Show page counter"), settings.readerSettings.showPageCounter) { v ->
                                        onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(showPageCounter = v)) }
                                    }
                                    SettingToggleRow(s.t("Ocultar barra automáticamente", "Auto-hide controls"), settings.readerSettings.autoHideControls) { v ->
                                        onUpdateSettings { it.copy(readerSettings = it.readerSettings.copy(autoHideControls = v)) }
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = s.t("Fuentes tipográficas (EPUB / Novelas)", "Typography fonts (EPUB / Novels)"), icon = Icons.Default.TextFields) {
                                    Text(
                                        text = s.t(
                                            "La fuente que elijas aquí o dentro del lector permanecerá guardada al cerrar y volver a abrir la aplicación.",
                                            "The font you select here or inside the reader stays saved across app restarts."
                                        ),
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
                                            "'Palatino Linotype', serif" to s.t("Clásica", "Classic")
                                        )
                                        builtInFonts.forEach { (css, label) ->
                                            val sel = settings.readerSettings.epubCustomFontPath == null &&
                                                settings.readerSettings.epubFontFamily == css
                                            SettingsHairlineOption(
                                                label = label,
                                                selected = sel,
                                                onClick = {
                                                    onUpdateSettings { st ->
                                                        st.copy(
                                                            readerSettings = st.readerSettings.copy(
                                                                epubFontFamily = css,
                                                                epubCustomFontPath = null
                                                            )
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                        settings.readerSettings.savedCustomFonts
                                            .filter { File(it.filePath).exists() }
                                            .forEach { savedFont ->
                                                val sel = settings.readerSettings.epubCustomFontPath == savedFont.filePath
                                                SettingsHairlineOption(
                                                    label = savedFont.name,
                                                    selected = sel,
                                                    onClick = {
                                                        onUpdateSettings { st ->
                                                            st.copy(
                                                                readerSettings = st.readerSettings.copy(
                                                                    epubCustomFontPath = savedFont.filePath,
                                                                    epubFontFamily = "'KuroCustomFont', serif"
                                                                )
                                                            )
                                                        }
                                                    }
                                                )
                                            }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { settingsFontPicker.launch(arrayOf("*/*")) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_import_font_button")
                                    ) {
                                        Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(s.t("Importar fuente (.ttf / .otf)", "Import font (.ttf / .otf)"), color = kuro.textPrimary)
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
                                SettingsSectionCard(title = s.t("Importación y organización", "Import & organization"), icon = Icons.AutoMirrored.Filled.LibraryBooks) {
                                    Text(s.t("Estrategia predeterminada al importar", "Default import strategy"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf("copy" to s.internalCopyFull, "reference" to s.t("Solo referencia", "Reference only")).forEach { (key, title) ->
                                            val sel = settings.defaultImportStrategy == key
                                            SettingsHairlineOption(
                                                label = title,
                                                selected = sel,
                                                onClick = { onUpdateSettings { it.copy(defaultImportStrategy = key) } },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    SettingToggleRow(
                                        label = s.t("Limpiar DOCX intermedio tras convertir a EPUB", "Clean temporary DOCX after converting to EPUB"),
                                        checked = settings.cleanIntermediateDocxAfterEpub
                                    ) { v ->
                                        onUpdateSettings { it.copy(cleanIntermediateDocxAfterEpub = v) }
                                    }
                                }
                            }

                            item {
                                KuroSectionHeader(
                                    title = s.t("Secciones de tu biblioteca", "Library sections"),
                                    subtitle = s.t("Acceso directo a tus estanterías y vistas organizativas", "Quick shortcuts to your shelves and reading views")
                                )
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroActionTile(
                                            icon = Icons.Default.CollectionsBookmark,
                                            title = s.tabSeries,
                                            subtitle = s.t("Sagas y orden de tomos", "Series & volume order"),
                                            accent = kuro.accent,
                                            onClick = { onNavigateTab(NavTab.SERIES) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroActionTile(
                                            icon = Icons.Default.FolderSpecial,
                                            title = s.tabCollections,
                                            subtitle = s.t("Carpetas y categorías", "Folders & categories"),
                                            accent = kuro.accentSecondary,
                                            onClick = { onNavigateTab(NavTab.COLLECTIONS) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroActionTile(
                                            icon = Icons.Default.Lock,
                                            title = s.tabPrivate,
                                            subtitle = if (vaultUnlocked) s.t("Bóveda abierta", "Vault unlocked") else s.t("Bóveda AES-256", "AES-256 Vault"),
                                            accent = kuro.infoAccent,
                                            onClick = { onNavigateTab(NavTab.PRIVATE) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroActionTile(
                                            icon = Icons.Default.History,
                                            title = s.tabHistory,
                                            subtitle = s.t("Actividad de lectura", "Reading activity"),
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
                                SettingsSectionCard(title = s.t("Buscador y página de inicio", "Search engine & homepage"), icon = Icons.Default.Public) {
                                    Text(s.t("Buscador predeterminado de la barra superior", "Default top bar search engine"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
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
                                            SettingsHairlineOption(
                                                label = label,
                                                selected = sel,
                                                onClick = {
                                                    onUpdateSettings { cur ->
                                                        if (id == "brave") {
                                                            cur.copy(
                                                                webSearchEngine = id,
                                                                braveShieldsEnabled = true,
                                                                adGuardBlockPopups = true
                                                            )
                                                        } else {
                                                            cur.copy(webSearchEngine = id)
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(s.t("Pantalla de inicio del navegador", "Browser start screen"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        listOf("portal" to s.t("Portal Kuro", "Kuro Portal"), "custom" to s.t("URL personalizada", "Custom URL")).forEach { (mode, label) ->
                                            val sel = settings.webHomepageMode == mode
                                            SettingsHairlineOption(
                                                label = label,
                                                selected = sel,
                                                onClick = { onUpdateSettings { it.copy(webHomepageMode = mode) } },
                                                modifier = Modifier.weight(1f)
                                            )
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
                                                label = { Text(s.t("URL de inicio", "Homepage URL")) },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                enabled = homepageUrlDraft.isNotBlank(),
                                                onClick = {
                                                    val clean = homepageUrlDraft.trim()
                                                    onUpdateSettings { it.copy(webHomepageUrl = clean) }
                                                    onShowMessage(s.t("Página de inicio guardada", "Homepage saved"))
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(s.t("Guardar", "Save"))
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = s.t("Portal, captura y datos web", "Portal, capture & web data"), icon = Icons.Default.Build) {
                                    SettingToggleRow(s.t("Mostrar iconos en marcadores", "Show bookmark icons"), settings.webShowFavicons) { v ->
                                        onUpdateSettings { it.copy(webShowFavicons = v) }
                                    }
                                    SettingToggleRow(s.t("Distribución compacta de marcadores", "Compact bookmark layout"), settings.webCompactBookmarks) { v ->
                                        onUpdateSettings { it.copy(webCompactBookmarks = v) }
                                    }
                                    SettingToggleRow(s.t("Mostrar accesos rápidos en inicio web", "Show quick portals on start page"), settings.webShowQuickAccess) { v ->
                                        onUpdateSettings { it.copy(webShowQuickAccess = v) }
                                    }
                                    SettingToggleRow(s.t("Auto-scroll al capturar páginas web", "Auto-scroll during web capture"), settings.webCaptureAutoScrollEnabled) { v ->
                                        onUpdateSettings { it.copy(webCaptureAutoScrollEnabled = v) }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = {
                                                onClearWebCookies()
                                                onShowMessage(s.t("Cookies y caché de sesión limpiadas", "Cookies & session cache cleared"))
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.CleaningServices, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(s.t("Limpiar cookies", "Clear cookies"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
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
                                            Text(s.t("Abrir Web", "Open Web"), maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.DESCARGAS -> {
                            item {
                                SettingsSectionCard(title = s.t("Cola de descargas y procesos", "Download queue & workers"), icon = Icons.Default.CloudDownload) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("Procesos activos", "Active tasks"),
                                            value = "$activeBackgroundTasksCount",
                                            accent = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Extractores web", "Web workers"),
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
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(
                                                        0.75.dp,
                                                        if (selected) kuro.accent else kuro.border,
                                                        RoundedCornerShape(8.dp)
                                                    )
                                                    .clickable {
                                                        onUpdateSettings { it.copy(offscreenWebViewConcurrency = conc) }
                                                    }
                                                    .testTag("settings_webview_concurrency_$conc")
                                            ) {
                                                Text(
                                                    text = "${conc}x",
                                                    fontFamily = KuroMonoFont,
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
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(s.t("Abrir gestor de descargas", "Open download manager"))
                                    }
                                }
                            }

                            item {
                                val currentPreset = MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
                                SettingsSectionCard(title = s.t("Compresión inteligente al descargar", "Smart compression on download"), icon = Icons.Default.Compress) {
                                    SettingToggleRow(
                                        label = s.t("Optimizar automáticamente mangas nuevos (sin pérdida visual)", "Auto-optimize new manga (visually lossless)"),
                                        checked = settings.autoOptimizeMangaStorage
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(autoOptimizeMangaStorage = enabled) }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = s.t(
                                            "Convierte páginas pesadas a WebP en su resolución 100% original (ahorra entre 60% y 85% de espacio) y limpia carpetas temporales tras empaquetar.",
                                            "Converts heavy pages to WebP at 100% original resolution (saves 60%–85% space) and cleans temporary folders after packaging."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MangaCompressionPreset.entries.forEach { preset ->
                                            SettingsHairlineOption(
                                                label = preset.localizedShortLabel(s),
                                                selected = currentPreset == preset,
                                                onClick = {
                                                    onUpdateSettings { it.copy(mangaOptimizationPreset = preset.id) }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentPreset.localizedDesc(s),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted
                                    )
                                }
                            }

                            item {
                                val currentVideoPreset = VideoCompressionPreset.fromId(settings.videoOptimizationPreset)
                                SettingsSectionCard(
                                    title = s.t("Compresión inteligente de vídeos al descargar", "Smart video compression on download"),
                                    icon = Icons.Default.Movie
                                ) {
                                    SettingToggleRow(
                                        label = s.t("Optimizar automáticamente vídeos nuevos (sin pérdida visual)", "Auto-optimize new videos (visually lossless)"),
                                        checked = settings.autoOptimizeVideoStorage
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(autoOptimizeVideoStorage = enabled) }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = s.t(
                                            "Re-codifica vídeos pesados a H.265 (o H.264 compatible) con resolución 100% original y audio AAC limpio. Solo sustituye el archivo si reduce espacio real.",
                                            "Re-encodes heavy videos to H.265 (or compatible H.264) at 100% original resolution with clean AAC audio. Only replaces the file when real space is saved."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        VideoCompressionPreset.entries.forEach { preset ->
                                            SettingsHairlineOption(
                                                label = preset.localizedShortLabel(s),
                                                selected = currentVideoPreset == preset,
                                                onClick = {
                                                    onUpdateSettings { it.copy(videoOptimizationPreset = preset.id) }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentVideoPreset.localizedDesc(s),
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
                                    title = s.t("Modelos locales ONNX (Super-Resolución)", "Local ONNX Models (Super-Resolution)"),
                                    icon = Icons.Default.AutoAwesome
                                ) {
                                    Text(
                                        text = s.t(
                                            "Descarga o administra los modelos neuronales sin conexión que mejoran la nitidez de mangas e ilustraciones dentro del dispositivo.",
                                            "Download or manage offline neural models that sharpen manga and artwork directly on your device."
                                        ),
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
                                val privacyCtx = LocalContext.current
                                val privacyScope = rememberCoroutineScope()
                                var braveRulesCount by remember { mutableIntStateOf(BraveShieldsEngine.activeRuleCount()) }
                                var braveSyncing by remember { mutableStateOf(BraveShieldsEngine.isSyncingNow()) }
                                SettingsSectionCard(title = s.t("Escudos Brave y AdGuard", "Brave Shields & AdGuard"), icon = Icons.Default.Shield) {
                                    Text(
                                        text = s.t(
                                            "Bloqueo avanzado estilo Brave con listas abiertas (${braveRulesCount} dominios), bloqueo cosmético, anti-popunder y capa AdGuard DNS.",
                                            "Brave-style multi-layer blocking (${braveRulesCount} domains), cosmetic rules, anti-popunder & AdGuard DNS."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    SettingToggleRow(s.t("Escudo Brave activo", "Brave Shields active"), settings.braveShieldsEnabled) { enabled ->
                                        onUpdateSettings { it.copy(braveShieldsEnabled = enabled) }
                                    }
                                    SettingToggleRow(s.t("Modo agresivo Brave (rastreadores y scripts)", "Brave Aggressive mode (trackers & scripts)"), settings.braveShieldsAggressive) { agg ->
                                        onUpdateSettings { it.copy(braveShieldsAggressive = agg) }
                                    }
                                    SettingToggleRow(s.adGuardOn, settings.adGuardDnsEnabled) { enabled ->
                                        onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) }
                                    }
                                    SettingToggleRow(s.adGuardBlockPopups, settings.adGuardBlockPopups) { enabled ->
                                        onUpdateSettings { it.copy(adGuardBlockPopups = enabled) }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(
                                        enabled = !braveSyncing,
                                        onClick = {
                                            braveSyncing = true
                                            privacyScope.launch {
                                                val total = BraveShieldsEngine.syncFilterListsIfNeeded(privacyCtx, force = true)
                                                braveRulesCount = total
                                                braveSyncing = false
                                                onShowMessage(s.t("Filtros Brave actualizados: $total dominios activos", "Brave filters updated: $total active domains"))
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                                    ) {
                                        Text(
                                            text = if (braveSyncing) s.t("Actualizando listas...", "Updating lists...") else s.t("Actualizar listas de bloqueo Brave", "Update Brave blocklists"),
                                            color = kuro.accent
                                        )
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
                                    title = s.t("Ir al Baúl Privado", "Open Private Vault"),
                                    subtitle = if (vaultUnlocked) {
                                        s.t("Bóveda abierta (${vaultItems.size} elementos)", "Vault unlocked (${vaultItems.size} items)")
                                    } else {
                                        s.t("Abrir pantalla protegida", "Open protected vault screen")
                                    },
                                    accent = kuro.accentSecondary,
                                    onClick = { onNavigateTab(NavTab.PRIVATE) }
                                )
                            }
                        }

                        SettingsCategory.ALMACENAMIENTO -> {
                            item {
                                SettingsSectionCard(title = s.t("Espacio del dispositivo y Kuro Library", "Device & Kuro Library storage"), icon = Icons.Default.Storage) {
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
                                        text = s.t(
                                            "Disponible: ${MangaStorageOptimizer.formatBytesReadable(storageStats.availableBytes)} · Ocupado real por la app: ${MangaStorageOptimizer.formatBytesReadable(realAppUsed)}",
                                            "Free: ${MangaStorageOptimizer.formatBytesReadable(storageStats.availableBytes)} · App disk footprint: ${MangaStorageOptimizer.formatBytesReadable(realAppUsed)}"
                                        ),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("Biblioteca (${storageStats.internalCount})", "Library (${storageStats.internalCount})"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.internalBytes),
                                            accent = kuro.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Referencias (${storageStats.referenceCount})", "References (${storageStats.referenceCount})"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.referenceBytes),
                                            accent = kuro.success,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("Vídeos (${storageStats.videosInternalCount})", "Videos (${storageStats.videosInternalCount})"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.videosInternalBytes),
                                            accent = kuro.infoAccent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Música (${storageStats.musicCount})", "Music (${storageStats.musicCount})"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.musicBytes),
                                            accent = kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("Modelos IA (${storageStats.aiModelsCount})", "AI Models (${storageStats.aiModelsCount})"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.aiModelsBytes),
                                            accent = kuro.warning,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Chats, Portadas y Caché Trad.", "Chats, Covers & Trans. Cache"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.aiWorkspaceBytes + storageStats.libraryMetaBytes),
                                            accent = kuro.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (otherInternalBytes > 2L * 1024L * 1024L) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = s.t(
                                                "Otros datos internos (BD, ML Kit, datos Web): ${MangaStorageOptimizer.formatBytesReadable(otherInternalBytes)}",
                                                "Other internal data (DB, ML Kit, WebView data): ${MangaStorageOptimizer.formatBytesReadable(otherInternalBytes)}"
                                            ),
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
                                                text = s.t("Temporales, caché y restos basura", "Temp files, cache & leftover junk"),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary
                                            )
                                            Text(
                                                text = if (storageStats.orphanResidualBytes > 0L) {
                                                    s.t(
                                                        "${MangaStorageOptimizer.formatBytesReadable(storageStats.orphanResidualBytes)} recuperables (cachés web/imágenes y archivos extraídos)",
                                                        "${MangaStorageOptimizer.formatBytesReadable(storageStats.orphanResidualBytes)} reclaimable (web/image caches & extracted leftovers)"
                                                    )
                                                } else {
                                                    s.t("Sin caché residual ni carpetas huérfanas", "No residual cache or orphan folders")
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
                                                text = if (isCleaningResidualStorage) s.t("Limpiando...", "Cleaning...") else s.t("Limpiar", "Clean"),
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
                                            Text(if (isDiagnosing) s.t("Analizando...", "Scanning...") else s.t("Diagnosticar archivos", "Check files"), maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { showFreeModal = true },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("free_copies_button")
                                        ) {
                                            Icon(Icons.Default.CleaningServices, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(s.t("Liberar copias", "Free internal copies"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = s.t("Bóveda Privada (Sección protegida)", "Private Vault (Protected section)"), icon = Icons.Default.Lock) {
                                    val hasVaultData = vaultConfigured || storageStats.vaultBytes > 0L || storageStats.vaultCount > 0
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("Archivos cifrados", "Encrypted files"),
                                            value = "${storageStats.vaultCount}",
                                            accent = kuro.accentSecondary,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("settings_vault_storage_box")
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Espacio ocupado", "Space used"),
                                            value = MangaStorageOptimizer.formatBytesReadable(storageStats.vaultBytes),
                                            accent = kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (hasVaultData) {
                                            s.t(
                                                "Protegida con cifrado AES-256. Para inspeccionar su contenido, borrar elementos o eliminar la bóveda completa deberás ingresar tu código de acceso obligatoriamente.",
                                                "Protected with AES-256 encryption. Your passcode is always required to inspect, delete items, or wipe the vault."
                                            )
                                        } else {
                                            s.t(
                                                "No hay archivos cifrados ni una bóveda configurada en este dispositivo.",
                                                "No encrypted files or configured vault on this device."
                                            )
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
                                                Text(s.t("Inspeccionar con código", "Inspect with PIN"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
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
                                                Text(s.t("Eliminar bóveda", "Delete vault"), maxLines = 1, softWrap = false)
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
                                    title = s.t("Todo lo descargado (${filteredDownloads.size})", "All downloaded items (${filteredDownloads.size})"),
                                    icon = Icons.Default.Archive
                                ) {
                                    if (allDownloads.isEmpty()) {
                                        Text(
                                            text = s.t(
                                                "No hay elementos internos descargados actualmente (mangas, vídeos, música ni modelos offline).",
                                                "No internal items downloaded yet (manga, videos, music, or offline models)."
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            SettingsHairlineOption(
                                                label = s.t("Todos (${allDownloads.size})", "All (${allDownloads.size})"),
                                                selected = selectedDownloadFilter == null,
                                                onClick = { selectedDownloadFilter = null }
                                            )
                                            DownloadedStorageCategory.entries.forEach { cat ->
                                                val count = allDownloads.count { it.category == cat }
                                                if (count > 0) {
                                                    SettingsHairlineOption(
                                                        label = "${cat.localizedLabel(s)} ($count)",
                                                        selected = selectedDownloadFilter == cat,
                                                        onClick = {
                                                            selectedDownloadFilter = if (selectedDownloadFilter == cat) null else cat
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 360.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                filteredDownloads.forEachIndexed { dIdx, entry ->
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 9.dp)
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
                                                                text = "${entry.category.localizedLabel(s)} · ${entry.subtitle}",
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
                                                    if (dIdx < filteredDownloads.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                    }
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

                                SettingsSectionCard(
                                    title = s.t("Compresor de mangas sin pérdida visual", "Visually lossless manga compressor"),
                                    icon = Icons.Default.Compress
                                ) {
                                    SettingToggleRow(
                                        label = s.t("Optimizar automáticamente nuevos mangas y descargas", "Auto-optimize new manga and downloads"),
                                        checked = settings.autoOptimizeMangaStorage
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(autoOptimizeMangaStorage = enabled) }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        s.t("Nivel de compresión (resolución 100% original):", "Compression preset (100% original resolution):"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        MangaCompressionPreset.entries.forEach { preset ->
                                            SettingsHairlineOption(
                                                label = preset.localizedShortLabel(s),
                                                selected = currentPreset == preset,
                                                onClick = {
                                                    onUpdateSettings { it.copy(mangaOptimizationPreset = preset.id) }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentPreset.localizedDesc(s),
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
                                            text = "Manga (${selectedOptimizeIds.size} / ${optimizableMangas.size})",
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
                                                Text(s.t("Todos", "All"), color = kuro.accent)
                                            }
                                            if (selectedOptimizeIds.isNotEmpty()) {
                                                TextButton(onClick = { selectedOptimizeIds.clear() }) {
                                                    Text(s.t("Ninguno", "None"), color = kuro.textSecondary)
                                                }
                                            }
                                        }
                                    }

                                    if (optimizableMangas.isEmpty()) {
                                        Text(
                                            text = s.t("No tienes mangas de imágenes en tu biblioteca.", "No image-based manga in your library."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 220.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                optimizableMangas.forEachIndexed { mIdx, m ->
                                                    val checked = selectedOptimizeIds.contains(m.id)
                                                    val chLabel = if (m.chapters.isNotEmpty()) {
                                                        s.t("${m.chapters.size} caps.", "${m.chapters.size} ch.")
                                                    } else {
                                                        s.t("${m.pageCount} págs.", "${m.pageCount} pp.")
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(if (checked) kuro.accentSubtle.copy(alpha = 0.4f) else Color.Transparent)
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
                                                    if (mIdx < optimizableMangas.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_optimize_mangas_button")
                                    ) {
                                        Icon(Icons.Default.Compress, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (isOptimizingStorage) s.t("Optimizando...", "Optimizing...")
                                            else s.t("Optimizar seleccionados (${selectedOptimizeIds.size})", "Optimize selected (${selectedOptimizeIds.size})")
                                        )
                                    }
                                }
                            }

                            item {
                                val optimizableVideos = remember(videos) {
                                    videos.filter { it.storageMode == VideoStorageMode.INTERNAL }
                                        .sortedByDescending { it.fileSize }
                                }
                                val currentVideoPreset = VideoCompressionPreset.fromId(settings.videoOptimizationPreset)

                                SettingsSectionCard(
                                    title = s.t("Compresor de vídeos sin pérdida visual", "Visually lossless video compressor"),
                                    icon = Icons.Default.Movie
                                ) {
                                    SettingToggleRow(
                                        label = s.t("Optimizar automáticamente nuevos vídeos y descargas", "Auto-optimize new videos and downloads"),
                                        checked = settings.autoOptimizeVideoStorage
                                    ) { enabled ->
                                        onUpdateSettings { it.copy(autoOptimizeVideoStorage = enabled) }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        s.t("Nivel de compresión (resolución 100% original):", "Compression preset (100% original resolution):"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        VideoCompressionPreset.entries.forEach { preset ->
                                            SettingsHairlineOption(
                                                label = preset.localizedShortLabel(s),
                                                selected = currentVideoPreset == preset,
                                                onClick = {
                                                    onUpdateSettings { it.copy(videoOptimizationPreset = preset.id) }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentVideoPreset.localizedDesc(s),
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
                                            text = s.t(
                                                "Vídeos (${selectedVideoOptimizeIds.size} / ${optimizableVideos.size})",
                                                "Videos (${selectedVideoOptimizeIds.size} / ${optimizableVideos.size})"
                                            ),
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = kuro.accent
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(
                                                onClick = {
                                                    selectedVideoOptimizeIds.clear()
                                                    selectedVideoOptimizeIds.addAll(
                                                        optimizableVideos.filter { it.fileSize >= 150L * 1024L * 1024L }.map { it.id }
                                                    )
                                                }
                                            ) {
                                                Text(">150 MB", color = kuro.accent)
                                            }
                                            TextButton(
                                                onClick = {
                                                    selectedVideoOptimizeIds.clear()
                                                    selectedVideoOptimizeIds.addAll(optimizableVideos.map { it.id })
                                                },
                                                modifier = Modifier.testTag("optimize_videos_select_all_button")
                                            ) {
                                                Text(s.t("Todos", "All"), color = kuro.accent)
                                            }
                                            if (selectedVideoOptimizeIds.isNotEmpty()) {
                                                TextButton(onClick = { selectedVideoOptimizeIds.clear() }) {
                                                    Text(s.t("Ninguno", "None"), color = kuro.textSecondary)
                                                }
                                            }
                                        }
                                    }

                                    if (optimizableVideos.isEmpty()) {
                                        Text(
                                            text = s.t(
                                                "No tienes vídeos guardados internamente en Kuro (los vídeos enlazados por referencia no se modifican en disco).",
                                                "You have no videos stored internally in Kuro (reference-linked videos are not modified on disk)."
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 220.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                optimizableVideos.forEachIndexed { vIdx, v ->
                                                    val checked = selectedVideoOptimizeIds.contains(v.id)
                                                    val resLabel = if (v.width > 0 && v.height > 0) "${v.width}×${v.height}" else "MP4"
                                                    val durLabel = if (v.durationMs > 0L) formatVideoDuration(v.durationMs) else "--:--"
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(if (checked) kuro.accentSubtle.copy(alpha = 0.4f) else Color.Transparent)
                                                            .clickable(enabled = !isOptimizingVideoStorage) {
                                                                if (checked) selectedVideoOptimizeIds.remove(v.id) else selectedVideoOptimizeIds.add(v.id)
                                                            }
                                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                                    ) {
                                                        Checkbox(
                                                            checked = checked,
                                                            enabled = !isOptimizingVideoStorage,
                                                            onCheckedChange = {
                                                                if (checked) selectedVideoOptimizeIds.remove(v.id) else selectedVideoOptimizeIds.add(v.id)
                                                            },
                                                            colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = v.title,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.Medium,
                                                                color = kuro.textPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = "$resLabel · $durLabel · ${MangaStorageOptimizer.formatBytesReadable(v.fileSize)}",
                                                                fontFamily = KuroMonoFont,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = kuro.textMuted
                                                            )
                                                        }
                                                    }
                                                    if (vIdx < optimizableVideos.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (isOptimizingVideoStorage) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        if (videoOptimizeDetail.isNotBlank()) {
                                            Text(
                                                text = videoOptimizeDetail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.accent
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        val prog = videoOptimizeProgress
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
                                        enabled = selectedVideoOptimizeIds.isNotEmpty() && !isOptimizingVideoStorage,
                                        onClick = {
                                            onOptimizeVideosStorage(selectedVideoOptimizeIds.toSet(), currentVideoPreset)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_optimize_videos_button")
                                    ) {
                                        Icon(Icons.Default.Compress, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (isOptimizingVideoStorage) s.t("Optimizando...", "Optimizing...")
                                            else s.t("Optimizar seleccionados (${selectedVideoOptimizeIds.size})", "Optimize selected (${selectedVideoOptimizeIds.size})")
                                        )
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(
                                    title = s.t("Exportación independiente al dispositivo", "Standalone export to device"),
                                    icon = Icons.Default.FileDownload
                                ) {
                                    Text(
                                        text = s.t(
                                            "Selecciona uno, varios o todos tus mangas, libros y novelas para guardarlos fuera de la aplicación.",
                                            "Select one, several, or all manga, books, and novels to save outside the app."
                                        ),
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
                                            text = s.t("Contenidos (${selectedExportIds.size} / ${mangas.size})", "Items (${selectedExportIds.size} / ${mangas.size})"),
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
                                                Text(s.t("Todos", "All"), color = kuro.accent)
                                            }
                                            if (selectedExportIds.isNotEmpty()) {
                                                TextButton(onClick = { selectedExportIds.clear() }) {
                                                    Text(s.t("Ninguno", "None"), color = kuro.textSecondary)
                                                }
                                            }
                                        }
                                    }

                                    if (mangas.isEmpty()) {
                                        Text(
                                            text = s.t("No tienes mangas ni libros descargados en tu biblioteca.", "No manga or books downloaded in your library."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 220.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                mangas.forEachIndexed { eIdx, m ->
                                                    val checked = selectedExportIds.contains(m.id)
                                                    val mb = m.fileSize / (1024f * 1024f)
                                                    val chLabel = if (m.chapters.isNotEmpty()) {
                                                        s.t("${m.chapters.size} caps.", "${m.chapters.size} ch.")
                                                    } else {
                                                        s.t("${m.pageCount} págs.", "${m.pageCount} pp.")
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(if (checked) kuro.accentSubtle.copy(alpha = 0.4f) else Color.Transparent)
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
                                                    if (eIdx < mangas.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(s.t("Formato de exportación:", "Export format:"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        BackupExportFormat.entries.forEach { fmt ->
                                            val sel = selectedExportFormat == fmt
                                            SettingsHairlineOption(
                                                label = ".${fmt.ext}",
                                                selected = sel,
                                                monospace = true,
                                                onClick = { selectedExportFormat = fmt },
                                                modifier = Modifier.testTag("export_format_${fmt.ext}")
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    val formatNote = when (selectedExportFormat) {
                                        BackupExportFormat.KUROBACKUP -> s.t(
                                            "Respaldo integral Kuro: conserva título, autor, metadatos, capítulos, imágenes originales y textos completos.",
                                            "Full Kuro archive: preserves title, author, metadata, chapters, original images, and full text."
                                        )
                                        BackupExportFormat.ZIP -> s.t(
                                            "Carpetas por obra y capítulo (Obra/Capítulo 1/...) con imágenes originales y textos.",
                                            "Folders by work and chapter (Title/Chapter 1/...) with original images and text."
                                        )
                                        BackupExportFormat.PDF -> s.t(
                                            "Documento portable de lectura universal en calidad original.",
                                            "Universal portable reading document in original quality."
                                        )
                                        BackupExportFormat.EPUB -> s.t(
                                            "Estándar para lectores externos: libros y cómics EPUB por capítulos.",
                                            "Standard for external readers: EPUB books and comics by chapter."
                                        )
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
                                        Text(s.t("Exportar (${selectedExportIds.size}) en .${selectedExportFormat.ext}", "Export (${selectedExportIds.size}) as .${selectedExportFormat.ext}"))
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(
                                    title = s.t("Copias de seguridad rápidas", "Quick backups"),
                                    icon = Icons.Default.Backup
                                ) {
                                    BackupActionRow(
                                        title = s.t("Ajustes y progreso de lectura (.JSON)", "Settings & reading progress (.JSON)"),
                                        subtitle = s.t("Preferencias, marcadores y página actual.", "Preferences, bookmarks, and current page."),
                                        buttonText = s.t("Exportar", "Export"),
                                        onClick = { onExportBackup(BackupScope.CONFIG_PROGRESS, BackupCustomOptions()) }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    BackupActionRow(
                                        title = s.t("Biblioteca y organización (.JSON)", "Library & organization (.JSON)"),
                                        subtitle = s.t("Fichas, series, colecciones, marcadores y ajustes.", "Entries, series, collections, bookmarks, and settings."),
                                        buttonText = s.t("Exportar", "Export"),
                                        onClick = { onExportBackup(BackupScope.LIBRARY_ORG, BackupCustomOptions()) }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    BackupActionRow(
                                        title = s.t("Copia completa con archivos (.ZIP)", "Full backup with files (.ZIP)"),
                                        subtitle = s.t("Empaqueta copias internas físicas y manifiesto completo.", "Packages internal files and complete manifest."),
                                        buttonText = s.t("Exportar ZIP", "Export ZIP"),
                                        onClick = onExportFullZip
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { showCustomBackupModal = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(s.t("Configurar respaldo personalizado...", "Configure custom backup..."), color = kuro.textPrimary)
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(
                                    title = s.t("Importar y recuperar respaldo", "Import & restore backup"),
                                    icon = Icons.Default.Restore
                                ) {
                                    Text(
                                        text = s.t(
                                            "Selecciona un archivo .kurobackup, .zip o .json para inspeccionarlo, detectar duplicados y restaurar.",
                                            "Select a .kurobackup, .zip, or .json file to inspect, detect duplicates, and restore."
                                        ),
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
                                        Text(s.t("Importar respaldo (.kurobackup / .zip / .json)", "Import backup (.kurobackup / .zip / .json)"))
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
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(kuro.bgElevated)
                                                .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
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
                                                text = "Kuro Vibe 3.9",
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
                                        shape = RoundedCornerShape(10.dp),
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
                                SettingsSectionCard(
                                    title = s.t("Diagnóstico interno y rendimiento", "Internal diagnostics & performance"),
                                    icon = Icons.Default.Memory
                                ) {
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
                                        text = s.t(
                                            "Perfil adaptativo en tiempo real según memoria y espacio libre (registro sanitizado sin enlaces ni cookies).",
                                            "Real-time adaptive profile based on memory and free space (sanitized log without links or cookies)."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("RAM disp. / total", "Free / total RAM"),
                                            value = "${profile.availableRamMb}/${profile.totalRamMb} MB",
                                            accent = if (profile.isLowRamDevice) kuro.warning else kuro.infoAccent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Hilos novela / manga", "Novel / manga threads"),
                                            value = "${profile.novelExtractConcurrency}x · ${profile.mangaImageConcurrency}x",
                                            accent = kuro.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        KuroStatMetricTile(
                                            label = s.t("Lote · Tareas activas", "Batch · Active tasks"),
                                            value = "${profile.translationBatchChars} · $activeBackgroundTasksCount",
                                            accent = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        KuroStatMetricTile(
                                            label = s.t("Eventos guardados", "Saved events"),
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
                                        SettingsHairlineOption(
                                            label = s.t("Todas (${systemDiagnostics.size})", "All (${systemDiagnostics.size})"),
                                            selected = selectedDiagnosticCategory == null,
                                            onClick = { selectedDiagnosticCategory = null }
                                        )
                                        KuroErrorCategory.entries.forEach { cat ->
                                            val cnt = errorCounts[cat] ?: 0
                                            if (cnt > 0 || selectedDiagnosticCategory == cat) {
                                                SettingsHairlineOption(
                                                    label = "${cat.localizedLabel(s)} ($cnt)",
                                                    selected = selectedDiagnosticCategory == cat,
                                                    onClick = {
                                                        selectedDiagnosticCategory = if (selectedDiagnosticCategory == cat) null else cat
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    if (filteredDiagnostics.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(kuro.bgElevated)
                                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                text = s.t("Sin eventos registrados en esta categoría.", "No events logged in this category."),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textMuted
                                            )
                                        }
                                    } else {
                                        Surface(
                                            color = kuro.bgBase,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 220.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                val limitedDiag = filteredDiagnostics.take(40)
                                                limitedDiag.forEachIndexed { evIdx, ev ->
                                                    val sevColor = when (ev.severity) {
                                                        DiagnosticSeverity.ERROR -> kuro.danger
                                                        DiagnosticSeverity.WARN -> kuro.warning
                                                        DiagnosticSeverity.INFO -> kuro.success
                                                    }
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Text(
                                                                text = "${ev.severity.name} · ${ev.operation} · ${ev.stage}",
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
                                                    if (evIdx < limitedDiag.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                    }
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
                                                onShowMessage(s.t("Reporte técnico sanitizado copiado al portapapeles", "Sanitized technical report copied to clipboard"))
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_copy_diagnostics_button")
                                        ) {
                                            Icon(Icons.Default.ContentCopy, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(s.t("Copiar reporte", "Copy report"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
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
                                            Text(s.t("Limpiar log", "Clear log"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionCard(title = s.settingsTabMaintenance, icon = Icons.Default.Build) {
                                    Text(
                                        text = s.t(
                                            "Elimina toda tu biblioteca local, copias internas, series, colecciones personalizadas y progreso guardado.",
                                            "Deletes your entire local library, internal copies, series, custom collections, and saved progress."
                                        ),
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
            title = { Text(s.t("¿Restablecer toda la biblioteca?", "Reset entire library?"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        s.t(
                            "Se borrarán todas las copias internas de biblioteca, series, marcadores y progreso guardado en Kuro Library.",
                            "All internal library copies, series, bookmarks, and saved reading progress in Kuro will be deleted."
                        ),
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
                                    s.t("También eliminar la Bóveda Privada", "Also delete the Private Vault"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.danger
                                )
                                Text(
                                    s.t("${storageStats.vaultCount} archivo(s) cifrado(s) · $vaultMbStr", "${storageStats.vaultCount} encrypted file(s) · $vaultMbStr"),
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
                                label = { Text(s.t("Contraseña de la Bóveda Privada", "Private Vault password")) },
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
                                    resetVaultError = s.t("Contraseña de bóveda incorrecta", "Incorrect vault password")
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
                ) {
                    Text(
                        if (resetIncludeVault) s.t("Borrar todo + Bóveda", "Erase all + Vault")
                        else s.t("Sí, borrar biblioteca", "Yes, reset library")
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        resetIncludeVault = false
                        resetVaultPassword = ""
                        resetVaultError = null
                    }
                ) { Text(s.cancel, color = kuro.textSecondary) }
            }
        )
    }

    if (showStorageVaultAuthDialog) {
        AlertDialog(
            onDismissRequest = { showStorageVaultAuthDialog = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Contraseña del Baúl Privado", "Private Vault password"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        s.t(
                            "Ingresa la contraseña maestra para inspeccionar el desglose detallado de la Bóveda Privada (${String.format("%.1f MB", storageStats.vaultBytes / (1024f * 1024f))}).",
                            "Enter the master password to inspect the Private Vault breakdown (${String.format("%.1f MB", storageStats.vaultBytes / (1024f * 1024f))})."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = storageVaultPwInput,
                        onValueChange = {
                            storageVaultPwInput = it
                            storageVaultPwError = null
                        },
                        label = { Text(s.t("Contraseña maestra", "Master password")) },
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
                                storageVaultPwError = s.t("Contraseña incorrecta", "Incorrect password")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text(s.t("Verificar", "Verify")) }
            },
            dismissButton = {
                TextButton(onClick = { showStorageVaultAuthDialog = false }) {
                    Text(s.cancel, color = kuro.textSecondary)
                }
            }
        )
    }

    if (showStorageVaultDetailsDialog && vaultUnlocked) {
        AlertDialog(
            onDismissRequest = { showStorageVaultDetailsDialog = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Desglose del Baúl Privado", "Private Vault breakdown"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = s.t(
                            "Peso total cifrado: ${String.format("%.2f MB", storageStats.vaultBytes / (1024f * 1024f))} · ${vaultItems.size} elementos",
                            "Total encrypted size: ${String.format("%.2f MB", storageStats.vaultBytes / (1024f * 1024f))} · ${vaultItems.size} items"
                        ),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.accentSecondary
                    )
                    if (vaultItems.isEmpty()) {
                        Text(s.t("No hay elementos cifrados actualmente.", "No encrypted items yet."), style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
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
                                            contentDescription = s.t("Eliminar del baúl", "Remove from vault"),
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
                ) { Text(s.close) }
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
            title = { Text(s.t("Confirmar eliminación con código", "Confirm deletion with PIN"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        s.t(
                            "Ingresa el código de la Bóveda Privada para eliminar permanentemente ${idsToDelete.size} elemento(s) cifrado(s).",
                            "Enter the Private Vault password to permanently delete ${idsToDelete.size} encrypted item(s)."
                        ),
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
                            label = { Text(s.t("Código / Contraseña maestra", "PIN / Master password")) },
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
                                    deleteVaultItemsPinError = s.t("Código incorrecto", "Incorrect password")
                                }
                            } else {
                                pendingDeleteVaultIds = null
                                onDeleteVaultItems(idsToDelete)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingDeleteVaultIds = null
                        deleteVaultItemsPinInput = ""
                        deleteVaultItemsPinError = null
                    }
                ) { Text(s.cancel, color = kuro.textSecondary) }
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
            title = { Text(s.t("¿Eliminar toda la Bóveda Privada?", "Wipe entire Private Vault?"), color = kuro.danger) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        s.t(
                            "Se destruirán permanentemente todos los ${storageStats.vaultCount} archivo(s) cifrado(s) (${MangaStorageOptimizer.formatBytesReadable(storageStats.vaultBytes)}) y su clave maestra.",
                            "All ${storageStats.vaultCount} encrypted file(s) (${MangaStorageOptimizer.formatBytesReadable(storageStats.vaultBytes)}) and master key will be permanently destroyed."
                        ),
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
                            label = { Text(s.t("Código / Contraseña maestra obligatoria", "Required PIN / Master password")) },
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
                                wipeVaultPinError = s.t("Código incorrecto", "Incorrect password")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                    modifier = Modifier.testTag("confirm_wipe_vault_btn")
                ) { Text(if (wipeVaultBusy) s.t("Eliminando...", "Deleting...") else s.t("Eliminar bóveda", "Delete vault")) }
            },
            dismissButton = {
                TextButton(
                    enabled = !wipeVaultBusy,
                    onClick = {
                        showWipeVaultPinDialog = false
                        wipeVaultPinInput = ""
                        wipeVaultPinError = null
                    }
                ) { Text(s.cancel, color = kuro.textSecondary) }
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(kuro.accent.copy(alpha = 0.12f))
                .border(0.7.dp, kuro.accent.copy(alpha = 0.28f), RoundedCornerShape(11.dp))
        ) {
            Icon(icon, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
    val liquidGlassActive = LocalLiquidGlassActive.current
    KuroSurfaceCard(
        cornerRadius = 18.dp,
        contentPadding = 16.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .then(
                        if (liquidGlassActive) {
                            Modifier.liquidGlassSurface(
                                active = true,
                                shape = RoundedCornerShape(10.dp),
                                tintColor = kuro.accent.copy(alpha = 0.28f),
                                borderHighlight = Color.White,
                                borderLowlight = kuro.accent.copy(alpha = 0.45f),
                                cornerRadius = 10.dp,
                                accentGlow = kuro.infoAccent,
                                isDark = kuro.isDark
                            )
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accent.copy(alpha = 0.14f))
                                .border(0.7.dp, kuro.accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                        }
                    )
            ) {
                Icon(icon, null, tint = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent, modifier = Modifier.size(17.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(
            thickness = 0.75.dp,
            color = if (liquidGlassActive) Color.White.copy(alpha = if (kuro.isDark) 0.16f else 0.45f) else kuro.borderSubtle.copy(alpha = 0.6f)
        )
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
    val s = LocalKuroStrings.current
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

    SettingsSectionCard(
        title = s.t("Traductor de libros, manga y documentos", "Book, manga & document translator"),
        icon = Icons.Default.Translate
    ) {
        // Simple Mode vs Advanced Mode selector
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = s.t("Modo avanzado (APIs externas)", "Advanced mode (external APIs)"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Text(
                    text = if (settings.translatorUiAdvancedMode) {
                        s.t("Configura OpenAI, Gemini, DeepSeek u otros endpoints.", "Configure OpenAI, Gemini, DeepSeek, or custom endpoints.")
                    } else {
                        s.t("Modo simple activo: traductor gratuito listo sin claves.", "Simple mode active: free translator ready without keys.")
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
        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
        Spacer(modifier = Modifier.height(10.dp))

        // Simple mode summary
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                Text(
                    text = s.t("Servicio gratuito integrado disponible desde el inicio", "Built-in free translation ready out of the box"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.success
                )
            }
            Text(
                text = s.t(
                    "Manga y libros funcionan sin crear cuentas ni introducir API Keys. Límites reales: requiere conexión, procesa bloques acotados y puede aplicar pausas automáticas breves si hay muchas solicitudes seguidas (HTTP 429).",
                    "Manga and books work with no sign-up or API keys required. Real-world limits: requires internet, processes bounded batches, and may briefly pause on heavy consecutive requests (HTTP 429)."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            if (!settings.translatorUiAdvancedMode) {
                Text(
                    text = s.t("Motor actual · Manga: ${mangaProvider.name} · Libros: ${bookProvider.name}", "Current engine · Manga: ${mangaProvider.name} · Books: ${bookProvider.name}"),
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
                            onShowMessage(s.t("Restaurado el traductor gratuito integrado para Manga y Libros", "Restored built-in free translator for Manga & Books"))
                        }
                    ) {
                        Text(s.t("Volver al servicio gratuito predeterminado", "Restore default free service"), color = kuro.accent)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
        Spacer(modifier = Modifier.height(10.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = s.t("Motor rápido para libros y novelas", "Quick engine for books & novels"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SettingsHairlineOption(
                    label = s.t("Gratuito", "Free"),
                    selected = bookProvider.id == FREE_BUILTIN_PROVIDER_ID,
                    onClick = {
                        onUpdateSettings { it.copy(bookTranslationProviderId = FREE_BUILTIN_PROVIDER_ID) }
                        onShowMessage(s.t("Motor de libros: Gratuito integrado", "Books engine: Built-in free"))
                    }
                )
                SettingsHairlineOption(
                    label = "Local",
                    selected = bookProvider.format == TranslationApiFormat.MLKIT_OFFLINE,
                    onClick = {
                        onUpdateSettings { it.copy(bookTranslationProviderId = MLKIT_OFFLINE_PROVIDER_ID) }
                        showOfflineModels = true
                        val activeLabel = activeLocalProseSpec?.shortName ?: s.t("ML Kit nativo", "Native ML Kit")
                        onShowMessage(s.t("Motor de libros: Local ($activeLabel)", "Books engine: Local ($activeLabel)"))
                    }
                )
                SettingsHairlineOption(
                    label = "Gemini",
                    selected = bookProvider.format == TranslationApiFormat.GEMINI_API,
                    onClick = {
                        onUpdateSettings { it.copy(bookTranslationProviderId = preferredGemini.id) }
                        if (!geminiHasKey) {
                            showProviderManager = true
                        }
                        onShowMessage(s.t("Motor de libros: ${preferredGemini.name}", "Books engine: ${preferredGemini.name}"))
                    }
                )
            }
            Text(
                text = when (bookProvider.format) {
                    TranslationApiFormat.GEMINI_API ->
                        if (geminiHasKey) s.t("Gemini ofrece la mayor calidad literaria y coherencia usando bloques y contexto.", "Gemini provides the highest literary quality and context consistency.")
                        else s.t("Gemini ofrece la mayor calidad literaria, pero requiere configurar tu clave API en Proveedores.", "Gemini offers top literary quality, but requires setting your API key in Providers.")
                    TranslationApiFormat.MLKIT_OFFLINE ->
                        if (activeLocalProseSpec != null) {
                            s.t(
                                "Modelo local activo: ${activeLocalProseSpec.displayName} (sin internet ni API, con respaldo automático ${if (localProseAutoFallback) "activo" else "desactivado"}).",
                                "Active local model: ${activeLocalProseSpec.displayName} (offline & no API, auto-fallback ${if (localProseAutoFallback) "enabled" else "disabled"})."
                            )
                        } else {
                            s.t(
                                "Traducción sin internet en el dispositivo. Usa ML Kit (instantáneo) o descarga abajo un modelo abierto de prosa para mejorar la calidad.",
                                "Offline on-device translation. Uses ML Kit (instant) or download an open prose model below for higher quality."
                            )
                        }
                    TranslationApiFormat.FREE_BUILTIN ->
                        s.t("Opción sencilla sin claves ni cuentas (requiere internet).", "Simple option without keys or accounts (requires internet).")
                    else -> s.t("Proveedor personalizado activo: ${bookProvider.name}.", "Active custom provider: ${bookProvider.name}.")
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
                    Text(s.t("Configurar clave API de Gemini", "Configure Gemini API key"), color = kuro.accent)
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
                        Text(s.t("Motores activos y modelos", "Active engines & models"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        Text(
                            text = s.t("Manga: ${mangaProvider.name}\nLibros: ${bookProvider.name}", "Manga: ${mangaProvider.name}\nBooks: ${bookProvider.name}"),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    TextButton(onClick = { showApiHelp = !showApiHelp }) {
                        Icon(Icons.Default.HelpOutline, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.t("¿Qué es una API?", "What is an API?"), color = kuro.accent)
                    }
                }

                if (showApiHelp) {
                    Text(
                        text = s.t(
                            "Una API conecta Kuro con un proveedor externo (OpenAI, Gemini o cualquier endpoint compatible) mediante tu propia clave cifrada en Android Keystore. Escribe manualmente el identificador exacto del modelo si tu proveedor requiere uno.",
                            "An API connects Kuro to an external provider (OpenAI, Gemini, or any compatible endpoint) using your own key encrypted in Android Keystore. Enter the exact model identifier manually if required."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                }

                if (!mangaProvider.isBuiltIn || mangaProvider.requiresManualModelId) {
                    OutlinedTextField(
                        value = mangaModelOverrideDraft,
                        onValueChange = {
                            mangaModelOverrideDraft = it
                            onUpdateSettings { st ->
                                st.copy(readerSettings = st.readerSettings.copy(mangaTranslationModelOverride = it.trim()))
                            }
                        },
                        label = { Text(s.t("Modelo manual para Manga (opcional)", "Manual Manga model (optional)")) },
                        placeholder = { Text(mangaProvider.modelId.ifBlank { s.t("Ej: gpt-4o-mini o gemini-2.5-flash", "e.g. gpt-4o-mini or gemini-2.5-flash") }) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_manga_manual_model_input")
                    )
                }

                if (!bookProvider.isBuiltIn || bookProvider.requiresManualModelId) {
                    OutlinedTextField(
                        value = bookModelOverrideDraft,
                        onValueChange = {
                            bookModelOverrideDraft = it
                            onUpdateSettings { st ->
                                st.copy(bookTranslationModelOverride = it.trim())
                            }
                        },
                        label = { Text(s.t("Modelo manual para Libros (opcional)", "Manual Book model (optional)")) },
                        placeholder = { Text(bookProvider.modelId.ifBlank { s.t("Ej: gpt-4o-mini o deepseek-chat", "e.g. gpt-4o-mini or deepseek-chat") }) },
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
                    Text(s.t("Gestionar proveedores y APIs externas", "Manage providers & external APIs"), maxLines = 1, softWrap = false)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        val subcardGlassActive = LocalLiquidGlassActive.current
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (subcardGlassActive) {
                        Modifier.liquidGlassSurface(
                            active = true,
                            shape = RoundedCornerShape(16.dp),
                            tintColor = kuro.bgElevated,
                            borderHighlight = Color.White,
                            borderLowlight = kuro.border,
                            cornerRadius = 16.dp,
                            accentGlow = kuro.infoAccent,
                            isDark = kuro.isDark
                        )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                    }
                )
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
                            text = s.t("Traducción sin conexión (prosa y ML Kit)", "Offline translation (prose & ML Kit)"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = if (readyProseCount > 0 || downloadedCount > 0) {
                                s.t("$readyProseCount modelo(s) de prosa · $downloadedCount idioma(s) ML Kit", "$readyProseCount prose model(s) · $downloadedCount ML Kit language(s)")
                            } else {
                                s.t("Descarga modelos de prosa abiertos o idiomas ML Kit (sin API)", "Download open prose models or ML Kit languages (no API)")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }
                Icon(
                    if (showOfflineModels) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (showOfflineModels) s.t("Ocultar modelos", "Hide models") else s.t("Mostrar modelos", "Show models"),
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
                                val label = LocalProseModelCatalog.findById(id)?.shortName ?: s.t("ML Kit nativo", "Native ML Kit")
                                onShowMessage(s.t("Motor local activo: $label", "Active local engine: $label"))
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
                                        onShowMessage(s.t("Modelo eliminado (${LocalProseModelCatalog.formatSizeEs(freed)} liberados)", "Model deleted (${LocalProseModelCatalog.formatSizeEs(freed)} freed)"))
                                    },
                                    onFailure = { err ->
                                        onShowMessage(err.message ?: s.t("Error eliminando modelo de prosa", "Error deleting prose model"))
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
                                    onShowMessage(err.message ?: s.t("Error descargando modelo de idioma", "Error downloading language model"))
                                }
                            }
                        },
                        onDelete = { code ->
                            scope.launch {
                                MlKitLocalTranslationManager.deleteLanguageModel(code).onFailure { err ->
                                    onShowMessage(err.message ?: s.t("Error eliminando modelo de idioma", "Error deleting language model"))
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
                .then(
                    if (subcardGlassActive) {
                        Modifier.liquidGlassSurface(
                            active = true,
                            shape = RoundedCornerShape(16.dp),
                            tintColor = kuro.bgElevated,
                            borderHighlight = Color.White,
                            borderLowlight = kuro.border,
                            cornerRadius = 16.dp,
                            accentGlow = kuro.infoAccent,
                            isDark = kuro.isDark
                        )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                    }
                )
                .padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = s.t("Caché de traducciones de libros", "Book translation cache"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary
                )
                val stats = cacheStats
                Text(
                    text = if (stats == null) {
                        s.t("Calculando uso en disco...", "Calculating disk usage...")
                    } else {
                        val base = s.t(
                            "${stats.entryCount} bloques · ${BookTranslationCoordinator.formatBytesEs(stats.totalBytes)}",
                            "${stats.entryCount} blocks · ${BookTranslationCoordinator.formatBytesEs(stats.totalBytes)}"
                        )
                        if (stats.resumableJobCount > 0) {
                            s.t("$base · ${stats.resumableJobCount} pendiente(s)", "$base · ${stats.resumableJobCount} pending")
                        } else base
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
                        onShowMessage(s.t("Caché de traducciones de libros limpiada", "Book translation cache cleared"))
                    }
                },
                enabled = (cacheStats?.entryCount ?: 0) > 0,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.CleaningServices, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(s.t("Limpiar", "Clear"), color = kuro.textPrimary, style = MaterialTheme.typography.labelSmall)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
        Spacer(modifier = Modifier.height(12.dp))
        Text(s.t("Traductor de documentos web", "Web document translator"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DocumentTranslationProvider.entries.forEach { provider ->
                SettingsHairlineOption(
                    label = provider.localizedLabel(s),
                    selected = selectedWebProvider == provider,
                    onClick = {
                        onUpdateSettings { it.copy(translatorProviderId = provider.id) }
                        onShowMessage(s.t("Traductor predeterminado: ${provider.localizedLabel(s)}", "Default translator: ${provider.localizedLabel(s)}"))
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = selectedWebProvider.localizedDesc(s),
            style = MaterialTheme.typography.bodySmall,
            color = kuro.textMuted
        )

        Spacer(modifier = Modifier.height(12.dp))
        Text(s.t("Idioma de destino predeterminado", "Default target language"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { lang ->
                SettingsHairlineOption(
                    label = lang.localizedLabel(s),
                    selected = settings.webTranslationTargetLang == lang.code,
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                webTranslationTargetLang = lang.code,
                                bookTranslationTargetLang = lang.code,
                                readerSettings = it.readerSettings.copy(mangaTranslationTargetLang = lang.code)
                            )
                        }
                    }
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
            .clip(RoundedCornerShape(10.dp))
            .background(kuro.bgElevated)
            .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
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
            modifier = Modifier.heightIn(min = 44.dp)
        ) {
            Text(buttonText, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun SettingsHairlineOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    monospace: Boolean = false
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
            .border(0.75.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontFamily = if (monospace) KuroMonoFont else null,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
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
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = if (liquidGlassActive) kuro.accent.copy(alpha = 0.82f) else kuro.accent,
                checkedBorderColor = if (liquidGlassActive) Color.White.copy(alpha = 0.65f) else Color.Transparent,
                uncheckedThumbColor = if (liquidGlassActive) Color.White.copy(alpha = 0.92f) else kuro.textSecondary,
                uncheckedTrackColor = if (liquidGlassActive) kuro.bgElevated.copy(alpha = 0.50f) else kuro.bgElevated,
                uncheckedBorderColor = if (liquidGlassActive) Color.White.copy(alpha = 0.34f) else kuro.border
            )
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
