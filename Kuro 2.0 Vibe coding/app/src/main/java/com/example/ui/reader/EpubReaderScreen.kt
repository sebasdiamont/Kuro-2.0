package com.example.ui.reader

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.model.BookBookmark
import com.example.data.model.BookNote
import com.example.data.model.BookReadingProfile
import com.example.data.model.DEFAULT_BOOK_PROFILES
import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.MangaItem
import com.example.data.model.ReaderSettings
import com.example.data.model.ReadingTimeStats
import com.example.data.model.SavedCustomFont
import com.example.data.model.TranslationProviderProfile
import com.example.data.parser.EpubBookSession
import com.example.data.parser.FileParserService
import com.example.data.reader.BookChapterSource
import com.example.data.reader.BookChapterTranslationOutcome
import com.example.data.reader.BookChapterTranslationRun
import com.example.data.reader.BookChapterTranslator
import com.example.data.reader.BookOriginalBackupManager
import com.example.data.reader.BookTranslationCoordinator
import com.example.data.reader.BookTranslationCoordinatorRegistry
import com.example.data.reader.BookTranslationJobStatus
import com.example.data.reader.BookTranslationStartRequest
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseTranslationManager
import com.example.data.reader.MlKitLocalTranslationManager
import com.example.data.reader.ProviderAvailabilityState
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.UnifiedTranslationClient
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private data class PendingBookTranslationOutcome(
    val chapterIndex: Int,
    val chapterTitle: String,
    val originalHtml: String,
    val outcome: BookChapterTranslationOutcome,
    val targetLang: String = "es"
)

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubReaderScreen(
    manga: MangaItem,
    startChapter: Int,
    readerSettings: ReaderSettings,
    keepScreenAwake: Boolean,
    bookProfiles: List<BookReadingProfile> = DEFAULT_BOOK_PROFILES,
    bookmarks: List<BookBookmark> = emptyList(),
    notes: List<BookNote> = emptyList(),
    readingStats: ReadingTimeStats? = null,
    onSaveChapterProgress: (Int) -> Unit,
    onUpdateReaderSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onApplyBookProfile: (BookReadingProfile) -> Unit = {},
    onSaveCustomBookProfile: (String) -> Unit = {},
    onDeleteCustomBookProfile: (String) -> Unit = {},
    onAddBookmark: (chapterIndex: Int, chapterTitle: String, label: String) -> Unit = { _, _, _ -> },
    onDeleteBookmark: (String) -> Unit = {},
    onAddNote: (chapterIndex: Int, chapterTitle: String, excerpt: String, note: String) -> Unit = { _, _, _, _ -> },
    onDeleteNote: (String) -> Unit = {},
    onRecordReadingSeconds: (Long) -> Unit = {},
    onOpenAudiobook: ((Int) -> Unit)? = null,
    onRelinkFile: () -> Unit,
    onMinimize: ((Int) -> Unit)? = null,
    onClose: (Int) -> Unit,
    translationProviders: List<TranslationProviderProfile> = DEFAULT_TRANSLATION_PROVIDERS,
    translationCredentialStore: SecureTranslationCredentialStore? = null,
    bookTranslationTargetLang: String = "es",
    bookTranslationProviderId: String = FREE_BUILTIN_PROVIDER_ID,
    bookTranslationModelOverride: String = "",
    translatorUiAdvancedMode: Boolean = false,
    onSaveTranslationProvider: (TranslationProviderProfile, String?) -> Unit = { _, _ -> },
    onDeleteTranslationProvider: (String) -> Unit = {},
    onUpdateBookTranslatorPrefs: (targetLang: String, providerId: String, modelOverride: String, advancedUi: Boolean) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    val view = LocalView.current
    val kuro = LocalKuroColors.current
    val scope = rememberCoroutineScope()

    var session by remember { mutableStateOf<EpubBookSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var currentChapterIndex by remember(manga.id) { mutableIntStateOf((startChapter - 1).coerceAtLeast(0)) }

    var isFullscreen by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showTypographySheet by remember { mutableStateOf(false) }
    var showBookmarksNotesSheet by remember { mutableStateOf(false) }
    var showSearchDictSheet by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isWebViewSettled by remember(manga.id) { mutableStateOf(false) }

    var autoScrollRunning by remember(manga.id) { mutableStateOf(false) }
    var paginatedPageInfo by remember { mutableStateOf("1 / 1") }
    var pendingJumpToLastPage by remember(manga.id) { mutableStateOf(false) }
    var liveSessionSeconds by remember(manga.id) { mutableLongStateOf(0L) }
    var unsavedReadingSeconds by remember(manga.id) { mutableLongStateOf(0L) }

    var selectedTextBuffer by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<EpubSearchHit>>(emptyList()) }
    var isSearchingBook by remember { mutableStateOf(false) }
    var pendingHighlightQuery by remember { mutableStateOf<String?>(null) }

    // Book Chapter Translator state (session-only temporary files & recoverable original backups)
    val backupManager = remember(context) { BookOriginalBackupManager(context.applicationContext) }
    var replacedChapterIndices by remember(manga.id) { mutableStateOf(backupManager.getReplacedChapterIndices(manga.id)) }
    var viewingOriginalChapters by remember(manga.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var sessionTempChapterFiles by remember(manga.id) { mutableStateOf<Map<Int, File>>(emptyMap()) }
    var origPreviewChapterFiles by remember(manga.id) { mutableStateOf<Map<Int, File>>(emptyMap()) }
    var chapterReloadNonce by remember { mutableIntStateOf(0) }

    val resolvedCredStore = remember(translationCredentialStore, context) {
        translationCredentialStore ?: SecureTranslationCredentialStore(context.applicationContext)
    }
    var credentialRevision by remember { mutableIntStateOf(0) }
    val activeBookProvider = remember(translationProviders, bookTranslationProviderId) {
        SecureTranslationCredentialStore.resolveProvider(translationProviders, bookTranslationProviderId)
    }
    val activeBookApiKey = remember(activeBookProvider.id, translationProviders, credentialRevision) {
        resolvedCredStore.getApiKey(activeBookProvider.id)
    }
    val isLowRamDevice = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    }

    val translationCoordinator = remember(context) {
        BookTranslationCoordinatorRegistry.getOrCreate(context.applicationContext)
    }
    val allLiveBookTx by translationCoordinator.liveStates.collectAsState()
    val allResumableBookTx by translationCoordinator.resumableByBook.collectAsState()
    val completedSingleTx by translationCoordinator.singleChapterCompleted.collectAsState()
    val mlKitModelStatuses by MlKitLocalTranslationManager.modelStatuses.collectAsState()
    val isRefreshingMlKit by MlKitLocalTranslationManager.isRefreshing.collectAsState()
    val localProseStates by LocalProseTranslationManager.downloadStates.collectAsState()
    val activeLocalProseModelId by LocalProseTranslationManager.activeModelId.collectAsState()
    val localProseAutoFallback by LocalProseTranslationManager.autoFallbackEnabled.collectAsState()
    val localProsePreferGpu by LocalProseTranslationManager.preferGpuBackend.collectAsState()
    val liveBookTx = allLiveBookTx[manga.id]
    val resumableBookTx = allResumableBookTx[manga.id]
    val isTranslatingBookChapter = liveBookTx?.status == BookTranslationJobStatus.RUNNING
    val isBookTxPaused = liveBookTx?.status == BookTranslationJobStatus.PAUSED

    var showBookTranslatorDialog by remember { mutableStateOf(false) }
    var bookSourceLang by remember(manga.id) { mutableStateOf("auto") }
    var bookAvailability by remember { mutableStateOf(ProviderAvailabilityState.READY_FREE) }
    var localBookTranslationError by remember { mutableStateOf<String?>(null) }
    var pendingTranslationOutcome by remember { mutableStateOf<PendingBookTranslationOutcome?>(null) }

    val latestSettings by rememberUpdatedState(readerSettings)
    val latestRecordReadingSeconds by rememberUpdatedState(onRecordReadingSeconds)

    val customFontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val (displayName, _) = FileParserService.queryUriDisplayNameAndSize(context, uri)
                val isOtf = displayName.lowercase().endsWith(".otf")
                val ext = if (isOtf) "otf" else "ttf"
                val cleanName = displayName.substringBeforeLast('.').ifBlank { "Fuente personalizada" }
                val fontsDir = File(context.filesDir, "kuro_fonts").apply { mkdirs() }
                val dest = File(fontsDir, "custom_epub_${System.currentTimeMillis()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                onUpdateReaderSettings { current ->
                    val existing = current.savedCustomFonts.filter { File(it.filePath).exists() && it.filePath != dest.absolutePath }
                    val updatedList = (listOf(SavedCustomFont(name = cleanName, filePath = dest.absolutePath)) + existing).take(10)
                    current.copy(
                        epubCustomFontPath = dest.absolutePath,
                        epubFontFamily = "'KuroCustomFont', serif",
                        savedCustomFonts = updatedList
                    )
                }
            }
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onClose(currentChapterIndex + 1)
        }
    }

    // Immersive bars + keepScreenAwake + window brightness + orientation lock cleanly restored on dispose
    DisposableEffect(
        keepScreenAwake,
        isFullscreen,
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
            if (isFullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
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

    // Track reading duration while EPUB is open and flush on dispose
    LaunchedEffect(manga.id, session) {
        if (session == null) return@LaunchedEffect
        while (isActive) {
            delay(1000L)
            liveSessionSeconds++
            unsavedReadingSeconds++
            if (unsavedReadingSeconds >= 15L) {
                val delta = unsavedReadingSeconds
                unsavedReadingSeconds = 0L
                latestRecordReadingSeconds(delta)
            }
        }
    }

    DisposableEffect(manga.id) {
        onDispose {
            // Active book translation runs in BookTranslationCoordinator so leaving the reader preserves progress
            sessionTempChapterFiles.values.forEach { runCatching { it.delete() } }
            origPreviewChapterFiles.values.forEach { runCatching { it.delete() } }
            if (unsavedReadingSeconds > 0L) {
                latestRecordReadingSeconds(unsavedReadingSeconds)
                unsavedReadingSeconds = 0L
            }
        }
    }

    LaunchedEffect(manga.id, manga.isAvailable, manga.fileUri, manga.internalFilePath) {
        isLoading = true
        loadError = null
        runCatching {
            FileParserService.openEpubSession(context, manga)
        }.onSuccess { opened ->
            session = opened
            currentChapterIndex = currentChapterIndex.coerceIn(0, opened.chapters.lastIndex)
            replacedChapterIndices = backupManager.getReplacedChapterIndices(manga.id)
            isLoading = false
        }.onFailure { err ->
            loadError = err.message ?: "No se pudo abrir el libro EPUB."
            isLoading = false
        }
    }

    // Discard any read-once temporary session translations immediately when switching chapter
    LaunchedEffect(currentChapterIndex) {
        val staleTemps = sessionTempChapterFiles.filterKeys { it != currentChapterIndex }
        if (staleTemps.isNotEmpty()) {
            staleTemps.values.forEach { runCatching { it.delete() } }
            sessionTempChapterFiles = sessionTempChapterFiles.filterKeys { it == currentChapterIndex }
        }
        delay(350)
        onSaveChapterProgress(currentChapterIndex + 1)
    }

    // Safety fallback so loading curtain never stalls WebView visibility
    LaunchedEffect(isWebViewSettled, currentChapterIndex, readerSettings.epubPaginatedMode, chapterReloadNonce) {
        if (!isWebViewSettled) {
            delay(850L)
            isWebViewSettled = true
        }
    }

    LaunchedEffect(showBookTranslatorDialog, activeBookProvider, activeBookApiKey, bookTranslationModelOverride) {
        bookAvailability = UnifiedTranslationClient.checkAvailability(
            context = context,
            profile = activeBookProvider,
            apiKey = activeBookApiKey,
            modelOverride = bookTranslationModelOverride
        )
    }

    LaunchedEffect(showBookTranslatorDialog) {
        if (showBookTranslatorDialog) {
            translationCoordinator.refreshResumableJobs()
            MlKitLocalTranslationManager.refreshDownloadedModels()
            LocalProseTranslationManager.refreshInstalledStates(context.applicationContext)
        }
    }

    LaunchedEffect(liveBookTx?.lastUpdatedChapterIndex, liveBookTx?.completedChapterIndices?.size) {
        val updatedIdx = liveBookTx?.lastUpdatedChapterIndex ?: return@LaunchedEffect
        replacedChapterIndices = withContext(Dispatchers.IO) {
            backupManager.getReplacedChapterIndices(manga.id)
        }
        if (updatedIdx == currentChapterIndex && updatedIdx !in viewingOriginalChapters) {
            sessionTempChapterFiles[updatedIdx]?.let { runCatching { it.delete() } }
            sessionTempChapterFiles = sessionTempChapterFiles - updatedIdx
            chapterReloadNonce++
        }
    }

    LaunchedEffect(completedSingleTx?.timestampMs) {
        val event = completedSingleTx ?: return@LaunchedEffect
        if (event.bookId == manga.id) {
            showBookTranslatorDialog = false
            pendingTranslationOutcome = PendingBookTranslationOutcome(
                chapterIndex = event.chapterIndex,
                chapterTitle = event.chapterTitle,
                originalHtml = event.originalHtml,
                outcome = event.outcome,
                targetLang = event.targetLang
            )
            translationCoordinator.consumeSingleChapterCompleted(event.timestampMs)
        }
    }

    LaunchedEffect(readerSettings.epubAutoScrollEnabled, readerSettings.epubPaginatedMode) {
        if (!readerSettings.epubAutoScrollEnabled || readerSettings.epubPaginatedMode) {
            autoScrollRunning = false
        } else {
            autoScrollRunning = true
        }
    }

    // Smooth auto-scroll coroutine for continuous mode
    LaunchedEffect(
        autoScrollRunning,
        readerSettings.epubAutoScrollEnabled,
        readerSettings.epubPaginatedMode,
        readerSettings.epubAutoScrollSpeed,
        currentChapterIndex,
        webViewRef
    ) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!readerSettings.epubAutoScrollEnabled || !autoScrollRunning || readerSettings.epubPaginatedMode) return@LaunchedEffect
        var bottomTicks = 0
        while (isActive) {
            delay(36L)
            val pxStep = (1.5f * readerSettings.epubAutoScrollSpeed).coerceIn(0.6f, 8f)
            wv.evaluateJavascript(
                "(function(){ window.scrollBy(0, $pxStep); return ((window.innerHeight + window.scrollY) >= (document.documentElement.scrollHeight - 6)) ? 'END' : 'OK'; })();"
            ) { res ->
                val clean = res?.trim('"')
                if (clean == "END") {
                    bottomTicks++
                    val totalChapters = session?.chapters?.size ?: 0
                    if (bottomTicks > 25 && latestSettings.epubAutoNextChapter && currentChapterIndex + 1 < totalChapters) {
                        bottomTicks = 0
                        currentChapterIndex++
                    } else if (bottomTicks > 40) {
                        autoScrollRunning = false
                    }
                } else {
                    bottomTicks = 0
                }
            }
        }
    }

    fun resolveThemeColors(s: ReaderSettings): Pair<String, String> = when (s.epubTheme) {
        "light" -> "#FFFFFF" to "#18181B"
        "dark" -> "#121318" to "#E4E4E7"
        "amoled" -> "#000000" to "#E4E4E7"
        "custom" -> s.epubCustomBgHex to s.epubCustomTextHex
        else -> "#F4ECD8" to "#433422"
    }

    fun applyTypographyJs(
        wv: WebView?,
        activeSettings: ReaderSettings = latestSettings,
        forceRefresh: Boolean = false,
        jumpToLastPage: Boolean = false,
        onSettled: (() -> Unit)? = null
    ) {
        if (wv == null) {
            onSettled?.invoke()
            return
        }
        val (bg, fg) = resolveThemeColors(activeSettings)
        val formattedLineHeight = String.format(Locale.US, "%.2f", activeSettings.epubLineHeight)
        val formattedParaSpacing = String.format(Locale.US, "%.2f", activeSettings.epubParagraphSpacing)
        val formattedIndent = String.format(Locale.US, "%.2f", activeSettings.epubTextIndentEm)
        val marginPx = activeSettings.epubMarginDp.coerceIn(4, 60)
        val gapPx = marginPx * 2
        val maxWidthPx = activeSettings.epubMaxWidthDp.coerceIn(420, 1600)
        val customFace = activeSettings.epubCustomFontPath?.let { path ->
            val f = File(path)
            if (f.exists()) {
                val fmt = if (f.name.lowercase().endsWith(".otf")) "opentype" else "truetype"
                "@font-face { font-family: 'KuroCustomFont'; src: url('https://kuro-fonts.local/${f.name}') format('$fmt'); font-weight: normal; font-style: normal; }"
            } else ""
        }.orEmpty()

        val paginatedCss = if (activeSettings.epubPaginatedMode) {
            """
            html {
                margin: 0 !important;
                padding: 0 !important;
                width: 100% !important;
                height: 100% !important;
                overflow: hidden !important;
            }
            body {
                margin: 0 !important;
                padding: 26px ${marginPx}px 28px ${marginPx}px !important;
                width: __KURO_VW__px !important;
                height: __KURO_VH__px !important;
                max-width: none !important;
                box-sizing: border-box !important;
                column-width: __KURO_COLW__px !important;
                column-gap: ${gapPx}px !important;
                column-fill: auto !important;
                overflow-x: hidden !important;
                overflow-y: hidden !important;
            }
            """.trimIndent()
        } else {
            """
            html {
                margin: 0 !important;
                padding: 0 !important;
                overflow-x: hidden !important;
                overflow-y: auto !important;
                height: auto !important;
            }
            body {
                padding: 28px ${marginPx}px 68px ${marginPx}px !important;
                margin: 0 auto !important;
                width: auto !important;
                max-width: ${maxWidthPx}px !important;
                column-width: auto !important;
                column-gap: normal !important;
                height: auto !important;
                overflow-x: hidden !important;
                overflow-y: visible !important;
                box-sizing: border-box !important;
            }
            """.trimIndent()
        }

        val cssTemplate = """
            $customFace
            html, body, p, div, span, li, blockquote, section, article, dd, dt, pre, td, h1, h2, h3, h4 {
                font-family: ${activeSettings.epubFontFamily} !important;
                font-weight: ${activeSettings.epubFontWeight} !important;
                line-height: $formattedLineHeight !important;
                color: $fg !important;
            }
            p, li, blockquote {
                margin-bottom: ${formattedParaSpacing}em !important;
                text-indent: ${formattedIndent}em !important;
                text-align: ${activeSettings.epubTextAlign} !important;
            }
            html, body {
                background: $bg !important;
                font-size: ${activeSettings.epubFontSize}% !important;
                overflow-wrap: break-word !important;
                word-break: break-word !important;
            }
            $paginatedCss
            pre, code, table, blockquote, figure {
                max-width: 100% !important;
                box-sizing: border-box !important;
            }
            pre, code {
                white-space: pre-wrap !important;
                overflow-wrap: anywhere !important;
            }
            img {
                max-width: 100% !important;
                max-height: calc(100vh - 76px) !important;
                width: auto !important;
                height: auto !important;
                object-fit: contain !important;
                break-inside: avoid !important;
            }
            a { color: #8B5CF6 !important; }
        """.trimIndent().replace("\n", " ")

        val cssTemplateLiteral = JSONObject.quote(cssTemplate)
        val paginatedFlag = activeSettings.epubPaginatedMode
        val js = """
            (function() {
                if (!window.__kuroResolveCss) {
                    window.__kuroResolveCss = function(tpl, gap) {
                        var d = document.documentElement;
                        var vw = Math.max(240, Math.floor((d && d.clientWidth) ? d.clientWidth : (window.innerWidth || 360)));
                        var vh = Math.max(240, Math.floor((d && d.clientHeight) ? d.clientHeight : (window.innerHeight || 640)));
                        var colW = Math.max(120, vw - gap);
                        return tpl
                            .replace(/__KURO_VW__/g, String(vw))
                            .replace(/__KURO_VH__/g, String(vh))
                            .replace(/__KURO_COLW__/g, String(colW));
                    };
                }
                if (!window.__kuroGetPager) {
                    window.__kuroGetPager = function() {
                        var b = document.body;
                        var d = document.documentElement;
                        var w = Math.max(1, Math.floor((d && d.clientWidth) ? d.clientWidth : (window.innerWidth || (b ? b.clientWidth : 1) || 1)));
                        var useBody = b && (b.scrollWidth > w + 2);
                        var se = useBody ? b : (document.scrollingElement || d || b);
                        var sw = Math.max(w, se ? se.scrollWidth : w);
                        var maxScroll = Math.max(0, sw - w);
                        var total = (maxScroll <= 4) ? 1 : (1 + Math.ceil((maxScroll - 4) / w));
                        var getScrollLeft = function() {
                            return useBody ? (b.scrollLeft || 0) : (window.scrollX || (se ? se.scrollLeft : 0) || 0);
                        };
                        var setScrollLeft = function(x, smooth) {
                            var clamped = Math.max(0, Math.min(maxScroll, Math.round(x)));
                            if (useBody) {
                                if (b.scrollTo) {
                                    b.scrollTo({ left: clamped, top: 0, behavior: smooth ? 'smooth' : 'auto' });
                                } else {
                                    b.scrollLeft = clamped;
                                }
                            } else {
                                window.scrollTo({ left: clamped, top: 0, behavior: smooth ? 'smooth' : 'auto' });
                                if (se && !smooth) se.scrollLeft = clamped;
                            }
                        };
                        var sl = getScrollLeft();
                        var cur;
                        if (total <= 1) {
                            cur = 0;
                        } else if (sl >= maxScroll - 3) {
                            cur = total - 1;
                        } else {
                            cur = Math.max(0, Math.min(total - 1, Math.round(sl / w)));
                        }
                        return { w: w, maxScroll: maxScroll, total: total, cur: cur, getScrollLeft: getScrollLeft, setScrollLeft: setScrollLeft };
                    };
                }
                if (!window.__kuroSyncBridge) {
                    window.__kuroSyncBridge = function() {
                        if (!window.__kuroPaginated || !window.__kuroGetPager) return '';
                        var p = window.__kuroGetPager();
                        var info = (p.cur + 1) + ' / ' + p.total;
                        if (window.__kuroLastEmittedInfo !== info) {
                            window.__kuroLastEmittedInfo = info;
                            if (window.KuroEpubBridge && window.KuroEpubBridge.onPageInfoChanged) {
                                window.KuroEpubBridge.onPageInfoChanged(info);
                            }
                        }
                        return info;
                    };
                }
                if (!window.__kuroListenersWired) {
                    window.__kuroListenersWired = true;
                    window.addEventListener('resize', function() {
                        if (!window.__kuroPaginated) return;
                        if (window.__kuroResizeTimer) clearTimeout(window.__kuroResizeTimer);
                        window.__kuroResizeTimer = setTimeout(function() {
                            if (!window.__kuroPaginated || !window.__kuroGetPager) return;
                            var styleEl = document.getElementById('kuro-epub-style');
                            if (styleEl && window.__kuroCssTemplate) {
                                styleEl.textContent = window.__kuroResolveCss(window.__kuroCssTemplate, window.__kuroGapPx || 32);
                            }
                            var prevRatio = (typeof window.__kuroLastPageRatio === 'number') ? window.__kuroLastPageRatio : 0;
                            requestAnimationFrame(function() {
                                var p = window.__kuroGetPager();
                                var target = p.total <= 1 ? 0 : Math.round(prevRatio * (p.total - 1));
                                p.setScrollLeft(target * p.w, false);
                                window.__kuroTargetPage = target;
                                window.__kuroTargetTime = 0;
                                window.__kuroSyncBridge();
                            });
                        }, 60);
                    });
                }

                window.__kuroCssTemplate = $cssTemplateLiteral;
                window.__kuroGapPx = $gapPx;
                var style = document.getElementById('kuro-epub-style');
                var cssText = window.__kuroResolveCss(window.__kuroCssTemplate, $gapPx);
                var prevCss = window.__kuroAppliedCss || '';
                var prevPaginated = (typeof window.__kuroPaginated === 'boolean') ? window.__kuroPaginated : null;
                var modeChanged = (prevPaginated !== null && prevPaginated !== $paginatedFlag);
                var cssChanged = (!style || prevCss !== cssText || modeChanged);

                if (!$forceRefresh && !cssChanged && !$jumpToLastPage) {
                    return window.__kuroSyncBridge();
                }

                var savedRatio = null;
                if (modeChanged) {
                    if (prevPaginated === true && window.__kuroGetPager) {
                        var oldP = window.__kuroGetPager();
                        savedRatio = oldP.total > 1 ? (oldP.cur / (oldP.total - 1)) : 0;
                    } else if (prevPaginated === false) {
                        var docH = Math.max(1, (document.documentElement.scrollHeight || 1) - (window.innerHeight || 1));
                        savedRatio = docH > 4 ? Math.max(0, Math.min(1, (window.scrollY || 0) / docH)) : 0;
                    }
                } else if (prevPaginated === true && $paginatedFlag && window.__kuroGetPager && !$jumpToLastPage) {
                    var curP = window.__kuroGetPager();
                    savedRatio = curP.total > 1 ? (curP.cur / (curP.total - 1)) : 0;
                }

                if (!style) {
                    style = document.createElement('style');
                    style.id = 'kuro-epub-style';
                    var target = document.head || document.documentElement || document.body;
                    if (target) target.appendChild(style);
                }
                if (style.textContent !== cssText) {
                    style.textContent = cssText;
                }
                window.__kuroAppliedCss = cssText;
                window.__kuroPaginated = $paginatedFlag;
                window.__kuroTargetPage = null;
                window.__kuroTargetTime = 0;

                if ($paginatedFlag) {
                    var imgs = document.querySelectorAll('img');
                    for (var i = 0; i < imgs.length; i++) {
                        if (!imgs[i].__kuroImgWired) {
                            imgs[i].__kuroImgWired = true;
                            imgs[i].addEventListener('load', function() {
                                if (window.__kuroImgTimer) clearTimeout(window.__kuroImgTimer);
                                window.__kuroImgTimer = setTimeout(function() {
                                    requestAnimationFrame(function() { window.__kuroSyncBridge(); });
                                }, 50);
                            });
                        }
                    }
                    if (document.fonts && document.fonts.ready && !window.__kuroFontsWired) {
                        window.__kuroFontsWired = true;
                        document.fonts.ready.then(function() {
                            requestAnimationFrame(function() { window.__kuroSyncBridge(); });
                        });
                    }
                    var p = window.__kuroGetPager();
                    if ($jumpToLastPage) {
                        var lastIdx = Math.max(0, p.total - 1);
                        p.setScrollLeft(lastIdx * p.w, false);
                        window.__kuroLastPageRatio = p.total > 1 ? 1 : 0;
                        requestAnimationFrame(function() {
                            var p2 = window.__kuroGetPager();
                            var last2 = Math.max(0, p2.total - 1);
                            p2.setScrollLeft(last2 * p2.w, false);
                            window.__kuroLastPageRatio = p2.total > 1 ? 1 : 0;
                            window.__kuroSyncBridge();
                        });
                        return (lastIdx + 1) + ' / ' + p.total;
                    } else if (savedRatio !== null) {
                        var targetIdx = p.total <= 1 ? 0 : Math.round(savedRatio * (p.total - 1));
                        p.setScrollLeft(targetIdx * p.w, false);
                        window.__kuroLastPageRatio = savedRatio;
                        requestAnimationFrame(function() {
                            var p2 = window.__kuroGetPager();
                            var t2 = p2.total <= 1 ? 0 : Math.round(savedRatio * (p2.total - 1));
                            p2.setScrollLeft(t2 * p2.w, false);
                            window.__kuroSyncBridge();
                        });
                        return (targetIdx + 1) + ' / ' + p.total;
                    } else {
                        p.setScrollLeft(0, false);
                        window.__kuroLastPageRatio = 0;
                        window.__kuroSyncBridge();
                        return '1 / ' + p.total;
                    }
                } else {
                    if (savedRatio !== null) {
                        requestAnimationFrame(function() {
                            var docH = Math.max(0, (document.documentElement.scrollHeight || 0) - (window.innerHeight || 0));
                            window.scrollTo({ top: Math.round(savedRatio * docH), left: 0, behavior: 'auto' });
                        });
                    }
                    return '';
                }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { res ->
            val txt = res?.trim('"').orEmpty()
            if (txt.contains("/") && txt != paginatedPageInfo) paginatedPageInfo = txt
            if (onSettled != null) {
                wv.postDelayed({ onSettled() }, 42L)
            }
        }
    }

    fun stepPaginatedPage(delta: Int) {
        val wv = webViewRef ?: return
        val totalChapters = session?.chapters?.size ?: 1
        val js = """
            (function() {
                if (!window.__kuroGetPager) return '';
                var p = window.__kuroGetPager();
                var now = Date.now();
                var baseCur = (typeof window.__kuroTargetPage === 'number' && (now - (window.__kuroTargetTime || 0)) < 380)
                    ? window.__kuroTargetPage
                    : p.cur;
                baseCur = Math.max(0, Math.min(p.total - 1, baseCur));
                var next = baseCur + ($delta);
                if (next < 0) return 'PREV_CHAP';
                if (next >= p.total) return 'NEXT_CHAP';
                window.__kuroTargetPage = next;
                window.__kuroTargetTime = now;
                window.__kuroLastPageRatio = p.total > 1 ? (next / (p.total - 1)) : 0;
                p.setScrollLeft(next * p.w, true);
                return (next + 1) + ' / ' + p.total;
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val res = raw?.trim('"').orEmpty()
            when (res) {
                "PREV_CHAP" -> if (currentChapterIndex > 0) {
                    pendingJumpToLastPage = true
                    currentChapterIndex--
                }
                "NEXT_CHAP" -> if (currentChapterIndex < totalChapters - 1) {
                    pendingJumpToLastPage = false
                    currentChapterIndex++
                }
                else -> if (res.contains("/")) paginatedPageInfo = res
            }
        }
    }

    val latestStepPaginatedPage by rememberUpdatedState(::stepPaginatedPage)
    val latestToggleFullscreen by rememberUpdatedState { isFullscreen = !isFullscreen }

    fun captureSelectionThen(action: (String) -> Unit) {
        val wv = webViewRef
        if (wv == null) {
            action("")
            return
        }
        wv.evaluateJavascript("(window.getSelection ? window.getSelection().toString() : '').trim()") { raw ->
            val cleaned = raw?.let {
                runCatching { JSONObject("{\"v\":$it}").optString("v", "") }.getOrNull()
            }?.trim().orEmpty()
            action(cleaned)
        }
    }

    fun runBookSearch() {
        val activeSession = session ?: return
        val q = searchQuery.trim()
        if (q.length < 2) return
        scope.launch {
            isSearchingBook = true
            val hits = withContext(Dispatchers.IO) {
                val results = mutableListOf<EpubSearchHit>()
                val lowerQ = q.lowercase()
                activeSession.chapters.forEachIndexed { idx, ch ->
                    val rawHtml = runCatching { File(ch.filePath).readText() }.getOrDefault("")
                    val plain = rawHtml
                        .replace(Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ")
                        .replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    val lowerPlain = plain.lowercase()
                    val firstIdx = lowerPlain.indexOf(lowerQ)
                    if (firstIdx >= 0) {
                        var count = 0
                        var scan = firstIdx
                        while (scan >= 0) {
                            count++
                            scan = lowerPlain.indexOf(lowerQ, scan + lowerQ.length)
                        }
                        val snippetStart = (firstIdx - 38).coerceAtLeast(0)
                        val snippetEnd = (firstIdx + q.length + 72).coerceAtMost(plain.length)
                        val snippet = (if (snippetStart > 0) "..." else "") +
                            plain.substring(snippetStart, snippetEnd) +
                            (if (snippetEnd < plain.length) "..." else "")
                        results += EpubSearchHit(
                            chapterIndex = idx,
                            chapterTitle = ch.title,
                            snippet = snippet,
                            matchCount = count
                        )
                    }
                }
                results
            }
            searchResults = hits
            isSearchingBook = false
        }
    }

    fun openExternalDictionary(query: String) {
        val clean = query.trim().take(80)
        if (clean.isEmpty()) return
        val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, clean)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        }
        val chooser = Intent.createChooser(processTextIntent, "Definir o traducir")
        val fallbackUri = Uri.parse("https://es.wiktionary.org/wiki/${Uri.encode(clean.lowercase())}")
        val opened = runCatching { context.startActivity(chooser); true }.getOrDefault(false)
        if (!opened) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUri)) }
        }
    }

    LaunchedEffect(readerSettings.epubPaginatedMode, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.isVerticalScrollBarEnabled = !readerSettings.epubPaginatedMode
        isWebViewSettled = false
        applyTypographyJs(
            wv = wv,
            activeSettings = readerSettings,
            forceRefresh = true,
            onSettled = { isWebViewSettled = true }
        )
    }

    LaunchedEffect(
        readerSettings.epubFontSize,
        readerSettings.epubFontWeight,
        readerSettings.epubLineHeight,
        readerSettings.epubParagraphSpacing,
        readerSettings.epubMarginDp,
        readerSettings.epubTextAlign,
        readerSettings.epubTextIndentEm,
        readerSettings.epubMaxWidthDp,
        readerSettings.epubFontFamily,
        readerSettings.epubTheme,
        readerSettings.epubCustomBgHex,
        readerSettings.epubCustomTextHex,
        readerSettings.epubCustomFontPath,
        webViewRef
    ) {
        applyTypographyJs(webViewRef, readerSettings)
    }

    val (bgHex, _) = resolveThemeColors(readerSettings)
    val themeBgColor = parseHexColor(bgHex, Color(0xFFF4ECD8))

    LaunchedEffect(bgHex, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        runCatching { wv.setBackgroundColor(AndroidColor.parseColor(bgHex)) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(themeBgColor)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLoading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(color = kuro.accent)
                    }
                }
                loadError != null || session == null -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(loadError ?: "No se pudo cargar el libro EPUB", style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = onRelinkFile, colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)) {
                                Icon(Icons.Default.FolderOpen, null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Localizar archivo")
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = { onClose(currentChapterIndex + 1) }) {
                                Text("Volver", color = kuro.textPrimary)
                            }
                        }
                    }
                }
                else -> {
                    val activeBook = session!!
                    val chapter = activeBook.chapters[currentChapterIndex]
                    val tempFile = sessionTempChapterFiles[currentChapterIndex]
                    val isViewingOrig = currentChapterIndex in viewingOriginalChapters && currentChapterIndex in replacedChapterIndices
                    val origPreviewFile = if (isViewingOrig) origPreviewChapterFiles[currentChapterIndex] else null
                    val effectiveChapterPath = when {
                        tempFile != null && tempFile.exists() -> tempFile.absolutePath
                        origPreviewFile != null && origPreviewFile.exists() -> origPreviewFile.absolutePath
                        else -> chapter.filePath
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    runCatching { setBackgroundColor(AndroidColor.parseColor(bgHex)) }
                                    overScrollMode = View.OVER_SCROLL_NEVER
                                    settings.javaScriptEnabled = true
                                    settings.allowFileAccess = true
                                    settings.allowContentAccess = true
                                    settings.builtInZoomControls = false
                                    isHorizontalScrollBarEnabled = false
                                    isVerticalScrollBarEnabled = !latestSettings.epubPaginatedMode
                                    val bridge = object {
                                        @JavascriptInterface
                                        fun onPageInfoChanged(info: String) {
                                            if (info.contains("/")) {
                                                post {
                                                    if (paginatedPageInfo != info) {
                                                        paginatedPageInfo = info
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    addJavascriptInterface(bridge, "KuroEpubBridge")

                                    val gestureDetector = GestureDetector(
                                        ctx,
                                        object : GestureDetector.SimpleOnGestureListener() {
                                            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                                                val w = width.toFloat().coerceAtLeast(1f)
                                                val h = height.toFloat().coerceAtLeast(1f)
                                                val nx = e.x / w
                                                val ny = e.y / h
                                                val density = ctx.resources.displayMetrics.density.coerceAtLeast(1f)
                                                val cssX = e.x / density
                                                val cssY = e.y / density
                                                val checkJs = """
                                                    (function() {
                                                        var sel = window.getSelection ? window.getSelection().toString().trim() : '';
                                                        if (sel.length > 0) return 'HAS_SELECTION';
                                                        var el = document.elementFromPoint($cssX, $cssY);
                                                        if (el && el.closest && el.closest('a[href], button, input, select, textarea, summary, details, [role="button"]')) {
                                                            return 'INTERACTIVE';
                                                        }
                                                        return 'EMPTY';
                                                    })();
                                                """.trimIndent()
                                                evaluateJavascript(checkJs) { raw ->
                                                    if (raw?.trim('"') == "EMPTY") {
                                                        if (latestSettings.epubPaginatedMode) {
                                                            when {
                                                                nx < 0.24f -> latestStepPaginatedPage(-1)
                                                                nx > 0.76f -> latestStepPaginatedPage(1)
                                                                ny in 0.16f..0.84f -> latestToggleFullscreen()
                                                            }
                                                        } else if (nx in 0.20f..0.80f && ny in 0.16f..0.84f) {
                                                            latestToggleFullscreen()
                                                        }
                                                    }
                                                }
                                                return false
                                            }

                                            override fun onFling(
                                                e1: MotionEvent?,
                                                e2: MotionEvent,
                                                velocityX: Float,
                                                velocityY: Float
                                            ): Boolean {
                                                if (!latestSettings.epubPaginatedMode || e1 == null) return false
                                                val dx = e2.x - e1.x
                                                val dy = e2.y - e1.y
                                                if (kotlin.math.abs(dx) > 48f &&
                                                    kotlin.math.abs(velocityX) > kotlin.math.abs(velocityY) * 1.15f
                                                ) {
                                                    val step = if (dx < 0f) 1 else -1
                                                    evaluateJavascript("(window.getSelection ? window.getSelection().toString().trim().length : 0)") { raw ->
                                                        val selLen = raw?.toIntOrNull() ?: 0
                                                        if (selLen == 0) {
                                                            latestStepPaginatedPage(step)
                                                        }
                                                    }
                                                }
                                                return false
                                            }
                                        }
                                    )
                                    setOnTouchListener { _, ev ->
                                        gestureDetector.onTouchEvent(ev)
                                        false
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                            val reqUri = request?.url ?: return null
                                            val host = reqUri.host?.lowercase()
                                            val scheme = reqUri.scheme?.lowercase()
                                            if (host == "kuro-fonts.local") {
                                                val fileName = reqUri.lastPathSegment ?: return null
                                                val fontFile = File(File(ctx.filesDir, "kuro_fonts"), fileName)
                                                if (fontFile.exists() && fontFile.isFile) {
                                                    val mime = if (fileName.lowercase().endsWith(".otf")) "font/otf" else "font/ttf"
                                                    val headers = mapOf("Access-Control-Allow-Origin" to "*")
                                                    return WebResourceResponse(mime, null, 200, "OK", headers, fontFile.inputStream())
                                                }
                                            }
                                            if (scheme == "http" || scheme == "https") {
                                                return WebResourceResponse(
                                                    "text/plain",
                                                    "utf-8",
                                                    204,
                                                    "Offline Isolated",
                                                    emptyMap(),
                                                    java.io.ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                            val scheme = request?.url?.scheme?.lowercase()
                                            return scheme == "http" || scheme == "https"
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            val jumpLast = pendingJumpToLastPage
                                            pendingJumpToLastPage = false
                                            applyTypographyJs(
                                                wv = view,
                                                activeSettings = latestSettings,
                                                forceRefresh = true,
                                                jumpToLastPage = jumpLast,
                                                onSettled = { isWebViewSettled = true }
                                            )
                                            val q = pendingHighlightQuery
                                            if (!q.isNullOrBlank()) {
                                                val escaped = JSONObject.quote(q)
                                                view?.evaluateJavascript(
                                                    "(function(){ if (window.find) { window.find($escaped, false, false, true); } if (window.__kuroSyncBridge) { return window.__kuroSyncBridge(); } return ''; })();",
                                                    null
                                                )
                                                pendingHighlightQuery = null
                                            }
                                        }
                                    }
                                    webViewRef = this
                                }
                            },
                            update = { wv ->
                                val desiredTag = "$effectiveChapterPath#$chapterReloadNonce"
                                val loadedTag = wv.tag as? String
                                if (loadedTag != desiredTag) {
                                    isWebViewSettled = false
                                    wv.tag = desiredTag
                                    wv.loadUrl(Uri.fromFile(File(effectiveChapterPath)).toString())
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Settled transition curtain eliminates unstyled/column-reflow flash during loads or mode toggle
                        if (!isWebViewSettled) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(themeBgColor)
                            )
                        }
                    }

                    // Indicator bar for temporary read-once session translation OR recoverable replaced chapter
                    val isTempTranslated = sessionTempChapterFiles.containsKey(currentChapterIndex)
                    val isReplacedChap = currentChapterIndex in replacedChapterIndices
                    if (isTempTranslated || isReplacedChap) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = if (isFullscreen) 12.dp else 112.dp, start = 14.dp, end = 14.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.82f))
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("book_translation_status_pill")
                        ) {
                            Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                            Text(
                                text = when {
                                    isTempTranslated -> "Traducción temporal (solo esta sesión)"
                                    isViewingOrig -> "Viendo texto original (respaldo guardado)"
                                    else -> "Capítulo traducido"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.weight(1f, fill = false),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isTempTranslated) {
                                Text(
                                    text = "Quitar",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent,
                                    modifier = Modifier
                                        .clickable {
                                            sessionTempChapterFiles[currentChapterIndex]?.let { runCatching { it.delete() } }
                                            sessionTempChapterFiles = sessionTempChapterFiles - currentChapterIndex
                                            chapterReloadNonce++
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            } else if (isReplacedChap) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.SwapHoriz,
                                        "Alternar original/traducido",
                                        tint = kuro.accent,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable {
                                                val idx = currentChapterIndex
                                                if (idx in viewingOriginalChapters) {
                                                    viewingOriginalChapters = viewingOriginalChapters - idx
                                                    chapterReloadNonce++
                                                } else {
                                                    scope.launch {
                                                        val origHtml = withContext(Dispatchers.IO) {
                                                            backupManager.readOriginalBackup(manga.id, idx)
                                                        }
                                                        if (!origHtml.isNullOrBlank()) {
                                                            val chFile = File(chapter.filePath)
                                                            val previewFile = File(chFile.parentFile ?: context.cacheDir, ".kuro_orig_preview_${idx}_${chFile.name}")
                                                            withContext(Dispatchers.IO) { previewFile.writeText(origHtml) }
                                                            origPreviewChapterFiles = origPreviewChapterFiles + (idx to previewFile)
                                                            viewingOriginalChapters = viewingOriginalChapters + idx
                                                            chapterReloadNonce++
                                                        }
                                                    }
                                                }
                                            }
                                    )
                                    Icon(
                                        Icons.Default.Restore,
                                        "Restaurar original",
                                        tint = kuro.danger,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable {
                                                val idx = currentChapterIndex
                                                scope.launch {
                                                    val restored = withContext(Dispatchers.IO) {
                                                        val meta = backupManager.readReplacementMeta(manga.id, idx)
                                                        val origHtml = backupManager.restoreOriginalAndClearReplacement(manga.id, idx)
                                                        if (origHtml != null) {
                                                            val chFile = File(chapter.filePath)
                                                            chFile.writeText(origHtml)
                                                            val epubFile = manga.internalFilePath?.takeIf { it.lowercase().endsWith(".epub") }?.let { File(it) }
                                                            if (epubFile != null && epubFile.exists()) {
                                                                val rel = meta?.relativeZipPath
                                                                    ?: BookOriginalBackupManager.computeRelativeZipPath(activeBook.extractDir, chFile)
                                                                if (!rel.isNullOrBlank()) {
                                                                    BookOriginalBackupManager.patchInternalEpubEntryAtomic(
                                                                        epubFile,
                                                                        rel,
                                                                        origHtml.toByteArray(Charsets.UTF_8)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        origHtml != null
                                                    }
                                                    if (restored) {
                                                        origPreviewChapterFiles[idx]?.let { runCatching { it.delete() } }
                                                        origPreviewChapterFiles = origPreviewChapterFiles - idx
                                                        viewingOriginalChapters = viewingOriginalChapters - idx
                                                        replacedChapterIndices = backupManager.getReplacedChapterIndices(manga.id)
                                                        chapterReloadNonce++
                                                        Toast.makeText(context, "Capítulo original restaurado", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                    )
                                }
                            }
                        }
                    }

                    if (readerSettings.epubAutoScrollEnabled && !readerSettings.epubPaginatedMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(
                                    end = 14.dp,
                                    bottom = if (isFullscreen) 14.dp else 82.dp
                                )
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.86f))
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                .clickable { autoScrollRunning = !autoScrollRunning }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("epub_autoscroll_pill")
                        ) {
                            Icon(
                                if (autoScrollRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                "Auto-scroll",
                                tint = kuro.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (autoScrollRunning) "Auto ${String.format(Locale.US, "%.1fx", readerSettings.epubAutoScrollSpeed)}" else "Pausado",
                                fontFamily = KuroMonoFont,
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

        AnimatedVisibility(
            visible = !isFullscreen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(color = kuro.bgSurface.copy(alpha = 0.94f), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                                onClick = { onClose(currentChapterIndex + 1) },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("epub_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar EPUB", tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                                Text(
                                    text = manga.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val chTitle = session?.chapters?.getOrNull(currentChapterIndex)?.title ?: "Cargando..."
                                Text(
                                    text = "${currentChapterIndex + 1}/${session?.chapters?.size ?: manga.pageCount} · $chTitle",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { showTypographySheet = true },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("epub_typography_button")
                            ) {
                                Icon(Icons.Default.TextFields, "Tipografía y perfil", tint = Color.White)
                            }
                            if (onMinimize != null) {
                                IconButton(
                                    onClick = { onMinimize(currentChapterIndex + 1) },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("epub_minimize_button")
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
                            if (onOpenAudiobook != null) {
                                EpubHudActionPill(
                                    icon = Icons.Default.Headphones,
                                    label = "Audiolibro",
                                    accentTint = kuro.accent,
                                    onClick = { onOpenAudiobook(currentChapterIndex + 1) },
                                    modifier = Modifier.testTag("epub_audiobook_button")
                                )
                            }
                            EpubHudActionPill(
                                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                                label = "Capítulos",
                                onClick = { showTocSheet = true },
                                modifier = Modifier.testTag("epub_toc_button")
                            )
                            EpubHudActionPill(
                                icon = Icons.Default.Bookmark,
                                label = if (bookmarks.isNotEmpty() || notes.isNotEmpty()) {
                                    "Marcadores (${bookmarks.size + notes.size})"
                                } else {
                                    "Marcadores y notas"
                                },
                                onClick = {
                                    captureSelectionThen { sel ->
                                        selectedTextBuffer = sel
                                        showBookmarksNotesSheet = true
                                    }
                                },
                                modifier = Modifier.testTag("epub_bookmarks_notes_button")
                            )
                            val txPillLabel = when {
                                isTranslatingBookChapter -> "Trad. ${((liveBookTx?.progress?.progressFraction ?: 0f) * 100f).toInt()}%"
                                isBookTxPaused -> "Trad. pausada"
                                resumableBookTx != null -> "Reanudar trad."
                                else -> "Traducir cap."
                            }
                            val txPillTint = when {
                                isTranslatingBookChapter ||
                                    currentChapterIndex in replacedChapterIndices ||
                                    sessionTempChapterFiles.containsKey(currentChapterIndex) -> kuro.accent
                                isBookTxPaused || resumableBookTx != null -> kuro.warning
                                else -> Color.White
                            }
                            EpubHudActionPill(
                                icon = Icons.Default.Translate,
                                label = txPillLabel,
                                accentTint = txPillTint,
                                onClick = {
                                    localBookTranslationError = null
                                    showBookTranslatorDialog = true
                                },
                                modifier = Modifier.testTag("epub_translate_chapter_button")
                            )
                            EpubHudActionPill(
                                icon = Icons.Default.Search,
                                label = "Buscar / Diccionario",
                                onClick = {
                                    captureSelectionThen { sel ->
                                        selectedTextBuffer = sel
                                        showSearchDictSheet = true
                                    }
                                },
                                modifier = Modifier.testTag("epub_search_button")
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = Color.White.copy(alpha = 0.14f))
                }
            }
        }

        AnimatedVisibility(
            visible = !isFullscreen && session != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val total = session?.chapters?.size ?: 1
            Surface(color = kuro.bgSurface.copy(alpha = 0.94f), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = 0.75.dp, color = Color.White.copy(alpha = 0.14f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (readerSettings.epubPaginatedMode) {
                            OutlinedButton(
                                onClick = { stepPaginatedPage(-1) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("epub_prev_page")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, tint = Color.White)
                                Text("Pág -", color = Color.White, maxLines = 1, softWrap = false)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hoja $paginatedPageInfo",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.accent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = "Cap. ${currentChapterIndex + 1}/$total",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.LightGray,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Button(
                                onClick = { stepPaginatedPage(1) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("epub_next_page")
                            ) {
                                Text("Pág +", maxLines = 1, softWrap = false)
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, null)
                            }
                        } else {
                            OutlinedButton(
                                enabled = currentChapterIndex > 0,
                                onClick = { currentChapterIndex-- },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("epub_prev_chapter")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, tint = Color.White)
                                Text("Anterior", color = Color.White, maxLines = 1, softWrap = false)
                            }
                            Text(
                                text = "Cap. ${currentChapterIndex + 1} / $total",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.LightGray,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Button(
                                enabled = currentChapterIndex < total - 1,
                                onClick = { currentChapterIndex++ },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("epub_next_chapter")
                            ) {
                                Text("Siguiente", maxLines = 1, softWrap = false)
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, null)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTocSheet && session != null) {
        val chapters = session!!.chapters
        ModalBottomSheet(
            onDismissRequest = { showTocSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = kuro.bgCard
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Índice de capítulos (${chapters.size})", style = MaterialTheme.typography.titleMedium, color = kuro.textPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(chapters, key = { idx, _ -> idx }) { idx, ch ->
                        val active = idx == currentChapterIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                .border(if (active) 1.25.dp else 0.75.dp, if (active) kuro.accent else kuro.borderSubtle, RoundedCornerShape(10.dp))
                                .clickable {
                                    pendingJumpToLastPage = false
                                    currentChapterIndex = idx
                                    showTocSheet = false
                                }
                                .padding(12.dp)
                        ) {
                            Text("${idx + 1}. ", fontFamily = KuroMonoFont, color = if (active) kuro.accent else kuro.textMuted)
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) kuro.accent else kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (showTypographySheet) {
        EpubTypographyAdvancedSheet(
            readerSettings = readerSettings,
            bookProfiles = bookProfiles,
            readingStats = readingStats,
            liveSessionSeconds = liveSessionSeconds,
            onUpdateSettings = onUpdateReaderSettings,
            onLivePreviewStyle = { preview -> applyTypographyJs(webViewRef, preview) },
            onApplyProfile = onApplyBookProfile,
            onSaveCustomProfile = onSaveCustomBookProfile,
            onDeleteCustomProfile = onDeleteCustomBookProfile,
            onImportCustomFont = { customFontPicker.launch(arrayOf("*/*")) },
            onDismiss = { showTypographySheet = false }
        )
    }

    if (showBookmarksNotesSheet) {
        val chapTitle = session?.chapters?.getOrNull(currentChapterIndex)?.title ?: "Capítulo ${currentChapterIndex + 1}"
        EpubBookmarksAndNotesSheet(
            currentChapterIndex = currentChapterIndex,
            currentChapterTitle = chapTitle,
            selectedTextExcerpt = selectedTextBuffer,
            bookmarks = bookmarks,
            notes = notes,
            onAddBookmark = { label -> onAddBookmark(currentChapterIndex, chapTitle, label) },
            onDeleteBookmark = onDeleteBookmark,
            onJumpToChapter = { idx ->
                pendingJumpToLastPage = false
                currentChapterIndex = idx.coerceIn(0, (session?.chapters?.size ?: 1) - 1)
            },
            onAddNote = { excerpt, note -> onAddNote(currentChapterIndex, chapTitle, excerpt, note) },
            onDeleteNote = onDeleteNote,
            onDismiss = { showBookmarksNotesSheet = false }
        )
    }

    if (showSearchDictSheet) {
        EpubSearchAndDictionarySheet(
            selectedText = selectedTextBuffer,
            searchQuery = searchQuery,
            onQueryChange = { searchQuery = it },
            searchResults = searchResults,
            isSearching = isSearchingBook,
            onRunSearch = { runBookSearch() },
            onJumpToMatch = { idx, q ->
                val targetIdx = idx.coerceIn(0, (session?.chapters?.size ?: 1) - 1)
                val sameChapter = targetIdx == currentChapterIndex
                pendingJumpToLastPage = false
                pendingHighlightQuery = q
                currentChapterIndex = targetIdx
                if (sameChapter && q.isNotBlank()) {
                    val escaped = JSONObject.quote(q)
                    webViewRef?.evaluateJavascript(
                        "(function(){ if (window.find) { window.find($escaped, false, false, true); } if (window.__kuroSyncBridge) { return window.__kuroSyncBridge(); } return ''; })();",
                        null
                    )
                    pendingHighlightQuery = null
                }
            },
            onCopySelection = { txt ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Kuro", txt))
                Toast.makeText(context, "Texto copiado", Toast.LENGTH_SHORT).show()
            },
            onLookupExternalDictionary = { openExternalDictionary(it) },
            onAddSelectionAsNote = { txt ->
                selectedTextBuffer = txt
                showSearchDictSheet = false
                showBookmarksNotesSheet = true
            },
            onDismiss = { showSearchDictSheet = false }
        )
    }

    if (showBookTranslatorDialog && session != null) {
        val activeBook = session!!
        val activeCh = activeBook.chapters[currentChapterIndex]

        fun buildChapterSources(
            indices: List<Int>,
            autoReplace: Boolean,
            targetLangForSave: String
        ): List<BookChapterSource> {
            return indices.mapNotNull { idx ->
                val ch = activeBook.chapters.getOrNull(idx) ?: return@mapNotNull null
                BookChapterSource(
                    chapterIndex = idx,
                    title = ch.title,
                    readOriginalHtml = {
                        backupManager.readOriginalBackup(manga.id, idx)
                            ?: File(ch.filePath).readText()
                    },
                    persistTranslatedHtml = if (autoReplace) {
                        BookTranslationCoordinator.createAndroidChapterPersister(
                            backupManager = backupManager,
                            bookId = manga.id,
                            chapterIndex = idx,
                            chapterTitle = ch.title,
                            chapterFilePath = ch.filePath,
                            extractDir = activeBook.extractDir,
                            internalEpubPath = manga.internalFilePath,
                            targetLang = targetLangForSave
                        )
                    } else null
                )
            }
        }

        fun startChapterRangeTranslation(
            startIdx: Int,
            endIdx: Int,
            retryPartial: BookChapterTranslationRun.PartialFailure? = null
        ) {
            val safeStart = startIdx.coerceIn(0, activeBook.chapters.lastIndex)
            val safeEnd = endIdx.coerceIn(safeStart, activeBook.chapters.lastIndex)
            val indices = (safeStart..safeEnd).toList()
            val isMulti = indices.size > 1
            val sources = buildChapterSources(indices, autoReplace = isMulti, targetLangForSave = bookTranslationTargetLang)
            if (sources.isEmpty()) return
            localBookTranslationError = null
            translationCoordinator.startOrResume(
                BookTranslationStartRequest(
                    bookId = manga.id,
                    bookTitle = manga.title,
                    chapters = sources,
                    sourceLang = bookSourceLang,
                    targetLang = bookTranslationTargetLang,
                    profile = activeBookProvider,
                    apiKey = activeBookApiKey,
                    modelOverride = bookTranslationModelOverride,
                    isLowRamDevice = isLowRamDevice,
                    autoReplaceOriginal = isMulti,
                    existingSingleChapterPartial = if (!isMulti) retryPartial?.partialState else null
                )
            )
        }

        val effectiveError = localBookTranslationError ?: if (
            liveBookTx?.status == BookTranslationJobStatus.FAILED ||
            liveBookTx?.status == BookTranslationJobStatus.PARTIAL
        ) {
            liveBookTx.errorMessage
        } else {
            null
        }
        val completedSummary = if (liveBookTx?.status == BookTranslationJobStatus.COMPLETED) {
            liveBookTx.summaryMessage
        } else {
            null
        }

        BookChapterTranslationDialog(
            chapterTitle = activeCh.title,
            chapterNumber = currentChapterIndex + 1,
            totalChapters = activeBook.chapters.size,
            sourceLang = bookSourceLang,
            targetLang = bookTranslationTargetLang,
            providers = translationProviders,
            selectedProviderId = activeBookProvider.id,
            modelOverride = bookTranslationModelOverride,
            advancedUi = translatorUiAdvancedMode,
            credentialStore = resolvedCredStore,
            availability = bookAvailability,
            isTranslating = isTranslatingBookChapter,
            progressInfo = liveBookTx?.progress,
            errorMessage = effectiveError,
            partialFailure = liveBookTx?.partialFailure,
            hasSavedReplacement = currentChapterIndex in replacedChapterIndices,
            isViewingOriginalOfReplaced = currentChapterIndex in viewingOriginalChapters,
            hasTemporarySessionTranslation = sessionTempChapterFiles.containsKey(currentChapterIndex),
            onSourceLangChange = { bookSourceLang = it },
            onTargetLangChange = { newTarget ->
                onUpdateBookTranslatorPrefs(
                    newTarget,
                    bookTranslationProviderId,
                    bookTranslationModelOverride,
                    translatorUiAdvancedMode
                )
            },
            onSelectProvider = { newProviderId ->
                onUpdateBookTranslatorPrefs(
                    bookTranslationTargetLang,
                    newProviderId,
                    bookTranslationModelOverride,
                    translatorUiAdvancedMode
                )
            },
            onModelOverrideChange = { newOverride ->
                onUpdateBookTranslatorPrefs(
                    bookTranslationTargetLang,
                    bookTranslationProviderId,
                    newOverride,
                    translatorUiAdvancedMode
                )
            },
            onToggleAdvancedUi = { adv ->
                onUpdateBookTranslatorPrefs(
                    bookTranslationTargetLang,
                    bookTranslationProviderId,
                    bookTranslationModelOverride,
                    adv
                )
            },
            onSaveProvider = { profile, keyOrNull ->
                onSaveTranslationProvider(profile, keyOrNull)
                credentialRevision++
            },
            onDeleteProvider = { id ->
                onDeleteTranslationProvider(id)
                credentialRevision++
            },
            onStartTranslation = { startChapterRangeTranslation(currentChapterIndex, currentChapterIndex) },
            onRetryFailedChunks = {
                startChapterRangeTranslation(
                    currentChapterIndex,
                    currentChapterIndex,
                    retryPartial = liveBookTx?.partialFailure
                )
            },
            onAcceptPartialTranslation = {
                val partial = liveBookTx?.partialFailure ?: return@BookChapterTranslationDialog
                val targetIdx = currentChapterIndex
                val chSnapshot = activeCh
                scope.launch {
                    val origHtml = withContext(Dispatchers.IO) {
                        backupManager.readOriginalBackup(manga.id, targetIdx)
                            ?: File(chSnapshot.filePath).readText()
                    }
                    BookChapterTranslator.finalizePartialTranslation(partial.partialState).onSuccess { outcome ->
                        translationCoordinator.discardResumableJob(manga.id)
                        localBookTranslationError = null
                        showBookTranslatorDialog = false
                        pendingTranslationOutcome = PendingBookTranslationOutcome(
                            chapterIndex = targetIdx,
                            chapterTitle = chSnapshot.title,
                            originalHtml = origHtml,
                            outcome = outcome,
                            targetLang = bookTranslationTargetLang
                        )
                    }.onFailure { err ->
                        localBookTranslationError = err.message ?: "No se pudo ensamblar la traducción parcial."
                    }
                }
            },
            onCancelTranslation = {
                translationCoordinator.cancel(manga.id)
            },
            onToggleViewOriginalReplaced = {
                val idx = currentChapterIndex
                val chFile = File(activeCh.filePath)
                if (idx in viewingOriginalChapters) {
                    viewingOriginalChapters = viewingOriginalChapters - idx
                    chapterReloadNonce++
                    showBookTranslatorDialog = false
                } else {
                    scope.launch {
                        val origHtml = withContext(Dispatchers.IO) {
                            backupManager.readOriginalBackup(manga.id, idx)
                        }
                        if (!origHtml.isNullOrBlank()) {
                            val previewFile = File(chFile.parentFile ?: context.cacheDir, ".kuro_orig_preview_${idx}_${chFile.name}")
                            withContext(Dispatchers.IO) { previewFile.writeText(origHtml) }
                            origPreviewChapterFiles = origPreviewChapterFiles + (idx to previewFile)
                            viewingOriginalChapters = viewingOriginalChapters + idx
                            chapterReloadNonce++
                            showBookTranslatorDialog = false
                        }
                    }
                }
            },
            onRestoreOriginalChapter = {
                val idx = currentChapterIndex
                val chFile = File(activeCh.filePath)
                scope.launch {
                    val restored = withContext(Dispatchers.IO) {
                        val meta = backupManager.readReplacementMeta(manga.id, idx)
                        val origHtml = backupManager.restoreOriginalAndClearReplacement(manga.id, idx)
                        if (origHtml != null) {
                            chFile.writeText(origHtml)
                            val epubFile = manga.internalFilePath?.takeIf { it.lowercase().endsWith(".epub") }?.let { File(it) }
                            if (epubFile != null && epubFile.exists()) {
                                val rel = meta?.relativeZipPath
                                    ?: BookOriginalBackupManager.computeRelativeZipPath(activeBook.extractDir, chFile)
                                if (!rel.isNullOrBlank()) {
                                    BookOriginalBackupManager.patchInternalEpubEntryAtomic(
                                        epubFile,
                                        rel,
                                        origHtml.toByteArray(Charsets.UTF_8)
                                    )
                                }
                            }
                        }
                        origHtml != null
                    }
                    if (restored) {
                        origPreviewChapterFiles[idx]?.let { runCatching { it.delete() } }
                        origPreviewChapterFiles = origPreviewChapterFiles - idx
                        viewingOriginalChapters = viewingOriginalChapters - idx
                        replacedChapterIndices = backupManager.getReplacedChapterIndices(manga.id)
                        chapterReloadNonce++
                        showBookTranslatorDialog = false
                        Toast.makeText(context, "Capítulo original restaurado", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDiscardTemporaryTranslation = {
                sessionTempChapterFiles[currentChapterIndex]?.let { runCatching { it.delete() } }
                sessionTempChapterFiles = sessionTempChapterFiles - currentChapterIndex
                chapterReloadNonce++
                showBookTranslatorDialog = false
            },
            onDismiss = { showBookTranslatorDialog = false },
            isPaused = isBookTxPaused,
            resumableJob = resumableBookTx,
            completedSummary = completedSummary,
            mlKitModelStatuses = mlKitModelStatuses,
            isRefreshingMlKit = isRefreshingMlKit,
            onRefreshMlKitModels = { scope.launch { MlKitLocalTranslationManager.refreshDownloadedModels() } },
            onDownloadMlKitModel = { code ->
                scope.launch {
                    MlKitLocalTranslationManager.downloadLanguageModel(code).onFailure { err ->
                        Toast.makeText(context, err.message ?: "Error al descargar modelo", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDeleteMlKitModel = { code ->
                scope.launch {
                    MlKitLocalTranslationManager.deleteLanguageModel(code).onFailure { err ->
                        Toast.makeText(context, err.message ?: "Error al eliminar modelo", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            localProseStates = localProseStates,
            activeLocalProseModelId = activeLocalProseModelId,
            localProseAutoFallback = localProseAutoFallback,
            localProsePreferGpu = localProsePreferGpu,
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
            onStartRangeTranslation = { sIdx, eIdx -> startChapterRangeTranslation(sIdx, eIdx) },
            onPauseTranslation = { translationCoordinator.pause(manga.id) },
            onResumeTranslation = { translationCoordinator.resumeIfPaused(manga.id) },
            onResumeSavedJob = { saved ->
                val savedProvider = SecureTranslationCredentialStore.resolveProvider(translationProviders, saved.providerId)
                val savedKey = resolvedCredStore.getApiKey(savedProvider.id)
                val sources = buildChapterSources(saved.chapterIndices, saved.autoReplaceOriginal, saved.targetLang)
                if (sources.isNotEmpty()) {
                    localBookTranslationError = null
                    val modelOv = if (saved.modelId.isNotBlank() && saved.modelId != savedProvider.modelId && saved.modelId != savedProvider.name) {
                        saved.modelId
                    } else ""
                    translationCoordinator.startOrResume(
                        BookTranslationStartRequest(
                            bookId = manga.id,
                            bookTitle = manga.title,
                            chapters = sources,
                            sourceLang = saved.sourceLang,
                            targetLang = saved.targetLang,
                            profile = savedProvider,
                            apiKey = savedKey,
                            modelOverride = modelOv,
                            isLowRamDevice = isLowRamDevice,
                            autoReplaceOriginal = saved.autoReplaceOriginal,
                            existingJobState = saved
                        )
                    )
                }
            },
            onDiscardSavedJob = { translationCoordinator.discardResumableJob(manga.id) },
            onDismissCompletedSummary = { translationCoordinator.dismissFinishedState(manga.id) }
        )
    }

    pendingTranslationOutcome?.let { pending ->
        val activeBook = session
        val targetChapter = activeBook?.chapters?.getOrNull(pending.chapterIndex)
        BookPostTranslationDecisionDialog(
            chapterTitle = pending.chapterTitle,
            translatedSegments = pending.outcome.translatedSegmentsCount,
            totalSegments = pending.outcome.totalSegmentsCount,
            onChooseReplaceOriginal = {
                if (activeBook == null || targetChapter == null) {
                    pendingTranslationOutcome = null
                    return@BookPostTranslationDecisionDialog
                }
                val check = BookChapterTranslator.validateTranslatedXhtml(pending.outcome.translatedHtml)
                if (!check.isValid) {
                    Toast.makeText(context, check.reason ?: "XHTML inválido.", Toast.LENGTH_SHORT).show()
                    return@BookPostTranslationDecisionDialog
                }
                val chFile = File(targetChapter.filePath)
                scope.launch {
                    withContext(Dispatchers.IO) {
                        backupManager.saveOriginalBackupIfAbsent(manga.id, pending.chapterIndex, pending.originalHtml)
                        val relZip = BookOriginalBackupManager.computeRelativeZipPath(activeBook.extractDir, chFile)
                        backupManager.saveChapterReplacement(
                            mangaId = manga.id,
                            chapterIndex = pending.chapterIndex,
                            translatedHtml = pending.outcome.translatedHtml,
                            targetLang = pending.targetLang,
                            modelId = pending.outcome.detectedOrUsedModel,
                            chapterTitle = pending.chapterTitle,
                            relativeZipPath = relZip
                        )
                        chFile.writeText(pending.outcome.translatedHtml)
                        val epubFile = manga.internalFilePath?.takeIf { it.lowercase().endsWith(".epub") }?.let { File(it) }
                        if (epubFile != null && epubFile.exists() && !relZip.isNullOrBlank()) {
                            BookOriginalBackupManager.patchInternalEpubEntryAtomic(
                                epubFile,
                                relZip,
                                pending.outcome.translatedHtml.toByteArray(Charsets.UTF_8)
                            )
                        }
                    }
                    sessionTempChapterFiles[pending.chapterIndex]?.let { runCatching { it.delete() } }
                    sessionTempChapterFiles = sessionTempChapterFiles - pending.chapterIndex
                    viewingOriginalChapters = viewingOriginalChapters - pending.chapterIndex
                    replacedChapterIndices = backupManager.getReplacedChapterIndices(manga.id)
                    currentChapterIndex = pending.chapterIndex
                    chapterReloadNonce++
                    pendingTranslationOutcome = null
                    Toast.makeText(context, "Capítulo reemplazado con respaldo recuperable", Toast.LENGTH_SHORT).show()
                }
            },
            onChooseReadOnceOnly = {
                if (targetChapter == null) {
                    pendingTranslationOutcome = null
                    return@BookPostTranslationDecisionDialog
                }
                val chFile = File(targetChapter.filePath)
                val tempFile = File(chFile.parentFile ?: context.cacheDir, ".kuro_temp_tx_${pending.chapterIndex}_${chFile.name}")
                scope.launch {
                    withContext(Dispatchers.IO) { tempFile.writeText(pending.outcome.translatedHtml) }
                    sessionTempChapterFiles = sessionTempChapterFiles + (pending.chapterIndex to tempFile)
                    currentChapterIndex = pending.chapterIndex
                    chapterReloadNonce++
                    pendingTranslationOutcome = null
                }
            },
            onDismiss = { pendingTranslationOutcome = null }
        )
    }
}

@Composable
private fun EpubHudActionPill(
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

