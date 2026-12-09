package com.example.ui.reader

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.model.Bookmark
import com.example.data.model.MangaItem
import com.example.data.model.ReaderBackgroundColor
import com.example.data.model.ReaderSettings
import com.example.data.model.ReadingDirection
import com.example.data.model.ScaleMode
import com.example.data.model.SwipeSensitivity
import com.example.data.parser.FileParserService
import com.example.data.parser.ReaderDocumentSession
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    manga: MangaItem,
    startPage: Int,
    readerSettings: ReaderSettings,
    keepScreenAwake: Boolean,
    bookmarks: List<Bookmark>,
    onSavePageProgress: (Int) -> Unit,
    onUpdateReaderSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onAddBookmark: (Int, String?) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onRelinkFile: () -> Unit,
    onClose: (Int) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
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
    var showSettingsSheet by remember { mutableStateOf(false) }
    var isZoomed by remember { mutableStateOf(false) }

    BackHandler {
        onClose(currentPage)
    }

    // Immersive fullscreen + keep screen awake
    DisposableEffect(keepScreenAwake, showControls) {
        val activity = view.context as? Activity
        val window = activity?.window
        if (window != null) {
            if (keepScreenAwake) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (!showControls) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Auto-hide controls after inactivity
    LaunchedEffect(showControls, readerSettings.autoHideControls, showSettingsSheet, showBookmarksSheet, showThumbnailsSheet, showJumpDialog) {
        if (showControls && readerSettings.autoHideControls && !showSettingsSheet && !showBookmarksSheet && !showThumbnailsSheet && !showJumpDialog) {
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

    // Prefetch adjacent pages around currentPage
    LaunchedEffect(session, currentPage, readerSettings.preloadPages) {
        val activeSession = session ?: return@LaunchedEffect
        val total = activeSession.totalPageCount
        val radius = readerSettings.preloadPages.coerceIn(2, 8)
        for (offset in 0..radius) {
            val forward = currentPage + offset
            if (forward in 1..total) launch { activeSession.loadPage(forward) }
            val backward = currentPage - offset
            if (offset > 0 && backward in 1..total) launch { activeSession.loadPage(backward) }
        }
    }

    // Persist page progress with light debounce
    LaunchedEffect(currentPage) {
        delay(250)
        onSavePageProgress(currentPage)
    }

    val bgColor = parseHexColor(readerSettings.backgroundColor.hex, Color.Black)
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

                if (readerSettings.readingDirection == ReadingDirection.WEBTOON) {
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0))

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

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = null,
                                indication = null
                            ) { showControls = !showControls }
                    ) {
                        items(totalPages, key = { it }) { idx ->
                            val pageNum = idx + 1
                            ReaderPageSlot(
                                session = activeSession,
                                pageNumber = pageNum,
                                scaleMode = readerSettings.scaleMode,
                                colorFilter = imageColorFilter,
                                isWebtoon = true,
                                doubleTapZoom = false,
                                onToggleControls = { showControls = !showControls },
                                onTapLeft = { showControls = !showControls },
                                onTapRight = { showControls = !showControls },
                                onZoomChanged = {}
                            )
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
                                            isWebtoon = false,
                                            doubleTapZoom = readerSettings.doubleTapZoom,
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
                                            isWebtoon = false,
                                            doubleTapZoom = readerSettings.doubleTapZoom,
                                            onToggleControls = { showControls = !showControls },
                                            onTapLeft = { if (isRtl) goNext() else goPrev() },
                                            onTapRight = { if (isRtl) goPrev() else goNext() },
                                            onZoomChanged = { isZoomed = it }
                                        )
                                    }
                                }
                            }
                        } else {
                            ReaderPageSlot(
                                session = activeSession,
                                pageNumber = slot + 1,
                                scaleMode = readerSettings.scaleMode,
                                colorFilter = imageColorFilter,
                                isWebtoon = false,
                                doubleTapZoom = readerSettings.doubleTapZoom,
                                onToggleControls = { showControls = !showControls },
                                onTapLeft = { if (isRtl) goNext() else goPrev() },
                                onTapRight = { if (isRtl) goPrev() else goNext() },
                                onZoomChanged = { isZoomed = it }
                            )
                        }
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

                // Top HUD
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.82f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            IconButton(
                                onClick = { onClose(currentPage) },
                                modifier = Modifier.testTag("reader_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar lector", tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = manga.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${readerSettings.readingDirection.label} · Pág. $currentPage/$totalPages",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.LightGray,
                                    modifier = Modifier.clickable { showJumpDialog = true }
                                )
                            }
                            IconButton(
                                onClick = { onAddBookmark(currentPage, null) },
                                modifier = Modifier.testTag("reader_add_bookmark_button")
                            ) {
                                Icon(Icons.Default.BookmarkAdd, "Añadir marcador", tint = Color.White)
                            }
                            IconButton(
                                onClick = { showBookmarksSheet = true },
                                modifier = Modifier.testTag("reader_bookmarks_button")
                            ) {
                                Icon(Icons.Default.Bookmark, "Ver marcadores", tint = Color.White)
                            }
                            IconButton(
                                onClick = { showThumbnailsSheet = true },
                                modifier = Modifier.testTag("reader_thumbnails_button")
                            ) {
                                Icon(Icons.Default.GridView, "Miniaturas", tint = Color.White)
                            }
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("reader_settings_button")
                            ) {
                                Icon(Icons.Default.Settings, "Ajustes del lector", tint = Color.White)
                            }
                        }
                    }
                }

                // Bottom HUD
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.82f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    enabled = currentPage > 1,
                                    onClick = { currentPage = (currentPage - 1).coerceAtLeast(1) }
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
                                    onClick = { currentPage = (currentPage + 1).coerceAtMost(totalPages) }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.NavigateNext, "Siguiente", tint = Color.White)
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .clickable { showJumpDialog = true }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                        .testTag("reader_jump_pill")
                                ) {
                                    Text(
                                        text = "# $currentPage / $totalPages",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ReadingDirection.entries.forEach { dir ->
                                        val sel = readerSettings.readingDirection == dir
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) kuro.accent else Color.White.copy(alpha = 0.12f))
                                                .clickable {
                                                    onUpdateReaderSettings { it.copy(readingDirection = dir) }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(dir.label, style = MaterialTheme.typography.labelSmall, color = Color.White)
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
                        title = { Text("Ir a página (1 - $totalPages)", color = kuro.textPrimary) },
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
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                            ) { Text("Ir") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showJumpDialog = false }) { Text("Cancelar", color = kuro.textSecondary) }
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
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                                ) { Text("Guardar") }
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
                                            IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                                Icon(Icons.Default.Delete, "Eliminar marcador", tint = kuro.danger)
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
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
                                            .border(if (isCurrent) 2.dp else 1.dp, if (isCurrent) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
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

                // 4-tab Reader Settings Sheet
                if (showSettingsSheet) {
                    ReaderSettingsSheet(
                        settings = readerSettings,
                        onUpdate = onUpdateReaderSettings,
                        onDismiss = { showSettingsSheet = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderPageSlot(
    session: ReaderDocumentSession,
    pageNumber: Int,
    scaleMode: ScaleMode,
    colorFilter: ColorFilter?,
    isWebtoon: Boolean,
    doubleTapZoom: Boolean,
    onToggleControls: () -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    val bmp by produceState<Bitmap?>(initialValue = session.getCachedPage(pageNumber), key1 = session, key2 = pageNumber) {
        if (value == null) value = session.loadPage(pageNumber)
    }

    var scale by remember(pageNumber) { mutableFloatStateOf(1f) }
    var offset by remember(pageNumber) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(scale) {
        onZoomChanged(scale > 1.05f)
    }

    val contentScale = when (scaleMode) {
        ScaleMode.FIT_WIDTH -> ContentScale.FillWidth
        ScaleMode.FIT_HEIGHT -> ContentScale.FillHeight
        ScaleMode.FIT_SCREEN -> ContentScale.Fit
        ScaleMode.ORIGINAL -> ContentScale.Inside
        ScaleMode.LARGE_SCREEN -> ContentScale.Crop
    }

    if (bmp == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isWebtoon) Modifier.height(480.dp) else Modifier.fillMaxSize())
        ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), color = Color.Gray)
        }
        return
    }

    val bitmap = bmp!!
    val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.35f, 2.5f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isWebtoon) Modifier.aspectRatio(aspect) else Modifier.fillMaxSize())
            .pointerInput(doubleTapZoom, isWebtoon) {
                detectTapGestures(
                    onDoubleTap = {
                        if (doubleTapZoom && !isWebtoon) {
                            if (scale > 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.2f
                            }
                        }
                    },
                    onTap = { tapOffset ->
                        if (isWebtoon) {
                            onToggleControls()
                        } else {
                            val w = size.width.toFloat()
                            when {
                                tapOffset.x < w * 0.28f -> onTapLeft()
                                tapOffset.x > w * 0.72f -> onTapRight()
                                else -> onToggleControls()
                            }
                        }
                    }
                )
            }
            .then(
                if (!isWebtoon) {
                    Modifier.pointerInput(pageNumber) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (event.changes.size >= 2 || scale > 1.05f) {
                                    val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                                    scale = newScale
                                    if (newScale > 1.05f) {
                                        offset += panChange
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
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Página $pageNumber",
            contentScale = if (isWebtoon) ContentScale.FillWidth else contentScale,
            colorFilter = colorFilter,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Modo", "Visual", "Pantalla", "Avanzado")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Ajustes del lector", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { idx, title ->
                    val sel = tab == idx
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                            .clickable { tab = idx }
                            .padding(vertical = 8.dp)
                    ) {
                        Text(title, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (tab) {
                0 -> {
                    Text("Dirección de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingDirection.entries.forEach { dir ->
                            val sel = settings.readingDirection == dir
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(readingDirection = dir) } }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(dir.label, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    ToggleLine("Doble página (apaisado / tablet)", settings.isDoubleSpread) { v ->
                        onUpdate { it.copy(isDoubleSpread = v) }
                    }
                }

                1 -> {
                    Text("Escala de página", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ScaleMode.entries.forEach { sc ->
                            val sel = settings.scaleMode == sc
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(scaleMode = sc) } }
                                    .padding(10.dp)
                            ) {
                                Text(sc.label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Color de fondo", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderBackgroundColor.entries.forEach { bg ->
                            val sel = settings.backgroundColor == bg
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(backgroundColor = bg) } }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(bg.label, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }
                }

                2 -> {
                    Text("Brillo de página (${settings.brightness}%)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Slider(
                        value = settings.brightness.toFloat(),
                        onValueChange = { onUpdate { s -> s.copy(brightness = it.toInt()) } },
                        valueRange = 40f..150f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )
                    ToggleLine("Invertir colores (modo nocturno páginas)", settings.invertColors) { v ->
                        onUpdate { it.copy(invertColors = v) }
                    }
                    ToggleLine("Mostrar contador de página", settings.showPageCounter) { v ->
                        onUpdate { it.copy(showPageCounter = v) }
                    }
                }

                3 -> {
                    ToggleLine("Zoom con doble toque", settings.doubleTapZoom) { v ->
                        onUpdate { it.copy(doubleTapZoom = v) }
                    }
                    ToggleLine("Ocultar controles automáticamente", settings.autoHideControls) { v ->
                        onUpdate { it.copy(autoHideControls = v) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Sensibilidad de gesto", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SwipeSensitivity.entries.forEach { sw ->
                            val sel = settings.swipeSensitivity == sw
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(swipeSensitivity = sw) } }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(sw.label, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }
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
