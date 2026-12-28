package com.example.ui.reader

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.model.Bookmark
import com.example.data.model.DEFAULT_MANGA_PROFILES
import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.MangaItem
import com.example.data.model.MangaReadingProfile
import com.example.data.model.ReaderBackgroundColor
import com.example.data.model.ReaderSettings
import com.example.data.model.ReadingDirection
import com.example.data.model.ScaleMode
import com.example.data.model.SupportedFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.parser.FileParserService
import com.example.data.parser.ReaderDocumentSession
import com.example.data.parser.ReaderPageDecodeResult
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseTranslationManager
import com.example.data.reader.MangaChapterTranslationCoordinator
import com.example.data.reader.MangaProgressUiVisibility
import com.example.data.reader.MangaTextRegionType
import com.example.data.reader.PageTranslationResult
import com.example.data.reader.PageTranslationStatus
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.TranslatedTextBlockOverlay
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    manga: MangaItem,
    startPage: Int,
    readerSettings: ReaderSettings,
    keepScreenAwake: Boolean,
    bookmarks: List<Bookmark>,
    mangaProfiles: List<MangaReadingProfile> = DEFAULT_MANGA_PROFILES,
    onSavePageProgress: (Int) -> Unit,
    onUpdateReaderSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onApplyMangaProfile: (MangaReadingProfile) -> Unit = {},
    onSaveCustomMangaProfile: (String) -> Unit = {},
    onDeleteCustomMangaProfile: (String) -> Unit = {},
    onOpenAudiobook: ((Int) -> Unit)? = null,
    onAddBookmark: (Int, String?) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onRelinkFile: () -> Unit,
    onMinimize: ((Int) -> Unit)? = null,
    onClose: (Int) -> Unit,
    translationProviders: List<TranslationProviderProfile> = DEFAULT_TRANSLATION_PROVIDERS,
    translationCredentialStore: SecureTranslationCredentialStore? = null,
    onSelectMangaTranslationProvider: (String) -> Unit = {},
    onSaveTranslationProvider: (TranslationProviderProfile, String?) -> Unit = { _, _ -> },
    onDeleteTranslationProvider: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val kuro = LocalKuroColors.current
    val scope = rememberCoroutineScope()

    var session by remember { mutableStateOf<ReaderDocumentSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    var currentPage by remember(manga.id) { mutableIntStateOf(startPage.coerceAtLeast(1)) }
    var showControls by remember { mutableStateOf(true) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showThumbnailsSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var settingsInitialTab by remember { mutableIntStateOf(0) }
    var isTranslationEnabled by remember(manga.id) { mutableStateOf(false) }
    var bottomHudHeightPx by remember { mutableIntStateOf(0) }
    var isZoomed by remember { mutableStateOf(false) }
    var webtoonScale by remember(manga.id) { mutableFloatStateOf(1f) }
    var webtoonOffset by remember(manga.id) { mutableStateOf(Offset.Zero) }
    var webtoonViewportSize by remember { mutableStateOf(IntSize.Zero) }
    var isPinchingWebtoon by remember { mutableStateOf(false) }
    var resetZoomSignal by remember { mutableIntStateOf(0) }
    var cascadeAutoScrollPaused by remember(manga.id) { mutableStateOf(false) }
    var autoPageAdvancePaused by remember(manga.id) { mutableStateOf(false) }
    var editingBubbleRequest by remember(manga.id) { mutableStateOf<Pair<Int, TranslatedTextBlockOverlay>?>(null) }
    var confirmReprocessWithManualEdits by remember { mutableStateOf(false) }

    val resolvedCredStore = remember(translationCredentialStore, context) {
        translationCredentialStore ?: SecureTranslationCredentialStore(context.applicationContext)
    }
    var credentialRevision by remember { mutableIntStateOf(0) }
    val activeMangaProvider = remember(translationProviders, readerSettings.mangaTranslationProviderId, readerSettings.mangaTranslationProvider) {
        val targetId = readerSettings.mangaTranslationProviderId.ifBlank { readerSettings.mangaTranslationProvider }
        SecureTranslationCredentialStore.resolveProvider(translationProviders, targetId)
    }
    val activeMangaApiKey = remember(activeMangaProvider.id, translationProviders, credentialRevision) {
        resolvedCredStore.getApiKey(activeMangaProvider.id)
    }

    val translationCoordinator = remember(manga.id) {
        MangaChapterTranslationCoordinator(context.applicationContext)
    }
    DisposableEffect(translationCoordinator) {
        onDispose { translationCoordinator.release() }
    }
    val translatedPages by translationCoordinator.pageResults.collectAsState()
    val translationProgress by translationCoordinator.progress.collectAsState()
    val translationModelStatuses by translationCoordinator.modelStatuses.collectAsState()
    val translationAvailability by translationCoordinator.providerAvailability.collectAsState()
    val progressUiVisibility by translationCoordinator.progressUiVisibility.collectAsState()
    val translationCacheInventory by translationCoordinator.cacheInventory.collectAsState()

    LaunchedEffect(Unit) {
        LocalProseTranslationManager.init(context.applicationContext)
    }
    LaunchedEffect(showSettingsSheet) {
        if (showSettingsSheet) {
            LocalProseTranslationManager.refreshInstalledStates(context.applicationContext)
        }
    }
    val localProseStates by LocalProseTranslationManager.downloadStates.collectAsState()
    val activeLocalProseModelId by LocalProseTranslationManager.activeModelId.collectAsState()
    val localProseAutoFallback by LocalProseTranslationManager.autoFallbackEnabled.collectAsState()
    val localProsePreferGpu by LocalProseTranslationManager.preferGpuBackend.collectAsState()

    BackHandler {
        if (showSettingsSheet) {
            showSettingsSheet = false
        } else {
            onClose(currentPage)
        }
    }

    // Ensure Cascade-only auto-scroll is strictly stopped whenever direction leaves WEBTOON
    LaunchedEffect(readerSettings.readingDirection) {
        if (readerSettings.readingDirection != ReadingDirection.WEBTOON && readerSettings.cascadeAutoScrollEnabled) {
            onUpdateReaderSettings { it.copy(cascadeAutoScrollEnabled = false) }
        }
    }

    // Immersive fullscreen + keep screen awake + window brightness + orientation lock cleanly restored on exit
    DisposableEffect(
        keepScreenAwake,
        showControls,
        readerSettings.tempWindowBrightness,
        readerSettings.orientationLock
    ) {
        val activity = view.context as? Activity
        val window = activity?.window
        val originalBrightness = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        if (window != null) {
            if (keepScreenAwake) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val attrs = window.attributes
            attrs.screenBrightness = if (readerSettings.tempWindowBrightness in 0.05f..1.0f) {
                readerSettings.tempWindowBrightness
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            window.attributes = attrs

            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (!showControls) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        if (activity != null) {
            activity.requestedOrientation = when (readerSettings.orientationLock) {
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }

        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val attrs = window.attributes
                attrs.screenBrightness = originalBrightness
                window.attributes = attrs
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
            if (activity != null) {
                activity.requestedOrientation = originalOrientation
            }
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(
        showControls,
        readerSettings.autoHideControls,
        showSettingsSheet,
        showBookmarksSheet,
        showThumbnailsSheet,
        showChaptersSheet,
        showJumpDialog,
        editingBubbleRequest,
        confirmReprocessWithManualEdits
    ) {
        if (showControls &&
            readerSettings.autoHideControls &&
            !showSettingsSheet &&
            !showBookmarksSheet &&
            !showThumbnailsSheet &&
            !showChaptersSheet &&
            !showJumpDialog &&
            editingBubbleRequest == null &&
            !confirmReprocessWithManualEdits
        ) {
            delay(3600)
            showControls = false
        }
    }

    // Open ReaderDocumentSession
    LaunchedEffect(manga.id, manga.isAvailable, manga.fileUri, manga.internalFilePath) {
        isLoading = true
        loadError = null
        session?.close()
        session = null
        runCatching {
            FileParserService.openReaderSession(context, manga)
        }.onSuccess { opened ->
            session = opened
            currentPage = currentPage.coerceIn(1, opened.totalPageCount)
            isLoading = false
        }.onFailure { err ->
            loadError = err.message ?: "No se pudo abrir el archivo."
            isLoading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { session?.close() }
    }

    // Prefetch adjacent pages around currentPage (scaled for device RAM, forward-first)
    val isLowRamDevice = remember(context) { FileParserService.isLowRamDevice(context) }
    LaunchedEffect(session, currentPage, readerSettings.preloadPages, isLowRamDevice) {
        val activeSession = session ?: return@LaunchedEffect
        val total = activeSession.totalPageCount
        val radius = if (isLowRamDevice) 1 else readerSettings.preloadPages.coerceIn(2, 5)
        for (offset in 1..radius) {
            val forward = currentPage + offset
            if (forward in 1..total && activeSession.getCachedPage(forward) == null) {
                launch { activeSession.loadPage(forward) }
            }
        }
        for (offset in 1..minOf(2, radius)) {
            val backward = currentPage - offset
            if (backward in 1..total && activeSession.getCachedPage(backward) == null) {
                launch { activeSession.loadPage(backward) }
            }
        }
    }

    // Persist page progress with light debounce
    LaunchedEffect(currentPage) {
        delay(450)
        onSavePageProgress(currentPage)
    }

    val effectiveBgHex = if (readerSettings.backgroundColor == ReaderBackgroundColor.BLACK &&
        readerSettings.mangaCustomBgHex.isNotBlank() &&
        readerSettings.mangaCustomBgHex != "#000000"
    ) {
        readerSettings.mangaCustomBgHex
    } else {
        readerSettings.backgroundColor.hex
    }
    val bgColor = parseHexColor(effectiveBgHex, Color.Black)
    val imageColorFilter = remember(readerSettings.brightness, readerSettings.invertColors) {
        buildReaderColorFilter(readerSettings.brightness, readerSettings.invertColors)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        when {
            isLoading -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = kuro.accent)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Preparando páginas...", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    }
                }
            }

            loadError != null || session == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(52.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No se pudo abrir \"${manga.title}\"", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(loadError ?: "Archivo no disponible", style = MaterialTheme.typography.bodyMedium, color = Color.LightGray)
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = onRelinkFile,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Localizar archivo en dispositivo")
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(onClick = { onClose(currentPage) }) {
                            Text("Volver a la biblioteca", color = Color.White)
                        }
                    }
                }
            }

            else -> {
                val activeSession = session!!
                val totalPages = activeSession.totalPageCount
                val sortedChapters = remember(manga.chapters) {
                    manga.chapters.sortedBy { it.chapterNumber }
                }
                val activeChapterIndex = remember(sortedChapters, currentPage, totalPages) {
                    resolveActiveChapterIndex(sortedChapters, currentPage, totalPages)
                }
                val activeChapterScope = remember(sortedChapters, activeChapterIndex, totalPages, manga.id, manga.title) {
                    val ch = sortedChapters.getOrNull(activeChapterIndex)
                    if (ch != null) {
                        val sP = chapterStartPage(ch).coerceIn(1, totalPages)
                        val eP = chapterEndPage(ch, sortedChapters.getOrNull(activeChapterIndex + 1), totalPages).coerceIn(sP, totalPages)
                        Triple(
                            "${manga.id}_ch_${ch.id}_${sP}_$eP",
                            "Cap. ${ch.chapterNumber} · ${ch.title}",
                            sP..eP
                        )
                    } else {
                        Triple("${manga.id}_single_1_$totalPages", manga.title, 1..totalPages)
                    }
                }

                LaunchedEffect(
                    activeSession,
                    activeChapterScope,
                    isTranslationEnabled,
                    readerSettings.mangaTranslationAutoEnabled,
                    readerSettings.mangaTranslationSourceLang,
                    readerSettings.mangaTranslationTargetLang,
                    activeMangaProvider,
                    activeMangaApiKey,
                    readerSettings.mangaTranslationModelOverride,
                    readerSettings.mangaTranslationGeminiModel,
                    readerSettings.mangaTranslationStrictBubbleSplit,
                    readerSettings.mangaTranslationTranslateSfx,
                    readerSettings.mangaTranslationFallbackOffline,
                    readerSettings.mangaTranslationOfflineCacheEnabled,
                    readerSettings.mangaTranslationBlocksPerBatch,
                    readerSettings.mangaTranslationContextPages,
                    readerSettings.mangaTranslationBubbleMergeMode,
                    readerSettings.readingDirection,
                    activeLocalProseModelId,
                    readerSettings.mangaTranslationPresentation == "experimental"
                ) {
                    val modelOverride = readerSettings.mangaTranslationModelOverride
                        .ifBlank { readerSettings.mangaTranslationGeminiModel }
                    translationCoordinator.syncState(
                        session = activeSession,
                        mangaId = manga.id,
                        mangaTitle = manga.title,
                        chapterKey = activeChapterScope.first,
                        chapterTitle = activeChapterScope.second,
                        chapterPages = activeChapterScope.third,
                        currentPage = currentPage,
                        sourceLang = readerSettings.mangaTranslationSourceLang,
                        targetLang = readerSettings.mangaTranslationTargetLang,
                        isEnabled = isTranslationEnabled,
                        autoTranslate = readerSettings.mangaTranslationAutoEnabled,
                        providerProfile = activeMangaProvider,
                        apiKey = activeMangaApiKey,
                        modelOverride = modelOverride,
                        strictBubbleSplit = readerSettings.mangaTranslationStrictBubbleSplit,
                        translateSfx = readerSettings.mangaTranslationTranslateSfx,
                        fallbackOffline = readerSettings.mangaTranslationFallbackOffline,
                        offlineCacheEnabled = readerSettings.mangaTranslationOfflineCacheEnabled,
                        blocksPerBatch = readerSettings.mangaTranslationBlocksPerBatch,
                        usePageContext = readerSettings.mangaTranslationContextPages,
                        bubbleMergeMode = readerSettings.mangaTranslationBubbleMergeMode,
                        isRtlReading = when (readerSettings.readingDirection) {
                            ReadingDirection.RTL -> true
                            ReadingDirection.LTR -> false
                            ReadingDirection.WEBTOON -> null
                        },
                        localProseModelId = activeLocalProseModelId,
                        experimentalMode = readerSettings.mangaTranslationPresentation == "experimental"
                    )
                }

                LaunchedEffect(currentPage) {
                    translationCoordinator.onVisiblePageChanged(currentPage)
                }

                if (readerSettings.readingDirection == ReadingDirection.WEBTOON) {
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0))

                    LaunchedEffect(Unit) {
                        snapshotFlow { webtoonScale > 1.05f }
                            .distinctUntilChanged()
                            .collect { isZoomed = it }
                    }

                    LaunchedEffect(listState) {
                        snapshotFlow { listState.firstVisibleItemIndex + 1 }
                            .distinctUntilChanged()
                            .collect { visiblePage ->
                                currentPage = visiblePage.coerceIn(1, totalPages)
                            }
                    }

                    LaunchedEffect(currentPage) {
                        val targetIdx = (currentPage - 1).coerceIn(0, totalPages - 1)
                        val firstVis = listState.firstVisibleItemIndex
                        if (kotlin.math.abs(firstVis - targetIdx) > 1) {
                            listState.scrollToItem(targetIdx)
                        }
                    }

                    // Cascade-only smooth auto-scroll loop (disabled by default)
                    LaunchedEffect(
                        readerSettings.cascadeAutoScrollEnabled,
                        readerSettings.cascadeAutoScrollSpeed,
                        cascadeAutoScrollPaused,
                        isPinchingWebtoon,
                        showSettingsSheet,
                        showChaptersSheet,
                        showThumbnailsSheet,
                        showBookmarksSheet,
                        editingBubbleRequest
                    ) {
                        if (!readerSettings.cascadeAutoScrollEnabled || cascadeAutoScrollPaused ||
                            isPinchingWebtoon || showSettingsSheet || showChaptersSheet || showThumbnailsSheet || showBookmarksSheet ||
                            editingBubbleRequest != null
                        ) {
                            return@LaunchedEffect
                        }
                        while (isActive) {
                            delay(16L)
                            if (!listState.canScrollForward) {
                                cascadeAutoScrollPaused = true
                                break
                            }
                            val stepPx = (2.6f * readerSettings.cascadeAutoScrollSpeed).coerceIn(0.8f, 12f)
                            listState.scrollBy(stepPx)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { webtoonViewportSize = it }
                            .pointerInput(readerSettings.doubleTapZoom) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressedCount = event.changes.count { it.pressed }
                                        if (pressedCount >= 2) {
                                            isPinchingWebtoon = true
                                            val zoomChange = event.calculateZoom()
                                            val panChange = event.calculatePan()
                                            val newScale = (webtoonScale * zoomChange).coerceIn(1f, 4.5f)
                                            webtoonScale = newScale
                                            if (newScale > 1.05f) {
                                                val maxX = webtoonViewportSize.width * (newScale - 1f) / 2f
                                                val maxY = webtoonViewportSize.height * (newScale - 1f) / 2f
                                                webtoonOffset = Offset(
                                                    x = (webtoonOffset.x + panChange.x).coerceIn(-maxX, maxX),
                                                    y = (webtoonOffset.y + panChange.y).coerceIn(-maxY, maxY)
                                                )
                                            } else {
                                                webtoonOffset = Offset.Zero
                                            }
                                            event.changes.forEach { it.consume() }
                                        } else {
                                            if (isPinchingWebtoon) {
                                                isPinchingWebtoon = false
                                            }
                                            if (webtoonScale > 1.05f && pressedCount == 1) {
                                                val panChange = event.calculatePan()
                                                if (abs(panChange.x) > abs(panChange.y) * 0.75f && abs(panChange.x) > 1f) {
                                                    val maxX = webtoonViewportSize.width * (webtoonScale - 1f) / 2f
                                                    webtoonOffset = webtoonOffset.copy(
                                                        x = (webtoonOffset.x + panChange.x).coerceIn(-maxX, maxX)
                                                    )
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                    isPinchingWebtoon = false
                                }
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = !isPinchingWebtoon,
                            verticalArrangement = Arrangement.spacedBy(readerSettings.mangaPageGapDp.coerceIn(0, 48).dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = webtoonScale,
                                    scaleY = webtoonScale,
                                    translationX = webtoonOffset.x,
                                    translationY = webtoonOffset.y
                                )
                                .pointerInput(readerSettings.doubleTapZoom) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (readerSettings.doubleTapZoom) {
                                                if (webtoonScale > 1.05f) {
                                                    webtoonScale = 1f
                                                    webtoonOffset = Offset.Zero
                                                } else {
                                                    webtoonScale = 2.1f
                                                }
                                            }
                                        },
                                        onTap = { tapOffset ->
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            val nx = tapOffset.x / w
                                            val ny = tapOffset.y / h
                                            if (nx in 0.22f..0.78f && ny in 0.16f..0.84f) {
                                                showControls = !showControls
                                            }
                                        }
                                    )
                                }
                        ) {
                            items(
                                count = totalPages,
                                key = { it },
                                contentType = { "reader_webtoon_page" }
                            ) { idx ->
                                val pageNum = idx + 1
                                ReaderPageSlot(
                                    session = activeSession,
                                    pageNumber = pageNum,
                                    scaleMode = readerSettings.scaleMode,
                                    colorFilter = imageColorFilter,
                                    rotationDeg = readerSettings.mangaRotationDeg,
                                    isWebtoon = true,
                                    doubleTapZoom = false,
                                    resetZoomSignal = resetZoomSignal,
                                    translationResult = translatedPages[pageNum],
                                    showTranslationOverlay = isTranslationEnabled && pageNum in activeChapterScope.third,
                                    translationSettings = readerSettings,
                                    onEditTranslationBlock = { block -> editingBubbleRequest = pageNum to block },
                                    onRetryTranslation = { translationCoordinator.translateCurrentPageNow(pageNum) },
                                    onSkipTranslation = { translationCoordinator.skipFailedPage(pageNum) },
                                    onToggleControls = { showControls = !showControls },
                                    onTapLeft = {},
                                    onTapRight = {},
                                    onZoomChanged = {}
                                )
                            }
                        }
                    }
                } else {
                    val isRtl = readerSettings.readingDirection == ReadingDirection.RTL
                    val isDouble = readerSettings.isDoubleSpread
                    val totalSlots = if (isDouble) (totalPages + 1) / 2 else totalPages
                    val initialSlot = if (isDouble) ((currentPage - 1) / 2) else (currentPage - 1)
                    val pagerState = rememberPagerState(
                        initialPage = initialSlot.coerceIn(0, (totalSlots - 1).coerceAtLeast(0)),
                        pageCount = { totalSlots }
                    )

                    LaunchedEffect(pagerState) {
                        snapshotFlow { pagerState.currentPage }
                            .distinctUntilChanged()
                            .collect { slot ->
                                val nextPage = if (isDouble) (slot * 2 + 1).coerceIn(1, totalPages) else (slot + 1).coerceIn(1, totalPages)
                                currentPage = nextPage
                            }
                    }

                    LaunchedEffect(currentPage, isDouble) {
                        val targetSlot = if (isDouble) ((currentPage - 1) / 2) else (currentPage - 1)
                        val clamped = targetSlot.coerceIn(0, (totalSlots - 1).coerceAtLeast(0))
                        if (pagerState.currentPage != clamped) {
                            pagerState.scrollToPage(clamped)
                        }
                    }

                    // Auto-Page Advance in RTL / LTR paged modes
                    LaunchedEffect(
                        readerSettings.autoPageAdvanceEnabled,
                        readerSettings.autoPageAdvanceSeconds,
                        autoPageAdvancePaused,
                        isZoomed,
                        showSettingsSheet,
                        showChaptersSheet,
                        showThumbnailsSheet,
                        showBookmarksSheet,
                        editingBubbleRequest,
                        pagerState.currentPage,
                        totalSlots
                    ) {
                        if (!readerSettings.autoPageAdvanceEnabled || autoPageAdvancePaused || isZoomed ||
                            showSettingsSheet || showChaptersSheet || showThumbnailsSheet || showBookmarksSheet ||
                            editingBubbleRequest != null
                        ) {
                            return@LaunchedEffect
                        }
                        if (pagerState.currentPage >= totalSlots - 1) {
                            autoPageAdvancePaused = true
                            return@LaunchedEffect
                        }
                        delay(readerSettings.autoPageAdvanceSeconds.coerceIn(2, 30) * 1000L)
                        if (pagerState.currentPage < totalSlots - 1) {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }

                    fun goPrev() {
                        scope.launch {
                            val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                            pagerState.animateScrollToPage(prev)
                        }
                    }

                    fun goNext() {
                        scope.launch {
                            val next = (pagerState.currentPage + 1).coerceAtMost(totalSlots - 1)
                            pagerState.animateScrollToPage(next)
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        reverseLayout = isRtl,
                        userScrollEnabled = !isZoomed,
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize()
                    ) { slot ->
                        if (isDouble) {
                            val p1 = slot * 2 + 1
                            val p2 = if (p1 + 1 <= totalPages) p1 + 1 else null
                            Row(modifier = Modifier.fillMaxSize()) {
                                val leftPage = if (isRtl) p2 else p1
                                val rightPage = if (isRtl) p1 else p2
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    if (leftPage != null) {
                                        ReaderPageSlot(
                                            session = activeSession,
                                            pageNumber = leftPage,
                                            scaleMode = ScaleMode.FIT_SCREEN,
                                            colorFilter = imageColorFilter,
                                            rotationDeg = readerSettings.mangaRotationDeg,
                                            isWebtoon = false,
                                            doubleTapZoom = readerSettings.doubleTapZoom,
                                            resetZoomSignal = resetZoomSignal,
                                            translationResult = translatedPages[leftPage],
                                            showTranslationOverlay = isTranslationEnabled && leftPage in activeChapterScope.third,
                                            translationSettings = readerSettings,
                                            onEditTranslationBlock = { block -> editingBubbleRequest = leftPage to block },
                                            onRetryTranslation = { translationCoordinator.translateCurrentPageNow(leftPage) },
                                            onSkipTranslation = { translationCoordinator.skipFailedPage(leftPage) },
                                            tapMode = ReaderSlotTapMode.DOUBLE_LEFT,
                                            onToggleControls = { showControls = !showControls },
                                            onTapLeft = { if (isRtl) goNext() else goPrev() },
                                            onTapRight = { if (isRtl) goPrev() else goNext() },
                                            onZoomChanged = { isZoomed = it }
                                        )
                                    }
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    if (rightPage != null) {
                                        ReaderPageSlot(
                                            session = activeSession,
                                            pageNumber = rightPage,
                                            scaleMode = ScaleMode.FIT_SCREEN,
                                            colorFilter = imageColorFilter,
                                            rotationDeg = readerSettings.mangaRotationDeg,
                                            isWebtoon = false,
                                            doubleTapZoom = readerSettings.doubleTapZoom,
                                            resetZoomSignal = resetZoomSignal,
                                            translationResult = translatedPages[rightPage],
                                            showTranslationOverlay = isTranslationEnabled && rightPage in activeChapterScope.third,
                                            translationSettings = readerSettings,
                                            onEditTranslationBlock = { block -> editingBubbleRequest = rightPage to block },
                                            onRetryTranslation = { translationCoordinator.translateCurrentPageNow(rightPage) },
                                            onSkipTranslation = { translationCoordinator.skipFailedPage(rightPage) },
                                            tapMode = ReaderSlotTapMode.DOUBLE_RIGHT,
                                            onToggleControls = { showControls = !showControls },
                                            onTapLeft = { if (isRtl) goNext() else goPrev() },
                                            onTapRight = { if (isRtl) goPrev() else goNext() },
                                            onZoomChanged = { isZoomed = it }
                                        )
                                    }
                                }
                            }
                        } else {
                            val singlePage = slot + 1
                            ReaderPageSlot(
                                session = activeSession,
                                pageNumber = singlePage,
                                scaleMode = readerSettings.scaleMode,
                                colorFilter = imageColorFilter,
                                rotationDeg = readerSettings.mangaRotationDeg,
                                isWebtoon = false,
                                doubleTapZoom = readerSettings.doubleTapZoom,
                                resetZoomSignal = resetZoomSignal,
                                translationResult = translatedPages[singlePage],
                                showTranslationOverlay = isTranslationEnabled && singlePage in activeChapterScope.third,
                                translationSettings = readerSettings,
                                onEditTranslationBlock = { block -> editingBubbleRequest = singlePage to block },
                                onRetryTranslation = { translationCoordinator.translateCurrentPageNow(singlePage) },
                                onSkipTranslation = { translationCoordinator.skipFailedPage(singlePage) },
                                tapMode = ReaderSlotTapMode.SINGLE_PAGE,
                                onToggleControls = { showControls = !showControls },
                                onTapLeft = { if (isRtl) goNext() else goPrev() },
                                onTapRight = { if (isRtl) goPrev() else goNext() },
                                onZoomChanged = { isZoomed = it }
                            )
                        }
                    }
                }

                val translateFabBottomOffset = if (showControls && bottomHudHeightPx > 0) {
                    with(density) { bottomHudHeightPx.toDp() } + 10.dp
                } else {
                    14.dp
                }

                // Floating Zoom Reset badge when zoomed in
                if (isZoomed) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 14.dp, bottom = translateFabBottomOffset + 58.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.86f))
                            .border(0.75.dp, kuro.accent.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                            .clickable {
                                webtoonScale = 1f
                                webtoonOffset = Offset.Zero
                                resetZoomSignal++
                                isZoomed = false
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("reader_reset_zoom_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.ZoomOutMap, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (readerSettings.readingDirection == ReadingDirection.WEBTOON) {
                                    "${String.format("%.1fx", webtoonScale)} · Restablecer"
                                } else {
                                    "Zoom · Restablecer"
                                },
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Floating auto-advance / cascade auto-scroll pill
                val showCascadePill = readerSettings.readingDirection == ReadingDirection.WEBTOON && readerSettings.cascadeAutoScrollEnabled
                val showPageAdvancePill = readerSettings.readingDirection != ReadingDirection.WEBTOON && readerSettings.autoPageAdvanceEnabled
                if (showCascadePill || showPageAdvancePill) {
                    val isPaused = if (showCascadePill) cascadeAutoScrollPaused else autoPageAdvancePaused
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 14.dp, bottom = translateFabBottomOffset + 58.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.86f))
                            .border(0.75.dp, kuro.accent.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                            .clickable {
                                if (showCascadePill) cascadeAutoScrollPaused = !cascadeAutoScrollPaused
                                else autoPageAdvancePaused = !autoPageAdvancePaused
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("reader_auto_advance_pill")
                    ) {
                        Icon(
                            if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            "Pausar o reanudar",
                            tint = kuro.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (showCascadePill) {
                                if (isPaused) "Cascada pausada" else "Cascada ${String.format(Locale.US, "%.1fx", readerSettings.cascadeAutoScrollSpeed)}"
                            } else {
                                if (isPaused) "Paso pausado" else "Auto ${readerSettings.autoPageAdvanceSeconds}s"
                            },
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Persistent minimal corner counter when HUD is hidden
                if (!showControls && readerSettings.showPageCounter) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$currentPage / $totalPages",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }

                // Top HUD (Two-tier non-crushing layout)
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Surface(
                        color = kuro.bgBase.copy(alpha = 0.90f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    IconButton(
                                        onClick = { onClose(currentPage) },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("reader_back_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar lector", tint = Color.White)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { showJumpDialog = true }
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = manga.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val activeChapLabel = sortedChapters.getOrNull(activeChapterIndex)?.let {
                                            "Cap. ${it.chapterNumber} · "
                                        }.orEmpty()
                                        Text(
                                            text = "${activeChapLabel}${readerSettings.readingDirection.label} · Pág. $currentPage/$totalPages",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            settingsInitialTab = 0
                                            showSettingsSheet = true
                                        },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("reader_settings_button")
                                    ) {
                                        Icon(Icons.Default.Settings, "Ajustes del lector", tint = Color.White)
                                    }
                                    if (onMinimize != null) {
                                        IconButton(
                                            onClick = { onMinimize(currentPage) },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("reader_minimize_button")
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowDown, "Minimizar lector", tint = Color.White)
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    if (manga.format == SupportedFormat.PDF && onOpenAudiobook != null) {
                                        ReaderHudActionPill(
                                            icon = Icons.Default.Headphones,
                                            label = "Escuchar",
                                            accentTint = kuro.accent,
                                            onClick = { onOpenAudiobook(currentPage) },
                                            modifier = Modifier.testTag("reader_pdf_audiobook_button")
                                        )
                                    }
                                    if (sortedChapters.isNotEmpty()) {
                                        ReaderHudActionPill(
                                            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                            label = "Capítulos",
                                            onClick = { showChaptersSheet = true },
                                            modifier = Modifier.testTag("reader_chapters_button")
                                        )
                                    }
                                    ReaderHudActionPill(
                                        icon = Icons.Default.GridView,
                                        label = "Miniaturas",
                                        onClick = { showThumbnailsSheet = true },
                                        modifier = Modifier.testTag("reader_thumbnails_button")
                                    )
                                    ReaderHudActionPill(
                                        icon = Icons.Default.BookmarkAdd,
                                        label = "Marcar",
                                        onClick = { onAddBookmark(currentPage, null) },
                                        modifier = Modifier.testTag("reader_add_bookmark_button")
                                    )
                                    ReaderHudActionPill(
                                        icon = Icons.Default.Bookmark,
                                        label = if (bookmarks.isNotEmpty()) "Marcadores (${bookmarks.size})" else "Marcadores",
                                        onClick = { showBookmarksSheet = true },
                                        modifier = Modifier.testTag("reader_bookmarks_button")
                                    )
                                    ReaderHudActionPill(
                                        icon = Icons.AutoMirrored.Filled.RotateRight,
                                        label = "Rotar ${readerSettings.mangaRotationDeg}°",
                                        onClick = {
                                            onUpdateReaderSettings { it.copy(mangaRotationDeg = (it.mangaRotationDeg + 90) % 360) }
                                        },
                                        modifier = Modifier.testTag("reader_rotate_button")
                                    )
                                    ReaderHudActionPill(
                                        icon = Icons.Default.Translate,
                                        label = "Traductor",
                                        accentTint = if (isTranslationEnabled) kuro.accent else Color.White,
                                        onClick = {
                                            settingsInitialTab = 5
                                            showSettingsSheet = true
                                        },
                                        modifier = Modifier.testTag("reader_translator_settings_button")
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.75.dp, color = Color.White.copy(alpha = 0.14f))
                        }
                    }
                }

                val hasTranslationStatus = isTranslationEnabled && (
                    translationProgress.isActivelyWorking ||
                        translationProgress.errorPages > 0 ||
                        translationProgress.isCancelled ||
                        !translationProgress.lastError.isNullOrBlank()
                    )

                // Compact top progress bar (after closing modal to background)
                MangaTranslationCompactTopBar(
                    visible = hasTranslationStatus && progressUiVisibility == MangaProgressUiVisibility.COMPACT_TOP_BAR,
                    progress = translationProgress,
                    onExpandModal = { translationCoordinator.restoreProgressUi(toExpandedModal = true) },
                    onHideBar = { translationCoordinator.hideCompactTopBar() },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = if (showControls) 108.dp else 8.dp)
                )

                // Discreet corner indicator badge when compact top bar is hidden
                MangaTranslationHiddenIndicatorPill(
                    visible = hasTranslationStatus && progressUiVisibility == MangaProgressUiVisibility.HIDDEN_INDICATOR,
                    progress = translationProgress,
                    onRestore = { translationCoordinator.restoreProgressUi(toExpandedModal = false) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = if (showControls) 110.dp else 10.dp, end = 12.dp)
                )

                // Centered semi-transparent progress window while analyzing and translating
                MangaTranslationProgressWindow(
                    visible = hasTranslationStatus && (
                        progressUiVisibility == MangaProgressUiVisibility.EXPANDED_MODAL ||
                            progressUiVisibility == MangaProgressUiVisibility.CANCELLED_SUMMARY
                        ),
                    progress = translationProgress,
                    onCloseModal = { translationCoordinator.closeProgressModal() },
                    onCancelTranslation = { translationCoordinator.cancelTranslationPreservingCompleted() },
                    onResumeTranslation = { translationCoordinator.resumeAfterCancellation() },
                    onRetryFailedPages = { translationCoordinator.retryChapterOrErrors(onlyFailed = true) },
                    onSkipFailedPages = {
                        translatedPages.filterValues { it.status == PageTranslationStatus.ERROR }
                            .keys
                            .forEach { errPage -> translationCoordinator.skipFailedPage(errPage) }
                    },
                    modifier = Modifier.align(Alignment.Center)
                )

                // Show floating bottom button only when controls are visible or actively translating
                val showTranslateFab = showControls || (isTranslationEnabled && translationProgress.isActivelyWorking)
                AnimatedVisibility(
                    visible = showTranslateFab,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = translateFabBottomOffset)
                ) {
                    MangaTranslateFloatingButton(
                        isEnabled = isTranslationEnabled,
                        progress = translationProgress,
                        onClick = {
                            if (isTranslationEnabled) {
                                isTranslationEnabled = false
                                translationCoordinator.stopAndClearSession()
                            } else {
                                isTranslationEnabled = true
                            }
                        }
                    )
                }

                // Minimal top icon button to disable translation once finished in full-screen mode
                val showCompactTopOffButton = !showControls && isTranslationEnabled && !translationProgress.isActivelyWorking
                val hasTopCenterProgressBar = hasTranslationStatus && progressUiVisibility == MangaProgressUiVisibility.COMPACT_TOP_BAR
                AnimatedVisibility(
                    visible = showCompactTopOffButton,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(if (hasTopCenterProgressBar) Alignment.TopStart else Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(
                            top = 8.dp,
                            start = if (hasTopCenterProgressBar) 12.dp else 0.dp
                        )
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF14141B).copy(alpha = 0.82f))
                            .border(0.75.dp, kuro.accent.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                            .clickable {
                                isTranslationEnabled = false
                                translationCoordinator.stopAndClearSession()
                            }
                            .testTag("reader_translate_off_top_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = "Desactivar traducción",
                            tint = kuro.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Bottom HUD
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { bottomHudHeightPx = it.height }
                ) {
                    Surface(
                        color = kuro.bgBase.copy(alpha = 0.90f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(thickness = 0.75.dp, color = Color.White.copy(alpha = 0.14f))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IconButton(
                                        enabled = currentPage > 1,
                                        onClick = { currentPage = (currentPage - 1).coerceAtLeast(1) },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, "Anterior", tint = Color.White)
                                    }
                                    Slider(
                                        value = currentPage.toFloat(),
                                        onValueChange = { currentPage = it.toInt().coerceIn(1, totalPages) },
                                        valueRange = 1f..totalPages.coerceAtLeast(1).toFloat(),
                                        colors = SliderDefaults.colors(
                                            thumbColor = kuro.accent,
                                            activeTrackColor = kuro.accent,
                                            inactiveTrackColor = Color.DarkGray
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        enabled = currentPage < totalPages,
                                        onClick = { currentPage = (currentPage + 1).coerceAtMost(totalPages) },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.NavigateNext, "Siguiente", tint = Color.White)
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.12f))
                                            .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                                            .clickable { showJumpDialog = true }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                            .testTag("reader_jump_pill")
                                    ) {
                                        Text(
                                            text = "# $currentPage / $totalPages",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (sortedChapters.size > 1) {
                                        val hasPrevCh = activeChapterIndex > 0
                                        val hasNextCh = activeChapterIndex in 0 until sortedChapters.lastIndex
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.White.copy(alpha = if (hasPrevCh) 0.14f else 0.05f))
                                                .border(0.75.dp, Color.White.copy(alpha = if (hasPrevCh) 0.2f else 0.08f), RoundedCornerShape(10.dp))
                                                .clickable(enabled = hasPrevCh) {
                                                    val target = sortedChapters[activeChapterIndex - 1]
                                                    currentPage = chapterStartPage(target).coerceIn(1, totalPages)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                                .testTag("reader_prev_chapter_button")
                                        ) {
                                            Text(
                                                text = "« Cap.",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (hasPrevCh) Color.White else Color.Gray,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(kuro.accent.copy(alpha = if (hasNextCh) 0.85f else 0.25f))
                                                .border(0.75.dp, Color.White.copy(alpha = if (hasNextCh) 0.25f else 0.08f), RoundedCornerShape(10.dp))
                                                .clickable(enabled = hasNextCh) {
                                                    val target = sortedChapters[activeChapterIndex + 1]
                                                    currentPage = chapterStartPage(target).coerceIn(1, totalPages)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                                .testTag("reader_next_chapter_button")
                                        ) {
                                            Text(
                                                text = "Cap. »",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (hasNextCh) Color.White else Color.Gray,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    ReadingDirection.entries.forEach { dir ->
                                        val sel = readerSettings.readingDirection == dir
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) kuro.accent else Color.White.copy(alpha = 0.10f))
                                                .border(0.75.dp, if (sel) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onUpdateReaderSettings { it.copy(readingDirection = dir) }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = dir.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White,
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

                // Jump to page dialog
                if (showJumpDialog) {
                    var inputPage by remember { mutableStateOf(currentPage.toString()) }
                    AlertDialog(
                        onDismissRequest = { showJumpDialog = false },
                        containerColor = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        title = { Text("Ir a página (1 - $totalPages)", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
                        text = {
                            OutlinedTextField(
                                value = inputPage,
                                onValueChange = { inputPage = it.filter { c -> c.isDigit() } },
                                singleLine = true,
                                label = { Text("Número de página") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val p = inputPage.toIntOrNull()?.coerceIn(1, totalPages)
                                    if (p != null) currentPage = p
                                    showJumpDialog = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                            ) { Text("Ir", maxLines = 1, softWrap = false) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showJumpDialog = false }) { Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false) }
                        }
                    )
                }

                // Bookmarks Sheet
                if (showBookmarksSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showBookmarksSheet = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = kuro.bgCard
                    ) {
                        var noteText by remember { mutableStateOf("") }
                        var confirmDeleteBookmarkId by remember { mutableStateOf<String?>(null) }
                        var confirmDeleteBookmarkPage by remember { mutableIntStateOf(1) }
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("Marcadores (${bookmarks.size})", style = MaterialTheme.typography.titleMedium, color = kuro.textPrimary)
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = noteText,
                                    onValueChange = { noteText = it },
                                    label = { Text("Nota en pág. $currentPage (opcional)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        onAddBookmark(currentPage, noteText.trim().takeIf { it.isNotEmpty() })
                                        noteText = ""
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) { Text("Guardar", maxLines = 1, softWrap = false) }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            if (bookmarks.isEmpty()) {
                                Text("No hay marcadores en este título.", style = MaterialTheme.typography.bodyMedium, color = kuro.textMuted)
                            } else {
                                LazyColumn(modifier = Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(bookmarks, key = { it.id }) { bm ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(kuro.bgElevated)
                                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                                .clickable {
                                                    currentPage = bm.pageNumber.coerceIn(1, totalPages)
                                                    showBookmarksSheet = false
                                                }
                                                .padding(12.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Página ${bm.pageNumber}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.titleSmall, color = kuro.accent)
                                                if (!bm.note.isNullOrBlank()) {
                                                    Text(bm.note, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                                }
                                            }
                                            IconButton(onClick = {
                                                confirmDeleteBookmarkId = bm.id
                                                confirmDeleteBookmarkPage = bm.pageNumber
                                            }) {
                                                Icon(Icons.Default.Delete, "Eliminar marcador", tint = kuro.danger)
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        confirmDeleteBookmarkId?.let { targetBmId ->
                            AlertDialog(
                                onDismissRequest = { confirmDeleteBookmarkId = null },
                                containerColor = kuro.bgCard,
                                shape = RoundedCornerShape(16.dp),
                                title = { Text("¿Eliminar marcador?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
                                text = { Text("Se borrará el marcador de la página $confirmDeleteBookmarkPage.", color = kuro.textSecondary) },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            onDeleteBookmark(targetBmId)
                                            confirmDeleteBookmarkId = null
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                                    ) { Text("Eliminar", maxLines = 1, softWrap = false) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmDeleteBookmarkId = null }) {
                                        Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                                    }
                                }
                            )
                        }
                    }
                }

                // Thumbnails Drawer
                if (showThumbnailsSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showThumbnailsSheet = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = kuro.bgCard
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("Índice visual ($totalPages páginas)", style = MaterialTheme.typography.titleMedium, color = kuro.textPrimary)
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(86.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.height(360.dp)
                            ) {
                                items((1..totalPages).toList(), key = { it }) { pageNum ->
                                    val isCurrent = pageNum == currentPage
                                    val bmp by produceState<Bitmap?>(initialValue = activeSession.getCachedPage(pageNum), key1 = pageNum) {
                                        if (value == null) value = activeSession.loadPage(pageNum)
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(if (isCurrent) 1.5.dp else 0.75.dp, if (isCurrent) kuro.accent else kuro.borderSubtle, RoundedCornerShape(10.dp))
                                            .clickable {
                                                currentPage = pageNum
                                                showThumbnailsSheet = false
                                            }
                                            .padding(4.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(3f / 4f)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(kuro.bgBase)
                                        ) {
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp!!.asImageBitmap(),
                                                    contentDescription = "Página $pageNum",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text("$pageNum", fontFamily = KuroMonoFont, color = kuro.textMuted)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "$pageNum",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isCurrent) kuro.accent else kuro.textSecondary
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }

                // Chapters Navigation Sheet
                if (showChaptersSheet && sortedChapters.isNotEmpty()) {
                    ModalBottomSheet(
                        onDismissRequest = { showChaptersSheet = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = kuro.bgCard
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("Capítulos (${sortedChapters.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(sortedChapters, key = { _, ch -> ch.id }) { idx, ch ->
                                    val startP = chapterStartPage(ch).coerceIn(1, totalPages)
                                    val endP = chapterEndPage(ch, sortedChapters.getOrNull(idx + 1), totalPages).coerceIn(startP, totalPages)
                                    val active = idx == activeChapterIndex
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                            .border(if (active) 1.25.dp else 0.75.dp, if (active) kuro.accent else kuro.borderSubtle, RoundedCornerShape(12.dp))
                                            .clickable {
                                                currentPage = startP
                                                showChaptersSheet = false
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Cap. ${ch.chapterNumber} · ${ch.title}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                color = if (active) kuro.accent else kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Páginas $startP – $endP (${(endP - startP + 1).coerceAtLeast(1)} págs.)",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        if (active) {
                                            Text("Actual", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.accent)
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                    }
                }

                // 6-tab Reader Settings Sheet (with Manga profiles & Traductor settings)
                if (showSettingsSheet) {
                    ReaderSettingsSheet(
                        settings = readerSettings,
                        mangaProfiles = mangaProfiles,
                        onUpdate = onUpdateReaderSettings,
                        onApplyProfile = onApplyMangaProfile,
                        onSaveCustomProfile = onSaveCustomMangaProfile,
                        onDeleteCustomProfile = onDeleteCustomMangaProfile,
                        onDismiss = { showSettingsSheet = false },
                        initialTab = settingsInitialTab,
                        translationProviders = translationProviders,
                        credentialStore = resolvedCredStore,
                        providerAvailability = translationAvailability,
                        modelStatuses = translationModelStatuses,
                        cacheInventory = translationCacheInventory,
                        translationProgress = translationProgress,
                        localProseStates = localProseStates,
                        activeLocalProseModelId = activeLocalProseModelId,
                        localProseAutoFallback = localProseAutoFallback,
                        localProsePreferGpu = localProsePreferGpu,
                        onSelectTranslationProvider = { providerId ->
                            onSelectMangaTranslationProvider(providerId)
                        },
                        onSaveTranslationProvider = { profile, keyOrNull ->
                            onSaveTranslationProvider(profile, keyOrNull)
                            credentialRevision++
                        },
                        onDeleteTranslationProvider = { id ->
                            onDeleteTranslationProvider(id)
                            credentialRevision++
                        },
                        onRefreshModels = { scope.launch { translationCoordinator.refreshDownloadedModels() } },
                        onDownloadModel = { code -> translationCoordinator.downloadLanguageModel(code) },
                        onDeleteModel = { code -> translationCoordinator.deleteLanguageModel(code) },
                        onSelectLocalProseModel = { id ->
                            if (LocalProseTranslationManager.setActiveModelId(id)) {
                                val label = LocalProseModelCatalog.findById(id)?.shortName ?: "ML Kit nativo"
                                Toast.makeText(context, "Motor local activo: $label", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDownloadLocalProseModel = { id ->
                            LocalProseTranslationManager.startDownload(
                                context = context.applicationContext,
                                modelId = id,
                                onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                            )
                        },
                        onCancelLocalProseDownload = { id -> LocalProseTranslationManager.cancelDownload(id) },
                        onDeleteLocalProseModel = { id ->
                            scope.launch {
                                LocalProseTranslationManager.deleteModel(context.applicationContext, id).fold(
                                    onSuccess = { freed ->
                                        Toast.makeText(
                                            context,
                                            "Modelo eliminado (${LocalProseModelCatalog.formatSizeEs(freed)} liberados)",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(context, err.message ?: "Error al eliminar modelo", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        },
                        onToggleLocalProseAutoFallback = { LocalProseTranslationManager.setAutoFallbackEnabled(it) },
                        onToggleLocalProsePreferGpu = { LocalProseTranslationManager.setPreferGpuBackend(it) },
                        onDeleteChapterCache = { mId, cKey, tLang ->
                            translationCoordinator.deleteCachedChapter(mId, cKey, tLang)
                        },
                        onDeleteMangaCache = { mId ->
                            translationCoordinator.deleteCachedManga(mId)
                        },
                        onClearAllCache = {
                            translationCoordinator.clearAllTranslationCache()
                        },
                        onReprocessChapter = {
                            isTranslationEnabled = true
                            if (translationCoordinator.hasManualEditsInChapter()) {
                                confirmReprocessWithManualEdits = true
                            } else {
                                translationCoordinator.retryChapterOrErrors(onlyFailed = false, overwriteManualEdits = false)
                            }
                        }
                    )
                }

                // Manual Edit Dialog when tapping any translated bubble
                editingBubbleRequest?.let { (editPageNum, editBlock) ->
                    var editedDraft by remember(editPageNum, editBlock.id) {
                        mutableStateOf(editBlock.translatedText)
                    }
                    val regionLabel = when (editBlock.regionType) {
                        MangaTextRegionType.DIALOGUE_BUBBLE -> "Burbuja de diálogo"
                        MangaTextRegionType.NARRATION_BOX -> "Cuadro de narración"
                        MangaTextRegionType.SMALL_DIALOGUE -> "Diálogo pequeño"
                        MangaTextRegionType.VERTICAL_TEXT -> "Texto vertical"
                        MangaTextRegionType.CURVED_TEXT -> "Texto curvado"
                        MangaTextRegionType.SFX_ONOMATOPOEIA -> "Onomatopeya / Rótulo"
                        MangaTextRegionType.OUTSIDE_BUBBLE -> "Texto libre"
                    }
                    AlertDialog(
                        onDismissRequest = { editingBubbleRequest = null },
                        containerColor = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Edit, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Editar traducción",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = "Pág. $editPageNum · $regionLabel" + if (editBlock.isManuallyEdited) " · Editado" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (editBlock.isManuallyEdited) kuro.accent else kuro.textMuted
                                    )
                                }
                            }
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                if (editBlock.originalText.isNotBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(kuro.bgElevated)
                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Original (${editBlock.detectedLanguageCode.uppercase()})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                        Text(
                                            text = editBlock.originalText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = editedDraft,
                                    onValueChange = { editedDraft = it },
                                    label = { Text("Texto traducido") },
                                    minLines = 2,
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth().testTag("manga_edit_bubble_input")
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = editedDraft.trim().isNotEmpty(),
                                onClick = {
                                    translationCoordinator.updateBlockTranslation(
                                        pageNumber = editPageNum,
                                        blockId = editBlock.id,
                                        newTranslatedText = editedDraft.trim()
                                    )
                                    editingBubbleRequest = null
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier.testTag("manga_edit_bubble_save")
                            ) { Text("Guardar", maxLines = 1, softWrap = false) }
                        },
                        dismissButton = {
                            TextButton(onClick = { editingBubbleRequest = null }) {
                                Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                            }
                        }
                    )
                }

                // Protect manual edits when user requests re-translating the entire chapter
                if (confirmReprocessWithManualEdits) {
                    AlertDialog(
                        onDismissRequest = { confirmReprocessWithManualEdits = false },
                        containerColor = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        title = {
                            Text(
                                text = "Ediciones manuales detectadas",
                                color = kuro.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(
                                text = "Este capítulo tiene burbujas editadas manualmente. ¿Quieres conservar tus ediciones o volver a traducir también esas burbujas?",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                        },
                        confirmButton = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        confirmReprocessWithManualEdits = false
                                        translationCoordinator.retryChapterOrErrors(
                                            onlyFailed = false,
                                            overwriteManualEdits = false
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Conservar ediciones manuales", maxLines = 1, softWrap = false)
                                }
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    TextButton(onClick = { confirmReprocessWithManualEdits = false }) {
                                        Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                                    }
                                    TextButton(
                                        onClick = {
                                            confirmReprocessWithManualEdits = false
                                            translationCoordinator.retryChapterOrErrors(
                                                onlyFailed = false,
                                                overwriteManualEdits = true
                                            )
                                        }
                                    ) {
                                        Text("Sobrescribir todo", color = kuro.danger, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

private enum class ReaderSlotTapMode {
    SINGLE_PAGE,
    DOUBLE_LEFT,
    DOUBLE_RIGHT
}

@Composable
private fun ReaderPageSlot(
    session: ReaderDocumentSession,
    pageNumber: Int,
    scaleMode: ScaleMode,
    colorFilter: ColorFilter?,
    rotationDeg: Int = 0,
    isWebtoon: Boolean,
    doubleTapZoom: Boolean,
    resetZoomSignal: Int,
    translationResult: PageTranslationResult? = null,
    showTranslationOverlay: Boolean = false,
    translationSettings: ReaderSettings = ReaderSettings(),
    onEditTranslationBlock: ((TranslatedTextBlockOverlay) -> Unit)? = null,
    onRetryTranslation: () -> Unit = {},
    onSkipTranslation: (() -> Unit)? = null,
    tapMode: ReaderSlotTapMode = ReaderSlotTapMode.SINGLE_PAGE,
    onToggleControls: () -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    var retryNonce by remember(pageNumber) { mutableIntStateOf(0) }
    val pageState by produceState<ReaderPageDecodeResult?>(
        initialValue = session.getCachedPage(pageNumber)?.let { ReaderPageDecodeResult.Loaded(it) },
        key1 = session,
        key2 = pageNumber,
        key3 = retryNonce
    ) {
        if (retryNonce > 0) {
            session.invalidatePage(pageNumber)
            value = null
        }
        if (value == null) {
            value = session.loadPageResult(pageNumber)
        }
    }

    var scale by remember(pageNumber) { mutableFloatStateOf(1f) }
    var offset by remember(pageNumber) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(resetZoomSignal) {
        if (resetZoomSignal > 0 && !isWebtoon) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    LaunchedEffect(pageNumber, isWebtoon) {
        if (!isWebtoon) {
            snapshotFlow { scale > 1.05f }
                .distinctUntilChanged()
                .collect { onZoomChanged(it) }
        }
    }

    val contentScale = when (scaleMode) {
        ScaleMode.FIT_WIDTH -> ContentScale.FillWidth
        ScaleMode.FIT_HEIGHT -> ContentScale.FillHeight
        ScaleMode.FIT_SCREEN -> ContentScale.Fit
        ScaleMode.ORIGINAL -> ContentScale.Inside
        ScaleMode.LARGE_SCREEN -> ContentScale.Crop
    }

    val kuro = LocalKuroColors.current
    when (val state = pageState) {
        null -> {
            val cachedAspect = remember(session, pageNumber) { session.getCachedAspectRatio(pageNumber) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        when {
                            isWebtoon && cachedAspect != null -> Modifier.aspectRatio(cachedAspect)
                            isWebtoon -> Modifier.height(480.dp)
                            else -> Modifier.fillMaxSize()
                        }
                    )
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = kuro.accent)
            }
            return
        }

        is ReaderPageDecodeResult.Failed -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isWebtoon) Modifier.height(340.dp) else Modifier.fillMaxSize())
                    .then(
                        if (!isWebtoon) {
                            Modifier.pointerInput(pageNumber) {
                                detectTapGestures(
                                    onTap = { tapOffset ->
                                        val w = size.width.toFloat()
                                        when {
                                            tapOffset.x < w * 0.25f -> onTapLeft()
                                            tapOffset.x > w * 0.75f -> onTapRight()
                                            else -> onToggleControls()
                                        }
                                    }
                                )
                            }
                        } else Modifier
                    )
                    .padding(24.dp)
            ) {
                Surface(
                    color = kuro.bgCard.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Error de página",
                            tint = kuro.danger,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No se pudo cargar la página $pageNumber",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { retryNonce++ },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("retry_page_$pageNumber")
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reintentar página")
                        }
                    }
                }
            }
            return
        }

        is ReaderPageDecodeResult.Loaded -> Unit
    }

    val bitmap = (pageState as ReaderPageDecodeResult.Loaded).bitmap
    val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.02f, 20f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isWebtoon) Modifier.aspectRatio(aspect) else Modifier.fillMaxSize())
            .onSizeChanged { containerSize = it }
            .then(
                if (!isWebtoon) {
                    Modifier.pointerInput(doubleTapZoom, pageNumber) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (doubleTapZoom) {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.3f
                                    }
                                }
                            },
                            onTap = { tapOffset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val nx = tapOffset.x / w
                                val ny = tapOffset.y / h
                                if (scale > 1.05f) {
                                    if (nx in 0.22f..0.78f && ny in 0.16f..0.84f) {
                                        onToggleControls()
                                    }
                                } else {
                                    when (tapMode) {
                                        ReaderSlotTapMode.SINGLE_PAGE -> when {
                                            nx < 0.24f -> onTapLeft()
                                            nx > 0.76f -> onTapRight()
                                            ny in 0.16f..0.84f -> onToggleControls()
                                        }
                                        ReaderSlotTapMode.DOUBLE_LEFT -> when {
                                            nx < 0.45f -> onTapLeft()
                                            ny in 0.16f..0.84f -> onToggleControls()
                                        }
                                        ReaderSlotTapMode.DOUBLE_RIGHT -> when {
                                            nx > 0.55f -> onTapRight()
                                            ny in 0.16f..0.84f -> onToggleControls()
                                        }
                                    }
                                }
                            }
                        )
                    }
                } else Modifier
            )
            .then(
                if (!isWebtoon) {
                    Modifier.pointerInput(pageNumber) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || scale > 1.05f) {
                                    val newScale = (scale * zoomChange).coerceIn(1f, 4.5f)
                                    scale = newScale
                                    if (newScale > 1.05f) {
                                        val maxX = containerSize.width * (newScale - 1f) / 2f
                                        val maxY = containerSize.height * (newScale - 1f) / 2f
                                        offset = Offset(
                                            x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                            y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                        )
                                        event.changes.forEach { it.consume() }
                                    } else {
                                        offset = Offset.Zero
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else Modifier
            )
    ) {
        val effectiveContentScale = if (isWebtoon) ContentScale.FillWidth else contentScale
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                    rotationZ = rotationDeg.toFloat()
                )
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Página $pageNumber",
                contentScale = effectiveContentScale,
                filterQuality = FilterQuality.High,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
            if (showTranslationOverlay) {
                MangaPageTranslationOverlay(
                    pageResult = translationResult,
                    containerSize = containerSize,
                    bitmapWidth = bitmap.width,
                    bitmapHeight = bitmap.height,
                    contentScale = effectiveContentScale,
                    sourceBitmap = bitmap,
                    fontScale = translationSettings.mangaTranslationFontScale,
                    colorMode = translationSettings.mangaTranslationColorMode,
                    presentation = translationSettings.mangaTranslationPresentation,
                    fontFamilyKey = translationSettings.mangaTranslationFontFamily,
                    fontWeightKey = translationSettings.mangaTranslationFontWeight,
                    textAlignKey = translationSettings.mangaTranslationTextAlign,
                    lineHeightMult = translationSettings.mangaTranslationLineHeightMult,
                    autoFit = translationSettings.mangaTranslationAutoFit,
                    fixedFontSp = translationSettings.mangaTranslationFixedFontSp,
                    customTextColorHex = translationSettings.mangaTranslationTextColorHex,
                    customBgColorHex = translationSettings.mangaTranslationBgColorHex,
                    bgOpacity = translationSettings.mangaTranslationBgOpacity,
                    innerPaddingDp = translationSettings.mangaTranslationInnerPaddingDp,
                    verticalPosKey = translationSettings.mangaTranslationVerticalPos,
                    onRetryPage = onRetryTranslation,
                    onSkipPage = onSkipTranslation,
                    onEditBlock = onEditTranslationBlock,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private fun chapterStartPage(ch: com.example.data.model.MangaChapter): Int {
    return if (ch.endPage > 0 || ch.startPage > 1) ch.startPage.coerceAtLeast(1) else ch.currentPage.coerceAtLeast(1)
}

private fun chapterEndPage(
    ch: com.example.data.model.MangaChapter,
    nextCh: com.example.data.model.MangaChapter?,
    totalPages: Int
): Int {
    if (ch.endPage >= ch.startPage && ch.endPage > 0) return ch.endPage.coerceAtMost(totalPages)
    val start = chapterStartPage(ch)
    if (nextCh != null) {
        val nextStart = chapterStartPage(nextCh)
        if (nextStart > start) return (nextStart - 1).coerceAtMost(totalPages)
    }
    return (start + ch.pageCount.coerceAtLeast(1) - 1).coerceAtMost(totalPages)
}

private fun resolveActiveChapterIndex(
    chapters: List<com.example.data.model.MangaChapter>,
    currentPage: Int,
    totalPages: Int
): Int {
    if (chapters.isEmpty()) return -1
    chapters.forEachIndexed { idx, ch ->
        val start = chapterStartPage(ch)
        val end = chapterEndPage(ch, chapters.getOrNull(idx + 1), totalPages)
        if (currentPage in start..end) return idx
    }
    return chapters.indexOfLast { chapterStartPage(it) <= currentPage }.coerceAtLeast(0)
}



private fun buildReaderColorFilter(brightness: Int, invert: Boolean): ColorFilter? {
    if (brightness == 100 && !invert) return null
    val scale = (brightness / 100f).coerceIn(0.4f, 1.5f)
    val matrix = if (invert) {
        ColorMatrix(
            floatArrayOf(
                -scale, 0f, 0f, 0f, 255f,
                0f, -scale, 0f, 0f, 255f,
                0f, 0f, -scale, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    } else {
        ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, 0f,
                0f, scale, 0f, 0f, 0f,
                0f, 0f, scale, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
    return ColorFilter.colorMatrix(matrix)
}

@Composable
private fun ReaderHudActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accentTint: Color = Color.White,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(icon, contentDescription = label, tint = accentTint, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
            softWrap = false
        )
    }
}

