package com.example.ui

import android.app.Application
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.account.AccountSyncPreferences
import com.example.data.account.AccountTransparencySummary
import com.example.data.account.KuroAccountManager
import com.example.data.local.KuroDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.AppSettings
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupExportFormat
import com.example.data.model.BackupScope
import com.example.data.model.Bookmark
import com.example.data.model.Collection
import com.example.data.model.CrawlExtractionReport
import com.example.data.model.CrawlFailedChapter
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.DuplicateConflictResolution
import com.example.data.model.EditableTextChapter
import com.example.data.model.EditableWebBookPayload
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.ImportItemStatus
import com.example.data.model.ImportQueueItem
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.LocalBookChapterDraft
import com.example.data.model.LocalMangaChapterDraft
import com.example.data.model.MangaAutoPilotState
import com.example.data.model.MangaAutoPilotStep
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReaderSettings
import com.example.data.model.SavedWebPage
import com.example.data.model.Series
import com.example.data.model.SortOption
import com.example.data.model.StagedWebChapter
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.ViewMode
import com.example.data.model.WebBookmark
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebHistoryItem
import com.example.data.model.WebNovelDraft
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.audio.AudiobookPlaybackState
import com.example.data.audio.AudiobookTextExtractor
import com.example.data.audio.AudiobookTtsController
import com.example.data.model.BookBookmark
import com.example.data.model.BookNote
import com.example.data.model.BookReadingProfile
import com.example.data.model.CapturedImageDiagnostic
import com.example.data.model.DiscoveredChapterStatus
import com.example.data.model.MangaReadingProfile
import com.example.data.model.PrivateContentType
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.ReadingTimeStats
import com.example.data.model.SavedBatchChapterEntry
import com.example.data.model.SavedCrawlBatch
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.data.model.WebTabState
import com.example.data.parser.FileParserService
import com.example.data.repository.BackupInspection
import com.example.data.repository.BookNotesStore
import com.example.data.repository.FailedOfflineItem
import com.example.data.repository.FileDiagnosticsReport
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineCompletenessRecord
import com.example.data.repository.OfflineStatusStore
import com.example.data.web.DocumentWebTranslatorEngine
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.repository.RestoreSummary
import com.example.data.repository.StorageUsageStats
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticEvent
import com.example.data.system.KuroDiagnostics
import com.example.data.vault.PrivateVaultManager
import com.example.data.video.DashMediaMuxer
import com.example.data.video.VideoCompressionPreset
import com.example.data.video.VideoDownloadForegroundService
import com.example.data.video.VideoLibraryManager
import com.example.data.video.VideoStorageOptimizer
import com.example.data.music.KuroMusicDetailPage
import com.example.data.music.KuroMusicHomeChip
import com.example.data.music.KuroMusicHomeFeed
import com.example.data.music.KuroMusicHomeShelf
import com.example.data.music.KuroMusicInnertubeService
import com.example.data.music.KuroMusicMoodGenre
import com.example.data.music.KuroMusicMoodSection
import com.example.data.music.KuroMusicTab
import com.example.data.music.KuroMusicSearchFilter
import com.example.data.music.KuroMusicShelfItem
import com.example.data.music.MusicDownloaderService
import com.example.data.music.MusicDownloadTask
import com.example.data.music.MusicLibraryManager
import com.example.data.music.MusicLyricsEntry
import com.example.data.music.MusicLyricsSearchCandidate
import com.example.data.music.MusicLyricsStore
import com.example.data.music.MusicPlayerController
import com.example.data.music.MusicPlayerUiState
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicSearchResult
import com.example.data.music.MusicSearchResultType
import com.example.data.music.MusicTrack
import com.example.data.music.YtmAccountLibraryState
import com.example.data.music.YtmAccountSession
import com.example.data.music.YtmChannelOption
import com.example.data.model.isProtectedDefaultBookmark
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskManager
import com.example.data.web.BackgroundTaskManagerRegistry
import com.example.data.web.BackgroundTaskStatus
import com.example.data.web.CrawlBatchStore
import com.example.data.web.DetectedWebVideoItem
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.DownloadPausedException
import com.example.data.web.DynamicWebSearchVideoDownloader
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.FastDownloadResult
import com.example.data.web.HighSpeedDownloadEngine
import com.example.data.web.ManualMangaStagingStore
import com.example.data.web.NovelAcquisitionSource
import com.example.data.web.NovelEpubAcquisitionResult
import com.example.data.web.OnlineVideoDownloaderService
import com.example.data.web.SeriesMetadataLookup
import com.example.data.web.TelegramWebVideoEngine
import com.example.data.web.TranslationProgress
import com.example.data.web.VideoQualityOption
import com.example.data.web.MangaCompressionPreset
import com.example.data.web.MangaStorageOptimizer
import com.example.data.web.WebMangaCreator
import com.example.data.web.WebSeriesCrawler
import com.example.data.web.WebTextStorage
import com.example.data.web.WebTranslatorService
import com.example.data.web.WpDownloaderService
import com.example.data.web.YoutubeHybridExtractor
import com.example.ui.editor.VideoEditorController
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.example.data.ai.AiDeviceProfiler
import com.example.data.ai.AiModelCatalog
import com.example.data.ai.AiOutputScale
import com.example.data.ai.AiRamBudgetManager
import com.example.data.ai.AiTileQualityMode
import com.example.data.ai.LocalAiModelInstallStatus
import com.example.data.ai.LocalAiModelManager
import com.example.data.ai.LocalAiModelSpec
import android.media.MediaMetadataRetriever
import com.example.data.music.ExternalAudioFormat
import com.example.data.music.ExternalMusicLinkResolver
import com.example.data.web.MangaQualityEnhancerEngine
import com.example.ui.modals.AutoMangaDownloaderUiState
import com.example.ui.modals.AutoMangaPhase
import com.example.ui.modals.AutoNovelDownloaderUiState
import com.example.ui.modals.AutoNovelPhase
import com.example.ui.modals.ExternalDownloaderMediaMode
import com.example.ui.modals.LibraryEnhancerUiState
import com.example.ui.modals.VideoDownloaderEntryMode
import com.example.ui.modals.VideoDownloaderUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class NavTab(val label: String) {
    HOME("Inicio"),
    LIBRARY("Biblioteca"),
    WEB("Web"),
    DOWNLOADS("Descargas"),
    MULTIMEDIA("Kuro Music"),
    EDITOR("Editor"),
    PRIVATE("Privado"),
    SERIES("Series"),
    COLLECTIONS("Colecciones"),
    HISTORY("Historial"),
    SETTINGS("Ajustes"),
    AI_GENERATOR("Generador IA")
}

data class ExternalWebBackgroundDownloadState(
    val isDownloading: Boolean = false,
    val filename: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val statusText: String = ""
)

data class KuroUiState(
    val currentTab: NavTab = NavTab.HOME,
    val isLoading: Boolean = true,
    val showOnboarding: Boolean = false,
    val selectedSeriesId: String? = null,
    val selectedCollectionId: String? = null,
    val libraryMediaShelf: String = "all",
    // Reader
    val activeReaderManga: MangaItem? = null,
    val readerStartPage: Int = 1,
    val isReaderMinimized: Boolean = false,
    // Video & Private Vault Active Playback
    val activeVideo: VideoItem? = null,
    val activePrivateItemId: String? = null,
    // Music Zone & Dedicated Music Player
    val videosZoneSection: String = "videos",
    val showMusicPlayerSheet: Boolean = false,
    val musicPlayerOpenToLyrics: Boolean = false,
    // Audiobook
    val showAudiobookSheet: Boolean = false,
    // Web Browser & Capture (Multi-Tab)
    val webTabs: List<WebTabState> = listOf(WebTabState(id = "tab_main")),
    val activeWebTabId: String = "tab_main",
    val webCurrentUrl: String? = null,
    val pendingWebRestoreScrollY: Int = 0,
    val webCaptureDraft: WebCaptureDraft? = null,
    val stagedWebChapters: List<StagedWebChapter> = emptyList(),
    val stagedMangaTitle: String = "",
    val stagedMangaAuthor: String = "",
    val stagedMangaDirection: ReadingDirection? = null,
    val stagedMangaSeriesId: String? = null,
    val showStagedMangaReviewDialog: Boolean = false,
    val webCaptureRetryManga: MangaItem? = null,
    val webCaptureFailedImages: List<ExtractedWebImage> = emptyList(),
    val webCaptureDiagnostics: List<CapturedImageDiagnostic> = emptyList(),
    val webCaptureOriginalResCount: Int = 0,
    val webCaptureSmallOnlyCount: Int = 0,
    val webCaptureRetryReferer: String = "",
    val webCaptureRetryUserAgent: String = "",
    val webCaptureRetryCookies: String = "",
    val webNovelDraft: WebNovelDraft? = null,
    val stagedNovelChapters: List<ExtractedNovelChapter> = emptyList(),
    val stagedNovelTitle: String = "",
    val stagedNovelAuthor: String = "",
    val stagedNovelSummary: String = "",
    val stagedNovelSourceUrl: String = "",
    val stagedNovelSeriesId: String? = null,
    val webTextEditorPayload: EditableWebBookPayload? = null,
    val autoCrawlDraft: WebSeriesCrawlDraft? = null,
    val crawlBatchQueue: List<DiscoveredChapterLink> = emptyList(),
    val isLoadingNextCrawlPage: Boolean = false,
    val crawlExtractionReport: CrawlExtractionReport? = null,
    val isAutoCrawling: Boolean = false,
    val autoCrawlProgressText: String? = null,
    val showBackgroundTasksModal: Boolean = false,
    val activeChapterMonitorTaskId: String? = null,
    val isTranslatingWeb: Boolean = false,
    val translationProgress: TranslationProgress? = null,
    val isCreatingWebManga: Boolean = false,
    val webCreateProgress: Pair<Int, Int>? = null,
    val webCreateTitle: String = "",
    val showCbzProgressModal: Boolean = false,
    val isInteractivePreparingCbz: Boolean = false,
    val interactivePrepareTitle: String = "",
    val interactivePrepareStatusText: String? = null,
    val isInteractiveHudForegroundVisible: Boolean = false,
    val adGuardBlockedCount: Int = 0,
    // Modals
    val selectedDetailsMangaId: String? = null,
    val isImportOpen: Boolean = false,
    val importTargetSeriesId: String? = null,
    val editingMangaId: String? = null,
    val collectionTargetMangaId: String? = null,
    val deleteTargetMangaId: String? = null,
    val chapterManagerMangaId: String? = null,
    val translateTargetMangaId: String? = null,
    val autoOpenTranslatePortalNonce: Long = 0L,
    val autoOpenTranslateProvider: DocumentTranslationProvider? = null,
    val autoOpenTranslateTargetLang: String? = null,
    val showWordBridgeCloudPortal: Boolean = false,
    // Import queue
    val importQueue: List<ImportQueueItem> = emptyList(),
    val isImporting: Boolean = false,
    // Filters
    val searchQuery: String = "",
    val showFilters: Boolean = false,
    val formatFilter: String = "all",
    val statusFilter: String = "all",
    val storageFilter: String = "all",
    // Tools & Feedback
    val storageStats: StorageUsageStats = StorageUsageStats(),
    val diagnosticsReport: FileDiagnosticsReport? = null,
    val isDiagnosing: Boolean = false,
    val backupProgressText: String? = null,
    val pendingRestoreInspection: BackupInspection? = null,
    val restoreSummary: RestoreSummary? = null,
    val relinkTargetMangaId: String? = null,
    val isOptimizingStorage: Boolean = false,
    val storageOptimizeProgress: Pair<Int, Int>? = null,
    val storageOptimizeDetail: String = "",
    val isOptimizingVideoStorage: Boolean = false,
    val videoOptimizeProgress: Pair<Int, Int>? = null,
    val videoOptimizeDetail: String = "",
    val isCleaningResidualStorage: Boolean = false,
    val snackbarMessage: String? = null,
    val snackbarActionLabel: String? = null
)

class KuroViewModel(application: Application) : AndroidViewModel(application) {
    private val db = KuroDatabase.getInstance(application)
    private val settingsStore = SettingsDataStore(application)
    val repository = KuroRepository(application, db, settingsStore)
    val offlineStatusStore = OfflineStatusStore(application)

    private val _uiState = MutableStateFlow(KuroUiState())
    val uiState: StateFlow<KuroUiState> = _uiState.asStateFlow()

    val offlineStatuses: StateFlow<Map<String, OfflineCompletenessRecord>> = offlineStatusStore.records

    private val videoLibraryManager = VideoLibraryManager(application)
    private val privateVaultManager = PrivateVaultManager(application)
    private val bookNotesStore = BookNotesStore(application)
    private val accountManager = KuroAccountManager(application, db, settingsStore, bookNotesStore)
    private val crawlBatchStore = CrawlBatchStore(application)
    private val manualMangaStagingStore = ManualMangaStagingStore(application)
    val audiobookController: AudiobookTtsController = AudiobookTtsController.getInstance(application)
    val translationCredentialStore = SecureTranslationCredentialStore(application)

    val accountState: StateFlow<AccountTransparencySummary> = accountManager.state
    private val _accountBusy = MutableStateFlow(false)
    val accountBusy: StateFlow<Boolean> = _accountBusy.asStateFlow()
    private val _accountAuthError = MutableStateFlow<String?>(null)
    val accountAuthError: StateFlow<String?> = _accountAuthError.asStateFlow()

    @OptIn(UnstableApi::class)
    val videoEditorController by lazy { VideoEditorController(application, viewModelScope) }

    val videos: StateFlow<List<VideoItem>> = videoLibraryManager.videos
    val videoFolders: StateFlow<List<VideoFolder>> = videoLibraryManager.folders

    private val musicLibraryManager = MusicLibraryManager(application)
    private val musicLyricsStore = MusicLyricsStore(application)
    private val musicDownloaderService = MusicDownloaderService(application, musicLibraryManager)
    private val kuroMusicInnertube = KuroMusicInnertubeService(application)
    val musicPlayerController = MusicPlayerController.getInstance(application)

    val musicTracks: StateFlow<List<MusicTrack>> = musicLibraryManager.tracks
    val musicPlaylists: StateFlow<List<MusicPlaylist>> = musicLibraryManager.playlists
    val musicLyricsTrackIds: StateFlow<Set<String>> = musicLyricsStore.lyricsTrackIds
    val musicPlayerState: StateFlow<MusicPlayerUiState> = musicPlayerController.state
    val musicDownloadQueue: StateFlow<List<MusicDownloadTask>> = musicDownloaderService.queue
    val musicSearchHistory: StateFlow<List<String>> = musicLibraryManager.searchHistory
    val ytmAccountSession: StateFlow<YtmAccountSession> = kuroMusicInnertube.accountManager.session

    private val _ytmLibraryState = MutableStateFlow(YtmAccountLibraryState())
    val ytmLibraryState: StateFlow<YtmAccountLibraryState> = _ytmLibraryState.asStateFlow()

    private val _ytmChannels = MutableStateFlow<List<YtmChannelOption>>(emptyList())
    val ytmChannels: StateFlow<List<YtmChannelOption>> = _ytmChannels.asStateFlow()

    data class MusicSearchUiState(
        val query: String = "",
        val filter: KuroMusicSearchFilter = KuroMusicSearchFilter.ALL,
        val topResult: KuroMusicShelfItem? = null,
        val results: List<MusicSearchResult> = emptyList(),
        val suggestions: List<String> = emptyList(),
        val isSearching: Boolean = false,
        val error: String? = null
    )

    data class KuroMusicHomeUiState(
        val feed: KuroMusicHomeFeed = KuroMusicHomeFeed(),
        val selectedChipParams: String? = null,
        val isLoading: Boolean = false,
        val error: String? = null
    )

    data class KuroMusicExploreUiState(
        val sections: List<KuroMusicMoodSection> = emptyList(),
        val isLoading: Boolean = false,
        val error: String? = null,
        val selectedMood: KuroMusicMoodGenre? = null,
        val moodShelves: List<KuroMusicHomeShelf> = emptyList(),
        val isLoadingMoodDetail: Boolean = false
    )

    data class KuroMusicDetailUiState(
        val stack: List<KuroMusicDetailPage> = emptyList(),
        val isLoading: Boolean = false,
        val error: String? = null
    ) {
        val current: KuroMusicDetailPage? get() = stack.lastOrNull()
    }

    data class MusicLyricsUiState(
        val trackId: String? = null,
        val entry: MusicLyricsEntry? = null,
        val isLoading: Boolean = false,
        val searchResults: List<MusicLyricsSearchCandidate> = emptyList(),
        val isSearching: Boolean = false,
        val searchError: String? = null
    )

    private val _kuroMusicTab = MutableStateFlow(KuroMusicTab.HOME)
    val kuroMusicTab: StateFlow<KuroMusicTab> = _kuroMusicTab.asStateFlow()

    private val _musicHomeUiState = MutableStateFlow(KuroMusicHomeUiState())
    val musicHomeUiState: StateFlow<KuroMusicHomeUiState> = _musicHomeUiState.asStateFlow()

    private val _musicExploreUiState = MutableStateFlow(KuroMusicExploreUiState())
    val musicExploreUiState: StateFlow<KuroMusicExploreUiState> = _musicExploreUiState.asStateFlow()

    private val _musicDetailUiState = MutableStateFlow(KuroMusicDetailUiState())
    val musicDetailUiState: StateFlow<KuroMusicDetailUiState> = _musicDetailUiState.asStateFlow()

    private val _musicSearchUiState = MutableStateFlow(MusicSearchUiState())
    val musicSearchUiState: StateFlow<MusicSearchUiState> = _musicSearchUiState.asStateFlow()

    private val _musicLyricsUiState = MutableStateFlow(MusicLyricsUiState())
    val musicLyricsUiState: StateFlow<MusicLyricsUiState> = _musicLyricsUiState.asStateFlow()

    private var musicSearchJob: Job? = null
    private var musicSuggestionsJob: Job? = null
    private var musicLyricsSearchJob: Job? = null
    private var musicHomeJob: Job? = null
    private var musicExploreJob: Job? = null
    private var musicDetailJob: Job? = null
    private var ytmLibraryJob: Job? = null

    private val _videoDownloaderState = MutableStateFlow(VideoDownloaderUiState())
    val videoDownloaderState: StateFlow<VideoDownloaderUiState> = _videoDownloaderState.asStateFlow()
    private var videoResolveJob: Job? = null
    private var videoDownloadJob: Job? = null
    @Volatile
    private var videoDownloadCancelled = false
    @Volatile
    private var videoDownloadPaused = false
    private var currentVideoStageFile: File? = null
    private var batchVideoDownloadJob: Job? = null
    @Volatile
    private var batchVideoDownloadCancelled = false
    private var currentBatchVideoStageFile: File? = null

    private val _externalWebDownloadState = MutableStateFlow(ExternalWebBackgroundDownloadState())
    val externalWebDownloadState: StateFlow<ExternalWebBackgroundDownloadState> = _externalWebDownloadState.asStateFlow()
    private var externalWebDownloadJob: Job? = null
    @Volatile
    private var externalWebDownloadCancelled = false

    private val _autoMangaDownloaderState = MutableStateFlow(AutoMangaDownloaderUiState())
    val autoMangaDownloaderState: StateFlow<AutoMangaDownloaderUiState> = _autoMangaDownloaderState.asStateFlow()
    private var autoMangaResolveJob: Job? = null

    private val _mangaAutoPilotState = MutableStateFlow(MangaAutoPilotState())
    val mangaAutoPilotState: StateFlow<MangaAutoPilotState> = _mangaAutoPilotState.asStateFlow()

    private val _autoNovelDownloaderState = MutableStateFlow(AutoNovelDownloaderUiState())
    val autoNovelDownloaderState: StateFlow<AutoNovelDownloaderUiState> = _autoNovelDownloaderState.asStateFlow()
    private var autoNovelPipelineJob: Job? = null

    private val _enhancerState = MutableStateFlow(LibraryEnhancerUiState())
    val enhancerState: StateFlow<LibraryEnhancerUiState> = _enhancerState.asStateFlow()
    private var enhancerScanJob: Job? = null
    private var enhancerOrigPreviewJob: Job? = null
    private var enhancerPreviewJob: Job? = null
    private var enhancerRunJob: Job? = null
    private var aiModelDownloadJob: Job? = null
    private var webMangaCreateJob: Job? = null
    private var interactivePrepareRestoreCb: (() -> Unit)? = null
    private var interactivePrepareCancelCb: (() -> Unit)? = null

    val vaultConfigured: StateFlow<Boolean> = privateVaultManager.isConfigured
    val vaultUnlocked: StateFlow<Boolean> = privateVaultManager.isUnlocked
    val vaultFolders: StateFlow<List<PrivateVaultFolder>> = privateVaultManager.folders
    val vaultItems: StateFlow<List<PrivateVaultItemMeta>> = privateVaultManager.items
    val bookNotes: StateFlow<List<BookNote>> = bookNotesStore.notes
    val bookBookmarks: StateFlow<List<BookBookmark>> = bookNotesStore.bookmarks
    val readingTimeStats: StateFlow<Map<String, ReadingTimeStats>> = bookNotesStore.stats
    val savedCrawlBatches: StateFlow<List<SavedCrawlBatch>> = crawlBatchStore.batches
    val audiobookState: StateFlow<AudiobookPlaybackState> = audiobookController.state

    private val backgroundTaskManager = BackgroundTaskManagerRegistry.getOrCreate(
        context = application,
        repository = repository,
        offlineStatusStore = offlineStatusStore,
        onRefreshStats = { refreshStorageStats() },
        onNotifyMessage = { msg -> showSnackbar(msg) }
    )
    val backgroundTasks: StateFlow<List<BackgroundBookTask>> = backgroundTaskManager.tasks
    val systemDiagnostics: StateFlow<List<DiagnosticEvent>> = KuroDiagnostics.eventsFlow

    val activeDownloadsCount: StateFlow<Int> = combine(
        backgroundTasks.map { list ->
            list.count {
                it.status == BackgroundTaskStatus.RUNNING ||
                    it.status == BackgroundTaskStatus.QUEUED
            }
        }.distinctUntilChanged(),
        _videoDownloaderState.map { it.isDownloading || it.isResolving }.distinctUntilChanged(),
        _mangaAutoPilotState.map { it.isActive }.distinctUntilChanged(),
        _autoNovelDownloaderState.map { it.phase.isRunning }.distinctUntilChanged()
    ) { bgActive, vidActive, mangaPilotActive, novelRunning ->
        bgActive +
            (if (vidActive) 1 else 0) +
            (if (mangaPilotActive) 1 else 0) +
            (if (novelRunning) 1 else 0)
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val pausedDownloadsCount: StateFlow<Int> = combine(
        backgroundTasks.map { list ->
            list.count {
                it.status == BackgroundTaskStatus.PAUSED ||
                    it.status == BackgroundTaskStatus.FAILED
            }
        }.distinctUntilChanged(),
        _videoDownloaderState.map { it.isPaused }.distinctUntilChanged(),
        _mangaAutoPilotState.map { it.isActive && (it.isPaused || it.step == MangaAutoPilotStep.ERROR) }.distinctUntilChanged()
    ) { bgPaused, vidPaused, pilotPaused ->
        bgPaused + (if (vidPaused) 1 else 0) + (if (pilotPaused) 1 else 0)
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    fun clearSystemDiagnostics() {
        KuroDiagnostics.clear()
        showSnackbar("Registro de diagnóstico limpiado")
    }

    private val tabHistory = ArrayDeque<NavTab>()
    private var translationJob: Job? = null
    private var autoCrawlJob: Job? = null
    private var webTabPersistJob: Job? = null
    private var pendingUndoAction: (() -> Unit)? = null

    val mangas: StateFlow<List<MangaItem>> = repository.mangasFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val seriesList: StateFlow<List<Series>> = repository.seriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collections: StateFlow<List<Collection>> = repository.collectionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private data class LibraryFilterSpec(
        val searchQuery: String,
        val formatFilter: String,
        val statusFilter: String,
        val storageFilter: String
    )

    private data class LibrarySortSpec(
        val sortBy: SortOption,
        val sortOrder: String
    )

    val filteredMangas: StateFlow<List<MangaItem>> = combine(
        mangas,
        _uiState.map { ui ->
            LibraryFilterSpec(
                searchQuery = ui.searchQuery,
                formatFilter = ui.formatFilter,
                statusFilter = ui.statusFilter,
                storageFilter = ui.storageFilter
            )
        }.distinctUntilChanged(),
        settings.map { s ->
            LibrarySortSpec(
                sortBy = s.sortBy,
                sortOrder = s.sortOrder
            )
        }.distinctUntilChanged()
    ) { list, filterSpec, sortSpec ->
        val q = filterSpec.searchQuery.trim().lowercase()
        val hasFilter = q.isNotEmpty() ||
            filterSpec.formatFilter != "all" ||
            filterSpec.statusFilter != "all" ||
            filterSpec.storageFilter != "all"

        val filtered = if (!hasFilter) {
            list
        } else {
            list.filter { m ->
                val matchesSearch = q.isEmpty() ||
                    m.title.lowercase().contains(q) ||
                    m.author.lowercase().contains(q) ||
                    m.genre.lowercase().contains(q) ||
                    m.tags.any { it.lowercase().contains(q) }
                val matchesFormat = filterSpec.formatFilter == "all" || m.format.ext == filterSpec.formatFilter
                val matchesStatus = filterSpec.statusFilter == "all" || when (filterSpec.statusFilter) {
                    "reading" -> m.status == com.example.data.model.ReadingStatus.READING
                    "completed" -> m.status == com.example.data.model.ReadingStatus.COMPLETED
                    "plan_to_read" -> m.status == com.example.data.model.ReadingStatus.PLAN_TO_READ
                    "on_hold" -> m.status == com.example.data.model.ReadingStatus.ON_HOLD
                    "dropped" -> m.status == com.example.data.model.ReadingStatus.DROPPED
                    "favorites" -> m.isFavorite
                    else -> true
                }
                val matchesStorage = filterSpec.storageFilter == "all" || when (filterSpec.storageFilter) {
                    "internal" -> m.storageType == StorageType.INTERNAL
                    "reference" -> m.storageType == StorageType.REFERENCE
                    "unavailable" -> !m.isAvailable
                    else -> true
                }
                matchesSearch && matchesFormat && matchesStatus && matchesStorage
            }
        }

        val sorted = when (sortSpec.sortBy) {
            SortOption.TITLE -> filtered.sortedBy { it.title.lowercase() }
            SortOption.AUTHOR -> filtered.sortedBy { it.author.lowercase() }
            SortOption.DATE_ADDED -> filtered.sortedBy { it.addedDate }
            SortOption.PROGRESS -> filtered.sortedBy { it.progressPercent }
            SortOption.MANUAL -> filtered.sortedBy { it.orderIndex ?: Int.MAX_VALUE }
            SortOption.LAST_READ -> filtered.sortedBy { maxOf(it.lastReadDate, it.addedDate) }
        }
        if (sortSpec.sortOrder == "desc" && sortSpec.sortBy != SortOption.TITLE && sortSpec.sortBy != SortOption.AUTHOR) {
            sorted.reversed()
        } else {
            sorted
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        KuroDiagnostics.init(application)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                translationCredentialStore.migrateLegacyPlaintextKeyIfNeeded(settingsStore)
            }
            val cleaned = AdaptiveResourceManager.purgeOrphanedTempFiles(application)
            if (cleaned.deletedFiles > 0) {
                KuroDiagnostics.record(
                    operation = "startup_cleanup",
                    stage = "LIMPIEZA_TMP",
                    message = "Archivos temporales huérfanos eliminados: ${cleaned.deletedFiles} (${cleaned.freedBytes / 1024} KB)"
                )
            }
        }
        viewModelScope.launch {
            val (onboardingDone, initSettings, restoredManual) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val freshJob = async { repository.initializeIfFresh() }
                    val offlineJob = async { offlineStatusStore.awaitWarmUp() }
                    val videoJob = async { videoLibraryManager.awaitWarmUp() }
                    val musicJob = async { musicLibraryManager.loadInitial() }
                    val notesJob = async { bookNotesStore.awaitWarmUp() }
                    val batchJob = async { crawlBatchStore.awaitWarmUp() }
                    val doneAsync = async { settingsStore.isOnboardingCompleted() }
                    val cfgAsync = async { settingsStore.getSettings() }
                    val manualAsync = async { manualMangaStagingStore.load() }
                    awaitAll(freshJob, offlineJob, videoJob, musicJob, notesJob, batchJob)
                    Triple(doneAsync.await(), cfgAsync.await(), manualAsync.await())
                }
            }
            WebSeriesCrawler.configureOffscreenConcurrency(initSettings.offscreenWebViewConcurrency)
            com.example.data.ai.AiRamBudgetManager.configureRamBudgetMb(initSettings.aiMaxRamMb)
            refreshAiModelStates()
            val restoredTabs = if (initSettings.savedWebTabs.isNotEmpty()) {
                initSettings.savedWebTabs
            } else {
                listOf(
                    WebTabState(
                        id = "tab_main",
                        title = initSettings.lastWebUrl
                            ?.removePrefix("https://")?.removePrefix("http://")?.substringBefore("/")
                            ?.ifBlank { "Nueva pestaña" } ?: "Inicio",
                        url = initSettings.lastWebUrl,
                        scrollY = initSettings.lastWebScrollY,
                        isTranslated = initSettings.webTranslationEnabled
                    )
                )
            }
            val activeTab = restoredTabs.firstOrNull { it.id == initSettings.activeWebTabId } ?: restoredTabs.first()
            _uiState.update { st ->
                val canApplyManual = st.stagedWebChapters.isEmpty() && restoredManual != null
                st.copy(
                    isLoading = false,
                    showOnboarding = !onboardingDone,
                    webTabs = restoredTabs,
                    activeWebTabId = activeTab.id,
                    webCurrentUrl = activeTab.url ?: initSettings.lastWebUrl,
                    pendingWebRestoreScrollY = activeTab.scrollY,
                    stagedWebChapters = if (canApplyManual) restoredManual!!.chapters else st.stagedWebChapters,
                    stagedMangaTitle = if (canApplyManual) restoredManual!!.title else st.stagedMangaTitle,
                    stagedMangaAuthor = if (canApplyManual) restoredManual!!.author else st.stagedMangaAuthor,
                    stagedMangaDirection = if (canApplyManual) restoredManual!!.direction else st.stagedMangaDirection,
                    stagedMangaSeriesId = if (canApplyManual) restoredManual!!.seriesId else st.stagedMangaSeriesId
                )
            }
            // Initialize storage metrics & TTS after first UI frame becomes interactive
            refreshStorageStats()
            viewModelScope.launch { accountManager.refreshState() }
            audiobookController.initTts(
                preferredEnginePackage = initSettings.ttsEnginePackage,
                preferredVoiceName = initSettings.ttsVoiceName,
                rate = initSettings.ttsSpeechRate,
                pitch = initSettings.ttsPitch
            )
        }
        viewModelScope.launch {
            repository.settingsFlow
                .map { it.offscreenWebViewConcurrency }
                .distinctUntilChanged()
                .collect { conc ->
                    WebSeriesCrawler.configureOffscreenConcurrency(conc)
                }
        }
        viewModelScope.launch {
            repository.settingsFlow
                .map { it.aiMaxRamMb }
                .distinctUntilChanged()
                .collect { ramMb ->
                    com.example.data.ai.AiRamBudgetManager.configureRamBudgetMb(ramMb)
                }
        }
        val probedLanguageIds = mutableSetOf<String>()
        viewModelScope.launch(Dispatchers.IO) {
            repository.mangasFlow.collect { items ->
                val missingLangBooks = items.filter { item ->
                    item.format.isTextOrPdfBook &&
                        item.language.isBlank() &&
                        probedLanguageIds.add(item.id)
                }
                for (book in missingLangBooks) {
                    val detected = runCatching {
                        com.example.data.parser.BookLanguageDetector.detectForMangaItem(application, book)
                    }.getOrDefault("")
                    if (detected.isNotBlank()) {
                        runCatching { repository.saveManga(book.copy(language = detected)) }
                    }
                }
            }
        }
        musicPlayerController.onTrackPlayedCallback = { trackId, resolvedDurMs ->
            viewModelScope.launch {
                musicLibraryManager.recordPlayback(trackId, resolvedDurMs)
            }
        }
        musicPlayerController.streamResolver = { track ->
            kuroMusicInnertube.resolvePlayableStream(track.sourceVideoId)
        }
        musicPlayerController.streamUrlResolver = { track ->
            kuroMusicInnertube.resolvePlayableStreamUrl(track.sourceVideoId)
        }
        musicPlayerController.autoPlayTracksProvider = { seed ->
            if (seed.sourceVideoId.isNotBlank()) {
                kuroMusicInnertube.fetchUpNextRadio(seed.sourceVideoId).getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }
        musicPlayerController.restorePersistedState()
        viewModelScope.launch {
            musicLibraryManager.tracks.collect { list ->
                musicPlayerController.refreshTrackMetadata(list)
            }
        }
        viewModelScope.launch {
            musicPlayerController.state
                .map { it.currentTrack }
                .distinctUntilChangedBy { it?.id }
                .collect { track ->
                    loadLyricsForTrack(track)
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        backgroundTaskManager.shutdown()
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsStore.setOnboardingCompleted(true)
            _uiState.update { it.copy(showOnboarding = false) }
        }
    }

    fun replayOnboarding() {
        _uiState.update { it.copy(showOnboarding = true) }
    }

    private fun isAppEnglish(): Boolean =
        com.example.ui.theme.resolveLanguageCode(settings.value.language) == "en"

    fun clearAccountAuthError() {
        _accountAuthError.value = null
    }

    fun refreshAccountState() {
        viewModelScope.launch { accountManager.refreshState() }
    }

    fun signInOrCreateAccount(
        email: String,
        password: String,
        displayName: String,
        createIfMissing: Boolean,
        prefs: AccountSyncPreferences
    ) {
        viewModelScope.launch {
            _accountBusy.value = true
            _accountAuthError.value = null
            val en = isAppEnglish()
            accountManager.beginCreateOrSignIn(
                emailInput = email,
                passwordInput = password,
                displayNameInput = displayName,
                createNewIfMissing = createIfMissing,
                initialPrefs = prefs,
                isEnglish = en
            ).onSuccess { step ->
                when (step) {
                    is com.example.data.account.SignInStepResult.Verified -> {
                        showSnackbar(if (en) step.outcome.messageEn else step.outcome.messageEs)
                    }
                    is com.example.data.account.SignInStepResult.VerificationRequired -> {
                        showSnackbar(if (en) step.messageEn else step.messageEs)
                    }
                }
            }.onFailure { err ->
                _accountAuthError.value = err.message
            }
            _accountBusy.value = false
        }
    }

    fun switchSavedAccount(accountId: String, password: String) {
        viewModelScope.launch {
            _accountBusy.value = true
            _accountAuthError.value = null
            val en = isAppEnglish()
            accountManager.beginSwitchSavedAccount(accountId, password, isEnglish = en)
                .onSuccess { step ->
                    when (step) {
                        is com.example.data.account.SignInStepResult.Verified -> {
                            showSnackbar(if (en) step.outcome.messageEn else step.outcome.messageEs)
                        }
                        is com.example.data.account.SignInStepResult.VerificationRequired -> {
                            showSnackbar(if (en) step.messageEn else step.messageEs)
                        }
                    }
                }.onFailure { err ->
                    _accountAuthError.value = err.message
                    showSnackbar(err.message ?: if (en) "Sign-in failed" else "Error al iniciar sesión")
                }
            _accountBusy.value = false
        }
    }

    fun verifySignInCode(code: String) {
        viewModelScope.launch {
            _accountBusy.value = true
            _accountAuthError.value = null
            val en = isAppEnglish()
            accountManager.verifySignInCode(code, isEnglish = en)
                .onSuccess { outcome ->
                    showSnackbar(if (en) outcome.messageEn else outcome.messageEs)
                }.onFailure { err ->
                    _accountAuthError.value = err.message
                }
            _accountBusy.value = false
        }
    }

    fun resendSignInCode() {
        viewModelScope.launch {
            _accountBusy.value = true
            _accountAuthError.value = null
            val en = isAppEnglish()
            accountManager.resendSignInCode(isEnglish = en)
                .onSuccess { pending ->
                    showSnackbar(
                        if (en) "New verification code sent to ${pending.maskedEmail}"
                        else "Enviamos un nuevo código a ${pending.maskedEmail}"
                    )
                }.onFailure { err ->
                    _accountAuthError.value = err.message
                }
            _accountBusy.value = false
        }
    }

    fun saveAccountVerificationEndpoint(url: String) {
        viewModelScope.launch {
            _accountBusy.value = true
            _accountAuthError.value = null
            val en = isAppEnglish()
            accountManager.saveVerificationEndpoint(url, isEnglish = en)
                .onSuccess { saved ->
                    showSnackbar(
                        if (saved.isBlank()) {
                            if (en) "Verification server URL cleared" else "URL del servidor de verificación quitada"
                        } else {
                            if (en) "Verification server saved" else "Servidor de verificación guardado"
                        }
                    )
                }.onFailure { err ->
                    _accountAuthError.value = err.message
                }
            _accountBusy.value = false
        }
    }

    fun cancelPendingSignIn() {
        viewModelScope.launch {
            _accountAuthError.value = null
            accountManager.cancelPendingSignIn()
        }
    }

    fun signOutAccount() {
        viewModelScope.launch {
            _accountBusy.value = true
            accountManager.signOut()
            _accountBusy.value = false
            showSnackbar(if (isAppEnglish()) "Signed out — Kuro continues locally" else "Sesión cerrada — Kuro sigue funcionando local")
        }
    }

    fun deleteActiveAccount() {
        viewModelScope.launch {
            _accountBusy.value = true
            accountManager.deleteActiveAccount()
            _accountBusy.value = false
            showSnackbar(if (isAppEnglish()) "Local email profile removed" else "Perfil de correo eliminado del dispositivo")
        }
    }

    fun updateAccountSyncPrefs(prefs: AccountSyncPreferences) {
        viewModelScope.launch {
            accountManager.updateSyncPreferences(prefs)
        }
    }

    fun syncAccountNow() {
        viewModelScope.launch {
            _accountBusy.value = true
            val en = isAppEnglish()
            accountManager.syncNow()
                .onSuccess { outcome ->
                    showSnackbar(if (en) outcome.messageEn else outcome.messageEs)
                }.onFailure { err ->
                    showSnackbar(err.message ?: if (en) "Sync error" else "Error al sincronizar")
                }
            _accountBusy.value = false
        }
    }

    fun linkAccountSyncFolder(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                getApplication<Application>().contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val en = isAppEnglish()
            accountManager.linkSyncFolder(treeUri)
                .onSuccess { label ->
                    showSnackbar(if (en) "Linked sync folder: $label" else "Carpeta vinculada: $label")
                }.onFailure { err ->
                    showSnackbar(err.message ?: if (en) "Could not link folder" else "No se pudo vincular la carpeta")
                }
        }
    }

    fun unlinkAccountSyncFolder() {
        viewModelScope.launch {
            accountManager.unlinkSyncFolder()
            showSnackbar(if (isAppEnglish()) "Sync folder unlinked" else "Carpeta desvinculada")
        }
    }

    fun exportAccountSnapshot(uri: Uri) {
        viewModelScope.launch {
            _accountBusy.value = true
            val en = isAppEnglish()
            accountManager.exportAccountSnapshotToUri(uri)
                .onSuccess {
                    showSnackbar(if (en) "Account .kuroacct file exported" else "Archivo .kuroacct exportado")
                }.onFailure { err ->
                    showSnackbar(err.message ?: if (en) "Export failed" else "Error al exportar")
                }
            _accountBusy.value = false
        }
    }

    fun importAccountSnapshot(uri: Uri, email: String, password: String) {
        viewModelScope.launch {
            _accountBusy.value = true
            _accountAuthError.value = null
            val en = isAppEnglish()
            accountManager.importAndApplyAccountFile(uri, email, password, isEnglish = en)
                .onSuccess { outcome ->
                    showSnackbar(if (en) outcome.messageEn else outcome.messageEs)
                }.onFailure { err ->
                    _accountAuthError.value = err.message
                    showSnackbar(err.message ?: if (en) "Could not restore account" else "No se pudo restaurar la cuenta")
                }
            _accountBusy.value = false
        }
    }

    fun navigateToTab(tab: NavTab) {
        if (tab == NavTab.EDITOR && !com.example.data.model.KuroFeatureFlags.ENABLE_VIDEO_EDITOR) return
        val current = _uiState.value.currentTab
        if (current != tab) {
            tabHistory.addLast(current)
            _uiState.update {
                it.copy(
                    currentTab = tab,
                    selectedSeriesId = if (tab != NavTab.SERIES) null else it.selectedSeriesId,
                    selectedCollectionId = if (tab != NavTab.COLLECTIONS) null else it.selectedCollectionId
                )
            }
        }
    }

    fun handleBackPressed(): Boolean {
        val st = _uiState.value
        if (st.activeVideo != null) {
            closeVideoPlayer()
            return true
        }
        if (st.showMusicPlayerSheet) {
            dismissMusicPlayerSheet()
            return true
        }
        if (st.showAudiobookSheet) {
            dismissAudiobookSheet()
            return true
        }
        if (_autoNovelDownloaderState.value.isOpen) {
            dismissAutoNovelPipelineModal()
            return true
        }
        if (_autoMangaDownloaderState.value.isOpen) {
            dismissAutoMangaPipelineModal()
            return true
        }
        if (_enhancerState.value.isOpen) {
            if (!_enhancerState.value.isProcessing) {
                dismissLibraryEnhancer()
            }
            return true
        }
        if (st.translateTargetMangaId != null) {
            dismissLibraryTranslate()
            return true
        }
        if (st.activeReaderManga != null && !st.isReaderMinimized) {
            closeReader(st.activeReaderManga.currentPage)
            return true
        }
        if (st.activeChapterMonitorTaskId != null) {
            _uiState.update { it.copy(activeChapterMonitorTaskId = null) }
            return true
        }
        if (st.showBackgroundTasksModal) {
            _uiState.update { it.copy(showBackgroundTasksModal = false) }
            return true
        }
        if (st.crawlExtractionReport != null) {
            _uiState.update { it.copy(crawlExtractionReport = null) }
            return true
        }
        if (st.webCaptureRetryManga != null) {
            _uiState.update {
                it.copy(
                    webCaptureRetryManga = null,
                    webCaptureFailedImages = emptyList(),
                    webCaptureDiagnostics = emptyList()
                )
            }
            return true
        }
        if (st.webTextEditorPayload != null) {
            if (!st.isCreatingWebManga && !st.isTranslatingWeb) {
                _uiState.update { it.copy(webTextEditorPayload = null) }
            }
            return true
        }
        if (st.autoCrawlDraft != null) {
            if (!st.isAutoCrawling) {
                _uiState.update { it.copy(autoCrawlDraft = null, crawlBatchQueue = emptyList()) }
            }
            return true
        }
        if (st.webNovelDraft != null) {
            _uiState.update { it.copy(webNovelDraft = null) }
            return true
        }
        if (st.showCbzProgressModal) {
            _uiState.update { it.copy(showCbzProgressModal = false) }
            return true
        }
        if (st.showStagedMangaReviewDialog) {
            _uiState.update { it.copy(showStagedMangaReviewDialog = false) }
            return true
        }
        if (st.webCaptureDraft != null) {
            _uiState.update { it.copy(webCaptureDraft = null) }
            return true
        }
        if (st.chapterManagerMangaId != null) {
            _uiState.update { it.copy(chapterManagerMangaId = null) }
            return true
        }
        if (st.isImportOpen) {
            _uiState.update { it.copy(isImportOpen = false, importTargetSeriesId = null) }
            return true
        }
        if (st.editingMangaId != null) {
            _uiState.update { it.copy(editingMangaId = null) }
            return true
        }
        if (st.collectionTargetMangaId != null) {
            _uiState.update { it.copy(collectionTargetMangaId = null) }
            return true
        }
        if (st.deleteTargetMangaId != null) {
            _uiState.update { it.copy(deleteTargetMangaId = null) }
            return true
        }
        if (st.selectedDetailsMangaId != null) {
            _uiState.update { it.copy(selectedDetailsMangaId = null) }
            return true
        }
        if (st.diagnosticsReport != null) {
            _uiState.update { it.copy(diagnosticsReport = null) }
            return true
        }
        if (st.pendingRestoreInspection != null) {
            _uiState.update { it.copy(pendingRestoreInspection = null) }
            return true
        }
        if (st.currentTab == NavTab.SERIES && st.selectedSeriesId != null) {
            _uiState.update { it.copy(selectedSeriesId = null) }
            return true
        }
        if (st.currentTab == NavTab.COLLECTIONS && st.selectedCollectionId != null) {
            _uiState.update { it.copy(selectedCollectionId = null) }
            return true
        }
        val prev = if (tabHistory.isNotEmpty()) tabHistory.removeLast() else null
        if (prev != null) {
            _uiState.update { it.copy(currentTab = prev) }
            return true
        }
        if (st.currentTab != NavTab.HOME) {
            _uiState.update { it.copy(currentTab = NavTab.HOME) }
            return true
        }
        return false
    }

    // Filters & Sorting
    fun setSearchQuery(q: String) = _uiState.update { it.copy(searchQuery = q) }
    fun toggleFiltersVisible() = _uiState.update { it.copy(showFilters = !it.showFilters) }
    fun setFormatFilter(f: String) = _uiState.update { it.copy(formatFilter = f) }
    fun setStatusFilter(s: String) = _uiState.update { it.copy(statusFilter = s) }
    fun setStorageFilter(s: String) = _uiState.update { it.copy(storageFilter = s) }
    fun clearFilters() = _uiState.update {
        it.copy(searchQuery = "", formatFilter = "all", statusFilter = "all", storageFilter = "all")
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(libraryViewMode = mode) }
        }
    }

    fun setSortOption(option: SortOption) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(sortBy = option) }
        }
    }

    // Selection & Modals
    fun selectSeries(id: String?) = _uiState.update { it.copy(selectedSeriesId = id) }
    fun selectCollection(id: String?) = _uiState.update { it.copy(selectedCollectionId = id) }
    fun openDetails(mangaId: String?) = _uiState.update { it.copy(selectedDetailsMangaId = mangaId) }
    fun openImportModal(targetSeriesId: String? = null) = _uiState.update {
        it.copy(isImportOpen = true, importTargetSeriesId = targetSeriesId)
    }
    fun closeImportModal() = _uiState.update {
        it.copy(isImportOpen = false, importTargetSeriesId = null, importQueue = emptyList())
    }
    fun openEditModal(mangaId: String?) = _uiState.update { it.copy(editingMangaId = mangaId) }
    fun openCollectionAssignModal(mangaId: String?) = _uiState.update { it.copy(collectionTargetMangaId = mangaId) }
    fun openDeleteModal(mangaId: String?) = _uiState.update { it.copy(deleteTargetMangaId = mangaId) }
    fun openChapterManager(mangaId: String?) = _uiState.update { it.copy(chapterManagerMangaId = mangaId) }
    fun setRelinkTarget(mangaId: String?) = _uiState.update { it.copy(relinkTargetMangaId = mangaId) }

    // Reading
    fun openMangaReader(manga: MangaItem, startPage: Int? = null) {
        viewModelScope.launch {
            val isAvail = repository.checkFileAvailability(manga.id)
            val refreshed = mangas.value.firstOrNull { it.id == manga.id } ?: manga.copy(isAvailable = isAvail)
            val page = (startPage ?: refreshed.currentPage).coerceIn(1, refreshed.pageCount.coerceAtLeast(1))
            val updated = refreshed.copy(lastReadDate = System.currentTimeMillis(), isAvailable = isAvail)
            repository.saveManga(updated)
            _uiState.update {
                it.copy(
                    activeReaderManga = updated,
                    readerStartPage = page,
                    isReaderMinimized = false,
                    selectedDetailsMangaId = null
                )
            }
        }
    }

    fun minimizeReader(lastPage: Int, scrollPos: Int = 0) {
        val active = _uiState.value.activeReaderManga ?: return
        val isPrivate = _uiState.value.activePrivateItemId != null
        viewModelScope.launch {
            if (isPrivate) {
                privateVaultManager.updateItemProgress(active.id, currentPage = lastPage)
            } else {
                repository.updateMangaProgress(active.id, lastPage, scrollPos)
            }
            _uiState.update { state ->
                val cur = state.activeReaderManga
                state.copy(
                    activeReaderManga = cur?.copy(currentPage = lastPage, scrollPosition = scrollPos),
                    readerStartPage = lastPage,
                    isReaderMinimized = true
                )
            }
        }
    }

    fun restoreMinimizedReader() {
        _uiState.update { it.copy(isReaderMinimized = false) }
    }

    fun closeReader(lastPage: Int, scrollPos: Int = 0) {
        val active = _uiState.value.activeReaderManga ?: return
        val isPrivate = _uiState.value.activePrivateItemId != null
        viewModelScope.launch {
            if (isPrivate) {
                privateVaultManager.updateItemProgress(active.id, currentPage = lastPage)
                privateVaultManager.cleanupTempOpenFiles()
            } else {
                repository.updateMangaProgress(active.id, lastPage, scrollPos)
            }
            _uiState.update {
                it.copy(
                    activeReaderManga = null,
                    activePrivateItemId = null,
                    isReaderMinimized = false
                )
            }
        }
    }

    fun saveReaderPageProgress(mangaId: String, page: Int, scrollPos: Int = 0) {
        val isPrivate = _uiState.value.activePrivateItemId != null
        viewModelScope.launch {
            if (isPrivate) {
                privateVaultManager.updateItemProgress(mangaId, currentPage = page)
            } else {
                repository.updateMangaProgress(mangaId, page, scrollPos)
            }
            _uiState.update { state ->
                val cur = state.activeReaderManga
                if (cur != null && cur.id == mangaId) {
                    state.copy(activeReaderManga = cur.copy(currentPage = page, scrollPosition = scrollPos))
                } else state
            }
        }
    }

    // Library mutations
    fun toggleFavorite(manga: MangaItem) {
        viewModelScope.launch { repository.toggleFavorite(manga) }
    }

    fun toggleReadStatus(manga: MangaItem) {
        viewModelScope.launch { repository.toggleReadStatus(manga) }
    }

    fun saveManga(manga: MangaItem) {
        viewModelScope.launch {
            repository.saveManga(manga)
            _uiState.update { state ->
                val active = state.activeReaderManga
                if (active?.id == manga.id) state.copy(activeReaderManga = manga) else state
            }
        }
    }

    fun updateCoverFromUri(manga: MangaItem, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val path = FileParserService.copyCoverImageUri(getApplication(), manga.id, uri)
                repository.saveManga(manga.copy(coverPath = path))
                showSnackbar("Portada actualizada")
            }.onFailure {
                showSnackbar("No se pudo actualizar la portada: ${it.message}")
            }
        }
    }

    fun updateMangaCoverPath(manga: MangaItem, coverPath: String) {
        if (coverPath.isBlank()) return
        viewModelScope.launch {
            repository.saveManga(manga.copy(coverPath = coverPath))
            showSnackbar("Portada actualizada")
        }
    }

    fun deleteManga(mangaId: String, internalOnly: Boolean) {
        viewModelScope.launch {
            repository.deleteManga(mangaId, internalOnly)
            refreshStorageStats()
            _uiState.update {
                it.copy(
                    deleteTargetMangaId = null,
                    selectedDetailsMangaId = if (it.selectedDetailsMangaId == mangaId) null else it.selectedDetailsMangaId,
                    snackbarMessage = if (internalOnly) "Copia interna eliminada; el título pasó a referencia" else "Título eliminado de la biblioteca"
                )
            }
        }
    }

    fun batchToggleFavorite(mangaIds: Set<String>, favorite: Boolean) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            val targets = mangas.value.filter { it.id in mangaIds }
            targets.forEach { m ->
                if (m.isFavorite != favorite) {
                    repository.saveManga(m.copy(isFavorite = favorite))
                }
            }
            showSnackbar(
                if (favorite) "${targets.size} título(s) añadidos a favoritos"
                else "${targets.size} título(s) quitados de favoritos"
            )
        }
    }

    fun batchAssignCollections(mangaIds: Set<String>, collectionIds: List<String>) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            val targets = mangas.value.filter { it.id in mangaIds }
            targets.forEach { m ->
                val merged = (m.collections + collectionIds).distinct()
                repository.saveManga(m.copy(collections = merged))
            }
            showSnackbar("Colecciones aplicadas a ${targets.size} título(s)")
        }
    }

    fun batchDeleteMangas(mangaIds: Set<String>, internalOnly: Boolean) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            mangaIds.forEach { id ->
                repository.deleteManga(id, internalOnly)
            }
            refreshStorageStats()
            _uiState.update { st ->
                st.copy(
                    selectedDetailsMangaId = if (st.selectedDetailsMangaId in mangaIds) null else st.selectedDetailsMangaId,
                    snackbarMessage = if (internalOnly) {
                        "Copias internas eliminadas para ${mangaIds.size} título(s)"
                    } else {
                        "${mangaIds.size} título(s) eliminados de la biblioteca"
                    }
                )
            }
        }
    }

    fun importUris(uris: List<Uri>, strategy: StorageType) {
        if (uris.isEmpty()) return
        val targetSeries = _uiState.value.importTargetSeriesId
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val queue = uris.map { uri ->
                val (name, size) = FileParserService.queryUriDisplayNameAndSize(ctx, uri)
                ImportQueueItem(
                    id = UUID.randomUUID().toString(),
                    fileName = name,
                    fileSize = size,
                    format = FileParserService.getFormatFromFilename(name),
                    status = ImportItemStatus.PENDING,
                    storageType = strategy
                )
            }
            _uiState.update { it.copy(isImporting = true, importQueue = queue) }

            var successCount = 0
            uris.forEachIndexed { idx, uri ->
                val qId = queue[idx].id
                _uiState.update { st ->
                    st.copy(importQueue = st.importQueue.map {
                        if (it.id == qId) it.copy(status = ImportItemStatus.PROCESSING, progress = 40) else it
                    })
                }
                val res = runCatching {
                    repository.importFromUri(uri, strategy, targetSeries)
                }
                _uiState.update { st ->
                    st.copy(importQueue = st.importQueue.map {
                        if (it.id == qId) {
                            if (res.isSuccess) {
                                successCount++
                                it.copy(status = ImportItemStatus.SUCCESS, progress = 100)
                            } else {
                                it.copy(
                                    status = ImportItemStatus.ERROR,
                                    error = res.exceptionOrNull()?.message ?: "Error al importar archivo"
                                )
                            }
                        } else it
                    })
                }
            }
            refreshStorageStats()
            _uiState.update {
                it.copy(
                    isImporting = false,
                    snackbarMessage = if (successCount > 0) "$successCount archivo(s) importado(s)" else "No se pudieron importar los archivos"
                )
            }
        }
    }

    fun importFolderUri(treeUri: Uri, strategy: StorageType) {
        val targetSeries = _uiState.value.importTargetSeriesId
        viewModelScope.launch {
            val qId = UUID.randomUUID().toString()
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importQueue = listOf(
                        ImportQueueItem(
                            id = qId,
                            fileName = "Carpeta de imágenes",
                            fileSize = 0L,
                            format = SupportedFormat.FOLDER,
                            status = ImportItemStatus.PROCESSING,
                            progress = 50,
                            storageType = strategy
                        )
                    )
                )
            }
            val res = runCatching { repository.importFolderFromUri(treeUri, strategy, targetSeries) }
            refreshStorageStats()
            _uiState.update { st ->
                st.copy(
                    isImporting = false,
                    importQueue = st.importQueue.map {
                        if (res.isSuccess) it.copy(status = ImportItemStatus.SUCCESS, progress = 100, fileName = res.getOrNull()?.title ?: it.fileName)
                        else it.copy(status = ImportItemStatus.ERROR, error = res.exceptionOrNull()?.message)
                    },
                    snackbarMessage = if (res.isSuccess) "Carpeta importada correctamente" else res.exceptionOrNull()?.message
                )
            }
        }
    }

    fun convertReferenceToInternal(mangaId: String, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val updated = repository.convertReferenceToInternal(mangaId, uri)
                refreshStorageStats()
                _uiState.update { st ->
                    val active = st.activeReaderManga
                    st.copy(
                        activeReaderManga = if (active?.id == mangaId) updated else active,
                        snackbarMessage = "Copia interna guardada correctamente"
                    )
                }
            }.onFailure {
                showSnackbar(it.message ?: "No se pudo copiar el archivo")
            }
        }
    }

    fun relinkReferenceFile(mangaId: String, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val updated = repository.relinkReferenceFile(mangaId, uri)
                refreshStorageStats()
                _uiState.update { st ->
                    val active = st.activeReaderManga
                    st.copy(
                        relinkTargetMangaId = null,
                        activeReaderManga = if (active?.id == mangaId) updated else active,
                        snackbarMessage = "Archivo original re-vinculado"
                    )
                }
                if (_uiState.value.diagnosticsReport != null) {
                    runDiagnostics()
                }
            }.onFailure {
                showSnackbar(it.message ?: "No se pudo vincular el archivo")
            }
        }
    }

    // Bookmarks
    fun observeBookmarks(mangaId: String): Flow<List<Bookmark>> = repository.observeBookmarks(mangaId)

    fun addBookmark(mangaId: String, pageNumber: Int, note: String? = null) {
        viewModelScope.launch {
            repository.saveBookmark(
                Bookmark(
                    id = "bm_${System.currentTimeMillis()}",
                    mangaId = mangaId,
                    pageNumber = pageNumber,
                    note = note
                )
            )
            showSnackbar("Marcador guardado en página $pageNumber")
        }
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    // Series
    fun saveSeries(series: Series) {
        viewModelScope.launch {
            repository.saveSeries(series)
            showSnackbar("Serie guardada")
        }
    }

    fun saveSeriesWithOptionalCover(
        series: Series,
        galleryUri: Uri? = null,
        remoteCoverUrl: String? = null
    ) {
        viewModelScope.launch {
            val resolvedCover = when {
                galleryUri != null -> runCatching {
                    FileParserService.copyCoverImageUri(getApplication(), series.id, galleryUri)
                }.getOrNull() ?: series.coverPath
                !remoteCoverUrl.isNullOrBlank() -> SeriesMetadataLookup.downloadCoverToLocalFile(
                    context = getApplication(),
                    seriesId = series.id,
                    imageUrl = remoteCoverUrl
                ) ?: series.coverPath
                else -> series.coverPath
            }
            repository.saveSeries(series.copy(coverPath = resolvedCover))
            showSnackbar("Serie guardada")
        }
    }

    fun updateSeriesCoverFromUri(series: Series, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val path = FileParserService.copyCoverImageUri(getApplication(), series.id, uri)
                repository.saveSeries(series.copy(coverPath = path))
                showSnackbar("Portada de serie actualizada")
            }.onFailure {
                showSnackbar("No se pudo actualizar la portada: ${it.message}")
            }
        }
    }

    fun updateSeriesCoverPath(series: Series, coverPath: String?) {
        viewModelScope.launch {
            repository.saveSeries(series.copy(coverPath = coverPath?.takeIf { it.isNotBlank() }))
            showSnackbar(
                if (coverPath.isNullOrBlank()) "Portada automática restaurada"
                else "Portada de serie actualizada"
            )
        }
    }

    fun deleteSeries(seriesId: String) {
        viewModelScope.launch {
            repository.deleteSeries(seriesId)
            _uiState.update {
                it.copy(
                    selectedSeriesId = if (it.selectedSeriesId == seriesId) null else it.selectedSeriesId,
                    snackbarMessage = "Serie eliminada (los tomos permanecen en la biblioteca)"
                )
            }
        }
    }

    fun addTomeToSeries(seriesId: String, mangaId: String, volumeNumber: Int? = null, volumeLabel: String? = null) {
        viewModelScope.launch {
            repository.addTomeToSeries(seriesId, mangaId, volumeNumber, volumeLabel)
        }
    }

    fun removeTomeFromSeries(mangaId: String) {
        viewModelScope.launch {
            repository.removeTomeFromSeries(mangaId)
            showSnackbar("Tomo quitado de la serie")
        }
    }

    fun reorderSeriesTomes(seriesId: String, orderedIds: List<String>) {
        viewModelScope.launch {
            repository.reorderSeriesTomes(seriesId, orderedIds)
        }
    }

    fun updateTomeMetadata(manga: MangaItem, volumeNumber: Int?, volumeLabel: String?, title: String) {
        viewModelScope.launch {
            repository.saveManga(
                manga.copy(
                    title = title.ifBlank { manga.title },
                    volumeNumber = volumeNumber,
                    volumeLabel = volumeLabel?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    // Collections
    fun saveCollection(col: Collection) {
        viewModelScope.launch {
            repository.saveCollection(col)
            showSnackbar("Colección guardada")
        }
    }

    fun deleteCollection(id: String) {
        viewModelScope.launch {
            repository.deleteCollection(id)
            _uiState.update {
                it.copy(
                    selectedCollectionId = if (it.selectedCollectionId == id) null else it.selectedCollectionId,
                    snackbarMessage = "Colección eliminada"
                )
            }
        }
    }

    fun updateMangaCollections(manga: MangaItem, collectionIds: List<String>) {
        viewModelScope.launch {
            repository.saveManga(manga.copy(collections = collectionIds))
            showSnackbar("Colecciones actualizadas")
        }
    }

    // Settings & Maintenance
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val updated = repository.updateSettings(transform)
            WebSeriesCrawler.configureOffscreenConcurrency(updated.offscreenWebViewConcurrency)
            com.example.data.ai.AiRamBudgetManager.configureRamBudgetMb(updated.aiMaxRamMb)
        }
    }

    fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(readerSettings = transform(it.readerSettings)) }
        }
    }

    fun saveTranslationProvider(profile: TranslationProviderProfile, newApiKeyOrNull: String?) {
        val cleanProfile = profile.copy(
            id = profile.id.trim(),
            name = profile.name.trim(),
            baseUrl = profile.baseUrl.trim(),
            endpointPath = profile.endpointPath.trim(),
            modelId = profile.modelId.trim(),
            authHeaderName = profile.authHeaderName.trim().ifBlank { "Authorization" }
        )
        if (!newApiKeyOrNull.isNullOrBlank()) {
            translationCredentialStore.saveApiKey(cleanProfile.id, newApiKeyOrNull)
        }
        updateSettings { s ->
            val merged = SecureTranslationCredentialStore.ensureBuiltInProviders(s.translationProviders)
            val updatedList = if (merged.any { it.id == cleanProfile.id }) {
                merged.map { if (it.id == cleanProfile.id) cleanProfile else it }
            } else {
                merged + cleanProfile
            }
            s.copy(translationProviders = updatedList)
        }
        showSnackbar("Proveedor «${cleanProfile.name}» guardado")
    }

    fun deleteTranslationProvider(providerId: String) {
        translationCredentialStore.deleteApiKey(providerId)
        updateSettings { s ->
            val filtered = SecureTranslationCredentialStore
                .ensureBuiltInProviders(s.translationProviders)
                .filterNot { it.id == providerId && !it.isBuiltIn }
            s.copy(
                translationProviders = filtered,
                bookTranslationProviderId = if (s.bookTranslationProviderId == providerId) {
                    FREE_BUILTIN_PROVIDER_ID
                } else {
                    s.bookTranslationProviderId
                },
                readerSettings = if (s.readerSettings.mangaTranslationProviderId == providerId) {
                    s.readerSettings.copy(
                        mangaTranslationProviderId = FREE_BUILTIN_PROVIDER_ID,
                        mangaTranslationProvider = "free_builtin"
                    )
                } else {
                    s.readerSettings
                }
            )
        }
        showSnackbar("Proveedor eliminado")
    }

    suspend fun verifyVaultPassword(password: CharArray): Boolean =
        privateVaultManager.verifyPassword(password)

    suspend fun wipeVaultWithVerification(password: CharArray): Boolean {
        if (privateVaultManager.isConfigured.value && !privateVaultManager.verifyPassword(password)) {
            return false
        }
        privateVaultManager.wipeEntireVault()
        refreshStorageStats()
        showSnackbar("Bóveda Privada eliminada por completo")
        return true
    }

    fun clearAllData(includeVault: Boolean = false) {
        viewModelScope.launch {
            repository.clearAllData()
            if (includeVault) {
                privateVaultManager.wipeEntireVault()
            }
            refreshStorageStats()
            _uiState.update {
                it.copy(
                    selectedSeriesId = null,
                    selectedCollectionId = null,
                    snackbarMessage = if (includeVault) "Biblioteca y Bóveda Privada restablecidas" else "Biblioteca restablecida"
                )
            }
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            val protectedIds = setOfNotNull(_uiState.value.activeReaderManga?.id)
            val stats = repository.getStorageUsage(protectedIds)
            _uiState.update { it.copy(storageStats = stats) }
        }
    }

    fun runDiagnostics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isDiagnosing = true) }
            val report = repository.diagnoseAllFiles()
            _uiState.update { it.copy(isDiagnosing = false, diagnosticsReport = report) }
        }
    }

    fun clearDiagnostics() = _uiState.update { it.copy(diagnosticsReport = null) }

    fun freeInternalCopies(mangaIds: Set<String>) {
        viewModelScope.launch {
            val (count, freedBytes) = repository.freeInternalCopies(mangaIds)
            refreshStorageStats()
            val mb = MangaStorageOptimizer.formatBytesReadable(freedBytes)
            showSnackbar("$count copia(s) liberada(s) ($mb recuperados)")
        }
    }

    fun optimizeMangaStorage(mangaId: String, preset: MangaCompressionPreset) {
        if (_uiState.value.isOptimizingStorage) return
        val targetTitle = mangas.value.firstOrNull { it.id == mangaId }?.title ?: "Manga"
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isOptimizingStorage = true,
                    storageOptimizeProgress = 0 to 1,
                    storageOptimizeDetail = "Analizando $targetTitle..."
                )
            }
            runCatching {
                repository.optimizeMangaStorage(mangaId, preset) { processed, total, detail ->
                    _uiState.update {
                        it.copy(
                            storageOptimizeProgress = processed to total.coerceAtLeast(1),
                            storageOptimizeDetail = detail.ifBlank { targetTitle }
                        )
                    }
                }
            }.onSuccess { result ->
                refreshStorageStats()
                val msg = if (result.skippedAlreadyOptimal) {
                    "\"${result.updatedManga.title}\" ya está optimizado al máximo sin pérdida visual (${MangaStorageOptimizer.formatBytesReadable(result.optimizedBytes)})."
                } else {
                    val beforeStr = MangaStorageOptimizer.formatBytesReadable(result.originalBytes)
                    val afterStr = MangaStorageOptimizer.formatBytesReadable(result.optimizedBytes)
                    val savedStr = MangaStorageOptimizer.formatBytesReadable(result.bytesSaved)
                    "\"${result.updatedManga.title}\" optimizado: $beforeStr → $afterStr (-$savedStr)"
                }
                _uiState.update {
                    it.copy(
                        isOptimizingStorage = false,
                        storageOptimizeProgress = null,
                        storageOptimizeDetail = "",
                        snackbarMessage = msg
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isOptimizingStorage = false,
                        storageOptimizeProgress = null,
                        storageOptimizeDetail = "",
                        snackbarMessage = err.message ?: "No se pudo optimizar el almacenamiento del manga"
                    )
                }
            }
        }
    }

    fun optimizeMultipleMangasStorage(mangaIds: Set<String>, preset: MangaCompressionPreset) {
        if (_uiState.value.isOptimizingStorage || mangaIds.isEmpty()) return
        val targets = mangas.value
            .filter { it.id in mangaIds && it.format.isMangaFormat && it.format != SupportedFormat.PDF }
            .sortedByDescending { it.fileSize }
        if (targets.isEmpty()) {
            showSnackbar("Selecciona al menos un manga de imágenes optimizable.")
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isOptimizingStorage = true,
                    storageOptimizeProgress = 0 to targets.size,
                    storageOptimizeDetail = "Preparando ${targets.size} título(s)..."
                )
            }
            var totalBefore = 0L
            var totalAfter = 0L
            var optimizedCount = 0
            var skippedCount = 0
            var errorCount = 0

            targets.forEachIndexed { index, manga ->
                _uiState.update {
                    it.copy(
                        storageOptimizeProgress = index to targets.size,
                        storageOptimizeDetail = "${manga.title} (${index + 1}/${targets.size})"
                    )
                }
                runCatching {
                    repository.optimizeMangaStorage(manga.id, preset) { processed, total, detail ->
                        val pageNote = if (total > 0) " · pág. $processed/$total" else ""
                        _uiState.update {
                            it.copy(
                                storageOptimizeProgress = index to targets.size,
                                storageOptimizeDetail = "${manga.title} (${index + 1}/${targets.size})$pageNote"
                            )
                        }
                    }
                }.onSuccess { res ->
                    totalBefore += res.originalBytes
                    totalAfter += res.optimizedBytes
                    if (res.skippedAlreadyOptimal) skippedCount++ else optimizedCount++
                }.onFailure {
                    errorCount++
                }
            }

            refreshStorageStats()
            val savedBytes = (totalBefore - totalAfter).coerceAtLeast(0L)
            val savedStr = MangaStorageOptimizer.formatBytesReadable(savedBytes)
            val msg = buildString {
                if (optimizedCount > 0) {
                    append("$optimizedCount manga(s) optimizado(s) (-$savedStr liberados)")
                } else {
                    append("Los títulos seleccionados ya estaban optimizados")
                }
                if (skippedCount > 0 && optimizedCount > 0) {
                    append(" · $skippedCount ya óptimo(s)")
                }
                if (errorCount > 0) {
                    append(" · $errorCount con error")
                }
            }
            _uiState.update {
                it.copy(
                    isOptimizingStorage = false,
                    storageOptimizeProgress = null,
                    storageOptimizeDetail = "",
                    snackbarMessage = msg
                )
            }
        }
    }

    fun optimizeMultipleVideosStorage(videoIds: Set<String>, preset: VideoCompressionPreset) {
        if (_uiState.value.isOptimizingVideoStorage || videoIds.isEmpty()) return
        val targets = videos.value
            .filter { it.id in videoIds && it.storageMode == VideoStorageMode.INTERNAL }
            .sortedByDescending { it.fileSize }
        if (targets.isEmpty()) {
            showSnackbar("Selecciona al menos un vídeo interno optimizable.")
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isOptimizingVideoStorage = true,
                    videoOptimizeProgress = 0 to targets.size,
                    videoOptimizeDetail = "Preparando ${targets.size} vídeo(s)..."
                )
            }
            var totalBefore = 0L
            var totalAfter = 0L
            var optimizedCount = 0
            var skippedCount = 0
            var errorCount = 0

            targets.forEachIndexed { index, video ->
                _uiState.update {
                    it.copy(
                        videoOptimizeProgress = index to targets.size,
                        videoOptimizeDetail = "${video.title} (${index + 1}/${targets.size})"
                    )
                }
                runCatching {
                    val (res, tmpFile) = VideoStorageOptimizer.optimizeVideo(
                        context = getApplication(),
                        video = video,
                        preset = preset
                    ) { pct ->
                        _uiState.update {
                            it.copy(
                                videoOptimizeProgress = index to targets.size,
                                videoOptimizeDetail = "${video.title} (${index + 1}/${targets.size}) · $pct%"
                            )
                        }
                    }
                    if (!res.skippedAlreadyOptimal && tmpFile != null) {
                        val replaced = videoLibraryManager.replaceOptimizedVideoFile(video.id, tmpFile, res.updatedVideo)
                        if (replaced != null) res else res.copy(
                            optimizedBytes = res.originalBytes,
                            skippedAlreadyOptimal = true
                        )
                    } else {
                        tmpFile?.let { runCatching { it.delete() } }
                        res
                    }
                }.onSuccess { res ->
                    totalBefore += res.originalBytes
                    totalAfter += res.optimizedBytes
                    if (res.skippedAlreadyOptimal) skippedCount++ else optimizedCount++
                }.onFailure {
                    errorCount++
                }
            }

            refreshStorageStats()
            val savedBytes = (totalBefore - totalAfter).coerceAtLeast(0L)
            val savedStr = MangaStorageOptimizer.formatBytesReadable(savedBytes)
            val msg = buildString {
                if (optimizedCount > 0) {
                    append("$optimizedCount vídeo(s) optimizado(s) (-$savedStr liberados)")
                } else {
                    append("Los vídeos seleccionados ya estaban optimizados")
                }
                if (skippedCount > 0 && optimizedCount > 0) {
                    append(" · $skippedCount ya óptimo(s)")
                }
                if (errorCount > 0) {
                    append(" · $errorCount con error")
                }
            }
            _uiState.update {
                it.copy(
                    isOptimizingVideoStorage = false,
                    videoOptimizeProgress = null,
                    videoOptimizeDetail = "",
                    snackbarMessage = msg
                )
            }
        }
    }

    private fun maybeAutoOptimizeVideoInBackground(video: VideoItem) {
        if (!settings.value.autoOptimizeVideoStorage) return
        if (video.storageMode != VideoStorageMode.INTERNAL) return
        if (_uiState.value.isOptimizingVideoStorage) return
        val preset = VideoCompressionPreset.fromId(settings.value.videoOptimizationPreset)
        viewModelScope.launch {
            runCatching {
                val (res, tmpFile) = VideoStorageOptimizer.optimizeVideo(
                    context = getApplication(),
                    video = video,
                    preset = preset
                )
                if (!res.skippedAlreadyOptimal && tmpFile != null) {
                    videoLibraryManager.replaceOptimizedVideoFile(video.id, tmpFile, res.updatedVideo)
                    refreshStorageStats()
                } else {
                    tmpFile?.let { runCatching { it.delete() } }
                }
            }
        }
    }

    fun cleanResidualStorage() {
        if (_uiState.value.isCleaningResidualStorage) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaningResidualStorage = true) }
            runCatching {
                val protectedIds = setOfNotNull(_uiState.value.activeReaderManga?.id)
                repository.cleanResidualStorage(backgroundTaskManager.tasks.value, protectedIds)
            }.onSuccess { report ->
                refreshStorageStats()
                val freedStr = MangaStorageOptimizer.formatBytesReadable(report.bytesFreed)
                val itemsDeleted = report.orphanMangaDirsDeleted + report.orphanFolderDirsDeleted + report.tempFilesDeleted
                val msg = if (report.bytesFreed > 0L || itemsDeleted > 0) {
                    "Limpieza completada: $freedStr liberados ($itemsDeleted archivo(s)/carpeta(s) temporal(es))."
                } else {
                    "No había archivos residuales o cachés sin usar."
                }
                _uiState.update {
                    it.copy(
                        isCleaningResidualStorage = false,
                        snackbarMessage = msg
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCleaningResidualStorage = false,
                        snackbarMessage = err.message ?: "No se pudieron limpiar los temporales"
                    )
                }
            }
        }
    }

    // Backup & Restore
    fun exportJsonBackup(uri: Uri, scope: BackupScope, custom: BackupCustomOptions = BackupCustomOptions()) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Generando archivo de respaldo JSON...") }
            runCatching {
                repository.exportBackupJsonToUri(uri, scope, custom)
            }.onSuccess {
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Respaldo JSON exportado correctamente") }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Error al exportar: ${err.message}") }
            }
        }
    }

    fun exportZipBackup(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Preparando copia de seguridad completa (.zip)...") }
            runCatching {
                repository.exportFullZipToUri(uri) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess {
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Copia ZIP completa exportada") }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Error al exportar ZIP: ${err.message}") }
            }
        }
    }

    fun exportSelectiveSingle(uri: Uri, selectedIds: Set<String>, format: BackupExportFormat) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Preparando exportación (${format.ext.uppercase()})...") }
            runCatching {
                repository.exportSelectiveToUri(uri, selectedIds, format) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "Exportación .${format.ext} guardada en almacenamiento externo"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "Error al exportar .${format.ext}: ${err.message}"
                    )
                }
            }
        }
    }

    fun exportSelectiveTree(treeUri: Uri, selectedIds: Set<String>, format: BackupExportFormat) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Exportando ${selectedIds.size} archivo(s)...") }
            runCatching {
                repository.exportSelectiveMultipleToTreeUri(treeUri, selectedIds, format) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "$count archivo(s) .${format.ext} exportados a la carpeta elegida"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "Error al exportar carpeta: ${err.message}"
                    )
                }
            }
        }
    }

    fun inspectRestoreFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Analizando respaldo...") }
            runCatching {
                repository.inspectBackupUri(uri)
            }.onSuccess { inspection ->
                _uiState.update { it.copy(backupProgressText = null, pendingRestoreInspection = inspection) }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = err.message ?: "Archivo de respaldo inválido") }
            }
        }
    }

    fun clearRestoreInspection() = _uiState.update { it.copy(pendingRestoreInspection = null) }

    fun applyRestore(overwrite: Boolean) {
        applyRestoreWithResolution(
            resolution = if (overwrite) DuplicateConflictResolution.OVERWRITE_EXISTING else DuplicateConflictResolution.SKIP_DUPLICATES,
            clearLibraryFirst = overwrite
        )
    }

    fun applyRestoreWithResolution(
        resolution: DuplicateConflictResolution,
        clearLibraryFirst: Boolean = false
    ) {
        val inspection = _uiState.value.pendingRestoreInspection ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(pendingRestoreInspection = null, backupProgressText = "Restaurando datos...") }
            runCatching {
                repository.applyRestoreWithResolution(inspection, resolution, clearLibraryFirst) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess { summary ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        restoreSummary = summary,
                        snackbarMessage = "Restauración completada: ${summary.mangasRestored} títulos"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Error al restaurar: ${err.message}") }
            }
        }
    }

    fun dismissRestoreSummary() = _uiState.update { it.copy(restoreSummary = null) }

    // Web Browser & Multi-Tab + Multi-Chapter Image Capture (persisted across restarts)
    private fun persistCurrentWebTabsToSettings(
        lastUrl: String?,
        lastScrollY: Int?,
        isTranslated: Boolean? = null,
        debounceMs: Long = 0L
    ) {
        webTabPersistJob?.cancel()
        webTabPersistJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            val st = _uiState.value
            val tabsSnapshot = st.webTabs
            val activeTabIdSnapshot = st.activeWebTabId
            repository.updateSettings { cur ->
                cur.copy(
                    lastWebUrl = lastUrl,
                    lastWebScrollY = lastScrollY ?: cur.lastWebScrollY,
                    webTranslationEnabled = isTranslated ?: cur.webTranslationEnabled,
                    savedWebTabs = tabsSnapshot,
                    activeWebTabId = activeTabIdSnapshot
                )
            }
        }
    }

    fun openNewWebTab(initialUrl: String? = null) {
        val newId = "tab_${System.currentTimeMillis()}_${_uiState.value.webTabs.size}"
        val cleanUrl = initialUrl?.takeIf { it.isNotBlank() }
        val newTab = WebTabState(
            id = newId,
            title = cleanUrl?.removePrefix("https://")?.removePrefix("http://")?.substringBefore("/") ?: "Inicio",
            url = cleanUrl
        )
        _uiState.update { st ->
            st.copy(
                webTabs = (st.webTabs + newTab).takeLast(12),
                activeWebTabId = newId,
                webCurrentUrl = cleanUrl,
                pendingWebRestoreScrollY = 0
            )
        }
        persistCurrentWebTabsToSettings(cleanUrl, 0)
    }

    fun switchWebTab(tabId: String) {
        val target = _uiState.value.webTabs.firstOrNull { it.id == tabId } ?: return
        _uiState.update {
            it.copy(
                activeWebTabId = target.id,
                webCurrentUrl = target.url,
                pendingWebRestoreScrollY = target.scrollY
            )
        }
        persistCurrentWebTabsToSettings(target.url, target.scrollY)
    }

    fun closeAllWebTabs() {
        val freshTab = WebTabState(
            id = "tab_${System.currentTimeMillis()}_0",
            title = "Inicio",
            url = null,
            scrollY = 0,
            isTranslated = false,
            faviconPath = null
        )
        _uiState.update {
            it.copy(
                webTabs = listOf(freshTab),
                activeWebTabId = freshTab.id,
                webCurrentUrl = null,
                pendingWebRestoreScrollY = 0
            )
        }
        persistCurrentWebTabsToSettings(null, 0)
    }

    fun closeWebTab(tabId: String) {
        val st = _uiState.value
        if (st.webTabs.size <= 1) {
            openWebUrl(null)
            return
        }
        val idx = st.webTabs.indexOfFirst { it.id == tabId }
        val remaining = st.webTabs.filterNot { it.id == tabId }
        val nextActive = if (st.activeWebTabId == tabId) {
            remaining[(idx - 1).coerceIn(0, remaining.lastIndex)]
        } else {
            remaining.firstOrNull { it.id == st.activeWebTabId } ?: remaining.first()
        }
        _uiState.update {
            it.copy(
                webTabs = remaining,
                activeWebTabId = nextActive.id,
                webCurrentUrl = nextActive.url,
                pendingWebRestoreScrollY = nextActive.scrollY
            )
        }
        persistCurrentWebTabsToSettings(nextActive.url, nextActive.scrollY)
    }

    fun updateActiveWebTabMeta(
        title: String? = null,
        url: String? = null,
        scrollY: Int? = null,
        isTranslated: Boolean? = null,
        faviconPath: String? = null
    ) {
        val currentState = _uiState.value
        val activeBefore = currentState.webTabs.firstOrNull { it.id == currentState.activeWebTabId } ?: return
        val nextTitle = title?.takeIf { it.isNotBlank() } ?: activeBefore.title
        val nextUrl = url ?: activeBefore.url
        val nextScroll = scrollY ?: activeBefore.scrollY
        val nextTranslated = isTranslated ?: activeBefore.isTranslated
        val nextFavicon = faviconPath?.takeIf { it.isNotBlank() } ?: activeBefore.faviconPath
        if (nextTitle == activeBefore.title &&
            nextUrl == activeBefore.url &&
            nextScroll == activeBefore.scrollY &&
            nextTranslated == activeBefore.isTranslated &&
            nextFavicon == activeBefore.faviconPath
        ) {
            return
        }
        _uiState.update { st ->
            val updatedTabs = st.webTabs.map { tab ->
                if (tab.id == st.activeWebTabId) {
                    tab.copy(
                        title = title?.takeIf { it.isNotBlank() } ?: tab.title,
                        url = url ?: tab.url,
                        scrollY = scrollY ?: tab.scrollY,
                        isTranslated = isTranslated ?: tab.isTranslated,
                        faviconPath = faviconPath?.takeIf { it.isNotBlank() } ?: tab.faviconPath
                    )
                } else tab
            }
            st.copy(webTabs = updatedTabs)
        }
        if (!_mangaAutoPilotState.value.isActive) {
            persistCurrentWebTabsToSettings(nextUrl, nextScroll, isTranslated, debounceMs = 650L)
        }
    }

    fun openWebUrl(url: String?) {
        val label = url?.removePrefix("https://")?.removePrefix("http://")?.substringBefore("/") ?: "Inicio"
        _uiState.update { st ->
            val updatedTabs = st.webTabs.map { tab ->
                if (tab.id == st.activeWebTabId) {
                    tab.copy(
                        url = url,
                        scrollY = 0,
                        title = label,
                        faviconPath = if (url == null) null else tab.faviconPath
                    )
                } else tab
            }
            st.copy(
                webTabs = updatedTabs,
                webCurrentUrl = url,
                pendingWebRestoreScrollY = 0
            )
        }
        persistCurrentWebTabsToSettings(url, 0)
    }

    fun syncActiveWebUrl(url: String?) {
        val currentState = _uiState.value
        val activeBefore = currentState.webTabs.firstOrNull { it.id == currentState.activeWebTabId }
        if (currentState.webCurrentUrl == url && (url.isNullOrBlank() || activeBefore?.url == url)) {
            return
        }
        _uiState.update { st ->
            val updatedTabs = st.webTabs.map { tab ->
                if (tab.id == st.activeWebTabId && !url.isNullOrBlank()) {
                    tab.copy(url = url)
                } else tab
            }
            st.copy(webTabs = updatedTabs, webCurrentUrl = url)
        }
        if (!_mangaAutoPilotState.value.isActive) {
            persistCurrentWebTabsToSettings(url, null, debounceMs = 650L)
        }
    }

    fun saveWebScrollY(scrollY: Int) {
        val safe = scrollY.coerceAtLeast(0)
        val currentState = _uiState.value
        val activeBefore = currentState.webTabs.firstOrNull { it.id == currentState.activeWebTabId }
        if (activeBefore != null && activeBefore.scrollY == safe) return
        _uiState.update { st ->
            st.copy(
                webTabs = st.webTabs.map { tab ->
                    if (tab.id == st.activeWebTabId) tab.copy(scrollY = safe) else tab
                }
            )
        }
        if (!_mangaAutoPilotState.value.isActive) {
            persistCurrentWebTabsToSettings(_uiState.value.webCurrentUrl, safe, debounceMs = 650L)
        }
    }

    fun consumeWebRestoreScrollY() {
        _uiState.update { it.copy(pendingWebRestoreScrollY = 0) }
    }

    fun clearWebCookiesAndSession(webView: WebView?) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            webView?.stopLoading()
            webView?.clearCache(true)
            webView?.clearHistory()
        }
        _uiState.update { st ->
            val updatedTabs = st.webTabs.map { tab ->
                if (tab.id == st.activeWebTabId) tab.copy(url = null, title = "Inicio", scrollY = 0, isTranslated = false)
                else tab
            }
            st.copy(
                webTabs = updatedTabs,
                webCurrentUrl = null,
                pendingWebRestoreScrollY = 0,
                snackbarMessage = "Cookies, caché y sesión web eliminadas"
            )
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { CookieManager.getInstance().flush() }
            }
            val tabsSnapshot = _uiState.value.webTabs
            val activeTabIdSnapshot = _uiState.value.activeWebTabId
            repository.updateSettings {
                it.copy(
                    lastWebUrl = null,
                    lastWebScrollY = 0,
                    webTranslationEnabled = false,
                    savedWebTabs = tabsSnapshot,
                    activeWebTabId = activeTabIdSnapshot
                )
            }
        }
    }

    fun clearWebCacheScheduled(
        webView: WebView?,
        keepLogins: Boolean = true,
        silent: Boolean = true
    ) {
        runCatching {
            if (keepLogins) {
                CookieManager.getInstance().flush()
            }
            webView?.clearCache(true)
            webView?.clearFormData()
            com.example.data.web.AdGuardDnsBlocker.clearCache()
            if (!keepLogins) {
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                webView?.clearHistory()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val nowMs = System.currentTimeMillis()
            val activeGraceCutoff = nowMs - 5_000L
            var freedBytes = 0L

            fun deleteRecursivelyCounting(target: File, skipRecentInDir: Boolean = false) {
                if (!target.exists()) return
                if (target.isDirectory) {
                    val children = target.listFiles() ?: emptyArray()
                    for (child in children) {
                        val protectRecent = skipRecentInDir && child.isFile && child.lastModified() >= activeGraceCutoff
                        if (!protectRecent) {
                            deleteRecursivelyCounting(child, skipRecentInDir)
                        }
                    }
                    if (target.listFiles()?.isEmpty() == true) {
                        target.delete()
                    }
                } else {
                    val len = target.length().coerceAtLeast(0L)
                    if (target.delete()) {
                        freedBytes += len
                    }
                }
            }

            // 1. 100% del cacheDir (conservando solo archivos de descargas activas en los últimos 5s)
            runCatching {
                app.cacheDir?.listFiles()?.forEach { entry ->
                    val name = entry.name
                    val isActiveIoDir = name == "kuro_web_downloads" || name == "kuro_web_chunks" || name == "kuro_vault_open"
                    if (isActiveIoDir && entry.isDirectory) {
                        entry.listFiles()?.forEach { sub ->
                            if (!(sub.isFile && sub.lastModified() >= activeGraceCutoff)) {
                                deleteRecursivelyCounting(sub, skipRecentInDir = true)
                            }
                        }
                    } else {
                        deleteRecursivelyCounting(entry)
                    }
                }
            }

            // 2. 100% de codeCacheDir y externalCacheDirs
            runCatching {
                app.codeCacheDir?.listFiles()?.forEach { deleteRecursivelyCounting(it) }
            }
            runCatching {
                app.externalCacheDirs?.filterNotNull()?.forEach { extCache ->
                    extCache.listFiles()?.forEach { deleteRecursivelyCounting(it) }
                }
            }

            // 3. 100% de cachés en disco de Chromium/WebView SIN tocar Cookies, Local Storage, Session Storage, IndexedDB ni Login Data
            runCatching {
                val dataRoot = app.filesDir.parentFile
                val webViewRoots = dataRoot?.listFiles()?.filter {
                    it.isDirectory && it.name.startsWith("app_webview")
                }.orEmpty()
                val chromiumCacheNames = listOf(
                    "Cache",
                    "Code Cache",
                    "GPUCache",
                    "ShaderCache",
                    "GrShaderCache",
                    "GraphiteDawnCache",
                    "DawnGraphiteCache",
                    "DawnWebGPUCache",
                    "VideoDecodeStats",
                    "blob_storage",
                    "Shared Dictionary",
                    "Service Worker/CacheStorage",
                    "Service Worker/ScriptCache"
                )
                for (wvRoot in webViewRoots) {
                    chromiumCacheNames.forEach { rel ->
                        deleteRecursivelyCounting(File(wvRoot, rel))
                    }
                    wvRoot.listFiles()?.filter {
                        it.isDirectory && (it.name == "Default" || it.name.startsWith("Profile"))
                    }?.forEach { profileDir ->
                        chromiumCacheNames.forEach { rel ->
                            deleteRecursivelyCounting(File(profileDir, rel))
                        }
                    }
                }
            }

            runCatching { CookieManager.getInstance().flush() }

            if (!silent) {
                val freedLabel = when {
                    freedBytes >= 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f MB", freedBytes / (1024.0 * 1024.0))
                    freedBytes >= 1024L -> "${freedBytes / 1024L} KB"
                    else -> "${freedBytes} B"
                }
                showSnackbar(
                    if (keepLogins) {
                        "Caché borrada 100% ($freedLabel • sesiones conservadas)"
                    } else {
                        "Caché, cookies y sesiones eliminadas ($freedLabel)"
                    }
                )
            }
        }
    }

    fun incrementAdGuardBlocked() = _uiState.update { it.copy(adGuardBlockedCount = it.adGuardBlockedCount + 1) }

    fun incrementAdGuardBlockedBatch(count: Int) {
        if (count <= 0) return
        _uiState.update { it.copy(adGuardBlockedCount = it.adGuardBlockedCount + count) }
    }

    fun resetAdGuardBlocked() = _uiState.update { it.copy(adGuardBlockedCount = 0) }

    fun openWebCaptureDraft(draft: WebCaptureDraft) {
        val pilot = _mangaAutoPilotState.value
        if (pilot.isActive && !pilot.isPaused && pilot.targetType == CrawlTargetType.MANGA) {
            val curCh = pilot.queue.getOrNull(pilot.currentIndex)
            val staged = StagedWebChapter(
                id = "pilot_${pilot.taskId}_${pilot.currentIndex}",
                chapterNumber = pilot.currentIndex + 1,
                title = curCh?.title?.ifBlank { draft.pageTitle } ?: draft.pageTitle.ifBlank { "Capítulo ${pilot.currentIndex + 1}" },
                pageUrl = draft.pageUrl,
                userAgent = draft.userAgent,
                cookies = draft.cookies,
                images = draft.images
            )
            onAutoPilotChapterExtracted(pilot.taskId, pilot.currentIndex, staged)
        }
    }

    fun dismissWebCaptureDraft() {
        _uiState.update { it.copy(webCaptureDraft = null) }
    }

    fun confirmChapterAndAddMore(
        mangaTitle: String,
        mangaAuthor: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapterTitle: String,
        images: List<ExtractedWebImage>,
        closeModalToContinue: Boolean
    ) {
        val draft = _uiState.value.webCaptureDraft ?: return
        val selected = images.filter { it.selected }
        if (selected.isEmpty()) {
            showSnackbar("Selecciona al menos una imagen para confirmar el capítulo")
            return
        }
        _uiState.update { st ->
            val nextNum = st.stagedWebChapters.size + 1
            val newCh = StagedWebChapter(
                id = "staged_ch_${System.currentTimeMillis()}_$nextNum",
                chapterNumber = nextNum,
                title = chapterTitle.trim().ifBlank { "Capítulo $nextNum" },
                pageUrl = draft.pageUrl,
                userAgent = draft.userAgent,
                cookies = draft.cookies,
                images = images
            )
            st.copy(
                stagedWebChapters = st.stagedWebChapters + newCh,
                stagedMangaTitle = mangaTitle.trim().ifBlank { st.stagedMangaTitle.ifBlank { draft.pageTitle } },
                stagedMangaAuthor = mangaAuthor.trim().ifBlank { st.stagedMangaAuthor },
                stagedMangaDirection = readingDirection,
                stagedMangaSeriesId = seriesId,
                webCaptureDraft = if (closeModalToContinue) null else st.webCaptureDraft,
                snackbarMessage = "Capítulo $nextNum confirmado (${selected.size} págs.). Navega al siguiente capítulo."
            )
        }
        persistManualMangaStaging()
    }

    fun updateStagedWebChapter(updated: StagedWebChapter) {
        _uiState.update { st ->
            val next = st.stagedWebChapters.map { ch ->
                if (ch.id == updated.id) updated else ch
            }
            st.copy(stagedWebChapters = next)
        }
        persistManualMangaStaging()
    }

    private fun persistManualMangaStaging() {
        val st = _uiState.value
        val chaptersSnap = st.stagedWebChapters
        val titleSnap = st.stagedMangaTitle
        val authorSnap = st.stagedMangaAuthor
        val dirSnap = st.stagedMangaDirection
        val seriesSnap = st.stagedMangaSeriesId
        viewModelScope.launch(Dispatchers.IO) {
            if (chaptersSnap.isEmpty()) {
                manualMangaStagingStore.clear()
            } else {
                manualMangaStagingStore.save(
                    title = titleSnap,
                    author = authorSnap,
                    direction = dirSnap,
                    seriesId = seriesSnap,
                    chapters = chaptersSnap
                )
            }
        }
    }

    fun removeStagedWebChapter(chapterId: String) {
        _uiState.update { st ->
            val updated = st.stagedWebChapters
                .filterNot { it.id == chapterId }
                .mapIndexed { idx, ch -> ch.copy(chapterNumber = idx + 1) }
            st.copy(
                stagedWebChapters = updated,
                showStagedMangaReviewDialog = if (updated.isEmpty()) false else st.showStagedMangaReviewDialog
            )
        }
        persistManualMangaStaging()
    }

    fun reorderStagedWebChapter(fromIdx: Int, toIdx: Int) {
        _uiState.update { st ->
            val cur = st.stagedWebChapters.toMutableList()
            if (fromIdx !in cur.indices || toIdx !in cur.indices || fromIdx == toIdx) return@update st
            val moved = cur.removeAt(fromIdx)
            cur.add(toIdx, moved)
            st.copy(stagedWebChapters = cur.mapIndexed { idx, ch -> ch.copy(chapterNumber = idx + 1) })
        }
        persistManualMangaStaging()
    }

    fun openStagedMangaReview() {
        val st = _uiState.value
        if (st.stagedWebChapters.isEmpty()) {
            showSnackbar("No hay capítulos preparados todavía. Captura al menos un capítulo primero.")
            return
        }
        _uiState.update { it.copy(showStagedMangaReviewDialog = true) }
    }

    fun dismissStagedMangaReview() {
        _uiState.update { it.copy(showStagedMangaReviewDialog = false) }
    }

    fun updateInteractiveHudForegroundVisibility(visible: Boolean) {
        _uiState.update { st ->
            if (st.isInteractiveHudForegroundVisible == visible) st
            else st.copy(isInteractiveHudForegroundVisible = visible)
        }
    }

    fun updateInteractivePrepareState(
        active: Boolean,
        title: String,
        statusText: String?,
        onRestore: () -> Unit,
        onCancel: () -> Unit
    ) {
        if (active) {
            interactivePrepareRestoreCb = onRestore
            interactivePrepareCancelCb = onCancel
        } else {
            interactivePrepareCancelCb = null
        }
        _uiState.update { st ->
            st.copy(
                isInteractivePreparingCbz = active,
                interactivePrepareTitle = if (active) title else "",
                interactivePrepareStatusText = if (active) statusText else null
            )
        }
    }

    fun openActiveCbzBuildDetails() {
        val st = _uiState.value
        when {
            st.stagedWebChapters.isNotEmpty() -> {
                _uiState.update { it.copy(showStagedMangaReviewDialog = true) }
            }
            st.isCreatingWebManga -> {
                _uiState.update { it.copy(showCbzProgressModal = true) }
            }
            st.isInteractivePreparingCbz -> {
                interactivePrepareRestoreCb?.invoke()
                _uiState.update { it.copy(currentTab = NavTab.WEB) }
            }
            else -> {
                showSnackbar("No hay empaquetado de .cbz activo.")
            }
        }
    }

    fun dismissCbzProgressModal() {
        _uiState.update { it.copy(showCbzProgressModal = false) }
    }

    fun clearStagedWebChapters() {
        _uiState.update {
            it.copy(
                stagedWebChapters = emptyList(),
                stagedMangaTitle = "",
                stagedMangaAuthor = "",
                stagedMangaDirection = null,
                stagedMangaSeriesId = null,
                showStagedMangaReviewDialog = false
            )
        }
        _mangaAutoPilotState.value = MangaAutoPilotState()
        viewModelScope.launch(Dispatchers.IO) {
            manualMangaStagingStore.clear()
            WebMangaCreator.clearResumeStaging(getApplication())
        }
    }

    private fun computeStagedBuildResumeKey(chapters: List<StagedWebChapter>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("ch:${chapters.size};".toByteArray(Charsets.UTF_8))
        chapters.forEach { ch ->
            digest.update(ch.pageUrl.toByteArray(Charsets.UTF_8))
            digest.update(';'.code.toByte())
            val sel = ch.images.filter { it.selected }
            digest.update("n:${sel.size};".toByteArray(Charsets.UTF_8))
            sel.firstOrNull()?.let { img ->
                digest.update((img.highResUrl ?: img.url).toByteArray(Charsets.UTF_8))
                digest.update(';'.code.toByte())
            }
            sel.lastOrNull()?.let { img ->
                digest.update((img.highResUrl ?: img.url).toByteArray(Charsets.UTF_8))
                digest.update(';'.code.toByte())
            }
        }
        return digest.digest().take(12).joinToString("") { "%02x".format(it) }
    }

    private fun startOrUpdateMangaBuildForeground(
        title: String,
        done: Int,
        total: Int,
        bytes: Long,
        speedBps: Long
    ) {
        VideoDownloadForegroundService.startOrUpdate(
            context = getApplication(),
            title = title,
            status = "Empaquetando CBZ ($done/$total imágenes)",
            downloadedBytes = bytes,
            totalBytes = (total.toLong() * 450L * 1024L).coerceAtLeast(bytes.coerceAtLeast(1L)),
            speedBps = speedBps,
            connections = if (total >= 1500) 24 else 16
        )
    }

    private fun stopMangaBuildForegroundIfIdle() {
        val hasRunningBgManga = backgroundTaskManager.tasks.value.any {
            it.targetType == CrawlTargetType.MANGA && it.status == BackgroundTaskStatus.RUNNING
        }
        if (!hasRunningBgManga) {
            VideoDownloadForegroundService.stop(getApplication())
        }
    }

    fun finalizeStagedWebMangaWithMeta(
        title: String,
        author: String,
        direction: ReadingDirection,
        seriesId: String?,
        openAfter: Boolean = false
    ) {
        _uiState.update {
            it.copy(
                stagedMangaTitle = title.trim().ifBlank { it.stagedMangaTitle.ifBlank { "Manga Web" } },
                stagedMangaAuthor = author.trim().ifBlank { it.stagedMangaAuthor.ifBlank { "Web" } },
                stagedMangaDirection = direction,
                stagedMangaSeriesId = seriesId
            )
        }
        finalizeStagedWebManga(openAfter = openAfter)
    }

    fun finalizeStagedWebManga(openAfter: Boolean = false) {
        val st = _uiState.value
        if (st.stagedWebChapters.isEmpty()) {
            showSnackbar("No hay capítulos preparados para construir el manga.")
            return
        }
        if (st.isCreatingWebManga) {
            showSnackbar("Ya se está construyendo el manga. Espera a que finalice.")
            return
        }
        val validChapters = st.stagedWebChapters.filter { ch -> ch.images.any { it.selected } }
        if (validChapters.isEmpty()) {
            showSnackbar("Ninguno de los capítulos preparados contiene imágenes seleccionadas.")
            return
        }
        val total = validChapters.sumOf { ch -> ch.images.count { it.selected } }
        val firstCh = validChapters.first()
        val buildTitle = st.stagedMangaTitle.ifBlank { "Manga Web" }
        val resumeKey = if (total >= 15) computeStagedBuildResumeKey(validChapters) else null
        val useForegroundService = true
        webMangaCreateJob?.cancel()
        webMangaCreateJob = viewModelScope.launch {
            val prevCancelCallback = VideoDownloadForegroundService.onCancelRequested
            val latestDone = AtomicInteger(0)
            val latestBytes = AtomicLong(0L)
            val lastFgUpdateMono = AtomicLong(0L)
            val speedWindowStartMono = AtomicLong(android.os.SystemClock.elapsedRealtime())
            val speedWindowStartBytes = AtomicLong(0L)
            val lastSpeedBps = AtomicLong(0L)
            if (useForegroundService) {
                if (prevCancelCallback == null) {
                    VideoDownloadForegroundService.onCancelRequested = { cancelWebMangaCreation() }
                }
                startOrUpdateMangaBuildForeground(buildTitle, 0, total, 0L, 0L)
            }
            _uiState.update { it.copy(isCreatingWebManga = true, webCreateProgress = 0 to total, webCreateTitle = buildTitle) }
            try {
                runCatching {
                    repository.createMultiChapterMangaFromWebWithReport(
                        title = buildTitle,
                        author = st.stagedMangaAuthor.ifBlank { "Web" },
                        readingDirection = st.stagedMangaDirection ?: settings.value.defaultReadingDirection,
                        seriesId = st.stagedMangaSeriesId,
                        chapters = validChapters,
                        onProgress = { done, tot ->
                            latestDone.set(done)
                            _uiState.update { s -> s.copy(webCreateProgress = done to tot) }
                            if (useForegroundService) {
                                val nowMono = android.os.SystemClock.elapsedRealtime()
                                val prevMono = lastFgUpdateMono.get()
                                if (done == tot || (nowMono - prevMono >= 900L && lastFgUpdateMono.compareAndSet(prevMono, nowMono))) {
                                    startOrUpdateMangaBuildForeground(buildTitle, done, tot, latestBytes.get(), lastSpeedBps.get())
                                }
                            }
                        },
                        onBytesProgress = { bytes ->
                            latestBytes.set(bytes)
                            if (useForegroundService) {
                                val nowMono = android.os.SystemClock.elapsedRealtime()
                                val winStart = speedWindowStartMono.get()
                                val dt = nowMono - winStart
                                if (dt >= 800L && speedWindowStartMono.compareAndSet(winStart, nowMono)) {
                                    val prevB = speedWindowStartBytes.getAndSet(bytes)
                                    val db = (bytes - prevB).coerceAtLeast(0L)
                                    lastSpeedBps.set((db * 1000L) / dt.coerceAtLeast(1L))
                                }
                                val prevMono = lastFgUpdateMono.get()
                                if (nowMono - prevMono >= 900L && lastFgUpdateMono.compareAndSet(prevMono, nowMono)) {
                                    startOrUpdateMangaBuildForeground(buildTitle, latestDone.get(), total, bytes, lastSpeedBps.get())
                                }
                            }
                        },
                        resumeKey = resumeKey
                    )
                }.onSuccess { result ->
                val created = result.manga
                if (created == null) {
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            webCreateProgress = null,
                            webCreateTitle = "",
                            snackbarMessage = "No se pudo descargar ninguna imagen (${result.failedImages.size} fallidas)."
                        )
                    }
                    return@onSuccess
                }
                refreshStorageStats()
                val hasFailures = result.failedImages.isNotEmpty()
                val showDiagnosticModal = hasFailures
                if (hasFailures) {
                    offlineStatusStore.recordPartial(
                        mangaId = created.id,
                        savedUnits = result.savedCount,
                        expectedUnits = result.requestedCount,
                        failedItems = result.failedImages.mapIndexed { idx, img ->
                            FailedOfflineItem(
                                index = idx + 1,
                                title = img.alt.ifBlank { "Página fallida ${idx + 1}" },
                                url = img.highResUrl ?: img.url,
                                reason = img.lastError ?: "No descargada",
                                isChapter = false
                            )
                        },
                        sourceUrl = firstCh.pageUrl,
                        originalResCount = result.originalResCount,
                        smallOnlyCount = result.smallOnlyCount,
                        referer = firstCh.pageUrl,
                        userAgent = firstCh.userAgent,
                        cookies = firstCh.cookies
                    )
                } else {
                    offlineStatusStore.recordComplete(
                        mangaId = created.id,
                        expectedUnits = created.pageCount,
                        sourceUrl = firstCh.pageUrl,
                        originalResCount = result.originalResCount,
                        smallOnlyCount = result.smallOnlyCount
                    )
                }
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCreateTitle = "",
                        webCaptureDraft = null,
                        stagedWebChapters = emptyList(),
                        stagedMangaTitle = "",
                        stagedMangaAuthor = "",
                        stagedMangaDirection = null,
                        stagedMangaSeriesId = null,
                        showStagedMangaReviewDialog = false,
                        webCaptureRetryManga = if (showDiagnosticModal) created else null,
                        webCaptureFailedImages = result.failedImages,
                        webCaptureDiagnostics = result.diagnostics,
                        webCaptureOriginalResCount = result.originalResCount,
                        webCaptureSmallOnlyCount = result.smallOnlyCount,
                        webCaptureRetryReferer = firstCh.pageUrl,
                        webCaptureRetryUserAgent = firstCh.userAgent,
                        webCaptureRetryCookies = firstCh.cookies,
                        snackbarMessage = when {
                            hasFailures -> "\"${created.title}\" guardado con ${result.savedCount}/${result.requestedCount} imágenes (${result.failedImages.size} fallidas)."
                            else -> "\"${created.title}\" guardado (${created.chapters.size} caps. · ${created.pageCount} págs.)"
                        },
                        activeReaderManga = if (openAfter && !showDiagnosticModal) created else it.activeReaderManga,
                        readerStartPage = if (openAfter && !showDiagnosticModal) 1 else it.readerStartPage,
                        isReaderMinimized = if (openAfter && !showDiagnosticModal) false else it.isReaderMinimized
                    )
                }
                _mangaAutoPilotState.value = MangaAutoPilotState()
                viewModelScope.launch(Dispatchers.IO) { manualMangaStagingStore.clear() }
            }.onFailure { err ->
                if (err is CancellationException) {
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            webCreateProgress = null,
                            webCreateTitle = "",
                            snackbarMessage = "Descarga cancelada"
                        )
                    }
                    return@onFailure
                }
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCreateTitle = "",
                        snackbarMessage = err.message ?: "No se pudo crear el manga multi-capítulo"
                    )
                }
            }
            } finally {
                if (useForegroundService) {
                    if (prevCancelCallback == null) {
                        VideoDownloadForegroundService.onCancelRequested = null
                    }
                    stopMangaBuildForegroundIfIdle()
                }
            }
        }
    }

    fun createMangaFromWebCapture(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        images: List<ExtractedWebImage>,
        chapterTitle: String = "Capítulo 1",
        openAfter: Boolean = false
    ) {
        val st = _uiState.value
        val draft = st.webCaptureDraft ?: return
        if (st.isCreatingWebManga) return

        val selected = images.filter { it.selected }
        val chaptersToBuild = if (st.stagedWebChapters.isNotEmpty()) {
            if (selected.isNotEmpty()) {
                val nextNum = st.stagedWebChapters.size + 1
                st.stagedWebChapters + StagedWebChapter(
                    id = "staged_final_$nextNum",
                    chapterNumber = nextNum,
                    title = chapterTitle.trim().ifBlank { "Capítulo $nextNum" },
                    pageUrl = draft.pageUrl,
                    userAgent = draft.userAgent,
                    cookies = draft.cookies,
                    images = selected
                )
            } else {
                st.stagedWebChapters
            }
        } else {
            listOf(
                StagedWebChapter(
                    id = "staged_single",
                    chapterNumber = 1,
                    title = chapterTitle.trim().ifBlank { "Capítulo 1" },
                    pageUrl = draft.pageUrl,
                    userAgent = draft.userAgent,
                    cookies = draft.cookies,
                    images = selected
                )
            )
        }

        val totalImages = chaptersToBuild.sumOf { it.images.size }
        val firstCh = chaptersToBuild.first()
        webMangaCreateJob?.cancel()
        webMangaCreateJob = viewModelScope.launch {
            val captureTitle = title.ifBlank { st.stagedMangaTitle.ifBlank { "Manga Web" } }
            _uiState.update { it.copy(isCreatingWebManga = true, webCreateProgress = 0 to totalImages, webCreateTitle = captureTitle) }
            runCatching {
                repository.createMultiChapterMangaFromWebWithReport(
                    title = title.ifBlank { st.stagedMangaTitle.ifBlank { "Manga Web" } },
                    author = author.ifBlank { st.stagedMangaAuthor },
                    readingDirection = readingDirection,
                    seriesId = seriesId ?: st.stagedMangaSeriesId,
                    chapters = chaptersToBuild,
                    onProgress = { done, total ->
                        _uiState.update { cur -> cur.copy(webCreateProgress = done to total) }
                    }
                )
            }.onSuccess { result ->
                val created = result.manga
                if (created == null) {
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            webCreateProgress = null,
                            webCreateTitle = "",
                            showCbzProgressModal = false,
                            snackbarMessage = "No se pudo descargar ninguna imagen (${result.failedImages.size} fallidas)."
                        )
                    }
                    return@onSuccess
                }
                refreshStorageStats()
                val hasFailures = result.failedImages.isNotEmpty()
                val showDiagnosticModal = hasFailures
                if (hasFailures) {
                    offlineStatusStore.recordPartial(
                        mangaId = created.id,
                        savedUnits = result.savedCount,
                        expectedUnits = result.requestedCount,
                        failedItems = result.failedImages.mapIndexed { idx, img ->
                            FailedOfflineItem(
                                index = idx + 1,
                                title = img.alt.ifBlank { "Página fallida ${idx + 1}" },
                                url = img.highResUrl ?: img.url,
                                reason = img.lastError ?: "No descargada",
                                isChapter = false
                            )
                        },
                        sourceUrl = firstCh.pageUrl,
                        originalResCount = result.originalResCount,
                        smallOnlyCount = result.smallOnlyCount,
                        referer = firstCh.pageUrl,
                        userAgent = firstCh.userAgent,
                        cookies = firstCh.cookies
                    )
                } else {
                    offlineStatusStore.recordComplete(
                        mangaId = created.id,
                        expectedUnits = created.pageCount,
                        sourceUrl = firstCh.pageUrl,
                        originalResCount = result.originalResCount,
                        smallOnlyCount = result.smallOnlyCount
                    )
                }
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCreateTitle = "",
                        showCbzProgressModal = false,
                        webCaptureDraft = null,
                        stagedWebChapters = emptyList(),
                        stagedMangaTitle = "",
                        stagedMangaAuthor = "",
                        stagedMangaDirection = null,
                        stagedMangaSeriesId = null,
                        webCaptureRetryManga = if (showDiagnosticModal) created else null,
                        webCaptureFailedImages = result.failedImages,
                        webCaptureDiagnostics = result.diagnostics,
                        webCaptureOriginalResCount = result.originalResCount,
                        webCaptureSmallOnlyCount = result.smallOnlyCount,
                        webCaptureRetryReferer = firstCh.pageUrl,
                        webCaptureRetryUserAgent = firstCh.userAgent,
                        webCaptureRetryCookies = firstCh.cookies,
                        snackbarMessage = when {
                            hasFailures -> "\"${created.title}\" guardado con ${result.savedCount}/${result.requestedCount} imágenes (${result.failedImages.size} fallidas)."
                            else -> "\"${created.title}\" guardado (${created.chapters.size} cap. · ${created.pageCount} págs.)"
                        },
                        activeReaderManga = if (openAfter && !showDiagnosticModal) created else it.activeReaderManga,
                        readerStartPage = if (openAfter && !showDiagnosticModal) 1 else it.readerStartPage,
                        isReaderMinimized = if (openAfter && !showDiagnosticModal) false else it.isReaderMinimized
                    )
                }
                viewModelScope.launch(Dispatchers.IO) { manualMangaStagingStore.clear() }
            }.onFailure { err ->
                if (err is CancellationException) {
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            webCreateProgress = null,
                            webCreateTitle = "",
                            showCbzProgressModal = false,
                            snackbarMessage = "Descarga cancelada"
                        )
                    }
                    return@onFailure
                }
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCreateTitle = "",
                        showCbzProgressModal = false,
                        snackbarMessage = err.message ?: "No se pudo crear el manga desde la web"
                    )
                }
            }
        }
    }

    fun downloadInteractiveWebChapters(
        title: String,
        chapters: List<StagedWebChapter>,
        onFinished: (created: Boolean) -> Unit = {}
    ) {
        val validChapters = chapters.mapNotNull { ch ->
            val selected = ch.images.filter { it.selected }
            if (selected.isEmpty()) null else ch.copy(images = selected)
        }
        if (validChapters.isEmpty()) {
            showSnackbar("Selecciona al menos una imagen para descargar.")
            onFinished(false)
            return
        }
        if (_uiState.value.isCreatingWebManga) {
            showSnackbar("Ya hay una descarga o empaquetado en curso.")
            onFinished(false)
            return
        }
        val totalImages = validChapters.sumOf { it.images.size }
        val firstCh = validChapters.first()
        val resolvedTitle = title.trim().ifBlank { "Manga Web" }
        val direction = settings.value.defaultReadingDirection
        val resumeKey = if (totalImages >= 15) computeStagedBuildResumeKey(validChapters) else null

        webMangaCreateJob?.cancel()
        webMangaCreateJob = viewModelScope.launch {
            val prevCancelCallback = VideoDownloadForegroundService.onCancelRequested
            val latestDone = AtomicInteger(0)
            val latestBytes = AtomicLong(0L)
            val lastFgUpdateMono = AtomicLong(0L)
            val speedWindowStartMono = AtomicLong(android.os.SystemClock.elapsedRealtime())
            val speedWindowStartBytes = AtomicLong(0L)
            val lastSpeedBps = AtomicLong(0L)
            if (prevCancelCallback == null) {
                VideoDownloadForegroundService.onCancelRequested = { cancelWebMangaCreation() }
            }
            _uiState.update {
                it.copy(
                    isCreatingWebManga = true,
                    webCreateProgress = 0 to totalImages,
                    webCreateTitle = resolvedTitle,
                    isInteractivePreparingCbz = false,
                    interactivePrepareTitle = "",
                    interactivePrepareStatusText = null
                )
            }
            startOrUpdateMangaBuildForeground(resolvedTitle, 0, totalImages, 0L, 0L)
            try {
                runCatching {
                    repository.createMultiChapterMangaFromWebWithReport(
                        title = resolvedTitle,
                        author = "Web",
                        readingDirection = direction,
                        seriesId = null,
                        chapters = validChapters,
                        onProgress = { done, total ->
                            latestDone.set(done)
                            _uiState.update { cur -> cur.copy(webCreateProgress = done to total) }
                            val nowMono = android.os.SystemClock.elapsedRealtime()
                            val prevMono = lastFgUpdateMono.get()
                            if (done == total || (nowMono - prevMono >= 900L && lastFgUpdateMono.compareAndSet(prevMono, nowMono))) {
                                startOrUpdateMangaBuildForeground(resolvedTitle, done, total, latestBytes.get(), lastSpeedBps.get())
                            }
                        },
                        onBytesProgress = { bytes ->
                            latestBytes.set(bytes)
                            val nowMono = android.os.SystemClock.elapsedRealtime()
                            val winStart = speedWindowStartMono.get()
                            val dt = nowMono - winStart
                            if (dt >= 800L && speedWindowStartMono.compareAndSet(winStart, nowMono)) {
                                val prevB = speedWindowStartBytes.getAndSet(bytes)
                                val db = (bytes - prevB).coerceAtLeast(0L)
                                lastSpeedBps.set((db * 1000L) / dt.coerceAtLeast(1L))
                            }
                            val prevMono = lastFgUpdateMono.get()
                            if (nowMono - prevMono >= 900L && lastFgUpdateMono.compareAndSet(prevMono, nowMono)) {
                                startOrUpdateMangaBuildForeground(resolvedTitle, latestDone.get(), totalImages, bytes, lastSpeedBps.get())
                            }
                        },
                        resumeKey = resumeKey
                    )
                }.onSuccess { result ->
                    val created = result.manga
                    if (created == null) {
                        val topErr = result.failedImages
                            .mapNotNull { it.lastError?.trim()?.takeIf { s -> s.isNotBlank() } }
                            .groupingBy { it }
                            .eachCount()
                            .maxByOrNull { it.value }
                            ?.key
                        val reasonSuffix = if (!topErr.isNullOrBlank()) " · Motivo: $topErr" else ""
                        _uiState.update {
                            it.copy(
                                isCreatingWebManga = false,
                                webCreateProgress = null,
                                webCreateTitle = "",
                                showCbzProgressModal = false,
                                snackbarMessage = "No se pudo descargar ninguna imagen (${result.failedImages.size} fallidas)$reasonSuffix"
                            )
                        }
                        onFinished(false)
                        return@onSuccess
                    }
                    refreshStorageStats()
                    val hasFailures = result.failedImages.isNotEmpty()
                    if (hasFailures) {
                        offlineStatusStore.recordPartial(
                            mangaId = created.id,
                            savedUnits = result.savedCount,
                            expectedUnits = result.requestedCount,
                            failedItems = result.failedImages.mapIndexed { idx, img ->
                                FailedOfflineItem(
                                    index = idx + 1,
                                    title = img.alt.ifBlank { "Página fallida ${idx + 1}" },
                                    url = img.highResUrl ?: img.url,
                                    reason = img.lastError ?: "No descargada",
                                    isChapter = false
                                )
                            },
                            sourceUrl = firstCh.pageUrl,
                            originalResCount = result.originalResCount,
                            smallOnlyCount = result.smallOnlyCount,
                            referer = firstCh.pageUrl,
                            userAgent = firstCh.userAgent,
                            cookies = firstCh.cookies
                        )
                    } else {
                        offlineStatusStore.recordComplete(
                            mangaId = created.id,
                            expectedUnits = created.pageCount,
                            sourceUrl = firstCh.pageUrl,
                            originalResCount = result.originalResCount,
                            smallOnlyCount = result.smallOnlyCount
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            webCreateProgress = null,
                            webCreateTitle = "",
                            showCbzProgressModal = false,
                            webCaptureRetryManga = if (hasFailures) created else null,
                            webCaptureFailedImages = result.failedImages,
                            webCaptureDiagnostics = result.diagnostics,
                            webCaptureOriginalResCount = result.originalResCount,
                            webCaptureSmallOnlyCount = result.smallOnlyCount,
                            webCaptureRetryReferer = firstCh.pageUrl,
                            webCaptureRetryUserAgent = firstCh.userAgent,
                            webCaptureRetryCookies = firstCh.cookies,
                            snackbarMessage = when {
                                hasFailures -> {
                                    val topErr = result.failedImages
                                        .mapNotNull { it.lastError?.trim()?.takeIf { s -> s.isNotBlank() } }
                                        .groupingBy { it }
                                        .eachCount()
                                        .maxByOrNull { it.value }
                                        ?.key
                                    val reasonSuffix = if (!topErr.isNullOrBlank()) " · $topErr" else ""
                                    "\"${created.title}\" guardado con ${result.savedCount}/${result.requestedCount} imágenes (${result.failedImages.size} fallidas$reasonSuffix)."
                                }
                                else -> "\"${created.title}\" guardado en biblioteca (${created.chapters.size} cap. · ${created.pageCount} págs.)"
                            }
                        )
                    }
                    onFinished(true)
                }.onFailure { err ->
                    if (err is CancellationException) {
                        _uiState.update {
                            it.copy(
                                isCreatingWebManga = false,
                                webCreateProgress = null,
                                webCreateTitle = "",
                                showCbzProgressModal = false,
                                snackbarMessage = "Descarga cancelada"
                            )
                        }
                        onFinished(false)
                        return@onFailure
                    }
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            webCreateProgress = null,
                            webCreateTitle = "",
                            showCbzProgressModal = false,
                            snackbarMessage = err.message ?: "No se pudo descargar y crear el .cbz"
                        )
                    }
                    onFinished(false)
                }
            } finally {
                if (prevCancelCallback == null) {
                    VideoDownloadForegroundService.onCancelRequested = null
                }
                stopMangaBuildForegroundIfIdle()
            }
        }
    }

    fun cancelWebMangaCreation() {
        webMangaCreateJob?.cancel()
        webMangaCreateJob = null
        interactivePrepareCancelCb?.invoke()
        interactivePrepareCancelCb = null
        stopMangaBuildForegroundIfIdle()
        _uiState.update {
            it.copy(
                isCreatingWebManga = false,
                webCreateProgress = null,
                webCreateTitle = "",
                showCbzProgressModal = false,
                isInteractivePreparingCbz = false,
                interactivePrepareTitle = "",
                interactivePrepareStatusText = null,
                snackbarMessage = "Descarga cancelada"
            )
        }
    }

    fun retryFailedCapturedImages() {
        val st = _uiState.value
        val target = st.webCaptureRetryManga ?: return
        val failed = st.webCaptureFailedImages
        if (failed.isEmpty() || st.isCreatingWebManga) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true, webCreateProgress = 0 to failed.size) }
            runCatching {
                repository.appendRecoveredImagesToManga(
                    existingManga = target,
                    imagesToRetry = failed,
                    referer = st.webCaptureRetryReferer,
                    userAgent = st.webCaptureRetryUserAgent,
                    cookies = st.webCaptureRetryCookies,
                    onProgress = { done, tot ->
                        _uiState.update { cur -> cur.copy(webCreateProgress = done to tot) }
                    }
                )
            }.onSuccess { result ->
                refreshStorageStats()
                val updated = result.manga ?: target
                val remaining = result.failedImages
                if (remaining.isEmpty()) {
                    offlineStatusStore.recordComplete(
                        mangaId = updated.id,
                        expectedUnits = updated.pageCount,
                        sourceUrl = st.webCaptureRetryReferer,
                        originalResCount = result.originalResCount,
                        smallOnlyCount = result.smallOnlyCount
                    )
                } else {
                    offlineStatusStore.recordPartial(
                        mangaId = updated.id,
                        savedUnits = updated.pageCount,
                        expectedUnits = updated.pageCount + remaining.size,
                        failedItems = remaining.mapIndexed { idx, img ->
                            FailedOfflineItem(
                                index = idx + 1,
                                title = img.alt.ifBlank { "Página ${idx + 1}" },
                                url = img.highResUrl ?: img.url,
                                reason = img.lastError ?: "No descargada",
                                isChapter = false
                            )
                        },
                        sourceUrl = st.webCaptureRetryReferer,
                        originalResCount = result.originalResCount,
                        smallOnlyCount = result.smallOnlyCount,
                        referer = st.webCaptureRetryReferer,
                        userAgent = st.webCaptureRetryUserAgent,
                        cookies = st.webCaptureRetryCookies
                    )
                }
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCaptureRetryManga = if (remaining.isNotEmpty()) updated else null,
                        webCaptureFailedImages = remaining,
                        webCaptureDiagnostics = result.diagnostics,
                        webCaptureOriginalResCount = result.originalResCount,
                        webCaptureSmallOnlyCount = result.smallOnlyCount,
                        snackbarMessage = if (remaining.isEmpty()) {
                            "Recuperadas todas las imágenes (${result.savedCount}) en \"${updated.title}\"."
                        } else {
                            "Recuperadas ${result.savedCount}; ${remaining.size} aún fallan."
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        snackbarMessage = err.message ?: "Error al reintentar imágenes fallidas"
                    )
                }
            }
        }
    }

    fun retryMissingOfflineItems(mangaId: String) {
        val manga = mangas.value.firstOrNull { it.id == mangaId } ?: return
        val record = offlineStatuses.value[mangaId]
        if (record == null || record.failedItems.isEmpty()) {
            showSnackbar("No hay elementos faltantes registrados para esta obra.")
            return
        }
        val isImageBook = manga.format.isMangaArchive
        if (isImageBook) {
            val failedImages = record.failedItems.mapIndexed { idx, item ->
                ExtractedWebImage(
                    id = "retry_${idx}_${item.url.hashCode()}",
                    url = item.url,
                    alt = item.title,
                    selected = true,
                    lastError = item.reason
                )
            }
            _uiState.update {
                it.copy(
                    selectedDetailsMangaId = null,
                    webCaptureRetryManga = manga,
                    webCaptureFailedImages = failedImages,
                    webCaptureRetryReferer = record.referer.ifBlank { record.sourceUrl },
                    webCaptureRetryUserAgent = record.userAgent,
                    webCaptureRetryCookies = record.cookies
                )
            }
            retryFailedCapturedImages()
        } else {
            // Novel / chapter failures -> relaunch targeted background task for missing chapters
            val retryLinks = record.failedItems.mapIndexed { idx, item ->
                DiscoveredChapterLink(
                    id = item.url,
                    index = item.index.takeIf { it > 0 } ?: (idx + 1),
                    title = item.title,
                    url = item.url,
                    canonicalUrl = item.url,
                    discoveryOrder = idx + 1,
                    isLocked = false,
                    selected = true
                )
            }
            _uiState.update { it.copy(selectedDetailsMangaId = null, showBackgroundTasksModal = true) }
            backgroundTaskManager.enqueueBookCrawlTask(
                title = "${manga.title} (Recuperación)",
                author = manga.author,
                summary = manga.description,
                sourceUrl = record.sourceUrl,
                siteName = "Recuperación offline",
                ao3WorkId = null,
                targetType = CrawlTargetType.NOVEL,
                readingDirection = manga.readingDirection,
                seriesId = manga.seriesId,
                translateTargetLang = null,
                links = retryLinks,
                adGuardEnabled = settings.value.adGuardDnsEnabled,
                existingManga = null
            )
            showSnackbar("Reintentando ${retryLinks.size} capítulo(s) faltante(s) en segundo plano")
        }
    }

    fun dismissWebCaptureRetry(openManga: Boolean = false) {
        val target = _uiState.value.webCaptureRetryManga
        _uiState.update {
            it.copy(
                webCaptureRetryManga = null,
                webCaptureFailedImages = emptyList(),
                webCaptureDiagnostics = emptyList(),
                webCaptureOriginalResCount = 0,
                webCaptureSmallOnlyCount = 0,
                activeReaderManga = if (openManga && target != null) target else it.activeReaderManga,
                readerStartPage = if (openManga && target != null) 1 else it.readerStartPage,
                isReaderMinimized = if (openManga && target != null) false else it.isReaderMinimized
            )
        }
    }

    // Web Novel & Book Capture (AO3 / Wattpad / Webnovel / Web)
    fun openWebNovelDraft(draft: WebNovelDraft) {
        _uiState.update { it.copy(webNovelDraft = draft) }
    }

    fun dismissWebNovelDraft() {
        if (!_uiState.value.isCreatingWebManga) {
            _uiState.update { it.copy(webNovelDraft = null) }
        }
    }

    fun stageNovelChapterAndAddMore(
        novelTitle: String,
        novelAuthor: String,
        novelSummary: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>
    ) {
        val draft = _uiState.value.webNovelDraft ?: return
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            showSnackbar("Selecciona al menos un capítulo con texto")
            return
        }
        _uiState.update { st ->
            val baseNum = st.stagedNovelChapters.size
            val renumbered = selected.mapIndexed { idx, ch ->
                ch.copy(
                    id = "novel_st_${System.currentTimeMillis()}_${baseNum + idx}",
                    chapterNumber = baseNum + idx + 1
                )
            }
            st.copy(
                stagedNovelChapters = st.stagedNovelChapters + renumbered,
                stagedNovelTitle = novelTitle.trim().ifBlank { st.stagedNovelTitle.ifBlank { draft.title } },
                stagedNovelAuthor = novelAuthor.trim().ifBlank { st.stagedNovelAuthor.ifBlank { draft.author } },
                stagedNovelSummary = novelSummary.trim().ifBlank { st.stagedNovelSummary.ifBlank { draft.summary } },
                stagedNovelSourceUrl = st.stagedNovelSourceUrl.ifBlank { draft.pageUrl },
                stagedNovelSeriesId = seriesId,
                webNovelDraft = null,
                snackbarMessage = "${renumbered.size} capítulo(s) añadido(s). Navega al siguiente capítulo."
            )
        }
    }

    fun clearStagedNovelChapters() {
        _uiState.update {
            it.copy(
                stagedNovelChapters = emptyList(),
                stagedNovelTitle = "",
                stagedNovelAuthor = "",
                stagedNovelSummary = "",
                stagedNovelSourceUrl = "",
                stagedNovelSeriesId = null
            )
        }
    }

    fun createNovelEpubFromWeb(
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        currentChapters: List<ExtractedNovelChapter>,
        openAfter: Boolean
    ) {
        val st = _uiState.value
        if (st.isCreatingWebManga) return
        val combined = st.stagedNovelChapters + currentChapters.filter { it.selected }
        if (combined.isEmpty()) {
            showSnackbar("No hay capítulos seleccionados para guardar")
            return
        }
        val sourceUrl = st.stagedNovelSourceUrl.ifBlank { st.webNovelDraft?.pageUrl ?: "" }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            runCatching {
                repository.createNovelEpubFromWeb(
                    title = title.ifBlank { st.stagedNovelTitle.ifBlank { "Novela Web" } },
                    author = author.ifBlank { st.stagedNovelAuthor },
                    summary = summary.ifBlank { st.stagedNovelSummary },
                    sourceUrl = sourceUrl,
                    seriesId = seriesId ?: st.stagedNovelSeriesId,
                    chapters = combined,
                    coverUrl = st.webNovelDraft?.coverUrl?.takeIf { it.isNotBlank() }
                )
            }.onSuccess { created ->
                refreshStorageStats()
                offlineStatusStore.recordComplete(created.id, created.pageCount, sourceUrl)
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webNovelDraft = null,
                        stagedNovelChapters = emptyList(),
                        stagedNovelTitle = "",
                        stagedNovelAuthor = "",
                        stagedNovelSummary = "",
                        stagedNovelSourceUrl = "",
                        stagedNovelSeriesId = null,
                        snackbarMessage = "\"${created.title}\" guardado como EPUB (${created.pageCount} caps.)",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage,
                        isReaderMinimized = if (openAfter) false else it.isReaderMinimized
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "No se pudo generar el EPUB"
                    )
                }
            }
        }
    }

    fun finalizeStagedNovelEpub(openAfter: Boolean = false) {
        val st = _uiState.value
        if (st.stagedNovelChapters.isEmpty()) return
        createNovelEpubFromWeb(
            title = st.stagedNovelTitle,
            author = st.stagedNovelAuthor,
            summary = st.stagedNovelSummary,
            seriesId = st.stagedNovelSeriesId,
            currentChapters = emptyList(),
            openAfter = openAfter
        )
    }

    fun downloadAo3OfficialEpub(
        workId: String,
        fallbackTitle: String,
        seriesId: String?,
        userAgent: String,
        cookies: String,
        openAfter: Boolean
    ) {
        if (_uiState.value.isCreatingWebManga) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            runCatching {
                repository.downloadAo3OfficialEpub(workId, fallbackTitle, seriesId, userAgent, cookies)
            }.onSuccess { created ->
                refreshStorageStats()
                offlineStatusStore.recordComplete(created.id, created.pageCount, "https://archiveofourown.org/works/$workId")
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webNovelDraft = null,
                        snackbarMessage = "EPUB oficial de AO3 guardado: \"${created.title}\"",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage,
                        isReaderMinimized = if (openAfter) false else it.isReaderMinimized
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "No se pudo descargar el EPUB oficial de AO3"
                    )
                }
            }
        }
    }

    private fun canonicalBookmarkUrl(raw: String): String =
        raw.trim().lowercase().trimEnd('/')

    fun toggleWebBookmark(title: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val targetCanon = canonicalBookmarkUrl(cleanUrl)
        viewModelScope.launch {
            var removedBookmark: WebBookmark? = null
            var removedIdx = 0
            var blockedProtected = false
            repository.updateSettings { st ->
                val idx = st.webBookmarks.indexOfFirst { canonicalBookmarkUrl(it.url) == targetCanon }
                val updated = if (idx >= 0) {
                    val existing = st.webBookmarks[idx]
                    if (isProtectedDefaultBookmark(existing.id)) {
                        blockedProtected = true
                        st.webBookmarks
                    } else {
                        removedBookmark = existing
                        removedIdx = idx
                        st.webBookmarks.filterIndexed { i, _ -> i != idx }
                    }
                } else {
                    val label = title.trim().ifBlank { cleanUrl.removePrefix("https://").removePrefix("http://").substringBefore("/") }
                    listOf(WebBookmark(id = "bm_${System.currentTimeMillis()}", title = label, url = cleanUrl, folder = "General")) + st.webBookmarks
                }
                st.copy(webBookmarks = updated)
            }
            if (blockedProtected) {
                showSnackbar("Este marcador predeterminado de Kuro está protegido y no puede eliminarse.")
                return@launch
            }
            val removed = removedBookmark
            if (removed != null) {
                pendingUndoAction = {
                    viewModelScope.launch {
                        repository.updateSettings { st ->
                            if (st.webBookmarks.any { it.id == removed.id }) st
                            else {
                                val mutable = st.webBookmarks.toMutableList()
                                mutable.add(removedIdx.coerceIn(0, mutable.size), removed)
                                st.copy(webBookmarks = mutable)
                            }
                        }
                    }
                }
                showSnackbarWithUndo("Marcador \"${removed.title}\" eliminado")
            } else {
                showSnackbar("Marcador guardado")
            }
        }
    }

    fun addWebBookmarkWithFolder(title: String, url: String, folder: String = "General") {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val normalizedUrl = if (cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true)) cleanUrl else "https://$cleanUrl"
        val cleanTitle = title.trim().ifBlank { normalizedUrl.removePrefix("https://").removePrefix("http://").substringBefore("/") }
        val cleanFolder = folder.trim().ifBlank { "General" }
        val targetCanon = canonicalBookmarkUrl(normalizedUrl)
        viewModelScope.launch {
            repository.updateSettings { st ->
                val existingIdx = st.webBookmarks.indexOfFirst { canonicalBookmarkUrl(it.url) == targetCanon }
                val updated = if (existingIdx >= 0) {
                    st.webBookmarks.mapIndexed { idx, bm ->
                        if (idx == existingIdx) bm.copy(title = cleanTitle, url = normalizedUrl, folder = cleanFolder) else bm
                    }
                } else {
                    listOf(
                        WebBookmark(
                            id = "bm_${System.currentTimeMillis()}",
                            title = cleanTitle,
                            url = normalizedUrl,
                            folder = cleanFolder
                        )
                    ) + st.webBookmarks
                }
                st.copy(webBookmarks = updated)
            }
            showSnackbar("Marcador guardado en \"$cleanFolder\"")
        }
    }

    fun deleteWebBookmark(bookmarkId: String) {
        if (isProtectedDefaultBookmark(bookmarkId)) {
            showSnackbar("Los marcadores principales de Kuro están protegidos y no pueden eliminarse.")
            return
        }
        viewModelScope.launch {
            var removedBookmark: WebBookmark? = null
            var removedIdx = 0
            repository.updateSettings { st ->
                val idx = st.webBookmarks.indexOfFirst { it.id == bookmarkId }
                if (idx >= 0) {
                    removedBookmark = st.webBookmarks[idx]
                    removedIdx = idx
                    st.copy(webBookmarks = st.webBookmarks.filterIndexed { i, _ -> i != idx })
                } else {
                    st
                }
            }
            val removed = removedBookmark ?: return@launch
            pendingUndoAction = {
                viewModelScope.launch {
                    repository.updateSettings { st ->
                        if (st.webBookmarks.any { it.id == removed.id }) st
                        else {
                            val mutable = st.webBookmarks.toMutableList()
                            mutable.add(removedIdx.coerceIn(0, mutable.size), removed)
                            st.copy(webBookmarks = mutable)
                        }
                    }
                }
            }
            KuroDiagnostics.record(
                operation = "web_bookmarks",
                stage = "ELIMINAR",
                message = "Marcador eliminado: id=${removed.id}"
            )
            showSnackbarWithUndo("Marcador \"${removed.title}\" eliminado")
        }
    }

    fun undoLastAction() {
        val undo = pendingUndoAction ?: return
        pendingUndoAction = null
        undo()
        showSnackbar("Acción deshecha")
    }

    fun editWebBookmark(id: String, title: String, url: String, folder: String = "General") {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val normalizedUrl = if (cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true)) cleanUrl else "https://$cleanUrl"
        val cleanTitle = title.trim().ifBlank { normalizedUrl.removePrefix("https://").substringBefore("/") }
        val cleanFolder = folder.trim().ifBlank { "General" }
        viewModelScope.launch {
            repository.updateSettings { st ->
                st.copy(
                    webBookmarks = st.webBookmarks.map { bm ->
                        if (bm.id == id) bm.copy(title = cleanTitle, url = normalizedUrl, folder = cleanFolder) else bm
                    }
                )
            }
            showSnackbar("Marcador actualizado")
        }
    }

    fun batchAssignBookmarkFolder(ids: Set<String>, folder: String) {
        if (ids.isEmpty()) return
        val cleanFolder = folder.trim().ifBlank { "General" }
        viewModelScope.launch {
            repository.updateSettings { st ->
                st.copy(
                    webBookmarks = st.webBookmarks.map { bm ->
                        if (bm.id in ids) bm.copy(folder = cleanFolder) else bm
                    }
                )
            }
            showSnackbar("${ids.size} favorito(s) movidos a \"$cleanFolder\"")
        }
    }

    fun batchDeleteWebBookmarks(ids: Set<String>) {
        val removableIds = ids.filterNot { isProtectedDefaultBookmark(it) }.toSet()
        if (removableIds.isEmpty()) {
            showSnackbar("Los marcadores predeterminados están protegidos y no pueden eliminarse.")
            return
        }
        viewModelScope.launch {
            var skippedProtected = 0
            repository.updateSettings { st ->
                skippedProtected = ids.count { isProtectedDefaultBookmark(it) }
                st.copy(webBookmarks = st.webBookmarks.filterNot { it.id in removableIds })
            }
            showSnackbar(
                if (skippedProtected > 0) {
                    "${removableIds.size} favorito(s) eliminados ($skippedProtected protegido(s) conservado(s))"
                } else {
                    "${removableIds.size} favorito(s) eliminados"
                }
            )
        }
    }

    // Web History & Saved Pages Management
    fun recordWebHistory(title: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl == "about:blank") return
        val cleanTitle = title.trim().ifBlank {
            cleanUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
        }
        viewModelScope.launch {
            repository.updateSettings { st ->
                val deduped = st.webHistory.filterNot { it.url.equals(cleanUrl, ignoreCase = true) }
                val newItem = WebHistoryItem(
                    id = "hist_${System.currentTimeMillis()}",
                    title = cleanTitle,
                    url = cleanUrl,
                    visitedAt = System.currentTimeMillis()
                )
                st.copy(webHistory = (listOf(newItem) + deduped).take(80))
            }
        }
    }

    fun deleteWebHistoryItem(id: String) {
        viewModelScope.launch {
            repository.updateSettings { st ->
                st.copy(webHistory = st.webHistory.filterNot { it.id == id })
            }
        }
    }

    fun clearWebHistory() {
        viewModelScope.launch {
            repository.updateSettings { st -> st.copy(webHistory = emptyList()) }
            showSnackbar("Historial web borrado")
        }
    }

    fun saveOrUpdateWebPage(
        id: String?,
        title: String,
        url: String,
        category: String = "General",
        notes: String = ""
    ) {
        val rawUrl = url.trim()
        if (rawUrl.isBlank()) return
        val normalizedUrl = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) rawUrl else "https://$rawUrl"
        val cleanTitle = title.trim().ifBlank {
            normalizedUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
        }
        val cleanCat = category.trim().ifBlank { "General" }
        viewModelScope.launch {
            repository.updateSettings { st ->
                val list = st.savedWebPages.toMutableList()
                val idx = if (id != null) list.indexOfFirst { it.id == id } else -1
                if (idx >= 0) {
                    list[idx] = list[idx].copy(
                        title = cleanTitle,
                        url = normalizedUrl,
                        category = cleanCat,
                        notes = notes.trim()
                    )
                } else {
                    list.add(
                        0,
                        SavedWebPage(
                            id = "sp_${System.currentTimeMillis()}",
                            title = cleanTitle,
                            url = normalizedUrl,
                            category = cleanCat,
                            notes = notes.trim(),
                            savedAt = System.currentTimeMillis()
                        )
                    )
                }
                st.copy(savedWebPages = list)
            }
            showSnackbar(if (id != null) "Página guardada actualizada" else "Página guardada en tus accesos")
        }
    }

    fun deleteSavedWebPage(id: String) {
        viewModelScope.launch {
            repository.updateSettings { st ->
                st.copy(savedWebPages = st.savedWebPages.filterNot { it.id == id })
            }
        }
    }

    fun moveSavedWebPage(id: String, delta: Int) {
        viewModelScope.launch {
            repository.updateSettings { st ->
                val list = st.savedWebPages.toMutableList()
                val idx = list.indexOfFirst { it.id == id }
                val target = idx + delta
                if (idx >= 0 && target in list.indices) {
                    val item = list.removeAt(idx)
                    list.add(target, item)
                }
                st.copy(savedWebPages = list)
            }
        }
    }

    // Long-Form Web Text Editor (Pre-Save & Post-Save)
    fun openWebTextEditorFromNovelDraft(
        draft: WebNovelDraft,
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>
    ) {
        val st = _uiState.value
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        val combined = st.stagedNovelChapters + selected
        val finalChapters = if (combined.isNotEmpty()) {
            WebTextStorage.fromExtractedChapters(combined)
        } else {
            listOf(
                EditableTextChapter(
                    id = "ed_ch_${System.currentTimeMillis()}",
                    chapterNumber = 1,
                    title = "Capítulo 1",
                    bodyText = ""
                )
            )
        }
        val payload = EditableWebBookPayload(
            mangaId = null,
            title = title.ifBlank { draft.title.ifBlank { "Texto Web" } },
            author = author.ifBlank { draft.author },
            summary = summary.ifBlank { draft.summary },
            sourceUrl = st.stagedNovelSourceUrl.ifBlank { draft.pageUrl },
            seriesId = seriesId ?: st.stagedNovelSeriesId,
            chapters = finalChapters
        )
        _uiState.update {
            it.copy(
                webNovelDraft = null,
                webTextEditorPayload = payload
            )
        }
    }

    fun openWebTextEditorForManga(manga: MangaItem) {
        viewModelScope.launch {
            val payload = repository.loadEditableBookPayload(manga)
            if (payload == null) {
                showSnackbar("No se pudo extraer texto editable de este archivo.")
            } else {
                _uiState.update {
                    it.copy(
                        selectedDetailsMangaId = null,
                        webTextEditorPayload = payload
                    )
                }
            }
        }
    }

    fun dismissWebTextEditor() {
        if (!_uiState.value.isCreatingWebManga && !_uiState.value.isTranslatingWeb) {
            _uiState.update { it.copy(webTextEditorPayload = null) }
        }
    }

    fun translateWebTextEditorChapters(
        currentPayload: EditableWebBookPayload,
        sourceLang: String,
        targetLang: String
    ) {
        if (_uiState.value.isTranslatingWeb) return
        translationJob?.cancel()
        translationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTranslatingWeb = true,
                    translationProgress = null,
                    webTextEditorPayload = currentPayload
                )
            }
            runCatching {
                val translatedTitle = runCatching {
                    WebTranslatorService.translateText(currentPayload.title, sourceLang, targetLang)
                }.getOrDefault(currentPayload.title)
                val translatedChapters = WebTranslatorService.translateEditableChapters(
                    chapters = currentPayload.chapters,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    translateTitles = true,
                    onProgress = { prog ->
                        _uiState.update { st -> st.copy(translationProgress = prog) }
                    }
                )
                currentPayload.copy(
                    title = translatedTitle,
                    chapters = translatedChapters
                )
            }.onSuccess { updatedPayload ->
                _uiState.update {
                    it.copy(
                        isTranslatingWeb = false,
                        translationProgress = null,
                        webTextEditorPayload = updatedPayload,
                        snackbarMessage = "Traducción completada (${updatedPayload.chapters.size} cap.). Revisa o edita antes de guardar."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTranslatingWeb = false,
                        translationProgress = null,
                        snackbarMessage = err.message ?: "No se pudo completar la traducción"
                    )
                }
            }
        }
    }

    fun translateAndOpenTextEditor(
        draft: WebNovelDraft,
        sourceLang: String,
        targetLang: String
    ) {
        val editable = EditableWebBookPayload(
            mangaId = null,
            title = draft.title,
            author = draft.author,
            summary = draft.summary,
            sourceUrl = draft.pageUrl,
            seriesId = null,
            chapters = WebTextStorage.fromExtractedChapters(draft.chapters)
        )
        _uiState.update {
            it.copy(
                webNovelDraft = null,
                webTextEditorPayload = editable
            )
        }
        translateWebTextEditorChapters(editable, sourceLang, targetLang)
    }

    fun translateNovelDraft(
        draft: WebNovelDraft,
        sourceLang: String,
        targetLang: String
    ) {
        if (_uiState.value.isTranslatingWeb) return
        translationJob?.cancel()
        translationJob = viewModelScope.launch {
            _uiState.update { it.copy(isTranslatingWeb = true, translationProgress = null) }
            runCatching {
                val newChapters = WebTranslatorService.translateNovelChapters(
                    chapters = draft.chapters,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    onProgress = { prog -> _uiState.update { s -> s.copy(translationProgress = prog) } }
                )
                draft.copy(chapters = newChapters)
            }.onSuccess { updatedDraft ->
                _uiState.update {
                    it.copy(
                        isTranslatingWeb = false,
                        translationProgress = null,
                        webNovelDraft = updatedDraft,
                        snackbarMessage = "Capítulos traducidos correctamente"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTranslatingWeb = false,
                        translationProgress = null,
                        snackbarMessage = err.message ?: "Error al traducir capítulos"
                    )
                }
            }
        }
    }

    fun cancelWebTranslation() {
        translationJob?.cancel()
        translationJob = null
        _uiState.update {
            it.copy(
                isTranslatingWeb = false,
                translationProgress = null,
                snackbarMessage = "Traducción cancelada"
            )
        }
    }

    fun saveEditedWebTextBook(
        payload: EditableWebBookPayload,
        openAfter: Boolean
    ) {
        if (_uiState.value.isCreatingWebManga) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            runCatching {
                val existing = payload.mangaId?.let { id -> mangas.value.firstOrNull { it.id == id } }
                repository.saveEditedWebTextBook(
                    existingManga = existing,
                    title = payload.title,
                    author = payload.author,
                    summary = payload.summary,
                    sourceUrl = payload.sourceUrl,
                    seriesId = payload.seriesId,
                    editableChapters = payload.chapters
                )
            }.onSuccess { saved ->
                refreshStorageStats()
                offlineStatusStore.recordComplete(saved.id, saved.pageCount, payload.sourceUrl)
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webTextEditorPayload = null,
                        stagedNovelChapters = emptyList(),
                        stagedNovelTitle = "",
                        stagedNovelAuthor = "",
                        stagedNovelSummary = "",
                        stagedNovelSourceUrl = "",
                        stagedNovelSeriesId = null,
                        snackbarMessage = "\"${saved.title}\" guardado como EPUB (${saved.pageCount} cap.)",
                        activeReaderManga = if (openAfter) saved else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage,
                        isReaderMinimized = if (openAfter) false else it.isReaderMinimized
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "No se pudo guardar el texto editado"
                    )
                }
            }
        }
    }

    fun openAutoChapterCrawler(draft: WebSeriesCrawlDraft) {
        _uiState.update {
            it.copy(
                autoCrawlDraft = draft,
                crawlBatchQueue = emptyList(),
                crawlExtractionReport = null
            )
        }
    }

    fun dismissAutoChapterCrawler() {
        if (!_uiState.value.isAutoCrawling && !_uiState.value.isLoadingNextCrawlPage) {
            _uiState.update {
                it.copy(
                    autoCrawlDraft = null,
                    autoCrawlProgressText = null,
                    crawlBatchQueue = emptyList()
                )
            }
        }
    }

    fun addSelectionToCrawlBatch(selectedLinks: List<DiscoveredChapterLink>) {
        val clean = selectedLinks.filter { !it.isLocked }
        if (clean.isEmpty()) {
            showSnackbar("Selecciona al menos un capítulo válido para añadir al lote")
            return
        }
        _uiState.update { st ->
            val merged = (st.crawlBatchQueue + clean)
                .distinctBy { it.canonicalUrl.ifBlank { it.url } }
                .mapIndexed { idx, link ->
                    link.copy(
                        id = link.canonicalUrl.ifBlank { link.url },
                        canonicalUrl = link.canonicalUrl.ifBlank { link.url },
                        index = idx + 1,
                        selected = true,
                        status = DiscoveredChapterStatus.IN_BATCH
                    )
                }
            val addedCount = merged.size - st.crawlBatchQueue.size
            st.copy(
                crawlBatchQueue = merged,
                snackbarMessage = if (addedCount > 0) {
                    "$addedCount capítulo(s) guardados en el lote (Total: ${merged.size})"
                } else {
                    "Los capítulos seleccionados ya estaban en el lote (Total: ${merged.size})"
                }
            )
        }
    }

    fun removeFromCrawlBatch(canonicalUrl: String) {
        _uiState.update { st ->
            val updated = st.crawlBatchQueue
                .filterNot { it.canonicalUrl == canonicalUrl || it.url == canonicalUrl }
                .mapIndexed { idx, link -> link.copy(index = idx + 1) }
            st.copy(crawlBatchQueue = updated)
        }
    }

    fun clearCrawlBatch() {
        _uiState.update { it.copy(crawlBatchQueue = emptyList()) }
    }

    fun loadNextCrawlTocPage(nextUrl: String) {
        val currentDraft = _uiState.value.autoCrawlDraft ?: return
        if (_uiState.value.isLoadingNextCrawlPage || _uiState.value.isAutoCrawling) return
        val ctx = getApplication<Application>()
        val adGuard = settings.value.adGuardDnsEnabled
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingNextCrawlPage = true) }
            runCatching {
                WebSeriesCrawler.discoverChaptersFromUrlOffscreen(ctx, nextUrl, adGuard)
            }.onSuccess { nextDraft ->
                if (nextDraft == null || nextDraft.chapters.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isLoadingNextCrawlPage = false,
                            snackbarMessage = "No se encontraron más capítulos en la siguiente página del índice."
                        )
                    }
                } else {
                    _uiState.update { st ->
                        val existingKeys = st.crawlBatchQueue.map { it.canonicalUrl.ifBlank { it.url } }.toSet()
                        val preservedChapters = nextDraft.chapters.map { ch ->
                            val key = ch.canonicalUrl.ifBlank { ch.url }
                            if (key in existingKeys) {
                                ch.copy(selected = false, status = DiscoveredChapterStatus.IN_BATCH)
                            } else ch
                        }
                        st.copy(
                            isLoadingNextCrawlPage = false,
                            autoCrawlDraft = nextDraft.copy(
                                seriesTitle = currentDraft.seriesTitle.ifBlank { nextDraft.seriesTitle },
                                author = currentDraft.author.ifBlank { nextDraft.author },
                                summary = currentDraft.summary.ifBlank { nextDraft.summary },
                                ao3WorkId = currentDraft.ao3WorkId ?: nextDraft.ao3WorkId,
                                suggestedType = currentDraft.suggestedType,
                                chapters = preservedChapters
                            ),
                            snackbarMessage = "Cargada página siguiente (${preservedChapters.size} capítulos)"
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingNextCrawlPage = false,
                        snackbarMessage = err.message ?: "No se pudo cargar la página siguiente del índice"
                    )
                }
            }
        }
    }

    fun cancelAutoChapterCrawl() {
        autoCrawlJob?.cancel()
        autoCrawlJob = null
        _uiState.update {
            it.copy(
                isAutoCrawling = false,
                autoCrawlProgressText = null,
                snackbarMessage = "Detección/descarga automática cancelada"
            )
        }
    }

    fun openBackgroundTasksModal() = _uiState.update { it.copy(showBackgroundTasksModal = true) }
    fun dismissBackgroundTasksModal() = _uiState.update { it.copy(showBackgroundTasksModal = false) }
    fun pauseBackgroundTask(taskId: String) = backgroundTaskManager.pauseTask(taskId)
    fun pauseAllBackgroundTasks() {
        val pausedCount = backgroundTaskManager.pauseAllTasks()
        if (pausedCount > 0) {
            showSnackbar("$pausedCount tarea(s) pausadas con punto de guardado.")
        }
    }
    fun switchBackgroundTaskSource(taskId: String, sourceId: String) =
        backgroundTaskManager.switchTaskSource(taskId, sourceId)

    fun resumeBackgroundTask(taskId: String) {
        backgroundTaskManager.resumeOrRetryTask(taskId, settings.value.adGuardDnsEnabled) { id ->
            mangas.value.firstOrNull { it.id == id }
        }
    }
    fun resumeAllBackgroundTasks() {
        val resumedCount = backgroundTaskManager.resumeAllTasks(settings.value.adGuardDnsEnabled) { id ->
            mangas.value.firstOrNull { it.id == id }
        }
        if (resumedCount > 0) {
            showSnackbar("Reanudando $resumedCount tarea(s) en segundo plano.")
        }
    }
    fun enqueueDocumentTranslationTask(
        sourceManga: MangaItem,
        inputFileCopy: java.io.File,
        outputDisplayName: String,
        author: String,
        description: String,
        sourceLang: String,
        targetLang: String,
        seriesId: String?,
        keepOriginal: Boolean,
        provider: DocumentTranslationProvider = DocumentTranslationProvider.GOOGLE_DOCS,
        exportTreeUri: String? = null,
        autoImportToLibrary: Boolean = true,
        closeTranslatorModal: Boolean = false
    ): com.example.data.web.BackgroundBookTask {
        val task = backgroundTaskManager.enqueueDocumentTranslationTask(
            sourceManga = sourceManga,
            inputFileCopy = inputFileCopy,
            outputDisplayName = outputDisplayName,
            author = author,
            description = description,
            sourceLang = sourceLang,
            targetLang = targetLang,
            seriesId = seriesId,
            keepOriginal = keepOriginal,
            adGuardEnabled = settings.value.adGuardDnsEnabled,
            provider = provider,
            exportTreeUri = exportTreeUri,
            autoImportToLibrary = autoImportToLibrary
        )
        _uiState.update {
            it.copy(
                translateTargetMangaId = if (closeTranslatorModal) null else it.translateTargetMangaId,
                snackbarMessage = "Traducción iniciada (${provider.labelEs}): \"${task.title}\""
            )
        }
        return task
    }

    suspend fun importTranslatedDocumentToLibrary(
        sourceManga: MangaItem?,
        translatedFile: java.io.File,
        isPdf: Boolean,
        outputTitle: String,
        seriesId: String?,
        keepOriginal: Boolean,
        coverBytes: ByteArray?,
        engineLabel: String,
        targetLang: String,
        exportTreeUri: String?,
        autoImportToLibrary: Boolean
    ): String? = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        if (!exportTreeUri.isNullOrBlank()) {
            runCatching {
                val treeUri = Uri.parse(exportTreeUri)
                val dirDoc = androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, treeUri)
                val mime = if (isPdf) "application/pdf" else "application/epub+zip"
                dirDoc?.createFile(mime, translatedFile.name)?.let { destDoc ->
                    ctx.contentResolver.openOutputStream(destDoc.uri)?.use { out ->
                        translatedFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                }
            }
        }
        if (!autoImportToLibrary) {
            withContext(Dispatchers.Main) {
                showSnackbar("Archivo traducido guardado en kuro_translations/: ${translatedFile.name}")
            }
            return@withContext null
        }

        val resolvedSourceAuthor = sourceManga?.author?.takeIf { it.isNotBlank() }.orEmpty()
        val resolvedSourceDesc = sourceManga?.description?.takeIf { it.isNotBlank() } ?: "Documento traducido"
        val normalizedTargetLang = com.example.data.parser.BookLanguageDetector.normalizeLanguageTag(targetLang)
        val createdItem = if (isPdf) {
            val imported = repository.importFromFile(
                file = translatedFile,
                displayFilename = translatedFile.name.takeIf { it.endsWith(".pdf", true) } ?: "pdf_traducido.pdf",
                strategy = StorageType.INTERNAL,
                targetSeriesId = seriesId
            )
            val safeBase = outputTitle.trim().replace(Regex("""[^a-zA-Z0-9._-]"""), "_").take(48).ifBlank { "pdf_traducido" }
            val updated = imported.copy(
                title = outputTitle.trim().ifBlank { imported.title },
                originalFilename = "${safeBase}.pdf",
                author = resolvedSourceAuthor.ifBlank { imported.author },
                description = "$resolvedSourceDesc · Traducido (${targetLang.uppercase()}) vía $engineLabel.",
                seriesId = seriesId,
                coverPath = imported.coverPath.ifBlank { sourceManga?.coverPath.orEmpty() },
                tags = (imported.tags + listOf("PDF", "Traducido", engineLabel)).distinct(),
                language = normalizedTargetLang.ifBlank { imported.language }
            )
            repository.saveManga(updated)
            if (seriesId != null) repository.addTomeToSeries(seriesId, updated.id)
            offlineStatusStore.recordComplete(updated.id, updated.pageCount.coerceAtLeast(1), "")
            updated
        } else {
            val imported = repository.importValidatedEpubFromWeb(
                sourceEpubFile = translatedFile,
                title = outputTitle,
                author = resolvedSourceAuthor,
                summary = "$resolvedSourceDesc · Traducido (${targetLang.uppercase()}) vía $engineLabel.",
                sourceUrl = "",
                seriesId = seriesId,
                coverBytesOverride = coverBytes
            )
            val updated = imported.copy(
                tags = (imported.tags + listOf("Traducido", engineLabel)).distinct(),
                language = normalizedTargetLang.ifBlank { imported.language }
            )
            repository.saveManga(updated)
            offlineStatusStore.recordComplete(updated.id, updated.pageCount.coerceAtLeast(1), "")
            updated
        }

        if (sourceManga != null && !keepOriginal && createdItem.id != sourceManga.id) {
            runCatching { repository.deleteManga(sourceManga.id, internalOnly = false) }
        }
        refreshStorageStats()
        withContext(Dispatchers.Main) {
            showSnackbar("¡Traducido y guardado en Kuro!: \"${createdItem.title}\"")
        }
        createdItem.id
    }
    fun openChapterMonitor(taskId: String) = _uiState.update { it.copy(activeChapterMonitorTaskId = taskId) }
    fun dismissChapterMonitor() = _uiState.update { it.copy(activeChapterMonitorTaskId = null) }
    fun pauseChapterDownload(taskId: String, chapterIndex: Int) = backgroundTaskManager.pauseChapter(taskId, chapterIndex)
    fun cancelChapterDownload(taskId: String, chapterIndex: Int) = backgroundTaskManager.cancelChapter(taskId, chapterIndex)
    fun resumeChapterDownload(taskId: String, chapterIndex: Int) {
        backgroundTaskManager.resumeChapter(taskId, chapterIndex, settings.value.adGuardDnsEnabled) { id ->
            mangas.value.firstOrNull { it.id == id }
        }
    }
    fun retryChapterDownload(taskId: String, chapterIndex: Int) {
        backgroundTaskManager.retryChapter(taskId, chapterIndex, settings.value.adGuardDnsEnabled) { id ->
            mangas.value.firstOrNull { it.id == id }
        }
    }
    fun retryDocumentTranslationDelivery(taskId: String) {
        backgroundTaskManager.retryDocumentTranslationDelivery(taskId, settings.value.adGuardDnsEnabled) { id ->
            mangas.value.firstOrNull { it.id == id }
        }
    }
    fun cancelBackgroundTask(taskId: String) = backgroundTaskManager.cancelTask(taskId)
    fun removeBackgroundTask(taskId: String) = backgroundTaskManager.removeTask(taskId)
    fun clearFinishedBackgroundTasks() = backgroundTaskManager.clearFinishedTasks()
    fun openBookFromBackgroundTask(mangaId: String, startPage: Int = 1) {
        val target = mangas.value.firstOrNull { it.id == mangaId }
        if (target != null) {
            _uiState.update {
                it.copy(
                    showBackgroundTasksModal = false,
                    activeChapterMonitorTaskId = null
                )
            }
            openMangaReader(target, startPage.coerceAtLeast(1))
        } else {
            showSnackbar("El libro todavía no está disponible en la biblioteca.")
        }
    }

    fun dismissCrawlReport(openCreatedManga: Boolean = false) {
        val report = _uiState.value.crawlExtractionReport
        val targetManga = if (openCreatedManga && report?.createdMangaId != null) {
            mangas.value.firstOrNull { it.id == report.createdMangaId }
        } else null
        _uiState.update {
            it.copy(
                crawlExtractionReport = null,
                activeReaderManga = targetManga ?: it.activeReaderManga,
                readerStartPage = if (targetManga != null) 1 else it.readerStartPage,
                isReaderMinimized = if (targetManga != null) false else it.isReaderMinimized
            )
        }
    }

    fun retryFailedCrawlChapters(report: CrawlExtractionReport) {
        if (report.failedChapters.isEmpty() || _uiState.value.isAutoCrawling) return
        val retryLinks = report.failedChapters.mapIndexed { idx, fc ->
            fc.link.copy(index = idx + 1, selected = true, isLocked = false)
        }
        _uiState.update { it.copy(crawlExtractionReport = null, crawlBatchQueue = emptyList()) }
        startAutoChapterCrawl(
            draft = report.draft,
            title = report.title,
            author = report.author,
            selectedLinks = retryLinks,
            targetType = report.targetType,
            readingDirection = report.readingDirection,
            seriesId = report.seriesId,
            translateTargetLang = report.translateTargetLang,
            openEditorBeforeSave = false,
            openReaderAfter = true,
            appendToExistingMangaId = report.createdMangaId
        )
    }

    fun startAutoChapterCrawl(
        draft: WebSeriesCrawlDraft,
        title: String,
        author: String,
        selectedLinks: List<DiscoveredChapterLink>,
        targetType: CrawlTargetType,
        readingDirection: ReadingDirection,
        seriesId: String?,
        translateTargetLang: String?,
        openEditorBeforeSave: Boolean,
        openReaderAfter: Boolean,
        appendToExistingMangaId: String? = null,
        useLiveBrowserPilot: Boolean = false
    ) {
        val combinedQueue = (_uiState.value.crawlBatchQueue + selectedLinks)
            .distinctBy { it.canonicalUrl.ifBlank { it.url } }
            .mapIndexed { idx, link -> link.copy(index = idx + 1) }
        if (combinedQueue.isEmpty()) return

        if (targetType == CrawlTargetType.MANGA && useLiveBrowserPilot && appendToExistingMangaId == null) {
            autoCrawlJob?.cancel()
            val workTitle = title.ifBlank { draft.seriesTitle }.ifBlank { "Manga Web" }
            val workAuthor = author.ifBlank { draft.author }.ifBlank { draft.siteName }
            val firstUrl = combinedQueue.first().url
            val pilotTaskId = "pilot_${System.currentTimeMillis()}"
            _mangaAutoPilotState.value = MangaAutoPilotState(
                isActive = true,
                isVisualExpanded = true,
                taskId = pilotTaskId,
                seriesTitle = workTitle,
                targetType = CrawlTargetType.MANGA,
                author = workAuthor,
                sourceUrl = draft.sourceUrl,
                coverUrl = draft.coverUrl,
                seriesId = seriesId,
                readingDirection = readingDirection,
                queue = combinedQueue,
                currentIndex = 0,
                completedChaptersCount = 0,
                extractedPagesTotal = 0,
                statusText = "Preparando Cap. 1/${combinedQueue.size}…",
                isPaused = false,
                step = MangaAutoPilotStep.PREPARANDO_CAPITULOS
            )
            _uiState.update { st ->
                val label = firstUrl.removePrefix("https://").removePrefix("http://").substringBefore("/").ifBlank { "Web" }
                val updatedTabs = st.webTabs.map { tab ->
                    if (tab.id == st.activeWebTabId) tab.copy(url = firstUrl, scrollY = 0, title = label) else tab
                }
                st.copy(
                    currentTab = NavTab.WEB,
                    webTabs = updatedTabs,
                    webCurrentUrl = firstUrl,
                    pendingWebRestoreScrollY = 0,
                    autoCrawlDraft = null,
                    crawlBatchQueue = emptyList(),
                    isAutoCrawling = false,
                    autoCrawlProgressText = null,
                    stagedWebChapters = emptyList(),
                    stagedMangaTitle = workTitle,
                    stagedMangaAuthor = workAuthor,
                    stagedMangaDirection = readingDirection,
                    stagedMangaSeriesId = seriesId,
                    showStagedMangaReviewDialog = false,
                    snackbarMessage = "Descarga automática en Web (${combinedQueue.size} cap.)"
                )
            }
            viewModelScope.launch(Dispatchers.IO) { manualMangaStagingStore.clear() }
            return
        }

        if (targetType == CrawlTargetType.MANGA && !useLiveBrowserPilot && appendToExistingMangaId == null) {
            autoCrawlJob?.cancel()
            val workTitle = title.ifBlank { draft.seriesTitle }.ifBlank { "Manga Web" }
            val workAuthor = author.ifBlank { draft.author }.ifBlank { draft.siteName }
            backgroundTaskManager.enqueueBookCrawlTask(
                title = workTitle,
                author = workAuthor,
                summary = draft.summary,
                sourceUrl = draft.sourceUrl,
                siteName = draft.siteName,
                ao3WorkId = draft.ao3WorkId,
                targetType = CrawlTargetType.MANGA,
                readingDirection = readingDirection,
                seriesId = seriesId,
                translateTargetLang = null,
                adGuardEnabled = settings.value.adGuardDnsEnabled,
                links = combinedQueue,
                coverUrl = draft.coverUrl,
                useLiveBrowserPilot = false
            )
            _uiState.update {
                it.copy(
                    autoCrawlDraft = null,
                    crawlBatchQueue = emptyList(),
                    isAutoCrawling = false,
                    autoCrawlProgressText = null,
                    stagedWebChapters = emptyList(),
                    showStagedMangaReviewDialog = false,
                    showBackgroundTasksModal = true,
                    snackbarMessage = "Descarga rápida de manga iniciada (${combinedQueue.size} cap.)"
                )
            }
            viewModelScope.launch(Dispatchers.IO) { manualMangaStagingStore.clear() }
            return
        }

        if (targetType == CrawlTargetType.NOVEL && useLiveBrowserPilot && appendToExistingMangaId == null) {
            autoCrawlJob?.cancel()
            val workTitle = title.ifBlank { draft.seriesTitle }.ifBlank { "Novela Web" }
            val workAuthor = author.ifBlank { draft.author }.ifBlank { draft.siteName }
            val firstUrl = combinedQueue.first().url
            val pilotTaskId = "pilot_novel_${System.currentTimeMillis()}"
            _mangaAutoPilotState.value = MangaAutoPilotState(
                isActive = true,
                isVisualExpanded = true,
                taskId = pilotTaskId,
                seriesTitle = workTitle,
                targetType = CrawlTargetType.NOVEL,
                author = workAuthor,
                summary = draft.summary,
                sourceUrl = draft.sourceUrl,
                coverUrl = draft.coverUrl,
                seriesId = seriesId,
                translateTargetLang = translateTargetLang,
                openEditorBeforeSave = openEditorBeforeSave,
                openReaderAfter = openReaderAfter,
                queue = combinedQueue,
                currentIndex = 0,
                completedChaptersCount = 0,
                extractedPagesTotal = 0,
                statusText = "Entrando al Cap. 1/${combinedQueue.size} (Novela)…",
                isPaused = false
            )
            _uiState.update { st ->
                val label = firstUrl.removePrefix("https://").removePrefix("http://").substringBefore("/").ifBlank { "Web" }
                val updatedTabs = st.webTabs.map { tab ->
                    if (tab.id == st.activeWebTabId) tab.copy(url = firstUrl, scrollY = 0, title = label) else tab
                }
                st.copy(
                    currentTab = NavTab.WEB,
                    webTabs = updatedTabs,
                    webCurrentUrl = firstUrl,
                    pendingWebRestoreScrollY = 0,
                    autoCrawlDraft = null,
                    crawlBatchQueue = emptyList(),
                    isAutoCrawling = false,
                    autoCrawlProgressText = null,
                    stagedNovelChapters = emptyList(),
                    stagedNovelTitle = workTitle,
                    stagedNovelAuthor = workAuthor,
                    stagedNovelSummary = draft.summary,
                    stagedNovelSourceUrl = draft.sourceUrl,
                    stagedNovelSeriesId = seriesId,
                    snackbarMessage = "Piloto automático de novela en Web (${combinedQueue.size} cap.)"
                )
            }
            return
        }

        // Route automated novel downloads to non-blocking BackgroundTaskManager unless opening text editor
        if (targetType == CrawlTargetType.NOVEL && !openEditorBeforeSave && appendToExistingMangaId == null) {
            val workTitle = title.ifBlank { draft.seriesTitle }
            val workAuthor = author.ifBlank { draft.author }
            backgroundTaskManager.enqueueBookCrawlTask(
                title = workTitle,
                author = workAuthor,
                summary = draft.summary,
                sourceUrl = draft.sourceUrl,
                siteName = draft.siteName,
                ao3WorkId = draft.ao3WorkId,
                targetType = targetType,
                readingDirection = readingDirection,
                seriesId = seriesId,
                translateTargetLang = translateTargetLang,
                links = combinedQueue,
                adGuardEnabled = settings.value.adGuardDnsEnabled,
                coverUrl = draft.coverUrl,
                useLiveBrowserPilot = false
            )
            _uiState.update {
                it.copy(
                    autoCrawlDraft = null,
                    crawlBatchQueue = emptyList(),
                    isAutoCrawling = false,
                    autoCrawlProgressText = null,
                    snackbarMessage = "Descarga automática iniciada (${combinedQueue.size} cap.)"
                )
            }
            return
        }

        if (_uiState.value.isAutoCrawling) return

        val ctx = getApplication<Application>()
        val adGuard = settings.value.adGuardDnsEnabled
        val workTitle = title.ifBlank { draft.seriesTitle }
        val workAuthor = author.ifBlank { draft.author }

        autoCrawlJob?.cancel()
        autoCrawlJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAutoCrawling = true,
                    autoCrawlProgressText = "Preparando ${combinedQueue.size} capítulos..."
                )
            }
            runCatching {
                val lockedSkipped = mutableListOf<CrawlFailedChapter>()
                val failedChapters = mutableListOf<CrawlFailedChapter>()

                if (targetType == CrawlTargetType.NOVEL) {
                    val resourceProfile = AdaptiveResourceManager.recommendProfile(ctx)
                    val sem = Semaphore(resourceProfile.novelExtractConcurrency)
                    val doneCounter = AtomicInteger(0)
                    val outcomes = coroutineScope {
                        combinedQueue.mapIndexed { idx, link ->
                            async {
                                if (link.isLocked) {
                                    Triple(idx, link, WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:" + link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }))
                                } else {
                                    sem.withPermit {
                                        val res = WebSeriesCrawler.extractSingleNovelChapterFast(ctx, link, adGuard)
                                        val done = doneCounter.incrementAndGet()
                                        _uiState.update {
                                            it.copy(autoCrawlProgressText = "Extracción rápida (${resourceProfile.novelExtractConcurrency}x) $done/${combinedQueue.size}: ${link.title}")
                                        }
                                        Triple(idx, link, res)
                                    }
                                }
                            }
                        }.awaitAll()
                    }.sortedBy { it.first }

                    val extracted = mutableListOf<ExtractedNovelChapter>()
                    outcomes.forEach { (_, link, res) ->
                        if (link.isLocked || res.skippedReason?.startsWith("LOCKED:") == true) {
                            lockedSkipped.add(
                                CrawlFailedChapter(link, res.skippedReason?.removePrefix("LOCKED:") ?: link.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
                            )
                        } else if (res.chapter != null) {
                            extracted.add(res.chapter.copy(chapterNumber = extracted.size + 1))
                        } else {
                            failedChapters.add(
                                CrawlFailedChapter(link, res.skippedReason ?: "Error al extraer HTML")
                            )
                        }
                    }

                    if (extracted.isEmpty()) {
                        val failReport = CrawlExtractionReport(
                            draft = draft,
                            targetType = targetType,
                            title = workTitle,
                            author = workAuthor,
                            readingDirection = readingDirection,
                            seriesId = seriesId,
                            translateTargetLang = translateTargetLang,
                            totalDetected = draft.chapters.size,
                            totalSelected = combinedQueue.size,
                            succeededCount = 0,
                            lockedSkipped = lockedSkipped,
                            failedChapters = failedChapters,
                            createdMangaId = appendToExistingMangaId,
                            isPartialSuccess = false
                        )
                        _uiState.update {
                            it.copy(
                                isAutoCrawling = false,
                                autoCrawlProgressText = null,
                                autoCrawlDraft = null,
                                crawlBatchQueue = emptyList(),
                                crawlExtractionReport = failReport,
                                snackbarMessage = "0/${combinedQueue.size} capítulos extraídos."
                            )
                        }
                        return@launch
                    }

                    val finalChapters = if (!translateTargetLang.isNullOrBlank()) {
                        WebTranslatorService.translateChaptersAsGroupedDocument(
                            chapters = extracted,
                            sourceLang = "auto",
                            targetLang = translateTargetLang,
                            batchCharLimit = resourceProfile.translationBatchChars,
                            maxConcurrency = resourceProfile.translationConcurrency,
                            onProgress = { p ->
                                _uiState.update {
                                    it.copy(autoCrawlProgressText = "Traducción agrupada ${p.currentChapter}/${p.totalChapters}: ${p.chapterTitle}")
                                }
                            }
                        )
                    } else {
                        extracted
                    }

                    if (openEditorBeforeSave) {
                        val payload = EditableWebBookPayload(
                            mangaId = null,
                            title = workTitle,
                            author = workAuthor,
                            summary = draft.summary,
                            sourceUrl = draft.sourceUrl,
                            seriesId = seriesId,
                            chapters = WebTextStorage.fromExtractedChapters(finalChapters)
                        )
                        val hasIssues = failedChapters.isNotEmpty() || lockedSkipped.isNotEmpty()
                        _uiState.update {
                            it.copy(
                                isAutoCrawling = false,
                                autoCrawlProgressText = null,
                                autoCrawlDraft = null,
                                crawlBatchQueue = emptyList(),
                                webTextEditorPayload = payload,
                                crawlExtractionReport = if (hasIssues) {
                                    CrawlExtractionReport(
                                        draft = draft,
                                        targetType = targetType,
                                        title = workTitle,
                                        author = workAuthor,
                                        readingDirection = readingDirection,
                                        seriesId = seriesId,
                                        translateTargetLang = translateTargetLang,
                                        totalDetected = draft.chapters.size,
                                        totalSelected = combinedQueue.size,
                                        succeededCount = finalChapters.size,
                                        lockedSkipped = lockedSkipped,
                                        failedChapters = failedChapters,
                                        createdMangaId = null,
                                        isPartialSuccess = true
                                    )
                                } else null,
                                snackbarMessage = "${finalChapters.size}/${combinedQueue.size} cap. listos en el editor"
                            )
                        }
                        return@launch
                    }

                    _uiState.update { it.copy(autoCrawlProgressText = "Construyendo EPUB...") }
                    val existingPartial = appendToExistingMangaId?.let { eid ->
                        mangas.value.firstOrNull { it.id == eid }
                    }
                    val existingEditable = existingPartial?.let { repository.loadEditableBookPayload(it) }
                    val created = if (existingPartial != null && existingEditable != null) {
                        val appendedEditable = existingEditable.chapters + WebTextStorage.fromExtractedChapters(finalChapters)
                        val renumbered = appendedEditable.mapIndexed { idx, ch -> ch.copy(chapterNumber = idx + 1) }
                        repository.saveEditedWebTextBook(
                            existingManga = existingPartial,
                            title = existingPartial.title,
                            author = existingPartial.author,
                            summary = existingEditable.summary,
                            sourceUrl = existingEditable.sourceUrl,
                            seriesId = existingPartial.seriesId,
                            editableChapters = renumbered
                        )
                    } else {
                        repository.createNovelEpubFromWeb(
                            title = workTitle,
                            author = workAuthor,
                            summary = draft.summary,
                            sourceUrl = draft.sourceUrl,
                            seriesId = seriesId,
                            chapters = finalChapters,
                            coverUrl = draft.coverUrl.takeIf { it.isNotBlank() }
                        )
                    }
                    refreshStorageStats()
                    val hasIssues = failedChapters.isNotEmpty() || lockedSkipped.isNotEmpty()
                    if (hasIssues) {
                        offlineStatusStore.recordPartial(
                            mangaId = created.id,
                            savedUnits = finalChapters.size,
                            expectedUnits = combinedQueue.size,
                            failedItems = failedChapters.mapIndexed { idx, fc ->
                                FailedOfflineItem(
                                    index = fc.link.index.takeIf { it > 0 } ?: (idx + 1),
                                    title = fc.link.title,
                                    url = fc.link.url,
                                    reason = fc.reason,
                                    isChapter = true
                                )
                            },
                            sourceUrl = draft.sourceUrl
                        )
                    } else {
                        offlineStatusStore.recordComplete(created.id, created.pageCount, draft.sourceUrl)
                    }
                    val report = if (hasIssues) {
                        CrawlExtractionReport(
                            draft = draft,
                            targetType = targetType,
                            title = created.title,
                            author = created.author,
                            readingDirection = readingDirection,
                            seriesId = seriesId,
                            translateTargetLang = translateTargetLang,
                            totalDetected = draft.chapters.size,
                            totalSelected = combinedQueue.size,
                            succeededCount = finalChapters.size,
                            lockedSkipped = lockedSkipped,
                            failedChapters = failedChapters,
                            createdMangaId = created.id,
                            isPartialSuccess = true
                        )
                    } else null
                    _uiState.update {
                        it.copy(
                            isAutoCrawling = false,
                            autoCrawlProgressText = null,
                            autoCrawlDraft = null,
                            crawlBatchQueue = emptyList(),
                            crawlExtractionReport = report,
                            snackbarMessage = if (hasIssues) {
                                "EPUB parcial: ${finalChapters.size}/${combinedQueue.size} cap. guardados (${failedChapters.size} fallidos, ${lockedSkipped.size} VIP)."
                            } else {
                                "EPUB completo: \"${created.title}\" (${created.pageCount} cap.)"
                            },
                            activeReaderManga = if (openReaderAfter && !hasIssues) created else it.activeReaderManga,
                            readerStartPage = if (openReaderAfter && !hasIssues) 1 else it.readerStartPage,
                            isReaderMinimized = if (openReaderAfter && !hasIssues) false else it.isReaderMinimized
                        )
                    }
                } else {
                    val netConc = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(ctx, 1).coerceIn(6, 12)
                    val sem = Semaphore(netConc)
                    val doneCounter = AtomicInteger(0)
                    val outcomes = coroutineScope {
                        combinedQueue.mapIndexed { idx, link ->
                            async {
                                if (link.isLocked) {
                                    Triple(idx, link, WebSeriesCrawler.CrawledChapterMangaResult(null, link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }))
                                } else {
                                    sem.withPermit {
                                        val res = WebSeriesCrawler.extractSingleMangaChapterFast(
                                            context = ctx,
                                            chapterLink = link,
                                            adGuardEnabled = adGuard,
                                            onStatus = { detail ->
                                                _uiState.update {
                                                    it.copy(autoCrawlProgressText = "${link.title}: $detail")
                                                }
                                            }
                                        )
                                        val done = doneCounter.incrementAndGet()
                                        _uiState.update {
                                            it.copy(autoCrawlProgressText = "Escaneando imágenes $done/${combinedQueue.size}: ${link.title}")
                                        }
                                        Triple(idx, link, res)
                                    }
                                }
                            }
                        }.awaitAll()
                    }.sortedBy { it.first }

                    val stagedList = mutableListOf<StagedWebChapter>()
                    outcomes.forEach { (_, link, res) ->
                        if (link.isLocked || res.skippedReason?.startsWith("LOCKED:") == true) {
                            lockedSkipped.add(
                                CrawlFailedChapter(link, res.skippedReason?.removePrefix("LOCKED:") ?: link.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
                            )
                        } else if (res.stagedChapter != null) {
                            stagedList.add(res.stagedChapter.copy(chapterNumber = stagedList.size + 1))
                        } else {
                            failedChapters.add(
                                CrawlFailedChapter(link, res.skippedReason ?: "Sin imágenes descargables")
                            )
                        }
                    }

                    if (stagedList.isEmpty()) {
                        val failReport = CrawlExtractionReport(
                            draft = draft,
                            targetType = targetType,
                            title = workTitle,
                            author = workAuthor,
                            readingDirection = readingDirection,
                            seriesId = seriesId,
                            translateTargetLang = translateTargetLang,
                            totalDetected = draft.chapters.size,
                            totalSelected = combinedQueue.size,
                            succeededCount = 0,
                            lockedSkipped = lockedSkipped,
                            failedChapters = failedChapters,
                            createdMangaId = null,
                            isPartialSuccess = false
                        )
                        _uiState.update {
                            it.copy(
                                isAutoCrawling = false,
                                autoCrawlProgressText = null,
                                autoCrawlDraft = null,
                                crawlBatchQueue = emptyList(),
                                crawlExtractionReport = failReport,
                                snackbarMessage = "0/${combinedQueue.size} capítulos de manga extraídos."
                            )
                        }
                        return@launch
                    }

                    val totalImgs = stagedList.sumOf { it.images.size }
                    val finalTitle = if (appendToExistingMangaId != null) {
                        "$workTitle (Recuperados)"
                    } else workTitle
                    val buildResult = repository.createMultiChapterMangaFromWebWithReport(
                        title = finalTitle,
                        author = workAuthor,
                        readingDirection = readingDirection,
                        seriesId = seriesId,
                        chapters = stagedList,
                        onProgress = { done, tot ->
                            _uiState.update {
                                it.copy(autoCrawlProgressText = "Descargando páginas $done/$tot (de $totalImgs)...")
                            }
                        }
                    )
                    val created = buildResult.manga
                        ?: throw IllegalStateException("No se pudo descargar ninguna imagen de los capítulos.")
                    refreshStorageStats()
                    val hasChapterIssues = failedChapters.isNotEmpty() || lockedSkipped.isNotEmpty()
                    val hasImageIssues = buildResult.failedImages.isNotEmpty()
                    val firstCh = stagedList.first()
                    if (hasChapterIssues || hasImageIssues) {
                        val failedItems = failedChapters.mapIndexed { idx, fc ->
                            FailedOfflineItem(
                                index = fc.link.index.takeIf { it > 0 } ?: (idx + 1),
                                title = fc.link.title,
                                url = fc.link.url,
                                reason = fc.reason,
                                isChapter = true
                            )
                        } + buildResult.failedImages.mapIndexed { idx, img ->
                            FailedOfflineItem(
                                index = idx + 1,
                                title = img.alt.ifBlank { "Página fallida ${idx + 1}" },
                                url = img.highResUrl ?: img.url,
                                reason = img.lastError ?: "No descargada",
                                isChapter = false
                            )
                        }
                        offlineStatusStore.recordPartial(
                            mangaId = created.id,
                            savedUnits = buildResult.savedCount,
                            expectedUnits = buildResult.requestedCount,
                            failedItems = failedItems,
                            sourceUrl = draft.sourceUrl,
                            originalResCount = buildResult.originalResCount,
                            smallOnlyCount = buildResult.smallOnlyCount,
                            referer = firstCh.pageUrl,
                            userAgent = firstCh.userAgent,
                            cookies = firstCh.cookies
                        )
                    } else {
                        offlineStatusStore.recordComplete(
                            mangaId = created.id,
                            expectedUnits = created.pageCount,
                            sourceUrl = draft.sourceUrl,
                            originalResCount = buildResult.originalResCount,
                            smallOnlyCount = buildResult.smallOnlyCount
                        )
                    }
                    val report = if (hasChapterIssues) {
                        CrawlExtractionReport(
                            draft = draft,
                            targetType = targetType,
                            title = created.title,
                            author = created.author,
                            readingDirection = readingDirection,
                            seriesId = seriesId,
                            translateTargetLang = translateTargetLang,
                            totalDetected = draft.chapters.size,
                            totalSelected = combinedQueue.size,
                            succeededCount = stagedList.size,
                            lockedSkipped = lockedSkipped,
                            failedChapters = failedChapters,
                            createdMangaId = created.id,
                            isPartialSuccess = true
                        )
                    } else null
                    _uiState.update {
                        it.copy(
                            isAutoCrawling = false,
                            autoCrawlProgressText = null,
                            autoCrawlDraft = null,
                            crawlBatchQueue = emptyList(),
                            crawlExtractionReport = report,
                            webCaptureRetryManga = if (!hasChapterIssues && hasImageIssues) created else it.webCaptureRetryManga,
                            webCaptureFailedImages = if (!hasChapterIssues && hasImageIssues) buildResult.failedImages else it.webCaptureFailedImages,
                            webCaptureDiagnostics = if (!hasChapterIssues && hasImageIssues) buildResult.diagnostics else it.webCaptureDiagnostics,
                            webCaptureOriginalResCount = if (!hasChapterIssues && hasImageIssues) buildResult.originalResCount else it.webCaptureOriginalResCount,
                            webCaptureSmallOnlyCount = if (!hasChapterIssues && hasImageIssues) buildResult.smallOnlyCount else it.webCaptureSmallOnlyCount,
                            webCaptureRetryReferer = if (!hasChapterIssues && hasImageIssues) firstCh.pageUrl else it.webCaptureRetryReferer,
                            webCaptureRetryUserAgent = if (!hasChapterIssues && hasImageIssues) firstCh.userAgent else it.webCaptureRetryUserAgent,
                            webCaptureRetryCookies = if (!hasChapterIssues && hasImageIssues) firstCh.cookies else it.webCaptureRetryCookies,
                            snackbarMessage = if (hasChapterIssues || hasImageIssues) {
                                "Manga parcial: ${stagedList.size}/${combinedQueue.size} cap. · ${buildResult.savedCount}/${buildResult.requestedCount} imágenes."
                            } else {
                                "Manga completo: \"${created.title}\" (${created.chapters.size} cap.)"
                            },
                            activeReaderManga = if (openReaderAfter && !hasChapterIssues && !hasImageIssues) created else it.activeReaderManga,
                            readerStartPage = if (openReaderAfter && !hasChapterIssues && !hasImageIssues) 1 else it.readerStartPage,
                            isReaderMinimized = if (openReaderAfter && !hasChapterIssues && !hasImageIssues) false else it.isReaderMinimized
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAutoCrawling = false,
                        autoCrawlProgressText = null,
                        snackbarMessage = err.message ?: "Error al descargar los capítulos"
                    )
                }
            }
        }
    }

    // Creation Studio (Local Manga & Local EPUB)
    fun createLocalMangaFromChapters(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<LocalMangaChapterDraft>,
        openAfter: Boolean
    ) {
        if (_uiState.value.isImporting || _uiState.value.isCreatingWebManga) return
        val total = chapters.sumOf { it.imageUris.size }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true, webCreateProgress = 0 to total) }
            runCatching {
                repository.createLocalMangaFromChapters(
                    title = title,
                    author = author,
                    readingDirection = readingDirection,
                    seriesId = seriesId ?: _uiState.value.importTargetSeriesId,
                    chapters = chapters,
                    onProgress = { done, tot ->
                        _uiState.update { st -> st.copy(webCreateProgress = done to tot) }
                    }
                )
            }.onSuccess { created ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        isImportOpen = false,
                        importTargetSeriesId = null,
                        snackbarMessage = "Manga \"${created.title}\" creado (${created.chapters.size} cap. · ${created.pageCount} págs.)",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        snackbarMessage = err.message ?: "No se pudo crear el manga local"
                    )
                }
            }
        }
    }

    fun createLocalEpubFromChapters(
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<LocalBookChapterDraft>,
        openAfter: Boolean
    ) {
        if (_uiState.value.isImporting || _uiState.value.isCreatingWebManga) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            runCatching {
                repository.createLocalEpubFromChapters(
                    title = title,
                    author = author,
                    summary = summary,
                    seriesId = seriesId ?: _uiState.value.importTargetSeriesId,
                    chapters = chapters
                )
            }.onSuccess { created ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        isImportOpen = false,
                        importTargetSeriesId = null,
                        snackbarMessage = "Libro EPUB \"${created.title}\" creado (${created.pageCount} cap.)",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "No se pudo crear el EPUB local"
                    )
                }
            }
        }
    }

    fun setLibraryMediaShelf(shelf: String) {
        _uiState.update { it.copy(libraryMediaShelf = shelf) }
    }

    fun getIncompleteExportWarnings(selectedIds: Set<String>): List<String> {
        val map = offlineStatuses.value
        val byId = mangas.value.associateBy { it.id }
        return selectedIds.mapNotNull { id ->
            val rec = map[id]
            if (rec != null && !rec.isComplete) {
                val title = byId[id]?.title ?: id
                "$title (${rec.downloadedCount}/${rec.expectedCount} · ${rec.failedItems.size} fallidos)"
            } else null
        }
    }

    // Persistent Named Crawl Batches + Dedicated Manga/Novel Crawler Triggers
    fun saveNamedCrawlBatch(
        sourceUrl: String,
        seriesTitle: String,
        batchName: String,
        targetType: CrawlTargetType,
        chapters: List<DiscoveredChapterLink>
    ) {
        val entries = chapters.map { ch ->
            SavedBatchChapterEntry(
                title = ch.title,
                url = ch.url,
                canonicalUrl = ch.canonicalUrl.ifBlank { ch.url },
                originalIndex = ch.discoveryOrder,
                isLocked = ch.isLocked
            )
        }
        val saved = crawlBatchStore.saveBatch(
            sourceUrl = sourceUrl,
            seriesTitle = seriesTitle,
            batchName = batchName,
            targetType = targetType.name,
            chapters = entries
        )
        showSnackbar("Lote \"${saved.name}\" guardado (${saved.chapters.size} cap.)")
    }

    fun loadNamedCrawlBatchIntoQueue(batch: SavedCrawlBatch) {
        val restoredLinks = batch.chapters.mapIndexed { idx, entry ->
            DiscoveredChapterLink(
                id = entry.canonicalUrl.ifBlank { entry.url },
                index = idx + 1,
                title = entry.title,
                url = entry.url,
                canonicalUrl = entry.canonicalUrl.ifBlank { entry.url },
                discoveryOrder = entry.originalIndex,
                isLocked = entry.isLocked,
                selected = !entry.isLocked,
                status = if (entry.isLocked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.IN_BATCH
            )
        }
        _uiState.update { st ->
            val merged = (st.crawlBatchQueue + restoredLinks)
                .distinctBy { it.canonicalUrl.ifBlank { it.url } }
                .mapIndexed { i, l -> l.copy(index = i + 1) }
            st.copy(
                crawlBatchQueue = merged,
                snackbarMessage = "Lote \"${batch.name}\" cargado en la cola (${merged.size} cap.)"
            )
        }
    }

    fun renameNamedCrawlBatch(batchId: String, newName: String) {
        crawlBatchStore.renameBatch(batchId, newName)
    }

    fun deleteNamedCrawlBatch(batchId: String) {
        crawlBatchStore.deleteBatch(batchId)
        showSnackbar("Lote guardado eliminado")
    }

    // Universal 1-Link Novel & Book Pipeline (KuroNovelEngine -> Validated EPUB -> Optional Translation)
    fun openAutoNovelPipelineModal(initialUrl: String = "") {
        val cur = _autoNovelDownloaderState.value
        val curSettings = settings.value
        val defaultLang = curSettings.webTranslationTargetLang.takeIf { it != "auto" && it.isNotBlank() } ?: "es"
        val defaultProvider = DocumentTranslationProvider.fromId(curSettings.translatorProviderId)
        if (cur.phase.isRunning && initialUrl.isBlank()) {
            _autoNovelDownloaderState.update { it.copy(isOpen = true) }
            return
        }
        if (cur.phase.isRunning) {
            _autoNovelDownloaderState.update { it.copy(isOpen = true) }
            return
        }
        _autoNovelDownloaderState.value = AutoNovelDownloaderUiState(
            isOpen = true,
            novelUrl = initialUrl.trim(),
            targetLang = defaultLang,
            selectedProvider = defaultProvider
        )
    }

    fun dismissAutoNovelPipelineModal() {
        _autoNovelDownloaderState.update { it.copy(isOpen = false) }
    }

    fun updateAutoNovelUrl(url: String) {
        _autoNovelDownloaderState.update { it.copy(novelUrl = url, errorText = null) }
    }

    fun updateAutoNovelSource(source: NovelAcquisitionSource) {
        _autoNovelDownloaderState.update { it.copy(preferredSource = source) }
    }

    fun updateAutoNovelTranslateEnabled(enabled: Boolean) {
        _autoNovelDownloaderState.update { it.copy(translateEnabled = enabled) }
    }

    fun updateAutoNovelProvider(provider: DocumentTranslationProvider) {
        _autoNovelDownloaderState.update { it.copy(selectedProvider = provider) }
    }

    fun updateAutoNovelTargetLang(lang: String) {
        _autoNovelDownloaderState.update { it.copy(targetLang = lang) }
    }

    fun resetAutoNovelToInput() {
        autoNovelPipelineJob?.cancel()
        _autoNovelDownloaderState.update {
            it.copy(
                phase = AutoNovelPhase.INPUT,
                statusText = "",
                progressRatio = 0f,
                errorText = null
            )
        }
    }

    fun cancelAutoNovelPipeline() {
        autoNovelPipelineJob?.cancel()
        _autoNovelDownloaderState.update {
            it.copy(
                phase = AutoNovelPhase.INPUT,
                statusText = "",
                progressRatio = 0f,
                errorText = "Proceso cancelado."
            )
        }
    }

    fun startAutoNovelPipeline() {
        val current = _autoNovelDownloaderState.value
        if (current.phase.isRunning) return
        val rawInput = current.novelUrl.trim()
        if (rawInput.isBlank() || (!rawInput.contains('.') && !rawInput.startsWith("http", ignoreCase = true))) {
            _autoNovelDownloaderState.update {
                it.copy(errorText = "Introduce un enlace válido (ejemplo: https://www.wattpad.com/story/...)")
            }
            return
        }
        val urlClean = if (rawInput.startsWith("http://", true) || rawInput.startsWith("https://", true)) {
            rawInput
        } else {
            "https://$rawInput"
        }
        val adGuard = settings.value.adGuardDnsEnabled
        val targetLang = current.targetLang
        val preferredSource = current.preferredSource
        val translateEnabled = current.translateEnabled
        val selectedProvider = current.selectedProvider

        _autoNovelDownloaderState.update {
            it.copy(
                novelUrl = urlClean,
                errorText = null,
                phase = AutoNovelPhase.ACQUIRING_EPUB,
                progressRatio = 0f,
                statusText = "Identificando plataforma y descargando capítulos…",
                builtTranslatedItem = null
            )
        }

        autoNovelPipelineJob?.cancel()
        autoNovelPipelineJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            var stagingEpub: File? = null
            try {
                val acq = WpDownloaderService.acquireNovelAsValidatedEpub(
                    context = ctx,
                    repository = repository,
                    novelUrl = urlClean,
                    seriesId = null,
                    adGuardEnabled = adGuard,
                    preferredSource = preferredSource,
                    onStatus = { msg ->
                        _autoNovelDownloaderState.update { st -> st.copy(statusText = msg) }
                    },
                    onProgress = { done, tot ->
                        _autoNovelDownloaderState.update { st ->
                            val ratio = if (tot > 0) (done.toFloat() / tot.toFloat()).coerceIn(0f, 1f) else st.progressRatio
                            st.copy(progressRatio = ratio)
                        }
                    }
                )
                _autoNovelDownloaderState.update { it.copy(acquired = acq) }
                if (acq.epubFile.absolutePath.contains("kuro_novel_pipeline")) {
                    stagingEpub = acq.epubFile
                }

                _autoNovelDownloaderState.update {
                    it.copy(statusText = "Guardando versión original validada (${acq.chapters.size} cap.)…")
                }
                val originalManga = repository.importValidatedEpubFromWeb(
                    sourceEpubFile = acq.epubFile,
                    title = acq.title,
                    author = acq.author,
                    summary = acq.summary,
                    sourceUrl = urlClean,
                    seriesId = null,
                    coverBytesOverride = acq.coverBytes
                )
                if (acq.isComplete) {
                    offlineStatusStore.recordComplete(originalManga.id, originalManga.pageCount, urlClean)
                } else {
                    offlineStatusStore.recordPartial(
                        mangaId = originalManga.id,
                        savedUnits = acq.chapters.size,
                        expectedUnits = acq.expectedChapterCount,
                        failedItems = emptyList(),
                        sourceUrl = urlClean,
                        lastError = acq.warningMessage ?: "Capítulos parciales"
                    )
                }
                _autoNovelDownloaderState.update { it.copy(savedOriginalItem = originalManga) }
                notifyAutoNovelOriginalSaved(originalManga)

                if (!translateEnabled) {
                    _autoNovelDownloaderState.update {
                        it.copy(
                            builtTranslatedItem = originalManga,
                            phase = AutoNovelPhase.COMPLETED,
                            statusText = "EPUB original validado y guardado (${acq.sourceUsed})."
                        )
                    }
                    return@launch
                }

                _autoNovelDownloaderState.update {
                    it.copy(
                        isOpen = false,
                        builtTranslatedItem = originalManga,
                        phase = AutoNovelPhase.COMPLETED,
                        statusText = "EPUB guardado (${acq.sourceUsed}). Abriendo página del traductor…"
                    )
                }
                openDirectLibraryTranslationPortal(
                    mangaId = originalManga.id,
                    provider = selectedProvider,
                    targetLang = targetLang
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_novel_pipeline", "PIPELINE_INTERNAL", t)
                _autoNovelDownloaderState.update {
                    it.copy(
                        errorText = t.message?.takeIf { m -> m.isNotBlank() } ?: cat.userMessage,
                        phase = AutoNovelPhase.FAILED
                    )
                }
            } finally {
                stagingEpub?.let { f -> runCatching { f.delete() } }
            }
        }
    }

    fun retryAutoNovelTranslation(overrideProvider: DocumentTranslationProvider) {
        val current = _autoNovelDownloaderState.value
        val original = current.savedOriginalItem ?: return
        _autoNovelDownloaderState.update {
            it.copy(
                isOpen = false,
                selectedProvider = overrideProvider,
                errorText = null,
                builtTranslatedItem = original,
                phase = AutoNovelPhase.COMPLETED,
                statusText = "Abriendo página del traductor con el EPUB guardado…"
            )
        }
        openDirectLibraryTranslationPortal(
            mangaId = original.id,
            provider = overrideProvider,
            targetLang = current.targetLang
        )
    }

    // Automated Manga Link Pipeline (Discover Chapters -> Select Chapters -> UI Automation -> Final Review)
    fun openAutoMangaPipelineModal(initialUrl: String = "", autoAnalyze: Boolean = false) {
        if (!KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) return
        val cur = _autoMangaDownloaderState.value
        if (cur.isAnalyzing) {
            _autoMangaDownloaderState.update { it.copy(isOpen = true) }
            return
        }
        val cleanInitial = initialUrl.trim()
        _autoMangaDownloaderState.value = AutoMangaDownloaderUiState(
            isOpen = true,
            inputUrl = cleanInitial,
            openedFromCurrentPageUrl = cleanInitial,
            direction = settings.value.defaultReadingDirection
        )
        if (autoAnalyze && (cleanInitial.startsWith("http://", true) || cleanInitial.startsWith("https://", true))) {
            analyzeAutoMangaUrl(cleanInitial)
        }
    }

    fun dismissAutoMangaPipelineModal() {
        val wasAnalyzing = _autoMangaDownloaderState.value.phase == AutoMangaPhase.ANALYZING
        if (wasAnalyzing) {
            autoMangaResolveJob?.cancel()
        }
        _autoMangaDownloaderState.update { st ->
            if (wasAnalyzing) {
                st.copy(
                    isOpen = false,
                    phase = AutoMangaPhase.INPUT,
                    statusText = "",
                    isLoadingMorePages = false
                )
            } else {
                st.copy(isOpen = false)
            }
        }
    }

    fun updateAutoMangaUrl(url: String) {
        _autoMangaDownloaderState.update { it.copy(inputUrl = url, errorText = null) }
    }

    fun updateManualMangaPageUrl(url: String) {
        _autoMangaDownloaderState.update { it.copy(manualMangaPageUrl = url, errorText = null) }
    }

    fun updateAutoMangaDirection(direction: ReadingDirection) {
        _autoMangaDownloaderState.update { it.copy(direction = direction) }
    }

    fun toggleAutoMangaLivePilot(enabled: Boolean) {
        _autoMangaDownloaderState.update { it.copy(liveBrowserPilot = enabled) }
    }

    fun updateMangaAutoPilotStatus(status: String) {
        _mangaAutoPilotState.update { st ->
            if (!st.isActive) st else st.copy(statusText = status)
        }
    }

    fun updateMangaAutoPilotStep(step: MangaAutoPilotStep, status: String) {
        _mangaAutoPilotState.update { st ->
            if (!st.isActive) st else st.copy(step = step, statusText = status)
        }
    }

    fun startNovelLiveAutoPilotFromUrl(rawUrl: String, translateTargetLang: String? = null) {
        val clean = rawUrl.trim().let {
            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
        }
        dismissAutoNovelPipelineModal()
        autoNovelPipelineJob?.cancel()
        val adGuard = settings.value.adGuardDnsEnabled
        val ctx = getApplication<Application>()
        showSnackbar("Analizando capítulos de novela para descarga en Navegador…")
        viewModelScope.launch {
            val draft = runCatching {
                WebSeriesCrawler.discoverChaptersFromUrlOffscreen(ctx, clean, adGuard)
            }.getOrNull()
            val selectable = draft?.chapters?.filter { !it.isLocked }.orEmpty()
            if (draft != null && selectable.isNotEmpty()) {
                startAutoChapterCrawl(
                    draft = draft,
                    title = draft.seriesTitle,
                    author = draft.author,
                    selectedLinks = selectable,
                    targetType = CrawlTargetType.NOVEL,
                    readingDirection = settings.value.defaultReadingDirection,
                    seriesId = null,
                    translateTargetLang = translateTargetLang,
                    openEditorBeforeSave = false,
                    openReaderAfter = true,
                    useLiveBrowserPilot = true
                )
            } else {
                openWebUrl(clean)
                navigateToTab(NavTab.WEB)
                showSnackbar("No se detectó índice automático; entra al Cap. 1 y usa Capturar Novela o Detectar capítulos.")
            }
        }
    }

    fun onAutoPilotChapterExtracted(taskId: String, chapterIndex: Int, chapter: StagedWebChapter) {
        val cur = _mangaAutoPilotState.value
        if (!cur.isActive || cur.targetType != CrawlTargetType.MANGA || cur.taskId != taskId || cur.currentIndex != chapterIndex) return
        val selectedCount = chapter.images.count { it.selected }
        if (chapter.images.isEmpty() || selectedCount == 0) {
            onAutoPilotChapterFailed(
                taskId = taskId,
                chapterIndex = chapterIndex,
                reason = if (chapter.images.isEmpty()) "Sin imágenes detectadas en el capítulo" else "Sin imágenes válidas seleccionadas en el capítulo"
            )
            return
        }
        val activeCanonical = cur.queue.getOrNull(chapterIndex)?.canonicalUrl
        val remainingFailures = if (activeCanonical != null) {
            cur.failedChapters.filterNot { it.link.canonicalUrl == activeCanonical }
        } else cur.failedChapters

        val nextIdx = chapterIndex + 1
        _mangaAutoPilotState.update {
            it.copy(
                step = MangaAutoPilotStep.REGISTRANDO_RESULTADO,
                lastErrorMessage = null,
                failedChapters = remainingFailures,
                statusText = "Registrando Cap. ${chapterIndex + 1} ($selectedCount págs.)…"
            )
        }

        if (nextIdx >= cur.queue.size) {
            _uiState.update { st ->
                val nextNum = st.stagedWebChapters.size + 1
                val stagedCh = chapter.copy(
                    id = "staged_pilot_${taskId}_$nextNum",
                    chapterNumber = nextNum,
                    title = chapter.title.ifBlank { "Capítulo $nextNum" },
                    images = chapter.images
                )
                val updatedCount = st.stagedWebChapters.size + 1
                st.copy(
                    stagedWebChapters = st.stagedWebChapters + stagedCh,
                    showStagedMangaReviewDialog = true,
                    snackbarMessage = "Revisión final lista ($updatedCount capítulo(s) preparados). Guarda cuando termines de revisar."
                )
            }
            _mangaAutoPilotState.value = cur.copy(
                isActive = false,
                isPaused = false,
                step = MangaAutoPilotStep.REVISION_FINAL,
                completedChaptersCount = cur.completedChaptersCount + 1,
                extractedPagesTotal = cur.extractedPagesTotal + selectedCount,
                failedChapters = remainingFailures,
                lastErrorMessage = null,
                statusText = "Captura completada · Revisión final abierta."
            )
            persistManualMangaStaging()
        } else {
            val nextUrl = cur.queue[nextIdx].url
            _uiState.update { st ->
                val nextNum = st.stagedWebChapters.size + 1
                val stagedCh = chapter.copy(
                    id = "staged_pilot_${taskId}_$nextNum",
                    chapterNumber = nextNum,
                    title = chapter.title.ifBlank { "Capítulo $nextNum" },
                    images = chapter.images
                )
                val updatedTabs = st.webTabs.map { tab ->
                    if (tab.id == st.activeWebTabId) tab.copy(url = nextUrl, scrollY = 0) else tab
                }
                st.copy(
                    stagedWebChapters = st.stagedWebChapters + stagedCh,
                    webTabs = updatedTabs,
                    webCurrentUrl = nextUrl,
                    pendingWebRestoreScrollY = 0
                )
            }
            _mangaAutoPilotState.update {
                it.copy(
                    currentIndex = nextIdx,
                    completedChaptersCount = it.completedChaptersCount + 1,
                    extractedPagesTotal = it.extractedPagesTotal + selectedCount,
                    failedChapters = remainingFailures,
                    lastErrorMessage = null,
                    step = MangaAutoPilotStep.SIGUIENTE_CAPITULO,
                    statusText = "Cap. ${chapterIndex + 1} (+1) listo · yendo a Cap. ${nextIdx + 1}/${it.queue.size}…"
                )
            }
        }
    }

    fun onAutoPilotNovelChapterExtracted(
        taskId: String,
        chapterIndex: Int,
        chapter: ExtractedNovelChapter,
        draft: WebNovelDraft
    ) {
        val cur = _mangaAutoPilotState.value
        if (!cur.isActive || cur.targetType != CrawlTargetType.NOVEL || cur.taskId != taskId || cur.currentIndex != chapterIndex) return
        if (chapter.htmlBody.isBlank() || chapter.wordCount < 15) {
            onAutoPilotChapterSkipped(taskId, chapterIndex, "Sin texto legible de novela")
            return
        }
        val nextIdx = chapterIndex + 1
        val wordsAdded = chapter.wordCount.coerceAtLeast(1)

        if (nextIdx >= cur.queue.size) {
            _uiState.update { st ->
                val nextNum = st.stagedNovelChapters.size + 1
                val stagedCh = chapter.copy(
                    id = "staged_novel_pilot_${taskId}_$nextNum",
                    chapterNumber = nextNum,
                    selected = true
                )
                st.copy(
                    stagedNovelChapters = st.stagedNovelChapters + stagedCh,
                    stagedNovelTitle = st.stagedNovelTitle.ifBlank { draft.title.ifBlank { "Novela Web" } },
                    stagedNovelAuthor = st.stagedNovelAuthor.ifBlank { draft.author.ifBlank { draft.siteName } },
                    stagedNovelSummary = st.stagedNovelSummary.ifBlank { draft.summary },
                    stagedNovelSourceUrl = st.stagedNovelSourceUrl.ifBlank { draft.pageUrl }
                )
            }
            _mangaAutoPilotState.value = MangaAutoPilotState()
            completeNovelLiveAutoPilot(cur)
        } else {
            val nextUrl = cur.queue[nextIdx].url
            _uiState.update { st ->
                val nextNum = st.stagedNovelChapters.size + 1
                val stagedCh = chapter.copy(
                    id = "staged_novel_pilot_${taskId}_$nextNum",
                    chapterNumber = nextNum,
                    selected = true
                )
                val updatedTabs = st.webTabs.map { tab ->
                    if (tab.id == st.activeWebTabId) tab.copy(url = nextUrl, scrollY = 0) else tab
                }
                st.copy(
                    stagedNovelChapters = st.stagedNovelChapters + stagedCh,
                    stagedNovelTitle = st.stagedNovelTitle.ifBlank { draft.title.ifBlank { "Novela Web" } },
                    stagedNovelAuthor = st.stagedNovelAuthor.ifBlank { draft.author.ifBlank { draft.siteName } },
                    stagedNovelSummary = st.stagedNovelSummary.ifBlank { draft.summary },
                    stagedNovelSourceUrl = st.stagedNovelSourceUrl.ifBlank { draft.pageUrl },
                    webTabs = updatedTabs,
                    webCurrentUrl = nextUrl,
                    pendingWebRestoreScrollY = 0
                )
            }
            _mangaAutoPilotState.update {
                it.copy(
                    currentIndex = nextIdx,
                    completedChaptersCount = it.completedChaptersCount + 1,
                    extractedPagesTotal = it.extractedPagesTotal + wordsAdded,
                    statusText = "Cap. ${chapterIndex + 1} (+1) listo ($wordsAdded pal.) · Cap. ${nextIdx + 1}/${it.queue.size}…"
                )
            }
        }
    }

    private fun completeNovelLiveAutoPilot(pilotState: MangaAutoPilotState) {
        val st = _uiState.value
        val chaptersSnap = st.stagedNovelChapters.mapIndexed { idx, ch -> ch.copy(chapterNumber = idx + 1) }
        if (chaptersSnap.isEmpty()) {
            showSnackbar("No se extrajeron capítulos con texto de la novela.")
            return
        }
        val targetLang = pilotState.translateTargetLang?.takeIf { it.isNotBlank() && it != "auto" }
        if (targetLang == null && !pilotState.openEditorBeforeSave) {
            finalizeStagedNovelEpub(openAfter = pilotState.openReaderAfter)
            return
        }
        viewModelScope.launch {
            runCatching {
                val finalChapters = if (targetLang != null) {
                    _uiState.update {
                        it.copy(
                            isTranslatingWeb = true,
                            translationProgress = TranslationProgress(
                                currentChapter = 0,
                                totalChapters = chaptersSnap.size,
                                currentChunk = 0,
                                totalChunks = chaptersSnap.size,
                                chapterTitle = "Traduciendo novela capturada…"
                            )
                        )
                    }
                    WebTranslatorService.translateChaptersAsGroupedDocument(
                        chapters = chaptersSnap,
                        sourceLang = "auto",
                        targetLang = targetLang,
                        onProgress = { prog ->
                            _uiState.update { cur -> cur.copy(translationProgress = prog) }
                        }
                    )
                } else {
                    chaptersSnap
                }

                if (pilotState.openEditorBeforeSave) {
                    val editable = WebTextStorage.fromExtractedChapters(finalChapters)
                    val payload = EditableWebBookPayload(
                        mangaId = null,
                        title = st.stagedNovelTitle.ifBlank { pilotState.seriesTitle.ifBlank { "Novela Web" } },
                        author = st.stagedNovelAuthor.ifBlank { pilotState.author },
                        summary = st.stagedNovelSummary.ifBlank { pilotState.summary },
                        sourceUrl = st.stagedNovelSourceUrl.ifBlank { pilotState.sourceUrl },
                        seriesId = st.stagedNovelSeriesId ?: pilotState.seriesId,
                        chapters = editable
                    )
                    _uiState.update {
                        it.copy(
                            isTranslatingWeb = false,
                            translationProgress = null,
                            webTextEditorPayload = payload,
                            snackbarMessage = "Capítulos listos (${finalChapters.size}) en el Editor."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isTranslatingWeb = false,
                            translationProgress = null,
                            isCreatingWebManga = true
                        )
                    }
                    val created = repository.createNovelEpubFromWeb(
                        title = st.stagedNovelTitle.ifBlank { pilotState.seriesTitle.ifBlank { "Novela Web" } },
                        author = st.stagedNovelAuthor.ifBlank { pilotState.author },
                        summary = st.stagedNovelSummary.ifBlank { pilotState.summary },
                        sourceUrl = st.stagedNovelSourceUrl.ifBlank { pilotState.sourceUrl },
                        seriesId = st.stagedNovelSeriesId ?: pilotState.seriesId,
                        chapters = finalChapters,
                        coverUrl = pilotState.coverUrl?.takeIf { it.isNotBlank() }
                    )
                    refreshStorageStats()
                    offlineStatusStore.recordComplete(created.id, created.pageCount, pilotState.sourceUrl)
                    _uiState.update {
                        it.copy(
                            isCreatingWebManga = false,
                            stagedNovelChapters = emptyList(),
                            stagedNovelTitle = "",
                            stagedNovelAuthor = "",
                            stagedNovelSummary = "",
                            stagedNovelSourceUrl = "",
                            stagedNovelSeriesId = null,
                            snackbarMessage = "\"${created.title}\" guardado como EPUB (${created.pageCount} caps.)",
                            activeReaderManga = if (pilotState.openReaderAfter) created else it.activeReaderManga,
                            readerStartPage = if (pilotState.openReaderAfter) 1 else it.readerStartPage,
                            isReaderMinimized = if (pilotState.openReaderAfter) false else it.isReaderMinimized
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTranslatingWeb = false,
                        translationProgress = null,
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "Error al finalizar la novela"
                    )
                }
            }
        }
    }

    fun onAutoPilotChapterFailed(taskId: String, chapterIndex: Int, reason: String) {
        val cur = _mangaAutoPilotState.value
        if (!cur.isActive || cur.taskId != taskId || cur.currentIndex != chapterIndex) return
        val failedLink = cur.queue.getOrNull(chapterIndex)
        val updatedFailures = if (failedLink != null) {
            cur.failedChapters.filterNot { it.link.canonicalUrl == failedLink.canonicalUrl } +
                CrawlFailedChapter(link = failedLink, reason = reason)
        } else cur.failedChapters
        _mangaAutoPilotState.value = cur.copy(
            isPaused = true,
            step = MangaAutoPilotStep.ERROR,
            failedChapters = updatedFailures,
            lastErrorMessage = reason,
            statusText = "Error en Cap. ${chapterIndex + 1}/${cur.queue.size}: $reason"
        )
    }

    fun retryCurrentAutoPilotChapter() {
        val cur = _mangaAutoPilotState.value
        if (!cur.isActive) return
        _mangaAutoPilotState.value = cur.copy(
            isPaused = false,
            step = MangaAutoPilotStep.NAVEGANDO,
            lastErrorMessage = null,
            retryTrigger = cur.retryTrigger + 1,
            statusText = "Reintentando Cap. ${cur.currentIndex + 1}/${cur.queue.size}…"
        )
    }

    fun finishAutoPilotToReview() {
        val cur = _mangaAutoPilotState.value
        val stagedCount = _uiState.value.stagedWebChapters.size
        if (stagedCount == 0) {
            showSnackbar("Aún no hay capítulos capturados para revisar.")
            return
        }
        _mangaAutoPilotState.value = cur.copy(
            isActive = false,
            isPaused = false,
            step = MangaAutoPilotStep.REVISION_FINAL,
            lastErrorMessage = null,
            statusText = "Revisión final lista ($stagedCount capítulo(s) capturados)."
        )
        _uiState.update {
            it.copy(
                showStagedMangaReviewDialog = true,
                snackbarMessage = "Revisión final abierta con $stagedCount capítulo(s) capturados."
            )
        }
        persistManualMangaStaging()
    }

    fun retryFailedAutoPilotChapters() {
        val cur = _mangaAutoPilotState.value
        val failed = cur.failedChapters
        if (failed.isEmpty()) return
        val retryLinks = failed.mapIndexed { idx, fc ->
            fc.link.copy(index = idx + 1, selected = true, isLocked = false)
        }
        val firstUrl = retryLinks.first().url
        val retryTaskId = "pilot_retry_${System.currentTimeMillis()}"
        _mangaAutoPilotState.value = cur.copy(
            isActive = true,
            isVisualExpanded = true,
            taskId = retryTaskId,
            queue = retryLinks,
            currentIndex = 0,
            isPaused = false,
            step = MangaAutoPilotStep.PREPARANDO_CAPITULOS,
            failedChapters = emptyList(),
            lastErrorMessage = null,
            retryTrigger = 0,
            statusText = "Reintentando ${retryLinks.size} capítulo(s) fallido(s)…"
        )
        _uiState.update { st ->
            val updatedTabs = st.webTabs.map { tab ->
                if (tab.id == st.activeWebTabId) tab.copy(url = firstUrl, scrollY = 0) else tab
            }
            st.copy(
                currentTab = NavTab.WEB,
                webTabs = updatedTabs,
                webCurrentUrl = firstUrl,
                pendingWebRestoreScrollY = 0,
                showStagedMangaReviewDialog = false,
                snackbarMessage = "Reintentando ${retryLinks.size} capítulo(s) fallido(s) en Web…"
            )
        }
    }

    fun onAutoPilotChapterSkipped(taskId: String, chapterIndex: Int, reason: String) {
        val cur = _mangaAutoPilotState.value
        if (!cur.isActive || cur.taskId != taskId || cur.currentIndex != chapterIndex) return
        val skippedLink = cur.queue.getOrNull(chapterIndex)
        val updatedFailures = if (skippedLink != null && !reason.equals("Omitido manualmente", ignoreCase = true)) {
            cur.failedChapters.filterNot { it.link.canonicalUrl == skippedLink.canonicalUrl } +
                CrawlFailedChapter(link = skippedLink, reason = reason)
        } else cur.failedChapters
        val nextIdx = chapterIndex + 1
        if (nextIdx >= cur.queue.size) {
            if (cur.targetType == CrawlTargetType.NOVEL) {
                _mangaAutoPilotState.value = MangaAutoPilotState()
                if (_uiState.value.stagedNovelChapters.isNotEmpty()) {
                    completeNovelLiveAutoPilot(cur)
                } else {
                    _uiState.update {
                        it.copy(snackbarMessage = "No se pudo extraer texto de la novela ($reason).")
                    }
                }
            } else {
                if (_uiState.value.stagedWebChapters.isNotEmpty()) {
                    _mangaAutoPilotState.value = cur.copy(
                        isActive = false,
                        isPaused = false,
                        step = MangaAutoPilotStep.REVISION_FINAL,
                        failedChapters = updatedFailures,
                        lastErrorMessage = null,
                        statusText = "Revisión final lista (${_uiState.value.stagedWebChapters.size} capítulo(s) capturados)."
                    )
                    _uiState.update {
                        it.copy(
                            showStagedMangaReviewDialog = true,
                            snackbarMessage = "Revisión final lista (${it.stagedWebChapters.size} capítulo(s)). Revisa y guarda cuando quieras."
                        )
                    }
                    persistManualMangaStaging()
                } else {
                    _mangaAutoPilotState.value = MangaAutoPilotState()
                    _uiState.update {
                        it.copy(snackbarMessage = "No se detectaron imágenes para capturar ($reason).")
                    }
                }
            }
        } else {
            val nextUrl = cur.queue[nextIdx].url
            _uiState.update { st ->
                val updatedTabs = st.webTabs.map { tab ->
                    if (tab.id == st.activeWebTabId) tab.copy(url = nextUrl, scrollY = 0) else tab
                }
                st.copy(
                    webTabs = updatedTabs,
                    webCurrentUrl = nextUrl,
                    pendingWebRestoreScrollY = 0
                )
            }
            _mangaAutoPilotState.update {
                it.copy(
                    currentIndex = nextIdx,
                    isPaused = false,
                    step = MangaAutoPilotStep.SIGUIENTE_CAPITULO,
                    failedChapters = updatedFailures,
                    lastErrorMessage = null,
                    statusText = "Omitido · pasando a Cap. ${nextIdx + 1}/${it.queue.size}…"
                )
            }
        }
    }

    fun togglePauseMangaAutoPilot() {
        _mangaAutoPilotState.update { st ->
            if (!st.isActive) st else st.copy(
                isPaused = !st.isPaused,
                step = if (!st.isPaused) st.step else MangaAutoPilotStep.NAVEGANDO,
                lastErrorMessage = if (!st.isPaused) st.lastErrorMessage else null,
                statusText = if (!st.isPaused) "Piloto pausado por el usuario" else "Reanudando Cap. ${st.currentIndex + 1}/${st.queue.size}…"
            )
        }
    }

    fun skipCurrentAutoPilotChapter() {
        val st = _mangaAutoPilotState.value
        if (!st.isActive) return
        onAutoPilotChapterSkipped(st.taskId, st.currentIndex, st.lastErrorMessage ?: "Omitido manualmente")
    }

    fun minimizeMangaAutoPilot() {
        showSnackbar("La descarga automática de manga solo se ejecuta en esta pantalla.")
    }

    fun cancelMangaAutoPilot() {
        val st = _mangaAutoPilotState.value
        if (!st.isActive) return
        val stagedCount = _uiState.value.stagedWebChapters.size
        _mangaAutoPilotState.value = MangaAutoPilotState()
        persistManualMangaStaging()
        if (stagedCount > 0 && st.targetType == CrawlTargetType.MANGA) {
            _uiState.update { it.copy(showStagedMangaReviewDialog = true) }
            showSnackbar("Piloto detenido · $stagedCount capítulo(s) conservados en revisión.")
        } else {
            showSnackbar("Piloto automático detenido")
        }
    }

    fun updateAutoMangaTitle(title: String) {
        _autoMangaDownloaderState.update { it.copy(title = title) }
    }

    fun updateAutoMangaAuthor(author: String) {
        _autoMangaDownloaderState.update { it.copy(author = author) }
    }

    fun selectAutoMangaSeries(seriesId: String?) {
        _autoMangaDownloaderState.update { it.copy(selectedSeriesId = seriesId) }
    }

    fun updateAutoMangaFilterQuery(query: String) {
        _autoMangaDownloaderState.update { it.copy(chapterFilterQuery = query) }
    }

    fun toggleAutoMangaChapter(canonicalUrl: String) {
        _autoMangaDownloaderState.update { st ->
            val next = if (canonicalUrl in st.selectedKeys) st.selectedKeys - canonicalUrl else st.selectedKeys + canonicalUrl
            st.copy(selectedKeys = next)
        }
    }

    fun selectAllAutoMangaChapters() {
        _autoMangaDownloaderState.update { st ->
            val chapters = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            if (chapters.isEmpty()) return@update st
            st.copy(selectedKeys = chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet())
        }
    }

    fun selectNoAutoMangaChapters() {
        _autoMangaDownloaderState.update { it.copy(selectedKeys = emptySet()) }
    }

    fun invertAutoMangaChapters() {
        _autoMangaDownloaderState.update { st ->
            val chapters = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            if (chapters.isEmpty()) return@update st
            val unlocked = chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
            st.copy(selectedKeys = unlocked - st.selectedKeys)
        }
    }

    fun toggleAutoMangaReverseOrder() {
        _autoMangaDownloaderState.update { st ->
            val base = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            st.copy(
                orderedChapters = base.reversed(),
                reverseOrder = !st.reverseOrder
            )
        }
    }

    fun selectFromCurrentAutoMangaChapter() {
        _autoMangaDownloaderState.update { st ->
            val curKey = st.currentChapterMatchedCanonicalUrl ?: return@update st
            val chapters = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            val startIdx = chapters.indexOfFirst { it.canonicalUrl == curKey }
            if (startIdx < 0) return@update st
            val next = chapters.drop(startIdx).filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
            st.copy(
                selectedKeys = next,
                rangeFrom = (startIdx + 1).toString(),
                rangeTo = chapters.size.toString()
            )
        }
    }

    fun selectOnlyCurrentAutoMangaChapter() {
        _autoMangaDownloaderState.update { st ->
            val curKey = st.currentChapterMatchedCanonicalUrl ?: return@update st
            val chapters = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            val match = chapters.firstOrNull { it.canonicalUrl == curKey && !it.isLocked } ?: return@update st
            val idx = chapters.indexOf(match)
            st.copy(
                selectedKeys = setOf(match.canonicalUrl),
                rangeFrom = (idx + 1).toString(),
                rangeTo = (idx + 1).toString()
            )
        }
    }

    fun moveAutoMangaChapterUp(canonicalUrl: String) {
        _autoMangaDownloaderState.update { st ->
            val base = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            if (base.isEmpty()) return@update st
            st.copy(orderedChapters = WebSeriesCrawler.moveChapterOrderUp(base, canonicalUrl))
        }
    }

    fun moveAutoMangaChapterDown(canonicalUrl: String) {
        _autoMangaDownloaderState.update { st ->
            val base = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            if (base.isEmpty()) return@update st
            st.copy(orderedChapters = WebSeriesCrawler.moveChapterOrderDown(base, canonicalUrl))
        }
    }

    fun updateAutoMangaChapterUrl(oldCanonicalUrl: String, newUrl: String) {
        _autoMangaDownloaderState.update { st ->
            val base = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            if (base.isEmpty()) return@update st
            val (updatedChapters, updatedKeys) = WebSeriesCrawler.updateChapterUrlInOrder(
                chapters = base,
                selectedKeys = st.selectedKeys,
                oldCanonicalUrl = oldCanonicalUrl,
                newRawUrl = newUrl
            )
            st.copy(
                orderedChapters = updatedChapters,
                discoveredDraft = st.discoveredDraft?.copy(chapters = updatedChapters),
                selectedKeys = updatedKeys
            )
        }
    }

    fun updateAutoMangaRangeFrom(value: String) {
        _autoMangaDownloaderState.update { it.copy(rangeFrom = value) }
    }

    fun updateAutoMangaRangeTo(value: String) {
        _autoMangaDownloaderState.update { it.copy(rangeTo = value) }
    }

    fun applyAutoMangaRange() {
        _autoMangaDownloaderState.update { st ->
            val chapters = st.orderedChapters.ifEmpty { st.discoveredDraft?.chapters.orEmpty() }
            if (chapters.isEmpty()) return@update st
            val a = st.rangeFrom.toIntOrNull() ?: 1
            val b = st.rangeTo.toIntOrNull() ?: chapters.size
            val lo = minOf(a, b)
            val hi = maxOf(a, b)
            val next = chapters
                .filterIndexed { idx, ch -> !ch.isLocked && (idx + 1) in lo..hi }
                .map { it.canonicalUrl }
                .toSet()
            st.copy(selectedKeys = next)
        }
    }

    fun resetAutoMangaToInput() {
        autoMangaResolveJob?.cancel()
        _autoMangaDownloaderState.update {
            it.copy(
                phase = AutoMangaPhase.INPUT,
                statusText = "",
                errorText = null,
                isLoadingMorePages = false
            )
        }
    }

    fun cancelAutoMangaAnalysis() {
        autoMangaResolveJob?.cancel()
        _autoMangaDownloaderState.update {
            it.copy(
                phase = AutoMangaPhase.INPUT,
                statusText = "",
                errorText = "Análisis cancelado.",
                isLoadingMorePages = false
            )
        }
    }

    fun openWebSearchForMangaUrl(rawMangaUrl: String) {
        val searchUrl = WebSeriesCrawler.buildWebSearchUrlForMangaUrl(
            rawUrl = rawMangaUrl,
            searchEngine = "google"
        )
        val hasTarget = WebSeriesCrawler.normalizeMangaInputUrl(rawMangaUrl).isNotBlank()
        dismissAutoMangaPipelineModal()
        openWebUrl(searchUrl)
        navigateToTab(NavTab.WEB)
        if (hasTarget) {
            showSnackbar("Enlace copiado · Elige una página en Google para descargar el manga")
        }
    }

    fun analyzeAutoMangaUrl(rawInput: String = _autoMangaDownloaderState.value.inputUrl) {
        val raw = rawInput.trim()
        if (raw.isBlank() || (!raw.contains('.') && !raw.startsWith("http", ignoreCase = true))) {
            _autoMangaDownloaderState.update {
                it.copy(errorText = "Introduce un enlace válido de la serie o capítulo (ej. https://mangadex.org/title/...)")
            }
            return
        }
        val cleanUrl = WebSeriesCrawler.normalizeMangaInputUrl(raw)
        val adGuard = settings.value.adGuardDnsEnabled
        autoMangaResolveJob?.cancel()
        _autoMangaDownloaderState.update {
            it.copy(
                inputUrl = cleanUrl,
                errorText = null,
                phase = AutoMangaPhase.ANALYZING,
                statusText = "Conectando con el sitio y detectando capítulos…"
            )
        }
        autoMangaResolveJob = viewModelScope.launch {
            try {
                val draft = WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
                    context = getApplication(),
                    url = cleanUrl,
                    adGuardEnabled = adGuard,
                    onStatus = { detail ->
                        _autoMangaDownloaderState.update { st -> st.copy(statusText = detail) }
                    }
                )?.copy(suggestedType = CrawlTargetType.MANGA)

                if (draft == null || draft.chapters.isEmpty()) {
                    _autoMangaDownloaderState.update { st ->
                        st.copy(
                            errorText = draft?.warningMessage?.takeIf { w -> w.isNotBlank() }
                                ?: "No se detectaron capítulos automáticamente en esa URL. Puedes probar otra página o buscar en Google.",
                            phase = AutoMangaPhase.FAILED,
                            statusText = ""
                        )
                    }
                    return@launch
                }

                val curCanon = WebSeriesCrawler.normalizeChapterUrl(cleanUrl).ifBlank { cleanUrl }
                val matchedIdx = draft.chapters.indexOfFirst {
                    it.canonicalUrl == curCanon ||
                        WebSeriesCrawler.normalizeChapterUrl(it.url) == curCanon
                }
                val matchedKey = if (matchedIdx >= 0) draft.chapters[matchedIdx].canonicalUrl else null
                val defaultSelected = if (matchedIdx >= 0) {
                    draft.chapters.drop(matchedIdx).filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
                } else {
                    draft.chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
                }
                _autoMangaDownloaderState.update { st ->
                    st.copy(
                        discoveredDraft = draft,
                        orderedChapters = draft.chapters,
                        title = draft.seriesTitle.ifBlank { "Manga Web" },
                        author = draft.author.ifBlank { draft.siteName },
                        selectedKeys = defaultSelected,
                        currentChapterMatchedCanonicalUrl = matchedKey,
                        chapterFilterQuery = "",
                        reverseOrder = false,
                        rangeFrom = if (matchedIdx >= 0) (matchedIdx + 1).toString() else "1",
                        rangeTo = draft.chapters.size.toString(),
                        phase = AutoMangaPhase.SELECTING,
                        statusText = "",
                        errorText = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_manga_pipeline", "DISCOVER", t)
                _autoMangaDownloaderState.update { st ->
                    st.copy(
                        errorText = t.message?.takeIf { m -> m.isNotBlank() } ?: cat.userMessage,
                        phase = AutoMangaPhase.FAILED,
                        statusText = ""
                    )
                }
            }
        }
    }

    fun resolveAutoMangaWithManualPage(rawMangaUrl: String, rawManualPageUrl: String) {
        val manualClean = WebSeriesCrawler.normalizeMangaInputUrl(rawManualPageUrl)
        if (manualClean.isBlank() || (!manualClean.startsWith("http://", true) && !manualClean.startsWith("https://", true))) {
            _autoMangaDownloaderState.update {
                it.copy(errorText = "Introduce el enlace completo de la página alternativa (https://...)")
            }
            return
        }
        val adGuard = settings.value.adGuardDnsEnabled
        autoMangaResolveJob?.cancel()
        _autoMangaDownloaderState.update {
            it.copy(
                inputUrl = rawMangaUrl,
                manualMangaPageUrl = manualClean,
                errorText = null,
                phase = AutoMangaPhase.ANALYZING,
                statusText = "Buscando manga en página alternativa…"
            )
        }
        autoMangaResolveJob = viewModelScope.launch {
            try {
                val draft = WebSeriesCrawler.resolveMangaWithManualPage(
                    context = getApplication(),
                    rawMangaUrlOrTitle = rawMangaUrl,
                    rawManualPageUrl = manualClean,
                    adGuardEnabled = adGuard,
                    onStatus = { detail ->
                        _autoMangaDownloaderState.update { st -> st.copy(statusText = detail) }
                    }
                )?.copy(suggestedType = CrawlTargetType.MANGA)

                if (draft == null || draft.chapters.isEmpty()) {
                    _autoMangaDownloaderState.update { st ->
                        st.copy(
                            errorText = draft?.warningMessage?.takeIf { w -> w.isNotBlank() }
                                ?: "No se encontraron capítulos en esa página alternativa.",
                            phase = AutoMangaPhase.FAILED,
                            statusText = ""
                        )
                    }
                    return@launch
                }

                _autoMangaDownloaderState.update { st ->
                    st.copy(
                        discoveredDraft = draft,
                        orderedChapters = draft.chapters,
                        title = draft.seriesTitle.ifBlank { "Manga Web" },
                        author = draft.author.ifBlank { draft.siteName },
                        selectedKeys = draft.chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet(),
                        chapterFilterQuery = "",
                        reverseOrder = false,
                        rangeFrom = "1",
                        rangeTo = draft.chapters.size.toString(),
                        phase = AutoMangaPhase.SELECTING,
                        statusText = "",
                        errorText = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_manga_pipeline", "MANUAL_PAGE", t)
                _autoMangaDownloaderState.update { st ->
                    st.copy(
                        errorText = t.message?.takeIf { m -> m.isNotBlank() } ?: cat.userMessage,
                        phase = AutoMangaPhase.FAILED,
                        statusText = ""
                    )
                }
            }
        }
    }

    fun loadMoreAutoMangaChapters(nextUrl: String) {
        val curDraft = _autoMangaDownloaderState.value.discoveredDraft ?: return
        if (_autoMangaDownloaderState.value.isLoadingMorePages) return
        val adGuard = settings.value.adGuardDnsEnabled
        _autoMangaDownloaderState.update { it.copy(isLoadingMorePages = true) }
        viewModelScope.launch {
            runCatching {
                WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
                    context = getApplication(),
                    url = nextUrl,
                    adGuardEnabled = adGuard
                )
            }.onSuccess { nextDraft ->
                _autoMangaDownloaderState.update { st ->
                    val latest = st.discoveredDraft ?: return@update st.copy(isLoadingMorePages = false)
                    if (nextDraft != null && nextDraft.chapters.isNotEmpty()) {
                        val existingUrls = latest.chapters.map { it.canonicalUrl }.toHashSet()
                        val fresh = nextDraft.chapters.filter { it.canonicalUrl !in existingUrls }
                        val merged = (latest.chapters + fresh).mapIndexed { idx, ch ->
                            ch.copy(index = idx + 1, discoveryOrder = idx + 1)
                        }
                        val currentOrdered = st.orderedChapters.ifEmpty { latest.chapters }
                        val existingOrderedUrls = currentOrdered.map { it.canonicalUrl }.toHashSet()
                        val orderedMerged = currentOrdered + fresh
                            .filter { it.canonicalUrl !in existingOrderedUrls }
                            .mapIndexed { idx, ch -> ch.copy(index = currentOrdered.size + idx + 1, discoveryOrder = currentOrdered.size + idx + 1) }
                        st.copy(
                            discoveredDraft = latest.copy(
                                chapters = merged,
                                nextPageUrl = nextDraft.nextPageUrl?.takeIf { it != nextUrl }
                            ),
                            orderedChapters = orderedMerged,
                            selectedKeys = st.selectedKeys + fresh.filter { !it.isLocked }.map { it.canonicalUrl },
                            rangeTo = merged.size.toString(),
                            isLoadingMorePages = false
                        )
                    } else {
                        st.copy(
                            discoveredDraft = latest.copy(nextPageUrl = null),
                            isLoadingMorePages = false
                        )
                    }
                }
            }.onFailure {
                _autoMangaDownloaderState.update {
                    it.copy(
                        errorText = "No se pudo cargar la página siguiente de capítulos.",
                        isLoadingMorePages = false
                    )
                }
            }
        }
    }

    fun openLibraryTranslate(mangaId: String) {
        _uiState.update {
            it.copy(
                selectedDetailsMangaId = null,
                translateTargetMangaId = mangaId,
                autoOpenTranslatePortalNonce = 0L,
                autoOpenTranslateProvider = null,
                autoOpenTranslateTargetLang = null
            )
        }
    }

    fun openDirectLibraryTranslationPortal(
        mangaId: String,
        provider: DocumentTranslationProvider,
        targetLang: String
    ) {
        val cleanLang = targetLang.takeIf { it.isNotBlank() && it != "auto" } ?: "es"
        updateSettings { st ->
            st.copy(
                translatorProviderId = provider.id,
                webTranslationTargetLang = cleanLang
            )
        }
        _uiState.update {
            it.copy(
                selectedDetailsMangaId = null,
                translateTargetMangaId = mangaId,
                autoOpenTranslatePortalNonce = System.currentTimeMillis(),
                autoOpenTranslateProvider = provider,
                autoOpenTranslateTargetLang = cleanLang
            )
        }
    }

    fun openWordBridgeCloudPortal() {
        _uiState.update { it.copy(showWordBridgeCloudPortal = true) }
    }

    fun dismissWordBridgeCloudPortal() {
        _uiState.update { it.copy(showWordBridgeCloudPortal = false) }
    }

    fun consumeAutoOpenTranslatePortal() {
        _uiState.update {
            it.copy(
                autoOpenTranslatePortalNonce = 0L,
                autoOpenTranslateProvider = null,
                autoOpenTranslateTargetLang = null
            )
        }
    }

    fun importExternalBookForTranslation(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val (name, _) = FileParserService.queryUriDisplayNameAndSize(ctx, uri)
            val fmt = FileParserService.getFormatFromFilename(name)
            if (!fmt.isTextOrPdfBook) {
                showSnackbar("Selecciona un archivo de libro compatible (EPUB, PDF, DOCX, DOC, ODT, FB2, HTML, TXT, MD o RTF) para traducir.")
                return@launch
            }
            val res = runCatching {
                repository.importFromUri(uri, StorageType.INTERNAL, null)
            }
            val imported = res.getOrNull()
            if (imported != null) {
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        selectedDetailsMangaId = null,
                        translateTargetMangaId = imported.id,
                        autoOpenTranslatePortalNonce = 0L
                    )
                }
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "No se pudo abrir el libro seleccionado.")
            }
        }
    }

    fun dismissLibraryTranslate() {
        _uiState.update {
            it.copy(
                translateTargetMangaId = null,
                autoOpenTranslatePortalNonce = 0L,
                autoOpenTranslateProvider = null,
                autoOpenTranslateTargetLang = null
            )
        }
    }

    fun onTranslatedMangaSaved(created: MangaItem, openAfter: Boolean) {
        refreshStorageStats()
        _uiState.update {
            it.copy(
                translateTargetMangaId = if (openAfter) null else it.translateTargetMangaId,
                activeReaderManga = if (openAfter) created else it.activeReaderManga,
                readerStartPage = if (openAfter) 1 else it.readerStartPage,
                isReaderMinimized = if (openAfter) false else it.isReaderMinimized,
                snackbarMessage = "Traducción guardada: \"${created.title}\""
            )
        }
    }

    fun notifyAutoNovelOriginalSaved(item: MangaItem) {
        refreshStorageStats()
        showSnackbar("EPUB original guardado: \"${item.title}\"")
    }

    fun notifyAutoNovelTranslatedCreated(item: MangaItem) {
        refreshStorageStats()
        showSnackbar("EPUB traducido guardado: \"${item.title}\"")
    }

    fun fallbackKuroChunkTranslateNovel(acq: NovelEpubAcquisitionResult, targetLang: String) {
        val workDirTitle = "${acq.title} ($targetLang)"
        _autoNovelDownloaderState.update { it.copy(isOpen = false) }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            val curSettings = settings.value
            val prov = DocumentTranslationProvider.fromId(curSettings.translatorProviderId)
            runCatching {
                val res = DocumentWebTranslatorEngine.translateEpubInvisible(
                    context = getApplication(),
                    sourceEpub = acq.epubFile,
                    outputTitle = workDirTitle,
                    author = acq.author,
                    summary = acq.summary,
                    sourceLang = "auto",
                    targetLang = targetLang,
                    provider = prov,
                    adGuardEnabled = curSettings.adGuardDnsEnabled,
                    onStatus = { msg, done, tot ->
                        _uiState.update { st ->
                            st.copy(
                                translationProgress = TranslationProgress(
                                    currentChapter = done.coerceAtLeast(1),
                                    totalChapters = tot.coerceAtLeast(1),
                                    currentChunk = done.coerceAtLeast(1),
                                    totalChunks = tot.coerceAtLeast(1),
                                    chapterTitle = msg
                                )
                            )
                        }
                    }
                )
                repository.createNovelEpubFromWeb(
                    title = workDirTitle,
                    author = res.author,
                    summary = res.summary,
                    sourceUrl = "",
                    seriesId = null,
                    chapters = res.chapters
                )
            }.onSuccess { created ->
                refreshStorageStats()
                offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        translationProgress = null,
                        snackbarMessage = "Traducción de respaldo completada: \"${created.title}\"",
                        activeReaderManga = created,
                        readerStartPage = 1,
                        isReaderMinimized = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        translationProgress = null,
                        snackbarMessage = err.message ?: "Error en traducción de respaldo"
                    )
                }
            }
        }
    }

    // Book & Manga Reading Profiles + Notes / Bookmarks / Reading Time Stats
    fun applyBookProfile(profile: BookReadingProfile) {
        updateSettings { st ->
            st.copy(
                keepScreenAwake = profile.keepScreenAwake,
                readerSettings = st.readerSettings.copy(
                    activeBookProfileId = profile.id,
                    epubTheme = profile.theme,
                    epubFontSize = profile.fontSize,
                    epubFontWeight = profile.fontWeight,
                    epubLineHeight = profile.lineHeight,
                    epubParagraphSpacing = profile.paragraphSpacing,
                    epubMarginDp = profile.marginDp,
                    epubTextIndentEm = profile.textIndentEm,
                    epubTextAlign = profile.textAlign,
                    epubMaxWidthDp = profile.maxWidthDp,
                    epubFontFamily = profile.fontFamily,
                    epubCustomFontPath = profile.customFontPath ?: st.readerSettings.epubCustomFontPath,
                    epubPaginatedMode = profile.paginatedMode,
                    epubAutoScrollSpeed = profile.autoScrollSpeed,
                    epubCustomBgHex = profile.customBgHex,
                    epubCustomTextHex = profile.customTextHex
                )
            )
        }
        showSnackbar("Perfil de libro \"${profile.name}\" aplicado")
    }

    fun saveCustomBookProfile(name: String) {
        val clean = name.trim().ifBlank { "Mi perfil libro" }
        val stNow = settings.value
        val rs = stNow.readerSettings
        val profile = BookReadingProfile(
            id = "bp_custom_${System.currentTimeMillis()}",
            name = clean,
            isBuiltIn = false,
            fontSize = rs.epubFontSize,
            fontWeight = rs.epubFontWeight,
            lineHeight = rs.epubLineHeight,
            paragraphSpacing = rs.epubParagraphSpacing,
            marginDp = rs.epubMarginDp,
            textAlign = rs.epubTextAlign,
            textIndentEm = rs.epubTextIndentEm,
            maxWidthDp = rs.epubMaxWidthDp,
            fontFamily = rs.epubFontFamily,
            customFontPath = rs.epubCustomFontPath,
            theme = rs.epubTheme,
            customBgHex = rs.epubCustomBgHex,
            customTextHex = rs.epubCustomTextHex,
            paginatedMode = rs.epubPaginatedMode,
            autoScrollSpeed = rs.epubAutoScrollSpeed,
            keepScreenAwake = stNow.keepScreenAwake
        )
        updateSettings { st ->
            st.copy(
                bookProfiles = st.bookProfiles + profile,
                readerSettings = st.readerSettings.copy(activeBookProfileId = profile.id)
            )
        }
        showSnackbar("Perfil \"$clean\" guardado")
    }

    fun deleteCustomBookProfile(id: String) {
        updateSettings { st ->
            st.copy(
                bookProfiles = st.bookProfiles.filterNot { p -> p.id == id && !p.isBuiltIn }
            )
        }
    }

    fun applyMangaProfile(profile: MangaReadingProfile) {
        updateReaderSettings { rs ->
            val cascadeOnly = profile.readingDirection == ReadingDirection.WEBTOON
            rs.copy(
                activeMangaProfileId = profile.id,
                readingDirection = profile.readingDirection,
                scaleMode = profile.scaleMode,
                isDoubleSpread = profile.isDoubleSpread,
                backgroundColor = profile.backgroundColor,
                mangaCustomBgHex = profile.customBgHex,
                mangaPageGapDp = profile.pageGapDp,
                brightness = profile.brightness,
                invertColors = profile.invertColors,
                autoPageAdvanceSeconds = profile.autoPageAdvanceSeconds,
                cascadeAutoScrollSpeed = profile.cascadeAutoScrollSpeed,
                orientationLock = profile.orientationLock,
                cascadeAutoScrollEnabled = if (cascadeOnly) rs.cascadeAutoScrollEnabled else false
            )
        }
        showSnackbar("Perfil de manga \"${profile.name}\" aplicado")
    }

    fun saveCustomMangaProfile(name: String) {
        val clean = name.trim().ifBlank { "Mi perfil manga" }
        val rs = settings.value.readerSettings
        val profile = MangaReadingProfile(
            id = "mp_custom_${System.currentTimeMillis()}",
            name = clean,
            isBuiltIn = false,
            readingDirection = rs.readingDirection,
            scaleMode = rs.scaleMode,
            isDoubleSpread = rs.isDoubleSpread,
            backgroundColor = rs.backgroundColor,
            customBgHex = rs.mangaCustomBgHex,
            pageGapDp = rs.mangaPageGapDp,
            brightness = rs.brightness,
            invertColors = rs.invertColors,
            autoPageAdvanceSeconds = rs.autoPageAdvanceSeconds,
            cascadeAutoScrollSpeed = rs.cascadeAutoScrollSpeed,
            orientationLock = rs.orientationLock
        )
        updateSettings { st ->
            st.copy(
                mangaProfiles = st.mangaProfiles + profile,
                readerSettings = st.readerSettings.copy(activeMangaProfileId = profile.id)
            )
        }
        showSnackbar("Perfil \"$clean\" guardado")
    }

    fun deleteCustomMangaProfile(id: String) {
        updateSettings { st ->
            st.copy(
                mangaProfiles = st.mangaProfiles.filterNot { p -> p.id == id && !p.isBuiltIn }
            )
        }
    }

    fun addBookBookmark(mangaId: String, chapterIndex: Int, chapterTitle: String, label: String) {
        bookNotesStore.addBookmark(mangaId, chapterIndex, chapterTitle, 0f, label)
        showSnackbar("Marcador guardado en $chapterTitle")
    }

    fun deleteBookBookmark(id: String) = bookNotesStore.removeBookmark(id)

    fun addBookNote(mangaId: String, chapterIndex: Int, chapterTitle: String, excerpt: String, note: String) {
        bookNotesStore.addNote(mangaId, chapterIndex, chapterTitle, excerpt, note)
        showSnackbar("Nota guardada")
    }

    fun deleteBookNote(id: String) = bookNotesStore.deleteNote(id)

    fun recordBookReadingSeconds(mangaId: String, deltaSeconds: Long) {
        bookNotesStore.recordReadingSeconds(mangaId, deltaSeconds)
    }

    // Video Library Actions
    fun importVideos(uris: List<Uri>, mode: VideoStorageMode, folderId: String?) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = videoLibraryManager.importVideos(uris, mode, folderId)
            if (added.isNotEmpty()) {
                refreshStorageStats()
                showSnackbar("${added.size} vídeo(s) importado(s)")
                if (settings.value.autoOptimizeVideoStorage) {
                    added.forEach { maybeAutoOptimizeVideoInBackground(it) }
                }
            } else {
                showSnackbar("No se pudieron importar los vídeos seleccionados")
            }
        }
    }

    fun playVideo(video: VideoItem) {
        _uiState.update { it.copy(activeVideo = video, activePrivateItemId = null) }
    }

    fun closeVideoPlayer() {
        val wasPrivate = _uiState.value.activePrivateItemId != null
        if (wasPrivate) {
            privateVaultManager.cleanupTempOpenFiles()
        }
        _uiState.update { it.copy(activeVideo = null, activePrivateItemId = null) }
    }

    fun saveVideoPosition(videoId: String, posMs: Long, durMs: Long) {
        if (_uiState.value.activePrivateItemId != null) {
            privateVaultManager.updateItemProgress(videoId, lastPosMs = posMs)
        } else {
            videoLibraryManager.updatePlaybackPosition(videoId, posMs, durMs)
        }
    }

    fun attachVideoSubtitle(videoId: String, subUri: Uri) {
        if (_uiState.value.activePrivateItemId == null) {
            videoLibraryManager.attachExternalSubtitle(videoId, subUri)
            showSnackbar("Subtítulos asociados al vídeo")
        }
    }

    fun createVideoFolder(name: String) {
        videoLibraryManager.createFolder(name)
        showSnackbar("Carpeta de vídeos creada")
    }

    fun deleteVideoFolder(folderId: String) {
        videoLibraryManager.deleteFolder(folderId)
        showSnackbar("Carpeta eliminada")
    }

    fun renameVideo(videoId: String, newTitle: String) {
        videoLibraryManager.renameVideo(videoId, newTitle)
    }

    fun moveVideosToFolder(videoIds: Set<String>, folderId: String?) {
        videoLibraryManager.moveVideosToFolder(videoIds, folderId)
        showSnackbar("Vídeo(s) movido(s)")
    }

    fun deleteVideos(videoIds: Set<String>) {
        viewModelScope.launch {
            videoLibraryManager.deleteVideos(videoIds)
            refreshStorageStats()
            showSnackbar("${videoIds.size} vídeo(s) eliminado(s)")
        }
    }

    fun totalVideoInternalBytes(): Long = videoLibraryManager.totalInternalBytes()

    // Online & Web Page Video Downloader Actions
    fun openVideoUrlDownloader(initialUrl: String = "", folderId: String? = null) {
        val current = _videoDownloaderState.value
        if (current.isDownloading || current.isResolving || current.isPaused) {
            _videoDownloaderState.update { it.copy(isOpen = true) }
            return
        }
        _videoDownloaderState.value = VideoDownloaderUiState(
            isOpen = true,
            mode = VideoDownloaderEntryMode.URL_SERVICE,
            mediaMode = ExternalDownloaderMediaMode.AUTO_VIDEO,
            inputUrl = initialUrl,
            targetFolderId = folderId
        )
    }

    fun openMusicUrlDownloader(initialUrl: String = "") {
        val current = _videoDownloaderState.value
        if (current.isDownloading || current.isResolving || current.isPaused) {
            _videoDownloaderState.update { it.copy(isOpen = true) }
            return
        }
        _videoDownloaderState.value = VideoDownloaderUiState(
            isOpen = true,
            mode = VideoDownloaderEntryMode.URL_SERVICE,
            mediaMode = ExternalDownloaderMediaMode.MUSIC_AND_PLAYLISTS,
            inputUrl = initialUrl
        )
    }

    fun toggleExternalMusicTrack(trackId: String) {
        _videoDownloaderState.update { st ->
            val next = if (trackId in st.selectedMusicTrackIds) {
                st.selectedMusicTrackIds - trackId
            } else {
                st.selectedMusicTrackIds + trackId
            }
            st.copy(selectedMusicTrackIds = next, downloadError = null, completedMusicSummary = null)
        }
    }

    fun selectAllExternalMusicTracks(selectAll: Boolean) {
        _videoDownloaderState.update { st ->
            val allIds = if (selectAll) {
                st.musicCollection?.tracks?.map { it.id }?.toSet().orEmpty()
            } else {
                emptySet()
            }
            st.copy(selectedMusicTrackIds = allIds, downloadError = null, completedMusicSummary = null)
        }
    }

    fun selectExternalAudioFormat(format: ExternalAudioFormat) {
        _videoDownloaderState.update {
            it.copy(selectedAudioFormat = format, downloadError = null, completedMusicSummary = null)
        }
    }

    fun updateExternalMusicFolderName(name: String) {
        _videoDownloaderState.update { it.copy(musicFolderName = name) }
    }

    fun openWebVideoDownloader(
        pageUrl: String,
        pageTitle: String,
        detectedVideos: List<DetectedWebVideoItem>,
        folderId: String? = null
    ) {
        val current = _videoDownloaderState.value
        if (current.isDownloading || current.isResolving || current.isPaused) {
            _videoDownloaderState.update { it.copy(isOpen = true) }
            return
        }
        val firstVid = detectedVideos.firstOrNull()
        val firstOpt = firstVid?.options?.firstOrNull()
        val hasTelegramEngine = detectedVideos.any { vid ->
            vid.options.any { it.downloadUrl.startsWith("${TelegramWebVideoEngine.SCHEME}://", ignoreCase = true) }
        }
        _videoDownloaderState.value = VideoDownloaderUiState(
            isOpen = true,
            mode = VideoDownloaderEntryMode.WEB_PAGE_CAPTURE,
            inputUrl = pageUrl,
            pageTitle = pageTitle,
            serviceUsed = when {
                hasTelegramEngine -> "Motor Telegram Web Kuro"
                detectedVideos.isNotEmpty() -> "Escáner Web Kuro"
                else -> ""
            },
            detectedVideos = detectedVideos,
            selectedVideoId = firstVid?.id,
            selectedOptionId = firstOpt?.id,
            targetFolderId = folderId
        )
    }

    fun dismissVideoDownloader() {
        _videoDownloaderState.update { it.copy(isOpen = false) }
    }

    fun cancelVideoResolveJob() {
        videoResolveJob?.cancel()
        _videoDownloaderState.update {
            it.copy(
                isResolving = false,
                resolveStatusText = "",
                resolveError = "Análisis cancelado."
            )
        }
    }

    fun updateVideoDownloaderUrl(url: String) {
        _videoDownloaderState.update { it.copy(inputUrl = url, resolveError = null) }
    }

    fun updateManualDownloaderPageUrl(url: String) {
        _videoDownloaderState.update { it.copy(manualDownloaderPageUrl = url, resolveError = null) }
    }

    fun openWebSearchForVideoUrl(rawVideoUrl: String) {
        val searchUrl = DynamicWebSearchVideoDownloader.buildWebSearchUrlForVideoUrl(
            rawVideoUrl = rawVideoUrl,
            searchEngine = "google"
        )
        val hasVideoLink = OnlineVideoDownloaderService.normalizeInputUrl(rawVideoUrl).isNotBlank()
        dismissVideoDownloader()
        openWebUrl(searchUrl)
        navigateToTab(NavTab.WEB)
        if (hasVideoLink) {
            showSnackbar("Enlace copiado · Elige una página en Google para descargar el vídeo")
        }
    }

    fun resolveVideoDownloaderWithManualPage(rawVideoUrl: String, rawDownloaderPageUrl: String) {
        if (_videoDownloaderState.value.isDownloading) return
        videoResolveJob?.cancel()
        val adGuard = settings.value.adGuardDnsEnabled
        _videoDownloaderState.update {
            it.copy(
                inputUrl = rawVideoUrl,
                manualDownloaderPageUrl = rawDownloaderPageUrl,
                isResolving = true,
                resolveStatusText = "Conectando con la página manual…",
                resolveError = null,
                downloadError = null,
                completedVideo = null,
                completedDeviceLocation = null,
                completedDeviceUri = null,
                completedFilename = null
            )
        }
        videoResolveJob = viewModelScope.launch {
            val res = try {
                OnlineVideoDownloaderService.resolveWithManualPage(
                    context = getApplication(),
                    rawVideoUrl = rawVideoUrl,
                    rawDownloaderPageUrl = rawDownloaderPageUrl,
                    adGuardEnabled = adGuard,
                    onStatus = { msg ->
                        _videoDownloaderState.update { st -> st.copy(resolveStatusText = msg) }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
            res.onSuccess { resolved ->
                val firstVid = resolved.videos.firstOrNull()
                val firstOpt = firstVid?.options?.firstOrNull()
                _videoDownloaderState.update { st ->
                    st.copy(
                        isResolving = false,
                        resolveStatusText = "",
                        resolveError = null,
                        pageTitle = resolved.title.ifBlank { st.pageTitle },
                        serviceUsed = resolved.serviceUsed,
                        detectedVideos = resolved.videos,
                        selectedVideoId = firstVid?.id,
                        selectedOptionId = firstOpt?.id
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _videoDownloaderState.update { st ->
                    st.copy(
                        isResolving = false,
                        resolveStatusText = "",
                        resolveError = err.message ?: "No se pudo extraer el vídeo con esa página."
                    )
                }
            }
        }
    }

    fun selectVideoDownloaderItem(videoId: String) {
        _videoDownloaderState.update { st ->
            val vid = st.detectedVideos.firstOrNull { it.id == videoId }
            st.copy(
                selectedVideoId = videoId,
                selectedOptionId = vid?.options?.firstOrNull()?.id,
                downloadError = null,
                completedVideo = null,
                completedDeviceLocation = null,
                completedDeviceUri = null,
                completedFilename = null
            )
        }
    }

    fun selectVideoDownloaderQuality(optionId: String) {
        _videoDownloaderState.update {
            it.copy(
                selectedOptionId = optionId,
                downloadError = null,
                completedVideo = null,
                completedDeviceLocation = null,
                completedDeviceUri = null,
                completedFilename = null
            )
        }
    }

    fun selectVideoDownloaderFolder(folderId: String?) {
        _videoDownloaderState.update { it.copy(targetFolderId = folderId) }
    }

    fun selectVideoDownloaderDestination(destination: ExternalDownloadDestination) {
        _videoDownloaderState.update { it.copy(destination = destination) }
    }

    fun resolveVideoDownloaderUrl(rawUrl: String) {
        if (_videoDownloaderState.value.isDownloading) return
        videoResolveJob?.cancel()
        val adGuard = settings.value.adGuardDnsEnabled
        val forceMusic = _videoDownloaderState.value.mediaMode == ExternalDownloaderMediaMode.MUSIC_AND_PLAYLISTS
        val looksLikeMusic = ExternalMusicLinkResolver.isLikelyMusicOrPlaylistUrl(rawUrl, forceMusicMode = forceMusic)
        _videoDownloaderState.update {
            it.copy(
                inputUrl = rawUrl,
                isResolving = true,
                resolveStatusText = if (looksLikeMusic) "Analizando enlace musical…" else "Conectando con servicios en línea…",
                resolveError = null,
                downloadError = null,
                detectedVideos = emptyList(),
                selectedVideoId = null,
                selectedOptionId = null,
                musicCollection = null,
                selectedMusicTrackIds = emptySet(),
                completedVideo = null,
                completedDeviceLocation = null,
                completedDeviceUri = null,
                completedFilename = null,
                completedMusicSummary = null
            )
        }
        videoResolveJob = viewModelScope.launch {
            if (looksLikeMusic) {
                val musicRes = try {
                    ExternalMusicLinkResolver.resolveExternalMusicLink(
                        context = getApplication(),
                        rawInputUrl = rawUrl,
                        innertubeService = kuroMusicInnertube,
                        onStatus = { msg ->
                            _videoDownloaderState.update { st -> st.copy(resolveStatusText = msg) }
                        }
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Result.failure(t)
                }
                val col = musicRes.getOrNull()
                if (col != null && col.tracks.isNotEmpty()) {
                    _videoDownloaderState.update { st ->
                        st.copy(
                            isResolving = false,
                            resolveStatusText = "",
                            resolveError = null,
                            pageTitle = col.title.ifBlank { st.pageTitle },
                            serviceUsed = col.platformLabel,
                            musicCollection = col,
                            selectedMusicTrackIds = col.tracks.map { it.id }.toSet(),
                            musicFolderName = col.title
                        )
                    }
                    return@launch
                }
                if (forceMusic) {
                    _videoDownloaderState.update { st ->
                        st.copy(
                            isResolving = false,
                            resolveStatusText = "",
                            resolveError = musicRes.exceptionOrNull()?.message
                                ?: "No se pudieron obtener canciones desde este enlace."
                        )
                    }
                    return@launch
                }
            }

            val res = try {
                OnlineVideoDownloaderService.resolveVideoUrl(
                    context = getApplication(),
                    rawInputUrl = rawUrl,
                    adGuardEnabled = adGuard,
                    onStatus = { msg ->
                        _videoDownloaderState.update { st -> st.copy(resolveStatusText = msg) }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
            res.onSuccess { resolved ->
                val firstVid = resolved.videos.firstOrNull()
                val firstOpt = firstVid?.options?.firstOrNull()
                _videoDownloaderState.update { st ->
                    st.copy(
                        isResolving = false,
                        resolveStatusText = "",
                        resolveError = null,
                        pageTitle = resolved.title.ifBlank { st.pageTitle },
                        serviceUsed = resolved.serviceUsed,
                        detectedVideos = resolved.videos,
                        selectedVideoId = firstVid?.id,
                        selectedOptionId = firstOpt?.id
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _videoDownloaderState.update { st ->
                    st.copy(
                        isResolving = false,
                        resolveStatusText = "",
                        resolveError = err.message ?: "No se pudo obtener el vídeo desde ese enlace."
                    )
                }
            }
        }
    }

    private data class VideoDownloadOutcome(
        val libraryItem: VideoItem?,
        val deviceLocation: String?,
        val deviceUri: String?,
        val finalFilename: String
    )

    fun startVideoOptionDownload(
        video: DetectedWebVideoItem,
        option: VideoQualityOption,
        customTitle: String,
        folderId: String?,
        destination: ExternalDownloadDestination,
        resumeStageFilePath: String? = null
    ) {
        if (_videoDownloaderState.value.isDownloading) return
        videoDownloadJob?.cancel()
        videoDownloadCancelled = false
        videoDownloadPaused = false
        val app = getApplication<Application>()
        val safeTitle = DeviceDownloadExporter.sanitizeFilename(
            customTitle.ifBlank { video.title }.ifBlank { "video_kuro" },
            fallback = "video_kuro"
        )
        val isTelegramLiveOption = TelegramWebVideoEngine.isTelegramSchemeUrl(option.downloadUrl)
        val pauseSupported = !option.preferYtdlpDownload && !option.isDashMuxedPair && !isTelegramLiveOption
        val ext = when {
            option.isDashMuxedPair -> "mp4"
            option.isAudioOnly && option.mimeType.contains("webm", true) -> "webm"
            option.isAudioOnly -> "m4a"
            else -> option.ext.ifBlank { "mp4" }
        }
        val notifTitle = customTitle.ifBlank { video.title }.ifBlank { "Descargando vídeo" }
        val initialConns = when {
            isTelegramLiveOption -> 1
            option.preferYtdlpDownload -> 4
            option.id.startsWith("yt_") && option.isDashMuxedPair -> 4
            option.id.startsWith("yt_") -> 3
            option.isDashMuxedPair -> HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS + 4
            option.isHls -> HighSpeedDownloadEngine.DEFAULT_HLS_CONCURRENCY
            else -> HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS
        }
        val initialStatus = when {
            resumeStageFilePath != null -> "Reanudando descarga…"
            isTelegramLiveOption -> "Conectando con Telegram Web…"
            option.preferYtdlpDownload -> "Conectando con motor avanzado (yt-dlp)…"
            option.isDashMuxedPair -> "Conectando flujos de vídeo y audio…"
            option.isHls -> "Leyendo segmentos HLS…"
            else -> "Conectando con el servidor…"
        }

        if (resumeStageFilePath == null) {
            _videoDownloaderState.value.pausedStageFilePath?.let { oldPath ->
                val oldFile = File(oldPath)
                HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(oldFile)
                runCatching { oldFile.delete() }
            }
        }

        val currentDownloaded = if (resumeStageFilePath != null) _videoDownloaderState.value.downloadedBytes else 0L
        _videoDownloaderState.update {
            it.copy(
                destination = destination,
                isDownloading = true,
                isPaused = false,
                pausedStageFilePath = resumeStageFilePath,
                pausedVideo = video,
                pausedOption = option,
                pausedCustomTitle = customTitle,
                pausedFolderId = folderId,
                downloadedBytes = currentDownloaded,
                totalBytes = if (option.fileSizeBytes > 0L) option.fileSizeBytes else -1L,
                speedBytesPerSec = 0L,
                activeConnections = initialConns,
                isPauseSupported = pauseSupported,
                ytdlpPercent = null,
                downloadStatusText = initialStatus,
                downloadError = null,
                completedVideo = null,
                completedDeviceLocation = null,
                completedDeviceUri = null,
                completedFilename = null
            )
        }

        VideoDownloadForegroundService.onCancelRequested = {
            if (_videoDownloaderState.value.isDownloading) cancelVideoDownloaderJob()
            if (_externalWebDownloadState.value.isDownloading) cancelExternalWebBackgroundDownload()
        }
        VideoDownloadForegroundService.startOrUpdate(
            context = app,
            title = notifTitle,
            status = initialStatus,
            downloadedBytes = currentDownloaded,
            totalBytes = option.fileSizeBytes,
            speedBps = 0L,
            connections = initialConns
        )

        videoDownloadJob = viewModelScope.launch {
            val stageDir = File(app.filesDir, "kuro_videos/staging").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            val stageFile = if (!resumeStageFilePath.isNullOrBlank()) {
                File(resumeStageFilePath)
            } else {
                File(stageDir, "dl_$stamp.$ext")
            }
            currentVideoStageFile = stageFile
            var lastServiceNotifMs = System.currentTimeMillis()
            var lastUiEmitMs = 0L
            var finalUsedYtdlp = option.preferYtdlpDownload

            suspend fun runYtdlpDownload(statusLabel: String, targetOption: VideoQualityOption = option): FastDownloadResult {
                finalUsedYtdlp = true
                _videoDownloaderState.update { st ->
                    st.copy(
                        isPauseSupported = false,
                        ytdlpPercent = null,
                        speedBytesPerSec = 0L,
                        activeConnections = 1,
                        downloadStatusText = statusLabel
                    )
                }
                var bestSeenPct = 0f
                val effectiveYtdlpUrl = targetOption.ytdlpSourceUrl.ifBlank { video.sourcePageUrl }
                return YoutubeHybridExtractor.downloadWithYtdlp(
                    context = app,
                    videoUrl = effectiveYtdlpUrl,
                    formatSelector = targetOption.ytdlpFormatSelector,
                    destFile = stageFile,
                    isAudioOnly = targetOption.isAudioOnly,
                    isCancelled = { videoDownloadCancelled },
                    onProgress = { upd ->
                        val now = System.currentTimeMillis()
                        val isRetryReset = upd.percent == null && upd.downloadedBytes <= 0L && (
                            upd.stageText.startsWith("Reintentando") ||
                                upd.stageText.startsWith("Actualizando") ||
                                upd.stageText.startsWith("Iniciando")
                        )
                        if (isRetryReset) {
                            bestSeenPct = 0f
                        }
                        val msg = if (upd.stageText.isNotBlank()) "$statusLabel (${upd.stageText})" else statusLabel
                        val isMuxingStage = upd.stageText.contains("Combinando") ||
                            upd.stageText.contains("Finalizando") ||
                            upd.stageText.contains("Extrayendo")
                        val rawPct = upd.percent?.takeIf { it > 0f }
                        val effectivePct = when {
                            isRetryReset -> null
                            isMuxingStage -> maxOf(bestSeenPct, 99f).coerceAtMost(100f)
                            rawPct != null -> {
                                if (rawPct > bestSeenPct) bestSeenPct = rawPct
                                rawPct
                            }
                            bestSeenPct > 0f -> bestSeenPct
                            else -> null
                        }
                        val forceUi = isRetryReset || effectivePct == null || effectivePct >= 99.5f ||
                            (effectivePct > 0f && _videoDownloaderState.value.ytdlpPercent == null) ||
                            (upd.downloadedBytes > 0L && _videoDownloaderState.value.downloadedBytes == 0L)
                        if (forceUi || now - lastUiEmitMs >= 160L) {
                            lastUiEmitMs = now
                            _videoDownloaderState.update { st ->
                                val resolvedTotal = when {
                                    upd.totalBytes > 0L -> upd.totalBytes
                                    st.totalBytes > 0L -> st.totalBytes
                                    targetOption.fileSizeBytes > 0L -> targetOption.fileSizeBytes
                                    else -> -1L
                                }
                                val resolvedDone = when {
                                    isRetryReset -> 0L
                                    upd.downloadedBytes > 0L -> upd.downloadedBytes
                                    resolvedTotal > 0L && effectivePct != null ->
                                        ((effectivePct / 100f) * resolvedTotal).toLong().coerceIn(0L, resolvedTotal)
                                    else -> st.downloadedBytes
                                }
                                st.copy(
                                    ytdlpPercent = effectivePct,
                                    downloadedBytes = resolvedDone,
                                    totalBytes = resolvedTotal,
                                    speedBytesPerSec = if (isRetryReset) 0L else if (upd.speedBytesPerSec > 0L) upd.speedBytesPerSec else st.speedBytesPerSec,
                                    downloadStatusText = msg
                                )
                            }
                        }
                        if (now - lastServiceNotifMs >= 450L) {
                            lastServiceNotifMs = now
                            val currentSt = _videoDownloaderState.value
                            val notifTotal = when {
                                upd.totalBytes > 0L -> upd.totalBytes
                                currentSt.totalBytes > 0L -> currentSt.totalBytes
                                effectivePct != null -> 100L
                                else -> -1L
                            }
                            val notifDone = when {
                                upd.downloadedBytes > 0L -> upd.downloadedBytes
                                notifTotal > 0L && effectivePct != null ->
                                    ((effectivePct / 100f) * notifTotal).toLong().coerceIn(0L, notifTotal)
                                else -> 0L
                            }
                            VideoDownloadForegroundService.startOrUpdate(
                                context = app,
                                title = notifTitle,
                                status = msg,
                                downloadedBytes = notifDone,
                                totalBytes = notifTotal,
                                speedBps = upd.speedBytesPerSec,
                                connections = 1
                            )
                        }
                    }
                )
            }

            suspend fun runDashMuxedDownload(targetOption: VideoQualityOption = option): FastDownloadResult {
                val isWebmVideo = targetOption.mimeType.contains("webm", true) ||
                    targetOption.downloadUrl.contains("mime=video%2Fwebm", true) ||
                    targetOption.downloadUrl.contains("mime=video/webm", true)
                val videoTrackExt = if (isWebmVideo) "webm" else "mp4"
                val audioTrackExt = if (targetOption.auxiliaryAudioMimeType.contains("webm", true)) "webm" else "m4a"
                val stageVideoFile = File(stageDir, "dash_v_${stamp}.$videoTrackExt")
                val stageAudioFile = File(stageDir, "dash_a_${stamp}.$audioTrackExt")
                val vDone = AtomicLong(0L)
                val aDone = AtomicLong(0L)
                val initialVTotal = if (targetOption.fileSizeBytes > 0L && targetOption.auxiliaryAudioSizeBytes > 0L) {
                    (targetOption.fileSizeBytes - targetOption.auxiliaryAudioSizeBytes).coerceAtLeast(0L)
                } else {
                    targetOption.fileSizeBytes
                }
                val vTotal = AtomicLong(initialVTotal)
                val aTotal = AtomicLong(targetOption.auxiliaryAudioSizeBytes)
                val vSpeed = AtomicLong(0L)
                val aSpeed = AtomicLong(0L)
                val vConns = AtomicInteger(0)
                val aConns = AtomicInteger(0)

                fun emitDashProgress(force: Boolean = false) {
                    val now = System.currentTimeMillis()
                    val totDone = vDone.get() + aDone.get()
                    val vt = vTotal.get()
                    val at = aTotal.get()
                    val combinedTot = when {
                        vt > 0L && at > 0L -> vt + at
                        vt > 0L -> vt
                        at > 0L -> at
                        else -> -1L
                    }
                    val spd = vSpeed.get() + aSpeed.get()
                    val conns = (vConns.get() + aConns.get()).coerceAtLeast(1)
                    val activeStatus = if (totDone > 0L) "Descargando vídeo y audio…" else initialStatus
                    if (force || now - lastUiEmitMs >= 160L) {
                        lastUiEmitMs = now
                        _videoDownloaderState.update { st ->
                            st.copy(
                                ytdlpPercent = null,
                                downloadedBytes = totDone,
                                totalBytes = combinedTot,
                                speedBytesPerSec = spd,
                                activeConnections = conns,
                                downloadStatusText = activeStatus
                            )
                        }
                    }
                    if (now - lastServiceNotifMs >= 450L) {
                        lastServiceNotifMs = now
                        VideoDownloadForegroundService.startOrUpdate(
                            context = app,
                            title = notifTitle,
                            status = activeStatus,
                            downloadedBytes = totDone,
                            totalBytes = combinedTot,
                            speedBps = spd,
                            connections = conns
                        )
                    }
                }

                var shouldCleanupDashArtifacts = false
                return try {
                    val effectiveReferer = if (targetOption.id.startsWith("yt_")) {
                        targetOption.referer
                    } else {
                        targetOption.referer.ifBlank { video.sourcePageUrl }
                    }
                    val audioHeaders = targetOption.auxiliaryAudioHeaders.ifEmpty { targetOption.headers }
                    val isYoutubeOpt = targetOption.id.startsWith("yt_")
                    val dashMaxParallel = if (isYoutubeOpt) 1 else HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS
                    val ytSourceForRefresh = targetOption.ytdlpSourceUrl.ifBlank { video.sourcePageUrl }
                    val wantedHeight = Regex("""(\d{3,4})p""").find(targetOption.label)
                        ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val failedVideoUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
                    val failedAudioUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
                    val videoItag = targetOption.downloadUrl.substringAfter("itag=", "").substringBefore('&')
                        .takeIf { it.isNotBlank() && it.all(Char::isDigit) }
                    val audioItag = targetOption.auxiliaryAudioUrl.substringAfter("itag=", "").substringBefore('&')
                        .takeIf { it.isNotBlank() && it.all(Char::isDigit) }
                    val videoClen = targetOption.downloadUrl.substringAfter("clen=", "").substringBefore('&')
                        .toLongOrNull() ?: initialVTotal
                    val audioClen = targetOption.auxiliaryAudioUrl.substringAfter("clen=", "").substringBefore('&')
                        .toLongOrNull() ?: targetOption.auxiliaryAudioSizeBytes

                    val videoRefreshHook: (suspend (String, Long, Int) -> HighSpeedDownloadEngine.RefreshedStreamUrl?)? =
                        if (isYoutubeOpt && ytSourceForRefresh.startsWith("http")) {
                            { failedUrl, offset, _ ->
                                failedVideoUrls.add(failedUrl)
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        speedBytesPerSec = 0L,
                                        downloadStatusText = "Renovando enlace de YouTube (${(vDone.get() + aDone.get()) / (1024L * 1024L)} MB)…"
                                    )
                                }
                                YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSourceForRefresh,
                                    failedUrls = failedVideoUrls.toSet(),
                                    targetItag = videoItag,
                                    expectedClen = videoClen,
                                    wantedHeight = wantedHeight,
                                    isAudioTrack = false,
                                    byteOffset = offset
                                )
                            }
                        } else null

                    val audioRefreshHook: (suspend (String, Long, Int) -> HighSpeedDownloadEngine.RefreshedStreamUrl?)? =
                        if (isYoutubeOpt && ytSourceForRefresh.startsWith("http")) {
                            { failedUrl, offset, _ ->
                                failedAudioUrls.add(failedUrl)
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        speedBytesPerSec = 0L,
                                        downloadStatusText = "Renovando pista de audio (${(vDone.get() + aDone.get()) / (1024L * 1024L)} MB)…"
                                    )
                                }
                                YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSourceForRefresh,
                                    failedUrls = failedAudioUrls.toSet(),
                                    targetItag = audioItag,
                                    expectedClen = audioClen,
                                    wantedHeight = wantedHeight,
                                    isAudioTrack = true,
                                    byteOffset = offset
                                )
                            }
                        } else null

                    var activeVideoUrl = targetOption.downloadUrl
                    var activeVideoUa = targetOption.userAgent
                    var activeVideoRef = effectiveReferer
                    var activeVideoHdrs = targetOption.headers
                    var activeVideoCookies = targetOption.cookies

                    var activeAudioUrl = targetOption.auxiliaryAudioUrl
                    var activeAudioUa = targetOption.userAgent
                    var activeAudioRef = effectiveReferer
                    var activeAudioHdrs = audioHeaders
                    var activeAudioCookies = targetOption.cookies

                    var videoFinished = false
                    var audioFinished = false
                    val videoPartFile = File("${stageVideoFile.absolutePath}.kuro.part")
                    val audioPartFile = File("${stageAudioFile.absolutePath}.kuro.part")

                    var dashAttempt = 0
                    val maxDashAttempts = if (isYoutubeOpt) 6 else 3
                    var lastDashErr: Throwable? = null
                    while (dashAttempt < maxDashAttempts) {
                        dashAttempt++
                        try {
                            coroutineScope {
                                val videoDeferred = if (!videoFinished) {
                                    async {
                                        val res = HighSpeedDownloadEngine.downloadToFileFast(
                                            urlStr = activeVideoUrl,
                                            destFile = stageVideoFile,
                                            initialCookies = activeVideoCookies,
                                            userAgent = activeVideoUa,
                                            referer = activeVideoRef,
                                            extraHeaders = activeVideoHdrs,
                                            maxParallelSegments = dashMaxParallel,
                                            isCancelled = { videoDownloadCancelled },
                                            isPaused = { false },
                                            allowResumeFromPart = true,
                                            validateMediaPayload = false,
                                            onRefreshStreamUrl = videoRefreshHook,
                                            onProgress = { snap ->
                                                vDone.set(maxOf(vDone.get(), snap.downloadedBytes))
                                                if (snap.totalBytes > 0L) vTotal.set(snap.totalBytes)
                                                vSpeed.set(snap.speedBytesPerSec)
                                                vConns.set(snap.activeConnections)
                                                emitDashProgress(force = snap.downloadedBytes > 0L && _videoDownloaderState.value.downloadedBytes == 0L)
                                            }
                                        )
                                        videoFinished = true
                                        res
                                    }
                                } else null

                                val audioDeferred = if (!audioFinished) {
                                    async {
                                        val res = HighSpeedDownloadEngine.downloadToFileFast(
                                            urlStr = activeAudioUrl,
                                            destFile = stageAudioFile,
                                            initialCookies = activeAudioCookies,
                                            userAgent = activeAudioUa,
                                            referer = activeAudioRef,
                                            extraHeaders = activeAudioHdrs,
                                            maxParallelSegments = dashMaxParallel,
                                            isCancelled = { videoDownloadCancelled },
                                            isPaused = { false },
                                            allowResumeFromPart = true,
                                            validateMediaPayload = false,
                                            onRefreshStreamUrl = audioRefreshHook,
                                            onProgress = { snap ->
                                                aDone.set(maxOf(aDone.get(), snap.downloadedBytes))
                                                if (snap.totalBytes > 0L) aTotal.set(snap.totalBytes)
                                                aSpeed.set(snap.speedBytesPerSec)
                                                aConns.set(snap.activeConnections)
                                                emitDashProgress()
                                            }
                                        )
                                        audioFinished = true
                                        res
                                    }
                                } else null

                                videoDeferred?.await()
                                audioDeferred?.await()
                            }
                            lastDashErr = null
                            break
                        } catch (attemptErr: Throwable) {
                            if (attemptErr is DownloadPausedException || videoDownloadPaused ||
                                attemptErr is CancellationException || videoDownloadCancelled
                            ) {
                                throw attemptErr
                            }
                            lastDashErr = attemptErr
                            if (stageVideoFile.exists() && stageVideoFile.length() > 0L) {
                                videoFinished = true
                            }
                            if (stageAudioFile.exists() && stageAudioFile.length() > 0L) {
                                audioFinished = true
                            }
                            if (dashAttempt >= maxDashAttempts || !isYoutubeOpt || !ytSourceForRefresh.startsWith("http")) {
                                throw attemptErr
                            }
                            if (!videoFinished) {
                                failedVideoUrls.add(activeVideoUrl)
                                val curVOff = if (videoPartFile.exists()) videoPartFile.length() else 0L
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        speedBytesPerSec = 0L,
                                        downloadStatusText = "Continuando vídeo desde ${curVOff / (1024L * 1024L)} MB…"
                                    )
                                }
                                val freshV = YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSourceForRefresh,
                                    failedUrls = failedVideoUrls.toSet(),
                                    targetItag = videoItag,
                                    expectedClen = videoClen,
                                    wantedHeight = wantedHeight,
                                    isAudioTrack = false,
                                    byteOffset = curVOff
                                ) ?: YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSourceForRefresh,
                                    failedUrls = emptySet(),
                                    targetItag = videoItag,
                                    expectedClen = videoClen,
                                    wantedHeight = wantedHeight,
                                    isAudioTrack = false,
                                    byteOffset = curVOff
                                ) ?: throw attemptErr
                                activeVideoUrl = freshV.url
                                if (freshV.userAgent.isNotBlank()) activeVideoUa = freshV.userAgent
                                activeVideoRef = freshV.referer
                                if (freshV.headers.isNotEmpty()) activeVideoHdrs = freshV.headers
                                if (freshV.cookies.isNotBlank()) activeVideoCookies = freshV.cookies
                            }
                            if (!audioFinished) {
                                failedAudioUrls.add(activeAudioUrl)
                                val curAOff = if (audioPartFile.exists()) audioPartFile.length() else 0L
                                val freshA = YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSourceForRefresh,
                                    failedUrls = failedAudioUrls.toSet(),
                                    targetItag = audioItag,
                                    expectedClen = audioClen,
                                    wantedHeight = wantedHeight,
                                    isAudioTrack = true,
                                    byteOffset = curAOff
                                ) ?: YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSourceForRefresh,
                                    failedUrls = emptySet(),
                                    targetItag = audioItag,
                                    expectedClen = audioClen,
                                    wantedHeight = wantedHeight,
                                    isAudioTrack = true,
                                    byteOffset = curAOff
                                )
                                if (freshA != null) {
                                    activeAudioUrl = freshA.url
                                    if (freshA.userAgent.isNotBlank()) activeAudioUa = freshA.userAgent
                                    activeAudioRef = freshA.referer
                                    if (freshA.headers.isNotEmpty()) activeAudioHdrs = freshA.headers
                                    if (freshA.cookies.isNotBlank()) activeAudioCookies = freshA.cookies
                                }
                            }
                        }
                    }
                    if (lastDashErr != null) throw lastDashErr
                    emitDashProgress(force = true)

                    val muxStatus = "Combinando vídeo y audio en MP4…"
                    _videoDownloaderState.update { st ->
                        st.copy(
                            downloadStatusText = muxStatus,
                            speedBytesPerSec = 0L,
                            activeConnections = 1
                        )
                    }
                    VideoDownloadForegroundService.startOrUpdate(
                        context = app,
                        title = notifTitle,
                        status = muxStatus,
                        downloadedBytes = vDone.get() + aDone.get(),
                        totalBytes = vDone.get() + aDone.get(),
                        speedBps = 0L,
                        connections = 1
                    )
                    val muxedFile = DashMediaMuxer.muxVideoAndAudioToMp4(
                        context = app,
                        videoFile = stageVideoFile,
                        audioFile = stageAudioFile,
                        outputFile = stageFile,
                        isCancelled = { videoDownloadCancelled }
                    )
                    shouldCleanupDashArtifacts = true
                    val muxedExt = muxedFile.extension.ifBlank { "mp4" }
                    FastDownloadResult(
                        file = muxedFile,
                        filename = muxedFile.name,
                        mimeType = if (muxedExt.equals("webm", true)) "video/webm" else "video/mp4",
                        byteCount = muxedFile.length(),
                        usedMultiStream = true,
                        peakSpeedBytesPerSec = 0L
                    )
                } finally {
                    if (shouldCleanupDashArtifacts || videoDownloadCancelled) {
                        HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageVideoFile)
                        HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageAudioFile)
                        runCatching { stageVideoFile.delete() }
                        runCatching { stageAudioFile.delete() }
                    }
                }
            }

            suspend fun runSingleFastDownload(targetOption: VideoQualityOption = option): FastDownloadResult {
                val onFastProgress: (com.example.data.web.DownloadProgressSnapshot) -> Unit = { snap ->
                    val now = System.currentTimeMillis()
                    val isTerminal = snap.totalBytes > 0L && snap.downloadedBytes >= snap.totalBytes
                    val firstBytes = snap.downloadedBytes > 0L && _videoDownloaderState.value.downloadedBytes == 0L
                    val activeStatus = if (snap.downloadedBytes > 0L) {
                        when {
                            targetOption.isAudioOnly -> "Descargando audio…"
                            targetOption.isHls -> "Descargando segmentos HLS…"
                            else -> "Descargando vídeo…"
                        }
                    } else {
                        initialStatus
                    }
                    if (isTerminal || firstBytes || now - lastUiEmitMs >= 160L) {
                        lastUiEmitMs = now
                        _videoDownloaderState.update { st ->
                            st.copy(
                                ytdlpPercent = null,
                                downloadedBytes = snap.downloadedBytes,
                                totalBytes = snap.totalBytes,
                                speedBytesPerSec = snap.speedBytesPerSec,
                                activeConnections = snap.activeConnections,
                                downloadStatusText = activeStatus
                            )
                        }
                    }
                    if (now - lastServiceNotifMs >= 450L) {
                        lastServiceNotifMs = now
                        VideoDownloadForegroundService.startOrUpdate(
                            context = app,
                            title = notifTitle,
                            status = activeStatus,
                            downloadedBytes = snap.downloadedBytes,
                            totalBytes = snap.totalBytes,
                            speedBps = snap.speedBytesPerSec,
                            connections = snap.activeConnections
                        )
                    }
                }
                val singleReferer = if (targetOption.id.startsWith("yt_")) {
                    targetOption.referer
                } else {
                    targetOption.referer.ifBlank { video.sourcePageUrl }
                }
                return if (targetOption.isHls) {
                    HighSpeedDownloadEngine.downloadHlsToFileFast(
                        m3u8Url = targetOption.downloadUrl,
                        destFile = stageFile,
                        initialCookies = targetOption.cookies,
                        userAgent = targetOption.userAgent,
                        referer = singleReferer,
                        extraHeaders = targetOption.headers,
                        isCancelled = { videoDownloadCancelled },
                        isPaused = { videoDownloadPaused },
                        allowResumeFromPart = true,
                        validateMediaPayload = !targetOption.isAudioOnly,
                        onProgress = onFastProgress
                    )
                } else {
                    val isYoutubeSingle = targetOption.id.startsWith("yt_")
                    val singleMaxParallel = if (isYoutubeSingle) 1 else HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS
                    val ytSingleSrc = targetOption.ytdlpSourceUrl.ifBlank { video.sourcePageUrl }
                    val failedSingleUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
                    val singleItag = targetOption.downloadUrl.substringAfter("itag=", "").substringBefore('&')
                        .takeIf { it.isNotBlank() && it.all(Char::isDigit) }
                    val singleClen = targetOption.downloadUrl.substringAfter("clen=", "").substringBefore('&')
                        .toLongOrNull() ?: targetOption.fileSizeBytes
                    val singleHeight = Regex("""(\d{3,4})p""").find(targetOption.label)
                        ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val singleRefreshHook: (suspend (String, Long, Int) -> HighSpeedDownloadEngine.RefreshedStreamUrl?)? =
                        if (isYoutubeSingle && ytSingleSrc.startsWith("http")) {
                            { failedUrl, offset, _ ->
                                failedSingleUrls.add(failedUrl)
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        speedBytesPerSec = 0L,
                                        downloadStatusText = "Renovando enlace de YouTube (${offset / (1024L * 1024L)} MB)…"
                                    )
                                }
                                YoutubeHybridExtractor.resolveFreshYoutubeStreamUrl(
                                    context = app,
                                    cleanUrl = ytSingleSrc,
                                    failedUrls = failedSingleUrls.toSet(),
                                    targetItag = singleItag,
                                    expectedClen = singleClen,
                                    wantedHeight = singleHeight,
                                    isAudioTrack = targetOption.isAudioOnly,
                                    byteOffset = offset
                                )
                            }
                        } else null
                    HighSpeedDownloadEngine.downloadToFileFast(
                        urlStr = targetOption.downloadUrl,
                        destFile = stageFile,
                        initialCookies = targetOption.cookies,
                        userAgent = targetOption.userAgent,
                        referer = singleReferer,
                        extraHeaders = targetOption.headers,
                        maxParallelSegments = singleMaxParallel,
                        isCancelled = { videoDownloadCancelled },
                        isPaused = { videoDownloadPaused },
                        allowResumeFromPart = true,
                        validateMediaPayload = !targetOption.isAudioOnly,
                        onRefreshStreamUrl = singleRefreshHook,
                        onProgress = onFastProgress
                    )
                }
            }

            suspend fun executeOptionAttempt(targetOption: VideoQualityOption): FastDownloadResult {
                finalUsedYtdlp = false
                return if (TelegramWebVideoEngine.isTelegramSchemeUrl(targetOption.downloadUrl)) {
                    TelegramWebVideoEngine.downloadFromLiveWebView(
                        context = app,
                        kuroTgUrl = targetOption.downloadUrl,
                        destFile = stageFile,
                        isCancelled = { videoDownloadCancelled },
                        onProgress = { tp ->
                            val now = System.currentTimeMillis()
                            val isTerminal = tp.totalBytes > 0L && tp.downloadedBytes >= tp.totalBytes
                            val firstBytes = tp.downloadedBytes > 0L && _videoDownloaderState.value.downloadedBytes == 0L
                            if (isTerminal || firstBytes || now - lastUiEmitMs >= 160L) {
                                lastUiEmitMs = now
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        ytdlpPercent = null,
                                        downloadedBytes = tp.downloadedBytes,
                                        totalBytes = tp.totalBytes,
                                        speedBytesPerSec = tp.speedBytesPerSec,
                                        activeConnections = 1,
                                        downloadStatusText = tp.statusText.ifBlank { "Descargando desde Telegram Web…" }
                                    )
                                }
                            }
                            if (now - lastServiceNotifMs >= 450L) {
                                lastServiceNotifMs = now
                                VideoDownloadForegroundService.startOrUpdate(
                                    context = app,
                                    title = notifTitle,
                                    status = tp.statusText.ifBlank { "Descargando desde Telegram Web…" },
                                    downloadedBytes = tp.downloadedBytes,
                                    totalBytes = tp.totalBytes,
                                    speedBps = tp.speedBytesPerSec,
                                    connections = 1
                                )
                            }
                        }
                    )
                } else if (targetOption.isDashMuxedPair) {
                    runDashMuxedDownload(targetOption)
                } else {
                    runSingleFastDownload(targetOption)
                }
            }

            val result = try {
                runCatching {
                    val effectivePrimaryYtdlpUrl = option.ytdlpSourceUrl.ifBlank { video.sourcePageUrl }
                    val dlRes = if (TelegramWebVideoEngine.isTelegramSchemeUrl(option.downloadUrl)) {
                        executeOptionAttempt(option)
                    } else if (option.preferYtdlpDownload && effectivePrimaryYtdlpUrl.startsWith("http")) {
                        try {
                            runYtdlpDownload("Descargando con motor avanzado (yt-dlp)…", option)
                        } catch (ytdlpErr: Throwable) {
                            if (ytdlpErr is DownloadPausedException || videoDownloadPaused ||
                                ytdlpErr is CancellationException || videoDownloadCancelled
                            ) {
                                throw ytdlpErr
                            }
                            if (option.downloadUrl.startsWith("http")) {
                                HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                                runCatching { stageFile.delete() }
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        downloadedBytes = 0L,
                                        speedBytesPerSec = 0L,
                                        ytdlpPercent = null,
                                        downloadStatusText = "Reintentando descarga directa alternativa…"
                                    )
                                }
                                executeOptionAttempt(option)
                            } else {
                                throw ytdlpErr
                            }
                        }
                    } else {
                        try {
                            executeOptionAttempt(option)
                        } catch (tier1Err: Throwable) {
                            if (tier1Err is DownloadPausedException || videoDownloadPaused ||
                                tier1Err is CancellationException || videoDownloadCancelled
                            ) {
                                throw tier1Err
                            }
                            // For YouTube, first grab ONE fresh stream from an alternate client (excluding the failed `c=` client)
                            // before escalating to the slower Python yt-dlp engine.
                            val isYoutubeDirectFailure = option.id.startsWith("yt_") && option.ytdlpSourceUrl.isNotBlank()
                            val fallbackCandidates = if (isYoutubeDirectFailure) {
                                val wantedHeight = Regex("""(\d{3,4})p""").find(option.label)
                                    ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        speedBytesPerSec = 0L,
                                        ytdlpPercent = null,
                                        downloadStatusText = "Cambiando a servidor alternativo de YouTube…"
                                    )
                                }
                                val freshAlt = runCatching {
                                    YoutubeHybridExtractor.resolveFreshYoutubeFallbackOption(
                                        context = app,
                                        cleanUrl = effectivePrimaryYtdlpUrl,
                                        failedStreamUrl = option.downloadUrl,
                                        wantedHeight = wantedHeight,
                                        isAudioOnly = option.isAudioOnly
                                    )
                                }.getOrNull()
                                if (freshAlt != null && freshAlt.downloadUrl != option.downloadUrl) listOf(freshAlt) else emptyList()
                            } else {
                                com.example.data.web.UniversalVideoExtractorEngine
                                    .planDownloadRecoverySequence(option, video.options)
                            }

                            var recoveredResult: FastDownloadResult? = null
                            var latestErr: Throwable = tier1Err
                            for (cand in fallbackCandidates) {
                                if (videoDownloadPaused || videoDownloadCancelled) break
                                val canResumeSamePayload = isYoutubeDirectFailure &&
                                    cand.isDashMuxedPair == option.isDashMuxedPair &&
                                    (cand.fileSizeBytes <= 0L || option.fileSizeBytes <= 0L || cand.fileSizeBytes == option.fileSizeBytes)
                                if (!canResumeSamePayload) {
                                    HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                                    runCatching { stageFile.delete() }
                                }
                                _videoDownloaderState.update { st ->
                                    st.copy(
                                        downloadedBytes = if (canResumeSamePayload) st.downloadedBytes else 0L,
                                        totalBytes = if (cand.fileSizeBytes > 0L) cand.fileSizeBytes else st.totalBytes,
                                        speedBytesPerSec = 0L,
                                        ytdlpPercent = null,
                                        downloadStatusText = if (canResumeSamePayload) {
                                            "Continuando descarga con fuente alternativa (${cand.qualityLabel})…"
                                        } else {
                                            "Reintentando con fuente alternativa (${cand.qualityLabel})…"
                                        }
                                    )
                                }
                                val attemptRes = runCatching { executeOptionAttempt(cand) }
                                if (attemptRes.isSuccess) {
                                    recoveredResult = attemptRes.getOrNull()
                                    break
                                } else {
                                    val err = attemptRes.exceptionOrNull()
                                    if (err is DownloadPausedException || videoDownloadPaused ||
                                        err is CancellationException || videoDownloadCancelled
                                    ) {
                                        throw (err ?: CancellationException("Descarga cancelada"))
                                    }
                                    if (err != null) latestErr = err
                                }
                            }

                            recoveredResult ?: if (effectivePrimaryYtdlpUrl.startsWith("http")) {
                                HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                                runCatching { stageFile.delete() }
                                runYtdlpDownload("Reintentando con motor avanzado (yt-dlp)…", option)
                            } else {
                                throw latestErr
                            }
                        }
                    }

                    val resolvedExt = dlRes.filename.substringAfterLast('.', ext).ifBlank { ext }
                    val finalDisplayName = if (safeTitle.contains('.') && safeTitle.substringAfterLast('.').length in 2..5) {
                        safeTitle
                    } else {
                        "$safeTitle.$resolvedExt"
                    }
                    val exportMimeType = dlRes.mimeType ?: option.mimeType

                    var deviceLoc: String? = null
                    var deviceUriStr: String? = null
                    var exportedFinalName = finalDisplayName
                    if (destination != ExternalDownloadDestination.APP_ONLY) {
                        val copyStatus = "Guardando en Descargas/Kuro…"
                        _videoDownloaderState.update { it.copy(downloadStatusText = copyStatus) }
                        VideoDownloadForegroundService.startOrUpdate(
                            context = app,
                            title = notifTitle,
                            status = copyStatus,
                            downloadedBytes = dlRes.byteCount,
                            totalBytes = dlRes.byteCount,
                            speedBps = 0L,
                            connections = 1
                        )
                        val exported = DeviceDownloadExporter.saveFileToDeviceDownloads(
                            context = app,
                            sourceFile = dlRes.file,
                            desiredFilename = finalDisplayName,
                            mimeType = exportMimeType
                        )
                        exportedFinalName = exported.finalFilename
                        deviceUriStr = exported.uri?.toString()
                        deviceLoc = if (destination == ExternalDownloadDestination.DEVICE_ONLY) {
                            "Guardado en ${exported.displayLocation}"
                        } else {
                            "Guardado también en ${exported.displayLocation}"
                        }
                    }

                    val imported: VideoItem? = if (destination != ExternalDownloadDestination.DEVICE_ONLY) {
                        _videoDownloaderState.update { it.copy(downloadStatusText = "Indexando vídeo en la biblioteca…") }
                        videoLibraryManager.importVideoFile(
                            sourceFile = dlRes.file,
                            displayFilename = finalDisplayName,
                            folderId = folderId,
                            moveIfPossible = true
                        ).getOrThrow().also { v ->
                            maybeAutoOptimizeVideoInBackground(v)
                        }
                    } else {
                        runCatching { dlRes.file.delete() }
                        null
                    }

                    VideoDownloadOutcome(
                        libraryItem = imported,
                        deviceLocation = deviceLoc,
                        deviceUri = deviceUriStr,
                        finalFilename = exportedFinalName
                    )
                }
            } finally {
                VideoDownloadForegroundService.stop(app)
            }

            result.onSuccess { outcome ->
                HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                currentVideoStageFile = null
                com.example.data.web.VideoSiteStrategyMemory.recordDownloadConfirmed(
                    context = app,
                    rawVideoUrl = video.sourcePageUrl,
                    serviceUsedLabel = _videoDownloaderState.value.serviceUsed,
                    usedYtdlp = finalUsedYtdlp
                )
                refreshStorageStats()
                _videoDownloaderState.update {
                    it.copy(
                        isDownloading = false,
                        isPaused = false,
                        pausedStageFilePath = null,
                        pausedVideo = null,
                        pausedOption = null,
                        ytdlpPercent = null,
                        downloadStatusText = "",
                        downloadError = null,
                        completedVideo = outcome.libraryItem,
                        completedDeviceLocation = outcome.deviceLocation,
                        completedDeviceUri = outcome.deviceUri,
                        completedFilename = outcome.finalFilename
                    )
                }
                val snackMsg = when {
                    outcome.libraryItem != null && outcome.deviceLocation != null ->
                        "Vídeo guardado en Kuro y en Descargas/Kuro"
                    outcome.libraryItem != null ->
                        "Vídeo guardado: \"${outcome.libraryItem.title}\""
                    else ->
                        outcome.deviceLocation ?: "Vídeo guardado en el dispositivo"
                }
                showSnackbar(snackMsg)
            }.onFailure { err ->
                if (err is DownloadPausedException || videoDownloadPaused) {
                    _videoDownloaderState.update { st ->
                        st.copy(
                            isDownloading = false,
                            isPaused = true,
                            pausedStageFilePath = stageFile.absolutePath,
                            pausedVideo = video,
                            pausedOption = option,
                            pausedCustomTitle = customTitle,
                            pausedFolderId = folderId,
                            downloadedBytes = (err as? DownloadPausedException)?.downloadedBytes?.takeIf { it > 0L } ?: st.downloadedBytes,
                            speedBytesPerSec = 0L,
                            downloadStatusText = "Descarga en pausa",
                            downloadError = null
                        )
                    }
                } else if (err is CancellationException || videoDownloadCancelled) {
                    HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                    runCatching { stageFile.delete() }
                    currentVideoStageFile = null
                    _videoDownloaderState.update {
                        it.copy(
                            isDownloading = false,
                            isPaused = false,
                            pausedStageFilePath = null,
                            pausedVideo = null,
                            pausedOption = null,
                            ytdlpPercent = null,
                            downloadStatusText = "",
                            downloadError = "Descarga cancelada."
                        )
                    }
                } else {
                    HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                    runCatching { stageFile.delete() }
                    currentVideoStageFile = null
                    com.example.data.web.VideoSiteStrategyMemory.recordDownloadFailed(
                        context = app,
                        rawVideoUrl = video.sourcePageUrl,
                        serviceUsedLabel = _videoDownloaderState.value.serviceUsed,
                        usedYtdlp = finalUsedYtdlp
                    )
                    _videoDownloaderState.update {
                        it.copy(
                            isDownloading = false,
                            isPaused = false,
                            pausedStageFilePath = null,
                            pausedVideo = null,
                            pausedOption = null,
                            ytdlpPercent = null,
                            downloadStatusText = "",
                            downloadError = err.message ?: "Error al descargar el vídeo."
                        )
                    }
                }
            }
        }
    }

    fun pauseVideoDownloaderJob() {
        val st = _videoDownloaderState.value
        if (!st.isDownloading || !st.isPauseSupported) return
        videoDownloadPaused = true
        VideoDownloadForegroundService.stop(getApplication())
        _videoDownloaderState.update {
            it.copy(downloadStatusText = "Pausando descarga…", speedBytesPerSec = 0L)
        }
    }

    fun resumeVideoDownloaderJob() {
        val st = _videoDownloaderState.value
        if (st.isDownloading || !st.isPaused) return
        val vid = st.pausedVideo ?: return
        val opt = st.pausedOption ?: return
        startVideoOptionDownload(
            video = vid,
            option = opt,
            customTitle = st.pausedCustomTitle,
            folderId = st.pausedFolderId,
            destination = st.destination,
            resumeStageFilePath = st.pausedStageFilePath
        )
    }

    fun startExternalMusicDownload() {
        val st = _videoDownloaderState.value
        val collection = st.musicCollection ?: return
        val selectedTracks = collection.tracks.filter { it.id in st.selectedMusicTrackIds }
        if (st.isDownloading || selectedTracks.isEmpty()) return

        videoDownloadJob?.cancel()
        videoDownloadCancelled = false
        videoDownloadPaused = false

        val app = getApplication<Application>()
        val audioFormat = st.selectedAudioFormat
        val destination = st.destination
        val folderTitle = DeviceDownloadExporter.sanitizeFilename(
            st.musicFolderName.ifBlank { collection.title }.ifBlank { "Musica Kuro" },
            fallback = "Musica Kuro"
        )
        val totalTracks = selectedTracks.size

        _videoDownloaderState.update {
            it.copy(
                isDownloading = true,
                isPaused = false,
                isPauseSupported = false,
                downloadedBytes = 0L,
                totalBytes = -1L,
                speedBytesPerSec = 0L,
                activeConnections = 1,
                ytdlpPercent = null,
                musicBatchCompletedCount = 0,
                musicBatchFailedCount = 0,
                musicBatchTotalCount = totalTracks,
                musicBatchCurrentTitle = selectedTracks.first().title,
                downloadStatusText = "Preparando descarga de $totalTracks canción(es)…",
                downloadError = null,
                completedVideo = null,
                completedDeviceLocation = null,
                completedDeviceUri = null,
                completedFilename = null,
                completedMusicSummary = null
            )
        }

        VideoDownloadForegroundService.onCancelRequested = { cancelVideoDownloaderJob() }
        VideoDownloadForegroundService.startOrUpdate(
            context = app,
            title = folderTitle,
            status = "Descargando música (0/$totalTracks)…",
            downloadedBytes = 0L,
            totalBytes = totalTracks.toLong(),
            speedBps = 0L,
            connections = 1
        )

        videoDownloadJob = viewModelScope.launch {
            var successCount = 0
            var failCount = 0
            var lastDeviceLocation: String? = null
            var lastDeviceUri: String? = null
            var lastFilename: String? = null
            var lastErrorMsg: String? = null

            try {
                val targetPlaylistId = if (destination != ExternalDownloadDestination.DEVICE_ONLY && totalTracks > 1) {
                    musicLibraryManager.createPlaylist(
                        name = st.musicFolderName.ifBlank { collection.title }.ifBlank { "Playlist externa" },
                        description = "Importada desde ${collection.platformLabel}"
                    ).id
                } else {
                    null
                }

                val stageDir = File(musicLibraryManager.stagingDir, "ext_${System.currentTimeMillis()}").apply { mkdirs() }
                try {
                    for ((index, track) in selectedTracks.withIndex()) {
                        if (videoDownloadCancelled) break
                        val stepLabel = "${index + 1}/$totalTracks"
                        _videoDownloaderState.update { cur ->
                            cur.copy(
                                musicBatchCurrentTitle = track.title,
                                downloadedBytes = 0L,
                                totalBytes = -1L,
                                ytdlpPercent = null,
                                speedBytesPerSec = 0L,
                                downloadStatusText = "Buscando fuente ($stepLabel): ${track.title}"
                            )
                        }
                        VideoDownloadForegroundService.startOrUpdate(
                            context = app,
                            title = folderTitle,
                            status = "($stepLabel) ${track.title}",
                            downloadedBytes = index.toLong(),
                            totalBytes = totalTracks.toLong(),
                            speedBps = 0L,
                            connections = 1
                        )

                        try {
                            val resolvedSource = ExternalMusicLinkResolver.resolveTrackDownloadSource(
                                track = track,
                                innertubeService = kuroMusicInnertube
                            )
                            if (videoDownloadCancelled) break

                            val trackId = "ext_${UUID.randomUUID().toString().take(10)}"
                            val baseTrackTitle = if (totalTracks == 1 && st.musicFolderName.isNotBlank()) {
                                st.musicFolderName.trim()
                            } else {
                                track.title
                            }
                            val artistLabel = track.artist.ifBlank { "Artista desconocido" }
                            val displayNameBase = DeviceDownloadExporter.sanitizeFilename(
                                if (artistLabel.isNotBlank() && !artistLabel.equals("Artista desconocido", true) && !artistLabel.equals("Enlace directo", true)) {
                                    "$artistLabel - $baseTrackTitle"
                                } else {
                                    baseTrackTitle
                                },
                                fallback = trackId
                            )

                            val stageFile = File(stageDir, "$trackId.${audioFormat.ext}")
                            currentVideoStageFile = stageFile

                            var finalMime = audioFormat.mimeType
                            var finalExt = audioFormat.ext
                            var downloadedViaFastDirect = false

                            if (resolvedSource.isDirectAudioFile) {
                                val directExt = resolvedSource.targetUrl.substringBefore('?').substringBefore('#')
                                    .substringAfterLast('.', "").lowercase(Locale.ROOT)
                                    .takeIf { it in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "webm") }
                                    ?: audioFormat.ext
                                val directStage = File(stageDir, "$trackId.$directExt")
                                currentVideoStageFile = directStage
                                val dlRes = HighSpeedDownloadEngine.downloadToFileFast(
                                    urlStr = resolvedSource.targetUrl,
                                    destFile = directStage,
                                    isCancelled = { videoDownloadCancelled },
                                    onProgress = { snap ->
                                        _videoDownloaderState.update { cur ->
                                            cur.copy(
                                                downloadedBytes = snap.downloadedBytes,
                                                totalBytes = snap.totalBytes,
                                                speedBytesPerSec = snap.speedBytesPerSec,
                                                downloadStatusText = "Descargando ($stepLabel): ${track.title}"
                                            )
                                        }
                                    }
                                )
                                finalExt = directExt
                                finalMime = dlRes.mimeType?.takeIf { it.startsWith("audio/", true) }
                                    ?: DeviceDownloadExporter.guessMimeType("audio.$directExt")
                                if (directStage != stageFile && directStage.exists()) {
                                    currentVideoStageFile = directStage
                                }
                                downloadedViaFastDirect = directStage.exists() && directStage.length() > 0L
                            } else if (audioFormat == ExternalAudioFormat.M4A && resolvedSource.matchedYoutubeVideoId.isNotBlank()) {
                                val fastStream = kuroMusicInnertube.resolvePlayableStream(resolvedSource.matchedYoutubeVideoId)
                                if (fastStream != null && !fastStream.codecLabel.contains("webm", true) && !fastStream.codecLabel.contains("opus", true)) {
                                    val streamTry = runCatching {
                                        HighSpeedDownloadEngine.downloadToFileFast(
                                            urlStr = fastStream.url,
                                            destFile = stageFile,
                                            extraHeaders = fastStream.headers,
                                            maxParallelSegments = HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS,
                                            isCancelled = { videoDownloadCancelled },
                                            onProgress = { snap ->
                                                _videoDownloaderState.update { cur ->
                                                    cur.copy(
                                                        downloadedBytes = snap.downloadedBytes,
                                                        totalBytes = snap.totalBytes,
                                                        speedBytesPerSec = snap.speedBytesPerSec,
                                                        activeConnections = snap.activeConnections.coerceAtLeast(1),
                                                        downloadStatusText = "Descargando ($stepLabel): ${track.title}"
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    if (streamTry.isSuccess && stageFile.exists() && stageFile.length() > 4096L) {
                                        downloadedViaFastDirect = true
                                        finalExt = "m4a"
                                        finalMime = "audio/mp4"
                                    } else {
                                        runCatching { stageFile.delete() }
                                    }
                                }
                            }

                            val activeFile: File
                            if (downloadedViaFastDirect) {
                                activeFile = currentVideoStageFile ?: stageFile
                            } else {
                                val ytdlpRes = YoutubeHybridExtractor.downloadWithYtdlp(
                                    context = app,
                                    videoUrl = resolvedSource.targetUrl,
                                    formatSelector = "",
                                    destFile = stageFile,
                                    isAudioOnly = true,
                                    isCancelled = { videoDownloadCancelled },
                                    audioOutputFormat = audioFormat.id,
                                    onProgress = { upd ->
                                        _videoDownloaderState.update { cur ->
                                            cur.copy(
                                                ytdlpPercent = upd.percent,
                                                downloadedBytes = if (upd.downloadedBytes > 0L) upd.downloadedBytes else cur.downloadedBytes,
                                                totalBytes = if (upd.totalBytes > 0L) upd.totalBytes else cur.totalBytes,
                                                speedBytesPerSec = if (upd.speedBytesPerSec > 0L) upd.speedBytesPerSec else cur.speedBytesPerSec,
                                                downloadStatusText = if (upd.stageText.isNotBlank()) {
                                                    "Descargando ($stepLabel): ${upd.stageText}"
                                                } else {
                                                    "Descargando ($stepLabel): ${track.title}"
                                                }
                                            )
                                        }
                                    }
                                )
                                activeFile = ytdlpRes.file
                                finalExt = activeFile.extension.ifBlank { audioFormat.ext }
                                finalMime = ytdlpRes.mimeType ?: audioFormat.mimeType
                            }

                            if (!activeFile.exists() || activeFile.length() <= 0L) {
                                throw IllegalStateException("Archivo de audio vacío para \"${track.title}\"")
                            }

                            val desiredDeviceFilename = "${displayNameBase}.$finalExt"
                            lastFilename = desiredDeviceFilename

                            if (destination != ExternalDownloadDestination.APP_ONLY) {
                                val exported = DeviceDownloadExporter.saveAudioToDeviceMusic(
                                    context = app,
                                    sourceFile = activeFile,
                                    desiredFilename = desiredDeviceFilename,
                                    mimeType = finalMime,
                                    subfolder = if (totalTracks > 1) folderTitle else ""
                                )
                                lastDeviceLocation = exported.displayLocation
                                lastDeviceUri = exported.uri.toString()
                            }

                            if (destination != ExternalDownloadDestination.DEVICE_ONLY) {
                                val destAudio = File(musicLibraryManager.audioDir, "$trackId.$finalExt")
                                if (!activeFile.renameTo(destAudio)) {
                                    activeFile.copyTo(destAudio, overwrite = true)
                                    activeFile.delete()
                                }
                                val thumbUrl = resolvedSource.thumbnailUrl.ifBlank { track.thumbnailUrl }
                                val coverFile = if (thumbUrl.startsWith("http", true)) {
                                    val candidate = File(musicLibraryManager.coverDir, "$trackId.jpg")
                                    val ok = runCatching {
                                        HighSpeedDownloadEngine.downloadToFileFast(
                                            urlStr = thumbUrl,
                                            destFile = candidate,
                                            maxParallelSegments = 1
                                        )
                                    }.isSuccess && candidate.exists() && candidate.length() > 256L
                                    if (ok) candidate else {
                                        runCatching { candidate.delete() }
                                        null
                                    }
                                } else null

                                val durationMs = if (track.durationSec > 0L) {
                                    track.durationSec * 1000L
                                } else {
                                    val mmr = MediaMetadataRetriever()
                                    try {
                                        mmr.setDataSource(destAudio.absolutePath)
                                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                                    } catch (_: Throwable) {
                                        0L
                                    } finally {
                                        runCatching { mmr.release() }
                                    }
                                }

                                musicLibraryManager.addDownloadedTrack(
                                    trackId = trackId,
                                    title = baseTrackTitle,
                                    artist = artistLabel,
                                    album = track.album.ifBlank { if (totalTracks > 1) st.musicFolderName.ifBlank { collection.title } else "Sencillos" },
                                    durationMs = durationMs,
                                    audioFile = destAudio,
                                    coverFile = coverFile,
                                    mimeType = finalMime,
                                    sourceUrl = resolvedSource.targetUrl,
                                    sourceVideoId = resolvedSource.matchedYoutubeVideoId,
                                    targetPlaylistId = targetPlaylistId,
                                    thumbnailUrl = thumbUrl
                                )
                            } else {
                                runCatching { activeFile.delete() }
                            }

                            currentVideoStageFile = null
                            successCount++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            failCount++
                            lastErrorMsg = t.message
                        }

                        _videoDownloaderState.update { cur ->
                            cur.copy(
                                musicBatchCompletedCount = successCount + failCount,
                                musicBatchFailedCount = failCount
                            )
                        }
                    }
                } finally {
                    runCatching { stageDir.deleteRecursively() }
                }

                if (videoDownloadCancelled) return@launch

                refreshStorageStats()
                if (successCount > 0) {
                    val summary = if (failCount > 0) {
                        "$successCount de $totalTracks canción(es) descargada(s) ($failCount con error)"
                    } else if (totalTracks == 1) {
                        "Canción descargada"
                    } else {
                        "$successCount canción(es) descargada(s)"
                    }
                    _videoDownloaderState.update {
                        it.copy(
                            isDownloading = false,
                            ytdlpPercent = null,
                            speedBytesPerSec = 0L,
                            downloadStatusText = "",
                            downloadError = null,
                            completedMusicSummary = summary,
                            completedDeviceLocation = lastDeviceLocation,
                            completedDeviceUri = lastDeviceUri,
                            completedFilename = if (totalTracks > 1) folderTitle else (lastFilename ?: selectedTracks.first().title)
                        )
                    }
                    showSnackbar(summary)
                } else {
                    _videoDownloaderState.update {
                        it.copy(
                            isDownloading = false,
                            ytdlpPercent = null,
                            speedBytesPerSec = 0L,
                            downloadStatusText = "",
                            downloadError = lastErrorMsg ?: "No se pudo descargar ninguna canción."
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _videoDownloaderState.update {
                    it.copy(
                        isDownloading = false,
                        ytdlpPercent = null,
                        speedBytesPerSec = 0L,
                        downloadStatusText = "",
                        downloadError = t.message ?: "Error al descargar la música."
                    )
                }
            } finally {
                currentVideoStageFile = null
                VideoDownloadForegroundService.stop(app)
            }
        }
    }

    fun cancelVideoDownloaderJob() {
        videoDownloadCancelled = true
        videoDownloadPaused = false
        YoutubeHybridExtractor.cancelAllYtdlpProcesses()
        videoDownloadJob?.cancel()
        VideoDownloadForegroundService.stop(getApplication())
        currentVideoStageFile?.let { f ->
            HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(f)
            runCatching { f.delete() }
        }
        _videoDownloaderState.value.pausedStageFilePath?.let { path ->
            val f = File(path)
            HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(f)
            runCatching { f.delete() }
        }
        currentVideoStageFile = null
        _videoDownloaderState.update {
            it.copy(
                isDownloading = false,
                isPaused = false,
                pausedStageFilePath = null,
                pausedVideo = null,
                pausedOption = null,
                downloadedBytes = 0L,
                totalBytes = -1L,
                speedBytesPerSec = 0L,
                ytdlpPercent = null,
                musicBatchTotalCount = 0,
                musicBatchCurrentTitle = "",
                downloadStatusText = "",
                downloadError = "Descarga cancelada."
            )
        }
    }

    fun cancelBatchWebVideoDownload() {
        batchVideoDownloadCancelled = true
        batchVideoDownloadJob?.cancel()
        batchVideoDownloadJob = null
        currentBatchVideoStageFile?.let { f ->
            HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(f)
            runCatching { f.delete() }
        }
        currentBatchVideoStageFile = null
        VideoDownloadForegroundService.stop(getApplication())
    }

    fun startBatchWebVideoDownload(
        items: List<DetectedWebVideoItem>,
        destination: ExternalDownloadDestination,
        onProgress: (index: Int, total: Int, title: String, status: String, doneBytes: Long, totalBytes: Long, speedBps: Long) -> Unit,
        onItemCompleted: (itemId: String, success: Boolean, errorMsg: String?) -> Unit,
        onFinished: (savedCount: Int, errorMsg: String?) -> Unit
    ) {
        if (items.isEmpty()) {
            onFinished(0, "No hay vídeos seleccionados.")
            return
        }
        val previousJob = batchVideoDownloadJob
        if (previousJob?.isActive == true) {
            batchVideoDownloadCancelled = true
        }
        val app = getApplication<Application>()
        val totalCount = items.size

        VideoDownloadForegroundService.onCancelRequested = {
            if (_videoDownloaderState.value.isDownloading) cancelVideoDownloaderJob()
            if (_externalWebDownloadState.value.isDownloading) cancelExternalWebBackgroundDownload()
            if (batchVideoDownloadJob?.isActive == true) cancelBatchWebVideoDownload()
        }

        lateinit var newJob: Job
        newJob = viewModelScope.launch {
            if (previousJob != null && previousJob !== newJob && previousJob.isActive) {
                runCatching { previousJob.cancelAndJoin() }
            }
            batchVideoDownloadCancelled = false
            val stageDir = File(app.filesDir, "kuro_videos/staging").apply { mkdirs() }
            var savedCount = 0
            var failedCount = 0
            var lastError: String? = null
            var lastSavedTitle = ""

            try {
                for ((idx, video) in items.withIndex()) {
                    if (batchVideoDownloadCancelled || !currentCoroutineContext().isActive) break
                    val option = video.options.firstOrNull()
                    val displayIndex = idx + 1
                    val rawTitle = video.title.trim().ifBlank { "Vídeo $displayIndex" }
                    val safeTitle = rawTitle
                        .replace(Regex("""[\\/:*?"<>|]+"""), " ")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                        .take(90)
                        .ifBlank { "video_$displayIndex" }
                    if (option == null) {
                        failedCount++
                        val noOptErr = "No hay enlace descargable para \"$safeTitle\"."
                        lastError = noOptErr
                        withContext(Dispatchers.Main) {
                            onItemCompleted(video.id, false, noOptErr)
                        }
                        continue
                    }
                    val ext = option.ext.trim().lowercase(Locale.ROOT)
                        .takeIf { it in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v") } ?: "mp4"
                    val stamp = System.currentTimeMillis()
                    val stageFile = File(stageDir, "vsel_${stamp}_$displayIndex.$ext")
                    currentBatchVideoStageFile = stageFile

                    val initStatus = if (TelegramWebVideoEngine.isTelegramSchemeUrl(option.downloadUrl)) {
                        "Preparando descarga desde Telegram…"
                    } else if (option.isHls) {
                        "Conectando segmentos HLS…"
                    } else {
                        "Conectando descarga rápida…"
                    }
                    withContext(Dispatchers.Main) {
                        onProgress(displayIndex, totalCount, safeTitle, initStatus, 0L, option.fileSizeBytes, 0L)
                    }
                    VideoDownloadForegroundService.startOrUpdate(
                        context = app,
                        title = if (totalCount > 1) "($displayIndex/$totalCount) $safeTitle" else safeTitle,
                        status = initStatus,
                        downloadedBytes = 0L,
                        totalBytes = option.fileSizeBytes,
                        speedBps = 0L,
                        connections = if (option.isHls) 4 else 1
                    )

                    var lastUiEmitMs = 0L
                    var lastNotifMs = System.currentTimeMillis()
                    val itemAttempt = runCatching {
                        val dlRes = withContext(Dispatchers.IO) {
                            when {
                                TelegramWebVideoEngine.isTelegramSchemeUrl(option.downloadUrl) -> {
                                    TelegramWebVideoEngine.downloadFromLiveWebView(
                                        context = app,
                                        kuroTgUrl = option.downloadUrl,
                                        destFile = stageFile,
                                        isCancelled = { batchVideoDownloadCancelled },
                                        onProgress = { tp ->
                                            val now = System.currentTimeMillis()
                                            val isTerminal = tp.totalBytes > 0L && tp.downloadedBytes >= tp.totalBytes
                                            val status = tp.statusText.ifBlank { "Descargando desde Telegram Web…" }
                                            if (isTerminal || now - lastUiEmitMs >= 140L) {
                                                lastUiEmitMs = now
                                                viewModelScope.launch(Dispatchers.Main) {
                                                    onProgress(
                                                        displayIndex,
                                                        totalCount,
                                                        safeTitle,
                                                        status,
                                                        tp.downloadedBytes,
                                                        tp.totalBytes,
                                                        tp.speedBytesPerSec
                                                    )
                                                }
                                            }
                                            if (now - lastNotifMs >= 450L) {
                                                lastNotifMs = now
                                                VideoDownloadForegroundService.startOrUpdate(
                                                    context = app,
                                                    title = if (totalCount > 1) "($displayIndex/$totalCount) $safeTitle" else safeTitle,
                                                    status = status,
                                                    downloadedBytes = tp.downloadedBytes,
                                                    totalBytes = tp.totalBytes,
                                                    speedBps = tp.speedBytesPerSec,
                                                    connections = 1
                                                )
                                            }
                                        }
                                    )
                                }
                                option.isHls -> {
                                    HighSpeedDownloadEngine.downloadHlsToFileFast(
                                        m3u8Url = option.downloadUrl,
                                        destFile = stageFile,
                                        initialCookies = option.cookies,
                                        userAgent = option.userAgent,
                                        referer = option.referer.ifBlank { video.sourcePageUrl },
                                        extraHeaders = option.headers,
                                        isCancelled = { batchVideoDownloadCancelled },
                                        isPaused = { false },
                                        allowResumeFromPart = true,
                                        validateMediaPayload = true,
                                        onProgress = { snap ->
                                            val now = System.currentTimeMillis()
                                            val isTerminal = snap.totalBytes > 0L && snap.downloadedBytes >= snap.totalBytes
                                            val status = "Descargando vídeo HLS…"
                                            if (isTerminal || now - lastUiEmitMs >= 140L) {
                                                lastUiEmitMs = now
                                                viewModelScope.launch(Dispatchers.Main) {
                                                    onProgress(
                                                        displayIndex,
                                                        totalCount,
                                                        safeTitle,
                                                        status,
                                                        snap.downloadedBytes,
                                                        snap.totalBytes,
                                                        snap.speedBytesPerSec
                                                    )
                                                }
                                            }
                                            if (now - lastNotifMs >= 450L) {
                                                lastNotifMs = now
                                                VideoDownloadForegroundService.startOrUpdate(
                                                    context = app,
                                                    title = if (totalCount > 1) "($displayIndex/$totalCount) $safeTitle" else safeTitle,
                                                    status = status,
                                                    downloadedBytes = snap.downloadedBytes,
                                                    totalBytes = snap.totalBytes,
                                                    speedBps = snap.speedBytesPerSec,
                                                    connections = snap.activeConnections
                                                )
                                            }
                                        }
                                    )
                                }
                                else -> {
                                    HighSpeedDownloadEngine.downloadToFileFast(
                                        urlStr = option.downloadUrl,
                                        destFile = stageFile,
                                        initialCookies = option.cookies,
                                        userAgent = option.userAgent,
                                        referer = option.referer.ifBlank { video.sourcePageUrl },
                                        extraHeaders = option.headers,
                                        maxParallelSegments = HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS,
                                        isCancelled = { batchVideoDownloadCancelled },
                                        isPaused = { false },
                                        allowResumeFromPart = true,
                                        validateMediaPayload = true,
                                        onProgress = { snap ->
                                            val now = System.currentTimeMillis()
                                            val isTerminal = snap.totalBytes > 0L && snap.downloadedBytes >= snap.totalBytes
                                            val status = "Descargando vídeo…"
                                            if (isTerminal || now - lastUiEmitMs >= 140L) {
                                                lastUiEmitMs = now
                                                viewModelScope.launch(Dispatchers.Main) {
                                                    onProgress(
                                                        displayIndex,
                                                        totalCount,
                                                        safeTitle,
                                                        status,
                                                        snap.downloadedBytes,
                                                        snap.totalBytes,
                                                        snap.speedBytesPerSec
                                                    )
                                                }
                                            }
                                            if (now - lastNotifMs >= 450L) {
                                                lastNotifMs = now
                                                VideoDownloadForegroundService.startOrUpdate(
                                                    context = app,
                                                    title = if (totalCount > 1) "($displayIndex/$totalCount) $safeTitle" else safeTitle,
                                                    status = status,
                                                    downloadedBytes = snap.downloadedBytes,
                                                    totalBytes = snap.totalBytes,
                                                    speedBps = snap.speedBytesPerSec,
                                                    connections = snap.activeConnections
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (batchVideoDownloadCancelled || !currentCoroutineContext().isActive) {
                            throw CancellationException("Descarga cancelada")
                        }
                        require(dlRes.file.exists() && dlRes.file.length() > 0L) {
                            "El archivo de vídeo descargado quedó vacío."
                        }

                        val resolvedExt = dlRes.filename.substringAfterLast('.', ext).ifBlank { ext }
                        val finalDisplayName = if (safeTitle.contains('.') && safeTitle.substringAfterLast('.').length in 2..5) {
                            safeTitle
                        } else {
                            "$safeTitle.$resolvedExt"
                        }
                        val exportMime = dlRes.mimeType ?: option.mimeType
                        withContext(Dispatchers.Main) {
                            onProgress(
                                displayIndex,
                                totalCount,
                                safeTitle,
                                "Guardando archivo de vídeo…",
                                dlRes.byteCount,
                                dlRes.byteCount,
                                0L
                            )
                        }
                        withContext(Dispatchers.IO) {
                            if (destination != ExternalDownloadDestination.APP_ONLY) {
                                DeviceDownloadExporter.saveFileToDeviceDownloads(
                                    context = app,
                                    sourceFile = dlRes.file,
                                    desiredFilename = finalDisplayName,
                                    mimeType = exportMime
                                )
                            }
                            if (destination != ExternalDownloadDestination.DEVICE_ONLY) {
                                videoLibraryManager.importVideoFile(
                                    sourceFile = dlRes.file,
                                    displayFilename = finalDisplayName,
                                    folderId = null,
                                    moveIfPossible = true
                                ).getOrThrow()
                            } else {
                                runCatching { dlRes.file.delete() }
                            }
                        }
                    }

                    itemAttempt.onSuccess {
                        savedCount++
                        lastSavedTitle = safeTitle
                        HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                        currentBatchVideoStageFile = null
                        withContext(Dispatchers.Main) {
                            onItemCompleted(video.id, true, null)
                        }
                    }.onFailure { err ->
                        HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
                        runCatching { stageFile.delete() }
                        currentBatchVideoStageFile = null
                        if (batchVideoDownloadCancelled || !currentCoroutineContext().isActive) {
                            throw CancellationException("Descarga cancelada")
                        }
                        failedCount++
                        val itemErr = err.message?.takeIf { it.isNotBlank() } ?: "Error al descargar \"$safeTitle\""
                        lastError = itemErr
                        withContext(Dispatchers.Main) {
                            onItemCompleted(video.id, false, itemErr)
                        }
                    }
                }
            } catch (_: CancellationException) {
                lastError = "Descarga cancelada."
            } finally {
                currentBatchVideoStageFile = null
                if (batchVideoDownloadJob === newJob) {
                    batchVideoDownloadJob = null
                    VideoDownloadForegroundService.stop(app)
                }
            }

            withContext(NonCancellable) {
                if (savedCount > 0) {
                    refreshStorageStats()
                }
                withContext(Dispatchers.Main) {
                    if (savedCount > 0) {
                        val destLabel = when (destination) {
                            ExternalDownloadDestination.APP_ONLY -> "en Kuro"
                            ExternalDownloadDestination.DEVICE_ONLY -> "en Descargas/Kuro"
                            ExternalDownloadDestination.APP_AND_DEVICE -> "en Kuro y Descargas/Kuro"
                        }
                        val summary = if (savedCount == 1) {
                            "Vídeo guardado $destLabel: \"$lastSavedTitle\""
                        } else {
                            "$savedCount vídeos guardados $destLabel"
                        }
                        showSnackbar(summary)
                    }
                    val finalError = when {
                        batchVideoDownloadCancelled && savedCount > 0 ->
                            "Descarga detenida: $savedCount guardados; puedes continuar con los pendientes."
                        batchVideoDownloadCancelled ->
                            "Descarga cancelada."
                        failedCount > 0 && savedCount > 0 ->
                            "$savedCount guardados y $failedCount fallaron (${lastError ?: "error"}). Pulsa Continuar para reintentar."
                        failedCount > 0 ->
                            lastError ?: "No se pudieron descargar los vídeos seleccionados."
                        else -> null
                    }
                    onFinished(savedCount, finalError)
                }
            }
        }
        batchVideoDownloadJob = newJob
    }

    fun exportVideoToDevice(video: VideoItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val desiredName = DeviceDownloadExporter.sanitizeFilename(
                video.originalFilename.ifBlank { "${video.title}.mp4" },
                fallback = "${video.title.ifBlank { "video_kuro" }}.mp4"
            )
            var tempCopy: File? = null
            try {
                val sourceFile: File? = when {
                    !video.internalPath.isNullOrBlank() && File(video.internalPath).exists() ->
                        File(video.internalPath)
                    !video.fileUri.isNullOrBlank() -> {
                        val tmp = File(app.cacheDir, "export_${System.currentTimeMillis()}_$desiredName")
                        tempCopy = tmp
                        app.contentResolver.openInputStream(Uri.parse(video.fileUri))?.use { inp ->
                            tmp.outputStream().buffered(HighSpeedDownloadEngine.COPY_BUFFER_BYTES).use { out ->
                                inp.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES)
                                out.flush()
                            }
                        }
                        tmp.takeIf { it.exists() && it.length() > 0L }
                    }
                    else -> null
                }
                if (sourceFile == null) {
                    showSnackbar("No se pudo acceder al archivo de vídeo para copiarlo.")
                    return@launch
                }
                val res = DeviceDownloadExporter.saveFileToDeviceDownloads(
                    context = app,
                    sourceFile = sourceFile,
                    desiredFilename = desiredName
                )
                showSnackbar("Copiado a ${res.displayLocation}")
            } catch (t: Throwable) {
                showSnackbar(t.message ?: "Error al guardar el vídeo en el dispositivo.")
            } finally {
                runCatching { tempCopy?.delete() }
            }
        }
    }

    fun exportLibraryItemToDevice(manga: MangaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val baseRawName = manga.originalFilename.ifBlank { manga.title.ifBlank { "kuro_obra" } }
            val ext = manga.format.ext.takeIf {
                manga.format != SupportedFormat.OTHER && manga.format != SupportedFormat.FOLDER
            }
            val candidateName = when {
                manga.format == SupportedFormat.FOLDER -> "${baseRawName.substringBeforeLast('.')}.cbz"
                ext != null && !baseRawName.substringAfterLast('/', "").contains('.') -> "$baseRawName.$ext"
                else -> baseRawName
            }
            val desiredName = DeviceDownloadExporter.sanitizeFilename(
                candidateName,
                fallback = "${manga.title.ifBlank { "kuro_obra" }}.${ext ?: "cbz"}"
            )
            var tempPackedZip: File? = null
            try {
                val internalFile = manga.internalFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }
                val res = when {
                    internalFile != null && internalFile.isFile && internalFile.length() > 0L -> {
                        DeviceDownloadExporter.saveFileToDeviceDownloads(
                            context = app,
                            sourceFile = internalFile,
                            desiredFilename = desiredName,
                            mimeType = manga.format.mimeType
                        )
                    }
                    internalFile != null && internalFile.isDirectory -> {
                        val filesToPack = internalFile.walkTopDown()
                            .filter { it.isFile && it.length() > 0L }
                            .sortedBy { it.name.lowercase(Locale.ROOT) }
                            .toList()
                        if (filesToPack.isEmpty()) {
                            throw IllegalStateException("La carpeta de esta obra está vacía.")
                        }
                        val zipTmp = File(app.cacheDir, "export_folder_${System.currentTimeMillis()}.cbz")
                        tempPackedZip = zipTmp
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipTmp), 64 * 1024)).use { zos ->
                            val buf = ByteArray(64 * 1024)
                            filesToPack.forEach { entryFile ->
                                val rel = runCatching { entryFile.relativeTo(internalFile).path }.getOrDefault(entryFile.name)
                                zos.putNextEntry(ZipEntry(rel.replace('\\', '/')))
                                entryFile.inputStream().use { inp ->
                                    while (true) {
                                        val n = inp.read(buf)
                                        if (n <= 0) break
                                        zos.write(buf, 0, n)
                                    }
                                }
                                zos.closeEntry()
                            }
                        }
                        DeviceDownloadExporter.saveFileToDeviceDownloads(
                            context = app,
                            sourceFile = zipTmp,
                            desiredFilename = desiredName,
                            mimeType = "application/vnd.comicbook+zip"
                        )
                    }
                    !manga.fileUri.isNullOrBlank() -> {
                        val rawUri = manga.fileUri.trim()
                        if (rawUri.startsWith("/")) {
                            val refFile = File(rawUri)
                            if (!refFile.exists() || refFile.length() <= 0L) {
                                throw IllegalStateException("No se encontró el archivo original en el dispositivo.")
                            }
                            DeviceDownloadExporter.saveFileToDeviceDownloads(
                                context = app,
                                sourceFile = refFile,
                                desiredFilename = desiredName,
                                mimeType = manga.format.mimeType
                            )
                        } else {
                            val parsedUri = Uri.parse(rawUri)
                            DeviceDownloadExporter.saveStreamToDeviceDownloads(
                                context = app,
                                desiredFilename = desiredName,
                                mimeType = manga.format.mimeType
                            ) { out ->
                                val inp = app.contentResolver.openInputStream(parsedUri)
                                    ?: throw IllegalStateException("No se pudo abrir el archivo de origen.")
                                inp.use { stream ->
                                    stream.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES)
                                }
                            }
                        }
                    }
                    else -> {
                        val chapterUri = manga.chapters.firstOrNull { !it.fileUri.isNullOrBlank() }?.fileUri
                            ?: throw IllegalStateException("Esta obra no tiene un archivo exportable disponible.")
                        val parsedUri = Uri.parse(chapterUri)
                        DeviceDownloadExporter.saveStreamToDeviceDownloads(
                            context = app,
                            desiredFilename = desiredName,
                            mimeType = manga.format.mimeType
                        ) { out ->
                            val inp = app.contentResolver.openInputStream(parsedUri)
                                ?: throw IllegalStateException("No se pudo acceder al archivo de esta obra.")
                            inp.use { stream ->
                                stream.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES)
                            }
                        }
                    }
                }
                showSnackbar("Guardado en ${res.displayLocation}")
            } catch (t: Throwable) {
                showSnackbar(t.message ?: "No se pudo guardar en el dispositivo.")
            } finally {
                runCatching { tempPackedZip?.delete() }
            }
        }
    }

    // Encrypted Private Vault Actions
    suspend fun initializeVaultPassword(pw: CharArray, confirm: CharArray): Result<Unit> =
        privateVaultManager.initializePassword(pw, confirm)

    suspend fun unlockVault(pw: CharArray): Boolean = privateVaultManager.unlock(pw)

    fun lockVault() {
        val st = _uiState.value
        val closingPrivateReader = st.activePrivateItemId != null && st.activeReaderManga != null
        val closingPrivateVideo = st.activePrivateItemId != null && st.activeVideo != null
        privateVaultManager.lockVault()
        if (closingPrivateReader || closingPrivateVideo) {
            _uiState.update {
                it.copy(
                    activeReaderManga = if (closingPrivateReader) null else it.activeReaderManga,
                    activeVideo = if (closingPrivateVideo) null else it.activeVideo,
                    activePrivateItemId = null,
                    isReaderMinimized = false
                )
            }
        }
        showSnackbar("Biblioteca privada bloqueada")
    }

    fun onAppBackgrounded() {
        viewModelScope.launch { accountManager.syncIfSignedInSilently() }
        val unlocked = privateVaultManager.isVaultUnlockedNow
        val st = _uiState.value
        if (unlocked || st.activePrivateItemId != null) {
            val privReader = st.activePrivateItemId != null && st.activeReaderManga != null
            val privVideo = st.activePrivateItemId != null && st.activeVideo != null
            privateVaultManager.lockVault()
            if (privReader || privVideo) {
                _uiState.update {
                    it.copy(
                        activeReaderManga = if (privReader) null else it.activeReaderManga,
                        activeVideo = if (privVideo) null else it.activeVideo,
                        activePrivateItemId = null,
                        isReaderMinimized = false
                    )
                }
            }
        }
    }

    fun moveVideosToPrivateVault(videoIds: Set<String>, vaultFolderId: String?) {
        if (videoIds.isEmpty()) return
        if (!privateVaultManager.isConfigured.value) {
            showSnackbar("Configura primero tu contraseña en Privado para mover vídeos allí.")
            return
        }
        if (!privateVaultManager.isVaultUnlockedNow) {
            showSnackbar("Desbloquea primero el Baúl Privado para mover vídeos.")
            return
        }
        viewModelScope.launch {
            val selectedVideos = videos.value.filter { it.id in videoIds }
            if (selectedVideos.isEmpty()) return@launch
            val movedIds = mutableSetOf<String>()
            var lastError: String? = null
            for (v in selectedVideos) {
                val res = privateVaultManager.transferVideoItemToVault(v, vaultFolderId)
                if (res.isSuccess) {
                    movedIds.add(v.id)
                } else {
                    lastError = res.exceptionOrNull()?.message
                }
            }
            if (movedIds.isNotEmpty()) {
                // Only remove from normal Vídeos library AFTER encrypted vault copy & catalog commit succeeded
                videoLibraryManager.deleteVideos(movedIds)
                refreshStorageStats()
            }
            when {
                movedIds.size == selectedVideos.size ->
                    showSnackbar("${movedIds.size} vídeo(s) movido(s) de forma segura al Baúl Privado")
                movedIds.isNotEmpty() ->
                    showSnackbar("${movedIds.size}/${selectedVideos.size} movidos al baúl. ${lastError.orEmpty()}")
                else ->
                    showSnackbar(lastError ?: "No se pudo mover el vídeo al Baúl Privado")
            }
        }
    }

    fun moveMangasToPrivateVault(mangaIds: Set<String>, vaultFolderId: String?) {
        if (mangaIds.isEmpty()) return
        if (!privateVaultManager.isConfigured.value) {
            showSnackbar("Configura primero tu contraseña en Privado para mover obras allí.")
            return
        }
        if (!privateVaultManager.isVaultUnlockedNow) {
            showSnackbar("Desbloquea primero el Baúl Privado para mover obras.")
            return
        }
        viewModelScope.launch {
            val selectedMangas = mangas.value.filter { it.id in mangaIds }
            if (selectedMangas.isEmpty()) return@launch
            val movedIds = mutableSetOf<String>()
            var lastError: String? = null
            for (m in selectedMangas) {
                val res = privateVaultManager.transferMangaItemToVault(m, vaultFolderId)
                if (res.isSuccess) {
                    movedIds.add(m.id)
                } else {
                    lastError = res.exceptionOrNull()?.message
                }
            }
            if (movedIds.isNotEmpty()) {
                _uiState.update { st ->
                    val closeDetails = st.selectedDetailsMangaId in movedIds
                    val closeReader = st.activeReaderManga?.id in movedIds
                    st.copy(
                        selectedDetailsMangaId = if (closeDetails) null else st.selectedDetailsMangaId,
                        activeReaderManga = if (closeReader) null else st.activeReaderManga,
                        isReaderMinimized = if (closeReader) false else st.isReaderMinimized
                    )
                }
                // Only remove from normal library AFTER encrypted vault copy & catalog commit succeeded
                for (id in movedIds) {
                    repository.deleteManga(id, internalOnly = false)
                }
                refreshStorageStats()
            }
            when {
                movedIds.size == selectedMangas.size ->
                    showSnackbar("${movedIds.size} elemento(s) movido(s) de forma segura al Baúl Privado")
                movedIds.isNotEmpty() ->
                    showSnackbar("${movedIds.size}/${selectedMangas.size} movidos al baúl. ${lastError.orEmpty()}")
                else ->
                    showSnackbar(lastError ?: "No se pudo mover el elemento al Baúl Privado")
            }
        }
    }

    fun moveVaultItemsOutToNormal(itemIds: Set<String>, targetVideoFolderId: String?) {
        if (itemIds.isEmpty()) return
        if (!privateVaultManager.isVaultUnlockedNow) {
            showSnackbar("Desbloquea el Baúl Privado primero.")
            return
        }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val targets = vaultItems.value.filter { it.id in itemIds }
            val succeededIds = mutableSetOf<String>()
            var videoCount = 0
            var libraryCount = 0
            var lastError: String? = null

            val stagingDir = File(ctx.cacheDir, "vault_restore_stage").apply { mkdirs() }
            try {
                for (item in targets) {
                    if (item.contentType == PrivateContentType.VIDEO) {
                        val res = videoLibraryManager.registerRestoredVideo(
                            item = item,
                            targetFolderId = targetVideoFolderId
                        ) { destVideoFile, destThumbFile ->
                            privateVaultManager.exportItemOutToPermanentFile(item.id, destVideoFile, destThumbFile)
                        }
                        if (res.isSuccess) {
                            succeededIds.add(item.id)
                            videoCount++
                        } else {
                            lastError = res.exceptionOrNull()?.message
                        }
                    } else {
                        val ext = item.formatExt.ifBlank { "bin" }
                        val safeName = item.originalFilename.ifBlank { "${item.title}.$ext" }
                            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        val stageFile = File(stagingDir, "${item.id}_$safeName")
                        val decRes = privateVaultManager.exportItemOutToPermanentFile(item.id, stageFile, null)
                        if (decRes.isSuccess && stageFile.exists() && stageFile.length() > 0L) {
                            val impRes = runCatching {
                                repository.importFromFile(stageFile, safeName, StorageType.INTERNAL, null)
                            }
                            runCatching { stageFile.delete() }
                            if (impRes.isSuccess) {
                                succeededIds.add(item.id)
                                libraryCount++
                            } else {
                                lastError = impRes.exceptionOrNull()?.message
                            }
                        } else {
                            runCatching { stageFile.delete() }
                            lastError = decRes.exceptionOrNull()?.message
                        }
                    }
                }
            } finally {
                runCatching { stagingDir.deleteRecursively() }
            }

            if (succeededIds.isNotEmpty()) {
                // Only remove from vault after normal persistence succeeded
                privateVaultManager.deleteItems(succeededIds)
                refreshStorageStats()
            }
            when {
                succeededIds.size == targets.size -> {
                    val detail = buildString {
                        if (videoCount > 0) append("$videoCount vídeo(s) a Vídeos")
                        if (videoCount > 0 && libraryCount > 0) append(" y ")
                        if (libraryCount > 0) append("$libraryCount elemento(s) a Biblioteca")
                    }.ifBlank { "${succeededIds.size} elemento(s)" }
                    showSnackbar("Movido fuera del baúl: $detail")
                }
                succeededIds.isNotEmpty() ->
                    showSnackbar("${succeededIds.size}/${targets.size} movido(s) fuera del baúl. ${lastError.orEmpty()}")
                else ->
                    showSnackbar(lastError ?: "No se pudo mover el contenido fuera del Baúl Privado")
            }
        }
    }

    fun importUrisToVault(uris: List<Uri>, folderId: String?) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val videoExts = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v")
            val nonVideoUris = mutableListOf<Uri>()
            var skippedVideos = 0
            for (uri in uris) {
                val mime = ctx.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
                val ext = FileParserService.queryUriDisplayNameAndSize(ctx, uri).first
                    .substringAfterLast('.', "")
                    .lowercase(Locale.ROOT)
                if (mime.startsWith("video/") || ext in videoExts) {
                    skippedVideos++
                } else {
                    nonVideoUris.add(uri)
                }
            }

            val imported = if (nonVideoUris.isNotEmpty()) {
                privateVaultManager.importUrisToVault(nonVideoUris, folderId)
            } else {
                emptyList()
            }
            if (imported.isNotEmpty()) {
                refreshStorageStats()
            }

            when {
                skippedVideos > 0 && imported.isEmpty() ->
                    showSnackbar("Importa los vídeos primero en la pestaña Vídeos y usa «Mover a -> Baúl Privado».")
                skippedVideos > 0 && imported.isNotEmpty() ->
                    showSnackbar("${imported.size} archivo(s) cifrado(s). Para vídeos, impórtalos en Vídeos y muévelos aquí con «Mover a».")
                imported.isNotEmpty() ->
                    showSnackbar("${imported.size} archivo(s) cifrado(s) en la biblioteca privada")
                else ->
                    showSnackbar("No se pudieron cifrar los archivos seleccionados")
            }
        }
    }

    fun createVaultFolder(name: String) = privateVaultManager.createFolder(name)
    fun deleteVaultFolder(folderId: String) = privateVaultManager.deleteFolder(folderId)
    fun renameVaultItem(itemId: String, newTitle: String) = privateVaultManager.renameItem(itemId, newTitle)
    fun moveVaultItemsToFolder(itemIds: Set<String>, folderId: String?) {
        if (itemIds.isEmpty()) return
        privateVaultManager.moveItemsToFolder(itemIds, folderId)
        showSnackbar("${itemIds.size} elemento(s) movido(s)")
    }

    fun deleteVaultItems(itemIds: Set<String>) {
        viewModelScope.launch {
            privateVaultManager.deleteItems(itemIds)
            refreshStorageStats()
            showSnackbar("${itemIds.size} elemento(s) privado(s) eliminado(s)")
        }
    }

    suspend fun loadVaultThumbBytes(item: PrivateVaultItemMeta): ByteArray? =
        privateVaultManager.decryptItemThumbBytes(item)

    suspend fun changeVaultPassword(cur: CharArray, next: CharArray, confirm: CharArray): Result<Unit> =
        privateVaultManager.changePassword(cur, next, confirm)

    suspend fun exportDecryptedVaultItems(treeUri: Uri, itemIds: Set<String>): Pair<Int, Int> =
        privateVaultManager.exportItemsDecryptedToTreeUri(treeUri, itemIds)

    fun openPrivateVaultItem(item: PrivateVaultItemMeta) {
        viewModelScope.launch {
            runCatching {
                val tempFile = privateVaultManager.decryptItemToTempFile(item)
                when (item.contentType) {
                    PrivateContentType.VIDEO -> {
                        val tempVideo = VideoItem(
                            id = item.id,
                            title = item.title,
                            originalFilename = item.originalFilename,
                            storageMode = VideoStorageMode.INTERNAL,
                            internalPath = tempFile.absolutePath,
                            durationMs = item.durationMs,
                            lastPositionMs = item.lastPositionMs,
                            fileSize = item.originalSizeBytes
                        )
                        _uiState.update {
                            it.copy(activeVideo = tempVideo, activePrivateItemId = item.id)
                        }
                    }
                    PrivateContentType.BOOK,
                    PrivateContentType.MANGA,
                    PrivateContentType.DOCUMENT,
                    PrivateContentType.IMAGE -> {
                        val detected = com.example.data.parser.UniversalFormatHelper
                            .detectFormatFromFilenameAndMime("item.${item.formatExt.lowercase()}", item.mimeType)
                        val fmt = if (detected != SupportedFormat.OTHER) {
                            detected
                        } else {
                            when (item.contentType) {
                                PrivateContentType.BOOK -> SupportedFormat.EPUB
                                PrivateContentType.DOCUMENT -> SupportedFormat.PDF
                                PrivateContentType.MANGA -> SupportedFormat.CBZ
                                else -> SupportedFormat.IMAGE
                            }
                        }
                        val tempManga = MangaItem(
                            id = item.id,
                            title = item.title,
                            originalFilename = item.originalFilename,
                            author = "Privado",
                            format = fmt,
                            storageType = StorageType.INTERNAL,
                            internalFilePath = tempFile.absolutePath,
                            pageCount = item.pageCount.coerceAtLeast(1),
                            currentPage = item.currentPage.coerceAtLeast(1),
                            fileSize = item.originalSizeBytes
                        )
                        _uiState.update {
                            it.copy(
                                activeReaderManga = tempManga,
                                readerStartPage = tempManga.currentPage,
                                isReaderMinimized = false,
                                activePrivateItemId = item.id
                            )
                        }
                    }
                }
            }.onFailure { err ->
                showSnackbar(err.message ?: "No se pudo descifrar el elemento privado")
            }
        }
    }

    // Audiobooks (TTS)
    fun openAudiobookForManga(manga: MangaItem, startChapterIndex: Int = 0) {
        viewModelScope.launch {
            val extraction = AudiobookTextExtractor.extractForMangaItem(getApplication(), manga)
            if (extraction.isScannedImageOnlyPdf || extraction.chapters.isEmpty()) {
                showSnackbar(
                    extraction.warningMessage
                        ?: "No se encontró texto legible para audiolibro."
                )
                if (!extraction.isScannedImageOnlyPdf) return@launch
            }
            audiobookController.loadBook(
                mangaId = manga.id,
                extraction = extraction,
                startChapterIndex = startChapterIndex.coerceAtLeast(0),
                autoPlay = false,
                onChapterChanged = { chIdx ->
                    if (_uiState.value.activePrivateItemId == null) {
                        saveReaderPageProgress(manga.id, chIdx + 1)
                    }
                }
            )
            _uiState.update { it.copy(showAudiobookSheet = true) }
        }
    }

    fun dismissAudiobookSheet() {
        _uiState.update { it.copy(showAudiobookSheet = false) }
    }

    fun persistAudiobookPrefs(enginePkg: String, voiceName: String, rate: Float, pitch: Float) {
        updateSettings {
            it.copy(
                ttsEnginePackage = enginePkg,
                ttsVoiceName = voiceName,
                ttsSpeechRate = rate,
                ttsPitch = pitch
            )
        }
    }

    suspend fun importExternalDownloadedFile(
        file: File,
        displayFilename: String,
        mimeType: String?
    ): Result<String> {
        val ext = displayFilename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = mimeType.orEmpty().lowercase(Locale.ROOT)
        val videoExts = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v")
        return if (mime.startsWith("video/") || ext in videoExts) {
            videoLibraryManager.importVideoFile(file, displayFilename).map { v ->
                refreshStorageStats()
                maybeAutoOptimizeVideoInBackground(v)
                "Guardado en Vídeos: \"${v.title}\""
            }
        } else {
            runCatching {
                val imported = repository.importFromFile(
                    file = file,
                    displayFilename = displayFilename,
                    strategy = StorageType.INTERNAL,
                    targetSeriesId = null
                )
                offlineStatusStore.recordComplete(imported.id, imported.pageCount.coerceAtLeast(1), "")
                refreshStorageStats()
                "Guardado en Kuro (${imported.format.displayLabel}): \"${imported.title}\""
            }
        }
    }

    fun startExternalWebDownloadInBackground(
        url: String,
        referer: String,
        cookies: String,
        userAgent: String,
        desiredFilename: String,
        mimeType: String?,
        destination: ExternalDownloadDestination
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        if (_externalWebDownloadState.value.isDownloading) {
            showSnackbar("Ya hay una descarga web en curso en segundo plano")
            return
        }
        val app = getApplication<Application>()
        val safeName = DeviceDownloadExporter.sanitizeFilename(
            desiredFilename.ifBlank { "descarga_kuro" },
            fallback = "descarga_kuro"
        )
        externalWebDownloadCancelled = false
        _externalWebDownloadState.value = ExternalWebBackgroundDownloadState(
            isDownloading = true,
            filename = safeName,
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            statusText = "Conectando…"
        )
        val manageService = !_videoDownloaderState.value.isDownloading
        VideoDownloadForegroundService.onCancelRequested = {
            if (_videoDownloaderState.value.isDownloading) cancelVideoDownloaderJob()
            if (_externalWebDownloadState.value.isDownloading) cancelExternalWebBackgroundDownload()
        }
        if (manageService) {
            VideoDownloadForegroundService.startOrUpdate(
                context = app,
                title = safeName,
                status = "Conectando…",
                downloadedBytes = 0L,
                totalBytes = -1L,
                speedBps = 0L,
                connections = 4
            )
        }
        showSnackbar("Descargando en segundo plano · Puedes salir de la app")

        externalWebDownloadJob = viewModelScope.launch {
            val dlDir = File(app.filesDir, "kuro_web_downloads").apply { mkdirs() }
            val targetTmp = File(dlDir, "web_dl_${System.currentTimeMillis()}.bin")
            var lastNotifMs = 0L
            var lastUiMs = 0L
            try {
                val res = runCatching {
                    val fast = HighSpeedDownloadEngine.downloadToFileFast(
                        urlStr = cleanUrl,
                        destFile = targetTmp,
                        initialCookies = cookies,
                        userAgent = userAgent,
                        referer = referer,
                        isCancelled = { externalWebDownloadCancelled },
                        onProgress = { snap ->
                            val now = System.currentTimeMillis()
                            val terminal = snap.totalBytes > 0L && snap.downloadedBytes >= snap.totalBytes
                            if (terminal || now - lastUiMs >= 160L) {
                                lastUiMs = now
                                _externalWebDownloadState.update { st ->
                                    st.copy(
                                        downloadedBytes = snap.downloadedBytes,
                                        totalBytes = snap.totalBytes,
                                        speedBytesPerSec = snap.speedBytesPerSec,
                                        statusText = if (snap.downloadedBytes > 0L) "Descargando…" else "Conectando…"
                                    )
                                }
                            }
                            if (!_videoDownloaderState.value.isDownloading && now - lastNotifMs >= 450L) {
                                lastNotifMs = now
                                VideoDownloadForegroundService.startOrUpdate(
                                    context = app,
                                    title = safeName,
                                    status = if (snap.downloadedBytes > 0L) "Descargando…" else "Conectando…",
                                    downloadedBytes = snap.downloadedBytes,
                                    totalBytes = snap.totalBytes,
                                    speedBps = snap.speedBytesPerSec,
                                    connections = snap.activeConnections
                                )
                            }
                        }
                    )
                    val finalMime = fast.mimeType ?: mimeType
                    var finalName = safeName
                    val serverExt = fast.filename.substringAfterLast('.', "")
                    if (!finalName.contains('.') && serverExt.isNotBlank()) {
                        finalName = "$finalName.$serverExt"
                    }
                    finalName = DeviceDownloadExporter.resolveFilenameWithExtension(finalName, finalMime, fast.file)
                    val targetExt = finalName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val expectsBinaryDoc = targetExt in setOf("zip", "cbz", "cbr", "cb7", "rar", "7z", "epub", "pdf", "docx")
                    if (expectsBinaryDoc && fast.file.exists() && fast.file.length() > 0L) {
                        val headBuf = ByteArray(512)
                        val headLen = runCatching { fast.file.inputStream().use { it.read(headBuf) } }.getOrDefault(0)
                        val headTxt = String(headBuf, 0, headLen.coerceAtLeast(0), Charsets.UTF_8)
                            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                            .lowercase(Locale.ROOT)
                        if (headTxt.startsWith("<!doctype") || headTxt.startsWith("<html")) {
                            throw IllegalStateException("El servidor devolvió una página web en lugar del archivo ($finalName). Completa la verificación en la página y vuelve a intentarlo.")
                        }
                    }

                    var appMsg: String? = null
                    var deviceMsg: String? = null
                    if (destination == ExternalDownloadDestination.APP_ONLY ||
                        destination == ExternalDownloadDestination.APP_AND_DEVICE
                    ) {
                        val imp = importExternalDownloadedFile(fast.file, finalName, finalMime)
                        if (imp.isSuccess) appMsg = imp.getOrNull()
                    }
                    if (destination == ExternalDownloadDestination.DEVICE_ONLY ||
                        destination == ExternalDownloadDestination.APP_AND_DEVICE ||
                        appMsg == null
                    ) {
                        val devRes = DeviceDownloadExporter.saveFileToDeviceDownloads(
                            context = app,
                            sourceFile = fast.file,
                            desiredFilename = finalName,
                            mimeType = finalMime
                        )
                        deviceMsg = devRes.displayLocation
                    }
                    Triple(finalName, appMsg, deviceMsg)
                }
                res.onSuccess { (finalName, appMsg, deviceMsg) ->
                    val msg = when {
                        appMsg != null && deviceMsg != null -> "$appMsg y en $deviceMsg"
                        appMsg != null -> appMsg
                        deviceMsg != null -> "Guardado en $deviceMsg ($finalName)"
                        else -> "Descarga completada: $finalName"
                    }
                    showSnackbar(msg)
                }.onFailure { err ->
                    if (err !is CancellationException && !externalWebDownloadCancelled) {
                        showSnackbar(err.message ?: "Error al descargar \"$safeName\"")
                    }
                }
            } finally {
                HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(targetTmp)
                runCatching { targetTmp.delete() }
                _externalWebDownloadState.value = ExternalWebBackgroundDownloadState()
                if (!_videoDownloaderState.value.isDownloading) {
                    VideoDownloadForegroundService.stop(app)
                }
            }
        }
    }

    fun cancelExternalWebBackgroundDownload() {
        externalWebDownloadCancelled = true
        externalWebDownloadJob?.cancel()
        externalWebDownloadJob = null
        _externalWebDownloadState.value = ExternalWebBackgroundDownloadState()
        if (!_videoDownloaderState.value.isDownloading) {
            VideoDownloadForegroundService.stop(getApplication())
        }
        showSnackbar("Descarga web cancelada")
    }

    @OptIn(UnstableApi::class)
    fun openVideoInEditor(video: VideoItem) {
        if (!com.example.data.model.KuroFeatureFlags.ENABLE_VIDEO_EDITOR) return
        videoEditorController.addKuroLibraryVideo(video)
        navigateToTab(NavTab.EDITOR)
    }

    suspend fun saveEditedVideoToKuro(file: File, filename: String): Result<VideoItem> {
        return videoLibraryManager.importVideoFile(
            sourceFile = file,
            displayFilename = filename,
            folderId = null,
            moveIfPossible = false
        ).onSuccess {
            refreshStorageStats()
        }
    }

    suspend fun exportEditedVideoToDevice(file: File, filename: String): Result<Unit> = runCatching {
        DeviceDownloadExporter.saveFileToDeviceDownloads(
            context = getApplication(),
            sourceFile = file,
            desiredFilename = filename
        )
    }

    fun openLibraryEnhancer(mangaId: String? = null) {
        val visualItems = mangas.value.filter { it.format.isMangaFormat }
        val resolvedId = mangaId?.takeIf { id -> visualItems.any { it.id == id } }
        val prev = _enhancerState.value
        _uiState.update { it.copy(selectedDetailsMangaId = null) }
        _enhancerState.value = LibraryEnhancerUiState(
            isOpen = true,
            selectedMangaId = resolvedId,
            selectedModelId = prev.selectedModelId,
            autoSelectModel = prev.autoSelectModel,
            downloadingModelId = prev.downloadingModelId,
            modelStates = prev.modelStates,
            deviceHardware = prev.deviceHardware,
            measuredBenchmarks = prev.measuredBenchmarks
        )
        refreshAiModelStates()
        if (resolvedId != null) {
            scanMangaForEnhancer(resolvedId)
        }
    }

    fun refreshAiModelStates() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<android.app.Application>()
            val inspected = LocalAiModelManager.inspectAllModels(app)
            val hardware = AiDeviceProfiler.inspectDeviceHardware(app)
            val benchmarks = AiDeviceProfiler.loadAllMeasuredBenchmarks(app)
            _enhancerState.update { cur ->
                val dlId = cur.downloadingModelId
                val merged = if (dlId != null) {
                    inspected.map { fresh ->
                        val active = cur.modelStates.firstOrNull { it.spec.id == fresh.spec.id }
                        if (fresh.spec.id == dlId && active != null && active.status == LocalAiModelInstallStatus.DOWNLOADING) {
                            active
                        } else {
                            fresh
                        }
                    }
                } else {
                    inspected
                }
                cur.copy(
                    modelStates = merged,
                    deviceHardware = hardware,
                    measuredBenchmarks = benchmarks
                )
            }
        }
    }

    fun selectAiModel(modelId: String) {
        if (_enhancerState.value.isProcessing) return
        val spec = AiModelCatalog.findById(modelId)
        if (!spec.isCompatible) return
        _enhancerState.update { cur ->
            cur.copy(
                selectedModelId = spec.id,
                autoSelectModel = false,
                previewError = null
            )
        }
    }

    fun setAiAutoSelectModel(enabled: Boolean) {
        if (_enhancerState.value.isProcessing) return
        val cur = _enhancerState.value
        val nextId = if (enabled) {
            val profile = AiRamBudgetManager.resolveProfile(getApplication(), AiTileQualityMode.BALANCED)
            AiModelCatalog.recommendBestModelForReport(
                report = cur.scanReport,
                hardware = cur.deviceHardware,
                installedStates = cur.modelStates,
                effectiveRamBudgetMb = profile.effectiveBudgetMb
            )
        } else {
            cur.selectedModelId
        }
        _enhancerState.update {
            it.copy(
                autoSelectModel = enabled,
                selectedModelId = nextId,
                previewError = null
            )
        }
    }

    fun downloadAiModel(spec: LocalAiModelSpec) {
        if (!spec.isCompatible) {
            showSnackbar(
                spec.incompatibilityReason.ifBlank {
                    "Este modelo no es compatible con tu dispositivo/motor."
                }
            )
            return
        }
        if (_enhancerState.value.downloadingModelId != null) return
        aiModelDownloadJob?.cancel()
        _enhancerState.update { cur ->
            val updatedStates = cur.modelStates.map { ms ->
                if (ms.spec.id == spec.id) {
                    ms.copy(
                        status = LocalAiModelInstallStatus.DOWNLOADING,
                        downloadedBytes = 0L,
                        totalBytes = spec.expectedBytes,
                        errorMessage = null
                    )
                } else ms
            }
            cur.copy(
                selectedModelId = spec.id,
                autoSelectModel = false,
                downloadingModelId = spec.id,
                modelStates = updatedStates
            )
        }
        aiModelDownloadJob = viewModelScope.launch {
            runCatching {
                LocalAiModelManager.downloadAndVerifyModel(
                    context = getApplication(),
                    spec = spec,
                    onProgress = { done, total ->
                        _enhancerState.update { cur ->
                            cur.copy(
                                modelStates = cur.modelStates.map { ms ->
                                    if (ms.spec.id == spec.id) {
                                        ms.copy(
                                            status = LocalAiModelInstallStatus.DOWNLOADING,
                                            downloadedBytes = done,
                                            totalBytes = total.coerceAtLeast(1L),
                                            errorMessage = null
                                        )
                                    } else ms
                                }
                            )
                        }
                    }
                )
            }.onSuccess { verifiedState ->
                _enhancerState.update { cur ->
                    cur.copy(
                        downloadingModelId = null,
                        modelStates = cur.modelStates.map { ms ->
                            if (ms.spec.id == spec.id) verifiedState else ms
                        }
                    )
                }
                showSnackbar("Modelo ${spec.displayName} descargado y verificado localmente.")
            }.onFailure { err ->
                if (err is CancellationException) {
                    _enhancerState.update { it.copy(downloadingModelId = null) }
                    refreshAiModelStates()
                    return@onFailure
                }
                _enhancerState.update { cur ->
                    cur.copy(
                        downloadingModelId = null,
                        modelStates = cur.modelStates.map { ms ->
                            if (ms.spec.id == spec.id) {
                                ms.copy(
                                    status = LocalAiModelInstallStatus.ERROR,
                                    errorMessage = err.message ?: "Error al descargar modelo ONNX."
                                )
                            } else ms
                        }
                    )
                }
            }
        }
    }

    fun cancelAiModelDownload() {
        aiModelDownloadJob?.cancel()
        aiModelDownloadJob = null
        _enhancerState.update { it.copy(downloadingModelId = null) }
        refreshAiModelStates()
    }

    fun deleteAiModel(spec: LocalAiModelSpec) {
        if (_enhancerState.value.isProcessing || _enhancerState.value.downloadingModelId == spec.id) return
        viewModelScope.launch {
            val freshState = LocalAiModelManager.deleteModel(getApplication(), spec)
            _enhancerState.update { cur ->
                val clearPreview = cur.previewResult?.modelDisplayName == spec.displayName
                cur.copy(
                    modelStates = cur.modelStates.map { ms ->
                        if (ms.spec.id == spec.id) freshState else ms
                    },
                    previewResult = if (clearPreview) null else cur.previewResult
                )
            }
            showSnackbar("Modelo ${spec.displayName} eliminado del teléfono.")
        }
    }

    fun selectEnhancerManga(mangaId: String) {
        if (_enhancerState.value.isProcessing) return
        _enhancerState.update { cur ->
            LibraryEnhancerUiState(
                isOpen = true,
                selectedMangaId = mangaId,
                deviceSourceManga = null,
                isDeviceSource = false,
                selectedModelId = cur.selectedModelId,
                autoSelectModel = cur.autoSelectModel,
                modelStates = cur.modelStates,
                deviceHardware = cur.deviceHardware,
                measuredBenchmarks = cur.measuredBenchmarks,
                downloadingModelId = cur.downloadingModelId
            )
        }
        refreshAiModelStates()
        scanMangaForEnhancer(mangaId)
    }

    fun loadDeviceImagesForEnhancer(uris: List<Uri>, append: Boolean = false) {
        if (_enhancerState.value.isProcessing || uris.isEmpty()) return
        enhancerScanJob?.cancel()
        enhancerOrigPreviewJob?.cancel()
        enhancerPreviewJob?.cancel()
        val existingDeviceManga = if (append && _enhancerState.value.isDeviceSource) {
            _enhancerState.value.deviceSourceManga
        } else null
        _enhancerState.update { cur ->
            LibraryEnhancerUiState(
                isOpen = true,
                isDeviceSource = true,
                isScanning = true,
                selectedMangaId = existingDeviceManga?.id,
                deviceSourceManga = existingDeviceManga,
                selectedModelId = cur.selectedModelId,
                autoSelectModel = cur.autoSelectModel,
                modelStates = cur.modelStates,
                deviceHardware = cur.deviceHardware,
                measuredBenchmarks = cur.measuredBenchmarks,
                downloadingModelId = cur.downloadingModelId
            )
        }
        refreshAiModelStates()
        viewModelScope.launch {
            runCatching {
                MangaQualityEnhancerEngine.prepareDeviceImagesMangaItem(
                    context = getApplication(),
                    uris = uris,
                    appendToExisting = existingDeviceManga
                )
            }.onSuccess { deviceManga ->
                _enhancerState.update { cur ->
                    if (!cur.isOpen) cur
                    else cur.copy(
                        selectedMangaId = deviceManga.id,
                        deviceSourceManga = deviceManga,
                        isDeviceSource = true
                    )
                }
                scanMangaForEnhancer(deviceManga.id, overrideManga = deviceManga)
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _enhancerState.update { cur ->
                    cur.copy(
                        isScanning = false,
                        scanError = err.message ?: "No se pudieron cargar las imágenes del dispositivo."
                    )
                }
            }
        }
    }

    private fun scanMangaForEnhancer(mangaId: String, overrideManga: MangaItem? = null) {
        enhancerScanJob?.cancel()
        enhancerOrigPreviewJob?.cancel()
        enhancerPreviewJob?.cancel()
        val manga = overrideManga
            ?: _enhancerState.value.deviceSourceManga?.takeIf { it.id == mangaId }
            ?: mangas.value.firstOrNull { it.id == mangaId }
            ?: return
        _enhancerState.update {
            it.copy(
                isScanning = true,
                scanReport = null,
                scanError = null,
                originalPreviewBitmap = null,
                previewResult = null,
                previewError = null,
                previewProgressText = "",
                processError = null,
                completedResult = null,
                exportedToDeviceLocation = null
            )
        }
        enhancerScanJob = viewModelScope.launch {
            runCatching {
                MangaQualityEnhancerEngine.scanMangaQuality(getApplication(), manga)
            }.onSuccess { report ->
                val profile = AiRamBudgetManager.resolveProfile(getApplication(), AiTileQualityMode.BALANCED)
                _enhancerState.update { cur ->
                    if (cur.selectedMangaId != mangaId) cur
                    else {
                        val nextModelId = if (cur.autoSelectModel) {
                            AiModelCatalog.recommendBestModelForReport(
                                report = report,
                                hardware = cur.deviceHardware,
                                installedStates = cur.modelStates,
                                effectiveRamBudgetMb = profile.effectiveBudgetMb
                            )
                        } else {
                            cur.selectedModelId
                        }
                        cur.copy(
                            isScanning = false,
                            scanReport = report,
                            scanError = null,
                            selectedModelId = nextModelId
                        )
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _enhancerState.update { cur ->
                    if (cur.selectedMangaId != mangaId) cur
                    else cur.copy(
                        isScanning = false,
                        scanError = err.message ?: "No se pudo analizar la resolución del archivo."
                    )
                }
            }
        }
    }

    fun loadEnhancerOriginalPreview(manga: MangaItem, pageNumber: Int) {
        enhancerOrigPreviewJob?.cancel()
        enhancerOrigPreviewJob = viewModelScope.launch {
            val bmp = runCatching {
                MangaQualityEnhancerEngine.loadOriginalPreviewBitmap(getApplication(), manga, pageNumber)
            }.getOrNull()
            _enhancerState.update { cur ->
                if (!cur.isOpen || cur.selectedMangaId != manga.id) cur
                else cur.copy(originalPreviewBitmap = bmp)
            }
        }
    }

    fun clearEnhancerPreview() {
        enhancerPreviewJob?.cancel()
        _enhancerState.update { cur ->
            cur.copy(
                isPreviewLoading = false,
                previewProgressText = "",
                previewResult = null,
                previewError = null
            )
        }
    }

    fun requestEnhancerPreview(
        manga: MangaItem,
        pageNumber: Int,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode
    ) {
        enhancerPreviewJob?.cancel()
        _enhancerState.update {
            it.copy(
                isPreviewLoading = true,
                previewProgressText = "Iniciando red neuronal…",
                previewError = null
            )
        }
        enhancerPreviewJob = viewModelScope.launch {
            runCatching {
                MangaQualityEnhancerEngine.renderAiPreviewComparison(
                    context = getApplication(),
                    manga = manga,
                    pageNumber = pageNumber,
                    modelSpec = modelSpec,
                    outputScale = outputScale,
                    tileMode = tileMode,
                    onTileProgress = { doneTiles, totalTiles, _ ->
                        _enhancerState.update { cur ->
                            if (!cur.isOpen || cur.selectedMangaId != manga.id) cur
                            else cur.copy(previewProgressText = "Bloque $doneTiles/$totalTiles")
                        }
                    }
                )
            }.onSuccess { preview ->
                _enhancerState.update { cur ->
                    if (!cur.isOpen || cur.selectedMangaId != manga.id) cur
                    else cur.copy(
                        isPreviewLoading = false,
                        previewProgressText = "",
                        previewResult = preview,
                        previewError = null
                    )
                }
                refreshAiModelStates()
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _enhancerState.update { cur ->
                    if (!cur.isOpen || cur.selectedMangaId != manga.id) cur
                    else cur.copy(
                        isPreviewLoading = false,
                        previewProgressText = "",
                        previewError = err.message ?: "No se pudo mejorar la imagen con IA."
                    )
                }
            }
        }
    }

    fun startMangaEnhancement(
        manga: MangaItem,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode,
        onlyLowQualityPages: Boolean,
        replaceExisting: Boolean
    ) {
        if (_enhancerState.value.isProcessing) return
        enhancerRunJob?.cancel()
        _enhancerState.update {
            it.copy(
                isProcessing = true,
                progressDone = 0,
                progressTotal = manga.pageCount.coerceAtLeast(1),
                progressText = "Preparando superresolución IA local…",
                processError = null,
                completedResult = null
            )
        }
        enhancerRunJob = viewModelScope.launch {
            runCatching {
                MangaQualityEnhancerEngine.enhanceMangaWithAi(
                    context = getApplication(),
                    manga = manga,
                    modelSpec = modelSpec,
                    outputScale = outputScale,
                    tileMode = tileMode,
                    onlyLowQualityPages = onlyLowQualityPages,
                    replaceExisting = replaceExisting,
                    onProgress = { done, total, text ->
                        _enhancerState.update { cur ->
                            cur.copy(
                                progressDone = done,
                                progressTotal = total,
                                progressText = text
                            )
                        }
                    }
                )
            }.onSuccess { result ->
                val savedManga = result.updatedOrCreatedManga
                repository.saveManga(savedManga)
                val existingOffline = offlineStatusStore.getRecord(savedManga.id)
                if (result.replacedOriginal && existingOffline != null) {
                    offlineStatusStore.recordComplete(
                        mangaId = savedManga.id,
                        expectedUnits = savedManga.pageCount,
                        sourceUrl = existingOffline.sourceUrl,
                        originalResCount = savedManga.pageCount,
                        smallOnlyCount = 0
                    )
                } else if (!result.replacedOriginal) {
                    offlineStatusStore.recordComplete(
                        mangaId = savedManga.id,
                        expectedUnits = savedManga.pageCount,
                        sourceUrl = existingOffline?.sourceUrl ?: "",
                        originalResCount = savedManga.pageCount,
                        smallOnlyCount = 0
                    )
                }
                refreshStorageStats()
                refreshAiModelStates()
                _enhancerState.update {
                    it.copy(
                        isProcessing = false,
                        progressDone = result.totalPages,
                        progressTotal = result.totalPages,
                        progressText = "Completado",
                        completedResult = result
                    )
                }
                showSnackbar(
                    if (result.replacedOriginal) {
                        "\"${savedManga.title}\" mejorado con IA (${result.enhancedPagesCount} pág.)."
                    } else {
                        "Copia IA creada: \"${savedManga.title}\" (${result.enhancedPagesCount} pág. mejoradas)."
                    }
                )
            }.onFailure { err ->
                if (err is CancellationException) {
                    _enhancerState.update {
                        it.copy(isProcessing = false, progressText = "Cancelado")
                    }
                    return@onFailure
                }
                _enhancerState.update {
                    it.copy(
                        isProcessing = false,
                        processError = err.message ?: "Error al ejecutar la mejora con IA local."
                    )
                }
            }
        }
    }

    fun cancelMangaEnhancement() {
        enhancerRunJob?.cancel()
        enhancerRunJob = null
        _enhancerState.update {
            it.copy(isProcessing = false, progressText = "")
        }
    }

    fun exportSinglePreviewBitmapToDevice(bitmap: android.graphics.Bitmap, baseTitle: String) {
        val state = _enhancerState.value
        if (state.isExportingToDevice) return
        _enhancerState.update { it.copy(isExportingToDevice = true) }
        viewModelScope.launch {
            runCatching {
                MangaQualityEnhancerEngine.exportBitmapToDownloads(
                    context = getApplication(),
                    bitmap = bitmap,
                    baseTitle = baseTitle
                )
            }.onSuccess { res ->
                _enhancerState.update {
                    it.copy(
                        isExportingToDevice = false,
                        exportedToDeviceLocation = res.displayLocation
                    )
                }
                showSnackbar("Guardado en ${res.displayLocation}")
            }.onFailure { err ->
                _enhancerState.update { it.copy(isExportingToDevice = false) }
                showSnackbar(err.message ?: "No se pudo guardar en Descargas.")
            }
        }
    }

    fun exportEnhancedResultToDevice(
        manga: MangaItem,
        exportIndividual: Boolean = false,
        archiveExt: String = "cbz"
    ) {
        val state = _enhancerState.value
        if (state.isExportingToDevice) return
        _enhancerState.update { it.copy(isExportingToDevice = true) }
        viewModelScope.launch {
            runCatching {
                MangaQualityEnhancerEngine.exportEnhancedPagesToDownloads(
                    context = getApplication(),
                    resultManga = manga,
                    exportIndividualImages = exportIndividual,
                    archiveExt = archiveExt
                )
            }.onSuccess { exported ->
                val summaryLoc = if (exported.size == 1) {
                    exported.first().displayLocation
                } else {
                    "Descargas/Kuro (${exported.size} archivos)"
                }
                _enhancerState.update {
                    it.copy(
                        isExportingToDevice = false,
                        exportedToDeviceLocation = summaryLoc
                    )
                }
                showSnackbar("Guardado en $summaryLoc")
            }.onFailure { err ->
                _enhancerState.update { it.copy(isExportingToDevice = false) }
                showSnackbar(err.message ?: "No se pudo guardar en Descargas.")
            }
        }
    }

    fun dismissLibraryEnhancer() {
        enhancerScanJob?.cancel()
        enhancerOrigPreviewJob?.cancel()
        enhancerPreviewJob?.cancel()
        enhancerRunJob?.cancel()
        aiModelDownloadJob?.cancel()
        _enhancerState.value = LibraryEnhancerUiState()
    }

    fun showSnackbar(msg: String) {
        pendingUndoAction = null
        _uiState.update { it.copy(snackbarMessage = msg, snackbarActionLabel = null) }
    }

    fun showSnackbarWithUndo(msg: String, actionLabel: String = "Deshacer") {
        _uiState.update { it.copy(snackbarMessage = msg, snackbarActionLabel = actionLabel) }
    }

    fun consumeSnackbar() = _uiState.update { it.copy(snackbarMessage = null, snackbarActionLabel = null) }

    // -------------------------------------------------------------------------
    // Music Zone, Kuro Music Experience, Downloader, Player & Lyrics Actions
    // -------------------------------------------------------------------------

    fun setVideosZoneSection(section: String) {
        _uiState.update { it.copy(videosZoneSection = if (section == "music") "music" else "videos") }
    }

    fun selectKuroMusicTab(tab: KuroMusicTab) {
        _kuroMusicTab.value = tab
    }

    fun completeYtmSignIn(rawCookies: String) {
        val saved = kuroMusicInnertube.accountManager.saveSessionCookies(rawCookies)
        if (!saved) {
            showSnackbar("No se detectó una sesión activa de YouTube Music.")
            return
        }
        viewModelScope.launch {
            kuroMusicInnertube.fetchAccountProfile()
            kuroMusicInnertube.fetchAvailableChannels().onSuccess { ch -> _ytmChannels.value = ch }
            showSnackbar("Cuenta de YouTube Music conectada")
            refreshMusicHome()
            loadYtmLibrary(force = true)
        }
    }

    fun selectYtmChannel(channel: YtmChannelOption) {
        kuroMusicInnertube.selectChannel(channel)
        _ytmChannels.update { list -> list.map { it.copy(isSelected = it.pageId == channel.pageId && it.name == channel.name) } }
        viewModelScope.launch {
            kuroMusicInnertube.fetchAccountProfile()
            refreshMusicHome()
            loadYtmLibrary(force = true)
            showSnackbar("Canal cambiado a ${channel.name}")
        }
    }

    fun signOutYtmAccount() {
        ytmLibraryJob?.cancel()
        kuroMusicInnertube.accountManager.signOut(clearWebCookies = true)
        _ytmLibraryState.value = YtmAccountLibraryState()
        _ytmChannels.value = emptyList()
        showSnackbar("Sesión de YouTube Music cerrada")
        refreshMusicHome()
    }

    fun loadYtmLibraryIfNeeded() {
        if (!ytmAccountSession.value.isSignedIn) return
        val cur = _ytmLibraryState.value
        if (cur.isLoading) return
        if (cur.playlists.isNotEmpty() || cur.albums.isNotEmpty() || cur.historyTracks.isNotEmpty() || cur.artists.isNotEmpty()) {
            return
        }
        loadYtmLibrary(force = true)
    }

    fun loadYtmLibrary(force: Boolean = true) {
        if (!ytmAccountSession.value.isSignedIn) {
            _ytmLibraryState.value = YtmAccountLibraryState()
            _ytmChannels.value = emptyList()
            return
        }
        if (!force && _ytmLibraryState.value.isLoading) return
        ytmLibraryJob?.cancel()
        _ytmLibraryState.update { it.copy(isLoading = true, error = null) }
        ytmLibraryJob = viewModelScope.launch {
            if (ytmAccountSession.value.accountName.isBlank()) {
                kuroMusicInnertube.fetchAccountProfile()
            }
            if (_ytmChannels.value.isEmpty()) {
                kuroMusicInnertube.fetchAvailableChannels().onSuccess { ch -> _ytmChannels.value = ch }
            }
            val res = kuroMusicInnertube.fetchUserYtmLibrary()
            res.onSuccess { lib ->
                _ytmLibraryState.value = lib
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _ytmLibraryState.update {
                    it.copy(
                        isLoading = false,
                        error = err.message ?: "No se pudo sincronizar tu biblioteca de YouTube Music."
                    )
                }
            }
        }
    }

    fun loadMusicHomeIfNeeded() {
        val st = _musicHomeUiState.value
        if (st.feed.shelves.isEmpty() && !st.isLoading) {
            refreshMusicHome()
        }
    }

    fun refreshMusicHome() {
        musicHomeJob?.cancel()
        val chipParams = _musicHomeUiState.value.selectedChipParams
        _musicHomeUiState.update { it.copy(isLoading = true, error = null) }
        musicHomeJob = viewModelScope.launch {
            val res = kuroMusicInnertube.fetchHomeFeed(chipParams = chipParams)
            res.onSuccess { feed ->
                _musicHomeUiState.update {
                    it.copy(feed = feed, isLoading = false, error = null)
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _musicHomeUiState.update {
                    it.copy(isLoading = false, error = err.message ?: "Sin conexión para cargar el inicio.")
                }
            }
        }
    }

    fun selectMusicHomeChip(chip: KuroMusicHomeChip?) {
        _musicHomeUiState.update { it.copy(selectedChipParams = chip?.params) }
        refreshMusicHome()
    }

    fun loadMoreMusicHome() {
        val cur = _musicHomeUiState.value
        val token = cur.feed.continuationToken?.takeIf { it.isNotBlank() } ?: return
        if (cur.isLoading) return
        _musicHomeUiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val res = kuroMusicInnertube.fetchHomeFeed(continuation = token)
            res.onSuccess { more ->
                _musicHomeUiState.update { st ->
                    st.copy(
                        feed = st.feed.copy(
                            shelves = st.feed.shelves + more.shelves,
                            continuationToken = more.continuationToken
                        ),
                        isLoading = false
                    )
                }
            }.onFailure {
                _musicHomeUiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun loadMusicExploreIfNeeded() {
        val st = _musicExploreUiState.value
        if (st.sections.isEmpty() && !st.isLoading) {
            refreshMusicExplore()
        }
    }

    fun refreshMusicExplore() {
        musicExploreJob?.cancel()
        _musicExploreUiState.update { it.copy(isLoading = true, error = null) }
        musicExploreJob = viewModelScope.launch {
            val res = kuroMusicInnertube.fetchExploreMoodsAndGenres()
            res.onSuccess { sections ->
                _musicExploreUiState.update { it.copy(sections = sections, isLoading = false, error = null) }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _musicExploreUiState.update {
                    it.copy(isLoading = false, error = err.message ?: "No se pudo cargar Explorar.")
                }
            }
        }
    }

    fun openMoodGenre(mood: KuroMusicMoodGenre) {
        _musicExploreUiState.update {
            it.copy(selectedMood = mood, moodShelves = emptyList(), isLoadingMoodDetail = true)
        }
        viewModelScope.launch {
            val res = kuroMusicInnertube.fetchMoodDetailShelves(mood.browseId, mood.params)
            _musicExploreUiState.update {
                it.copy(
                    moodShelves = res.getOrDefault(emptyList()),
                    isLoadingMoodDetail = false
                )
            }
        }
    }

    fun closeMoodDetail() {
        _musicExploreUiState.update { it.copy(selectedMood = null, moodShelves = emptyList(), isLoadingMoodDetail = false) }
    }

    fun openMusicBrowseItem(browseId: String, titleHint: String = "") {
        if (browseId.isBlank()) return
        musicDetailJob?.cancel()
        _musicDetailUiState.update { it.copy(isLoading = true, error = null) }
        musicDetailJob = viewModelScope.launch {
            val res = kuroMusicInnertube.fetchDetailPage(browseId)
            res.onSuccess { page ->
                val adjusted = if (page.title.isBlank() && titleHint.isNotBlank()) {
                    page.copy(title = titleHint)
                } else page
                _musicDetailUiState.update {
                    it.copy(stack = it.stack + adjusted, isLoading = false, error = null)
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _musicDetailUiState.update {
                    it.copy(isLoading = false, error = err.message ?: "No se pudo abrir $titleHint.")
                }
            }
        }
    }

    fun closeMusicDetailPage() {
        musicDetailJob?.cancel()
        _musicDetailUiState.update { st ->
            if (st.stack.isNotEmpty()) {
                st.copy(stack = st.stack.dropLast(1), isLoading = false, error = null)
            } else {
                st.copy(isLoading = false, error = null)
            }
        }
    }

    fun openMusicPlayerSheet(openToLyrics: Boolean = false) {
        _uiState.update { it.copy(showMusicPlayerSheet = true, musicPlayerOpenToLyrics = openToLyrics) }
    }

    fun dismissMusicPlayerSheet() {
        _uiState.update { it.copy(showMusicPlayerSheet = false, musicPlayerOpenToLyrics = false) }
    }

    fun totalMusicLibraryBytes(): Long = musicLibraryManager.totalMusicBytes()

    fun getMusicArtists(): List<com.example.data.music.MusicArtistSummary> =
        musicLibraryManager.groupArtists()

    fun getMusicAlbums(): List<com.example.data.music.MusicAlbumSummary> =
        musicLibraryManager.groupAlbums()

    fun selectMusicSearchFilter(filter: KuroMusicSearchFilter) {
        _musicSearchUiState.update { it.copy(filter = filter) }
    }

    fun onMusicSearchQueryChange(query: String) {
        _musicSearchUiState.update { it.copy(query = query) }
        musicSuggestionsJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2 || trimmed.startsWith("http", ignoreCase = true)) {
            _musicSearchUiState.update { it.copy(suggestions = emptyList()) }
            return
        }
        musicSuggestionsJob = viewModelScope.launch {
            delay(260L)
            val sug = kuroMusicInnertube.fetchSearchSuggestions(trimmed).getOrDefault(emptyList())
            _musicSearchUiState.update { it.copy(suggestions = sug) }
        }
    }

    fun submitMusicSearch(filterType: MusicSearchResultType? = null) {
        submitMusicSearch(_musicSearchUiState.value.query, filterType)
    }

    fun submitMusicSearch(query: String, filterType: MusicSearchResultType? = null) {
        val clean = query.trim()
        if (clean.isBlank()) return
        musicSearchJob?.cancel()
        musicSuggestionsJob?.cancel()
        val activeFilter = when (filterType) {
            MusicSearchResultType.TRACK -> KuroMusicSearchFilter.SONGS
            MusicSearchResultType.ALBUM -> KuroMusicSearchFilter.ALBUMS
            MusicSearchResultType.PLAYLIST -> KuroMusicSearchFilter.PLAYLISTS
            MusicSearchResultType.ARTIST -> KuroMusicSearchFilter.ARTISTS
            null -> _musicSearchUiState.value.filter
        }
        _musicSearchUiState.update {
            it.copy(query = clean, filter = activeFilter, suggestions = emptyList(), isSearching = true, error = null)
        }
        viewModelScope.launch {
            if (!clean.startsWith("http", ignoreCase = true)) {
                musicLibraryManager.addSearchHistory(clean)
            }
        }
        musicSearchJob = viewModelScope.launch {
            val res = kuroMusicInnertube.searchKuroMusic(clean, activeFilter)
            res.onSuccess { resp ->
                if (resp.results.isNotEmpty() || resp.topResult != null) {
                    _musicSearchUiState.update {
                        it.copy(
                            isSearching = false,
                            topResult = resp.topResult,
                            results = resp.results,
                            error = null
                        )
                    }
                } else {
                    val fallback = musicDownloaderService.searchMusic(clean, filterType).getOrDefault(emptyList())
                    _musicSearchUiState.update {
                        it.copy(
                            isSearching = false,
                            topResult = null,
                            results = fallback,
                            error = if (fallback.isEmpty()) "No se encontraron resultados para \"$clean\"." else null
                        )
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                val fallback = musicDownloaderService.searchMusic(clean, filterType)
                fallback.onSuccess { items ->
                    _musicSearchUiState.update {
                        it.copy(
                            isSearching = false,
                            topResult = null,
                            results = items,
                            error = if (items.isEmpty()) "No se encontraron resultados para \"$clean\"." else null
                        )
                    }
                }.onFailure {
                    _musicSearchUiState.update {
                        it.copy(isSearching = false, error = err.message ?: "Error al buscar música.")
                    }
                }
            }
        }
    }

    fun selectMusicSearchHistory(query: String) {
        onMusicSearchQueryChange(query)
        submitMusicSearch(query, null)
    }

    fun removeMusicSearchHistory(query: String) {
        viewModelScope.launch { musicLibraryManager.removeSearchHistory(query) }
    }

    fun clearMusicSearchHistory() {
        viewModelScope.launch { musicLibraryManager.clearSearchHistory() }
    }

    fun clearMusicSearch() {
        musicSearchJob?.cancel()
        musicSuggestionsJob?.cancel()
        _musicSearchUiState.update {
            MusicSearchUiState(filter = it.filter)
        }
    }

    fun downloadMusicSearchResult(result: MusicSearchResult, targetPlaylistId: String? = null) {
        musicDownloaderService.enqueueTracks(listOf(result), targetPlaylistId)
        showSnackbar("\"${result.title}\" añadida a la cola de descargas")
    }

    fun downloadMusicTrack(track: MusicTrack) {
        val videoId = track.sourceVideoId
        if (videoId.isBlank()) {
            showSnackbar("No se puede descargar esta pista sin ID de origen.")
            return
        }
        val res = MusicSearchResult(
            id = videoId,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationSec = (track.durationMs / 1000L).coerceAtLeast(0L),
            thumbnailUrl = track.thumbnailUrl,
            sourceUrl = track.sourceUrl.ifBlank { "https://music.youtube.com/watch?v=$videoId" },
            type = MusicSearchResultType.TRACK,
            isExplicit = track.isExplicit
        )
        downloadMusicSearchResult(res, null)
    }

    fun expandAndDownloadMusicCollection(collection: MusicSearchResult, targetPlaylistId: String? = null) {
        expandAndDownloadMusicCollection(collection = collection, createPlaylist = targetPlaylistId == null)
    }

    fun expandAndDownloadMusicCollection(collection: MusicSearchResult, createPlaylist: Boolean) {
        viewModelScope.launch {
            showSnackbar("Cargando pistas de \"${collection.title}\"…")
            val expanded = musicDownloaderService.expandCollectionTracks(collection)
            expanded.onSuccess { items ->
                if (items.isEmpty()) {
                    showSnackbar("No se encontraron pistas descargables en \"${collection.title}\".")
                    return@onSuccess
                }
                val plId = if (createPlaylist) {
                    musicLibraryManager.createPlaylist(
                        name = collection.title,
                        description = "Importada desde Kuro Music"
                    ).id
                } else null
                musicDownloaderService.enqueueTracks(items, targetPlaylistId = plId)
                showSnackbar("${items.size} pista(s) añadidas a la cola de descargas")
            }.onFailure { err ->
                showSnackbar(err.message ?: "No se pudieron obtener las pistas.")
            }
        }
    }

    fun cancelMusicDownloadTask(taskId: String) = musicDownloaderService.cancelTask(taskId)

    fun retryMusicDownloadTask(taskId: String) = musicDownloaderService.retryTask(taskId)

    fun clearFinishedMusicDownloads() = musicDownloaderService.clearFinishedTasks()

    fun playStreamOrLocalMusicTrack(track: MusicTrack, queue: List<MusicTrack>) {
        val localByVid = musicTracks.value.filter { it.sourceVideoId.isNotBlank() }.associateBy { it.sourceVideoId }
        val hydratedQueue = queue.ifEmpty { listOf(track) }.map { item ->
            localByVid[item.sourceVideoId]?.takeIf { it.filePath.isNotBlank() } ?: item
        }
        val idx = hydratedQueue.indexOfFirst {
            it.id == track.id || (track.sourceVideoId.isNotBlank() && it.sourceVideoId == track.sourceVideoId)
        }.coerceAtLeast(0)
        musicPlayerController.playTracks(hydratedQueue, idx, shuffle = false)
    }

    fun playMusicTracks(tracks: List<MusicTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        musicPlayerController.playTracks(tracks, startIndex, shuffle)
    }

    fun addMusicNextInQueue(track: MusicTrack) {
        musicPlayerController.addNextInQueue(track)
        showSnackbar("\"${track.title}\" se reproducirá a continuación")
    }

    fun addMusicToQueueEnd(track: MusicTrack) {
        musicPlayerController.addToQueueEnd(track)
        showSnackbar("\"${track.title}\" añadida a la cola")
    }

    fun toggleMusicFavorite(trackId: String) {
        viewModelScope.launch {
            musicLibraryManager.toggleFavorite(trackId)
        }
    }

    fun updateMusicTrackMetadata(trackId: String, title: String, artist: String, album: String) {
        viewModelScope.launch {
            musicLibraryManager.updateTrackMetadata(trackId, title, artist, album)
            showSnackbar("Información de canción actualizada")
        }
    }

    fun deleteMusicTrack(trackId: String) {
        viewModelScope.launch {
            musicLibraryManager.deleteTracks(setOf(trackId), musicLyricsStore)
            showSnackbar("Canción eliminada")
        }
    }

    fun importLocalMusicFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = musicLibraryManager.importLocalAudioUris(uris)
            if (imported.isNotEmpty()) {
                showSnackbar("${imported.size} pista(s) importada(s) a Kuro Music")
            } else {
                showSnackbar("No se pudieron importar los archivos de audio seleccionados")
            }
        }
    }

    fun createMusicPlaylist(name: String, initialTrackIds: List<String> = emptyList()) {
        viewModelScope.launch {
            musicLibraryManager.createPlaylist(name, initialTrackIds = initialTrackIds)
            showSnackbar("Playlist \"$name\" creada")
        }
    }

    fun createMusicPlaylistWithTrack(name: String, trackId: String) {
        viewModelScope.launch {
            musicLibraryManager.createPlaylist(name, initialTrackIds = listOf(trackId))
            showSnackbar("Playlist \"$name\" creada y pista añadida")
        }
    }

    fun renameMusicPlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            musicLibraryManager.renamePlaylist(playlistId, newName)
        }
    }

    fun deleteMusicPlaylist(playlistId: String) {
        viewModelScope.launch {
            musicLibraryManager.deletePlaylist(playlistId)
            showSnackbar("Playlist eliminada")
        }
    }

    fun addMusicTrackToPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            musicLibraryManager.addTrackToPlaylist(playlistId, trackId)
            showSnackbar("Añadida a la playlist")
        }
    }

    fun removeMusicTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            musicLibraryManager.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun openLyricsForTrack(track: MusicTrack) {
        val currentId = musicPlayerState.value.currentTrack?.id
        if (currentId != track.id) {
            val all = musicTracks.value
            val idx = all.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            musicPlayerController.playTracks(all.ifEmpty { listOf(track) }, idx, false)
        }
        openMusicPlayerSheet(openToLyrics = true)
    }

    private fun loadLyricsForTrack(track: MusicTrack?) {
        val trackId = track?.id
        if (trackId.isNullOrBlank()) {
            _musicLyricsUiState.value = MusicLyricsUiState()
            return
        }
        _musicLyricsUiState.update { it.copy(trackId = trackId, isLoading = true, searchResults = emptyList(), searchError = null) }
        viewModelScope.launch {
            val existing = musicLyricsStore.loadLyrics(trackId)
            if (existing != null) {
                if (_musicLyricsUiState.value.trackId == trackId) {
                    _musicLyricsUiState.update { it.copy(entry = existing, isLoading = false) }
                }
                return@launch
            }

            // Auto-fetch once when no saved lyrics exist yet; never overwrites manual/saved entries
            val autoRes = musicLyricsStore.searchOnlineLyrics(
                trackTitle = track.title,
                artistName = track.artist,
                videoId = track.sourceVideoId.takeIf { it.isNotBlank() },
                innertubeService = kuroMusicInnertube
            ).getOrDefault(emptyList())

            val best = autoRes.firstOrNull { it.isSynced } ?: autoRes.firstOrNull()
            val savedAuto = if (best != null && musicLyricsStore.loadLyrics(trackId) == null) {
                val content = best.syncedLyrics.ifBlank { best.plainLyrics }
                if (content.isNotBlank()) {
                    musicLyricsStore.saveLyrics(
                        trackId = trackId,
                        rawTextOrLrc = content,
                        isManualEdited = false,
                        sourceLabel = if (best.isSynced) "${best.sourceTag} (Sync)" else best.sourceTag
                    )
                } else null
            } else {
                musicLyricsStore.loadLyrics(trackId)
            }

            if (_musicLyricsUiState.value.trackId == trackId) {
                _musicLyricsUiState.update { it.copy(entry = savedAuto, isLoading = false) }
            }
        }
    }

    fun saveMusicLyricsManual(trackId: String, rawText: String) {
        viewModelScope.launch {
            val saved = musicLyricsStore.saveLyrics(
                trackId = trackId,
                rawTextOrLrc = rawText,
                isManualEdited = true,
                sourceLabel = "Manual"
            )
            if (_musicLyricsUiState.value.trackId == trackId) {
                _musicLyricsUiState.update { it.copy(entry = saved) }
            }
            showSnackbar("Letra guardada offline")
        }
    }

    fun applySearchedMusicLyrics(trackId: String, candidate: MusicLyricsSearchCandidate) {
        viewModelScope.launch {
            val content = candidate.syncedLyrics.ifBlank { candidate.plainLyrics }
            val saved = musicLyricsStore.saveLyrics(
                trackId = trackId,
                rawTextOrLrc = content,
                isManualEdited = false,
                sourceLabel = if (candidate.isSynced) "${candidate.sourceTag} (Sincronizada)" else candidate.sourceTag
            )
            if (_musicLyricsUiState.value.trackId == trackId) {
                _musicLyricsUiState.update { it.copy(entry = saved) }
            }
            showSnackbar("Letra guardada offline")
        }
    }

    fun adjustMusicLyricsOffset(trackId: String, newOffsetMs: Long) {
        viewModelScope.launch {
            val updated = musicLyricsStore.updateLyricsOffset(trackId, newOffsetMs)
            if (updated != null && _musicLyricsUiState.value.trackId == trackId) {
                _musicLyricsUiState.update { it.copy(entry = updated) }
            }
        }
    }

    fun deleteMusicLyrics(trackId: String) {
        viewModelScope.launch {
            musicLyricsStore.deleteLyrics(trackId)
            if (_musicLyricsUiState.value.trackId == trackId) {
                _musicLyricsUiState.update { it.copy(entry = null) }
            }
            showSnackbar("Letra eliminada")
        }
    }

    fun searchMusicLyricsOnline(track: MusicTrack, customQuery: String) {
        musicLyricsSearchJob?.cancel()
        _musicLyricsUiState.update { it.copy(isSearching = true, searchResults = emptyList(), searchError = null) }
        musicLyricsSearchJob = viewModelScope.launch {
            val res = musicLyricsStore.searchOnlineLyrics(
                trackTitle = track.title,
                artistName = track.artist,
                customQuery = customQuery,
                videoId = track.sourceVideoId.takeIf { it.isNotBlank() },
                innertubeService = kuroMusicInnertube
            )
            res.onSuccess { list ->
                _musicLyricsUiState.update { it.copy(isSearching = false, searchResults = list, searchError = null) }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _musicLyricsUiState.update {
                    it.copy(isSearching = false, searchError = err.message ?: "Error al buscar letra en línea.")
                }
            }
        }
    }

    fun clearMusicLyricsSearch() {
        musicLyricsSearchJob?.cancel()
        _musicLyricsUiState.update { it.copy(isSearching = false, searchResults = emptyList(), searchError = null) }
    }
}
