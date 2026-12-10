package com.example.ui.reader

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberUpdatedState
import com.example.data.model.MangaItem
import com.example.data.model.ReaderSettings
import com.example.data.model.SavedCustomFont
import com.example.data.parser.EpubBookSession
import com.example.data.parser.FileParserService
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubReaderScreen(
    manga: MangaItem,
    startChapter: Int,
    readerSettings: ReaderSettings,
    keepScreenAwake: Boolean,
    onSaveChapterProgress: (Int) -> Unit,
    onUpdateReaderSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onRelinkFile: () -> Unit,
    onMinimize: ((Int) -> Unit)? = null,
    onClose: (Int) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val kuro = LocalKuroColors.current

    var session by remember { mutableStateOf<EpubBookSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var currentChapterIndex by remember(manga.id) { mutableIntStateOf((startChapter - 1).coerceAtLeast(0)) }

    var isFullscreen by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showTypographySheet by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val latestSettings by rememberUpdatedState(readerSettings)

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

    DisposableEffect(keepScreenAwake, isFullscreen) {
        val activity = view.context as? Activity
        val window = activity?.window
        if (window != null) {
            if (keepScreenAwake) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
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
        onSaveChapterProgress(currentChapterIndex + 1)
    }

    fun applyTypographyJs(wv: WebView?, activeSettings: ReaderSettings = latestSettings) {
        wv ?: return
        val bg = when (activeSettings.epubTheme) {
            "light" -> "#FFFFFF"
            "dark" -> "#0B0B0E"
            else -> "#F4ECD8"
        }
        val fg = when (activeSettings.epubTheme) {
            "light" -> "#18181B"
            "dark" -> "#E4E4E7"
            else -> "#433422"
        }
        val formattedLineHeight = String.format(java.util.Locale.US, "%.2f", activeSettings.epubLineHeight)
        val customFace = activeSettings.epubCustomFontPath?.let { path ->
            val f = File(path)
            if (f.exists()) {
                val fmt = if (f.name.lowercase().endsWith(".otf")) "opentype" else "truetype"
                "@font-face { font-family: 'KuroCustomFont'; src: url('https://kuro-fonts.local/${f.name}') format('$fmt'); font-weight: normal; font-style: normal; }"
            } else ""
        }.orEmpty()
        val css = """
            $customFace
            html, body, p, div, span, li, blockquote, section, article, dd, dt, pre, td, h1, h2, h3, h4 {
                font-family: ${activeSettings.epubFontFamily} !important;
                line-height: $formattedLineHeight !important;
            }
            html, body {
                background: $bg !important;
                color: $fg !important;
                font-size: ${activeSettings.epubFontSize}% !important;
                padding: 16px 18px 48px 18px !important;
                margin: 0 !important;
                max-width: 100% !important;
                overflow-wrap: break-word !important;
            }
            img { max-width: 100% !important; height: auto !important; }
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
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    LaunchedEffect(
        readerSettings.epubFontSize,
        readerSettings.epubLineHeight,
        readerSettings.epubFontFamily,
        readerSettings.epubTheme,
        readerSettings.epubCustomFontPath,
        webViewRef
    ) {
        applyTypographyJs(webViewRef, readerSettings)
    }

    val themeBgColor = when (readerSettings.epubTheme) {
        "light" -> Color.White
        "dark" -> Color(0xFF0B0B0E)
        else -> Color(0xFFF4ECD8)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(themeBgColor)
    ) {
        AnimatedVisibility(visible = !isFullscreen) {
            Surface(color = Color(0xFF14151A), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(
                        onClick = { onClose(currentChapterIndex + 1) },
                        modifier = Modifier.testTag("epub_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar EPUB", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(manga.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val chTitle = session?.chapters?.getOrNull(currentChapterIndex)?.title ?: "Cargando..."
                        Text(
                            text = "${currentChapterIndex + 1}/${session?.chapters?.size ?: manga.pageCount} · $chTitle",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.LightGray,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { showTocSheet = true },
                        modifier = Modifier.testTag("epub_toc_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, "Capítulos", tint = Color.White)
                    }
                    IconButton(
                        onClick = { showTypographySheet = true },
                        modifier = Modifier.testTag("epub_typography_button")
                    ) {
                        Icon(Icons.Default.TextFields, "Tipografía y tema", tint = Color.White)
                    }
                    IconButton(
                        onClick = { isFullscreen = true },
                        modifier = Modifier.testTag("epub_fullscreen_button")
                    ) {
                        Icon(Icons.Default.Fullscreen, "Pantalla completa", tint = Color.White)
                    }
                    if (onMinimize != null) {
                        IconButton(
                            onClick = { onMinimize(currentChapterIndex + 1) },
                            modifier = Modifier.testTag("epub_minimize_button")
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, "Minimizar lector", tint = Color.White)
                        }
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
                                        // Strict offline isolation: never perform remote network requests while reading offline EPUBs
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
                                        // Prevent leaving offline EPUB book via embedded external hyperlinks
                                        return scheme == "http" || scheme == "https"
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        applyTypographyJs(view, latestSettings)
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

                    if (isFullscreen) {
                        IconButton(
                            onClick = { isFullscreen = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(10.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.55f))
                        ) {
                            Icon(Icons.Default.FullscreenExit, "Salir de pantalla completa", tint = Color.White)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = !isFullscreen && session != null) {
            val total = session?.chapters?.size ?: 1
            Surface(color = Color(0xFF14151A), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    OutlinedButton(
                        enabled = currentChapterIndex > 0,
                        onClick = { currentChapterIndex-- },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("epub_prev_chapter")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, tint = Color.White)
                        Text("Anterior", color = Color.White)
                    }
                    Text(
                        text = "Cap. ${currentChapterIndex + 1} / $total",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.LightGray
                    )
                    Button(
                        enabled = currentChapterIndex < total - 1,
                        onClick = { currentChapterIndex++ },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("epub_next_chapter")
                    ) {
                        Text("Siguiente")
                        Icon(Icons.AutoMirrored.Filled.NavigateNext, null)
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
        ModalBottomSheet(
            onDismissRequest = { showTypographySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = kuro.bgCard
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Tipografía y tema EPUB", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)

                Text("Tema de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("sepia" to "Sepia", "light" to "Claro", "dark" to "Oscuro").forEach { (key, label) ->
                        val sel = readerSettings.epubTheme == key
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable { onUpdateReaderSettings { it.copy(epubTheme = key) } }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Tamaño de letra (${readerSettings.epubFontSize}%)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            onUpdateReaderSettings { it.copy(epubFontSize = (it.epubFontSize - 10).coerceAtLeast(70)) }
                        }) { Text("A-", color = kuro.textPrimary) }
                        OutlinedButton(onClick = {
                            onUpdateReaderSettings { it.copy(epubFontSize = (it.epubFontSize + 10).coerceAtMost(220)) }
                        }) { Text("A+", color = kuro.textPrimary) }
                    }
                }

                Column {
                    var sliderLineHeight by remember(readerSettings.epubLineHeight) {
                        mutableFloatStateOf(readerSettings.epubLineHeight)
                    }
                    Text(
                        "Interlineado (${String.format(java.util.Locale.US, "%.1f", sliderLineHeight)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textSecondary
                    )
                    Slider(
                        value = sliderLineHeight,
                        onValueChange = { newVal ->
                            sliderLineHeight = newVal
                            applyTypographyJs(webViewRef, latestSettings.copy(epubLineHeight = newVal))
                        },
                        onValueChangeFinished = {
                            onUpdateReaderSettings { s -> s.copy(epubLineHeight = sliderLineHeight) }
                        },
                        valueRange = 1.0f..2.5f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent),
                        modifier = Modifier.testTag("epub_line_height_slider")
                    )
                }

                Text("Fuente", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(
                        "Georgia, serif" to "Serif",
                        "sans-serif" to "Sans",
                        "monospace" to "Mono",
                        "'Palatino Linotype', Palatino, serif" to "Clásica"
                    ).forEach { (fam, title) ->
                        val sel = readerSettings.epubFontFamily == fam
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable { onUpdateReaderSettings { it.copy(epubFontFamily = fam) } }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(title, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                        }
                    }
                    readerSettings.savedCustomFonts.filter { File(it.filePath).exists() }.forEach { customFont ->
                        val sel = readerSettings.epubFontFamily.contains("KuroCustomFont") &&
                            readerSettings.epubCustomFontPath == customFont.filePath
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable {
                                    onUpdateReaderSettings {
                                        it.copy(
                                            epubCustomFontPath = customFont.filePath,
                                            epubFontFamily = "'KuroCustomFont', serif"
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = customFont.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sel) kuro.accent else kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { customFontPicker.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Importar fuente personalizada (.ttf / .otf)", color = kuro.accent)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}
