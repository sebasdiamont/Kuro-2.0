package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.os.SystemClock
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.data.model.KuroFeatureFlags
import com.example.data.web.HiddenWebViewHost
import com.example.data.web.WebMangaCreator
import com.example.data.web.WebPageImageScanner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppSettings
import com.example.data.model.CrawlTargetType
import com.example.data.model.DEFAULT_WEB_BOOKMARKS
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaAutoPilotState
import com.example.data.model.MangaAutoPilotStep
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedWebPage
import com.example.data.model.StagedWebChapter
import com.example.data.model.WebBookmark
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebNovelDraft
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.model.WebTabState
import com.example.data.model.isProtectedDefaultBookmark
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.DetectedWebVideoItem
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.DocumentWebTranslatorEngine
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.InPageWebTranslator
import com.example.data.web.KuroWebTranslatorBridge
import com.example.data.web.SniffedVideoStream
import com.example.data.web.WebBlobChunkAssembler
import com.example.data.web.WebNovelExtractor
import com.example.data.web.WebPageVideoScanner
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class PersistentKuroWebHolder(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val maxLiveTabs = 3
    private val tabPool = LinkedHashMap<String, WebView>(4, 0.75f, true)
    val activeTranslationCount = mutableIntStateOf(0)
    private val chunkAssembler = WebBlobChunkAssembler(context.cacheDir)
    private val manualBlobBuffers = ConcurrentHashMap<String, StringBuilder>()
    private val directExtractDir = File(context.cacheDir, "kuro_direct_extract").apply {
        mkdirs()
        val cutoff = System.currentTimeMillis() - 12L * 3600L * 1000L
        listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) {
                runCatching { f.delete() }
            }
        }
    }
    private val directExtractBuffers = ConcurrentHashMap<String, Pair<String, StringBuilder>>()
    private val sniffedVideosByTab = ConcurrentHashMap<String, MutableList<SniffedVideoStream>>()
    var onBlobDownloadCaptured: ((file: File, filename: String, mimeType: String?) -> Unit)? = null
    var onBlobDownloadError: ((String) -> Unit)? = null
    var onManualBlobImagesResolved: ((String) -> Unit)? = null
    var onManualExtractionProgress: ((done: Int, total: Int) -> Unit)? = null

    fun recordSniffedVideo(tabId: String, stream: SniffedVideoStream) {
        val list = sniffedVideosByTab.getOrPut(tabId) {
            Collections.synchronizedList(mutableListOf())
        }
        synchronized(list) {
            if (list.none { it.url == stream.url }) {
                if (list.size >= 40) list.removeAt(0)
                list.add(stream)
            }
        }
    }

    fun clearSniffedVideos(tabId: String) {
        sniffedVideosByTab[tabId]?.clear()
    }

    fun getSniffedVideos(tabId: String): List<SniffedVideoStream> {
        val list = sniffedVideosByTab[tabId] ?: return emptyList()
        return synchronized(list) { list.toList() }
    }

    private var activeWebView: WebView? = null

    fun peekWebView(): WebView? = activeWebView

    val webView: WebView
        get() = activeWebView ?: getOrCreateWebViewForTab("tab_main")

    fun getOrCreateWebViewForTab(tabId: String): WebView {
        val existing = tabPool[tabId]
        if (existing != null) {
            activeWebView = existing
            return existing
        }
        val created = createConfiguredWebView()
        tabPool[tabId] = created
        activeWebView = created

        // Enforce memory bound (max 3 live WebViews for older Android devices)
        if (tabPool.size > maxLiveTabs) {
            val eldestKey = tabPool.keys.firstOrNull { it != tabId }
            if (eldestKey != null) {
                tabPool.remove(eldestKey)?.let { oldWv ->
                    runCatching {
                        (oldWv.parent as? ViewGroup)?.removeView(oldWv)
                        oldWv.stopLoading()
                        oldWv.destroy()
                    }
                }
            }
        }
        return created
    }

    fun destroyRemovedTabs(activeTabIds: Set<String>) {
        val toRemove = tabPool.keys.filter { it !in activeTabIds }
        toRemove.forEach { key ->
            sniffedVideosByTab.remove(key)
            tabPool.remove(key)?.let { wv ->
                runCatching {
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.stopLoading()
                    wv.destroy()
                }
            }
        }
    }

    fun setPoolVisibility(visible: Boolean) {
        if (tabPool.isEmpty()) return
        val targetVis = if (visible) android.view.View.VISIBLE else android.view.View.GONE
        val current = activeWebView
        val translating = activeTranslationCount.intValue > 0
        tabPool.values.forEach { wv ->
            val desired = if (wv === current) targetVis else android.view.View.GONE
            if (wv.visibility != desired) {
                wv.visibility = desired
            }
            runCatching {
                if (desired == android.view.View.GONE && !translating) {
                    wv.onPause()
                } else if (desired == android.view.View.VISIBLE) {
                    wv.onResume()
                }
            }
        }
    }

    fun destroyAll() {
        chunkAssembler.cleanupAll()
        tabPool.values.forEach { wv ->
            runCatching {
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
        }
        tabPool.clear()
        activeWebView = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(): WebView {
        val wv = WebView(context)
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(wv, true)
        }
        wv.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            val defaultUa = userAgentString.orEmpty()
            if (defaultUa.isNotBlank()) {
                userAgentString = defaultUa.replace("; wv)", ")").replace("; wv", "")
            }
            HiddenWebViewHost.syncBrowserUserAgent(userAgentString)
        }
        val bridge = KuroWebTranslatorBridge { reqId, targetLang, payloadJson ->
            scope.launch {
                activeTranslationCount.intValue++
                val resultJson = runCatching {
                    InPageWebTranslator.translateBatchPayload(payloadJson, targetLang)
                }.getOrDefault("{}")
                wv.post {
                    val js = "window.__kuroTranslator && window.__kuroTranslator.applyBatch(${JSONObject.quote(reqId)}, ${JSONObject.quote(targetLang)}, ${JSONObject.quote(resultJson)});"
                    wv.evaluateJavascript(js) {
                        activeTranslationCount.intValue = (activeTranslationCount.intValue - 1).coerceAtLeast(0)
                    }
                }
            }
        }
        wv.addJavascriptInterface(bridge, InPageWebTranslator.JS_BRIDGE_NAME)
        val dlBridge = object {
            @JavascriptInterface
            fun onDownloadChunkStart(transferId: String, fileName: String, mimeType: String) {
                chunkAssembler.start(transferId, fileName, mimeType)
            }

            @JavascriptInterface
            fun onDownloadChunk(transferId: String, chunkBase64: String) {
                chunkAssembler.appendChunk(transferId, chunkBase64)
            }

            @JavascriptInterface
            fun onDownloadChunkEnd(transferId: String) {
                val finished = chunkAssembler.finish(transferId) ?: return
                wv.post {
                    onBlobDownloadCaptured?.invoke(
                        finished.first,
                        finished.second,
                        finished.third.takeIf { it.isNotBlank() }
                    )
                }
            }

            @JavascriptInterface
            fun onDownloadError(message: String) {
                wv.post {
                    onBlobDownloadError?.invoke(message.ifBlank { "No se pudo leer el archivo generado por la página." })
                }
            }
        }
        wv.addJavascriptInterface(dlBridge, "__kuroBrowserDl")
        val manualBlobBridge = object {
            @JavascriptInterface
            fun resolveDone(updatedJson: String) {
                wv.post {
                    onManualBlobImagesResolved?.invoke(updatedJson)
                }
            }

            @JavascriptInterface
            fun resolveStart(transferId: String) {
                manualBlobBuffers[transferId] = StringBuilder()
            }

            @JavascriptInterface
            fun resolveChunk(transferId: String, chunk: String) {
                manualBlobBuffers[transferId]?.append(chunk)
            }

            @JavascriptInterface
            fun resolveEnd(transferId: String) {
                val assembled = manualBlobBuffers.remove(transferId)?.toString().orEmpty()
                wv.post {
                    onManualBlobImagesResolved?.invoke(assembled)
                }
            }

            @JavascriptInterface
            fun extractStart(transferId: String, mimeType: String) {
                directExtractBuffers[transferId] = mimeType to StringBuilder()
            }

            @JavascriptInterface
            fun extractChunk(transferId: String, chunkBase64: String) {
                directExtractBuffers[transferId]?.second?.append(chunkBase64)
            }

            @JavascriptInterface
            fun extractEnd(transferId: String): String {
                val entry = directExtractBuffers.remove(transferId) ?: return ""
                val mime = entry.first.lowercase()
                val b64 = entry.second.toString()
                if (b64.length < 24) return ""
                return runCatching {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    if (bytes.size < 32) return@runCatching ""
                    val ext = when {
                        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
                        bytes.size >= 12 && bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
                            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() -> "webp"
                        bytes.size >= 3 && bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() -> "gif"
                        mime.contains("png") -> "png"
                        mime.contains("webp") -> "webp"
                        mime.contains("avif") -> "avif"
                        mime.contains("gif") -> "gif"
                        else -> "jpg"
                    }
                    if (!directExtractDir.exists()) directExtractDir.mkdirs()
                    val outFile = File(directExtractDir, "ext_${System.nanoTime()}.$ext")
                    FileOutputStream(outFile).use { fos ->
                        fos.write(bytes)
                        fos.fd.sync()
                    }
                    val path = outFile.absolutePath.let { if (it.startsWith("/")) it else "/$it" }
                    "file://$path"
                }.getOrDefault("")
            }

            @JavascriptInterface
            fun reportProgress(done: Int, total: Int) {
                wv.post {
                    onManualExtractionProgress?.invoke(done, total)
                }
            }
        }
        wv.addJavascriptInterface(manualBlobBridge, "__kuroManualBlobBridge")
        return wv
    }
}

