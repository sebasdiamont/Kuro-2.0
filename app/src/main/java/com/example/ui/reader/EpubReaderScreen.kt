package com.example.ui.reader

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.example.data.model.MangaItem
import com.example.data.model.ReaderSettings
import com.example.data.model.ReadingTimeStats
import com.example.data.model.SavedCustomFont
import com.example.data.parser.EpubBookSession
import com.example.data.parser.FileParserService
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
    onClose: (Int) -> Unit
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

    var autoScrollRunning by remember(manga.id) { mutableStateOf(false) }
    var paginatedPageInfo by remember { mutableStateOf("1 / 1") }
    var liveSessionSeconds by remember(manga.id) { mutableLongStateOf(0L) }
    var unsavedReadingSeconds by remember(manga.id) { mutableLongStateOf(0L) }

    var selectedTextBuffer by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<EpubSearchHit>>(emptyList()) }
    var isSearchingBook by remember { mutableStateOf(false) }
    var pendingHighlightQuery by remember { mutableStateOf<String?>(null) }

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
            isLoading = false
        }.onFailure { err ->
            loadError = err.message ?: "No se pudo abrir el libro EPUB."
            isLoading = false
        }
    }

    LaunchedEffect(currentChapterIndex) {
        delay(350)
        onSaveChapterProgress(currentChapterIndex + 1)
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

    fun applyTypographyJs(wv: WebView?, activeSettings: ReaderSettings = latestSettings) {
        wv ?: return
        val (bg, fg) = resolveThemeColors(activeSettings)
        val formattedLineHeight = String.format(Locale.US, "%.2f", activeSettings.epubLineHeight)
        val formattedParaSpacing = String.format(Locale.US, "%.2f", activeSettings.epubParagraphSpacing)
        val formattedIndent = String.format(Locale.US, "%.2f", activeSettings.epubTextIndentEm)
        val marginPx = activeSettings.epubMarginDp.coerceIn(4, 60)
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
                height: 100vh !important;
                overflow: hidden !important;
            }
            body {
                height: calc(100vh - 16px) !important;
                column-width: 100vw !important;
                column-gap: 0px !important;
                column-fill: auto !important;
                overflow-x: hidden !important;
                overflow-y: hidden !important;
                max-width: none !important;
                padding: 12px ${marginPx}px !important;
                box-sizing: border-box !important;
            }
            """.trimIndent()
        } else {
            """
            html {
                overflow-x: hidden !important;
                overflow-y: auto !important;
                height: auto !important;
            }
            body {
                padding: 16px ${marginPx}px 54px ${marginPx}px !important;
                margin: 0 auto !important;
                max-width: ${maxWidthPx}px !important;
                column-width: auto !important;
                height: auto !important;
            }
            """.trimIndent()
        }

        val css = """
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
            }
            $paginatedCss
            img { max-width: 100% !important; max-height: 85vh !important; height: auto !important; break-inside: avoid !important; }
            a { color: #8B5CF6 !important; }
        """.trimIndent().replace("\n", " ").replace("'", "\\'")

        val js = """
            (function() {
                var style = document.getElementById('kuro-epub-style');
                if (!style) {
                    style = document.createElement('style');
                    style.id = 'kuro-epub-style';
                    var target = document.head || document.documentElement || document.body;
                    if (target) target.appendChild(style);
                }
                style.textContent = '$css';
                window.__kuroPaginated = ${activeSettings.epubPaginatedMode};
                if (${activeSettings.epubPaginatedMode}) {
                    var w = Math.max(1, window.innerWidth);
                    var total = Math.max(1, Math.round(document.documentElement.scrollWidth / w));
                    var cur = Math.max(0, Math.min(total - 1, Math.round(window.scrollX / w)));
                    return (cur + 1) + ' / ' + total;
                }
                return '';
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { res ->
            val txt = res?.trim('"').orEmpty()
            if (txt.isNotBlank()) paginatedPageInfo = txt
        }
    }

    fun stepPaginatedPage(delta: Int) {
        val wv = webViewRef ?: return
        val totalChapters = session?.chapters?.size ?: 1
        val js = """
            (function() {
                var w = Math.max(1, window.innerWidth);
                var total = Math.max(1, Math.round(document.documentElement.scrollWidth / w));
                var cur = Math.max(0, Math.min(total - 1, Math.round(window.scrollX / w)));
                var next = cur + ($delta);
                if (next < 0) return 'PREV_CHAP';
                if (next >= total) return 'NEXT_CHAP';
                window.scrollTo({ left: next * w, top: 0, behavior: 'smooth' });
                return (next + 1) + ' / ' + total;
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val res = raw?.trim('"').orEmpty()
            when (res) {
                "PREV_CHAP" -> if (currentChapterIndex > 0) currentChapterIndex--
                "NEXT_CHAP" -> if (currentChapterIndex < totalChapters - 1) currentChapterIndex++
                else -> if (res.contains("/")) paginatedPageInfo = res
            }
        }
    }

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

    LaunchedEffect(
        readerSettings.epubFontSize,
        readerSettings.epubFontWeight,
        readerSettings.epubLineHeight,
        readerSettings.epubParagraphSpacing,
        readerSettings.epubMarginDp,
        readerSettings.epubTextAlign,
        readerSettings.epubTextIndentEm,
        readerSettings.epubMaxWidthDp,
        readerSettings.epubPaginatedMode,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(themeBgColor)
    ) {
        AnimatedVisibility(visible = !isFullscreen) {
            Surface(color = kuro.bgSurface, modifier = Modifier.fillMaxWidth()) {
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
                        EpubHudActionPill(
                            icon = Icons.Default.Fullscreen,
                            label = "Pantalla completa",
                            onClick = { isFullscreen = true },
                            modifier = Modifier.testTag("epub_fullscreen_button")
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                            Text(loadError ?: "No se pudo cargar el EPUB", style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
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
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.allowFileAccess = true
                                settings.allowContentAccess = true
                                settings.builtInZoomControls = false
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
                                        applyTypographyJs(view, latestSettings)
                                        val q = pendingHighlightQuery
                                        if (!q.isNullOrBlank()) {
                                            val escaped = JSONObject.quote(q)
                                            view?.evaluateJavascript("if (window.find) { window.find($escaped, false, false, true); }", null)
                                            pendingHighlightQuery = null
                                        }
                                    }
                                }
                                webViewRef = this
                            }
                        },
                        update = { wv ->
                            val loadedPath = wv.tag as? String
                            if (loadedPath != chapter.filePath) {
                                wv.tag = chapter.filePath
                                wv.loadUrl(Uri.fromFile(File(chapter.filePath)).toString())
                            } else {
                                applyTypographyJs(wv, latestSettings)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (readerSettings.epubAutoScrollEnabled && !readerSettings.epubPaginatedMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(14.dp)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black.copy(alpha = 0.84f))
                                .border(1.dp, kuro.accent.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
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

                    if (isFullscreen) {
                        IconButton(
                            onClick = { isFullscreen = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(10.dp)
                                .defaultMinSize(48.dp, 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                        ) {
                            Icon(Icons.Default.FullscreenExit, "Salir de pantalla completa", tint = Color.White)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = !isFullscreen && session != null) {
            val total = session?.chapters?.size ?: 1
            Surface(color = kuro.bgSurface, modifier = Modifier.fillMaxWidth()) {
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
                                .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable {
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
            onJumpToChapter = { idx -> currentChapterIndex = idx.coerceIn(0, (session?.chapters?.size ?: 1) - 1) },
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
                pendingHighlightQuery = q
                currentChapterIndex = idx.coerceIn(0, (session?.chapters?.size ?: 1) - 1)
                if (idx == currentChapterIndex && q.isNotBlank()) {
                    val escaped = JSONObject.quote(q)
                    webViewRef?.evaluateJavascript("if (window.find) { window.find($escaped, false, false, true); }", null)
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
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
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

