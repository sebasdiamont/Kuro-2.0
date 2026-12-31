package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import com.example.ui.components.VibeAmbientBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import com.example.ui.components.LiquidGlassBox
import com.example.ui.components.LocalInsideLiquidGlassBackdrop
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassActive
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.vibeNavTransitionSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import android.webkit.CookieManager
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupExportFormat
import com.example.data.model.BackupScope
import com.example.data.model.CrawlTargetType
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.MangaItem
import com.example.data.model.PrivateContentType
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.data.video.VideoDownloadForegroundService
import com.example.data.web.BraveShieldsEngine
import com.example.data.web.HiddenWebViewHost
import com.example.data.gen.GeneratedImageStore
import com.example.data.web.KuroDownloadWorker
import com.example.ui.KuroViewModel
import com.example.ui.NavTab
import com.example.ui.components.HeaderAndFilters
import com.example.ui.components.KuroBottomNavigationBar
import com.example.ui.components.KuroNavigationRail
import com.example.ui.components.MangaCoverImage
import com.example.ui.screens.HomeRecentPhoto
import com.example.ui.modals.AddToCollectionModal
import com.example.ui.modals.AudiobookPlayerSheet
import com.example.ui.modals.AutoChapterCrawlerModal
import com.example.ui.modals.AutoMangaPipelineModal
import com.example.ui.modals.AutoNovelPipelineModal
import com.example.ui.modals.BackgroundTaskMiniBanner
import com.example.ui.modals.BackgroundTasksModal
import com.example.ui.modals.ChapterDownloadMonitorSheet
import com.example.ui.modals.ChapterManagerModal
import com.example.ui.modals.VideoDownloaderModal
import com.example.ui.modals.CrawlExtractionReportDialog
import com.example.ui.modals.DeleteMangaModal
import com.example.ui.modals.EditMetadataModal
import com.example.ui.modals.ImportModal
import com.example.ui.modals.InAppTranslationPortalDialog
import com.example.ui.modals.LibraryEnhancerModal
import com.example.ui.modals.LibraryTranslateModal
import com.example.ui.modals.MangaDetailsModal
import com.example.ui.modals.MusicMiniPlayerBar
import com.example.ui.modals.MusicPlayerSheet
import com.example.ui.modals.WebCaptureFinalizeDialog
import com.example.ui.modals.WebCaptureRetryDialog
import com.example.ui.modals.WebNovelCaptureModal
import com.example.ui.modals.WebTextEditorModal
import com.example.ui.aichat.AiChatViewModel
import com.example.ui.aichat.AiStudioHubScreen
import com.example.ui.editor.VideoEditorScreen
import com.example.ui.gen.GenViewModel
import com.example.ui.reader.EpubReaderScreen
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.VideoPlayerScreen
import com.example.ui.screens.BackupProgressAndResultDialogs
import com.example.ui.screens.CollectionsScreen
import com.example.ui.screens.DiagnosticsModal
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PrivateVaultScreen
import com.example.ui.screens.RestorePreviewModal
import com.example.ui.screens.SeriesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WebBrowserScreen
import com.example.ui.screens.createPersistentKuroWebHolder
import com.example.ui.theme.KuroTheme
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var pendingLaunchTab by mutableStateOf<NavTab?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HiddenWebViewHost.attachActivity(this)
        if (intent?.getStringExtra(KuroDownloadWorker.EXTRA_OPEN_TAB) == KuroDownloadWorker.TAB_DOWNLOADS) {
            pendingLaunchTab = NavTab.DOWNLOADS
        }
        enableEdgeToEdge()
        setContent {
            val widthSizeClass = calculateWindowSizeClass(this).widthSizeClass
            KuroLibraryApp(
                widthSizeClass = widthSizeClass,
                pendingLaunchTab = pendingLaunchTab,
                onConsumeLaunchTab = { pendingLaunchTab = null }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        HiddenWebViewHost.attachActivity(this)
    }

    override fun onDestroy() {
        HiddenWebViewHost.detachActivity(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra(KuroDownloadWorker.EXTRA_OPEN_TAB) == KuroDownloadWorker.TAB_DOWNLOADS) {
            pendingLaunchTab = NavTab.DOWNLOADS
        }
    }
}