fun createPersistentKuroWebHolder(
    context: Context,
    scope: CoroutineScope
): PersistentKuroWebHolder = PersistentKuroWebHolder(context, scope)

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(
    webHolder: PersistentKuroWebHolder,
    currentUrl: String?,
    pendingRestoreScrollY: Int = 0,
    settings: AppSettings,
    adGuardBlockedCount: Int,
    stagedWebChaptersCount: Int = 0,
    stagedWebPagesCount: Int = 0,
    stagedMangaTitle: String = "",
    stagedNovelChaptersCount: Int = 0,
    stagedNovelTitle: String = "",
    onOpenUrl: (String?) -> Unit,
    onSyncActiveUrl: (String?) -> Unit = {},
    onSaveWebScrollY: (Int) -> Unit = {},
    onConsumeRestoreScrollY: () -> Unit = {},
    onClearWebCookies: () -> Unit = {},
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleBookmark: (title: String, url: String) -> Unit,
    onAddBookmarkWithFolder: (title: String, url: String, folder: String) -> Unit = { t, u, _ -> onToggleBookmark(t, u) },
    onEditBookmark: (id: String, title: String, url: String, folder: String) -> Unit = { _, _, _, _ -> },
    onBatchAssignBookmarkFolder: (Set<String>, String) -> Unit = { _, _ -> },
    onBatchDeleteBookmarks: (Set<String>) -> Unit = {},
    onRecordHistory: (title: String, url: String) -> Unit = { _, _ -> },
    onDeleteHistoryItem: (id: String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onSaveOrUpdatePage: (id: String?, title: String, url: String, category: String, notes: String) -> Unit = { _, _, _, _, _ -> },
    onDeleteSavedPage: (id: String) -> Unit = {},
    onMoveSavedPage: (id: String, delta: Int) -> Unit = { _, _ -> },
    onDeleteBookmarkById: (id: String) -> Unit = {},
    onIncrementBlocked: () -> Unit,
    onIncrementBlockedBatch: (Int) -> Unit = { count -> repeat(count) { onIncrementBlocked() } },
    onResetBlocked: () -> Unit,
    onImagesCaptured: (WebCaptureDraft) -> Unit,
    onNovelCaptured: (WebNovelDraft) -> Unit,
    onOpenNovelInTextEditor: (WebNovelDraft) -> Unit = {},
    onTranslatePageToEditor: (WebNovelDraft, sourceLang: String, targetLang: String) -> Unit = { _, _, _ -> },
    onChaptersDiscovered: (WebSeriesCrawlDraft) -> Unit = {},
    onFinalizeStagedManga: (Boolean) -> Unit,
    onOpenStagedMangaReview: () -> Unit = { onFinalizeStagedManga(true) },
    onDiscardStagedManga: () -> Unit,
    onFinalizeStagedNovel: (Boolean) -> Unit,
    onDiscardStagedNovel: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    webTabs: List<WebTabState> = listOf(WebTabState(id = "tab_main", url = currentUrl)),
    activeWebTabId: String = "tab_main",
    onNewTab: (String?) -> Unit = { onOpenUrl(it) },
    onSwitchTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onUpdateTabMeta: (title: String?, url: String?, scrollY: Int?, isTranslated: Boolean?) -> Unit = { _, _, _, _ -> },
    activeBackgroundTasksCount: Int = 0,
    onOpenBackgroundTasks: () -> Unit = {},
    onOpenAutoMangaPipeline: (String) -> Unit = {},
    onOpenAutoNovelPipeline: (String) -> Unit = {},
    onVideosCaptured: (pageUrl: String, pageTitle: String, videos: List<DetectedWebVideoItem>) -> Unit = { _, _, _ -> },
    onImportDownloadedFile: suspend (file: File, displayFilename: String, mimeType: String?) -> Result<String> = { _, _, _ ->
        Result.failure(UnsupportedOperationException("Importación no disponible"))
    },
    autoPilotState: MangaAutoPilotState = MangaAutoPilotState(),
    onAutoPilotStatus: (String) -> Unit = {},
    onAutoPilotStepUpdate: (MangaAutoPilotStep, String) -> Unit = { _, msg -> onAutoPilotStatus(msg) },
    onAutoPilotChapterExtracted: (taskId: String, chapterIndex: Int, chapter: StagedWebChapter) -> Unit = { _, _, _ -> },
    onAutoPilotNovelChapterExtracted: (taskId: String, chapterIndex: Int, chapter: ExtractedNovelChapter, draft: WebNovelDraft) -> Unit = { _, _, _, _ -> },
    onAutoPilotChapterSkipped: (taskId: String, chapterIndex: Int, reason: String) -> Unit = { _, _, _ -> },
    onAutoPilotChapterFailed: (taskId: String, chapterIndex: Int, reason: String) -> Unit = { tid, idx, reason ->
        onAutoPilotChapterSkipped(tid, idx, reason)
    },
    onRetryAutoPilotChapter: () -> Unit = {},
    onFinishAutoPilotToReview: () -> Unit = {},
    onTogglePauseAutoPilot: () -> Unit = {},
    onSkipAutoPilotChapter: () -> Unit = {},
    onMinimizeAutoPilot: () -> Unit = {},
    onCancelAutoPilot: () -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val ioScope = rememberCoroutineScope()

    val webView = remember(webHolder, activeWebTabId) {
        webHolder.getOrCreateWebViewForTab(activeWebTabId)
    }

    LaunchedEffect(webTabs) {
        webHolder.destroyRemovedTabs(webTabs.map { it.id }.toSet())
    }

    var omniboxText by remember(activeWebTabId, currentUrl) {
        mutableStateOf(
            if (currentUrl != null) webView.url ?: currentUrl else ""
        )
    }
    var pageTitle by remember(activeWebTabId) { mutableStateOf(webView.title.orEmpty()) }
    var activeLoadedUrl by remember(activeWebTabId, currentUrl) {
        mutableStateOf(if (currentUrl != null) webView.url ?: currentUrl else "")
    }
    var loadProgress by remember(activeWebTabId) { mutableIntStateOf(if (webView.progress in 1..99) webView.progress else 0) }
    var isPageLoading by remember(activeWebTabId) { mutableStateOf(webView.progress in 1..99) }
    var canGoBack by remember(activeWebTabId) { mutableStateOf(webView.canGoBack()) }
    var canGoForward by remember(activeWebTabId) { mutableStateOf(webView.canGoForward()) }
    var isScanning by remember { mutableStateOf(false) }
    var extractionProgressText by remember { mutableStateOf<String?>(null) }
    var activeCaptureJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var showCaptureMenu by remember { mutableStateOf(false) }
    val captureMangaMenuActionRef = remember { mutableStateOf<(() -> Unit)?>(null) }
    var pilotChapterPlusOneText by remember { mutableStateOf<String?>(null) }
    var pilotPageStartedSeq by remember { mutableIntStateOf(0) }
    var pilotPageFinishedSeq by remember { mutableIntStateOf(0) }
    var pilotLastFinishedUrl by remember { mutableStateOf("") }
    val autoPilotActiveState by rememberUpdatedState(autoPilotState.isActive && !autoPilotState.isPaused)

    // Clean Chrome menus & sheets
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showTabSwitcherSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showInPageLangDropdown by remember { mutableStateOf(false) }
    var showSavePageDialog by remember { mutableStateOf(false) }
    var showTranslateLangPicker by remember { mutableStateOf(false) }
    var showExternalTranslateConfirm by remember { mutableStateOf(false) }
    var showClearCookiesConfirm by remember { mutableStateOf(false) }
    var blockedMainHost by remember { mutableStateOf<String?>(null) }
    var allowOnceHost by remember { mutableStateOf<String?>(null) }
    var pendingExternalDownload by remember { mutableStateOf<ExternalWebDownloadRequest?>(null) }

    val adGuardEnabledState by rememberUpdatedState(settings.adGuardDnsEnabled)
    val blockPopupsState by rememberUpdatedState(settings.adGuardBlockPopups)
    val allowOnceHostState by rememberUpdatedState(allowOnceHost)
    val recordHistoryState by rememberUpdatedState(onRecordHistory)
    val syncActiveUrlState by rememberUpdatedState(onSyncActiveUrl)
    val saveWebScrollYState by rememberUpdatedState(onSaveWebScrollY)
    val pendingRestoreScrollState by rememberUpdatedState(pendingRestoreScrollY)
    val consumeRestoreScrollState by rememberUpdatedState(onConsumeRestoreScrollY)
    val webTranslationEnabledState by rememberUpdatedState(settings.webTranslationEnabled)
    val webTranslationTargetLangState by rememberUpdatedState(settings.webTranslationTargetLang)
    val updateTabMetaState by rememberUpdatedState(onUpdateTabMeta)
    val activeLoadedUrlState by rememberUpdatedState(activeLoadedUrl)
    val showMessageState by rememberUpdatedState(onShowMessage)

    fun queueExternalHttpDownload(
        url: String,
        disposition: String? = null,
        mimeType: String? = null,
        contentLength: Long = -1L,
        userAgent: String? = null
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        if (cleanUrl.startsWith("data:", ignoreCase = true)) {
            ioScope.launch(Dispatchers.IO) {
                runCatching {
                    val comma = cleanUrl.indexOf(',')
                    require(comma > 5) { "Enlace data: inválido." }
                    val meta = cleanUrl.substring(5, comma)
                    val payload = cleanUrl.substring(comma + 1)
                    val mime = meta.substringBefore(';').ifBlank { mimeType ?: "application/octet-stream" }
                    val bytes = if (meta.contains(";base64", ignoreCase = true)) {
                        Base64.decode(payload, Base64.DEFAULT)
                    } else {
                        Uri.decode(payload).toByteArray(Charsets.UTF_8)
                    }
                    val dir = File(context.cacheDir, "kuro_web_chunks").apply { mkdirs() }
                    val tmp = File(dir, "data_${System.currentTimeMillis()}.tmp")
                    FileOutputStream(tmp).use { it.write(bytes) }
                    val suggested = DeviceDownloadExporter.resolveFilenameWithExtension(
                        rawName = DeviceDownloadExporter.extractFilenameFromDisposition(disposition) ?: "archivo_web",
                        mimeType = mime,
                        downloadedFile = tmp
                    )
                    withContext(Dispatchers.Main) {
                        pendingExternalDownload = ExternalWebDownloadRequest(
                            url = null,
                            initialFilename = suggested,
                            mimeType = mime,
                            contentLength = tmp.length(),
                            preCapturedFile = tmp
                        )
                    }
                }.onFailure { err ->
                    withContext(Dispatchers.Main) {
                        showMessageState(err.message ?: "No se pudo decodificar la descarga.")
                    }
                }
            }
            return
        }
        if (cleanUrl.startsWith("blob:", ignoreCase = true)) {
            val suggested = DeviceDownloadExporter.extractFilenameFromDisposition(disposition).orEmpty()
            val safeMime = mimeType.orEmpty()
            webView.post {
                val js = """
                    (function(){
                      if (window.__kuroSendBlobToBridge) {
                        window.__kuroSendBlobToBridge(${JSONObject.quote(cleanUrl)}, ${JSONObject.quote(suggested)}, ${JSONObject.quote(safeMime)});
                      } else if (window.__kuroBrowserDl && window.__kuroBrowserDl.onDownloadError) {
                        window.__kuroBrowserDl.onDownloadError("Reintenta la descarga desde la página.");
                      }
                    })();
                """.trimIndent()
                webView.evaluateJavascript(js, null)
            }
            return
        }

        val urlTail = runCatching {
            Uri.decode(Uri.parse(cleanUrl).lastPathSegment.orEmpty()).substringBefore('?')
        }.getOrDefault("")
        val rawName = DeviceDownloadExporter.extractFilenameFromDisposition(disposition)
            ?: urlTail.takeIf { it.isNotBlank() }
            ?: "descarga_kuro"
        val suggested = DeviceDownloadExporter.resolveFilenameWithExtension(rawName, mimeType, null)
        val cookies = runCatching {
            listOfNotNull(
                CookieManager.getInstance().getCookie(cleanUrl),
                activeLoadedUrlState.takeIf { it.isNotBlank() }?.let { CookieManager.getInstance().getCookie(it) }
            ).filter { it.isNotBlank() }.joinToString("; ")
        }.getOrDefault("")

        pendingExternalDownload = ExternalWebDownloadRequest(
            url = cleanUrl,
            referer = activeLoadedUrlState,
            cookies = cookies,
            userAgent = userAgent?.takeIf { it.isNotBlank() } ?: webView.settings.userAgentString.orEmpty(),
            initialFilename = suggested,
            mimeType = mimeType,
            contentLength = contentLength
        )
    }

    fun applyInPageTranslationState(enabled: Boolean, targetLang: String) {
        updateTabMetaState(null, null, null, enabled)
        if (enabled) {
            val safeLang = JSONObject.quote(targetLang.ifBlank { "es" })
            webView.evaluateJavascript(InPageWebTranslator.TRANSLATOR_RUNTIME_JS) {
                webView.evaluateJavascript("window.__kuroTranslator && window.__kuroTranslator.enable($safeLang);", null)
            }
        } else {
            webView.evaluateJavascript("window.__kuroTranslator && window.__kuroTranslator.restoreOriginal();", null)
        }
    }

    fun captureNovelAfterSettlingTranslation(onReady: (WebNovelDraft?) -> Unit) {
        ioScope.launch {
            if (settings.webTranslationEnabled) {
                withContext(Dispatchers.Main) {
                    applyInPageTranslationState(true, settings.webTranslationTargetLang)
                }
                var waited = 0L
                while (webHolder.activeTranslationCount.intValue > 0 && waited < 3500L) {
                    delay(180L)
                    waited += 180L
                }
            }
            withContext(Dispatchers.Main) {
                webView.evaluateJavascript(WebNovelExtractor.NOVEL_PAGE_SCANNER_JS) { raw ->
                    val draft = WebNovelExtractor.parseScannedNovelJson(raw, activeLoadedUrl, pageTitle)
                    onReady(draft)
                }
            }
        }
    }

    DisposableEffect(webView, activeWebTabId) {
        val blobHookJs = DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("__kuroBrowserDl")
        webHolder.onBlobDownloadCaptured = { file, rawName, mime ->
            val resolvedName = DeviceDownloadExporter.resolveFilenameWithExtension(
                rawName = rawName.ifBlank { "archivo_web" },
                mimeType = mime,
                downloadedFile = file
            )
            pendingExternalDownload = ExternalWebDownloadRequest(
                url = null,
                referer = activeLoadedUrlState,
                initialFilename = resolvedName,
                mimeType = mime,
                contentLength = file.length(),
                preCapturedFile = file
            )
        }
        webHolder.onBlobDownloadError = { msg ->
            showMessageState(msg)
        }

        webView.setDownloadListener { dlUrl, userAgent, contentDisposition, mimetype, contentLength ->
            queueExternalHttpDownload(
                url = dlUrl,
                disposition = contentDisposition,
                mimeType = mimetype,
                contentLength = contentLength,
                userAgent = userAgent
            )
        }

        val pendingBlockedCount = AtomicInteger(0)
        val blockedFlushScheduled = AtomicBoolean(false)
        val flushBlockedRunnable = Runnable {
            blockedFlushScheduled.set(false)
            val delta = pendingBlockedCount.getAndSet(0)
            if (delta > 0) {
                onIncrementBlockedBatch(delta)
            }
        }

        fun injectAdGuardShield(targetWebView: WebView?, pageUrl: String?) {
            if (!adGuardEnabledState) return
            val currentHost = AdGuardDnsBlocker.extractHost(pageUrl).orEmpty()
            if (currentHost.isNotBlank() &&
                (currentHost == allowOnceHostState || AdGuardDnsBlocker.isSafeBypassHost(currentHost))
            ) {
                return
            }
            targetWebView?.evaluateJavascript(
                AdGuardDnsBlocker.buildCosmeticAndPopupShieldJs(blockPopupsState),
                null
            )
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val reqUrl = request?.url?.toString().orEmpty()
                if ((blockPopupsState || adGuardEnabledState) && AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) {
                    view?.post { onIncrementBlocked() }
                    return true
                }
                val host = request?.url?.host?.lowercase().orEmpty()
                val allowedOnce = host.isNotBlank() && host == allowOnceHostState
                if (adGuardEnabledState && !allowedOnce && (
                        AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false) ||
                            AdGuardDnsBlocker.isAdRequestUrl(reqUrl, activeLoadedUrlState)
                    )
                ) {
                    view?.post {
                        onIncrementBlocked()
                        if (request?.isForMainFrame == true) {
                            blockedMainHost = host
                        }
                    }
                    return true
                }
                if (reqUrl.startsWith("blob:", ignoreCase = true) ||
                    reqUrl.startsWith("data:", ignoreCase = true) ||
                    isDirectDownloadDocumentUrl(reqUrl)
                ) {
                    queueExternalHttpDownload(url = reqUrl)
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val reqUrl = request?.url?.toString().orEmpty()
                val host = request?.url?.host?.lowercase() ?: return null
                val allowedOnce = host == allowOnceHostState
                if (adGuardEnabledState && !allowedOnce && (
                        AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false) ||
                            AdGuardDnsBlocker.isAdRequestUrl(reqUrl, activeLoadedUrlState)
                    )
                ) {
                    pendingBlockedCount.incrementAndGet()
                    if (request.isForMainFrame) {
                        view?.post {
                            blockedMainHost = host
                        }
                    }
                    if (blockedFlushScheduled.compareAndSet(false, true)) {
                        view?.postDelayed(flushBlockedRunnable, 250L)
                    }
                    val cleanPath = reqUrl.substringBefore('?').substringBefore('#').lowercase()
                    val mime = when {
                        cleanPath.endsWith(".js") || cleanPath.endsWith(".mjs") -> "application/javascript"
                        request.isForMainFrame || cleanPath.endsWith(".html") || cleanPath.endsWith(".htm") -> "text/html"
                        else -> "text/plain"
                    }
                    return WebResourceResponse(mime, "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                if (WebPageVideoScanner.isLikelyVideoStreamUrl(reqUrl)) {
                    val uaHeader = request.requestHeaders?.get("User-Agent").orEmpty()
                    val refHeader = request.requestHeaders?.get("Referer").orEmpty().ifBlank { activeLoadedUrlState }
                    webHolder.recordSniffedVideo(
                        activeWebTabId,
                        SniffedVideoStream(url = reqUrl, referer = refHeader, userAgent = uaHeader)
                    )
                }
                return null
            }

            override fun onLoadResource(view: WebView?, url: String?) {
                super.onLoadResource(view, url)
                val u = url.orEmpty()
                if (WebPageVideoScanner.isLikelyVideoStreamUrl(u)) {
                    webHolder.recordSniffedVideo(
                        activeWebTabId,
                        SniffedVideoStream(
                            url = u,
                            referer = activeLoadedUrlState,
                            userAgent = view?.settings?.userAgentString.orEmpty()
                        )
                    )
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                pilotPageStartedSeq++
                isPageLoading = true
                blockedMainHost = null
                webHolder.clearSniffedVideos(activeWebTabId)
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                    if (!autoPilotActiveState) {
                        updateTabMetaState(null, url, null, null)
                    }
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
                view?.evaluateJavascript(blobHookJs, null)
                injectAdGuardShield(view, url)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                view?.evaluateJavascript(blobHookJs, null)
                injectAdGuardShield(view, url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                pilotPageFinishedSeq++
                pilotLastFinishedUrl = url.orEmpty()
                isPageLoading = false
                loadProgress = 100
                view?.evaluateJavascript("window.__kuroPilotPageLoaded = true;", null)
                view?.evaluateJavascript(blobHookJs, null)
                injectAdGuardShield(view, url)
                ioScope.launch(Dispatchers.IO) {
                    HiddenWebViewHost.flushCookies()
                }
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                    if (url != "about:blank" && !autoPilotActiveState) {
                        syncActiveUrlState(url)
                    }
                }
                val resolvedTitle = view?.title.orEmpty()
                pageTitle = resolvedTitle
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
                if (!autoPilotActiveState) {
                    updateTabMetaState(resolvedTitle, url, null, null)
                }

                if (!autoPilotActiveState && !url.isNullOrBlank() && url != "about:blank" && blockedMainHost == null) {
                    recordHistoryState(resolvedTitle, url)
                }

                val scrollToRestore = pendingRestoreScrollState
                if (scrollToRestore > 0 && view != null) {
                    consumeRestoreScrollState()
                    view.postDelayed({ view.scrollTo(0, scrollToRestore) }, 240L)
                }

                if (webTranslationEnabledState && url != null && url != "about:blank" && blockedMainHost == null) {
                    view?.postDelayed({
                        if (webTranslationEnabledState) {
                            applyInPageTranslationState(true, webTranslationTargetLangState)
                        }
                    }, 280L)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
                isPageLoading = newProgress in 1..99
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    pageTitle = title
                    updateTabMetaState(title, null, null, null)
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                // Block automated background popups immediately
                if (blockPopupsState && !isUserGesture) {
                    onIncrementBlocked()
                    return false
                }
                val hitResult = view?.hitTestResult
                val hitType = hitResult?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                val hitExtra = hitResult?.extra.orEmpty()
                val sourceUrl = activeLoadedUrlState
                val sourceHost = AdGuardDnsBlocker.extractHost(sourceUrl).orEmpty()

                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val popupBlocked = AtomicBoolean(false)
                val popup = WebView(context).apply {
                    this.settings.javaScriptEnabled = true
                    this.settings.domStorageEnabled = true
                    this.settings.userAgentString = view?.settings?.userAgentString
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                    }
                }
                fun disposePopup() {
                    popup.post {
                        runCatching {
                            popup.stopLoading()
                            popup.destroy()
                        }
                    }
                }
                popup.setDownloadListener { dlUrl, ua, disposition, mime, len ->
                    queueExternalHttpDownload(dlUrl, disposition, mime, len, ua)
                    disposePopup()
                }
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(pv: WebView?, req: WebResourceRequest?): Boolean {
                        val nextUrl = req?.url?.toString().orEmpty()
                        if ((blockPopupsState || adGuardEnabledState) && AdGuardDnsBlocker.isMaliciousRedirectScheme(nextUrl)) {
                            popupBlocked.set(true)
                            onIncrementBlocked()
                            disposePopup()
                            return true
                        }
                        val host = req?.url?.host?.lowercase().orEmpty()
                        val allowedOnce = host.isNotBlank() && host == allowOnceHostState
                        if (adGuardEnabledState && !allowedOnce && (
                                AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false) ||
                                    AdGuardDnsBlocker.isAdRequestUrl(nextUrl, sourceUrl)
                            )
                        ) {
                            popupBlocked.set(true)
                            onIncrementBlocked()
                            disposePopup()
                            return true
                        }
                        if (nextUrl.startsWith("blob:", true) ||
                            nextUrl.startsWith("data:", true) ||
                            isDirectDownloadDocumentUrl(nextUrl)
                        ) {
                            queueExternalHttpDownload(nextUrl)
                            disposePopup()
                            return true
                        }
                        if (nextUrl.startsWith("http://", true) || nextUrl.startsWith("https://", true)) {
                            if (blockPopupsState && !allowedOnce) {
                                val isThirdParty = AdGuardDnsBlocker.isThirdPartyUrl(nextUrl, sourceUrl)
                                val hitHost = AdGuardDnsBlocker.extractHost(hitExtra)
                                val isAnchorMatch = (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                    hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                                    !hitHost.isNullOrBlank() &&
                                    AdGuardDnsBlocker.registrableBaseDomain(hitHost) == AdGuardDnsBlocker.registrableBaseDomain(host)
                                val isTrustedSourceOrDest = AdGuardDnsBlocker.isSearchEngineHost(sourceHost) ||
                                    AdGuardDnsBlocker.isSafeBypassHost(host)
                                if (isThirdParty && !isAnchorMatch && !isTrustedSourceOrDest) {
                                    popupBlocked.set(true)
                                    onIncrementBlocked()
                                    disposePopup()
                                    return true
                                }
                            }
                            if (adGuardEnabledState && !allowedOnce && !AdGuardDnsBlocker.isSafeBypassHost(host)) {
                                // Let popup's shouldInterceptRequest inspect via AdGuard DoH on IO thread before loading into main view
                                return false
                            }
                            view?.post { view.loadUrl(nextUrl) }
                            disposePopup()
                            return true
                        }
                        return false
                    }

                    override fun shouldInterceptRequest(pv: WebView?, req: WebResourceRequest?): WebResourceResponse? {
                        val reqUrl = req?.url?.toString().orEmpty()
                        val host = req?.url?.host?.lowercase() ?: return null
                        val allowedOnce = host == allowOnceHostState
                        if (adGuardEnabledState && !allowedOnce && (
                                AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false) ||
                                    AdGuardDnsBlocker.isAdRequestUrl(reqUrl, sourceUrl)
                            )
                        ) {
                            if (req.isForMainFrame) {
                                popupBlocked.set(true)
                                pv?.post {
                                    onIncrementBlocked()
                                    disposePopup()
                                }
                            }
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        return null
                    }

                    override fun onPageStarted(pv: WebView?, url: String?, favicon: Bitmap?) {
                        if (popupBlocked.get()) {
                            disposePopup()
                            return
                        }
                        val u = url.orEmpty()
                        if (u.startsWith("blob:", true) || u.startsWith("data:", true) || isDirectDownloadDocumentUrl(u)) {
                            queueExternalHttpDownload(u)
                            disposePopup()
                            return
                        }
                        val host = AdGuardDnsBlocker.extractHost(u).orEmpty()
                        val allowedOnce = host.isNotBlank() && host == allowOnceHostState
                        if (adGuardEnabledState && !allowedOnce && (
                                AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false) ||
                                    AdGuardDnsBlocker.isAdRequestUrl(u, sourceUrl)
                            )
                        ) {
                            popupBlocked.set(true)
                            onIncrementBlocked()
                            disposePopup()
                            return
                        }
                        if (u.startsWith("http://", true) || u.startsWith("https://", true)) {
                            view?.post { view.loadUrl(u) }
                            disposePopup()
                        }
                    }
                }
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }
        }

        onDispose {
            webView.removeCallbacks(flushBlockedRunnable)
            val remainingBlocked = pendingBlockedCount.getAndSet(0)
            if (remainingBlocked > 0) {
                onIncrementBlockedBatch(remainingBlocked)
            }
            saveWebScrollYState(webView.scrollY)
            webHolder.onBlobDownloadCaptured = null
            webHolder.onBlobDownloadError = null
            webHolder.onManualBlobImagesResolved = null
            webHolder.onManualExtractionProgress = null
            (webView.parent as? ViewGroup)?.removeView(webView)
        }
    }

    fun submitInput(rawInput: String) {
        val target = resolveUrlOrSearch(rawInput, settings.webSearchEngine)
        if (target != null) {
            focusManager.clearFocus()
            blockedMainHost = null
            allowOnceHost = null
            onOpenUrl(target)
            if (webView.url != target) {
                webView.loadUrl(target)
            }
        }
    }

    LaunchedEffect(activeWebTabId, currentUrl) {
        if (autoPilotState.isActive && !autoPilotState.isPaused) return@LaunchedEffect
        if (!currentUrl.isNullOrBlank()) {
            val liveUrl = webView.url
            if (liveUrl.isNullOrBlank() || (liveUrl != currentUrl && activeLoadedUrl != currentUrl)) {
                webView.loadUrl(currentUrl)
            } else {
                activeLoadedUrl = liveUrl
                omniboxText = liveUrl
                pageTitle = webView.title.orEmpty()
                canGoBack = webView.canGoBack()
                canGoForward = webView.canGoForward()
            }
        } else {
            omniboxText = ""
            activeLoadedUrl = ""
            pageTitle = ""
            isPageLoading = false
        }
    }

    val autoPilotStatusCb by rememberUpdatedState(onAutoPilotStatus)
    val autoPilotStepCb by rememberUpdatedState(onAutoPilotStepUpdate)
    val autoPilotExtractedCb by rememberUpdatedState(onAutoPilotChapterExtracted)
    val autoPilotNovelExtractedCb by rememberUpdatedState(onAutoPilotNovelChapterExtracted)
    val autoPilotSkippedCb by rememberUpdatedState(onAutoPilotChapterSkipped)
    val autoPilotFailedCb by rememberUpdatedState(onAutoPilotChapterFailed)
    val autoPilotTogglePauseCb by rememberUpdatedState(onTogglePauseAutoPilot)
    val autoPilotLatestState by rememberUpdatedState(autoPilotState)
    val isScanningLatest by rememberUpdatedState(isScanning)
    val activeCaptureJobLatest by rememberUpdatedState(activeCaptureJob)
    val extractionProgressLatest by rememberUpdatedState(extractionProgressText)

    LaunchedEffect(autoPilotState.taskId, autoPilotState.completedChaptersCount) {
        if (autoPilotState.completedChaptersCount > 0 && autoPilotState.taskId.isNotBlank()) {
            pilotChapterPlusOneText = "Capítulo + 1"
            delay(650L)
            pilotChapterPlusOneText = null
        } else {
            pilotChapterPlusOneText = null
        }
    }

    LaunchedEffect(
        autoPilotState.isActive,
        autoPilotState.taskId,
        autoPilotState.targetType,
        autoPilotState.currentIndex,
        autoPilotState.isPaused,
        autoPilotState.retryTrigger
    ) {
        if (!autoPilotState.isActive || autoPilotState.isPaused) return@LaunchedEffect
        val chapterIdx = autoPilotState.currentIndex
        val totalChapters = autoPilotState.queue.size
        val chapter = autoPilotState.queue.getOrNull(chapterIdx) ?: return@LaunchedEffect
        val targetUrl = chapter.url.trim()
        if (targetUrl.isBlank()) {
            autoPilotFailedCb(autoPilotState.taskId, chapterIdx, "La URL del capítulo está vacía")
            return@LaunchedEffect
        }

        val previousLiveUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
        val baselineStarted = pilotPageStartedSeq
        val baselineFinished = pilotPageFinishedSeq
        autoPilotStepCb(
            MangaAutoPilotStep.NAVEGANDO,
            "Cap. ${chapterIdx + 1}/$totalChapters: Navegando a ${chapter.title}…"
        )
        withContext(Dispatchers.Main) {
            runCatching { webView.onResume() }
            omniboxText = targetUrl
            activeLoadedUrl = targetUrl
            blockedMainHost = null
            allowOnceHost = null
            showCaptureMenu = false
            isScanning = false
            webView.evaluateJavascript("window.__kuroPilotPageLoaded = false;", null)
            webView.loadUrl(targetUrl)
        }
        autoPilotStepCb(
            MangaAutoPilotStep.ESPERANDO_PAGINA,
            "Cap. ${chapterIdx + 1}/$totalChapters: Esperando carga completa…"
        )

        val startMono = SystemClock.elapsedRealtime()
        var lastProbeAt = 0L
        val targetBase = targetUrl.substringBefore('#')
        val prevBase = previousLiveUrl.substringBefore('#')
        val isSameDocHashNav = prevBase.isNotBlank() && prevBase == targetBase && targetUrl.contains('#')
        while (isActive) {
            val elapsed = SystemClock.elapsedRealtime() - startMono
            if (elapsed >= 15000L) break

            val blockedHostNow = blockedMainHost
            if (blockedHostNow != null && elapsed >= 600L) {
                val targetHost = runCatching { Uri.parse(targetUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                if (targetHost.isNotBlank() && blockedHostNow == targetHost) {
                    autoPilotTogglePauseCb()
                    autoPilotStatusCb("AdGuard bloqueó $blockedHostNow. Toca Permitir y Seguir.")
                    return@LaunchedEffect
                }
            }

            val hasFinished = pilotPageFinishedSeq > baselineFinished &&
                pilotLastFinishedUrl.isNotBlank() &&
                pilotLastFinishedUrl != "about:blank"
            if (hasFinished && !isPageLoading && elapsed >= 450L) break

            val hasStarted = pilotPageStartedSeq > baselineStarted
            if ((hasStarted || hasFinished || isSameDocHashNav) && elapsed - lastProbeAt >= 300L && elapsed >= 500L) {
                lastProbeAt = elapsed
                val probeRaw = webView.evalJsForPilot(
                    "(function(){ return (window.__kuroPilotPageLoaded === true ? '1' : '0') + '|' + (document.readyState || 'loading') + '|' + document.querySelectorAll('img,canvas').length; })();"
                )
                val decoded = runCatching { JSONTokener(probeRaw).nextValue()?.toString().orEmpty() }
                    .getOrDefault(probeRaw.trim('"'))
                val parts = decoded.split('|')
                val loadedFlag = parts.getOrNull(0) == "1"
                val readyState = parts.getOrNull(1).orEmpty()
                val imgCount = parts.getOrNull(2)?.toIntOrNull() ?: 0
                if (hasFinished && (imgCount > 0 || elapsed >= 1400L)) {
                    break
                }
                if ((hasStarted || isSameDocHashNav) && (loadedFlag || (readyState == "complete" && !isPageLoading && (imgCount > 0 || elapsed >= 2200L)))) {
                    break
                }
            }
            delay(150L)
        }

        if (!isActive) return@LaunchedEffect
        delay(260L)

        if (autoPilotState.targetType == CrawlTargetType.NOVEL) {
            // Hydration scroll so dynamic reader blocks finish rendering before extraction
            autoPilotStatusCb("Cap. ${chapterIdx + 1}/$totalChapters: Preparando texto…")
            for (frac in listOf(0.4f, 0.85f, 0.0f)) {
                if (!isActive) return@LaunchedEffect
                withContext(Dispatchers.Main) {
                    webView.evaluateJavascript(
                        "(function(){ var h=Math.max(document.body?document.body.scrollHeight:0, window.innerHeight*2); window.scrollTo(0, h*$frac); })();",
                        null
                    )
                }
                delay(120L)
            }
            delay(200L)
            if (!isActive) return@LaunchedEffect

            autoPilotStatusCb("Cap. ${chapterIdx + 1}/$totalChapters: Abriendo Capturar Novela (EPUB)…")
            withContext(Dispatchers.Main) { showCaptureMenu = true }
            delay(260L)
            if (!isActive) {
                withContext(Dispatchers.Main) { showCaptureMenu = false }
                return@LaunchedEffect
            }

            val liveUrl: String
            val liveTitle: String
            var novelDraft: WebNovelDraft? = null
            try {
                withContext(Dispatchers.Main) {
                    showCaptureMenu = false
                    isScanning = true
                }
                delay(70L)

                liveUrl = withContext(Dispatchers.Main) { webView.url?.takeIf { it.isNotBlank() } ?: targetUrl }
                liveTitle = withContext(Dispatchers.Main) { webView.title?.takeIf { it.isNotBlank() } ?: chapter.title }

                var rawJson = webView.evalJsForPilot(WebNovelExtractor.NOVEL_PAGE_SCANNER_JS)
                novelDraft = WebNovelExtractor.parseScannedNovelJson(rawJson, liveUrl, liveTitle)

                if (novelDraft == null || (novelDraft.chapters.isEmpty() && !novelDraft.isProtectedOrLocked)) {
                    delay(480L)
                    rawJson = webView.evalJsForPilot(WebNovelExtractor.NOVEL_PAGE_SCANNER_JS)
                    novelDraft = WebNovelExtractor.parseScannedNovelJson(rawJson, liveUrl, liveTitle)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    showCaptureMenu = false
                    isScanning = false
                }
            }

            if (!isActive) return@LaunchedEffect
            if (novelDraft?.isProtectedOrLocked == true) {
                autoPilotTogglePauseCb()
                autoPilotStatusCb("Cap. ${chapterIdx + 1}: Página protegida (${novelDraft.protectionReason ?: "verificación requerida"}). Resuelve y toca Seguir.")
                return@LaunchedEffect
            }

            val validChs = novelDraft?.chapters?.filter { it.htmlBody.isNotBlank() }.orEmpty()
            if (validChs.isNotEmpty() && novelDraft != null) {
                val combinedHtml = validChs.joinToString("\n") { it.htmlBody }
                val totalWords = validChs.sumOf { it.wordCount }.coerceAtLeast(
                    combinedHtml.replace(Regex("<[^>]+>"), " ").trim().split(Regex("\\s+")).count { it.isNotBlank() }
                )
                val primaryCh = validChs.first().copy(
                    chapterNumber = chapterIdx + 1,
                    title = chapter.title.ifBlank { validChs.first().title.ifBlank { "Capítulo ${chapterIdx + 1}" } },
                    htmlBody = combinedHtml,
                    wordCount = totalWords,
                    selected = true
                )
                autoPilotStatusCb("Cap. ${chapterIdx + 1}/$totalChapters: Capítulo + 1 ($totalWords pal.)")
                delay(220L)
                if (!isActive) return@LaunchedEffect
                autoPilotNovelExtractedCb(
                    autoPilotState.taskId,
                    chapterIdx,
                    primaryCh,
                    novelDraft
                )
            } else {
                autoPilotStatusCb("Cap. ${chapterIdx + 1}/$totalChapters: Sin texto legible, omitiendo…")
                delay(200L)
                if (!isActive) return@LaunchedEffect
                autoPilotSkippedCb(autoPilotState.taskId, chapterIdx, "Sin texto legible de novela en el capítulo")
            }
            return@LaunchedEffect
        }

        // UI Automation for Manga: open the capture menu visibly and invoke the existing "Capturar Imágenes (Manga)" button without modifying its internals
        while (isActive && (isScanningLatest || activeCaptureJobLatest?.isActive == true)) {
            delay(150L)
        }
        if (!isActive) return@LaunchedEffect

        // Paso: Abrir el menú desplegable de captura tal como lo haría el usuario
        autoPilotStepCb(
            MangaAutoPilotStep.ABRIENDO_MENU,
            "Cap. ${chapterIdx + 1}/$totalChapters: Abriendo menú de captura…"
        )
        withContext(Dispatchers.Main) {
            showCaptureMenu = true
        }
        delay(340L)
        var menuWaitMs = 0L
        while (isActive && captureMangaMenuActionRef.value == null && menuWaitMs < 1500L) {
            delay(80L)
            menuWaitMs += 80L
        }
        if (!isActive) {
            withContext(Dispatchers.Main) { showCaptureMenu = false }
            return@LaunchedEffect
        }

        val triggerExistingCaptureButton = captureMangaMenuActionRef.value
        if (triggerExistingCaptureButton == null) {
            withContext(Dispatchers.Main) { showCaptureMenu = false }
            autoPilotFailedCb(
                autoPilotState.taskId,
                chapterIdx,
                "No se pudo activar el botón 'Capturar Imágenes (Manga)' en pantalla."
            )
            return@LaunchedEffect
        }

        // Paso: Pulsar el botón real 'Capturar Imágenes (Manga)' (su lógica interna permanece intacta)
        autoPilotStepCb(
            MangaAutoPilotStep.ACTIVANDO_CAPTURA,
            "Cap. ${chapterIdx + 1}/$totalChapters: Pulsando 'Capturar Imágenes (Manga)'…"
        )
        withContext(Dispatchers.Main) {
            triggerExistingCaptureButton()
        }
        delay(150L)

        // Paso: Esperar a que termine la captura real de 'Capturar Imágenes (Manga)'
        autoPilotStepCb(
            MangaAutoPilotStep.ESPERANDO_CAPTURA,
            "Cap. ${chapterIdx + 1}/$totalChapters: Esperando resultado de Capturar Imágenes…"
        )
        val captureStartMono = SystemClock.elapsedRealtime()
        var lastReportedCaptureProgress = ""
        while (isActive && (isScanningLatest || activeCaptureJobLatest?.isActive == true)) {
            val curProg = extractionProgressLatest.orEmpty()
            if (curProg.isNotBlank() && curProg != lastReportedCaptureProgress) {
                lastReportedCaptureProgress = curProg
                autoPilotStepCb(
                    MangaAutoPilotStep.ESPERANDO_CAPTURA,
                    "Cap. ${chapterIdx + 1}/$totalChapters: $curProg"
                )
            }
            if (SystemClock.elapsedRealtime() - captureStartMono >= 120_000L) {
                withContext(Dispatchers.Main) {
                    activeCaptureJob?.cancel()
                    activeCaptureJob = null
                    isScanning = false
                    extractionProgressText = null
                }
                autoPilotFailedCb(
                    autoPilotState.taskId,
                    chapterIdx,
                    "Tiempo de espera agotado al capturar imágenes de este capítulo."
                )
                return@LaunchedEffect
            }
            delay(150L)
        }

        // Esperar brevemente a que KuroViewModel.openWebCaptureDraft procese la entrega del borrador
        var settleWaitMs = 0L
        while (isActive && settleWaitMs < 900L) {
            val curPilot = autoPilotLatestState
            if (!curPilot.isActive ||
                curPilot.taskId != autoPilotState.taskId ||
                curPilot.currentIndex != chapterIdx ||
                curPilot.step == MangaAutoPilotStep.REVISION_FINAL ||
                curPilot.step == MangaAutoPilotStep.ERROR
            ) {
                break
            }
            delay(100L)
            settleWaitMs += 100L
        }

        if (!isActive) return@LaunchedEffect
        val afterPilot = autoPilotLatestState
        if (afterPilot.isActive &&
            afterPilot.taskId == autoPilotState.taskId &&
            afterPilot.currentIndex == chapterIdx &&
            afterPilot.step != MangaAutoPilotStep.REVISION_FINAL &&
            afterPilot.step != MangaAutoPilotStep.ERROR &&
            !afterPilot.isPaused
        ) {
            autoPilotFailedCb(
                autoPilotState.taskId,
                chapterIdx,
                "Capturar Imágenes (Manga) no encontró imágenes descargables en este capítulo."
            )
        }
    }

    BackHandler(enabled = currentUrl != null) {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            onOpenUrl(null)
        }
    }

    val isBookmarked = remember(settings.webBookmarks, activeLoadedUrl) {
        activeLoadedUrl.isNotBlank() && settings.webBookmarks.any { it.url.equals(activeLoadedUrl, ignoreCase = true) }
    }
    val langOption = remember(settings.webTranslationTargetLang) {
        SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull {
            it.code.equals(settings.webTranslationTargetLang, ignoreCase = true)
        } ?: SUPPORTED_TRANSLATION_LANGUAGES.first { it.code == "es" }
    }
    val isTranslatingNow = webHolder.activeTranslationCount.intValue > 0

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        // Chrome-Android Top Omnibox Bar (Spacious URL/Search Pill + Translation Pill + Stop/Reload)
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, kuro.border)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // Unified Chrome-style Omnibox Pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(kuro.bgInput)
                            .border(
                                1.dp,
                                when {
                                    blockedMainHost != null -> kuro.danger.copy(alpha = 0.65f)
                                    settings.webTranslationEnabled -> kuro.accent.copy(alpha = 0.6f)
                                    else -> kuro.border
                                },
                                RoundedCornerShape(22.dp)
                            )
                            .padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                blockedMainHost != null -> Icons.Default.GppBad
                                activeLoadedUrl.startsWith("https://") -> Icons.Default.Lock
                                currentUrl != null -> Icons.Default.Public
                                else -> Icons.Default.Search
                            },
                            contentDescription = "Estado de conexión",
                            tint = when {
                                blockedMainHost != null -> kuro.danger
                                activeLoadedUrl.startsWith("https://") -> kuro.success
                                else -> kuro.textMuted
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (omniboxText.isEmpty()) {
                                Text(
                                    text = s.webSearchPlaceholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = omniboxText,
                                onValueChange = { omniboxText = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = kuro.textPrimary),
                                cursorBrush = SolidColor(kuro.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitInput(omniboxText) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("web_omnibox_input")
                            )
                        }
                        if (settings.adGuardDnsEnabled) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(kuro.success.copy(alpha = 0.14f))
                                    .clickable { showToolsSheet = true }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "AdGuard DNS activo",
                                    tint = kuro.success,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        if (omniboxText.isNotEmpty()) {
                            IconButton(
                                onClick = { omniboxText = "" },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, "Limpiar barra", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    }

                    if (currentUrl != null) {
                        IconButton(
                            onClick = { if (isPageLoading) webView.stopLoading() else webView.reload() },
                            modifier = Modifier
                                .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(CircleShape)
                                .background(kuro.bgElevated)
                                .testTag("web_reload_stop_button")
                        ) {
                            Icon(
                                imageVector = if (isPageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = if (isPageLoading) "Detener carga" else "Recargar página",
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // Thin Chrome-like linear progress bar directly beneath top bar
                if (currentUrl != null && isPageLoading && loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                }
            }
        }

        // Compact Translator Status Strip (only visible when page translation is active or translating)
        AnimatedVisibility(visible = currentUrl != null && settings.webTranslationEnabled) {
            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.5.dp, kuro.accent.copy(alpha = 0.4f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    if (isTranslatingNow) {
                        CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    } else {
                        Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                    }
                    Text(
                        text = if (isTranslatingNow) "Traduciendo (${langOption.labelEs})..." else "Página traducida (${langOption.labelEs})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.bgCard)
                                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                .clickable { showInPageLangDropdown = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("web_inpage_lang_picker")
                        ) {
                            Text(
                                text = langOption.code.uppercase(),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showInPageLangDropdown,
                            onDismissRequest = { showInPageLangDropdown = false },
                            containerColor = kuro.bgCard
                        ) {
                            SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { opt ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (s.isEnglish) opt.labelEn else opt.labelEs,
                                            color = if (opt.code == langOption.code) kuro.accent else kuro.textPrimary,
                                            fontWeight = if (opt.code == langOption.code) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showInPageLangDropdown = false
                                        onUpdateSettings {
                                            it.copy(
                                                webTranslationTargetLang = opt.code,
                                                webTranslationEnabled = true
                                            )
                                        }
                                        applyInPageTranslationState(true, opt.code)
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        text = "Original",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(kuro.bgElevated)
                            .clickable {
                                onUpdateSettings { it.copy(webTranslationEnabled = false) }
                                applyInPageTranslationState(false, langOption.code)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Staged Manual Multi-Chapter Banners (when user builds chapter-by-chapter)
        if (stagedWebChaptersCount > 0) {
            Surface(
                color = kuro.accentSubtle,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.5.dp, kuro.accent.copy(alpha = 0.45f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    val pagesSuffix = if (stagedWebPagesCount > 0) " ($stagedWebPagesCount págs.)" else ""
                    Text(
                        text = "${stagedMangaTitle.ifBlank { "Manga Web" }} · $stagedWebChaptersCount cap.$pagesSuffix",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onDiscardStagedManga,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                        ) {
                            Text(if (s.isEnglish) "Discard" else "Descartar", style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                        }
                        Button(
                            onClick = onOpenStagedMangaReview,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .testTag("web_finalize_staged_manga_button")
                        ) {
                            Text(if (s.isEnglish) "Review & Finish" else "Finalizar manga", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        if (stagedNovelChaptersCount > 0) {
            Surface(
                color = kuro.bgCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.5.dp, kuro.accent.copy(alpha = 0.45f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${stagedNovelTitle.ifBlank { "Novela Web" }} · $stagedNovelChaptersCount cap. EPUB",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onDiscardStagedNovel,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(if (s.isEnglish) "Discard" else "Descartar", style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                        }
                        Button(
                            onClick = { onFinalizeStagedNovel(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("web_finalize_staged_novel_button")
                        ) {
                            Text(if (s.isEnglish) "Build EPUB" else "Crear EPUB", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Main Content: Chrome Start Portal OR Live Multi-Tab WebView
        if (currentUrl == null) {
            WebStartPortal(
                settings = settings,
                adGuardBlockedCount = adGuardBlockedCount,
                activeBackgroundTasksCount = activeBackgroundTasksCount,
                stagedWebChaptersCount = stagedWebChaptersCount,
                stagedWebPagesCount = stagedWebPagesCount,
                stagedMangaTitle = stagedMangaTitle,
                onOpenStagedMangaReview = onOpenStagedMangaReview,
                onDiscardStagedManga = onDiscardStagedManga,
                onSearchSubmit = { submitInput(it) },
                onSelectEngine = { eng -> onUpdateSettings { it.copy(webSearchEngine = eng) } },
                onToggleAdGuard = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
                onOpenBackgroundTasks = onOpenBackgroundTasks,
                onAddBookmark = { title, url -> onToggleBookmark(title, url) },
                onAddBookmarkWithFolder = onAddBookmarkWithFolder,
                onEditBookmark = onEditBookmark,
                onBatchAssignBookmarkFolder = onBatchAssignBookmarkFolder,
                onBatchDeleteBookmarks = onBatchDeleteBookmarks,
                onRemoveBookmarkById = onDeleteBookmarkById,
                onDeleteHistoryItem = onDeleteHistoryItem,
                onClearHistory = onClearHistory,
                onSaveOrUpdatePage = onSaveOrUpdatePage,
                onDeleteSavedPage = onDeleteSavedPage,
                onMoveSavedPage = onMoveSavedPage,
                onOpenAutoMangaPipeline = onOpenAutoMangaPipeline,
                onOpenAutoNovelPipeline = onOpenAutoNovelPipeline,
                modifier = Modifier.weight(1f)
            )
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }
                val maxH = with(density) { maxHeight.toPx() }
                var fabOffsetX by remember { mutableFloatStateOf(0f) }
                var fabOffsetY by remember { mutableFloatStateOf(0f) }

                androidx.compose.runtime.key(activeWebTabId) {
                    AndroidView(
                        factory = {
                            (webView.parent as? ViewGroup)?.removeView(webView)
                            webView
                        },
                        update = { view ->
                            if (view !== webView) {
                                (webView.parent as? ViewGroup)?.removeView(webView)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                val blocked = blockedMainHost
                if (blocked != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(kuro.bgBase.copy(alpha = 0.96f))
                            .padding(24.dp)
                    ) {
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.danger.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(22.dp)
                            ) {
                                Icon(Icons.Default.Shield, null, tint = kuro.danger, modifier = Modifier.size(44.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(s.adGuardSiteBlockedTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary, textAlign = TextAlign.Center)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(blocked, fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelMedium, color = kuro.danger)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(s.adGuardSiteBlockedDesc, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, textAlign = TextAlign.Center)
                                Spacer(modifier = Modifier.height(18.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            blockedMainHost = null
                                            if (webView.canGoBack()) webView.goBack() else onOpenUrl(null)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (s.isEnglish) "Go back" else "Volver", color = kuro.textPrimary)
                                    }
                                    Button(
                                        onClick = {
                                            allowOnceHost = blocked
                                            blockedMainHost = null
                                            webView.reload()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (s.isEnglish) "Allow once" else "Permitir")
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact Live Manga Auto-Pilot Floating HUD
                if (autoPilotState.isActive) {
                    val activeCh = autoPilotState.queue.getOrNull(autoPilotState.currentIndex)
                    val prog = ((autoPilotState.currentIndex + 1).toFloat() / autoPilotState.queue.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val isErrorStep = autoPilotState.step == MangaAutoPilotStep.ERROR
                    Surface(
                        color = kuro.bgCard.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .border(
                                1.2.dp,
                                if (isErrorStep) kuro.danger.copy(alpha = 0.8f) else kuro.accent.copy(alpha = 0.7f),
                                RoundedCornerShape(18.dp)
                            )
                            .testTag("web_manga_autopilot_hud")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    null,
                                    tint = if (isErrorStep) kuro.danger else kuro.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Piloto automático · ${autoPilotState.seriesTitle}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val unitLabel = if (autoPilotState.targetType == CrawlTargetType.NOVEL) "palabras" else "págs."
                                    val stepPrefix = if (autoPilotState.step != MangaAutoPilotStep.IDLE) "[${autoPilotState.step.labelEs}] " else ""
                                    Text(
                                        text = stepPrefix + autoPilotState.statusText.ifBlank {
                                            "Cap. ${autoPilotState.currentIndex + 1}/${autoPilotState.queue.size} · ${autoPilotState.extractedPagesTotal} $unitLabel"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isErrorStep) kuro.danger else kuro.accent,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${autoPilotState.currentIndex + 1}/${autoPilotState.queue.size}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    if (autoPilotState.failedChapters.isNotEmpty()) {
                                        Text(
                                            text = "${autoPilotState.failedChapters.size} fallido(s)",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.warning
                                        )
                                    }
                                }
                            }
                            LinearProgressIndicator(
                                progress = { prog },
                                color = if (isErrorStep) kuro.danger else kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            if (activeCh != null) {
                                Text(
                                    text = "${activeCh.title} · ${activeCh.url}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isErrorStep && !autoPilotState.lastErrorMessage.isNullOrBlank()) {
                                Text(
                                    text = autoPilotState.lastErrorMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.danger,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isErrorStep) {
                                    Button(
                                        onClick = onRetryAutoPilotChapter,
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 40.dp)
                                            .testTag("autopilot_retry_btn")
                                    ) {
                                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reintentar", maxLines = 1)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = onTogglePauseAutoPilot,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 40.dp)
                                            .testTag("autopilot_pause_btn")
                                    ) {
                                        Icon(
                                            imageVector = if (autoPilotState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                            contentDescription = null,
                                            tint = kuro.textPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (autoPilotState.isPaused) "Seguir" else "Pausar", maxLines = 1, color = kuro.textPrimary)
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSkipAutoPilotChapter,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                        .testTag("autopilot_skip_btn")
                                ) {
                                    Icon(Icons.Default.SkipNext, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Omitir", maxLines = 1, color = kuro.textPrimary)
                                }
                                if (stagedWebChaptersCount > 0 && autoPilotState.targetType == CrawlTargetType.MANGA) {
                                    OutlinedButton(
                                        onClick = onFinishAutoPilotToReview,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .testTag("autopilot_finish_review_btn")
                                    ) {
                                        Text("Revisar ($stagedWebChaptersCount)", maxLines = 1, color = kuro.accent)
                                    }
                                }
                                IconButton(
                                    onClick = onCancelAutoPilot,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("autopilot_cancel_btn")
                                ) {
                                    Icon(Icons.Default.Close, "Detener piloto", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Compact Draggable Floating Capture Action Pill
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 18.dp)
                        .offset { IntOffset(fabOffsetX.roundToInt(), fabOffsetY.roundToInt()) }
                ) {
                    Box(
                        modifier = Modifier
                            .pointerInput(maxW, maxH) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    fabOffsetX = (fabOffsetX + dragAmount.x).coerceIn(-(maxW * 0.65f), 20f)
                                    fabOffsetY = (fabOffsetY + dragAmount.y).coerceIn(-(maxH * 0.75f), 20f)
                                }
                            }
                            .shadow(10.dp, RoundedCornerShape(20.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (isScanning) {
                                    Brush.linearGradient(listOf(kuro.danger, kuro.accent))
                                } else {
                                    Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                                }
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                            .clickable {
                                if (isScanning) {
                                    activeCaptureJob?.cancel()
                                    activeCaptureJob = null
                                    isScanning = false
                                    extractionProgressText = null
                                    onShowMessage("Escaneo cancelado")
                                } else {
                                    showCaptureMenu = true
                                }
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("web_floating_capture_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                pilotChapterPlusOneText != null -> {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                                isScanning -> {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                }
                                else -> {
                                    Icon(Icons.Default.Collections, contentDescription = s.capturePageBtn, tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                            Text(
                                text = when {
                                    pilotChapterPlusOneText != null -> pilotChapterPlusOneText!!
                                    isScanning -> extractionProgressText ?: s.captureScanning
                                    else -> s.capturePageBtn
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            if (isScanning) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancelar escaneo",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = showCaptureMenu,
                        onDismissRequest = { showCaptureMenu = false },
                        containerColor = kuro.bgCard
                    ) {
                        DropdownMenuItem(
                            text = { Text("Descargar vídeo de esta página", color = kuro.textPrimary, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.Default.VideoLibrary, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                val currentPageUrl = webView.url ?: activeLoadedUrl
                                val currentPageTitle = webView.title?.takeIf { it.isNotBlank() } ?: pageTitle
                                val cookies = runCatching {
                                    CookieManager.getInstance().getCookie(currentPageUrl).orEmpty()
                                }.getOrDefault("")
                                val ua = webView.settings.userAgentString.orEmpty()
                                val sniffed = webHolder.getSniffedVideos(activeWebTabId)
                                webView.evaluateJavascript(WebPageVideoScanner.VIDEO_SCANNER_JS) { raw ->
                                    ioScope.launch {
                                        val parsed = WebPageVideoScanner.parseScannedVideosJson(
                                            rawEvalResult = raw,
                                            pageUrl = currentPageUrl,
                                            pageTitle = currentPageTitle,
                                            sniffedStreams = sniffed,
                                            cookies = cookies,
                                            userAgent = ua
                                        )
                                        val expanded = WebPageVideoScanner.expandHlsVariants(
                                            items = parsed,
                                            referer = currentPageUrl,
                                            userAgent = ua,
                                            cookies = cookies
                                        )
                                        withContext(Dispatchers.Main) {
                                            isScanning = false
                                            onVideosCaptured(currentPageUrl, currentPageTitle, expanded)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_video")
                        )
                        val highlightMangaCapture = autoPilotState.isActive &&
                            !autoPilotState.isPaused &&
                            autoPilotState.targetType == CrawlTargetType.MANGA
                        val highlightNovelCapture = autoPilotState.isActive &&
                            !autoPilotState.isPaused &&
                            autoPilotState.targetType == CrawlTargetType.NOVEL
                        val captureMangaImagesAction: () -> Unit = {
                            showCaptureMenu = false
                            isScanning = true
                            extractionProgressText = "Escaneando imágenes…"
                            val capturedPageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl
                            val capturedPageTitle = webView.title?.takeIf { it.isNotBlank() } ?: pageTitle
                            val useAutoScroll = settings.webCaptureAutoScrollEnabled
                            activeCaptureJob?.cancel()
                            activeCaptureJob = ioScope.launch {
                                try {
                                    val draft = scanWebViewImagesWithHydration(
                                        webView = webView,
                                        webHolder = webHolder,
                                        fallbackUrl = capturedPageUrl,
                                        fallbackTitle = capturedPageTitle,
                                        autoScrollEnabled = useAutoScroll,
                                        adGuardEnabled = settings.adGuardDnsEnabled,
                                        onProgress = { done, total ->
                                            extractionProgressText = if (total > 0) {
                                                "Resolviendo $done/$total…"
                                            } else {
                                                "Escaneando…"
                                            }
                                        }
                                    )
                                    withContext(Dispatchers.Main) {
                                        isScanning = false
                                        extractionProgressText = null
                                        activeCaptureJob = null
                                        if (draft == null || draft.images.isEmpty()) {
                                            onShowMessage(s.captureNoImages)
                                        } else {
                                            onImagesCaptured(draft)
                                        }
                                    }
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    withContext(Dispatchers.Main) {
                                        isScanning = false
                                        extractionProgressText = null
                                        activeCaptureJob = null
                                    }
                                    throw ce
                                } catch (e: Throwable) {
                                    withContext(Dispatchers.Main) {
                                        isScanning = false
                                        extractionProgressText = null
                                        activeCaptureJob = null
                                        onShowMessage(e.message ?: s.captureNoImages)
                                    }
                                }
                            }
                        }
                        SideEffect {
                            captureMangaMenuActionRef.value = captureMangaImagesAction
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Capturar Imágenes (Manga)",
                                    color = if (highlightMangaCapture) kuro.accent else kuro.textPrimary,
                                    fontWeight = if (highlightMangaCapture) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Collections, null, tint = kuro.accent) },
                            onClick = captureMangaImagesAction,
                            modifier = Modifier
                                .let { if (highlightMangaCapture) it.background(kuro.accentSubtle.copy(alpha = 0.65f)) else it }
                                .testTag("capture_mode_images")
                        )
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Auto-desplazar página",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = if (settings.webCaptureAutoScrollEnabled) "Activado al capturar" else "Desactivado (no mueve)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                    Switch(
                                        checked = settings.webCaptureAutoScrollEnabled,
                                        onCheckedChange = null,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = kuro.accent
                                        )
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.ArrowDownward,
                                    contentDescription = "Auto-desplazar página al capturar",
                                    tint = if (settings.webCaptureAutoScrollEnabled) kuro.accent else kuro.textMuted
                                )
                            },
                            onClick = {
                                onUpdateSettings { cur ->
                                    cur.copy(webCaptureAutoScrollEnabled = !cur.webCaptureAutoScrollEnabled)
                                }
                            },
                            modifier = Modifier.testTag("capture_toggle_autoscroll")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Capturar Novela / Libro (EPUB)",
                                    color = if (highlightNovelCapture) kuro.accent else kuro.textPrimary,
                                    fontWeight = if (highlightNovelCapture) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.accentSecondary) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                captureNovelAfterSettlingTranslation { draft ->
                                    isScanning = false
                                    if (draft == null) {
                                        onShowMessage("No se pudo extraer texto legible de esta página")
                                    } else {
                                        onNovelCaptured(draft)
                                    }
                                }
                            },
                            modifier = Modifier
                                .let { if (highlightNovelCapture) it.background(kuro.accentSubtle.copy(alpha = 0.65f)) else it }
                                .testTag("capture_mode_novel")
                        )
                        DropdownMenuItem(
                            text = { Text("Extraer y Editar Texto Largo", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.EditNote, null, tint = kuro.accentSecondary) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                captureNovelAfterSettlingTranslation { draft ->
                                    isScanning = false
                                    if (draft == null || (draft.chapters.isEmpty() && !draft.isProtectedOrLocked)) {
                                        onShowMessage("No se pudo extraer texto legible de esta página")
                                    } else if (draft.isProtectedOrLocked) {
                                        onNovelCaptured(draft)
                                    } else {
                                        onOpenNovelInTextEditor(draft)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_text_editor")
                        )
                        DropdownMenuItem(
                            text = { Text("Traducir Texto y Guardar", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.Translate, null, tint = kuro.success) },
                            onClick = {
                                showCaptureMenu = false
                                showTranslateLangPicker = true
                            },
                            modifier = Modifier.testTag("capture_mode_translate")
                        )
                        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            DropdownMenuItem(
                                text = { Text("Manga por enlace (Auto por capítulos)", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Default.Collections, null, tint = kuro.accent) },
                                onClick = {
                                    showCaptureMenu = false
                                    val livePageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl
                                    onOpenAutoMangaPipeline(livePageUrl)
                                },
                                modifier = Modifier.testTag("capture_mode_auto_manga_pipeline")
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Novela por enlace (Auto EPUB + Traducción)", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.success) },
                            onClick = {
                                showCaptureMenu = false
                                onOpenAutoNovelPipeline(activeLoadedUrl)
                            },
                            modifier = Modifier.testTag("capture_mode_auto_novel_pipeline")
                        )
                        DropdownMenuItem(
                            text = { Text("Detectar capítulos de esta página (Auto)", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                webView.evaluateJavascript(WebSeriesCrawler.CHAPTER_DISCOVERY_JS) { raw ->
                                    isScanning = false
                                    val crawlDraft = WebSeriesCrawler.parseDiscoveredChaptersJson(raw, activeLoadedUrl, pageTitle)
                                    if (crawlDraft == null) {
                                        onShowMessage("No se pudo analizar la página actual")
                                    } else {
                                        onChaptersDiscovered(crawlDraft)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_auto_crawl")
                        )
                    }
                }
            }
        }

        // Chrome-Android Bottom Navigation Toolbar (Back / Forward / Home / [N] Tabs / ⋮ Menu)
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, kuro.border)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                IconButton(
                    enabled = currentUrl != null,
                    onClick = {
                        if (webView.canGoBack()) webView.goBack() else onOpenUrl(null)
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("web_bottom_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Atrás",
                        tint = if (currentUrl != null) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    enabled = currentUrl != null && canGoForward,
                    onClick = { webView.goForward() },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("web_bottom_forward_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Adelante",
                        tint = if (currentUrl != null && canGoForward) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = { onOpenUrl(null) },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("web_home_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        contentDescription = "Inicio Web",
                        tint = if (currentUrl == null) kuro.accent else kuro.textPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Chrome [N] Tab Switcher Square Badge
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showTabSwitcherSheet = true }
                        .testTag("web_tab_switcher_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(23.dp)
                            .border(1.8.dp, kuro.textPrimary, RoundedCornerShape(6.dp))
                    ) {
                        Text(
                            text = "${webTabs.size}",
                            fontFamily = KuroMonoFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                    }
                }

                // Chrome Overflow Menu (⋮)
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("web_chrome_overflow_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Opciones del navegador",
                            tint = kuro.textPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = kuro.bgCard
                    ) {
                        DropdownMenuItem(
                            text = { Text("Nueva pestaña", color = kuro.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Add, null, tint = kuro.accent) },
                            onClick = {
                                showOverflowMenu = false
                                onNewTab(null)
                            },
                            modifier = Modifier.testTag("menu_new_tab")
                        )
                        if (currentUrl != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (isBookmarked) "Quitar de marcadores" else "Añadir a marcadores",
                                        color = kuro.textPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (isBookmarked) Icons.Default.Star else Icons.Default.BookmarkBorder,
                                        null,
                                        tint = if (isBookmarked) kuro.accent else kuro.textSecondary
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleBookmark(pageTitle, activeLoadedUrl)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Guardar en páginas guardadas", color = kuro.textPrimary) },
                                leadingIcon = { Icon(Icons.Default.BookmarkAdd, null, tint = kuro.accentSecondary) },
                                onClick = {
                                    showOverflowMenu = false
                                    showSavePageDialog = true
                                },
                                modifier = Modifier.testTag("web_save_page_button")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (settings.webTranslationEnabled) "Traducir: Activado (${langOption.code.uppercase()})"
                                        else "Traducir página (${langOption.labelEs})",
                                        color = if (settings.webTranslationEnabled) kuro.accent else kuro.textPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Translate,
                                        null,
                                        tint = if (settings.webTranslationEnabled) kuro.accent else kuro.textSecondary
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    if (!settings.webTranslationEnabled) {
                                        showExternalTranslateConfirm = true
                                    } else {
                                        onUpdateSettings { it.copy(webTranslationEnabled = false) }
                                        applyInPageTranslationState(false, langOption.code)
                                    }
                                },
                                modifier = Modifier.testTag("web_inpage_translate_toggle")
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Herramientas Web y AdGuard (${if (settings.adGuardDnsEnabled) "ON" else "OFF"})",
                                    color = kuro.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (settings.adGuardDnsEnabled) Icons.Default.GppGood else Icons.Default.GppBad,
                                    null,
                                    tint = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                showToolsSheet = true
                            },
                            modifier = Modifier.testTag("web_adguard_shield_button")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (activeBackgroundTasksCount > 0) {
                                        "Descargas en 2do plano ($activeBackgroundTasksCount activas)"
                                    } else {
                                        "Descargas en segundo plano"
                                    },
                                    color = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.CloudDownload,
                                    null,
                                    tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                onOpenBackgroundTasks()
                            },
                            modifier = Modifier.testTag("menu_background_tasks")
                        )
                        DropdownMenuItem(
                            text = { Text("Inicio / Marcadores / Historial", color = kuro.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.History, null, tint = kuro.textSecondary) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenUrl(null)
                            }
                        )
                    }
                }
            }
        }
    }

    // Chrome-Style 2-Column Tab Overview Grid Sheet
    if (showTabSwitcherSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTabSwitcherSheet = false },
            sheetState = sheetState,
            containerColor = kuro.bgCard,
            dragHandle = null
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Tab, null, tint = kuro.accent)
                        Text(
                            text = "Pestañas (${webTabs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                    }
                    Button(
                        onClick = {
                            showTabSwitcherSheet = false
                            onNewTab(null)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("tab_switcher_new_tab")
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nueva pestaña", style = MaterialTheme.typography.labelMedium)
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    gridItems(webTabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeWebTabId
                        Surface(
                            color = if (isActive) kuro.accentSubtle else kuro.bgElevated,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isActive) 1.6.dp else 1.dp,
                                    color = if (isActive) kuro.accent else kuro.border,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    showTabSwitcherSheet = false
                                    onSwitchTab(tab.id)
                                }
                                .testTag("web_tab_card_${tab.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (tab.url == null) Icons.Default.Home else Icons.Default.Public,
                                            contentDescription = null,
                                            tint = if (isActive) kuro.accent else kuro.textMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = tab.title.ifBlank { "Nueva pestaña" },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onCloseTab(tab.id) },
                                        modifier = Modifier.sizeIn(minWidth = 34.dp, minHeight = 34.dp)
                                    ) {
                                        Icon(Icons.Default.Close, "Cerrar pestaña", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(74.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgBase)
                                        .border(0.5.dp, kuro.border, RoundedCornerShape(10.dp))
                                        .padding(8.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Text(
                                            text = tab.url?.removePrefix("https://")?.removePrefix("http://")?.substringBefore("/") ?: "kuro://inicio",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isActive) kuro.accent else kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = tab.url ?: "Portal rápido de búsqueda, marcadores e historial",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isActive || tab.isTranslated) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.accent.copy(alpha = 0.2f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text("Activa", style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                                            }
                                        }
                                        if (tab.isTranslated) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.infoAccent.copy(alpha = 0.18f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text("Traducida", style = MaterialTheme.typography.labelSmall, color = kuro.infoAccent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Organized Web Tools, AdGuard DNS & Session Sheet
    if (showToolsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showToolsSheet = false },
            sheetState = sheetState,
            containerColor = kuro.bgCard,
            dragHandle = null
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Shield, null, tint = kuro.success)
                        Text(s.adGuardTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    }
                    IconButton(onClick = { showToolsSheet = false }) {
                        Icon(Icons.Default.Close, "Cerrar herramientas", tint = kuro.textMuted)
                    }
                }
                Text(s.adGuardDesc, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Text(
                    text = "Alcance real: bloquea dominios de anuncios y rastreadores conocidos en peticiones y redirecciones dentro del navegador de Kuro. No sustituye un DNS del sistema operativo ni elimina banners HTML incrustados en el propio dominio del sitio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textMuted
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (settings.adGuardDnsEnabled) s.adGuardOn else s.adGuardOff,
                        style = MaterialTheme.typography.labelLarge,
                        color = kuro.textPrimary
                    )
                    Switch(
                        checked = settings.adGuardDnsEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.success),
                        modifier = Modifier.testTag("adguard_dns_switch")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = s.adGuardBlockPopups,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = settings.adGuardBlockPopups,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(adGuardBlockPopups = enabled) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "${s.adGuardBlockedSession}: $adGuardBlockedCount",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = s.clearLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.accent,
                        modifier = Modifier.clickable { onResetBlocked() }
                    )
                }

                HorizontalDivider(color = kuro.border)

                OutlinedButton(
                    onClick = {
                        showToolsSheet = false
                        showClearCookiesConfirm = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_clear_cookies_button")
                ) {
                    Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Borrar cookies, caché y sesión web", color = kuro.danger)
                }
            }
        }
    }

    if (showExternalTranslateConfirm) {
        AlertDialog(
            onDismissRequest = { showExternalTranslateConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("Traducción en página (servicio externo)", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Los fragmentos de texto visibles de la página se enviarán al servicio de Google Translate para traducirse al idioma destino (${langOption.labelEs}). ¿Deseas activar la traducción en esta página?",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExternalTranslateConfirm = false
                        onUpdateSettings { it.copy(webTranslationEnabled = true) }
                        applyInPageTranslationState(true, langOption.code)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) {
                    Text("Activar traducción")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExternalTranslateConfirm = false }) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        )
    }

    if (showClearCookiesConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCookiesConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Borrar cookies y caché web?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se cerrarán las sesiones web activas y se eliminará la caché del navegador integrado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCookiesConfirm = false
                        runCatching {
                            CookieManager.getInstance().removeAllCookies(null)
                            WebStorage.getInstance().deleteAllData()
                        }
                        onClearWebCookies()
                        if (currentUrl != null) webView.reload()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(onClick = { showClearCookiesConfirm = false }) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        )
    }

    if (showSavePageDialog && activeLoadedUrl.isNotBlank()) {
        SaveOrEditWebPageDialog(
            initialTitle = pageTitle.ifBlank { activeLoadedUrl },
            initialUrl = activeLoadedUrl,
            initialCategory = "General",
            initialNotes = "",
            isEditing = false,
            onConfirm = { t, u, c, n ->
                onSaveOrUpdatePage(null, t, u, c, n)
                showSavePageDialog = false
            },
            onDismiss = { showSavePageDialog = false }
        )
    }

    if (showTranslateLangPicker) {
        AlertDialog(
            onDismissRequest = { showTranslateLangPicker = false },
            containerColor = kuro.bgCard,
            title = {
                Text("Traducir texto de la página a:", color = kuro.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Extrae el texto completo, lo traduce por bloques (servicio externo Google Translate) y abre el editor para revisarlo antes de guardar el EPUB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.take(6).forEach { lang ->
                        OutlinedButton(
                            onClick = {
                                showTranslateLangPicker = false
                                isScanning = true
                                webView.evaluateJavascript(WebNovelExtractor.NOVEL_PAGE_SCANNER_JS) { raw ->
                                    isScanning = false
                                    val draft = WebNovelExtractor.parseScannedNovelJson(raw, activeLoadedUrl, pageTitle)
                                    if (draft == null || draft.chapters.isEmpty()) {
                                        onShowMessage("No se encontró texto traducible en esta página.")
                                    } else if (draft.isProtectedOrLocked) {
                                        onNovelCaptured(draft)
                                    } else {
                                        onTranslatePageToEditor(draft, "auto", lang.code)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (s.isEnglish) lang.labelEn else lang.labelEs, color = kuro.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTranslateLangPicker = false }) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        )
    }

    pendingExternalDownload?.let { dlReq ->
        ExternalWebDownloadDialog(
            request = dlReq,
            onImportIntoApp = onImportDownloadedFile,
            onShowMessage = showMessageState,
            onDismiss = {
                pendingExternalDownload = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun WebStartPortal(
    settings: AppSettings,
    adGuardBlockedCount: Int,
    activeBackgroundTasksCount: Int,
    stagedWebChaptersCount: Int = 0,
    stagedWebPagesCount: Int = 0,
    stagedMangaTitle: String = "",
    onOpenStagedMangaReview: () -> Unit = {},
    onDiscardStagedManga: () -> Unit = {},
    onSearchSubmit: (String) -> Unit,
    onSelectEngine: (String) -> Unit,
    onToggleAdGuard: (Boolean) -> Unit,
    onOpenBackgroundTasks: () -> Unit,
    onAddBookmark: (String, String) -> Unit,
    onAddBookmarkWithFolder: (String, String, String) -> Unit,
    onEditBookmark: (String, String, String, String) -> Unit,
    onBatchAssignBookmarkFolder: (Set<String>, String) -> Unit,
    onBatchDeleteBookmarks: (Set<String>) -> Unit,
    onRemoveBookmarkById: (String) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onSaveOrUpdatePage: (id: String?, title: String, url: String, category: String, notes: String) -> Unit,
    onDeleteSavedPage: (String) -> Unit,
    onMoveSavedPage: (String, Int) -> Unit,
    onOpenAutoMangaPipeline: (String) -> Unit = {},
    onOpenAutoNovelPipeline: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var query by remember { mutableStateOf("") }

    var bookmarksExpanded by remember { mutableStateOf(true) }
    var savedPagesExpanded by remember { mutableStateOf(false) }
    var historyExpanded by remember { mutableStateOf(false) }
    var selectedCategoryFilter by remember { mutableStateOf("Todas") }
    var selectedBookmarkFolder by remember { mutableStateOf("Todas") }
    var bookmarkSelectionMode by remember { mutableStateOf(false) }
    var selectedBookmarkIds by remember { mutableStateOf(emptySet<String>()) }
    var showMoveBookmarkFolderDialog by remember { mutableStateOf(false) }
    var singleMoveBookmarkTarget by remember { mutableStateOf<WebBookmark?>(null) }

    var deleteBookmarkTarget by remember { mutableStateOf<WebBookmark?>(null) }
    var showBatchDeleteBookmarksConfirm by remember { mutableStateOf(false) }
    var deleteSavedPageTarget by remember { mutableStateOf<SavedWebPage?>(null) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var deleteHistoryTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    var editingSavedPage by remember { mutableStateOf<SavedWebPage?>(null) }
    var showCreateSavedPage by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<WebBookmark?>(null) }
    var showAddBookmark by remember { mutableStateOf(false) }

    val bookmarkFolders = remember(settings.webBookmarks) {
        listOf("Todas") + settings.webBookmarks.map { it.folder.ifBlank { "General" } }.distinct().sorted()
    }
    val filteredBookmarks = remember(settings.webBookmarks, selectedBookmarkFolder) {
        if (selectedBookmarkFolder == "Todas") settings.webBookmarks
        else settings.webBookmarks.filter { it.folder.ifBlank { "General" }.equals(selectedBookmarkFolder, ignoreCase = true) }
    }

    val savedCategories = remember(settings.savedWebPages) {
        listOf("Todas") + settings.savedWebPages.map { it.category.ifBlank { "General" } }.distinct().sorted()
    }
    val filteredSavedPages = remember(settings.savedWebPages, selectedCategoryFilter) {
        if (selectedCategoryFilter == "Todas") settings.savedWebPages
        else settings.savedWebPages.filter { it.category.equals(selectedCategoryFilter, ignoreCase = true) }
    }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    Box(contentAlignment = Alignment.TopCenter, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
        ) {
            // Chrome-inspired Clean Search Card
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .background(Brush.linearGradient(listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent)))
                            .padding(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.accentSubtle)
                            ) {
                                Icon(Icons.Default.TravelExplore, null, tint = kuro.accent, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.webStartTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                Text(s.webStartSubtitle, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(kuro.bgInput)
                                .border(1.dp, kuro.border, RoundedCornerShape(24.dp))
                                .padding(horizontal = 14.dp)
                        ) {
                            Icon(Icons.Default.Search, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(s.webSearchPlaceholder, style = MaterialTheme.typography.bodyMedium, color = kuro.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = kuro.textPrimary),
                                    cursorBrush = SolidColor(kuro.accent),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit(query) }),
                                    modifier = Modifier.fillMaxWidth().testTag("web_portal_search_input")
                                )
                            }
                            if (query.isNotBlank()) {
                                Button(
                                    onClick = { onSearchSubmit(query) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text(if (s.isEnglish) "Go" else "Ir", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("duckduckgo" to "DuckDuckGo", "google" to "Google").forEach { (id, label) ->
                                val sel = settings.webSearchEngine == id
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                        .clickable { onSelectEngine(id) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary, maxLines = 1, softWrap = false)
                                }
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.16f) else kuro.bgElevated)
                                    .border(1.dp, if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.55f) else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onToggleAdGuard(!settings.adGuardDnsEnabled) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.Shield, null, tint = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = if (settings.adGuardDnsEnabled) "AdGuard ($adGuardBlockedCount)" else s.adGuardOff,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (activeBackgroundTasksCount > 0) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (activeBackgroundTasksCount > 0) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onOpenBackgroundTasks() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("portal_background_tasks_chip")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.CloudDownload, null, tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = if (activeBackgroundTasksCount > 0) "Tareas ($activeBackgroundTasksCount)" else "Procesos",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        val prefillUrl = query.trim().takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty()
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                                Button(
                                    onClick = { onOpenAutoMangaPipeline(prefillUrl) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .testTag("portal_auto_manga_pipeline_button")
                                ) {
                                    Icon(Icons.Default.Collections, null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            text = "Manga por URL",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Elegir capítulos",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenAutoNovelPipeline(prefillUrl) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("portal_auto_novel_pipeline_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.infoAccent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = "Novela por URL",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "EPUB + Traducción",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (stagedWebChaptersCount > 0) {
                item {
                    Surface(
                        color = kuro.accentSubtle.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.2.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                            .testTag("portal_resume_manual_manga_card")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(kuro.accent)
                                ) {
                                    Icon(Icons.Default.Collections, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Manga manual guardado: ${stagedMangaTitle.ifBlank { "Sin título" }}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$stagedWebChaptersCount capítulo(s) · $stagedWebPagesCount páginas listas para continuar o guardar",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = onDiscardStagedManga,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("portal_discard_manual_manga_btn")
                                ) {
                                    Text("Descartar", color = kuro.danger, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = onOpenStagedMangaReview,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("portal_resume_manual_manga_btn")
                                ) {
                                    Text("Reanudar / Guardar Manga", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            // Section 1: Independent Bookmarks (3-Dot Menu, Multi-Select, Protected Defaults, Delete Confirmation)
            item {
                CollapsibleWebSectionCard(
                    title = "Marcadores y Favoritos (${settings.webBookmarks.size})",
                    subtitle = "Carpetas, menú de acciones y selección múltiple",
                    icon = Icons.Default.Star,
                    expanded = bookmarksExpanded,
                    onToggle = { bookmarksExpanded = !bookmarksExpanded },
                    headerAction = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    bookmarkSelectionMode = !bookmarkSelectionMode
                                    if (!bookmarkSelectionMode) selectedBookmarkIds = emptySet()
                                },
                                modifier = Modifier.size(48.dp).testTag("web_bookmarks_multiselect_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Checklist,
                                    contentDescription = "Selección múltiple",
                                    tint = if (bookmarkSelectionMode) kuro.accent else kuro.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { showAddBookmark = true },
                                modifier = Modifier.size(48.dp).testTag("web_add_bookmark_button")
                            ) {
                                Icon(Icons.Default.Add, "Añadir marcador", tint = kuro.accent, modifier = Modifier.size(21.dp))
                            }
                        }
                    },
                    modifier = Modifier.testTag("web_section_bookmarks")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Folder Filter Chips
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            bookmarkFolders.forEach { folder ->
                                val sel = selectedBookmarkFolder == folder
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                        .clickable { selectedBookmarkFolder = folder }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (folder != "Todas") {
                                            Icon(Icons.Default.Folder, null, tint = if (sel) kuro.accent else kuro.textMuted, modifier = Modifier.size(13.dp))
                                        }
                                        Text(
                                            text = folder,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (sel) kuro.accent else kuro.textSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }

                        // Batch Action Strip in Multi-Select Mode
                        AnimatedVisibility(visible = bookmarkSelectionMode) {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${selectedBookmarkIds.size}/${filteredBookmarks.size}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accent
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                selectedBookmarkIds = if (selectedBookmarkIds.size == filteredBookmarks.size && filteredBookmarks.isNotEmpty()) {
                                                    emptySet()
                                                } else {
                                                    filteredBookmarks.map { it.id }.toSet()
                                                }
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.SelectAll, "Seleccionar todos", tint = kuro.textPrimary)
                                        }
                                        IconButton(
                                            enabled = selectedBookmarkIds.isNotEmpty(),
                                            onClick = { showMoveBookmarkFolderDialog = true },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.DriveFileMove, "Mover a carpeta", tint = kuro.accent)
                                        }
                                        val deletableCount = selectedBookmarkIds.count { !isProtectedDefaultBookmark(it) }
                                        IconButton(
                                            enabled = deletableCount > 0,
                                            onClick = { showBatchDeleteBookmarksConfirm = true },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                "Eliminar seleccionados",
                                                tint = if (deletableCount > 0) kuro.danger else kuro.textMuted
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                bookmarkSelectionMode = false
                                                selectedBookmarkIds = emptySet()
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Close, "Cerrar selección", tint = kuro.textMuted)
                                        }
                                    }
                                }
                            }
                        }

                        // Spacious full-width cards with single 3-dot DropdownMenu
                        filteredBookmarks.forEach { bm ->
                            val isSelected = bm.id in selectedBookmarkIds
                            val isProtected = isProtectedDefaultBookmark(bm.id)
                            var menuOpen by remember(bm.id) { mutableStateOf(false) }

                            Surface(
                                color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.35f) else kuro.bgElevated,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) kuro.accent else kuro.border,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (bookmarkSelectionMode) {
                                                selectedBookmarkIds = if (isSelected) selectedBookmarkIds - bm.id else selectedBookmarkIds + bm.id
                                            } else {
                                                onSearchSubmit(bm.url)
                                            }
                                        },
                                        onLongClick = {
                                            bookmarkSelectionMode = true
                                            selectedBookmarkIds = selectedBookmarkIds + bm.id
                                        }
                                    )
                                    .testTag("web_bookmark_${bm.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(kuro.accentSubtle)
                                    ) {
                                        Icon(
                                            imageVector = if (bookmarkSelectionMode) {
                                                if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked
                                            } else if (isProtected) {
                                                Icons.Default.Star
                                            } else {
                                                Icons.Default.Public
                                            },
                                            contentDescription = null,
                                            tint = kuro.accent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = bm.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.bgCard)
                                                    .border(0.5.dp, kuro.border, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = bm.folder.ifBlank { "General" },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Text(
                                            text = bm.url.removePrefix("https://").removePrefix("http://"),
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!bookmarkSelectionMode) {
                                        Box {
                                            IconButton(
                                                onClick = { menuOpen = true },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("web_bookmark_menu_${bm.id}")
                                            ) {
                                                Icon(Icons.Default.MoreVert, "Opciones de ${bm.title}", tint = kuro.textMuted)
                                            }
                                            DropdownMenu(
                                                expanded = menuOpen,
                                                onDismissRequest = { menuOpen = false },
                                                containerColor = kuro.bgCard
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Abrir", color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.OpenInBrowser, null, tint = kuro.accent) },
                                                    onClick = { menuOpen = false; onSearchSubmit(bm.url) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Editar nombre", color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.textSecondary) },
                                                    onClick = { menuOpen = false; editingBookmark = bm }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Editar URL", color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Public, null, tint = kuro.textSecondary) },
                                                    onClick = { menuOpen = false; editingBookmark = bm }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Mover a carpeta", color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accentSecondary) },
                                                    onClick = { menuOpen = false; singleMoveBookmarkTarget = bm }
                                                )
                                                if (!isProtected) {
                                                    DropdownMenuItem(
                                                        text = { Text("Eliminar", color = kuro.danger) },
                                                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                                        onClick = {
                                                            menuOpen = false
                                                            deleteBookmarkTarget = bm
                                                        }
                                                    )
                                                } else {
                                                    DropdownMenuItem(
                                                        enabled = false,
                                                        text = { Text("Favorito predeterminado (protegido)", color = kuro.textMuted) },
                                                        leadingIcon = { Icon(Icons.Default.Lock, null, tint = kuro.textMuted) },
                                                        onClick = { menuOpen = false }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 2: Saved Pages (with clean 3-dot Menu instead of tiny inline icons)
            item {
                CollapsibleWebSectionCard(
                    title = "Páginas guardadas (${settings.savedWebPages.size})",
                    subtitle = "Organiza obras pendientes por categoría y edita sus enlaces",
                    icon = Icons.Default.Bookmark,
                    expanded = savedPagesExpanded,
                    onToggle = { savedPagesExpanded = !savedPagesExpanded },
                    headerAction = {
                        IconButton(
                            onClick = { showCreateSavedPage = true },
                            modifier = Modifier.size(48.dp).testTag("web_add_saved_page_button")
                        ) {
                            Icon(Icons.Default.Add, "Guardar página", tint = kuro.accentSecondary, modifier = Modifier.size(20.dp))
                        }
                    },
                    modifier = Modifier.testTag("web_section_saved_pages")
                ) {
                    if (settings.savedWebPages.isEmpty()) {
                        Text("Aún no tienes páginas guardadas.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                savedCategories.forEach { cat ->
                                    val sel = selectedCategoryFilter == cat
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                            .clickable { selectedCategoryFilter = cat }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(cat, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            filteredSavedPages.forEachIndexed { idx, page ->
                                var pageMenuOpen by remember(page.id) { mutableStateOf(false) }
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSearchSubmit(page.url) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(page.title, style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(kuro.accentSubtle).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                                    Text(page.category, style = MaterialTheme.typography.labelSmall, color = kuro.accent, maxLines = 1, softWrap = false)
                                                }
                                            }
                                            Text(page.url, fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (page.notes.isNotBlank()) {
                                                Text(page.notes, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        Box {
                                            IconButton(
                                                onClick = { pageMenuOpen = true },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.MoreVert, "Opciones de página guardada", tint = kuro.textMuted)
                                            }
                                            DropdownMenu(
                                                expanded = pageMenuOpen,
                                                onDismissRequest = { pageMenuOpen = false },
                                                containerColor = kuro.bgCard
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Abrir", color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.OpenInBrowser, null, tint = kuro.accent) },
                                                    onClick = { pageMenuOpen = false; onSearchSubmit(page.url) }
                                                )
                                                if (selectedCategoryFilter == "Todas" && idx > 0) {
                                                    DropdownMenuItem(
                                                        text = { Text("Mover arriba", color = kuro.textPrimary) },
                                                        leadingIcon = { Icon(Icons.Default.ArrowUpward, null, tint = kuro.textSecondary) },
                                                        onClick = { pageMenuOpen = false; onMoveSavedPage(page.id, -1) }
                                                    )
                                                }
                                                if (selectedCategoryFilter == "Todas" && idx < filteredSavedPages.lastIndex) {
                                                    DropdownMenuItem(
                                                        text = { Text("Mover abajo", color = kuro.textPrimary) },
                                                        leadingIcon = { Icon(Icons.Default.ArrowDownward, null, tint = kuro.textSecondary) },
                                                        onClick = { pageMenuOpen = false; onMoveSavedPage(page.id, 1) }
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text("Editar", color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.accentSecondary) },
                                                    onClick = { pageMenuOpen = false; editingSavedPage = page }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Eliminar", color = kuro.danger) },
                                                    leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                                    onClick = { pageMenuOpen = false; deleteSavedPageTarget = page }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 3: History
            item {
                CollapsibleWebSectionCard(
                    title = "Historial (${settings.webHistory.size})",
                    subtitle = "Páginas visitadas recientemente en el navegador",
                    icon = Icons.Default.History,
                    expanded = historyExpanded,
                    onToggle = { historyExpanded = !historyExpanded },
                    headerAction = {
                        if (settings.webHistory.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearHistoryConfirm = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("web_clear_history_button")
                            ) {
                                Text("Borrar todo", style = MaterialTheme.typography.labelSmall, color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                        }
                    },
                    modifier = Modifier.testTag("web_section_history")
                ) {
                    if (settings.webHistory.isEmpty()) {
                        Text("Tu historial web está vacío.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            settings.webHistory.take(30).forEach { hItem ->
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSearchSubmit(hItem.url) }
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(hItem.title, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "${dateFmt.format(Date(hItem.visitedAt))} · ${hItem.url}",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { deleteHistoryTarget = hItem.id to hItem.title }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Default.Close, "Eliminar del historial", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSavedPage || editingSavedPage != null) {
        val target = editingSavedPage
        SaveOrEditWebPageDialog(
            initialTitle = target?.title.orEmpty(),
            initialUrl = target?.url.orEmpty(),
            initialCategory = target?.category ?: "General",
            initialNotes = target?.notes.orEmpty(),
            isEditing = target != null,
            onConfirm = { t, u, c, n ->
                onSaveOrUpdatePage(target?.id, t, u, c, n)
                showCreateSavedPage = false
                editingSavedPage = null
            },
            onDismiss = {
                showCreateSavedPage = false
                editingSavedPage = null
            }
        )
    }

    if (showAddBookmark || editingBookmark != null) {
        val bm = editingBookmark
        BookmarkEditDialog(
            initialTitle = bm?.title.orEmpty(),
            initialUrl = bm?.url.orEmpty(),
            initialFolder = bm?.folder ?: "General",
            existingFolders = bookmarkFolders.filter { it != "Todas" },
            isEditing = bm != null,
            onConfirm = { t, u, folder ->
                if (bm != null) {
                    onEditBookmark(bm.id, t, u, folder)
                } else {
                    onAddBookmarkWithFolder(t, u, folder)
                }
                showAddBookmark = false
                editingBookmark = null
            },
            onDismiss = {
                showAddBookmark = false
                editingBookmark = null
            }
        )
    }

    if (showMoveBookmarkFolderDialog || singleMoveBookmarkTarget != null) {
        val targets = singleMoveBookmarkTarget?.let { setOf(it.id) } ?: selectedBookmarkIds
        BookmarkFolderPickerDialog(
            count = targets.size,
            existingFolders = bookmarkFolders.filter { it != "Todas" },
            onConfirm = { chosenFolder ->
                onBatchAssignBookmarkFolder(targets, chosenFolder)
                showMoveBookmarkFolderDialog = false
                singleMoveBookmarkTarget = null
                bookmarkSelectionMode = false
                selectedBookmarkIds = emptySet()
            },
            onDismiss = {
                showMoveBookmarkFolderDialog = false
                singleMoveBookmarkTarget = null
            }
        )
    }

    deleteBookmarkTarget?.let { bm ->
        AlertDialog(
            onDismissRequest = { deleteBookmarkTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar marcador?", color = kuro.textPrimary) },
            text = { Text("Se eliminará \"${bm.title}\" de tus marcadores web.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveBookmarkById(bm.id)
                        selectedBookmarkIds = selectedBookmarkIds - bm.id
                        deleteBookmarkTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteBookmarkTarget = null }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    if (showBatchDeleteBookmarksConfirm) {
        val deletableCount = selectedBookmarkIds.count { !isProtectedDefaultBookmark(it) }
        AlertDialog(
            onDismissRequest = { showBatchDeleteBookmarksConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar $deletableCount marcador(es)?", color = kuro.textPrimary) },
            text = { Text("Los favoritos predeterminados protegidos permanecerán intactos.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onBatchDeleteBookmarks(selectedBookmarkIds)
                        selectedBookmarkIds = emptySet()
                        bookmarkSelectionMode = false
                        showBatchDeleteBookmarksConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteBookmarksConfirm = false }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    deleteSavedPageTarget?.let { page ->
        AlertDialog(
            onDismissRequest = { deleteSavedPageTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar página guardada?", color = kuro.textPrimary) },
            text = { Text("Se eliminará \"${page.title}\" de tu lista de páginas guardadas.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSavedPage(page.id)
                        deleteSavedPageTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteSavedPageTarget = null }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Borrar todo el historial web?", color = kuro.textPrimary) },
            text = { Text("Esta acción vaciará el registro de páginas visitadas recientemente.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearHistoryConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Borrar todo") }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    deleteHistoryTarget?.let { (historyId, historyTitle) ->
        AlertDialog(
            onDismissRequest = { deleteHistoryTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar del historial?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Se quitará «$historyTitle» del historial web.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteHistoryItem(historyId)
                        deleteHistoryTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteHistoryTarget = null }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }
}

@Composable
private fun CollapsibleWebSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    headerAction: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(kuro.accentSubtle)
                ) {
                    Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                headerAction()
                IconButton(onClick = onToggle, modifier = Modifier.size(34.dp)) {
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Contraer" else "Desplegar", tint = kuro.textSecondary)
                }
            }
            AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SaveOrEditWebPageDialog(
    initialTitle: String,
    initialUrl: String,
    initialCategory: String,
    initialNotes: String,
    isEditing: Boolean,
    onConfirm: (title: String, url: String, category: String, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var category by remember { mutableStateOf(initialCategory.ifBlank { "General" }) }
    var notes by remember { mutableStateOf(initialNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Text(if (isEditing) "Editar página guardada" else "Guardar página web", color = kuro.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nombre / Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Dirección URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("General", "Manga", "Novelas", "Guías").forEach { preset ->
                        val sel = category.equals(preset, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                .clickable { category = preset }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(preset, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                        }
                    }
                }
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Categoría") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas (opcional)") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = url.isNotBlank(), onClick = { onConfirm(title, url, category, notes) }, colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textMuted) }
        }
    )
}

@Composable
private fun BookmarkEditDialog(
    initialTitle: String,
    initialUrl: String,
    initialFolder: String,
    existingFolders: List<String>,
    isEditing: Boolean,
    onConfirm: (title: String, url: String, folder: String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var folder by remember { mutableStateOf(initialFolder.ifBlank { "General" }) }
    val presets = remember(existingFolders) {
        (listOf("General", "Manga", "Novelas", "Descargas", "Lectura") + existingFolders).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Text(if (isEditing) "Editar marcador" else "Nuevo marcador", color = kuro.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    presets.forEach { preset ->
                        val sel = folder.equals(preset, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                .clickable { folder = preset }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(preset, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary, maxLines = 1, softWrap = false)
                        }
                    }
                }
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Carpeta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = url.isNotBlank(), onClick = { onConfirm(title, url, folder) }, colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textMuted) }
        }
    )
}

@Composable
private fun BookmarkFolderPickerDialog(
    count: Int,
    existingFolders: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var folder by remember { mutableStateOf("General") }
    val presets = remember(existingFolders) {
        (listOf("General", "Manga", "Novelas", "Descargas", "Favoritos") + existingFolders).distinct()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text("Mover $count marcador(es) a carpeta", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    presets.forEach { preset ->
                        val sel = folder.equals(preset, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                .clickable { folder = preset }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(preset, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                        }
                    }
                }
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("Nombre de carpeta") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = folder.isNotBlank(),
                onClick = { onConfirm(folder.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Mover") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textMuted) }
        }
    )
}

private data class ExternalWebDownloadRequest(
    val url: String? = null,
    val referer: String = "",
    val cookies: String = "",
    val userAgent: String = "",
    val initialFilename: String,
    val mimeType: String? = null,
    val contentLength: Long = -1L,
    val preCapturedFile: File? = null
)

private val DIRECT_DOWNLOAD_DOC_EXTS = setOf(
    "epub", "pdf", "docx", "doc", "odt", "fb2", "rtf",
    "cbz", "cbr", "cb7", "zip", "rar", "7z", "apk"
)

private fun isDirectDownloadDocumentUrl(rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (clean.contains("translate.googleusercontent.com/translate_f", ignoreCase = true)) {
        return true
    }
    if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
        return false
    }
    val path = runCatching { Uri.parse(clean).path.orEmpty() }.getOrDefault("")
    val ext = path.substringAfterLast('/', "").substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in DIRECT_DOWNLOAD_DOC_EXTS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExternalWebDownloadDialog(
    request: ExternalWebDownloadRequest,
    onImportIntoApp: suspend (file: File, displayFilename: String, mimeType: String?) -> Result<String>,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filenameText by remember(request) { mutableStateOf(request.initialFilename) }
    var destination by remember(request) { mutableStateOf(ExternalDownloadDestination.APP_AND_DEVICE) }
    var isDownloading by remember(request) { mutableStateOf(false) }
    var downloadedBytes by remember(request) { mutableLongStateOf(request.preCapturedFile?.length() ?: 0L) }
    var totalBytes by remember(request) { mutableLongStateOf(request.contentLength) }
    var capturedFile by remember(request) { mutableStateOf(request.preCapturedFile) }
    var resolvedMime by remember(request) { mutableStateOf(request.mimeType) }
    var appResultMsg by remember(request) { mutableStateOf<String?>(null) }
    var appRejectedReason by remember(request) { mutableStateOf<String?>(null) }
    var deviceResultMsg by remember(request) { mutableStateOf<String?>(null) }
    var errorMessage by remember(request) { mutableStateOf<String?>(null) }
    var isCompleted by remember(request) { mutableStateOf(false) }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val src = capturedFile ?: return@rememberLauncherForActivityResult
        if (destUri == null || !src.exists()) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                DeviceDownloadExporter.saveFileToSafUri(context, src, destUri)
            }.onSuccess {
                val msg = "Guardado en la carpeta elegida (${filenameText.ifBlank { request.initialFilename }})"
                deviceResultMsg = msg
                onShowMessage(msg)
            }.onFailure { err ->
                errorMessage = err.message ?: "No se pudo guardar en la ubicación elegida."
            }
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        return if (kb >= 1024.0) String.format(Locale.ROOT, "%.1f MB", kb / 1024.0)
        else String.format(Locale.ROOT, "%.0f KB", kb)
    }

    fun startDownload(targetDest: ExternalDownloadDestination) {
        if (isDownloading) return
        scope.launch {
            isDownloading = true
            errorMessage = null
            appResultMsg = null
            appRejectedReason = null
            deviceResultMsg = null
            isCompleted = false

            runCatching {
                var workingFile = capturedFile
                var finalName = DeviceDownloadExporter.sanitizeFilename(
                    filenameText.ifBlank { request.initialFilename },
                    fallback = "descarga_kuro"
                )
                var finalMime = resolvedMime

                if (workingFile == null || !workingFile.exists() || workingFile.length() == 0L) {
                    val srcUrl = request.url ?: error("No hay archivo ni URL válida para descargar.")
                    val dlDir = File(context.cacheDir, "kuro_web_downloads").apply { mkdirs() }
                    val targetTmp = File(dlDir, "web_dl_${System.currentTimeMillis()}.bin")
                    val streamed = DeviceDownloadExporter.streamHttpDownloadToFile(
                        urlStr = srcUrl,
                        destFile = targetTmp,
                        initialCookies = request.cookies,
                        userAgent = request.userAgent,
                        referer = request.referer,
                        onProgressBytes = { done, total ->
                            downloadedBytes = done
                            totalBytes = total
                        }
                    )
                    workingFile = streamed.file
                    finalMime = streamed.mimeType ?: finalMime
                    val serverExt = streamed.filename.substringAfterLast('.', "")
                    if (!finalName.contains('.') && serverExt.isNotBlank()) {
                        finalName = "$finalName.$serverExt"
                    }
                    finalName = DeviceDownloadExporter.resolveFilenameWithExtension(finalName, finalMime, workingFile)
                    capturedFile = workingFile
                    filenameText = finalName
                    resolvedMime = finalMime
                    downloadedBytes = workingFile.length()
                    totalBytes = workingFile.length()
                } else {
                    finalName = DeviceDownloadExporter.resolveFilenameWithExtension(finalName, finalMime, workingFile)
                    filenameText = finalName
                }

                val readyFile = workingFile ?: error("Archivo descargado no disponible.")

                if (targetDest == ExternalDownloadDestination.APP_ONLY ||
                    targetDest == ExternalDownloadDestination.APP_AND_DEVICE
                ) {
                    val impRes = onImportIntoApp(readyFile, finalName, finalMime)
                    if (impRes.isSuccess) {
                        appResultMsg = impRes.getOrNull() ?: "Guardado dentro de Kuro"
                    } else {
                        appRejectedReason = impRes.exceptionOrNull()?.message
                            ?: "Este documento no es legible dentro de Kuro, pero puedes guardarlo en el dispositivo."
                    }
                }

                if (targetDest == ExternalDownloadDestination.DEVICE_ONLY ||
                    targetDest == ExternalDownloadDestination.APP_AND_DEVICE
                ) {
                    val devRes = DeviceDownloadExporter.saveFileToDeviceDownloads(
                        context = context,
                        sourceFile = readyFile,
                        desiredFilename = finalName,
                        mimeType = finalMime
                    )
                    deviceResultMsg = "Dispositivo: ${devRes.displayLocation}"
                }

                isCompleted = appResultMsg != null || deviceResultMsg != null
                if (targetDest == ExternalDownloadDestination.APP_ONLY && appResultMsg != null) {
                    runCatching { readyFile.delete() }
                    capturedFile = null
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "Error al descargar el archivo externo."
            }
            isDownloading = false
        }
    }

    val detectedExtBadge = remember(filenameText, resolvedMime) {
        val ext = filenameText.substringAfterLast('.', "").uppercase(Locale.ROOT)
        if (ext.length in 2..5) ext
        else DeviceDownloadExporter.inferExtensionFromMime(resolvedMime)?.uppercase(Locale.ROOT) ?: "ARCHIVO"
    }

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) {
                if (isCompleted && appRejectedReason == null) {
                    runCatching { capturedFile?.delete() }
                }
                onDismiss()
            }
        },
        containerColor = kuro.bgCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CloudDownload, null, tint = kuro.accent)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Descarga externa", color = kuro.textPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (capturedFile != null) "Archivo capturado (${formatSize(capturedFile!!.length())})"
                        else "Descarga directa ilimitada",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(kuro.accentSubtle)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(detectedExtBadge, fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent, fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = filenameText,
                    onValueChange = { filenameText = it },
                    enabled = !isDownloading,
                    label = { Text("Nombre del archivo") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_dl_filename_input")
                )

                Text("¿Dónde guardar este archivo?", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExternalDownloadDestination.entries.forEach { dest ->
                        FilterChip(
                            selected = destination == dest,
                            enabled = !isDownloading,
                            onClick = { destination = dest },
                            label = { Text(dest.label, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("web_dl_dest_${dest.id}")
                        )
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                        }
                        Text(
                            text = buildString {
                                append("Descargando ")
                                append(formatSize(downloadedBytes).ifBlank { "..." })
                                if (totalBytes > 0L) append(" / ${formatSize(totalBytes)}")
                            },
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }

                appResultMsg?.let { msg ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = kuro.success)
                    }
                }

                deviceResultMsg?.let { msg ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = kuro.success)
                    }
                }

                appRejectedReason?.let { reason ->
                    Surface(
                        color = kuro.warning.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No compatible para leer en la app ($reason). El archivo está listo abajo para guardarlo en tu dispositivo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                errorMessage?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                }

                val readyFile = capturedFile
                if (!isDownloading && readyFile != null && readyFile.exists()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        DeviceDownloadExporter.saveFileToDeviceDownloads(
                                            context = context,
                                            sourceFile = readyFile,
                                            desiredFilename = filenameText.ifBlank { request.initialFilename },
                                            mimeType = resolvedMime
                                        )
                                    }.onSuccess { devRes ->
                                        val msg = "Guardado en ${devRes.displayLocation}"
                                        deviceResultMsg = msg
                                        onShowMessage(msg)
                                    }.onFailure { e ->
                                        errorMessage = e.message ?: "Error al guardar en Descargas."
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_dl_save_device_button")
                        ) {
                            Icon(Icons.Default.SaveAlt, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Descargas/Kuro", color = kuro.accent, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                safExportLauncher.launch(
                                    DeviceDownloadExporter.sanitizeFilename(filenameText.ifBlank { request.initialFilename })
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_dl_pick_folder_button")
                        ) {
                            Icon(Icons.Default.DriveFileMove, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Elegir carpeta", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isCompleted) {
                Button(
                    enabled = !isDownloading && filenameText.isNotBlank(),
                    onClick = { startDownload(destination) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("web_dl_confirm_button")
                ) {
                    Icon(
                        imageVector = if (errorMessage != null) Icons.Default.Refresh else Icons.Default.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (errorMessage != null) "Reintentar" else "Descargar")
                }
            } else {
                Button(
                    onClick = {
                        runCatching { capturedFile?.delete() }
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("web_dl_done_button")
                ) {
                    Text("Listo")
                }
            }
        },
        dismissButton = {
            if (!isCompleted) {
                TextButton(
                    enabled = !isDownloading,
                    onClick = {
                        runCatching { capturedFile?.delete() }
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        }
    )
}

private fun resolveUrlOrSearch(rawInput: String, searchEngine: String): String? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }
    val looksLikeDomain = !trimmed.contains(' ') && trimmed.contains('.') && !trimmed.startsWith(".") && !trimmed.endsWith(".")
    if (looksLikeDomain) {
        return "https://$trimmed"
    }
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    return if (searchEngine == "google") {
        "https://www.google.com/search?q=$encoded"
    } else {
        "https://duckduckgo.com/?q=$encoded"
    }
}

private suspend fun WebView.evalJsForPilot(script: String): String = withContext(Dispatchers.Main) {
    withTimeoutOrNull(4500L) {
        suspendCancellableCoroutine { cont ->
            evaluateJavascript(script) { value ->
                if (cont.isActive) cont.resume(value ?: "")
            }
        }
    } ?: ""
}

private fun unwrapScannedJsonPayload(raw: String): String {
    if (raw.isBlank() || raw == "null") return raw
    return runCatching {
        when (val tok = org.json.JSONTokener(raw).nextValue()) {
            is String -> tok
            is JSONObject -> tok.toString()
            else -> raw
        }
    }.getOrDefault(raw)
}

private suspend fun resolveBlobImagesIfNeeded(
    webView: WebView,
    webHolder: PersistentKuroWebHolder,
    rawEvalJson: String
): String {
    val unwrapped = unwrapScannedJsonPayload(rawEvalJson)
    if (!unwrapped.contains("blob:", ignoreCase = true)) return unwrapped
    val resolved = withTimeoutOrNull(12_000L) {
        suspendCancellableCoroutine<String> { cont ->
            webHolder.onManualBlobImagesResolved = { updatedJson ->
                webHolder.onManualBlobImagesResolved = null
                if (cont.isActive) cont.resume(updatedJson)
            }
            cont.invokeOnCancellation {
                webHolder.onManualBlobImagesResolved = null
            }
            val script = WebPageImageScanner.buildBlobResolverJs(unwrapped, "__kuroManualBlobBridge")
            webView.post {
                webView.evaluateJavascript(script, null)
            }
        }
    }
    webHolder.onManualBlobImagesResolved = null
    return resolved?.takeIf { it.isNotBlank() } ?: unwrapped
}

private suspend fun hydrateWebViewForImageScan(
    webView: WebView,
    performViewportScroll: Boolean,
    maxDecodeWaitMs: Long = 1000L
) {
    val hydrationRaw = webView.evalJsForPilot(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS)
    val hydrationJson = runCatching { JSONObject(unwrapScannedJsonPayload(hydrationRaw)) }.getOrNull()
    val origX = hydrationJson?.optInt("origX", 0) ?: 0
    val origY = hydrationJson?.optInt("origY", 0) ?: 0
    val maxH = hydrationJson?.optInt("maxH", 0) ?: 0
    val vh = hydrationJson?.optInt("vh", 800)?.coerceAtLeast(300) ?: 800
    val pending = hydrationJson?.optInt("pending", 0) ?: 0
    val unhydratedLazy = hydrationJson?.optInt("unhydratedLazy", 0) ?: 0
    val smallLoaded = hydrationJson?.optInt("smallLoaded", 0) ?: 0

    if (performViewportScroll && maxH > (vh * 1.15f)) {
        val stepPx = (vh * 0.72f).roundToInt().coerceAtLeast(360)
        val totalSteps = ((maxH - vh).coerceAtLeast(0) / stepPx + 1).coerceIn(3, 16)
        for (step in 1..totalSteps) {
            val frac = step.toFloat() / totalSteps.toFloat()
            val targetY = ((maxH - vh).coerceAtLeast(0) * frac).roundToInt()
            withContext(Dispatchers.Main) {
                webView.evaluateJavascript(
                    "(function(){ window.scrollTo($origX, $targetY); window.dispatchEvent(new Event('scroll')); })();",
                    null
                )
            }
            delay(115L)
            if (step == totalSteps / 2 || step == totalSteps) {
                webView.evalJsForPilot(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS)
            }
        }
        val decodeStart = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - decodeStart < maxDecodeWaitMs) {
            val probeRaw = webView.evalJsForPilot(WebPageImageScanner.PAGE_LAZY_PROBE_JS)
            val probeJson = runCatching { JSONObject(unwrapScannedJsonPayload(probeRaw)) }.getOrNull()
            val p = probeJson?.optInt("pending", 0) ?: 0
            val u = probeJson?.optInt("unhydratedLazy", 0) ?: 0
            if (p == 0 && u == 0) break
            if (u > 0) webView.evalJsForPilot(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS)
            delay(130L)
        }
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript("window.scrollTo($origX, $origY);", null)
        }
        delay(90L)
    } else if (pending > 0 || unhydratedLazy > 0 || smallLoaded > 0) {
        val decodeStart = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - decodeStart < maxDecodeWaitMs) {
            delay(130L)
            val probeRaw = webView.evalJsForPilot(WebPageImageScanner.PAGE_LAZY_PROBE_JS)
            val probeJson = runCatching { JSONObject(unwrapScannedJsonPayload(probeRaw)) }.getOrNull()
            val p = probeJson?.optInt("pending", 0) ?: 0
            val u = probeJson?.optInt("unhydratedLazy", 0) ?: 0
            if (p == 0 && u == 0) break
            if (u > 0) webView.evalJsForPilot(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS)
        }
    }
}

private suspend fun resolveDraftViewerLinksInvisibly(
    draft: WebCaptureDraft,
    webView: WebView,
    webHolder: PersistentKuroWebHolder,
    liveUrl: String,
    adGuardEnabled: Boolean,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
): WebCaptureDraft {
    val viewerUrls = draft.images
        .filter { img ->
            !img.viewerPageUrl.isNullOrBlank() &&
                !img.qualityReason.contains("ruido", ignoreCase = true) &&
                !img.qualityReason.contains("fuera del visor", ignoreCase = true) &&
                (img.highResUrl.isNullOrBlank() ||
                    WebPageImageScanner.isLikelyThumbnailUrl(img.highResUrl) ||
                    (img.highResUrl.equals(img.url, ignoreCase = true) && maxOf(img.width, img.height) < 480))
        }
        .mapNotNull { it.viewerPageUrl?.trim()?.takeIf { u -> u.isNotBlank() } }
        .distinct()
    if (viewerUrls.isEmpty()) return draft

    val total = viewerUrls.size
    onProgress(0, total)

    val appContext = withContext(Dispatchers.Main) { webView.context.applicationContext }
    val combinedMap = LinkedHashMap<String, WebPageImageScanner.ViewerLinkResolution>()

    // 1. Fast parallel OkHttp HTML resolution (up to 48 connections, zero WebView overhead)
    val fastMap = WebMangaCreator.resolveViewerPagesBatchFast(
        context = appContext,
        viewerUrls = viewerUrls,
        pageReferer = liveUrl,
        userAgent = draft.userAgent,
        cookies = draft.cookies,
        onProgress = { done, _ ->
            onProgress(done.coerceAtMost(total), total)
        }
    )
    fastMap.forEach { (vp, res) ->
        if (res.imageUrl.isNotBlank()) {
            combinedMap[vp] = WebPageImageScanner.ViewerLinkResolution(
                viewerPageUrl = vp,
                imageUrl = res.imageUrl,
                width = 0,
                height = 0,
                candidates = res.candidates,
                needsWebViewOpen = false
            )
        }
    }

    // 2. For any links blocked by Cloudflare/TLS or needing live WebView cookies, resolve via in-page JS (24 concurrent)
    val jsPendingUrls = viewerUrls.filter { it !in combinedMap }
    val remainingUrls = mutableListOf<String>()
    if (jsPendingUrls.isNotEmpty()) {
        val baseDone = combinedMap.size
        val urlsJson = JSONArray().apply { jsPendingUrls.forEach { put(it) } }.toString()
        val dynamicTimeoutMs = maxOf(45_000L, jsPendingUrls.size * 1_200L)
        val batchRaw = withTimeoutOrNull(dynamicTimeoutMs) {
            suspendCancellableCoroutine<String> { cont ->
                webHolder.onManualExtractionProgress = { done, _ ->
                    onProgress((baseDone + done).coerceAtMost(total), total)
                }
                webHolder.onManualBlobImagesResolved = { json ->
                    webHolder.onManualBlobImagesResolved = null
                    webHolder.onManualExtractionProgress = null
                    if (cont.isActive) cont.resume(json)
                }
                cont.invokeOnCancellation {
                    webHolder.onManualBlobImagesResolved = null
                    webHolder.onManualExtractionProgress = null
                }
                val js = WebPageImageScanner.buildViewerLinksBatchResolverJs(urlsJson, "__kuroManualBlobBridge")
                webView.post {
                    webView.evaluateJavascript(js, null)
                }
            }
        }
        webHolder.onManualBlobImagesResolved = null
        webHolder.onManualExtractionProgress = null

        val batchList = WebPageImageScanner.parseViewerLinksResolutionJson(batchRaw, liveUrl)
        val batchByNorm = batchList.associateBy {
            WebSeriesCrawler.normalizeChapterUrl(it.viewerPageUrl).ifBlank { it.viewerPageUrl }
        }
        for (vUrl in jsPendingUrls) {
            val key = WebSeriesCrawler.normalizeChapterUrl(vUrl).ifBlank { vUrl }
            val hit = batchByNorm[key] ?: batchList.firstOrNull { it.viewerPageUrl == vUrl }
            if (hit != null && !hit.needsWebViewOpen && hit.imageUrl.isNotBlank()) {
                combinedMap[vUrl] = hit
            } else {
                remainingUrls.add(vUrl)
            }
        }
    }

    // 3. Real hidden WebView fallback only for SPA/JS-rendered or challenge-protected links
    if (remainingUrls.isNotEmpty()) {
        val alreadyDone = combinedMap.size
        val hiddenMap = WebSeriesCrawler.resolveViewerPagesViaHiddenWebView(
            context = appContext,
            viewerUrls = remainingUrls,
            pageReferer = liveUrl,
            adGuardEnabled = adGuardEnabled,
            trySameOriginFetchFirst = false,
            onProgress = { d, _ ->
                onProgress((alreadyDone + d).coerceAtMost(total), total)
            }
        )
        hiddenMap.forEach { (vp, res) ->
            if (res.imageUrl.isNotBlank()) {
                combinedMap[vp] = WebPageImageScanner.ViewerLinkResolution(
                    viewerPageUrl = vp,
                    imageUrl = res.imageUrl,
                    width = res.width,
                    height = res.height,
                    candidates = res.candidates,
                    needsWebViewOpen = false
                )
            }
        }
    }

    if (combinedMap.isEmpty()) return draft
    val upgraded = WebPageImageScanner.applyViewerLinkResolutionsToDraft(draft, combinedMap)
    val freshCookies = runCatching {
        CookieManager.getInstance().getCookie(liveUrl).orEmpty()
    }.getOrDefault("")
    return if (freshCookies.isNotBlank()) upgraded.copy(cookies = freshCookies) else upgraded
}

private suspend fun scanWebViewImagesWithHydration(
    webView: WebView,
    webHolder: PersistentKuroWebHolder,
    fallbackUrl: String,
    fallbackTitle: String,
    autoScrollEnabled: Boolean = false,
    adGuardEnabled: Boolean = true,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
): WebCaptureDraft? {
    withContext(Dispatchers.IO) {
        HiddenWebViewHost.flushCookies()
    }
    hydrateWebViewForImageScan(
        webView = webView,
        performViewportScroll = autoScrollEnabled,
        maxDecodeWaitMs = if (autoScrollEnabled) 1250L else 950L
    )

    val liveUrl = withContext(Dispatchers.Main) {
        webView.url?.takeIf { it.isNotBlank() } ?: fallbackUrl
    }
    val liveTitle = withContext(Dispatchers.Main) {
        webView.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
    }
    val cookies = runCatching {
        CookieManager.getInstance().getCookie(liveUrl).orEmpty()
    }.getOrDefault("")

    val rawJson = webView.evalJsForPilot(WebPageImageScanner.PAGE_IMAGE_SCANNER_JS)
    val unwrapped = unwrapScannedJsonPayload(rawJson)
    if (unwrapped.isBlank() || unwrapped == "null") return null

    // Convert blob: URLs via WebView bridge if present, then invisibly resolve any viewerPageUrl links
    val finalJson = if (unwrapped.contains("blob:", ignoreCase = true)) {
        onProgress(0, 1)
        resolveBlobImagesIfNeeded(webView, webHolder, unwrapped)
    } else {
        unwrapped
    }
    val parsed = WebPageImageScanner.parseScannedImagesJson(finalJson, liveUrl, liveTitle, cookies)
        ?: return null
    return resolveDraftViewerLinksInvisibly(
        draft = parsed,
        webView = webView,
        webHolder = webHolder,
        liveUrl = liveUrl,
        adGuardEnabled = adGuardEnabled,
        onProgress = onProgress
    )
}