@Composable
fun KuroLibraryApp(
    widthSizeClass: WindowWidthSizeClass,
    pendingLaunchTab: NavTab? = null,
    onConsumeLaunchTab: () -> Unit = {},
    viewModel: KuroViewModel = viewModel(),
    genViewModel: GenViewModel = viewModel(),
    aiChatViewModel: AiChatViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val mangas by viewModel.mangas.collectAsStateWithLifecycle()
    val filteredMangas by viewModel.filteredMangas.collectAsStateWithLifecycle()
    val seriesList by viewModel.seriesList.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offlineStatuses by viewModel.offlineStatuses.collectAsStateWithLifecycle()
    val activeDownloadsCount by viewModel.activeDownloadsCount.collectAsStateWithLifecycle()
    val pausedDownloadsCount by viewModel.pausedDownloadsCount.collectAsStateWithLifecycle()
    val mangaAutoPilotState by viewModel.mangaAutoPilotState.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val videoFolders by viewModel.videoFolders.collectAsStateWithLifecycle()
    val vaultConfigured by viewModel.vaultConfigured.collectAsStateWithLifecycle()
    val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val vaultFolders by viewModel.vaultFolders.collectAsStateWithLifecycle()
    val enhancerState by viewModel.enhancerState.collectAsStateWithLifecycle()
    val accountState by viewModel.accountState.collectAsStateWithLifecycle()
    val accountBusy by viewModel.accountBusy.collectAsStateWithLifecycle()
    val accountAuthError by viewModel.accountAuthError.collectAsStateWithLifecycle()
    val musicTracks by viewModel.musicTracks.collectAsStateWithLifecycle()
    val musicPlaylists by viewModel.musicPlaylists.collectAsStateWithLifecycle()
    val musicLyricsTrackIds by viewModel.musicLyricsTrackIds.collectAsStateWithLifecycle()
    val musicPlayerState by viewModel.musicPlayerState.collectAsStateWithLifecycle()
    val musicDownloadQueue by viewModel.musicDownloadQueue.collectAsStateWithLifecycle()
    val musicSearchUiState by viewModel.musicSearchUiState.collectAsStateWithLifecycle()
    val musicLyricsUiState by viewModel.musicLyricsUiState.collectAsStateWithLifecycle()
    val kuroMusicTab by viewModel.kuroMusicTab.collectAsStateWithLifecycle()
    val musicHomeUiState by viewModel.musicHomeUiState.collectAsStateWithLifecycle()
    val musicExploreUiState by viewModel.musicExploreUiState.collectAsStateWithLifecycle()
    val musicDetailUiState by viewModel.musicDetailUiState.collectAsStateWithLifecycle()
    val musicSearchHistory by viewModel.musicSearchHistory.collectAsStateWithLifecycle()
    val genUiState by genViewModel.uiState.collectAsStateWithLifecycle()
    val incompleteMangaIds = remember(offlineStatuses) {
        offlineStatuses.filterValues { !it.isComplete }.keys
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val homeRecentPhotos = remember(genUiState.history, context) {
        genUiState.history.mapNotNull { rec ->
            val file = GeneratedImageStore.imageFileFor(context, rec)
            if (file.exists()) {
                HomeRecentPhoto(
                    id = rec.id,
                    title = rec.positivePrompt.trim().take(48),
                    filePath = file.absolutePath,
                    timestamp = rec.createdAtMs
                )
            } else {
                null
            }
        }
    }
    val webScope = rememberCoroutineScope()
    val webHolder = remember(context) { createPersistentKuroWebHolder(context, webScope) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(pendingLaunchTab) {
        if (pendingLaunchTab != null) {
            viewModel.navigateToTab(pendingLaunchTab)
            onConsumeLaunchTab()
        }
    }

    DisposableEffect(lifecycleOwner, webHolder) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                webHolder.peekWebView()?.let { liveWebView ->
                    webScope.launch(Dispatchers.IO) {
                        runCatching { CookieManager.getInstance().flush() }
                    }
                    if (uiState.webCurrentUrl != null) {
                        viewModel.saveWebScrollY(liveWebView.scrollY)
                    }
                }
            }
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(
        settings.webAutoClearCacheEnabled,
        settings.webAutoClearCacheIntervalMinutes,
        settings.webAutoClearCacheKeepLogins
    ) {
        if (!settings.webAutoClearCacheEnabled) return@LaunchedEffect
        val intervalMs = settings.webAutoClearCacheIntervalMinutes.coerceIn(1, 1440) * 60_000L
        while (isActive) {
            delay(intervalMs)
            webHolder.clearAllWebCaches(includeDiskFiles = true)
            viewModel.clearWebCacheScheduled(
                webView = webHolder.peekWebView(),
                keepLogins = settings.webAutoClearCacheKeepLogins,
                silent = true
            )
        }
    }

    LaunchedEffect(settings.braveShieldsEnabled) {
        withContext(Dispatchers.IO) {
            runCatching { BraveShieldsEngine.ensureInitializedFromDisk(context) }
        }
        if (settings.braveShieldsEnabled) {
            BraveShieldsEngine.syncFilterListsIfNeeded(context, force = false)
        }
    }

    DisposableEffect(webHolder) {
        onDispose {
            if (webHolder.peekWebView() != null) {
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { CookieManager.getInstance().flush() }
                }
            }
            runCatching {
                webHolder.destroyAll()
            }
        }
    }

    // Pending SAF action parameters
    var pendingImportStrategy by remember { mutableStateOf(StorageType.INTERNAL) }
    var pendingCoverManga by remember { mutableStateOf<MangaItem?>(null) }
    var showMangaCoverPicker by remember { mutableStateOf<MangaItem?>(null) }
    var pendingConvertMangaId by remember { mutableStateOf<String?>(null) }
    var pendingJsonBackupSpec by remember { mutableStateOf<Pair<BackupScope, BackupCustomOptions>?>(null) }
    var pendingSelectiveExport by remember { mutableStateOf<Pair<Set<String>, BackupExportFormat>?>(null) }

    val externalBookTranslateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importExternalBookForTranslation(uri)
        }
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.importUris(uris, pendingImportStrategy)
        }
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            viewModel.importFolderUri(treeUri, pendingImportStrategy)
        }
    }

    val relinkFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val targetId = uiState.relinkTargetMangaId
        if (uri != null && targetId != null) {
            viewModel.relinkReferenceFile(targetId, uri)
        } else {
            viewModel.setRelinkTarget(null)
        }
    }

    val convertInternalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val targetId = pendingConvertMangaId
        if (uri != null && targetId != null) {
            viewModel.convertReferenceToInternal(targetId, uri)
        }
        pendingConvertMangaId = null
    }

    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val target = pendingCoverManga
        if (uri != null && target != null) {
            viewModel.updateCoverFromUri(target, uri)
        }
        pendingCoverManga = null
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val spec = pendingJsonBackupSpec
        if (uri != null && spec != null) {
            viewModel.exportJsonBackup(uri, spec.first, spec.second)
        }
        pendingJsonBackupSpec = null
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportZipBackup(uri)
        }
    }

    val exportKuroBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        val spec = pendingSelectiveExport
        if (uri != null && spec != null) {
            viewModel.exportSelectiveSingle(uri, spec.first, BackupExportFormat.KUROBACKUP)
        }
        pendingSelectiveExport = null
    }

    val exportSelectiveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val spec = pendingSelectiveExport
        if (uri != null && spec != null) {
            viewModel.exportSelectiveSingle(uri, spec.first, BackupExportFormat.ZIP)
        }
        pendingSelectiveExport = null
    }

    val exportSinglePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val spec = pendingSelectiveExport
        if (uri != null && spec != null) {
            viewModel.exportSelectiveSingle(uri, spec.first, BackupExportFormat.PDF)
        }
        pendingSelectiveExport = null
    }

    val exportSingleEpubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/epub+zip")
    ) { uri: Uri? ->
        val spec = pendingSelectiveExport
        if (uri != null && spec != null) {
            viewModel.exportSelectiveSingle(uri, spec.first, BackupExportFormat.EPUB)
        }
        pendingSelectiveExport = null
    }

    val exportMultiTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        val spec = pendingSelectiveExport
        if (treeUri != null && spec != null) {
            viewModel.exportSelectiveTree(treeUri, spec.first, spec.second)
        }
        pendingSelectiveExport = null
    }

    val inspectRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.inspectRestoreFile(uri)
        }
    }

    LaunchedEffect(uiState.snackbarMessage, uiState.snackbarActionLabel) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            val actionLabel = uiState.snackbarActionLabel
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoLastAction()
            }
            viewModel.consumeSnackbar()
        }
    }

    val shouldInterceptBack = uiState.activeVideo != null ||
        (uiState.activeReaderManga != null && !uiState.isReaderMinimized) ||
        uiState.showAudiobookSheet ||
        uiState.showMusicPlayerSheet ||
        uiState.activeChapterMonitorTaskId != null ||
        uiState.showBackgroundTasksModal ||
        uiState.crawlExtractionReport != null ||
        uiState.webCaptureRetryManga != null ||
        uiState.autoCrawlDraft != null ||
        uiState.webTextEditorPayload != null ||
        uiState.webNovelDraft != null ||
        uiState.showCbzProgressModal ||
        uiState.showStagedMangaReviewDialog ||
        uiState.webCaptureDraft != null ||
        uiState.selectedDetailsMangaId != null ||
        uiState.isImportOpen ||
        uiState.editingMangaId != null ||
        uiState.collectionTargetMangaId != null ||
        uiState.deleteTargetMangaId != null ||
        uiState.chapterManagerMangaId != null ||
        enhancerState.isOpen ||
        uiState.translateTargetMangaId != null ||
        uiState.diagnosticsReport != null ||
        uiState.pendingRestoreInspection != null ||
        uiState.selectedSeriesId != null ||
        uiState.selectedCollectionId != null ||
        uiState.currentTab != NavTab.HOME

    BackHandler(enabled = shouldInterceptBack) {
        viewModel.handleBackPressed()
    }

    KuroTheme(settings = settings) {
        val kuro = LocalKuroColors.current
        val kuroStrings = LocalKuroStrings.current
        val activeReader = uiState.activeReaderManga

        if (uiState.isLoading) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(kuro.bgBase)
            ) {
                CircularProgressIndicator(color = kuro.accent)
            }
            return@KuroTheme
        }

        val liquidGlassActive = rememberLiquidGlassActive(settings.liquidGlassEnabled)
        if (uiState.showOnboarding) {
            CompositionLocalProvider(LocalLiquidGlassActive provides liquidGlassActive) {
                OnboardingScreen(
                    currentLanguagePref = settings.language,
                    onSelectLanguage = { lang -> viewModel.updateSettings { it.copy(language = lang) } },
                    currentAiMaxRamMb = settings.aiMaxRamMb,
                    onSelectAiMaxRamMb = { ramMb -> viewModel.updateSettings { it.copy(aiMaxRamMb = ramMb) } },
                    aiModelStates = enhancerState.modelStates,
                    downloadingAiModelId = enhancerState.downloadingModelId,
                    onDownloadAiModel = viewModel::downloadAiModel,
                    onCancelAiModelDownload = viewModel::cancelAiModelDownload,
                    onDeleteAiModel = viewModel::deleteAiModel,
                    accountState = accountState,
                    accountBusy = accountBusy,
                    accountAuthError = accountAuthError,
                    onClearAccountAuthError = viewModel::clearAccountAuthError,
                    onSignInOrCreateAccount = viewModel::signInOrCreateAccount,
                    onSwitchAccount = viewModel::switchSavedAccount,
                    onVerifySignInCode = viewModel::verifySignInCode,
                    onResendSignInCode = viewModel::resendSignInCode,
                    onCancelPendingSignIn = viewModel::cancelPendingSignIn,
                    onSignOutAccount = viewModel::signOutAccount,
                    onDeleteAccount = viewModel::deleteActiveAccount,
                    onUpdateAccountSyncPrefs = viewModel::updateAccountSyncPrefs,
                    onSyncAccountNow = viewModel::syncAccountNow,
                    onLinkAccountSyncFolder = viewModel::linkAccountSyncFolder,
                    onUnlinkAccountSyncFolder = viewModel::unlinkAccountSyncFolder,
                    onExportAccountSnapshot = viewModel::exportAccountSnapshot,
                    onImportAccountSnapshot = viewModel::importAccountSnapshot,
                    onSaveAccountVerificationEndpoint = viewModel::saveAccountVerificationEndpoint,
                    onFinish = viewModel::completeOnboarding
                )
            }
            return@KuroTheme
        }

        val useNavRail = widthSizeClass != WindowWidthSizeClass.Compact
        var hasVisitedWebTab by remember { mutableStateOf(uiState.currentTab == NavTab.WEB) }
        LaunchedEffect(uiState.currentTab) {
            if (uiState.currentTab == NavTab.WEB) {
                hasVisitedWebTab = true
            }
        }
        val isWebVisible = uiState.currentTab == NavTab.WEB &&
            (activeReader == null || uiState.isReaderMinimized)
        LaunchedEffect(isWebVisible, uiState.activeWebTabId) {
            webHolder.setPoolVisibility(isWebVisible)
        }
        val glassBackdropState = rememberLiquidGlassBackdropState()
        val glassSceneActive = liquidGlassActive && uiState.currentTab != NavTab.WEB
        val useFloatingGlassDock = glassSceneActive && !useNavRail
        val showMusicMiniPlayer = musicPlayerState.currentTrack != null &&
            !musicPlayerState.isMiniPlayerDismissed &&
            !uiState.showMusicPlayerSheet &&
            uiState.activeVideo == null &&
            (activeReader == null || uiState.isReaderMinimized)
        val density = LocalDensity.current
        val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        var measuredDockHeightPx by remember { mutableIntStateOf(0) }
        val fallbackDockHeightDp = (if (showMusicMiniPlayer) 152.dp else 88.dp) + navBarBottomDp
        val floatingDockBottomPad = if (useFloatingGlassDock) {
            if (measuredDockHeightPx > 0) with(density) { measuredDockHeightPx.toDp() } else fallbackDockHeightDp
        } else {
            0.dp
        }
        LaunchedEffect(glassSceneActive) {
            glassBackdropState.canSample = glassSceneActive
        }
        CompositionLocalProvider(
            LocalLiquidGlassActive provides liquidGlassActive,
            LocalLiquidGlassBackdrop provides (if (glassSceneActive) glassBackdropState else null),
            LocalFloatingGlassDockBottomPadding provides floatingDockBottomPad
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            if (glassSceneActive) {
                VibeAmbientBackdrop(
                    intensity = 0.78f,
                    phaseShift = uiState.currentTab.ordinal * 0.7f,
                    showGrid = true
                )
            }
            Scaffold(
                containerColor = if (glassSceneActive) Color.Transparent else kuro.bgBase,
                contentWindowInsets = if (useFloatingGlassDock) {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                } else {
                    WindowInsets.safeDrawing
                },
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(bottom = if (useFloatingGlassDock) floatingDockBottomPad + 8.dp else 0.dp)
                    ) { data ->
                        if (liquidGlassActive) {
                            LiquidGlassBox(
                                shape = RoundedCornerShape(18.dp),
                                cornerRadius = 18.dp,
                                tintColor = kuro.bgElevated,
                                blurRadius = 22.dp,
                                refractionPx = 14f,
                                dispersionPx = 2.0f,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Snackbar(
                                    snackbarData = data,
                                    shape = RoundedCornerShape(18.dp),
                                    containerColor = Color.Transparent,
                                    contentColor = kuro.textPrimary,
                                    actionColor = kuro.accent
                                )
                            }
                        } else {
                            Snackbar(
                                snackbarData = data,
                                shape = RoundedCornerShape(10.dp),
                                containerColor = kuro.bgElevated,
                                contentColor = kuro.textPrimary,
                                actionColor = kuro.accent
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!useNavRail && !useFloatingGlassDock) {
                        KuroBottomNavigationBar(
                            currentTab = uiState.currentTab,
                            onSelectTab = viewModel::navigateToTab
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        CompositionLocalProvider(LocalInsideLiquidGlassBackdrop provides true) {
                            KuroNavigationRail(
                                currentTab = uiState.currentTab,
                                currentShelf = uiState.libraryMediaShelf,
                                activeDownloadsCount = activeDownloadsCount,
                                onSelectTab = viewModel::navigateToTab,
                                onSelectShelf = { shelf ->
                                    viewModel.setLibraryMediaShelf(shelf)
                                    viewModel.navigateToTab(NavTab.LIBRARY)
                                }
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .then(if (glassSceneActive) Modifier else Modifier.background(kuro.bgBase))
                    ) {
                        if (uiState.currentTab !in setOf(NavTab.WEB, NavTab.MULTIMEDIA, NavTab.EDITOR, NavTab.PRIVATE, NavTab.AI_GENERATOR)) {
                            CompositionLocalProvider(LocalInsideLiquidGlassBackdrop provides true) {
                                HeaderAndFilters(
                                    currentTab = uiState.currentTab,
                                    totalCount = mangas.size,
                                    searchQuery = uiState.searchQuery,
                                    onSearchChange = viewModel::setSearchQuery,
                                    showFilters = uiState.showFilters,
                                    onToggleFilters = viewModel::toggleFiltersVisible,
                                    formatFilter = uiState.formatFilter,
                                    onFormatFilterChange = viewModel::setFormatFilter,
                                    statusFilter = uiState.statusFilter,
                                    onStatusFilterChange = viewModel::setStatusFilter,
                                    storageFilter = uiState.storageFilter,
                                    onStorageFilterChange = viewModel::setStorageFilter,
                                    sortBy = settings.sortBy,
                                    onSortChange = viewModel::setSortOption,
                                    viewMode = settings.libraryViewMode,
                                    onViewModeChange = viewModel::setViewMode,
                                    onOpenImport = { viewModel.openImportModal() },
                                    onClearFilters = viewModel::clearFilters,
                                    libraryShelf = uiState.libraryMediaShelf,
                                    activeDownloadsCount = activeDownloadsCount,
                                    onNavigateTab = viewModel::navigateToTab,
                                    onBack = { viewModel.handleBackPressed() }
                                )
                            }
                        }

                        if (activeReader != null && uiState.isReaderMinimized) {
                            val bannerShape = RoundedCornerShape(if (liquidGlassActive) 16.dp else 10.dp)
                            val bannerContent: @Composable () -> Unit = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                        contentDescription = null,
                                        tint = kuro.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeReader.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (kuroStrings.isEnglish) {
                                                "Page ${activeReader.currentPage}/${activeReader.pageCount.coerceAtLeast(1)} · Tap to resume"
                                            } else {
                                                "Pág. ${activeReader.currentPage}/${activeReader.pageCount.coerceAtLeast(1)} · Toca para reanudar"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.restoreMinimizedReader() },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("minimized_reader_resume")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, if (kuroStrings.isEnglish) "Resume reading" else "Reanudar lectura", tint = kuro.accent, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        onClick = { viewModel.closeReader(activeReader.currentPage) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("minimized_reader_close")
                                    ) {
                                        Icon(Icons.Default.Close, if (kuroStrings.isEnglish) "Close reader" else "Cerrar lector", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            if (liquidGlassActive) {
                                CompositionLocalProvider(LocalInsideLiquidGlassBackdrop provides true) {
                                    LiquidGlassBox(
                                        shape = bannerShape,
                                        cornerRadius = 16.dp,
                                        tintColor = kuro.bgSurface,
                                        borderHighlight = Color.White,
                                        borderLowlight = kuro.accent.copy(alpha = 0.35f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .clickable { viewModel.restoreMinimizedReader() }
                                            .testTag("minimized_reader_banner")
                                    ) {
                                        bannerContent()
                                    }
                                }
                            } else {
                                Surface(
                                    color = kuro.bgSurface,
                                    shape = bannerShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), bannerShape)
                                        .clip(bannerShape)
                                        .clickable { viewModel.restoreMinimizedReader() }
                                        .testTag("minimized_reader_banner")
                                ) {
                                    bannerContent()
                                }
                            }
                        }

                        MinimizedProcessBannersHost(viewModel = viewModel)

                        if (uiState.isLoading) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                CircularProgressIndicator(color = kuro.accent)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .liquidGlassBackdropSource(glassBackdropState, active = glassSceneActive)
                                    .then(if (glassSceneActive) Modifier else Modifier.background(kuro.bgBase))
                            ) {
                                if (uiState.currentTab != NavTab.WEB) {
                                    if (glassSceneActive) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(kuro.bgBase)
                                        ) {
                                            VibeAmbientBackdrop(
                                                intensity = 0.80f,
                                                phaseShift = uiState.currentTab.ordinal * 0.7f,
                                                showGrid = true
                                            )
                                        }
                                    } else {
                                        VibeAmbientBackdrop(
                                            intensity = 0.72f,
                                            phaseShift = uiState.currentTab.ordinal * 0.7f,
                                            showGrid = true
                                        )
                                    }
                                }
                                if (hasVisitedWebTab) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(if (uiState.currentTab == NavTab.WEB) 1f else 0f)
                                            .alpha(if (uiState.currentTab == NavTab.WEB) 1f else 0f)
                                    ) {
                                        WebBrowserScreen(
                                            webHolder = webHolder,
                                            currentUrl = uiState.webCurrentUrl,
                                            pendingRestoreScrollY = uiState.pendingWebRestoreScrollY,
                                            settings = settings,
                                            adGuardBlockedCount = uiState.adGuardBlockedCount,
                                            stagedWebChaptersCount = uiState.stagedWebChapters.size,
                                            stagedWebPagesCount = uiState.stagedWebChapters.sumOf { ch -> ch.images.count { it.selected } },
                                            stagedMangaTitle = uiState.stagedMangaTitle,
                                            stagedNovelChaptersCount = uiState.stagedNovelChapters.size,
                                            stagedNovelTitle = uiState.stagedNovelTitle,
                                            onOpenUrl = viewModel::openWebUrl,
                                            onSyncActiveUrl = viewModel::syncActiveWebUrl,
                                            onSaveWebScrollY = viewModel::saveWebScrollY,
                                            onConsumeRestoreScrollY = viewModel::consumeWebRestoreScrollY,
                                            onClearWebCookies = { viewModel.clearWebCookiesAndSession(webHolder.peekWebView()) },
                                            onClearWebCacheOnly = {
                                                webHolder.clearAllWebCaches(includeDiskFiles = true)
                                                viewModel.clearWebCacheScheduled(
                                                    webView = webHolder.peekWebView(),
                                                    keepLogins = true,
                                                    silent = false
                                                )
                                            },
                                            onUpdateSettings = viewModel::updateSettings,
                                            onToggleBookmark = viewModel::toggleWebBookmark,
                                            onAddBookmarkWithFolder = viewModel::addWebBookmarkWithFolder,
                                            onEditBookmark = viewModel::editWebBookmark,
                                            onBatchAssignBookmarkFolder = viewModel::batchAssignBookmarkFolder,
                                            onBatchDeleteBookmarks = viewModel::batchDeleteWebBookmarks,
                                            onDeleteBookmarkById = viewModel::deleteWebBookmark,
                                            onRecordHistory = viewModel::recordWebHistory,
                                            onDeleteHistoryItem = viewModel::deleteWebHistoryItem,
                                            onClearHistory = viewModel::clearWebHistory,
                                            onSaveOrUpdatePage = viewModel::saveOrUpdateWebPage,
                                            onDeleteSavedPage = viewModel::deleteSavedWebPage,
                                            onMoveSavedPage = viewModel::moveSavedWebPage,
                                            onIncrementBlocked = viewModel::incrementAdGuardBlocked,
                                            onIncrementBlockedBatch = viewModel::incrementAdGuardBlockedBatch,
                                            onResetBlocked = viewModel::resetAdGuardBlocked,
                                            onImagesCaptured = viewModel::openWebCaptureDraft,
                                            onNovelCaptured = viewModel::openWebNovelDraft,
                                            onOpenNovelInTextEditor = { draft ->
                                                viewModel.openWebTextEditorFromNovelDraft(
                                                    draft = draft,
                                                    title = draft.title,
                                                    author = draft.author,
                                                    summary = draft.summary,
                                                    seriesId = null,
                                                    chapters = draft.chapters
                                                )
                                            },
                                            onTranslatePageToEditor = viewModel::translateAndOpenTextEditor,
                                            onChaptersDiscovered = viewModel::openAutoChapterCrawler,
                                            onFinalizeStagedManga = viewModel::finalizeStagedWebManga,
                                            onOpenStagedMangaReview = viewModel::openStagedMangaReview,
                                            onDiscardStagedManga = viewModel::clearStagedWebChapters,
                                            onFinalizeStagedNovel = viewModel::finalizeStagedNovelEpub,
                                            onDiscardStagedNovel = viewModel::clearStagedNovelChapters,
                                            onShowMessage = viewModel::showSnackbar,
                                            webTabs = uiState.webTabs,
                                            activeWebTabId = uiState.activeWebTabId,
                                            onNewTab = viewModel::openNewWebTab,
                                            onSwitchTab = viewModel::switchWebTab,
                                            onCloseTab = viewModel::closeWebTab,
                                            onCloseAllTabs = viewModel::closeAllWebTabs,
                                            onUpdateTabMeta = viewModel::updateActiveWebTabMeta,
                                            activeBackgroundTasksCount = activeDownloadsCount,
                                            onOpenBackgroundTasks = viewModel::openBackgroundTasksModal,
                                            onOpenDownloadsTab = { viewModel.navigateToTab(NavTab.DOWNLOADS) },
                                            onOpenAutoNovelPipeline = { url -> viewModel.openAutoNovelPipelineModal(url) },
                                            onOpenAutoMangaPipeline = { url ->
                                                viewModel.openAutoMangaPipelineModal(
                                                    initialUrl = url,
                                                    autoAnalyze = url.isNotBlank()
                                                )
                                            },
                                            onVideosCaptured = { pageUrl, pageTitle, detectedVideos ->
                                                viewModel.openWebVideoDownloader(pageUrl, pageTitle, detectedVideos)
                                            },
                                            onDownloadSelectedWebVideos = viewModel::startBatchWebVideoDownload,
                                            onCancelSelectedWebVideos = viewModel::cancelBatchWebVideoDownload,
                                            onImportDownloadedFile = viewModel::importExternalDownloadedFile,
                                            onStartBackgroundWebDownload = viewModel::startExternalWebDownloadInBackground,
                                            autoPilotState = mangaAutoPilotState,
                                            onAutoPilotStatus = viewModel::updateMangaAutoPilotStatus,
                                            onAutoPilotStepUpdate = viewModel::updateMangaAutoPilotStep,
                                            onAutoPilotChapterExtracted = viewModel::onAutoPilotChapterExtracted,
                                            onAutoPilotNovelChapterExtracted = viewModel::onAutoPilotNovelChapterExtracted,
                                            onAutoPilotChapterSkipped = viewModel::onAutoPilotChapterSkipped,
                                            onAutoPilotChapterFailed = viewModel::onAutoPilotChapterFailed,
                                            onRetryAutoPilotChapter = viewModel::retryCurrentAutoPilotChapter,
                                            onFinishAutoPilotToReview = viewModel::finishAutoPilotToReview,
                                            onTogglePauseAutoPilot = viewModel::togglePauseMangaAutoPilot,
                                            onSkipAutoPilotChapter = viewModel::skipCurrentAutoPilotChapter,
                                            onMinimizeAutoPilot = viewModel::minimizeMangaAutoPilot,
                                            onCancelAutoPilot = viewModel::cancelMangaAutoPilot,
                                            isCreatingWebManga = uiState.isCreatingWebManga,
                                            webCreateProgress = uiState.webCreateProgress,
                                            onDownloadInteractiveChapters = { title, chapters, onDone ->
                                                viewModel.downloadInteractiveWebChapters(
                                                    title = title,
                                                    chapters = chapters,
                                                    onFinished = onDone
                                                )
                                            },
                                            onCancelInteractiveDownload = viewModel::cancelWebMangaCreation,
                                            onInteractiveHudVisibilityChanged = viewModel::updateInteractiveHudForegroundVisibility,
                                            onInteractivePrepareStateChanged = viewModel::updateInteractivePrepareState
                                        )
                                    }
                                }

                                if (uiState.currentTab != NavTab.WEB) {
                                    CompositionLocalProvider(LocalInsideLiquidGlassBackdrop provides glassSceneActive) {
                                    AnimatedContent(
                                        targetState = uiState.currentTab,
                                        transitionSpec = {
                                            vibeNavTransitionSpec(initialState, targetState)
                                        },
                                        label = "main_tab_transition",
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(1f)
                                    ) { activeTab ->
                                        when (activeTab) {
                                            NavTab.HOME -> {
                                                HomeScreen(
                                                    mangas = mangas,
                                                    collections = collections,
                                                    onOpenDetails = { viewModel.openDetails(it.id) },
                                                    onRead = { viewModel.openMangaReader(it) },
                                                    onToggleFavorite = viewModel::toggleFavorite,
                                                    onToggleRead = viewModel::toggleReadStatus,
                                                    onEdit = { viewModel.openEditModal(it.id) },
                                                    onDelete = { viewModel.openDeleteModal(it.id) },
                                                    onAddToCollection = { viewModel.openCollectionAssignModal(it.id) },
                                                    onOpenImport = { viewModel.openImportModal() },
                                                    onNavigateTab = viewModel::navigateToTab,
                                                    onOpenCollection = viewModel::selectCollection,
                                                    incompleteMangaIds = incompleteMangaIds,
                                                    activeDownloadsCount = activeDownloadsCount,
                                                    pausedDownloadsCount = pausedDownloadsCount,
                                                    onTranslate = { viewModel.openLibraryTranslate(it.id) },
                                                    onTranslateExternalBook = {
                                                        externalBookTranslateLauncher.launch(arrayOf("application/epub+zip", "application/pdf", "*/*"))
                                                    },
                                                    onSelectShelfAndOpenLibrary = { shelf ->
                                                        viewModel.setLibraryMediaShelf(shelf)
                                                        viewModel.navigateToTab(NavTab.LIBRARY)
                                                    },
                                                    onOpenAutoManga = { viewModel.openAutoMangaPipelineModal() },
                                                    onOpenAutoNovel = { viewModel.openAutoNovelPipelineModal() },
                                                    onOpenMediaDownloader = { viewModel.openVideoUrlDownloader() },
                                                    recentVideos = videos,
                                                    recentPhotos = homeRecentPhotos,
                                                    onOpenVideo = viewModel::playVideo,
                                                    onDeleteRecentPhoto = { photo -> genViewModel.deleteRecordById(photo.id) }
                                                )
                                            }

                                            NavTab.LIBRARY -> LibraryScreen(
                                                mangas = filteredMangas,
                                                viewMode = settings.libraryViewMode,
                                                hasActiveQueryOrFilter = uiState.searchQuery.isNotBlank() ||
                                                    uiState.formatFilter != "all" ||
                                                    uiState.statusFilter != "all" ||
                                                    uiState.storageFilter != "all",
                                                onClearFilters = viewModel::clearFilters,
                                                onOpenImport = { viewModel.openImportModal() },
                                                onOpenDetails = { viewModel.openDetails(it.id) },
                                                onRead = { viewModel.openMangaReader(it) },
                                                onToggleFavorite = viewModel::toggleFavorite,
                                                onToggleRead = viewModel::toggleReadStatus,
                                                onEdit = { viewModel.openEditModal(it.id) },
                                                onDelete = { viewModel.openDeleteModal(it.id) },
                                                onAddToCollection = { viewModel.openCollectionAssignModal(it.id) },
                                                incompleteMangaIds = incompleteMangaIds,
                                                activeShelf = uiState.libraryMediaShelf,
                                                onShelfChange = { shelf ->
                                                    when (shelf) {
                                                        "videos" -> viewModel.navigateToTab(NavTab.MULTIMEDIA)
                                                        "private" -> viewModel.navigateToTab(NavTab.PRIVATE)
                                                        "series" -> viewModel.navigateToTab(NavTab.SERIES)
                                                        "collections" -> viewModel.navigateToTab(NavTab.COLLECTIONS)
                                                        "history" -> viewModel.navigateToTab(NavTab.HISTORY)
                                                        else -> viewModel.setLibraryMediaShelf(shelf)
                                                    }
                                                },
                                                collections = collections,
                                                onTranslate = { viewModel.openLibraryTranslate(it.id) },
                                                onTranslateExternalBook = {
                                                    externalBookTranslateLauncher.launch(arrayOf("application/epub+zip", "application/pdf", "*/*"))
                                                },
                                                onOpenWordBridgeCloud = viewModel::openWordBridgeCloudPortal,
                                                onOpenAutoManga = { viewModel.openAutoMangaPipelineModal() },
                                                onOpenAutoNovel = { viewModel.openAutoNovelPipelineModal() },
                                                onOpenEnhancer = { viewModel.openLibraryEnhancer(null) },
                                                onEnhanceItem = { viewModel.openLibraryEnhancer(it.id) },
                                                onBatchFavorite = viewModel::batchToggleFavorite,
                                                onBatchAssignCollections = { ids, cols -> viewModel.batchAssignCollections(ids, cols.toList()) },
                                                onBatchDelete = { ids -> viewModel.batchDeleteMangas(ids, internalOnly = false) },
                                                vaultConfigured = vaultConfigured,
                                                vaultUnlocked = vaultUnlocked,
                                                vaultFolders = vaultFolders,
                                                onMoveToVault = viewModel::moveMangasToPrivateVault,
                                                onUnlockVault = viewModel::unlockVault,
                                                onGoToPrivateVault = { viewModel.navigateToTab(NavTab.PRIVATE) },
                                                onSaveToDevice = viewModel::exportLibraryItemToDevice
                                            )

                                            NavTab.DOWNLOADS -> {
                                                val backgroundTasks by viewModel.backgroundTasks.collectAsStateWithLifecycle()
                                                DownloadsScreen(
                                                    tasks = backgroundTasks,
                                                    onPauseTask = viewModel::pauseBackgroundTask,
                                                    onResumeTask = viewModel::resumeBackgroundTask,
                                                    onCancelTask = viewModel::cancelBackgroundTask,
                                                    onRemoveTask = viewModel::removeBackgroundTask,
                                                    onSwitchSource = viewModel::switchBackgroundTaskSource,
                                                    onOpenCreatedBook = { viewModel.openBookFromBackgroundTask(it) },
                                                    onClearFinished = viewModel::clearFinishedBackgroundTasks,
                                                    onOpenAutoNovel = { viewModel.openAutoNovelPipelineModal() },
                                                    onOpenMusicDownloader = { viewModel.openMusicUrlDownloader() },
                                                    onGoToLibraryManga = {
                                                        viewModel.setLibraryMediaShelf("manga")
                                                        viewModel.navigateToTab(NavTab.LIBRARY)
                                                    },
                                                    onGoToVideos = { viewModel.navigateToTab(NavTab.MULTIMEDIA) },
                                                    onTranslateExternalBook = {
                                                        externalBookTranslateLauncher.launch(arrayOf("application/epub+zip", "application/pdf", "*/*"))
                                                    },
                                                    onPauseAllTasks = viewModel::pauseAllBackgroundTasks,
                                                    onResumeAllTasks = viewModel::resumeAllBackgroundTasks,
                                                    onOpenChapterMonitor = viewModel::openChapterMonitor,
                                                    onPauseChapter = viewModel::pauseChapterDownload,
                                                    onResumeChapter = viewModel::resumeChapterDownload,
                                                    onRetryChapter = viewModel::retryChapterDownload,
                                                    onRetryDocumentDelivery = viewModel::retryDocumentTranslationDelivery
                                                )
                                            }

                                            NavTab.MULTIMEDIA -> {
                                                val ytmSession by viewModel.ytmAccountSession.collectAsStateWithLifecycle()
                                                val ytmLibrary by viewModel.ytmLibraryState.collectAsStateWithLifecycle()
                                                val ytmChannels by viewModel.ytmChannels.collectAsStateWithLifecycle()
                                                val musicArtists = remember(musicTracks) { viewModel.getMusicArtists() }
                                                val musicAlbums = remember(musicTracks) { viewModel.getMusicAlbums() }
                                                val totalMusicBytes = remember(musicTracks) { viewModel.totalMusicLibraryBytes() }
                                                MusicScreen(
                                                    tracks = musicTracks,
                                                    playlists = musicPlaylists,
                                                    artists = musicArtists,
                                                    albums = musicAlbums,
                                                    lyricsTrackIds = musicLyricsTrackIds,
                                                    playerState = musicPlayerState,
                                                    downloadQueue = musicDownloadQueue,
                                                    searchQuery = musicSearchUiState.query,
                                                    searchResults = musicSearchUiState.results,
                                                    isSearching = musicSearchUiState.isSearching,
                                                    searchError = musicSearchUiState.error,
                                                    totalMusicBytes = totalMusicBytes,
                                                    onSearchQueryChange = viewModel::onMusicSearchQueryChange,
                                                    onSubmitSearch = { filterType ->
                                                        viewModel.submitMusicSearch(filterType)
                                                    },
                                                    onClearSearch = viewModel::clearMusicSearch,
                                                    onDownloadSearchResult = viewModel::downloadMusicSearchResult,
                                                    onExpandAndDownloadCollection = { col, targetPl ->
                                                        viewModel.expandAndDownloadMusicCollection(col, targetPl)
                                                    },
                                                    onCancelDownloadTask = viewModel::cancelMusicDownloadTask,
                                                    onRetryDownloadTask = viewModel::retryMusicDownloadTask,
                                                    onClearFinishedDownloads = viewModel::clearFinishedMusicDownloads,
                                                    onPlayTracks = viewModel::playMusicTracks,
                                                    onAddNextInQueue = viewModel::addMusicNextInQueue,
                                                    onAddToQueueEnd = viewModel::addMusicToQueueEnd,
                                                    onToggleFavorite = viewModel::toggleMusicFavorite,
                                                    onUpdateTrackMeta = viewModel::updateMusicTrackMetadata,
                                                    onDeleteTrack = viewModel::deleteMusicTrack,
                                                    onCreatePlaylist = { name, trackIds ->
                                                        viewModel.createMusicPlaylist(name, trackIds)
                                                    },
                                                    onRenamePlaylist = viewModel::renameMusicPlaylist,
                                                    onDeletePlaylist = viewModel::deleteMusicPlaylist,
                                                    onAddTrackToPlaylist = viewModel::addMusicTrackToPlaylist,
                                                    onRemoveTrackFromPlaylist = viewModel::removeMusicTrackFromPlaylist,
                                                    onOpenLyricsForTrack = viewModel::openLyricsForTrack,
                                                    activeTab = kuroMusicTab,
                                                    onSelectTab = viewModel::selectKuroMusicTab,
                                                    homeFeed = musicHomeUiState.feed,
                                                    selectedHomeChipParams = musicHomeUiState.selectedChipParams,
                                                    isLoadingHome = musicHomeUiState.isLoading,
                                                    homeError = musicHomeUiState.error,
                                                    onLoadHomeIfNeeded = viewModel::loadMusicHomeIfNeeded,
                                                    onRefreshHome = viewModel::refreshMusicHome,
                                                    onSelectHomeChip = viewModel::selectMusicHomeChip,
                                                    onLoadMoreHome = viewModel::loadMoreMusicHome,
                                                    exploreSections = musicExploreUiState.sections,
                                                    isLoadingExplore = musicExploreUiState.isLoading,
                                                    exploreError = musicExploreUiState.error,
                                                    onLoadExploreIfNeeded = viewModel::loadMusicExploreIfNeeded,
                                                    onRefreshExplore = viewModel::refreshMusicExplore,
                                                    selectedMood = musicExploreUiState.selectedMood,
                                                    moodShelves = musicExploreUiState.moodShelves,
                                                    isLoadingMoodDetail = musicExploreUiState.isLoadingMoodDetail,
                                                    onOpenMoodGenre = viewModel::openMoodGenre,
                                                    onCloseMoodDetail = viewModel::closeMoodDetail,
                                                    searchFilter = musicSearchUiState.filter,
                                                    onSelectSearchFilter = viewModel::selectMusicSearchFilter,
                                                    searchSuggestions = musicSearchUiState.suggestions,
                                                    searchHistory = musicSearchHistory,
                                                    topSearchResult = musicSearchUiState.topResult,
                                                    onSelectSearchHistory = viewModel::selectMusicSearchHistory,
                                                    onRemoveSearchHistory = viewModel::removeMusicSearchHistory,
                                                    onClearSearchHistory = viewModel::clearMusicSearchHistory,
                                                    activeDetailPage = musicDetailUiState.current,
                                                    isLoadingDetail = musicDetailUiState.isLoading,
                                                    detailError = musicDetailUiState.error,
                                                    onOpenBrowseItem = viewModel::openMusicBrowseItem,
                                                    onCloseDetailPage = viewModel::closeMusicDetailPage,
                                                    onPlayStreamOrLocal = viewModel::playStreamOrLocalMusicTrack,
                                                    onDownloadMusicTrack = viewModel::downloadMusicTrack,
                                                    onImportLocalAudio = viewModel::importLocalMusicFiles,
                                                    videos = videos,
                                                    videoFolders = videoFolders,
                                                    onPlayVideo = viewModel::playVideo,
                                                    onImportVideos = viewModel::importVideos,
                                                    onOpenUrlDownloader = { folderId ->
                                                        viewModel.openVideoUrlDownloader(folderId = folderId)
                                                    },
                                                    onDeleteVideos = viewModel::deleteVideos,
                                                    onRenameVideo = viewModel::renameVideo,
                                                    onExportVideoToDevice = viewModel::exportVideoToDevice,
                                                    vaultConfigured = vaultConfigured,
                                                    vaultUnlocked = vaultUnlocked,
                                                    vaultFolders = vaultFolders,
                                                    onMoveVideosToVault = viewModel::moveVideosToPrivateVault,
                                                    onUnlockVault = viewModel::unlockVault,
                                                    onGoToPrivateVault = { viewModel.navigateToTab(NavTab.PRIVATE) },
                                                    ytmSession = ytmSession,
                                                    ytmLibrary = ytmLibrary,
                                                    ytmChannels = ytmChannels,
                                                    onSelectYtmChannel = viewModel::selectYtmChannel,
                                                    onCompleteYtmSignIn = viewModel::completeYtmSignIn,
                                                    onSignOutYtm = viewModel::signOutYtmAccount,
                                                    onRefreshYtmLibrary = { viewModel.loadYtmLibrary(force = true) },
                                                    onLoadYtmLibraryIfNeeded = viewModel::loadYtmLibraryIfNeeded
                                                )
                                            }

                                            NavTab.EDITOR -> {
                                                if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
                                                    VideoEditorScreen(
                                                        controller = viewModel.videoEditorController,
                                                        kuroVideos = videos,
                                                        onSaveToKuroVideos = viewModel::saveEditedVideoToKuro,
                                                        onExportToDevice = viewModel::exportEditedVideoToDevice,
                                                        onNotify = viewModel::showSnackbar,
                                                        onBack = { viewModel.handleBackPressed() }
                                                    )
                                                }
                                            }

                                            NavTab.PRIVATE -> {
                                                val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
                                                PrivateVaultScreen(
                                                isConfigured = vaultConfigured,
                                                isUnlocked = vaultUnlocked,
                                                folders = vaultFolders,
                                                items = vaultItems,
                                                onInitializePassword = viewModel::initializeVaultPassword,
                                                onUnlock = viewModel::unlockVault,
                                                onLockVault = viewModel::lockVault,
                                                onImportUris = viewModel::importUrisToVault,
                                                onCreateFolder = viewModel::createVaultFolder,
                                                onDeleteFolder = viewModel::deleteVaultFolder,
                                                onOpenItem = viewModel::openPrivateVaultItem,
                                                onRenameItem = viewModel::renameVaultItem,
                                                onDeleteItems = viewModel::deleteVaultItems,
                                                loadThumbBytes = viewModel::loadVaultThumbBytes,
                                                onSwitchShelf = { shelf ->
                                                    when (shelf) {
                                                        "videos" -> viewModel.navigateToTab(NavTab.MULTIMEDIA)
                                                        "series" -> viewModel.navigateToTab(NavTab.SERIES)
                                                        "collections" -> viewModel.navigateToTab(NavTab.COLLECTIONS)
                                                        "history" -> viewModel.navigateToTab(NavTab.HISTORY)
                                                        "private" -> Unit
                                                        else -> {
                                                            viewModel.setLibraryMediaShelf(shelf)
                                                            viewModel.navigateToTab(NavTab.LIBRARY)
                                                        }
                                                    }
                                                },
                                                onBack = { viewModel.handleBackPressed() },
                                                onMoveItems = viewModel::moveVaultItemsToFolder,
                                                videoFolders = videoFolders,
                                                onMoveVaultItemsToNormal = viewModel::moveVaultItemsOutToNormal,
                                                onGoToVideos = { viewModel.navigateToTab(NavTab.MULTIMEDIA) },
                                                libraryMangas = mangas,
                                                libraryVideos = videos,
                                                onMoveMangasToVault = viewModel::moveMangasToPrivateVault,
                                                onMoveVideosToVault = viewModel::moveVideosToPrivateVault
                                            )
                                            }

                                            NavTab.WEB -> Unit

                                            NavTab.AI_GENERATOR -> AiStudioHubScreen(
                                                genViewModel = genViewModel,
                                                aiChatViewModel = aiChatViewModel,
                                                translationProviders = settings.translationProviders,
                                                onOpenEnhancer = { viewModel.openLibraryEnhancer(null) }
                                            )

                                            NavTab.SERIES -> SeriesScreen(
                                                seriesList = seriesList,
                                                mangas = mangas,
                                                selectedSeriesId = uiState.selectedSeriesId,
                                                onSelectSeries = viewModel::selectSeries,
                                                onSaveSeries = viewModel::saveSeries,
                                                onDeleteSeries = viewModel::deleteSeries,
                                                onAddTomeToSeries = viewModel::addTomeToSeries,
                                                onRemoveTomeFromSeries = viewModel::removeTomeFromSeries,
                                                onReorderTomes = viewModel::reorderSeriesTomes,
                                                onUpdateTomeMeta = viewModel::updateTomeMetadata,
                                                onOpenImportForSeries = { sid -> viewModel.openImportModal(sid) },
                                                onOpenDetails = { viewModel.openDetails(it.id) },
                                                onRead = { viewModel.openMangaReader(it) },
                                                onSwitchShelf = { shelf ->
                                                    when (shelf) {
                                                        "private" -> viewModel.navigateToTab(NavTab.PRIVATE)
                                                        "series" -> Unit
                                                        "collections" -> viewModel.navigateToTab(NavTab.COLLECTIONS)
                                                        "history" -> viewModel.navigateToTab(NavTab.HISTORY)
                                                        else -> {
                                                            viewModel.setLibraryMediaShelf(shelf)
                                                            viewModel.navigateToTab(NavTab.LIBRARY)
                                                        }
                                                    }
                                                },
                                                onSaveSeriesWithCover = viewModel::saveSeriesWithOptionalCover,
                                                onUpdateSeriesCoverUri = viewModel::updateSeriesCoverFromUri,
                                                onUpdateSeriesCoverPath = viewModel::updateSeriesCoverPath
                                            )

                                            NavTab.COLLECTIONS -> CollectionsScreen(
                                                collections = collections,
                                                mangas = mangas,
                                                selectedCollectionId = uiState.selectedCollectionId,
                                                onSelectCollection = viewModel::selectCollection,
                                                onSaveCollection = viewModel::saveCollection,
                                                onDeleteCollection = viewModel::deleteCollection,
                                                onOpenDetails = { viewModel.openDetails(it.id) },
                                                onRead = { viewModel.openMangaReader(it) },
                                                onToggleFavorite = viewModel::toggleFavorite,
                                                onToggleRead = viewModel::toggleReadStatus,
                                                onEdit = { viewModel.openEditModal(it.id) },
                                                onDelete = { viewModel.openDeleteModal(it.id) },
                                                onAddToCollection = { viewModel.openCollectionAssignModal(it.id) },
                                                onTranslate = { viewModel.openLibraryTranslate(it.id) },
                                                onSwitchShelf = { shelf ->
                                                    when (shelf) {
                                                        "private" -> viewModel.navigateToTab(NavTab.PRIVATE)
                                                        "series" -> viewModel.navigateToTab(NavTab.SERIES)
                                                        "collections" -> Unit
                                                        "history" -> viewModel.navigateToTab(NavTab.HISTORY)
                                                        else -> {
                                                            viewModel.setLibraryMediaShelf(shelf)
                                                            viewModel.navigateToTab(NavTab.LIBRARY)
                                                        }
                                                    }
                                                }
                                            )

                                            NavTab.HISTORY -> HistoryScreen(
                                                mangas = mangas,
                                                onRead = { viewModel.openMangaReader(it) },
                                                onOpenDetails = { viewModel.openDetails(it.id) },
                                                onResetProgress = viewModel::saveManga,
                                                onSwitchShelf = { shelf ->
                                                    when (shelf) {
                                                        "private" -> viewModel.navigateToTab(NavTab.PRIVATE)
                                                        "series" -> viewModel.navigateToTab(NavTab.SERIES)
                                                        "collections" -> viewModel.navigateToTab(NavTab.COLLECTIONS)
                                                        "history" -> Unit
                                                        else -> {
                                                            viewModel.setLibraryMediaShelf(shelf)
                                                            viewModel.navigateToTab(NavTab.LIBRARY)
                                                        }
                                                    }
                                                }
                                            )

                                            NavTab.SETTINGS -> {
                                                val systemDiagnostics by viewModel.systemDiagnostics.collectAsStateWithLifecycle()
                                                val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
                                                SettingsScreen(
                                                    settings = settings,
                                                    mangas = mangas,
                                                    storageStats = uiState.storageStats,
                                                    isDiagnosing = uiState.isDiagnosing,
                                                    systemDiagnostics = systemDiagnostics,
                                                    onRefreshStorage = viewModel::refreshStorageStats,
                                                    onRunDiagnostics = viewModel::runDiagnostics,
                                                    onFreeInternalCopies = viewModel::freeInternalCopies,
                                                    onExportBackup = { scope, custom ->
                                                        pendingJsonBackupSpec = scope to custom
                                                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                                        exportJsonLauncher.launch("kuro_backup_${scope.name.lowercase()}_$stamp.json")
                                                    },
                                                    onExportFullZip = {
                                                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                                        exportZipLauncher.launch("kuro_backup_completo_$stamp.zip")
                                                    },
                                                    onExportSelective = { selectedIds, format ->
                                                        pendingSelectiveExport = selectedIds to format
                                                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                                        val singleTitle = if (selectedIds.size == 1) {
                                                            mangas.firstOrNull { it.id == selectedIds.first() }?.title
                                                                ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                                                                ?.take(40)
                                                                ?.ifBlank { "KuroExport" } ?: "KuroExport"
                                                        } else {
                                                            "KuroLibrary_$stamp"
                                                        }
                                                        when (format) {
                                                            BackupExportFormat.KUROBACKUP -> exportKuroBackupLauncher.launch("${singleTitle}.kurobackup")
                                                            BackupExportFormat.ZIP -> exportSelectiveZipLauncher.launch("${singleTitle}.zip")
                                                            BackupExportFormat.PDF -> {
                                                                if (selectedIds.size == 1) {
                                                                    exportSinglePdfLauncher.launch("${singleTitle}.pdf")
                                                                } else {
                                                                    exportMultiTreeLauncher.launch(null)
                                                                }
                                                            }
                                                            BackupExportFormat.EPUB -> {
                                                                if (selectedIds.size == 1) {
                                                                    exportSingleEpubLauncher.launch("${singleTitle}.epub")
                                                                } else {
                                                                    exportMultiTreeLauncher.launch(null)
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onInspectRestore = {
                                                        inspectRestoreLauncher.launch(arrayOf("application/json", "application/zip", "application/octet-stream", "*/*"))
                                                    },
                                                    onUpdateSettings = viewModel::updateSettings,
                                                    onReplayOnboarding = viewModel::replayOnboarding,
                                                    onClearAllData = { includeVault -> viewModel.clearAllData(includeVault) },
                                                    onClearSystemDiagnostics = viewModel::clearSystemDiagnostics,
                                                    onShowMessage = viewModel::showSnackbar,
                                                    activeBackgroundTasksCount = activeDownloadsCount,
                                                    getIncompleteExportWarnings = viewModel::getIncompleteExportWarnings,
                                                    vaultConfigured = vaultConfigured,
                                                    vaultUnlocked = vaultUnlocked,
                                                    vaultItems = vaultItems,
                                                    onUnlockVault = viewModel::unlockVault,
                                                    onVerifyVaultPassword = viewModel::verifyVaultPassword,
                                                    onLockVault = viewModel::lockVault,
                                                    onChangeVaultPassword = viewModel::changeVaultPassword,
                                                    onExportDecryptedVault = viewModel::exportDecryptedVaultItems,
                                                    onWipeVault = viewModel::wipeVaultWithVerification,
                                                    onDeleteVaultItems = viewModel::deleteVaultItems,
                                                    audiobookController = viewModel.audiobookController,
                                                    onPersistTtsPrefs = viewModel::persistAudiobookPrefs,
                                                    aiModelStates = enhancerState.modelStates,
                                                    downloadingAiModelId = enhancerState.downloadingModelId,
                                                    onDownloadAiModel = viewModel::downloadAiModel,
                                                    onCancelAiModelDownload = viewModel::cancelAiModelDownload,
                                                    onDeleteAiModel = viewModel::deleteAiModel,
                                                    onNavigateTab = viewModel::navigateToTab,
                                                    onClearWebCookies = { viewModel.clearWebCookiesAndSession(webHolder.peekWebView()) },
                                                    translationCredentialStore = viewModel.translationCredentialStore,
                                                    onSaveTranslationProvider = viewModel::saveTranslationProvider,
                                                    onDeleteTranslationProvider = viewModel::deleteTranslationProvider,
                                                    isOptimizingStorage = uiState.isOptimizingStorage,
                                                    storageOptimizeProgress = uiState.storageOptimizeProgress,
                                                    storageOptimizeDetail = uiState.storageOptimizeDetail,
                                                    videos = videos,
                                                    isOptimizingVideoStorage = uiState.isOptimizingVideoStorage,
                                                    videoOptimizeProgress = uiState.videoOptimizeProgress,
                                                    videoOptimizeDetail = uiState.videoOptimizeDetail,
                                                    isCleaningResidualStorage = uiState.isCleaningResidualStorage,
                                                    onOptimizeMangasStorage = viewModel::optimizeMultipleMangasStorage,
                                                    onOptimizeVideosStorage = viewModel::optimizeMultipleVideosStorage,
                                                    onCleanResidualStorage = viewModel::cleanResidualStorage,
                                                    accountState = accountState,
                                                    accountBusy = accountBusy,
                                                    accountAuthError = accountAuthError,
                                                    onClearAccountAuthError = viewModel::clearAccountAuthError,
                                                    onSignInOrCreateAccount = viewModel::signInOrCreateAccount,
                                                    onSwitchAccount = viewModel::switchSavedAccount,
                                                    onVerifySignInCode = viewModel::verifySignInCode,
                                                    onResendSignInCode = viewModel::resendSignInCode,
                                                    onCancelPendingSignIn = viewModel::cancelPendingSignIn,
                                                    onSignOutAccount = viewModel::signOutAccount,
                                                    onDeleteAccount = viewModel::deleteActiveAccount,
                                                    onUpdateAccountSyncPrefs = viewModel::updateAccountSyncPrefs,
                                                    onSyncAccountNow = viewModel::syncAccountNow,
                                                    onLinkAccountSyncFolder = viewModel::linkAccountSyncFolder,
                                                    onUnlinkAccountSyncFolder = viewModel::unlinkAccountSyncFolder,
                                                    onExportAccountSnapshot = viewModel::exportAccountSnapshot,
                                                    onImportAccountSnapshot = viewModel::importAccountSnapshot,
                                                    onSaveAccountVerificationEndpoint = viewModel::saveAccountVerificationEndpoint
                                                )
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                        }

                        if (!useFloatingGlassDock && showMusicMiniPlayer) {
                            MusicMiniPlayerBar(
                                playerState = musicPlayerState,
                                onOpenFullPlayer = { viewModel.openMusicPlayerSheet(openToLyrics = false) },
                                onTogglePlayPause = viewModel.musicPlayerController::togglePlayPause,
                                onNext = viewModel.musicPlayerController::playNext,
                                onToggleFavorite = viewModel::toggleMusicFavorite,
                                onStop = viewModel.musicPlayerController::stopPlayback,
                                onPrevious = viewModel.musicPlayerController::playPrevious,
                                onDismiss = viewModel.musicPlayerController::dismissMiniPlayer
                            )
                        }
                    }
                }
            }

            if (useFloatingGlassDock) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(3f)
                        .onSizeChanged { measuredDockHeightPx = it.height }
                ) {
                    if (showMusicMiniPlayer) {
                        MusicMiniPlayerBar(
                            playerState = musicPlayerState,
                            onOpenFullPlayer = { viewModel.openMusicPlayerSheet(openToLyrics = false) },
                            onTogglePlayPause = viewModel.musicPlayerController::togglePlayPause,
                            onNext = viewModel.musicPlayerController::playNext,
                            onToggleFavorite = viewModel::toggleMusicFavorite,
                            onStop = viewModel.musicPlayerController::stopPlayback,
                            onPrevious = viewModel.musicPlayerController::playPrevious,
                            onDismiss = viewModel.musicPlayerController::dismissMiniPlayer
                        )
                    }
                    KuroBottomNavigationBar(
                        currentTab = uiState.currentTab,
                        onSelectTab = viewModel::navigateToTab,
                        applyNavigationBarInsets = true
                    )
                }
            }

            if (activeReader != null && !uiState.isReaderMinimized) {
                Surface(
                    color = kuro.bgBase,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(5f)
                ) {
                    if (activeReader.format.isBookFormat) {
                        val bookNotes by viewModel.bookNotes.collectAsStateWithLifecycle()
                        val bookBookmarks by viewModel.bookBookmarks.collectAsStateWithLifecycle()
                        val readingTimeStats by viewModel.readingTimeStats.collectAsStateWithLifecycle()
                        val currentBookBookmarks = remember(bookBookmarks, activeReader.id) {
                            bookBookmarks.filter { it.mangaId == activeReader.id }
                        }
                        val currentBookNotes = remember(bookNotes, activeReader.id) {
                            bookNotes.filter { it.mangaId == activeReader.id }
                        }
                        EpubReaderScreen(
                            manga = activeReader,
                            startChapter = uiState.readerStartPage,
                            readerSettings = settings.readerSettings,
                            keepScreenAwake = settings.keepScreenAwake,
                            bookProfiles = settings.bookProfiles,
                            bookmarks = currentBookBookmarks,
                            notes = currentBookNotes,
                            readingStats = readingTimeStats[activeReader.id],
                            onSaveChapterProgress = { ch -> viewModel.saveReaderPageProgress(activeReader.id, ch) },
                            onUpdateReaderSettings = { tr -> viewModel.updateReaderSettings(tr) },
                            onApplyBookProfile = viewModel::applyBookProfile,
                            onSaveCustomBookProfile = viewModel::saveCustomBookProfile,
                            onDeleteCustomBookProfile = viewModel::deleteCustomBookProfile,
                            onAddBookmark = { chIdx, chTitle, label ->
                                viewModel.addBookBookmark(activeReader.id, chIdx, chTitle, label)
                            },
                            onDeleteBookmark = viewModel::deleteBookBookmark,
                            onAddNote = { chIdx, chTitle, excerpt, note ->
                                viewModel.addBookNote(activeReader.id, chIdx, chTitle, excerpt, note)
                            },
                            onDeleteNote = viewModel::deleteBookNote,
                            onRecordReadingSeconds = { secs ->
                                viewModel.recordBookReadingSeconds(activeReader.id, secs)
                            },
                            onOpenAudiobook = { chIdx -> viewModel.openAudiobookForManga(activeReader, chIdx) },
                            onRelinkFile = {
                                viewModel.setRelinkTarget(activeReader.id)
                                relinkFileLauncher.launch(arrayOf("*/*"))
                            },
                            onMinimize = { lastCh -> viewModel.minimizeReader(lastCh) },
                            onClose = { lastCh -> viewModel.closeReader(lastCh) },
                            translationProviders = settings.translationProviders,
                            translationCredentialStore = viewModel.translationCredentialStore,
                            bookTranslationTargetLang = settings.bookTranslationTargetLang,
                            bookTranslationProviderId = settings.bookTranslationProviderId,
                            bookTranslationModelOverride = settings.bookTranslationModelOverride,
                            translatorUiAdvancedMode = settings.translatorUiAdvancedMode,
                            onSaveTranslationProvider = viewModel::saveTranslationProvider,
                            onDeleteTranslationProvider = viewModel::deleteTranslationProvider,
                            onUpdateBookTranslatorPrefs = { lang, provId, modelOv, adv ->
                                viewModel.updateSettings {
                                    it.copy(
                                        bookTranslationTargetLang = lang,
                                        bookTranslationProviderId = provId,
                                        bookTranslationModelOverride = modelOv,
                                        translatorUiAdvancedMode = adv
                                    )
                                }
                            }
                        )
                    } else {
                        val bookmarks by viewModel.observeBookmarks(activeReader.id).collectAsStateWithLifecycle(emptyList())
                        ReaderScreen(
                            manga = activeReader,
                            startPage = uiState.readerStartPage,
                            readerSettings = settings.readerSettings,
                            keepScreenAwake = settings.keepScreenAwake,
                            bookmarks = bookmarks,
                            mangaProfiles = settings.mangaProfiles,
                            onSavePageProgress = { p -> viewModel.saveReaderPageProgress(activeReader.id, p) },
                            onUpdateReaderSettings = { tr -> viewModel.updateReaderSettings(tr) },
                            onApplyMangaProfile = viewModel::applyMangaProfile,
                            onSaveCustomMangaProfile = viewModel::saveCustomMangaProfile,
                            onDeleteCustomMangaProfile = viewModel::deleteCustomMangaProfile,
                            onOpenAudiobook = if (activeReader.format == SupportedFormat.PDF) {
                                { viewModel.openAudiobookForManga(activeReader, 0) }
                            } else {
                                null
                            },
                            onAddBookmark = { p, note -> viewModel.addBookmark(activeReader.id, p, note) },
                            onDeleteBookmark = { id -> viewModel.deleteBookmark(id) },
                            onRelinkFile = {
                                viewModel.setRelinkTarget(activeReader.id)
                                relinkFileLauncher.launch(arrayOf("*/*"))
                            },
                            onMinimize = { lastPage -> viewModel.minimizeReader(lastPage) },
                            onClose = { lastPage -> viewModel.closeReader(lastPage) },
                            translationProviders = settings.translationProviders,
                            translationCredentialStore = viewModel.translationCredentialStore,
                            onSelectMangaTranslationProvider = { provId ->
                                viewModel.updateReaderSettings {
                                    it.copy(mangaTranslationProviderId = provId, mangaTranslationProvider = provId)
                                }
                            },
                            onSaveTranslationProvider = viewModel::saveTranslationProvider,
                            onDeleteTranslationProvider = viewModel::deleteTranslationProvider
                        )
                    }
                }
            }

            uiState.activeVideo?.let { activeVid ->
                val isVaultPlayback = uiState.activePrivateItemId != null
                val vaultItemsForPlayer by viewModel.vaultItems.collectAsStateWithLifecycle()
                val vaultVideoMetas = remember(isVaultPlayback, vaultItemsForPlayer) {
                    if (isVaultPlayback) {
                        vaultItemsForPlayer.filter { it.contentType == PrivateContentType.VIDEO }
                    } else {
                        emptyList()
                    }
                }
                val playerPlaylist = remember(isVaultPlayback, vaultVideoMetas, videos, activeVid) {
                    if (isVaultPlayback) {
                        vaultVideoMetas.map { meta ->
                            if (meta.id == activeVid.id) {
                                activeVid
                            } else {
                                VideoItem(
                                    id = meta.id,
                                    title = meta.title,
                                    originalFilename = meta.originalFilename,
                                    folderId = meta.folderId,
                                    storageMode = VideoStorageMode.INTERNAL,
                                    durationMs = meta.durationMs,
                                    lastPositionMs = meta.lastPositionMs,
                                    fileSize = meta.originalSizeBytes,
                                    addedAt = meta.addedAt
                                )
                            }
                        }
                    } else {
                        videos
                    }
                }
                val nextVid = remember(playerPlaylist, activeVid.id) {
                    val idx = playerPlaylist.indexOfFirst { it.id == activeVid.id }
                    if (idx >= 0 && idx + 1 < playerPlaylist.size) playerPlaylist[idx + 1] else null
                }
                Surface(
                    color = kuro.bgBase,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(6f)
                ) {
                    VideoPlayerScreen(
                        video = activeVid,
                        hasNextVideo = nextVid != null,
                        onSavePosition = { posMs, durMs ->
                            viewModel.saveVideoPosition(activeVid.id, posMs, durMs)
                        },
                        onAttachSubtitle = { subUri ->
                            viewModel.attachVideoSubtitle(activeVid.id, subUri)
                        },
                        onNextVideo = {
                            if (isVaultPlayback) {
                                val nextMeta = nextVid?.let { nv -> vaultVideoMetas.firstOrNull { it.id == nv.id } }
                                if (nextMeta != null) viewModel.openPrivateVaultItem(nextMeta)
                            } else if (nextVid != null) {
                                viewModel.playVideo(nextVid)
                            }
                        },
                        onClose = viewModel::closeVideoPlayer,
                        playlist = playerPlaylist,
                        onSelectVideo = { chosen ->
                            if (isVaultPlayback) {
                                val chosenMeta = vaultVideoMetas.firstOrNull { it.id == chosen.id }
                                if (chosenMeta != null) viewModel.openPrivateVaultItem(chosenMeta)
                            } else {
                                viewModel.playVideo(chosen)
                            }
                        }
                    )
                }
            }
        }

        // Modals
        if (uiState.showStagedMangaReviewDialog && uiState.stagedWebChapters.isNotEmpty()) {
            WebCaptureFinalizeDialog(
                stagedChapters = uiState.stagedWebChapters,
                initialTitle = uiState.stagedMangaTitle,
                initialAuthor = uiState.stagedMangaAuthor,
                initialDirection = uiState.stagedMangaDirection,
                initialSeriesId = uiState.stagedMangaSeriesId,
                seriesList = seriesList,
                defaultDirection = settings.defaultReadingDirection,
                isCreating = uiState.isCreatingWebManga,
                progress = uiState.webCreateProgress,
                failedChapters = mangaAutoPilotState.failedChapters,
                onRetryFailedChapters = viewModel::retryFailedAutoPilotChapters,
                onMoveChapter = viewModel::reorderStagedWebChapter,
                onRemoveChapter = viewModel::removeStagedWebChapter,
                onUpdateChapter = viewModel::updateStagedWebChapter,
                onBuildNow = { title, author, dir, sid, openAfter ->
                    viewModel.finalizeStagedWebMangaWithMeta(title, author, dir, sid, openAfter)
                },
                onCancelCreate = viewModel::cancelWebMangaCreation,
                onDiscardAll = viewModel::clearStagedWebChapters,
                onDismiss = viewModel::dismissStagedMangaReview
            )
        }

        if (uiState.showCbzProgressModal && uiState.isCreatingWebManga) {
            val done = uiState.webCreateProgress?.first ?: 0
            val total = uiState.webCreateProgress?.second ?: 0
            val pct = if (total > 0) ((done * 100) / total).coerceIn(0, 100) else 0
            AlertDialog(
                onDismissRequest = viewModel::dismissCbzProgressModal,
                containerColor = kuro.bgCard,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.webCreateTitle.ifBlank { if (kuroStrings.isEnglish) "Creating .cbz" else "Creando .cbz" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (total > 0) {
                                    if (kuroStrings.isEnglish) "Packaging .cbz ($done/$total pages) · $pct%" else "Empaquetando .cbz ($done/$total págs.) · $pct%"
                                } else {
                                    if (kuroStrings.isEnglish) "Packaging .cbz…" else "Empaquetando .cbz…"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.accent
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.cancelWebMangaCreation()
                                viewModel.dismissCbzProgressModal()
                            },
                            modifier = Modifier.testTag("cbz_progress_close_cancel")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (kuroStrings.isEnglish) "Cancel and close" else "Cancelar y cerrar", tint = kuro.danger)
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                        Text(
                            text = if (kuroStrings.isEnglish) {
                                "You can leave packaging running in the background or cancel it."
                            } else {
                                "Puedes dejar la creación en segundo plano o cancelarla."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                },
                confirmButton = {
                    OutlinedButton(
                        onClick = viewModel::dismissCbzProgressModal,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("cbz_progress_background_btn")
                    ) {
                        Text(if (kuroStrings.isEnglish) "Background" else "Segundo plano", color = kuro.accent, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            viewModel.cancelWebMangaCreation()
                            viewModel.dismissCbzProgressModal()
                        },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("cbz_progress_cancel_btn")
                    ) {
                        Text(if (kuroStrings.isEnglish) "Cancel" else "Cancelar", color = kuro.danger, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        val novelDraft = uiState.webNovelDraft
        if (novelDraft != null) {
            WebNovelCaptureModal(
                draft = novelDraft,
                stagedChapters = uiState.stagedNovelChapters,
                initialTitle = uiState.stagedNovelTitle,
                initialAuthor = uiState.stagedNovelAuthor,
                initialSummary = uiState.stagedNovelSummary,
                initialSeriesId = uiState.stagedNovelSeriesId,
                seriesList = seriesList,
                isCreating = uiState.isCreatingWebManga,
                isTranslating = uiState.isTranslatingWeb,
                translationProgress = uiState.translationProgress,
                onStageAndAddMore = viewModel::stageNovelChapterAndAddMore,
                onOpenInTextEditor = { t, a, s, sid, ch ->
                    viewModel.openWebTextEditorFromNovelDraft(novelDraft, t, a, s, sid, ch)
                },
                onTranslateDraft = { src, dst ->
                    viewModel.translateNovelDraft(novelDraft, src, dst)
                },
                onCancelTranslate = viewModel::cancelWebTranslation,
                onCreateEpub = viewModel::createNovelEpubFromWeb,
                onDownloadAo3Official = { workId, title, sid, openAfter ->
                    viewModel.downloadAo3OfficialEpub(
                        workId = workId,
                        fallbackTitle = title,
                        seriesId = sid,
                        userAgent = "",
                        cookies = "",
                        openAfter = openAfter
                    )
                },
                onDismiss = viewModel::dismissWebNovelDraft
            )
        }

        val editorPayload = uiState.webTextEditorPayload
        if (editorPayload != null) {
            WebTextEditorModal(
                payload = editorPayload,
                seriesList = seriesList,
                isSaving = uiState.isCreatingWebManga,
                isTranslating = uiState.isTranslatingWeb,
                translationProgress = uiState.translationProgress,
                onTranslateAll = viewModel::translateWebTextEditorChapters,
                onCancelTranslate = viewModel::cancelWebTranslation,
                onSave = viewModel::saveEditedWebTextBook,
                onDismiss = viewModel::dismissWebTextEditor
            )
        }

        val crawlDraft = uiState.autoCrawlDraft
        if (crawlDraft != null) {
            val savedCrawlBatches by viewModel.savedCrawlBatches.collectAsStateWithLifecycle()
            AutoChapterCrawlerModal(
                draft = crawlDraft,
                seriesList = seriesList,
                defaultDirection = settings.defaultReadingDirection,
                isRunning = uiState.isAutoCrawling,
                progressText = uiState.autoCrawlProgressText,
                batchQueue = uiState.crawlBatchQueue,
                savedBatches = savedCrawlBatches,
                isLoadingNextPage = uiState.isLoadingNextCrawlPage,
                onAddSelectionToBatch = viewModel::addSelectionToCrawlBatch,
                onRemoveFromBatch = viewModel::removeFromCrawlBatch,
                onClearBatch = viewModel::clearCrawlBatch,
                onSaveNamedBatch = { batchName, type, links ->
                    viewModel.saveNamedCrawlBatch(
                        sourceUrl = crawlDraft.sourceUrl,
                        seriesTitle = crawlDraft.seriesTitle,
                        batchName = batchName,
                        targetType = type,
                        chapters = links
                    )
                },
                onLoadSavedBatch = viewModel::loadNamedCrawlBatchIntoQueue,
                onRenameSavedBatch = viewModel::renameNamedCrawlBatch,
                onDeleteSavedBatch = viewModel::deleteNamedCrawlBatch,
                onLoadNextPage = viewModel::loadNextCrawlTocPage,
                onDownloadAo3Official = { workId, title, sid, openAfter ->
                    viewModel.downloadAo3OfficialEpub(
                        workId = workId,
                        fallbackTitle = title,
                        seriesId = sid,
                        userAgent = "",
                        cookies = "",
                        openAfter = openAfter
                    )
                },
                onStartCrawl = { title, author, links, type, dir, sid, translateLang, openEditor, openReader, useLivePilot ->
                    viewModel.startAutoChapterCrawl(
                        draft = crawlDraft,
                        title = title,
                        author = author,
                        selectedLinks = links,
                        targetType = type,
                        readingDirection = dir,
                        seriesId = sid,
                        translateTargetLang = translateLang,
                        openEditorBeforeSave = openEditor,
                        openReaderAfter = openReader,
                        useLiveBrowserPilot = useLivePilot
                    )
                },
                onCancelCrawl = viewModel::cancelAutoChapterCrawl,
                onDismiss = viewModel::dismissAutoChapterCrawler
            )
        }

        uiState.crawlExtractionReport?.let { report ->
            CrawlExtractionReportDialog(
                report = report,
                onRetryFailed = { viewModel.retryFailedCrawlChapters(report) },
                onOpenPartial = { viewModel.dismissCrawlReport(openCreatedManga = true) },
                onDismiss = { viewModel.dismissCrawlReport(openCreatedManga = false) }
            )
        }

        val retryManga = uiState.webCaptureRetryManga
        if (retryManga != null && (uiState.webCaptureFailedImages.isNotEmpty() || uiState.webCaptureSmallOnlyCount > 0)) {
            WebCaptureRetryDialog(
                manga = retryManga,
                failedImages = uiState.webCaptureFailedImages,
                isRetrying = uiState.isCreatingWebManga,
                progress = uiState.webCreateProgress,
                diagnostics = uiState.webCaptureDiagnostics,
                originalResCount = uiState.webCaptureOriginalResCount,
                smallOnlyCount = uiState.webCaptureSmallOnlyCount,
                onRetryFailed = viewModel::retryFailedCapturedImages,
                onOpenPartial = { viewModel.dismissWebCaptureRetry(openManga = true) },
                onDismiss = { viewModel.dismissWebCaptureRetry(openManga = false) }
            )
        }

        if (uiState.showBackgroundTasksModal) {
            val backgroundTasks by viewModel.backgroundTasks.collectAsStateWithLifecycle()
            BackgroundTasksModal(
                tasks = backgroundTasks,
                onPauseTask = viewModel::pauseBackgroundTask,
                onResumeTask = viewModel::resumeBackgroundTask,
                onCancelTask = viewModel::cancelBackgroundTask,
                onRemoveTask = viewModel::removeBackgroundTask,
                onPauseAll = viewModel::pauseAllBackgroundTasks,
                onResumeAll = viewModel::resumeAllBackgroundTasks,
                onSwitchSource = viewModel::switchBackgroundTaskSource,
                onOpenCreatedBook = { viewModel.openBookFromBackgroundTask(it) },
                onOpenChapterMonitor = viewModel::openChapterMonitor,
                onPauseChapter = viewModel::pauseChapterDownload,
                onResumeChapter = viewModel::resumeChapterDownload,
                onRetryChapter = viewModel::retryChapterDownload,
                onRetryDocumentDelivery = viewModel::retryDocumentTranslationDelivery,
                onClearFinished = viewModel::clearFinishedBackgroundTasks,
                onDismiss = viewModel::dismissBackgroundTasksModal
            )
        }

        val activeMonitorId = uiState.activeChapterMonitorTaskId
        if (activeMonitorId != null) {
            val backgroundTasks by viewModel.backgroundTasks.collectAsStateWithLifecycle()
            val monitorTask = backgroundTasks.firstOrNull { it.id == activeMonitorId }
            if (monitorTask != null) {
                val monitorManga = monitorTask.createdMangaId?.let { mid -> mangas.firstOrNull { it.id == mid } }
                ChapterDownloadMonitorSheet(
                    task = monitorTask,
                    manga = monitorManga,
                    onPauseTask = viewModel::pauseBackgroundTask,
                    onResumeTask = viewModel::resumeBackgroundTask,
                    onCancelTask = viewModel::cancelBackgroundTask,
                    onPauseChapter = viewModel::pauseChapterDownload,
                    onResumeChapter = viewModel::resumeChapterDownload,
                    onRetryChapter = viewModel::retryChapterDownload,
                    onCancelChapter = viewModel::cancelChapterDownload,
                    onOpenMangaChapter = { mangaId, startPage ->
                        viewModel.openBookFromBackgroundTask(mangaId, startPage)
                    },
                    onDismiss = viewModel::dismissChapterMonitor
                )
            }
        }

        val detailsManga = mangas.firstOrNull { it.id == uiState.selectedDetailsMangaId }
        if (detailsManga != null) {
            val linkedSeries = seriesList.firstOrNull { it.id == detailsManga.seriesId }
            MangaDetailsModal(
                manga = detailsManga,
                series = linkedSeries,
                onDismiss = { viewModel.openDetails(null) },
                onRead = { viewModel.openMangaReader(detailsManga) },
                onToggleFavorite = { viewModel.toggleFavorite(detailsManga) },
                onToggleRead = { viewModel.toggleReadStatus(detailsManga) },
                onEdit = { viewModel.openEditModal(detailsManga.id) },
                onEditBookText = { viewModel.openWebTextEditorForManga(detailsManga) },
                onManageCollections = { viewModel.openCollectionAssignModal(detailsManga.id) },
                onManageChapters = { viewModel.openChapterManager(detailsManga.id) },
                onChangeCover = {
                    showMangaCoverPicker = detailsManga
                },
                onConvertToInternal = {
                    val uriStr = detailsManga.fileUri
                    if (!uriStr.isNullOrBlank()) {
                        viewModel.convertReferenceToInternal(detailsManga.id, Uri.parse(uriStr))
                    } else {
                        pendingConvertMangaId = detailsManga.id
                        convertInternalLauncher.launch(arrayOf("*/*"))
                    }
                },
                onRelinkFile = {
                    viewModel.setRelinkTarget(detailsManga.id)
                    relinkFileLauncher.launch(arrayOf("*/*"))
                },
                onDelete = { viewModel.openDeleteModal(detailsManga.id) },
                offlineRecord = offlineStatuses[detailsManga.id],
                onRetryMissingItems = { viewModel.retryMissingOfflineItems(detailsManga.id) },
                onTranslate = { viewModel.openLibraryTranslate(detailsManga.id) },
                onEnhanceQuality = { viewModel.openLibraryEnhancer(detailsManga.id) },
                vaultConfigured = vaultConfigured,
                vaultUnlocked = vaultUnlocked,
                vaultFolders = vaultFolders,
                onMoveToVault = { folderId -> viewModel.moveMangasToPrivateVault(setOf(detailsManga.id), folderId) },
                onUnlockVault = viewModel::unlockVault,
                onGoToPrivateVault = {
                    viewModel.openDetails(null)
                    viewModel.navigateToTab(NavTab.PRIVATE)
                },
                isOptimizingStorage = uiState.isOptimizingStorage,
                storageOptimizeProgress = uiState.storageOptimizeProgress,
                storageOptimizeDetail = uiState.storageOptimizeDetail,
                onOptimizeStorage = { preset ->
                    viewModel.optimizeMangaStorage(detailsManga.id, preset)
                }
            )
        }

        showMangaCoverPicker?.let { coverTarget ->
            val coverCandidates = remember(mangas) {
                mangas.filter { it.coverPath.isNotBlank() }.sortedBy { it.title.lowercase() }
            }
            AlertDialog(
                onDismissRequest = { showMangaCoverPicker = null },
                containerColor = kuro.bgCard,
                title = {
                    Text(
                        text = if (kuroStrings.isEnglish) "Change cover" else "Cambiar portada",
                        color = kuro.textPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                pendingCoverManga = coverTarget
                                showMangaCoverPicker = null
                                coverPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (kuroStrings.isEnglish) "  Choose from gallery" else "  Elegir imagen de galería",
                                maxLines = 1
                            )
                        }
                        if (coverCandidates.isNotEmpty()) {
                            Text(
                                text = if (kuroStrings.isEnglish) "Or use another item's cover:" else "O usar la portada de cualquier obra:",
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.textSecondary
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                            ) {
                                items(coverCandidates, key = { it.id }) { candidate ->
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                viewModel.updateMangaCoverPath(coverTarget, candidate.coverPath)
                                                showMangaCoverPicker = null
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.72f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(
                                                    width = if (coverTarget.coverPath == candidate.coverPath) 2.dp else 1.dp,
                                                    color = if (coverTarget.coverPath == candidate.coverPath) kuro.accent else kuro.border,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                        ) {
                                            MangaCoverImage(candidate.coverPath, candidate.title, Modifier.fillMaxSize())
                                        }
                                        Text(
                                            text = candidate.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showMangaCoverPicker = null }) {
                        Text(if (kuroStrings.isEnglish) "Close" else "Cerrar", color = kuro.textSecondary)
                    }
                }
            )
        }

        if (uiState.isImportOpen) {
            val targetSeriesTitle = seriesList.firstOrNull { it.id == uiState.importTargetSeriesId }?.title
            ImportModal(
                defaultStrategy = settings.defaultImportStrategy,
                isImporting = uiState.isImporting,
                queue = uiState.importQueue,
                targetSeriesTitle = targetSeriesTitle,
                seriesList = seriesList,
                defaultDirection = settings.defaultReadingDirection,
                isCreating = uiState.isCreatingWebManga,
                createProgress = uiState.webCreateProgress,
                onPickFiles = { strategy ->
                    pendingImportStrategy = strategy
                    importFilesLauncher.launch(arrayOf("*/*"))
                },
                onPickFolder = { strategy ->
                    pendingImportStrategy = strategy
                    importFolderLauncher.launch(null)
                },
                onCreateLocalManga = viewModel::createLocalMangaFromChapters,
                onCreateLocalEpub = viewModel::createLocalEpubFromChapters,
                onDismiss = viewModel::closeImportModal
            )
        }

        val editingManga = mangas.firstOrNull { it.id == uiState.editingMangaId }
        if (editingManga != null) {
            EditMetadataModal(
                manga = editingManga,
                seriesList = seriesList,
                onDismiss = { viewModel.openEditModal(null) },
                onSave = viewModel::saveManga,
                onAssignSeries = { newSeriesId, volNum, volLabel ->
                    if (newSeriesId == null) {
                        viewModel.removeTomeFromSeries(editingManga.id)
                    } else {
                        viewModel.addTomeToSeries(newSeriesId, editingManga.id, volNum, volLabel)
                    }
                }
            )
        }

        val colTargetManga = mangas.firstOrNull { it.id == uiState.collectionTargetMangaId }
        if (colTargetManga != null) {
            AddToCollectionModal(
                manga = colTargetManga,
                collections = collections,
                onDismiss = { viewModel.openCollectionAssignModal(null) },
                onSave = { colIds -> viewModel.updateMangaCollections(colTargetManga, colIds) }
            )
        }

        val chapManga = mangas.firstOrNull { it.id == uiState.chapterManagerMangaId }
        if (chapManga != null) {
            ChapterManagerModal(
                manga = chapManga,
                onDismiss = { viewModel.openChapterManager(null) },
                onReadChapter = { startPage -> viewModel.openMangaReader(chapManga, startPage) },
                onUpdateManga = viewModel::saveManga
            )
        }

        val deleteTarget = mangas.firstOrNull { it.id == uiState.deleteTargetMangaId }
        if (deleteTarget != null) {
            DeleteMangaModal(
                manga = deleteTarget,
                onDismiss = { viewModel.openDeleteModal(null) },
                onDeleteInternalOnly = { viewModel.deleteManga(deleteTarget.id, internalOnly = true) },
                onDeleteComplete = { viewModel.deleteManga(deleteTarget.id, internalOnly = false) }
            )
        }

        uiState.diagnosticsReport?.let { report ->
            DiagnosticsModal(
                report = report,
                onRelinkFile = { m ->
                    viewModel.setRelinkTarget(m.id)
                    relinkFileLauncher.launch(arrayOf("*/*"))
                },
                onDismiss = viewModel::clearDiagnostics
            )
        }

        uiState.pendingRestoreInspection?.let { inspection ->
            RestorePreviewModal(
                inspection = inspection,
                onResolve = { resolution, clearFirst ->
                    viewModel.applyRestoreWithResolution(resolution, clearFirst)
                },
                onDismiss = viewModel::clearRestoreInspection
            )
        }

        BackupProgressAndResultDialogs(
            progressText = uiState.backupProgressText,
            summary = uiState.restoreSummary,
            onDismissSummary = viewModel::dismissRestoreSummary
        )

        if (uiState.showAudiobookSheet) {
            AudiobookPlayerSheet(
                controller = viewModel.audiobookController,
                onPersistVoicePrefs = viewModel::persistAudiobookPrefs,
                onDismiss = viewModel::dismissAudiobookSheet
            )
        }

        if (uiState.showMusicPlayerSheet) {
            MusicPlayerSheet(
                playerState = musicPlayerState,
                playlists = musicPlaylists,
                currentLyrics = musicLyricsUiState.entry,
                isLoadingLyrics = musicLyricsUiState.isLoading,
                lyricsSearchResults = musicLyricsUiState.searchResults,
                isSearchingLyrics = musicLyricsUiState.isSearching,
                lyricsSearchError = musicLyricsUiState.searchError,
                initialShowLyrics = uiState.musicPlayerOpenToLyrics,
                onDismiss = viewModel::dismissMusicPlayerSheet,
                onTogglePlayPause = viewModel.musicPlayerController::togglePlayPause,
                onNext = viewModel.musicPlayerController::playNext,
                onPrevious = viewModel.musicPlayerController::playPrevious,
                onSeekTo = viewModel.musicPlayerController::seekTo,
                onToggleShuffle = viewModel.musicPlayerController::toggleShuffle,
                onCycleRepeat = viewModel.musicPlayerController::cycleRepeatMode,
                onToggleFavorite = viewModel::toggleMusicFavorite,
                onJumpQueueIndex = viewModel.musicPlayerController::jumpToQueueIndex,
                onRemoveQueueIndex = viewModel.musicPlayerController::removeFromQueue,
                onMoveQueueItem = viewModel.musicPlayerController::moveQueueItem,
                onAddTrackToPlaylist = viewModel::addMusicTrackToPlaylist,
                onCreatePlaylistWithTrack = viewModel::createMusicPlaylistWithTrack,
                onSaveLyricsManual = viewModel::saveMusicLyricsManual,
                onApplySearchedLyrics = viewModel::applySearchedMusicLyrics,
                onDeleteLyrics = viewModel::deleteMusicLyrics,
                onSearchLyricsOnline = viewModel::searchMusicLyricsOnline,
                onClearLyricsSearch = viewModel::clearMusicLyricsSearch,
                onToggleAutoPlay = viewModel.musicPlayerController::toggleAutoPlay,
                onSelectEqualizerPreset = viewModel.musicPlayerController::setEqualizerPreset,
                onSetSleepTimer = viewModel.musicPlayerController::setSleepTimer,
                onDownloadCurrentStream = viewModel::downloadMusicTrack,
                onAdjustLyricsOffset = viewModel::adjustMusicLyricsOffset,
                onUpdateTrackMetadata = viewModel::updateMusicTrackMetadata
            )
        }

        VideoDownloaderModalHost(
            viewModel = viewModel,
            videoFolders = videoFolders
        )

        AutoNovelPipelineModalHost(viewModel = viewModel)

        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
            AutoMangaPipelineModalHost(
                viewModel = viewModel,
                seriesList = seriesList
            )
        }

        val translateManga = mangas.firstOrNull { it.id == uiState.translateTargetMangaId }
        if (translateManga != null) {
            val backgroundTasks by viewModel.backgroundTasks.collectAsStateWithLifecycle()
            LibraryTranslateModal(
                manga = translateManga,
                settings = settings,
                backgroundTasks = backgroundTasks,
                seriesList = seriesList,
                autoOpenPortalNonce = uiState.autoOpenTranslatePortalNonce,
                autoOpenProvider = uiState.autoOpenTranslateProvider,
                autoOpenTargetLang = uiState.autoOpenTranslateTargetLang,
                onConsumeAutoOpenPortal = viewModel::consumeAutoOpenTranslatePortal,
                onUpdateSettings = viewModel::updateSettings,
                onEnqueueTranslation = { outputName, sourceLang, targetLang, sid, keepOriginal, localCopy, provider, exportTreeUri, autoImport ->
                    viewModel.enqueueDocumentTranslationTask(
                        sourceManga = translateManga,
                        inputFileCopy = localCopy,
                        outputDisplayName = outputName,
                        author = translateManga.author,
                        description = translateManga.description,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        seriesId = sid,
                        keepOriginal = keepOriginal,
                        provider = provider,
                        exportTreeUri = exportTreeUri,
                        autoImportToLibrary = autoImport,
                        closeTranslatorModal = false
                    ).id
                },
                onImportInteractiveFile = { translatedFile, isPdf, outputTitle, sid, keepOriginal, coverBytes, engineLabel, targetLang, exportTreeUri, autoImport ->
                    viewModel.importTranslatedDocumentToLibrary(
                        sourceManga = translateManga,
                        translatedFile = translatedFile,
                        isPdf = isPdf,
                        outputTitle = outputTitle,
                        seriesId = sid,
                        keepOriginal = keepOriginal,
                        coverBytes = coverBytes,
                        engineLabel = engineLabel,
                        targetLang = targetLang,
                        exportTreeUri = exportTreeUri,
                        autoImportToLibrary = autoImport
                    )
                },
                onPauseTask = viewModel::pauseBackgroundTask,
                onResumeTask = viewModel::resumeBackgroundTask,
                onRetryDelivery = viewModel::retryDocumentTranslationDelivery,
                onOpenTranslatedBook = { bookId ->
                    viewModel.dismissLibraryTranslate()
                    viewModel.openBookFromBackgroundTask(bookId)
                },
                onDismiss = viewModel::dismissLibraryTranslate
            )
        }

        if (enhancerState.isOpen) {
            val visualLibraryItems = remember(mangas) {
                mangas.filter { it.format.isMangaFormat }
            }
            LibraryEnhancerModal(
                state = enhancerState,
                visualLibraryItems = visualLibraryItems,
                onSelectManga = viewModel::selectEnhancerManga,
                onPickDeviceImages = viewModel::loadDeviceImagesForEnhancer,
                onSelectAiModel = viewModel::selectAiModel,
                onToggleAutoSelectModel = viewModel::setAiAutoSelectModel,
                onDownloadAiModel = viewModel::downloadAiModel,
                onCancelAiModelDownload = viewModel::cancelAiModelDownload,
                onDeleteAiModel = viewModel::deleteAiModel,
                onLoadOriginalPreview = viewModel::loadEnhancerOriginalPreview,
                onClearPreview = viewModel::clearEnhancerPreview,
                onRequestPreview = viewModel::requestEnhancerPreview,
                onStartEnhance = viewModel::startMangaEnhancement,
                onCancelEnhance = viewModel::cancelMangaEnhancement,
                onOpenEnhancedManga = { enhancedManga ->
                    viewModel.dismissLibraryEnhancer()
                    viewModel.openMangaReader(enhancedManga)
                },
                onExportPreviewBitmapToDevice = viewModel::exportSinglePreviewBitmapToDevice,
                onExportEnhancedToDevice = viewModel::exportEnhancedResultToDevice,
                onDismiss = viewModel::dismissLibraryEnhancer
            )
        }

        if (uiState.showWordBridgeCloudPortal) {
            val cloudPkg = remember {
                com.example.data.web.DocumentWebTranslatorEngine.prepareStandaloneWordBridgePortalPackage(context)
            }
            InAppTranslationPortalDialog(
                pkg = cloudPkg,
                outputTitle = "WordBridge",
                targetLang = settings.webTranslationTargetLang.takeIf { it.isNotBlank() && it != "auto" } ?: "es",
                adGuardEnabled = settings.adGuardDnsEnabled,
                onImportFinalized = { finalized ->
                    val derivedTitle = finalized.file.nameWithoutExtension
                        .replace('_', ' ')
                        .trim()
                        .ifBlank { "Documento WordBridge" }
                    viewModel.importTranslatedDocumentToLibrary(
                        sourceManga = null,
                        translatedFile = finalized.file,
                        isPdf = finalized.isPdf,
                        outputTitle = derivedTitle,
                        seriesId = null,
                        keepOriginal = true,
                        coverBytes = finalized.coverBytes,
                        engineLabel = finalized.engineLabel,
                        targetLang = settings.webTranslationTargetLang.takeIf { it.isNotBlank() && it != "auto" } ?: "es",
                        exportTreeUri = null,
                        autoImportToLibrary = true
                    )
                },
                onOpenInKuro = { bookId ->
                    runCatching { cloudPkg.workDir.deleteRecursively() }
                    viewModel.dismissWordBridgeCloudPortal()
                    viewModel.openBookFromBackgroundTask(bookId)
                },
                onDismiss = {
                    runCatching { cloudPkg.workDir.deleteRecursively() }
                    viewModel.dismissWordBridgeCloudPortal()
                }
            )
        }
        }
    }
}

@Composable
private fun MinimizedProcessBannersHost(viewModel: KuroViewModel) {
    val kuro = LocalKuroColors.current
    val en = LocalKuroStrings.current.isEnglish
    val backgroundTasks by viewModel.backgroundTasks.collectAsStateWithLifecycle()
    val videoDownloaderState by viewModel.videoDownloaderState.collectAsStateWithLifecycle()
    val externalWebDownloadState by viewModel.externalWebDownloadState.collectAsStateWithLifecycle()
    val autoMangaState by viewModel.autoMangaDownloaderState.collectAsStateWithLifecycle()
    val autoNovelState by viewModel.autoNovelDownloaderState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BackgroundTaskMiniBanner(
        tasks = backgroundTasks,
        onOpenTasks = viewModel::openBackgroundTasksModal
    )

    val hudBlockingBanner = uiState.currentTab == NavTab.WEB && uiState.isInteractiveHudForegroundVisible
    val showMinimizedCbzBanner = (uiState.isCreatingWebManga || uiState.isInteractivePreparingCbz) &&
        !uiState.showStagedMangaReviewDialog &&
        !uiState.showCbzProgressModal &&
        !hudBlockingBanner
    if (showMinimizedCbzBanner) {
        val isPrep = uiState.isInteractivePreparingCbz && !uiState.isCreatingWebManga
        val done = uiState.webCreateProgress?.first ?: 0
        val total = uiState.webCreateProgress?.second ?: 0
        val pct = if (total > 0) ((done * 100) / total).coerceIn(0, 100) else 0
        val bannerText = if (isPrep) {
            val prepTitle = uiState.interactivePrepareTitle.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
            val prepStatus = uiState.interactivePrepareStatusText.orEmpty().ifBlank { if (en) "Preparing images…" else "Preparando imágenes…" }
            "$prepTitle$prepStatus"
        } else {
            val buildTitle = uiState.webCreateTitle.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
            if (total > 0) {
                if (en) "${buildTitle}Packaging .cbz ($done/$total pages) · $pct%" else "${buildTitle}Empaquetando .cbz ($done/$total págs.) · $pct%"
            } else {
                if (en) "${buildTitle}Packaging .cbz…" else "${buildTitle}Empaquetando .cbz…"
            }
        }
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable { viewModel.openActiveCbzBuildDetails() }
                .testTag("minimized_cbz_packaging_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                CircularProgressIndicator(
                    color = kuro.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isPrep && total > 0) {
                        LinearProgressIndicator(
                            progress = { (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            color = kuro.accent,
                            trackColor = kuro.bgElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            color = kuro.accent,
                            trackColor = kuro.bgElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
                IconButton(
                    onClick = viewModel::cancelWebMangaCreation,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Close, if (en) "Cancel packaging" else "Cancelar empaquetado", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    if ((videoDownloaderState.isDownloading || videoDownloaderState.isResolving) && !videoDownloaderState.isOpen) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable { viewModel.openVideoUrlDownloader() }
                .testTag("minimized_video_downloader_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                CircularProgressIndicator(
                    color = kuro.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = videoDownloaderState.pageTitle.ifBlank {
                            when {
                                videoDownloaderState.isDownloading && videoDownloaderState.musicBatchTotalCount > 0 ->
                                    if (en) "Downloading music" else "Descargando música"
                                videoDownloaderState.isDownloading ->
                                    if (en) "Downloading video" else "Descargando vídeo"
                                else ->
                                    if (en) "Analyzing link" else "Analizando enlace"
                            }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val ytdlpPct = videoDownloaderState.ytdlpPercent?.takeIf { it > 0f }
                    val pctText = if (videoDownloaderState.isDownloading && videoDownloaderState.musicBatchTotalCount > 0) {
                        val base = if (en) {
                            "${videoDownloaderState.musicBatchCompletedCount}/${videoDownloaderState.musicBatchTotalCount} tracks"
                        } else {
                            "${videoDownloaderState.musicBatchCompletedCount}/${videoDownloaderState.musicBatchTotalCount} canciones"
                        }
                        if (videoDownloaderState.musicBatchCurrentTitle.isNotBlank()) {
                            "$base · ${videoDownloaderState.musicBatchCurrentTitle}"
                        } else {
                            base
                        }
                    } else if (videoDownloaderState.isDownloading && ytdlpPct != null) {
                        val speedSuffix = if (videoDownloaderState.speedBytesPerSec > 0L) {
                            " · ${KuroDownloadWorker.formatSpeedBytesPerSec(videoDownloaderState.speedBytesPerSec)}"
                        } else ""
                        "${ytdlpPct.toInt()}%$speedSuffix"
                    } else if (videoDownloaderState.isDownloading && videoDownloaderState.totalBytes > 0L) {
                        val pct = ((videoDownloaderState.downloadedBytes * 100L) / videoDownloaderState.totalBytes).coerceIn(0L, 100L)
                        "$pct% · ${KuroDownloadWorker.formatSpeedBytesPerSec(videoDownloaderState.speedBytesPerSec)}"
                    } else {
                        videoDownloaderState.downloadStatusText.ifBlank {
                            videoDownloaderState.resolveStatusText.ifBlank {
                                if (en) "In background · Tap to open" else "En segundo plano · Toca para abrir"
                            }
                        }
                    }
                    Text(
                        text = pctText,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        if (videoDownloaderState.isDownloading) viewModel.cancelVideoDownloaderJob()
                        else viewModel.cancelVideoResolveJob()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Close, if (en) "Cancel video" else "Cancelar vídeo", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    if (externalWebDownloadState.isDownloading) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .testTag("minimized_external_web_download_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                CircularProgressIndicator(
                    color = kuro.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = externalWebDownloadState.filename.ifBlank { if (en) "Downloading from web" else "Descargando de la web" },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val pctText = if (externalWebDownloadState.totalBytes > 0L) {
                        val pct = ((externalWebDownloadState.downloadedBytes * 100L) / externalWebDownloadState.totalBytes).coerceIn(0L, 100L)
                        "$pct% · ${KuroDownloadWorker.formatSpeedBytesPerSec(externalWebDownloadState.speedBytesPerSec)}"
                    } else if (externalWebDownloadState.downloadedBytes > 0L) {
                        "${VideoDownloadForegroundService.formatBytesShort(externalWebDownloadState.downloadedBytes)} · ${KuroDownloadWorker.formatSpeedBytesPerSec(externalWebDownloadState.speedBytesPerSec)}"
                    } else {
                        externalWebDownloadState.statusText.ifBlank { if (en) "In background" else "En segundo plano" }
                    }
                    Text(
                        text = pctText,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = viewModel::cancelExternalWebBackgroundDownload,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Close, if (en) "Cancel web download" else "Cancelar descarga web", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    if (autoNovelState.phase.isRunning && !autoNovelState.isOpen) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable { viewModel.openAutoNovelPipelineModal() }
                .testTag("minimized_auto_novel_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                CircularProgressIndicator(
                    color = kuro.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (en) "Auto Novel" else "Novela automática",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = autoNovelState.statusText.ifBlank { if (en) "In background · Tap to open" else "En segundo plano · Toca para abrir" },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = viewModel::cancelAutoNovelPipeline,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Close, if (en) "Cancel novel" else "Cancelar novela", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun VideoDownloaderModalHost(
    viewModel: KuroViewModel,
    videoFolders: List<com.example.data.model.VideoFolder>
) {
    val videoDownloaderState by viewModel.videoDownloaderState.collectAsStateWithLifecycle()
    if (videoDownloaderState.isOpen) {
        VideoDownloaderModal(
            state = videoDownloaderState,
            folders = videoFolders,
            onUrlChange = viewModel::updateVideoDownloaderUrl,
            onManualDownloaderPageUrlChange = viewModel::updateManualDownloaderPageUrl,
            onResolveUrl = viewModel::resolveVideoDownloaderUrl,
            onResolveWithManualPage = viewModel::resolveVideoDownloaderWithManualPage,
            onDownloadOnWeb = viewModel::openWebSearchForVideoUrl,
            onSelectVideo = viewModel::selectVideoDownloaderItem,
            onSelectQuality = viewModel::selectVideoDownloaderQuality,
            onSelectFolder = viewModel::selectVideoDownloaderFolder,
            onSelectDestination = viewModel::selectVideoDownloaderDestination,
            onStartDownload = { video, option, customTitle, folderId, destination ->
                viewModel.startVideoOptionDownload(video, option, customTitle, folderId, destination)
            },
            onCancelResolve = viewModel::cancelVideoResolveJob,
            onPauseDownload = viewModel::pauseVideoDownloaderJob,
            onResumeDownload = viewModel::resumeVideoDownloaderJob,
            onCancelDownload = viewModel::cancelVideoDownloaderJob,
            onPlayCompletedVideo = { vid ->
                viewModel.dismissVideoDownloader()
                viewModel.playVideo(vid)
            },
            onOpenInWebBrowser = { url ->
                viewModel.dismissVideoDownloader()
                viewModel.openWebUrl(url)
                viewModel.navigateToTab(NavTab.WEB)
            },
            onToggleMusicTrack = viewModel::toggleExternalMusicTrack,
            onSelectAllMusicTracks = viewModel::selectAllExternalMusicTracks,
            onSelectAudioFormat = viewModel::selectExternalAudioFormat,
            onMusicFolderNameChange = viewModel::updateExternalMusicFolderName,
            onStartMusicDownload = viewModel::startExternalMusicDownload,
            onOpenKuroMusic = {
                viewModel.dismissVideoDownloader()
                viewModel.selectKuroMusicTab(com.example.data.music.KuroMusicTab.LIBRARY)
                viewModel.navigateToTab(NavTab.MULTIMEDIA)
            },
            onSwitchToMangaUrl = if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                {
                    viewModel.dismissVideoDownloader()
                    viewModel.openAutoMangaPipelineModal()
                }
            } else null,
            onDismiss = viewModel::dismissVideoDownloader
        )
    }
}

@Composable
private fun AutoNovelPipelineModalHost(viewModel: KuroViewModel) {
    val autoNovelState by viewModel.autoNovelDownloaderState.collectAsStateWithLifecycle()
    val eyeChallenge by com.example.data.web.KuroBrowserEye.activeChallenge.collectAsStateWithLifecycle()
    if (autoNovelState.isOpen) {
        BackHandler {
            if (eyeChallenge != null) {
                eyeChallenge?.onCancel?.invoke()
            } else {
                viewModel.dismissAutoNovelPipelineModal()
            }
        }
        AutoNovelPipelineModal(
            state = autoNovelState,
            eyeChallenge = eyeChallenge,
            onUrlChange = viewModel::updateAutoNovelUrl,
            onSourceChange = viewModel::updateAutoNovelSource,
            onTranslateEnabledChange = viewModel::updateAutoNovelTranslateEnabled,
            onProviderChange = viewModel::updateAutoNovelProvider,
            onTargetLangChange = viewModel::updateAutoNovelTargetLang,
            onStartPipeline = viewModel::startAutoNovelPipeline,
            onRetryTranslation = viewModel::retryAutoNovelTranslation,
            onCancelPipeline = viewModel::cancelAutoNovelPipeline,
            onResetToInput = viewModel::resetAutoNovelToInput,
            onReadCreated = { created ->
                viewModel.dismissAutoNovelPipelineModal()
                viewModel.openMangaReader(created)
            },
            onOpenInBrowser = { url ->
                viewModel.dismissAutoNovelPipelineModal()
                viewModel.openWebUrl(url)
                viewModel.navigateToTab(NavTab.WEB)
            },
            onStartLiveWebPilot = { url, lang ->
                viewModel.startNovelLiveAutoPilotFromUrl(url, lang)
            },
            onDismiss = viewModel::dismissAutoNovelPipelineModal
        )
    } else if (eyeChallenge != null) {
        com.example.ui.modals.KuroBrowserEyeChallengeDialog(challenge = eyeChallenge!!)
    }
}

@Composable
private fun AutoMangaPipelineModalHost(
    viewModel: KuroViewModel,
    seriesList: List<com.example.data.model.Series>
) {
    val autoMangaState by viewModel.autoMangaDownloaderState.collectAsStateWithLifecycle()
    if (autoMangaState.isOpen) {
        BackHandler { viewModel.dismissAutoMangaPipelineModal() }
        AutoMangaPipelineModal(
            state = autoMangaState,
            seriesList = seriesList,
            onUrlChange = viewModel::updateAutoMangaUrl,
            onManualPageUrlChange = viewModel::updateManualMangaPageUrl,
            onDirectionChange = viewModel::updateAutoMangaDirection,
            onAnalyzeUrl = viewModel::analyzeAutoMangaUrl,
            onResolveWithManualPage = viewModel::resolveAutoMangaWithManualPage,
            onSearchGoogle = viewModel::openWebSearchForMangaUrl,
            onCancelAnalysis = viewModel::cancelAutoMangaAnalysis,
            onResetToInput = viewModel::resetAutoMangaToInput,
            onTitleChange = viewModel::updateAutoMangaTitle,
            onAuthorChange = viewModel::updateAutoMangaAuthor,
            onSelectSeries = viewModel::selectAutoMangaSeries,
            onChapterFilterChange = viewModel::updateAutoMangaFilterQuery,
            onToggleChapter = viewModel::toggleAutoMangaChapter,
            onMoveChapterUp = viewModel::moveAutoMangaChapterUp,
            onMoveChapterDown = viewModel::moveAutoMangaChapterDown,
            onEditChapterUrl = viewModel::updateAutoMangaChapterUrl,
            onSelectAll = viewModel::selectAllAutoMangaChapters,
            onSelectNone = viewModel::selectNoAutoMangaChapters,
            onInvertSelection = viewModel::invertAutoMangaChapters,
            onToggleReverseOrder = viewModel::toggleAutoMangaReverseOrder,
            onSelectFromCurrentChapterOnly = viewModel::selectFromCurrentAutoMangaChapter,
            onSelectCurrentChapterSingle = viewModel::selectOnlyCurrentAutoMangaChapter,
            onRangeFromChange = viewModel::updateAutoMangaRangeFrom,
            onRangeToChange = viewModel::updateAutoMangaRangeTo,
            onApplyRange = viewModel::applyAutoMangaRange,
            onLoadNextPage = viewModel::loadMoreAutoMangaChapters,
            onToggleLiveBrowserPilot = viewModel::toggleAutoMangaLivePilot,
            onStartAutoMangaCrawl = { draft, title, author, selectedLinks, readingDirection, seriesId, useLivePilot ->
                viewModel.dismissAutoMangaPipelineModal()
                viewModel.startAutoChapterCrawl(
                    draft = draft,
                    title = title,
                    author = author,
                    selectedLinks = selectedLinks,
                    targetType = CrawlTargetType.MANGA,
                    readingDirection = readingDirection,
                    seriesId = seriesId,
                    translateTargetLang = null,
                    openEditorBeforeSave = false,
                    openReaderAfter = false,
                    useLiveBrowserPilot = useLivePilot
                )
            },
            onOpenInBrowser = { url ->
                viewModel.dismissAutoMangaPipelineModal()
                viewModel.openWebUrl(url)
                viewModel.navigateToTab(NavTab.WEB)
            },
            onSwitchToVideoUrl = {
                viewModel.dismissAutoMangaPipelineModal()
                viewModel.openVideoUrlDownloader()
            },
            onDismiss = viewModel::dismissAutoMangaPipelineModal
        )
    }
}
