package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Message
import android.os.SystemClock
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.Toast
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppSettings
import com.example.data.model.CrawlTargetType
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaAutoPilotState
import com.example.data.model.MangaAutoPilotStep
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedWebPage
import com.example.data.model.StagedWebChapter
import com.example.data.model.WebBookmark
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebHistoryItem
import com.example.data.model.WebNovelDraft
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.model.WebTabState
import com.example.data.model.isProtectedDefaultBookmark
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.BraveShieldsEngine
import com.example.data.web.DetectedWebVideoItem
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.DocumentWebTranslatorEngine
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.InPageWebTranslator
import com.example.data.web.InteractiveImageSelectionState
import com.example.data.web.InteractiveSelectedVideoItem
import com.example.data.web.InteractiveSelectionChapter
import com.example.data.web.InteractiveVideoSelectionState
import com.example.data.web.KuroWebTranslatorBridge
import com.example.data.web.SniffedVideoStream
import com.example.data.web.TelegramWebPhotoEngine
import com.example.data.web.TelegramWebVideoEngine
import com.example.data.web.UniversalPageVideoEngine
import com.example.data.web.WebBlobChunkAssembler
import com.example.data.web.WebInteractiveImageSelector
import com.example.data.web.WebInteractiveVideoSelector
import com.example.data.web.WebNovelExtractor
import com.example.data.web.WebPageVideoScanner
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.isKuroEnglish
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private val SNIFFED_IMAGE_EXT_REGEX = Regex("""\.(?:jpe?g|png|webp|avif|gif|bmp)(?:\?|$)""", RegexOption.IGNORE_CASE)

class PersistentKuroWebHolder(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val maxLiveTabs = 2
    private val tabPool = LinkedHashMap<String, WebView>(4, 0.75f, true)
    private val deadWebViews = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<WebView, Boolean>()))
    private val activePopupsCount = AtomicInteger(0)
    @Volatile var ioActiveLoadedUrl: String = ""
    @Volatile var ioAdGuardEnabled: Boolean = true
    @Volatile var ioBraveShieldsEnabled: Boolean = true
    @Volatile var ioBraveShieldsAggressive: Boolean = true
    @Volatile var ioBlockPopups: Boolean = true
    @Volatile var ioAllowOnceHost: String? = null
    @Volatile var ioActiveTabId: String = "tab_main"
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
    private val sniffedImagesByTab = ConcurrentHashMap<String, LinkedHashSet<String>>()
    var onBlobDownloadCaptured: ((file: File, filename: String, mimeType: String?) -> Unit)? = null
    var onBlobDownloadError: ((String) -> Unit)? = null
    var onManualBlobImagesResolved: ((String) -> Unit)? = null
    var onManualExtractionProgress: ((done: Int, total: Int) -> Unit)? = null
    var onInteractiveToggleImage: ((String) -> Unit)? = null
    var onInteractiveSelectAll: ((String) -> Unit)? = null
    var onInteractiveDeselectAll: (() -> Unit)? = null
    var onInteractiveDetectedCount: ((Int) -> Unit)? = null
    var onInteractiveAssetsPrepared: ((String) -> Unit)? = null
    var onInteractiveToggleVideo: ((String) -> Unit)? = null
    var onInteractiveSelectAllVideos: ((String) -> Unit)? = null
    var onInteractiveDeselectAllVideos: (() -> Unit)? = null
    var onInteractiveVideoDetectedCount: ((Int) -> Unit)? = null
    var onLongPressLink: ((url: String, type: Int) -> Unit)? = null
    var onLongPressLinkDetails: ((url: String, text: String, imgUrl: String, type: Int) -> Unit)? = null

    fun isWebViewDead(wv: WebView?): Boolean = wv == null || deadWebViews.contains(wv)

    private fun safeDestroyWebView(wv: WebView?) {
        if (wv == null) return
        if (!deadWebViews.add(wv)) return
        TelegramWebVideoEngine.unregisterWebView(wv)
        runCatching {
            wv.removeJavascriptInterface(InPageWebTranslator.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface("__kuroBrowserDl")
            wv.removeJavascriptInterface("__kuroManualBlobBridge")
            wv.removeJavascriptInterface(WebInteractiveImageSelector.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(WebInteractiveVideoSelector.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(TelegramWebVideoEngine.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(TelegramWebPhotoEngine.JS_BRIDGE_NAME)
        }
        runCatching { wv.webViewClient = WebViewClient() }
        runCatching { wv.webChromeClient = null }
        runCatching { wv.stopLoading() }
        runCatching { wv.onPause() }
        runCatching { wv.clearHistory() }
        runCatching { wv.removeAllViews() }
        runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
        runCatching { wv.destroy() }
    }

    fun tryAcquirePopupSlot(): Boolean {
        while (true) {
            val cur = activePopupsCount.get()
            if (cur >= 2) return false
            if (activePopupsCount.compareAndSet(cur, cur + 1)) return true
        }
    }

    fun releasePopupSlot() {
        val cur = activePopupsCount.decrementAndGet()
        if (cur < 0) activePopupsCount.set(0)
    }

    fun handleRenderProcessGone(tabId: String, deadView: WebView?) {
        val removed = tabPool.remove(tabId)
        if (activeWebView === deadView || activeWebView === removed) {
            activeWebView = null
        }
        sniffedVideosByTab.remove(tabId)
        sniffedImagesByTab.remove(tabId)
        safeDestroyWebView(deadView ?: removed)
        if (removed != null && removed !== deadView) {
            safeDestroyWebView(removed)
        }
    }

    fun trimMemory(aggressive: Boolean = false) {
        val current = activeWebView
        val toEvict = if (aggressive) {
            tabPool.entries.filter { it.value !== current }.map { it.key }
        } else {
            emptyList()
        }
        toEvict.forEach { key ->
            sniffedVideosByTab.remove(key)
            sniffedImagesByTab.remove(key)
            tabPool.remove(key)?.let { safeDestroyWebView(it) }
        }
        tabPool.values.forEach { wv ->
            if (!isWebViewDead(wv) && wv !== current) {
                runCatching { wv.clearCache(false) }
            }
        }
        if (aggressive) {
            manualBlobBuffers.clear()
            directExtractBuffers.clear()
        }
    }

    fun clearAllWebCaches(includeDiskFiles: Boolean = true) {
        chunkAssembler.cleanupAll()
        manualBlobBuffers.clear()
        directExtractBuffers.clear()
        tabPool.values.forEach { wv ->
            if (!isWebViewDead(wv)) {
                wv.post {
                    if (!isWebViewDead(wv)) {
                        runCatching { wv.clearCache(includeDiskFiles) }
                        runCatching { wv.clearFormData() }
                    }
                }
            }
        }
    }

    fun recordSniffedImage(tabId: String, imageUrl: String) {
        if (!imageUrl.startsWith("http", ignoreCase = true)) return
        val set = sniffedImagesByTab.getOrPut(tabId) {
            LinkedHashSet(64)
        }
        synchronized(set) {
            if (set.size >= 100 && !set.contains(imageUrl)) {
                val it = set.iterator()
                if (it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
            set.add(imageUrl)
        }
    }

    fun clearSniffedImages(tabId: String) {
        sniffedImagesByTab[tabId]?.let { set ->
            synchronized(set) { set.clear() }
        }
    }

    fun getSniffedImages(tabId: String): List<String> {
        val set = sniffedImagesByTab[tabId] ?: return emptyList()
        return synchronized(set) { set.toList() }
    }

    fun recordSniffedVideo(tabId: String, stream: SniffedVideoStream) {
        val list = sniffedVideosByTab.getOrPut(tabId) {
            Collections.synchronizedList(mutableListOf())
        }
        synchronized(list) {
            if (list.none { it.url == stream.url }) {
                if (list.size >= 30) list.removeAt(0)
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

    fun peekWebView(): WebView? = activeWebView?.takeUnless { isWebViewDead(it) }

    val webView: WebView
        get() = peekWebView() ?: getOrCreateWebViewForTab("tab_main")

    fun getOrCreateWebViewForTab(tabId: String): WebView {
        val existing = tabPool[tabId]
        if (existing != null && !isWebViewDead(existing)) {
            activeWebView = existing
            TelegramWebVideoEngine.registerWebView(tabId, existing)
            runCatching { existing.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
            tabPool.values.forEach { other ->
                if (other !== existing && !isWebViewDead(other)) {
                    runCatching { other.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true) }
                }
            }
            return existing
        }
        if (existing != null) {
            tabPool.remove(tabId)
        }
        val created = createConfiguredWebView()
        tabPool[tabId] = created
        activeWebView = created
        TelegramWebVideoEngine.registerWebView(tabId, created)

        // Enforce strict memory bound (max 2 live WebViews to avoid Chromium OOM kills)
        while (tabPool.size > maxLiveTabs) {
            val eldestKey = tabPool.keys.firstOrNull { it != tabId } ?: break
            sniffedVideosByTab.remove(eldestKey)
            sniffedImagesByTab.remove(eldestKey)
            tabPool.remove(eldestKey)?.let { safeDestroyWebView(it) }
        }
        tabPool.values.forEach { other ->
            if (other !== created && !isWebViewDead(other)) {
                runCatching {
                    other.onPause()
                    other.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true)
                }
            }
        }
        return created
    }

    fun destroyRemovedTabs(activeTabIds: Set<String>) {
        val toRemove = tabPool.keys.filter { it !in activeTabIds }
        toRemove.forEach { key ->
            sniffedVideosByTab.remove(key)
            sniffedImagesByTab.remove(key)
            tabPool.remove(key)?.let { safeDestroyWebView(it) }
        }
    }

    fun setPoolVisibility(visible: Boolean) {
        if (tabPool.isEmpty()) return
        val targetVis = if (visible) android.view.View.VISIBLE else android.view.View.GONE
        val current = activeWebView
        val translating = activeTranslationCount.intValue > 0
        tabPool.values.forEach { wv ->
            if (isWebViewDead(wv)) return@forEach
            val desired = if (wv === current) targetVis else android.view.View.GONE
            if (wv.visibility != desired) {
                wv.visibility = desired
            }
            runCatching {
                if (desired == android.view.View.GONE && !translating) {
                    wv.onPause()
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true)
                } else if (desired == android.view.View.VISIBLE) {
                    wv.onResume()
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
            }
        }
    }

    fun destroyAll() {
        chunkAssembler.cleanupAll()
        manualBlobBuffers.clear()
        directExtractBuffers.clear()
        sniffedVideosByTab.clear()
        sniffedImagesByTab.clear()
        tabPool.values.toList().forEach { safeDestroyWebView(it) }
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
        runCatching { wv.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null) }
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            blockNetworkImage = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                offscreenPreRaster = true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                safeBrowsingEnabled = false
            }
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
                    if (isWebViewDead(wv)) {
                        activeTranslationCount.intValue = (activeTranslationCount.intValue - 1).coerceAtLeast(0)
                        return@post
                    }
                    val js = "window.__kuroTranslator && window.__kuroTranslator.applyBatch(${JSONObject.quote(reqId)}, ${JSONObject.quote(targetLang)}, ${JSONObject.quote(resultJson)});"
                    runCatching {
                        wv.evaluateJavascript(js) {
                            activeTranslationCount.intValue = (activeTranslationCount.intValue - 1).coerceAtLeast(0)
                        }
                    }.onFailure {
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
                    onBlobDownloadError?.invoke(
                        message.ifBlank {
                            if (isKuroEnglish(context.getSharedPreferences("kuro_prefs", Context.MODE_PRIVATE).getString("app_language", "system") ?: "system")) {
                                "Could not read the file generated by the page."
                            } else {
                                "No se pudo leer el archivo generado por la página."
                            }
                        }
                    )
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
        val selectBridge = object {
            @JavascriptInterface
            fun onToggleImage(rawJson: String) {
                wv.post { onInteractiveToggleImage?.invoke(rawJson) }
            }

            @JavascriptInterface
            fun onSelectAll(rawJson: String) {
                wv.post { onInteractiveSelectAll?.invoke(rawJson) }
            }

            @JavascriptInterface
            fun onDeselectAll() {
                wv.post { onInteractiveDeselectAll?.invoke() }
            }

            @JavascriptInterface
            fun onDetectedCountChanged(count: Int) {
                wv.post { onInteractiveDetectedCount?.invoke(count) }
            }

            @JavascriptInterface
            fun onAssetsPrepared(resolvedMapJson: String) {
                wv.post { onInteractiveAssetsPrepared?.invoke(resolvedMapJson) }
            }
        }
        wv.addJavascriptInterface(selectBridge, WebInteractiveImageSelector.JS_BRIDGE_NAME)
        wv.addJavascriptInterface(
            TelegramWebVideoEngine.createJavascriptBridge(),
            TelegramWebVideoEngine.JS_BRIDGE_NAME
        )
        wv.addJavascriptInterface(
            TelegramWebPhotoEngine.createJavascriptBridge(context),
            TelegramWebPhotoEngine.JS_BRIDGE_NAME
        )
        val videoSelectBridge = object {
            @JavascriptInterface
            fun onToggleVideo(rawJson: String) {
                wv.post { onInteractiveToggleVideo?.invoke(rawJson) }
            }

            @JavascriptInterface
            fun onSelectAllVideos(rawJson: String) {
                wv.post { onInteractiveSelectAllVideos?.invoke(rawJson) }
            }

            @JavascriptInterface
            fun onDeselectAllVideos() {
                wv.post { onInteractiveDeselectAllVideos?.invoke() }
            }

            @JavascriptInterface
            fun onDetectedVideoCountChanged(count: Int) {
                wv.post { onInteractiveVideoDetectedCount?.invoke(count) }
            }
        }
        wv.addJavascriptInterface(videoSelectBridge, WebInteractiveVideoSelector.JS_BRIDGE_NAME)
        var lastTouchX = 0f
        var lastTouchY = 0f
        wv.setOnTouchListener { _, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN || event.action == android.view.MotionEvent.ACTION_POINTER_DOWN) {
                lastTouchX = event.x
                lastTouchY = event.y
            }
            false
        }
        wv.setOnLongClickListener {
            val hit = wv.hitTestResult
            val type = hit.type
            val extra = hit.extra.orEmpty()
            val scale = wv.scale.let { if (it > 0f) it else 1.0f }
            val jsX = (lastTouchX / scale).toInt()
            val jsY = (lastTouchY / scale).toInt()

            val js = """
                (function() {
                    var el = document.elementFromPoint($jsX, $jsY);
                    var anchor = el ? el.closest('a') : null;
                    var img = el && el.tagName === 'IMG' ? el : (anchor ? anchor.querySelector('img') : null);
                    return JSON.stringify({
                        linkUrl: anchor ? anchor.href : (el && el.tagName === 'A' ? el.href : ''),
                        linkText: anchor ? (anchor.innerText || anchor.textContent || '') : (el ? (el.innerText || el.textContent || '') : ''),
                        imgUrl: img ? img.src : ''
                    });
                })();
            """.trimIndent()

            wv.evaluateJavascript(js) { res ->
                var resolvedUrl = extra
                var resolvedText = ""
                var resolvedImg = ""
                runCatching {
                    val clean = res?.removeSurrounding("\"")?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "{}"
                    val obj = org.json.JSONObject(clean)
                    val u = obj.optString("linkUrl", "").trim()
                    val t = obj.optString("linkText", "").trim()
                    val im = obj.optString("imgUrl", "").trim()
                    if (u.isNotBlank()) resolvedUrl = u
                    if (t.isNotBlank()) resolvedText = t
                    if (im.isNotBlank()) resolvedImg = im
                }
                wv.post {
                    if (resolvedUrl.isNotBlank() || resolvedText.isNotBlank() || resolvedImg.isNotBlank() || type != WebView.HitTestResult.UNKNOWN_TYPE) {
                        onLongPressLinkDetails?.invoke(resolvedUrl, resolvedText, resolvedImg, type)
                        onLongPressLink?.invoke(resolvedUrl.ifBlank { extra }, type)
                    } else if (extra.isNotBlank()) {
                        onLongPressLinkDetails?.invoke(extra, "", "", type)
                        onLongPressLink?.invoke(extra, type)
                    }
                }
            }
            true
        }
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
    onClearWebCacheOnly: () -> Unit = {},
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
    onCloseAllTabs: () -> Unit = { onOpenUrl(null) },
    onUpdateTabMeta: (title: String?, url: String?, scrollY: Int?, isTranslated: Boolean?, faviconPath: String?) -> Unit = { _, _, _, _, _ -> },
    activeBackgroundTasksCount: Int = 0,
    onOpenBackgroundTasks: () -> Unit = {},
    onOpenDownloadsTab: () -> Unit = onOpenBackgroundTasks,
    onOpenAutoMangaPipeline: (String) -> Unit = {},
    onOpenAutoNovelPipeline: (String) -> Unit = {},
    onVideosCaptured: (pageUrl: String, pageTitle: String, videos: List<DetectedWebVideoItem>) -> Unit = { _, _, _ -> },
    onDownloadSelectedWebVideos: (
        items: List<DetectedWebVideoItem>,
        destination: ExternalDownloadDestination,
        onProgress: (index: Int, total: Int, title: String, status: String, doneBytes: Long, totalBytes: Long, speedBps: Long) -> Unit,
        onFinished: (savedCount: Int, errorMsg: String?) -> Unit
    ) -> Unit = { _, _, _, cb -> cb(0, null) },
    onCancelSelectedWebVideos: () -> Unit = {},
    onImportDownloadedFile: suspend (file: File, displayFilename: String, mimeType: String?) -> Result<String> = { _, _, _ ->
        Result.failure(UnsupportedOperationException("Import unavailable"))
    },
    onStartBackgroundWebDownload: (
        url: String,
        referer: String,
        cookies: String,
        userAgent: String,
        desiredFilename: String,
        mimeType: String?,
        destination: ExternalDownloadDestination
    ) -> Unit = { _, _, _, _, _, _, _ -> },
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
    onCancelAutoPilot: () -> Unit = {},
    isCreatingWebManga: Boolean = false,
    webCreateProgress: Pair<Int, Int>? = null,
    onDownloadInteractiveChapters: (
        mangaTitle: String,
        chapters: List<StagedWebChapter>,
        onFinished: (Boolean) -> Unit
    ) -> Unit = { _, _, cb -> cb(false) },
    onCancelInteractiveDownload: () -> Unit = {},
    onInteractiveHudVisibilityChanged: (Boolean) -> Unit = {},
    onInteractivePrepareStateChanged: (
        active: Boolean,
        title: String,
        statusText: String?,
        onRestore: () -> Unit,
        onCancel: () -> Unit
    ) -> Unit = { _, _, _, _, _ -> }
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val ioScope = rememberCoroutineScope()

    var webViewGeneration by remember(activeWebTabId) { mutableIntStateOf(0) }
    var rendererCrashNotice by remember(activeWebTabId) { mutableStateOf<String?>(null) }
    var incognitoMode by remember { mutableStateOf(false) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }
    var showChromeOverflowMenu by remember { mutableStateOf(false) }

    val webView = remember(webHolder, activeWebTabId, webViewGeneration) {
        webHolder.getOrCreateWebViewForTab(activeWebTabId)
    }

    LaunchedEffect(webTabs) {
        webHolder.destroyRemovedTabs(webTabs.map { it.id }.toSet())
    }

    DisposableEffect(context, webHolder) {
        val trimCallback = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                    webHolder.trimMemory(aggressive = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
                }
            }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                webHolder.trimMemory(aggressive = true)
            }
        }
        runCatching { context.applicationContext.registerComponentCallbacks(trimCallback) }
        onDispose {
            runCatching { context.applicationContext.unregisterComponentCallbacks(trimCallback) }
        }
    }

    var omniboxText by remember(activeWebTabId, currentUrl) {
        mutableStateOf(
            if (currentUrl != null) webView.url ?: currentUrl else ""
        )
    }
    var isOmniboxFocused by remember { mutableStateOf(false) }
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
    var interactiveSelection by remember { mutableStateOf(InteractiveImageSelectionState()) }
    var interactiveSelectionMinimized by remember { mutableStateOf(false) }
    var interactivePrepareJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val interactiveSelectionLatest by rememberUpdatedState(interactiveSelection)
    val interactiveSelectionMinimizedLatest by rememberUpdatedState(interactiveSelectionMinimized)
    val isCreatingWebMangaLatest by rememberUpdatedState(isCreatingWebManga)
    val isInteractiveSelectionActive by rememberUpdatedState(interactiveSelection.isActive && !interactiveSelectionMinimized)
    var videoSelection by remember { mutableStateOf(InteractiveVideoSelectionState()) }
    val videoSelectionLatest by rememberUpdatedState(videoSelection)
    val isVideoSelectionActive by rememberUpdatedState(videoSelection.isActive)
    var pilotChapterPlusOneText by remember { mutableStateOf<String?>(null) }
    var pilotPageStartedSeq by remember { mutableIntStateOf(0) }
    var pilotPageFinishedSeq by remember { mutableIntStateOf(0) }
    var pilotLastFinishedUrl by remember { mutableStateOf("") }
    val autoPilotActiveState by rememberUpdatedState(autoPilotState.isActive && !autoPilotState.isPaused)

    // Kuro Web UI menus & sheets
    var showTabSwitcherSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showBraveShieldsSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showBrowserSettingsSheet by remember { mutableStateOf(false) }
    var showInPageLangDropdown by remember { mutableStateOf(false) }
    var showSavePageDialog by remember { mutableStateOf(false) }
    var showTranslateLangPicker by remember { mutableStateOf(false) }
    var showExternalTranslateConfirm by remember { mutableStateOf(false) }
    var showClearCookiesConfirm by remember { mutableStateOf(false) }
    var blockedMainHost by remember { mutableStateOf<String?>(null) }
    var allowOnceHost by remember { mutableStateOf<String?>(null) }
    var pendingExternalDownload by remember { mutableStateOf<ExternalWebDownloadRequest?>(null) }
    var autoCbzState by remember { mutableStateOf(AutoCbzRunnerState()) }
    var autoCbzJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var autoWebImgPilotState by remember { mutableStateOf(AutoWebImgPilotState()) }
    var autoWebImgPilotJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(Unit) {
        if (!autoWebImgPilotState.isRunning) {
            val saved = withContext(Dispatchers.IO) {
                com.example.data.web.AutoWebPageCbzPilot.loadActiveSession(context)
            }
            if (saved != null) {
                autoWebImgPilotState = AutoWebImgPilotState(
                    isActive = true,
                    isRunning = false,
                    isMinimized = true,
                    filename = saved.cbzName,
                    title = saved.title,
                    doneCount = saved.savedCount,
                    totalCount = saved.totalCount,
                    downloadedBytes = saved.totalSavedBytes,
                    phaseText = if (saved.isComplete) {
                        s.t("Listo para crear CBZ", "Ready to build CBZ")
                    } else {
                        s.t("Sin terminar (${saved.savedCount}/${saved.totalCount})", "Unfinished (${saved.savedCount}/${saved.totalCount})")
                    },
                    session = saved,
                    errorMessage = saved.lastError
                )
            }
        }
    }
    var showLinkContextModal by remember { mutableStateOf(false) }
    var pendingLinkUrl by remember { mutableStateOf("") }
    var pendingLinkText by remember { mutableStateOf("") }
    var pendingLinkImgUrl by remember { mutableStateOf("") }
    var pendingLinkType by remember { mutableIntStateOf(0) }

    LaunchedEffect(webHolder) {
        webHolder.onLongPressLinkDetails = { url, text, img, type ->
            pendingLinkUrl = url
            pendingLinkText = text
            pendingLinkImgUrl = img
            pendingLinkType = type
            if (url.isNotBlank() || text.isNotBlank() || img.isNotBlank()) {
                showLinkContextModal = true
            }
        }
        webHolder.onLongPressLink = { url, type ->
            if (url.isNotBlank() && pendingLinkUrl.isBlank()) {
                pendingLinkUrl = url
                pendingLinkType = type
                showLinkContextModal = true
            }
        }
    }

    val adGuardEnabledState by rememberUpdatedState(settings.adGuardDnsEnabled)
    val braveShieldsEnabledState by rememberUpdatedState(settings.braveShieldsEnabled)
    val braveShieldsAggressiveState by rememberUpdatedState(settings.braveShieldsAggressive)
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
    val incognitoModeState by rememberUpdatedState(incognitoMode)
    val showMessageState by rememberUpdatedState(onShowMessage)

    SideEffect {
        BraveShieldsEngine.ensureInitializedFromDisk(context)
        webHolder.ioActiveLoadedUrl = activeLoadedUrl
        webHolder.ioAdGuardEnabled = settings.adGuardDnsEnabled
        webHolder.ioBraveShieldsEnabled = settings.braveShieldsEnabled
        webHolder.ioBraveShieldsAggressive = settings.braveShieldsAggressive
        webHolder.ioBlockPopups = settings.adGuardBlockPopups
        webHolder.ioAllowOnceHost = allowOnceHost
        webHolder.ioActiveTabId = activeWebTabId
    }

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
                    require(comma > 5) { s.t("Enlace data: inválido.", "Invalid data: URL.") }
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
                        showMessageState(err.message ?: s.t("No se pudo decodificar la descarga.", "Could not decode download."))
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
                        window.__kuroBrowserDl.onDownloadError(${JSONObject.quote(s.t("Reintenta la descarga desde la página.", "Retry the download from the page."))});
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

    val verifiedNormalHtmlUrls = remember { Collections.synchronizedSet(HashSet<String>()) }

    fun resolveGalleryZipFallbackOrPrompt(targetWebView: WebView?, sourceUrl: String, blockedEndpointUrl: String) {
        val ua = runCatching { targetWebView?.settings?.userAgentString.orEmpty() }.getOrDefault("")
        val cookies = runCatching {
            listOfNotNull(
                sourceUrl.takeIf { it.isNotBlank() }?.let { CookieManager.getInstance().getCookie(it) },
                blockedEndpointUrl.takeIf { it.isNotBlank() && it != sourceUrl }?.let { CookieManager.getInstance().getCookie(it) }
            ).filter { it.isNotBlank() }.joinToString("; ")
        }.getOrDefault("")
        if (targetWebView == null || webHolder.isWebViewDead(targetWebView)) {
            showMessageState(
                s.t(
                    "Abre la página con imágenes y vuelve a intentarlo.",
                    "Open the page with images and try again."
                )
            )
            return
        }
        targetWebView.post {
            if (webHolder.isWebViewDead(targetWebView)) return@post
            val dispatchFromFallbackScan: () -> Unit = {
                targetWebView.evaluateJavascript(GALLERY_ZIP_EXTRACTOR_JS) { raw ->
                    val parsed = parseGalleryZipMetadata(raw, sourceUrl)
                    if (parsed != null && parsed.second.isNotEmpty()) {
                        val safeTitle = DeviceDownloadExporter.sanitizeFilename(
                            parsed.first,
                            fallback = "imagenes_kuro"
                        ).removeSuffix(".zip").removeSuffix(".cbz")
                        val chains = parsed.second.map { u -> buildFastFullResCandidates(u, u, emptyList(), sourceUrl) }
                        pendingExternalDownload = ExternalWebDownloadRequest(
                            url = null,
                            referer = sourceUrl,
                            cookies = cookies,
                            userAgent = ua,
                            initialFilename = "$safeTitle.cbz",
                            mimeType = "application/vnd.comicbook+zip",
                            galleryPageUrls = chains.map { it.first() },
                            galleryCandidateChains = chains
                        )
                    } else {
                        val endpointHost = AdGuardDnsBlocker.extractHost(blockedEndpointUrl).orEmpty()
                        val msg = if (blockedEndpointUrl.isNotBlank() && blockedEndpointUrl != sourceUrl && endpointHost.isNotBlank()) {
                        s.t(
                            "El enlace externo ($endpointHost) es publicidad o está caído. Usa 'Seleccionar imágenes' desde el menú para bajar estas imágenes.",
                            "The external link ($endpointHost) is an ad/dead mirror. Use 'Select images' from the menu to download these images."
                        )
                    } else {
                        s.t(
                            "No se detectaron imágenes descargables en esta página. Desplázate para cargarlas o usa 'Seleccionar imágenes'.",
                            "No downloadable images detected on this page. Scroll to load them or use 'Select images'."
                        )
                    }
                    showMessageState(msg)
                }
            }
            }
            ioScope.launch(Dispatchers.IO) {
                val manifest = com.example.data.web.MaxUrlResolver.fetchGalleryDlManifest(
                    pageUrl = sourceUrl,
                    cookies = cookies,
                    userAgent = ua
                ) ?: com.example.data.web.MaxUrlResolver.fetchGalleryDlManifestViaWebView(
                    webView = targetWebView,
                    pageUrl = sourceUrl
                )
                withContext(Dispatchers.Main) {
                    if (webHolder.isWebViewDead(targetWebView)) return@withContext
                    if (manifest != null && manifest.chains.isNotEmpty()) {
                        val safeTitle = DeviceDownloadExporter.sanitizeFilename(
                            manifest.title,
                            fallback = "imagenes_kuro"
                        ).removeSuffix(".zip").removeSuffix(".cbz")
                        pendingExternalDownload = ExternalWebDownloadRequest(
                            url = null,
                            referer = sourceUrl,
                            cookies = cookies,
                            userAgent = ua,
                            initialFilename = "$safeTitle.cbz",
                            mimeType = "application/vnd.comicbook+zip",
                            galleryPageUrls = manifest.chains.map { it.first() },
                            galleryCandidateChains = manifest.chains
                        )
                    } else {
                        dispatchFromFallbackScan()
                    }
                }
            }
        }
    }

    fun probeDownloadEndpointOrGalleryFallback(
        targetWebView: WebView?,
        candidateUrl: String,
        sourceUrl: String
    ) {
        val ua = runCatching { targetWebView?.settings?.userAgentString.orEmpty() }.getOrDefault("")
        ioScope.launch(Dispatchers.IO) {
            val probe = probeExternalDownloadEndpoint(
                urlStr = candidateUrl,
                referer = sourceUrl,
                userAgent = ua
            )
            withContext(Dispatchers.Main) {
                when (probe) {
                    is EndpointProbeOutcome.BinaryDownload -> {
                        queueExternalHttpDownload(
                            url = probe.finalUrl,
                            disposition = probe.disposition,
                            mimeType = probe.mimeType,
                            contentLength = probe.contentLength,
                            userAgent = ua
                        )
                    }
                    is EndpointProbeOutcome.AdParkedDeadMirror -> {
                        resolveGalleryZipFallbackOrPrompt(targetWebView, sourceUrl, probe.blockedUrl)
                    }
                    is EndpointProbeOutcome.NormalHtmlPage -> {
                        if (targetWebView != null && !webHolder.isWebViewDead(targetWebView)) {
                            verifiedNormalHtmlUrls.add(probe.finalUrl)
                            val hdrs = if (sourceUrl.isNotBlank()) mapOf("Referer" to sourceUrl) else emptyMap()
                            runCatching { targetWebView.loadUrl(probe.finalUrl, hdrs) }
                        }
                    }
                }
            }
        }
    }

    fun applyInPageTranslationState(enabled: Boolean, targetLang: String) {
        updateTabMetaState(null, null, null, enabled, null)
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

    fun syncInteractiveSelectionToWebView(
        state: InteractiveImageSelectionState,
        activateIfNeeded: Boolean = false
    ) {
        val jsonArg = JSONObject.quote(WebInteractiveImageSelector.buildSyncStateJson(state))
        webView.post {
            if (activateIfNeeded) {
                webView.evaluateJavascript(WebInteractiveImageSelector.SELECTOR_RUNTIME_JS, null)
                webView.evaluateJavascript(
                    "window.__kuroSelectMode && window.__kuroSelectMode.activate($jsonArg);",
                    null
                )
            } else {
                webView.evaluateJavascript(
                    "window.__kuroSelectMode && window.__kuroSelectMode.syncState($jsonArg);",
                    null
                )
            }
        }
    }

    fun cancelInteractivePrepareOnly() {
        interactivePrepareJob?.cancel()
        interactivePrepareJob = null
        val cur = interactiveSelectionLatest
        if (cur.isPreparingDownload) {
            interactiveSelection = cur.copy(
                isPreparingDownload = false,
                prepareStatusText = null
            )
        }
        webView.post {
            webView.evaluateJavascript(
                "window.__kuroSelectMode && window.__kuroSelectMode.setSuspended && window.__kuroSelectMode.setSuspended(false);",
                null
            )
        }
    }

    fun closeInteractiveSelection(cleanWebView: Boolean = true) {
        interactivePrepareJob?.cancel()
        interactivePrepareJob = null
        interactiveSelectionMinimized = false
        interactiveSelection = InteractiveImageSelectionState()
        webHolder.onInteractiveAssetsPrepared = null
        if (cleanWebView) {
            webView.post {
                webView.evaluateJavascript(
                    "window.__kuroSelectMode && window.__kuroSelectMode.destroy();",
                    null
                )
            }
        }
    }

    fun minimizeInteractiveSelectionToBackground() {
        interactiveSelectionMinimized = true
        webView.post {
            webView.evaluateJavascript(
                "window.__kuroSelectMode && window.__kuroSelectMode.setOverlayVisible && window.__kuroSelectMode.setOverlayVisible(false);",
                null
            )
        }
    }

    fun syncVideoSelectionToWebView(
        state: InteractiveVideoSelectionState,
        activateIfNeeded: Boolean = false
    ) {
        val jsonArg = JSONObject.quote(WebInteractiveVideoSelector.buildSyncStateJson(state))
        val curUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl
        val isTg = TelegramWebVideoEngine.isTelegramPageUrl(curUrl)
        webView.post {
            if (activateIfNeeded) {
                if (isTg) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
                    webView.evaluateJavascript(TelegramWebVideoEngine.TELEGRAM_EARLY_HOOK_JS, null)
                }
                webView.evaluateJavascript(WebInteractiveVideoSelector.VIDEO_SELECTOR_RUNTIME_JS, null)
                webView.evaluateJavascript(
                    "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.activate($jsonArg);",
                    null
                )
            } else {
                webView.evaluateJavascript(
                    "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.syncState($jsonArg);",
                    null
                )
            }
        }
    }

    fun closeVideoSelection(cleanWebView: Boolean = true) {
        videoSelection = InteractiveVideoSelectionState()
        if (cleanWebView) {
            webView.post {
                webView.evaluateJavascript(
                    "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.destroy();",
                    null
                )
            }
        }
    }

    val hudForegroundVisible = interactiveSelection.isActive && !interactiveSelectionMinimized
    LaunchedEffect(hudForegroundVisible) {
        onInteractiveHudVisibilityChanged(hudForegroundVisible)
    }

    LaunchedEffect(
        interactiveSelection.isActive,
        interactiveSelection.isPreparingDownload,
        interactiveSelection.mangaTitle,
        interactiveSelection.prepareStatusText
    ) {
        onInteractivePrepareStateChanged(
            interactiveSelection.isActive && interactiveSelection.isPreparingDownload,
            interactiveSelection.mangaTitle.ifBlank { s.t("Manga Web", "Web Manga") },
            interactiveSelection.prepareStatusText,
            {
                interactiveSelectionMinimized = false
                if (!interactiveSelectionLatest.isPreparingDownload && !isCreatingWebMangaLatest) {
                    syncInteractiveSelectionToWebView(interactiveSelectionLatest, activateIfNeeded = true)
                }
            },
            { cancelInteractivePrepareOnly() }
        )
    }

    fun triggerInteractiveSelectionDownload() {
        val snapshot = interactiveSelectionLatest
        if (!snapshot.isActive || snapshot.isPreparingDownload || isCreatingWebManga) return
        val nonEmptyChapters = snapshot.chapters.filter { it.items.isNotEmpty() }
        if (nonEmptyChapters.isEmpty()) {
            onShowMessage(s.t("Selecciona al menos una imagen para descargar.", "Select at least one image to download."))
            return
        }

        interactiveSelection = snapshot.copy(
            isPreparingDownload = true,
            prepareStatusText = s.t("Preparando imágenes seleccionadas…", "Preparing selected images…")
        )
        interactivePrepareJob?.cancel()
        interactivePrepareJob = ioScope.launch {
            try {
                val liveUrl = withContext(Dispatchers.Main) { webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl }
                val liveUa = withContext(Dispatchers.Main) { webView.settings.userAgentString.orEmpty() }
                val liveCookies = runCatching { CookieManager.getInstance().getCookie(liveUrl).orEmpty() }.getOrDefault("")

                // 0. Re-hydrate selected DOM nodes right before packaging so late-loaded lazy URLs are never missed
                val allKeys = nonEmptyChapters.flatMap { it.items }.map { it.key }.distinct()
                val refreshedByKey = if (allKeys.isNotEmpty()) {
                    val keysArg = JSONObject.quote(JSONArray(allKeys).toString())
                    val rawRefreshed = withContext(Dispatchers.Main) {
                        webView.evalJsForPilot(
                            "window.__kuroSelectMode && window.__kuroSelectMode.refreshSelected ? window.__kuroSelectMode.refreshSelected($keysArg) : '[]';"
                        )
                    }
                    val unwrapped = unwrapScannedJsonPayload(rawRefreshed)
                    WebInteractiveImageSelector.parseItemsArray(unwrapped, liveUrl, liveCookies, liveUa)
                        .associateBy { it.key }
                } else {
                    emptyMap()
                }
                currentCoroutineContext().ensureActive()

                val refreshedChapters = nonEmptyChapters.map { ch ->
                    ch.copy(
                        items = ch.items.map { item ->
                            val live = refreshedByKey[item.key] ?: return@map item
                            val useLiveRawUrl = live.url.startsWith("http", ignoreCase = true) && (
                                item.url.isBlank() ||
                                    item.url.startsWith("data:image/svg", ignoreCase = true) ||
                                    (live.width > 0 && (item.width <= 0 || live.width > item.width))
                                )
                            val mergedUrl = if (useLiveRawUrl) live.url else item.url
                            val mergedHighRes = when {
                                !live.highResUrl.isNullOrBlank() && !WebPageImageScanner.isLikelyThumbnailUrl(live.highResUrl) -> live.highResUrl
                                !item.highResUrl.isNullOrBlank() && !WebPageImageScanner.isLikelyThumbnailUrl(item.highResUrl) -> item.highResUrl
                                !live.highResUrl.isNullOrBlank() -> live.highResUrl
                                else -> item.highResUrl
                            }
                            val mergedCandidates = (
                                listOfNotNull(mergedHighRes, live.highResUrl, item.highResUrl, live.url, item.url) +
                                    live.candidateUrls +
                                    item.candidateUrls
                                ).filter { it.isNotBlank() }.distinct()
                            val keepLiveViewer = if (!mergedHighRes.isNullOrBlank() &&
                                !WebPageImageScanner.isLikelyThumbnailUrl(mergedHighRes) &&
                                maxOf(live.width, live.height) >= 1000
                            ) {
                                live.viewerPageUrl
                            } else {
                                live.viewerPageUrl ?: item.viewerPageUrl
                            }
                            item.copy(
                                url = mergedUrl,
                                highResUrl = mergedHighRes,
                                viewerPageUrl = keepLiveViewer,
                                width = if (live.width > 0 && live.height > 0) live.width else item.width,
                                height = if (live.width > 0 && live.height > 0) live.height else item.height,
                                candidateUrls = mergedCandidates
                            )
                        }
                    )
                }

                // 0.5. Telegram-only full-resolution photo upgrade (opens selected chat / Shared Media thumbnails in MediaViewer)
                val isTelegramImagePage = TelegramWebVideoEngine.isTelegramWebAppUrl(liveUrl)
                val resolvedTelegramPhotos = if (isTelegramImagePage) {
                    val tgTargets = refreshedChapters.flatMap { it.items }
                        .distinctBy { it.key }
                        .map { item ->
                            TelegramWebPhotoEngine.PhotoTarget(
                                key = item.key,
                                url = item.highResUrl?.takeIf { it.isNotBlank() } ?: item.url,
                                mid = item.tgMid,
                                subIdx = item.tgSubIdx,
                                scrollTop = item.tgScrollTop,
                                distFromBottom = item.tgDistFromBottom,
                                shared = item.tgShared
                            )
                        }
                    if (tgTargets.isNotEmpty()) {
                        withContext(Dispatchers.Main) {
                            webView.evaluateJavascript(
                                "window.__kuroSelectMode && window.__kuroSelectMode.setSuspended && window.__kuroSelectMode.setSuspended(true);",
                                null
                            )
                        }
                        TelegramWebPhotoEngine.resolveSelectedPhotosToLocalFiles(
                            context = context,
                            webView = webView,
                            targets = tgTargets,
                            onProgress = { done, total ->
                                val statusMsg = s.t(
                                    "Resolviendo fotos de Telegram ($done/$total)…",
                                    "Resolving Telegram photos ($done/$total)…"
                                )
                                webView.post {
                                    val cur = interactiveSelectionLatest
                                    if (cur.isActive && cur.isPreparingDownload) {
                                        interactiveSelection = cur.copy(prepareStatusText = statusMsg)
                                    }
                                }
                            }
                        )
                    } else {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }
                currentCoroutineContext().ensureActive()

                // 1. Materialize any remaining canvas:// or blob: items via live WebView before downloading
                val specialKeys = refreshedChapters.flatMap { it.items }
                    .filter {
                        it.key !in resolvedTelegramPhotos && (
                            it.isCanvasDataUri ||
                                it.url.startsWith("canvas://", ignoreCase = true) ||
                                it.url.startsWith("blob:", ignoreCase = true) ||
                                it.highResUrl?.startsWith("blob:", ignoreCase = true) == true
                            )
                    }
                    .map { it.key }
                    .distinct()

                val resolvedLocalMap = if (specialKeys.isNotEmpty()) {
                    val keysJsonArg = JSONObject.quote(JSONArray(specialKeys).toString())
                    val rawResolved = withTimeoutOrNull(18_000L) {
                        suspendCancellableCoroutine<String> { cont ->
                            webHolder.onInteractiveAssetsPrepared = { resJson ->
                                webHolder.onInteractiveAssetsPrepared = null
                                if (cont.isActive) cont.resume(resJson)
                            }
                            cont.invokeOnCancellation {
                                webHolder.onInteractiveAssetsPrepared = null
                            }
                            webView.post {
                                webView.evaluateJavascript(
                                    "window.__kuroSelectMode && window.__kuroSelectMode.prepareAssets($keysJsonArg);",
                                    null
                                )
                            }
                        }
                    }.orEmpty()
                    webHolder.onInteractiveAssetsPrepared = null
                    runCatching {
                        val obj = JSONObject(rawResolved)
                        buildMap {
                            val keys = obj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = obj.optString(k).trim()
                                if (v.isNotBlank()) put(k, v)
                            }
                        }
                    }.getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
                currentCoroutineContext().ensureActive()

                val materializedChapters = refreshedChapters.map { ch ->
                    ch.copy(
                        items = ch.items.map { item ->
                            val tgPhoto = resolvedTelegramPhotos[item.key]
                            if (tgPhoto != null && tgPhoto.fileUri.isNotBlank()) {
                                item.copy(
                                    url = tgPhoto.fileUri,
                                    highResUrl = tgPhoto.fileUri,
                                    viewerPageUrl = null,
                                    isCanvasDataUri = false,
                                    width = if (tgPhoto.width > 0) tgPhoto.width else item.width,
                                    height = if (tgPhoto.height > 0) tgPhoto.height else item.height,
                                    candidateUrls = listOf(tgPhoto.fileUri)
                                )
                            } else {
                                val localFileUri = resolvedLocalMap[item.key]
                                if (!localFileUri.isNullOrBlank()) {
                                    item.copy(
                                        url = localFileUri,
                                        highResUrl = localFileUri,
                                        isCanvasDataUri = false,
                                        candidateUrls = listOf(localFileUri)
                                    )
                                } else {
                                    item
                                }
                            }
                        }
                    )
                }

                // 2. Build StagedWebChapter list preserving chapter order and user names
                val rawStaged = WebInteractiveImageSelector.buildStagedChapters(
                    chapters = materializedChapters,
                    fallbackPageUrl = liveUrl,
                    fallbackUa = liveUa,
                    fallbackCookies = liveCookies
                )

                // 3. Fast CDN probe + invisible viewer resolution (e.g., 3hentai thumbnails -> full-res CDN URLs)
                val finalStaged = mutableListOf<StagedWebChapter>()
                for ((idx, ch) in rawStaged.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val needsInvisibleResolution = !isTelegramImagePage && ch.images.any { img ->
                        !img.viewerPageUrl.isNullOrBlank() ||
                            img.highResUrl.isNullOrBlank() ||
                            WebPageImageScanner.isLikelyThumbnailUrl(img.highResUrl ?: img.url) ||
                            (maxOf(img.width, img.height) in 1..479)
                    }
                    val resolvedCh = if (needsInvisibleResolution) {
                        val draft = WebCaptureDraft(
                            pageUrl = ch.pageUrl,
                            pageTitle = ch.title,
                            userAgent = ch.userAgent,
                            cookies = ch.cookies,
                            images = ch.images
                        )
                        val upgraded = resolveDraftViewerLinksInvisibly(
                            draft = draft,
                            webView = webView,
                            webHolder = webHolder,
                            liveUrl = ch.pageUrl.ifBlank { liveUrl },
                            adGuardEnabled = adGuardEnabledState,
                            onProgress = { done, total ->
                                val statusMsg = if (rawStaged.size > 1) {
                                    s.t("Resolviendo originales Cap. ${idx + 1}: $done/$total…", "Resolving originals Ch. ${idx + 1}: $done/$total…")
                                } else {
                                    s.t("Resolviendo originales ($done/$total)…", "Resolving originals ($done/$total)…")
                                }
                                webView.post {
                                    val cur = interactiveSelectionLatest
                                    if (cur.isActive && cur.isPreparingDownload) {
                                        interactiveSelection = cur.copy(prepareStatusText = statusMsg)
                                    }
                                }
                            }
                        )
                        // Preserve every manually selected image (never auto-deselect user picks)
                        ch.copy(
                            cookies = upgraded.cookies.ifBlank { ch.cookies },
                            images = upgraded.images.map { it.copy(selected = true) }
                        )
                    } else {
                        ch
                    }
                    if (resolvedCh.images.isNotEmpty()) {
                        finalStaged.add(resolvedCh)
                    }
                }
                currentCoroutineContext().ensureActive()

                withContext(Dispatchers.Main) {
                    interactiveSelection = interactiveSelectionLatest.copy(
                        isPreparingDownload = false,
                        prepareStatusText = null
                    )
                    if (finalStaged.isEmpty()) {
                        webView.evaluateJavascript(
                            "window.__kuroSelectMode && window.__kuroSelectMode.setSuspended && window.__kuroSelectMode.setSuspended(false);",
                            null
                        )
                        onShowMessage(s.t("No quedaron imágenes válidas para descargar.", "No valid images left to download."))
                        return@withContext
                    }
                    // Strip DOM badges cleanly before background CBZ download while keeping progress HUD visible
                    webView.evaluateJavascript(
                        "window.__kuroSelectMode && window.__kuroSelectMode.destroy();",
                        null
                    )
                    onDownloadInteractiveChapters(
                        snapshot.mangaTitle.ifBlank { s.t("Manga Web", "Web Manga") },
                        finalStaged
                    ) { created ->
                        if (created) {
                            closeInteractiveSelection(cleanWebView = true)
                        } else if (interactiveSelectionLatest.isActive) {
                            if (interactiveSelectionMinimizedLatest) {
                                closeInteractiveSelection(cleanWebView = true)
                            } else {
                                syncInteractiveSelectionToWebView(
                                    interactiveSelectionLatest,
                                    activateIfNeeded = true
                                )
                            }
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                withContext(Dispatchers.Main) {
                    interactiveSelection = interactiveSelectionLatest.copy(
                        isPreparingDownload = false,
                        prepareStatusText = null
                    )
                    webView.evaluateJavascript(
                        "window.__kuroSelectMode && window.__kuroSelectMode.setSuspended && window.__kuroSelectMode.setSuspended(false);",
                        null
                    )
                }
                throw ce
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    interactiveSelection = interactiveSelectionLatest.copy(
                        isPreparingDownload = false,
                        prepareStatusText = null
                    )
                    webView.evaluateJavascript(
                        "window.__kuroSelectMode && window.__kuroSelectMode.setSuspended && window.__kuroSelectMode.setSuspended(false);",
                        null
                    )
                    onShowMessage(e.message ?: s.t("Error al preparar imágenes seleccionadas.", "Error preparing selected images."))
                }
            } finally {
                withContext(Dispatchers.Main) {
                    interactivePrepareJob = null
                }
            }
        }
    }

    fun triggerFastZipFromInteractiveSelection() {
        val snapshot = interactiveSelectionLatest
        if (!snapshot.isActive || snapshot.isPreparingDownload || isCreatingWebManga) return
        val liveUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl
        if (snapshot.totalSelectedCount == 0) {
            resolveGalleryZipFallbackOrPrompt(webView, liveUrl, liveUrl)
            return
        }
        if (TelegramWebVideoEngine.isTelegramWebAppUrl(liveUrl)) {
            triggerInteractiveSelectionDownload()
            return
        }
        val liveUa = runCatching { webView.settings.userAgentString.orEmpty() }.getOrDefault("")
        val liveCookies = runCatching { CookieManager.getInstance().getCookie(liveUrl).orEmpty() }.getOrDefault("")
        fun finishWithManifest(byPageManifest: Map<String, List<String>>) {
            val seenPrimary = HashSet<String>()
            val chains = mutableListOf<List<String>>()
            snapshot.chapters.forEach { ch ->
                ch.items.forEach { item ->
                    val rawUrl = item.url.trim()
                    val preferred = item.highResUrl?.trim().takeUnless { it.isNullOrBlank() } ?: rawUrl
                    val pageNum = com.example.data.web.MaxUrlResolver.extractGalleryPageNumber(preferred)
                        ?: com.example.data.web.MaxUrlResolver.extractGalleryPageNumber(rawUrl)
                    val manifestChain = pageNum?.let { byPageManifest[it] }
                    val chain = if (!manifestChain.isNullOrEmpty()) {
                        (manifestChain + buildFastFullResCandidates(preferred, rawUrl, item.candidateUrls, liveUrl)).distinct()
                    } else {
                        buildFastFullResCandidates(preferred, rawUrl, item.candidateUrls, liveUrl)
                    }
                    if (chain.isNotEmpty() && seenPrimary.add(chain.first())) {
                        chains.add(chain)
                    }
                }
            }
            if (chains.isEmpty()) {
                showMessageState(
                    s.t(
                        "No se encontraron enlaces de imagen válidos.",
                        "No valid image links found."
                    )
                )
                return
            }
            val safeTitle = DeviceDownloadExporter.sanitizeFilename(
                snapshot.mangaTitle.ifBlank { pageTitle.ifBlank { "imagenes_kuro" } },
                fallback = "imagenes_kuro"
            ).removeSuffix(".zip").removeSuffix(".cbz")
            pendingExternalDownload = ExternalWebDownloadRequest(
                url = null,
                referer = liveUrl,
                cookies = liveCookies,
                userAgent = liveUa,
                initialFilename = "$safeTitle.cbz",
                mimeType = "application/vnd.comicbook+zip",
                galleryPageUrls = chains.map { it.first() },
                galleryCandidateChains = chains
            )
        }
        ioScope.launch(Dispatchers.IO) {
            val manifest = com.example.data.web.MaxUrlResolver.fetchGalleryDlManifest(
                pageUrl = liveUrl,
                cookies = liveCookies,
                userAgent = liveUa
            ) ?: com.example.data.web.MaxUrlResolver.fetchGalleryDlManifestViaWebView(
                webView = webView,
                pageUrl = liveUrl
            )
            withContext(Dispatchers.Main) {
                finishWithManifest(manifest?.byPage.orEmpty())
            }
        }
    }

    fun finalizeAutoWebImgSession(session: com.example.data.web.AutoWebPageCbzPilot.SavedSession) {
        if (session.savedCount <= 0) {
            autoWebImgPilotState = autoWebImgPilotState.copy(
                isRunning = false,
                errorMessage = s.t("No hay imágenes guardadas todavía.", "No saved images yet.")
            )
            return
        }
        autoWebImgPilotJob?.cancel()
        autoWebImgPilotState = autoWebImgPilotState.copy(
            isActive = true,
            isRunning = true,
            phaseText = s.t("Creando CBZ (${session.savedCount})…", "Building CBZ (${session.savedCount})…"),
            errorMessage = null
        )
        autoWebImgPilotJob = ioScope.launch {
            val dlDir = File(context.cacheDir, "kuro_web_downloads").apply { mkdirs() }
            val outZip = File(dlDir, "auto1_${System.currentTimeMillis()}.cbz")
            try {
                val packed = withContext(Dispatchers.IO) {
                    com.example.data.web.AutoWebPageCbzPilot.packSessionToCbz(context, session, outZip)
                }
                if (packed.savedCount <= 0) {
                    runCatching { outZip.delete() }
                    autoWebImgPilotState = autoWebImgPilotState.copy(
                        isRunning = false,
                        errorMessage = s.t("No se pudieron leer las imágenes guardadas.", "Could not read saved images.")
                    )
                    return@launch
                }
                val impRes = onImportDownloadedFile(outZip, session.cbzName, "application/vnd.comicbook+zip")
                if (impRes.isSuccess) {
                    runCatching { outZip.delete() }
                    withContext(Dispatchers.IO) {
                        com.example.data.web.AutoWebPageCbzPilot.discardSession(context)
                    }
                    autoWebImgPilotState = AutoWebImgPilotState()
                    showMessageState(
                        s.t(
                            "CBZ guardado: ${session.cbzName} (${packed.savedCount}/${session.totalCount})",
                            "CBZ saved: ${session.cbzName} (${packed.savedCount}/${session.totalCount})"
                        )
                    )
                } else {
                    autoWebImgPilotState = autoWebImgPilotState.copy(
                        isRunning = false,
                        session = session,
                        phaseText = s.t("Sin guardar en Kuro", "Not saved in Kuro"),
                        errorMessage = impRes.exceptionOrNull()?.message ?: s.t("No se pudo guardar el CBZ en Kuro.", "Could not save CBZ in Kuro.")
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                runCatching { outZip.delete() }
                autoWebImgPilotState = autoWebImgPilotState.copy(
                    isRunning = false,
                    phaseText = s.t("Pausado (${session.savedCount}/${session.totalCount})", "Paused (${session.savedCount}/${session.totalCount})")
                )
                throw ce
            } catch (e: Throwable) {
                runCatching { outZip.delete() }
                autoWebImgPilotState = autoWebImgPilotState.copy(
                    isRunning = false,
                    errorMessage = e.message ?: s.t("Error al crear el CBZ.", "Error creating CBZ.")
                )
            } finally {
                autoWebImgPilotJob = null
            }
        }
    }

    fun runAutoWebImgSession(session: com.example.data.web.AutoWebPageCbzPilot.SavedSession) {
        val liveUa = runCatching { webView.settings.userAgentString.orEmpty() }.getOrDefault("")
        autoWebImgPilotJob?.cancel()
        autoWebImgPilotState = AutoWebImgPilotState(
            isActive = true,
            isRunning = true,
            isMinimized = false,
            filename = session.cbzName,
            title = session.title,
            doneCount = session.savedCount,
            totalCount = session.totalCount,
            downloadedBytes = session.totalSavedBytes,
            phaseText = s.t("Iniciando (${session.savedCount}/${session.totalCount})…", "Starting (${session.savedCount}/${session.totalCount})…"),
            session = session
        )

        autoWebImgPilotJob = ioScope.launch {
            var latestSession = session
            try {
                val res = com.example.data.web.AutoWebPageCbzPilot.runSession(
                    context = context,
                    webView = webView,
                    initialSession = session,
                    userAgent = liveUa,
                    onProgress = { prog ->
                        latestSession = prog.session
                        autoWebImgPilotState = autoWebImgPilotState.copy(
                            doneCount = prog.session.savedCount,
                            totalCount = prog.session.totalCount,
                            downloadedBytes = prog.session.totalSavedBytes,
                            resolutionText = prog.resolutionText.ifBlank { autoWebImgPilotState.resolutionText },
                            phaseText = prog.phaseText,
                            session = prog.session,
                            errorMessage = null
                        )
                    },
                    onPreviewBitmap = { bmp, _ ->
                        if (autoWebImgPilotState.isActive) {
                            autoWebImgPilotState = autoWebImgPilotState.copy(previewBitmap = bmp)
                        }
                    }
                )
                latestSession = res.session
                if (res.session.isComplete) {
                    autoWebImgPilotJob = null
                    finalizeAutoWebImgSession(res.session)
                } else {
                    autoWebImgPilotState = autoWebImgPilotState.copy(
                        isActive = true,
                        isRunning = false,
                        isMinimized = true,
                        doneCount = res.savedCount,
                        totalCount = res.totalCount,
                        downloadedBytes = res.session.totalSavedBytes,
                        phaseText = s.t("Sin terminar (${res.savedCount}/${res.totalCount})", "Unfinished (${res.savedCount}/${res.totalCount})"),
                        session = res.session,
                        errorMessage = res.session.lastError
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                val refreshed = withContext(Dispatchers.IO) {
                    com.example.data.web.AutoWebPageCbzPilot.loadActiveSession(context) ?: latestSession
                }
                autoWebImgPilotState = autoWebImgPilotState.copy(
                    isActive = true,
                    isRunning = false,
                    isMinimized = true,
                    doneCount = refreshed.savedCount,
                    totalCount = refreshed.totalCount,
                    downloadedBytes = refreshed.totalSavedBytes,
                    phaseText = s.t("Pausado (${refreshed.savedCount}/${refreshed.totalCount})", "Paused (${refreshed.savedCount}/${refreshed.totalCount})"),
                    session = refreshed,
                    errorMessage = null
                )
                throw ce
            } catch (e: Throwable) {
                val refreshed = withContext(Dispatchers.IO) {
                    com.example.data.web.AutoWebPageCbzPilot.loadActiveSession(context) ?: latestSession
                }
                autoWebImgPilotState = autoWebImgPilotState.copy(
                    isActive = true,
                    isRunning = false,
                    isMinimized = true,
                    doneCount = refreshed.savedCount,
                    totalCount = refreshed.totalCount,
                    downloadedBytes = refreshed.totalSavedBytes,
                    phaseText = s.t("Sin terminar (${refreshed.savedCount}/${refreshed.totalCount})", "Unfinished (${refreshed.savedCount}/${refreshed.totalCount})"),
                    session = refreshed,
                    errorMessage = e.message ?: s.t("Error al descargar imágenes.", "Error downloading images.")
                )
            } finally {
                autoWebImgPilotJob = null
            }
        }
    }

    fun triggerPrueba1AutoFromInteractiveSelection() {
        val snapshot = interactiveSelectionLatest
        if (!snapshot.isActive || snapshot.isPreparingDownload || isCreatingWebManga) return
        val orderedItems = snapshot.chapters.flatMap { it.items }
        if (orderedItems.isEmpty()) {
            showMessageState(s.t("Selecciona al menos una imagen.", "Select at least one image."))
            return
        }
        val originalGalleryUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl
        val cleanTitle = snapshot.mangaTitle.ifBlank { pageTitle.ifBlank { "Manga Web" } }
        val safeTitle = DeviceDownloadExporter.sanitizeFilename(
            cleanTitle,
            fallback = "imagenes_kuro"
        ).removeSuffix(".zip").removeSuffix(".cbz")
        val cbzName = "$safeTitle.cbz"

        // Close selection badges so the live WebView stays fully visible while moving through each image
        closeInteractiveSelection(cleanWebView = true)

        val session = com.example.data.web.AutoWebPageCbzPilot.createSession(
            context = context,
            selectedItems = orderedItems,
            title = cleanTitle,
            cbzName = cbzName,
            originalGalleryUrl = originalGalleryUrl
        )
        runAutoWebImgSession(session)
    }

    fun startAutoCbzRunner(
        request: ExternalWebDownloadRequest,
        requestedFilename: String,
        targetDest: ExternalDownloadDestination
    ) {
        autoCbzJob?.cancel()
        val urls = request.galleryPageUrls
        if (urls.isEmpty()) return
        val sanitized = DeviceDownloadExporter.sanitizeFilename(
            requestedFilename.ifBlank { request.initialFilename },
            fallback = "imagenes_kuro"
        )
        val cbzName = when {
            sanitized.endsWith(".cbz", true) -> sanitized
            sanitized.endsWith(".zip", true) -> sanitized.dropLast(4) + ".cbz"
            else -> "$sanitized.cbz"
        }
        val finalMime = "application/vnd.comicbook+zip"
        val dlDir = File(context.cacheDir, "kuro_web_downloads").apply { mkdirs() }
        val outZip = File(dlDir, "gallery_${System.currentTimeMillis()}.cbz")
        val initialTotal = urls.size

        autoCbzState = AutoCbzRunnerState(
            isActive = true,
            isMinimized = false,
            isRunning = true,
            isDone = false,
            filename = cbzName,
            doneCount = 0,
            totalCount = initialTotal,
            downloadedBytes = 0L,
            speedBytesPerSec = 0L,
            currentLabel = shortLabelForUrl(urls.first()),
            currentPageNumber = 1,
            previewBitmap = null,
            fallbackWebView = null,
            resultMessage = null,
            errorMessage = null
        )

        val dlStartMs = android.os.SystemClock.elapsedRealtime()
        autoCbzJob = ioScope.launch {
            try {
                val savedPages = packGalleryPagesToZip(
                    context = context,
                    urls = urls,
                    candidateChains = request.galleryCandidateChains,
                    destZip = outZip,
                    referer = request.referer,
                    cookies = request.cookies,
                    userAgent = request.userAgent,
                    onWebViewReady = { wv ->
                        autoCbzState = autoCbzState.copy(fallbackWebView = wv)
                    },
                    onPreviewBitmap = { bmp, pageNum, label ->
                        if (autoCbzState.isActive && !autoCbzState.isMinimized) {
                            autoCbzState = autoCbzState.copy(
                                previewBitmap = bmp,
                                currentPageNumber = pageNum,
                                currentLabel = label
                            )
                        }
                    },
                    onResolution = { resText ->
                        if (resText.isNotBlank()) {
                            autoCbzState = autoCbzState.copy(lastResolutionText = resText)
                        }
                    },
                    onEngineTag = { tag ->
                        if (tag.isNotBlank()) {
                            autoCbzState = autoCbzState.copy(engineTag = tag)
                        }
                    },
                    onProgress = { done, total, bytes, speedBps, label, pageNum ->
                        autoCbzState = autoCbzState.copy(
                            doneCount = done,
                            totalCount = total,
                            downloadedBytes = bytes,
                            speedBytesPerSec = speedBps,
                            currentLabel = if (label.isNotBlank()) label else autoCbzState.currentLabel,
                            currentPageNumber = if (pageNum > 0) pageNum else autoCbzState.currentPageNumber
                        )
                    }
                )

                val zipBytes = outZip.length()
                val dlElapsedMs = (android.os.SystemClock.elapsedRealtime() - dlStartMs).coerceAtLeast(1L)
                val dlSecsStr = String.format(Locale.ROOT, "%.1f", dlElapsedMs / 1000.0)
                val avgBps = (zipBytes * 1000L) / dlElapsedMs
                val missingCount = (initialTotal - savedPages).coerceAtLeast(0)
                val statusPrefix = if (missingCount > 0) {
                    s.t(
                        "Descarga parcial ($savedPages/$initialTotal · ${formatCbzBytes(zipBytes)} en ${dlSecsStr}s · ${formatCbzBytes(avgBps)}/s)",
                        "Partial ($savedPages/$initialTotal · ${formatCbzBytes(zipBytes)} in ${dlSecsStr}s · ${formatCbzBytes(avgBps)}/s)"
                    )
                } else {
                    s.t(
                        "Descarga lista ($savedPages/$initialTotal · ${formatCbzBytes(zipBytes)} en ${dlSecsStr}s · ${formatCbzBytes(avgBps)}/s)",
                        "Downloaded ($savedPages/$initialTotal · ${formatCbzBytes(zipBytes)} in ${dlSecsStr}s · ${formatCbzBytes(avgBps)}/s)"
                    )
                }
                val msgs = mutableListOf<String>()
                if (targetDest == ExternalDownloadDestination.APP_ONLY ||
                    targetDest == ExternalDownloadDestination.APP_AND_DEVICE
                ) {
                    autoCbzState = autoCbzState.copy(
                        doneCount = savedPages,
                        downloadedBytes = zipBytes,
                        speedBytesPerSec = 0L,
                        currentLabel = "$statusPrefix · ${s.t("Guardando en Kuro…", "Saving to Kuro…")}"
                    )
                    val impRes = onImportDownloadedFile(outZip, cbzName, finalMime)
                    if (impRes.isSuccess) {
                        msgs.add(impRes.getOrNull() ?: s.t("Guardado en Kuro", "Saved in Kuro"))
                    } else {
                        msgs.add(impRes.exceptionOrNull()?.message ?: s.t("No se pudo importar en Kuro", "Could not import into Kuro"))
                    }
                }
                if (targetDest == ExternalDownloadDestination.DEVICE_ONLY ||
                    targetDest == ExternalDownloadDestination.APP_AND_DEVICE
                ) {
                    val devRes = DeviceDownloadExporter.saveFileToDeviceDownloads(
                        context = context,
                        sourceFile = outZip,
                        desiredFilename = cbzName,
                        mimeType = finalMime
                    )
                    msgs.add(s.t("Dispositivo: ${devRes.displayLocation}", "Device: ${devRes.displayLocation}"))
                }
                if (targetDest == ExternalDownloadDestination.APP_ONLY) {
                    runCatching { outZip.delete() }
                }
                val baseSummary = msgs.joinToString(" · ").ifBlank { s.t("CBZ listo", "CBZ ready") }
                val summary = if (missingCount > 0) {
                    "$baseSummary ($savedPages/$initialTotal)"
                } else {
                    baseSummary
                }
                val wasMinimized = autoCbzState.isMinimized
                autoCbzState = autoCbzState.copy(
                    isRunning = false,
                    isDone = true,
                    doneCount = savedPages,
                    downloadedBytes = zipBytes,
                    speedBytesPerSec = 0L,
                    fallbackWebView = null,
                    resultMessage = summary
                )
                if (wasMinimized) {
                    showMessageState(s.t("CBZ guardado: $cbzName", "CBZ saved: $cbzName"))
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                runCatching { outZip.delete() }
                autoCbzState = AutoCbzRunnerState()
                throw ce
            } catch (e: Throwable) {
                runCatching { outZip.delete() }
                autoCbzState = autoCbzState.copy(
                    isRunning = false,
                    isDone = false,
                    speedBytesPerSec = 0L,
                    fallbackWebView = null,
                    errorMessage = e.message ?: s.t("Error al crear el archivo CBZ.", "Error creating CBZ file.")
                )
            } finally {
                autoCbzJob = null
            }
        }
    }

    LaunchedEffect(currentUrl) {
        if (currentUrl == null && interactiveSelectionLatest.isActive) {
            closeInteractiveSelection(cleanWebView = true)
        }
        if (currentUrl == null && videoSelectionLatest.isActive) {
            closeVideoSelection(cleanWebView = true)
        }
    }

    LaunchedEffect(activeWebTabId) {
        if (interactiveSelectionLatest.isActive || interactivePrepareJob != null) {
            interactivePrepareJob?.cancel()
            interactivePrepareJob = null
            interactiveSelectionMinimized = false
            interactiveSelection = InteractiveImageSelectionState()
        }
        if (videoSelectionLatest.isActive) {
            if (videoSelectionLatest.isDownloading) {
                onCancelSelectedWebVideos()
            }
            videoSelection = InteractiveVideoSelectionState()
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
        webHolder.onInteractiveToggleImage = { rawJson ->
            val cur = interactiveSelectionLatest
            if (cur.isActive && !cur.isPreparingDownload && !isCreatingWebManga) {
                val pageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrlState
                val ua = webView.settings.userAgentString.orEmpty()
                val cookies = runCatching { CookieManager.getInstance().getCookie(pageUrl).orEmpty() }.getOrDefault("")
                val item = WebInteractiveImageSelector.parseSingleItem(rawJson, pageUrl, cookies, ua)
                if (item != null) {
                    val targetChId = cur.activeChapter?.id ?: cur.chapters.firstOrNull()?.id.orEmpty()
                    val updatedChapters = cur.chapters.map { ch ->
                        if (ch.id != targetChId) {
                            ch
                        } else {
                            val exists = ch.items.any { it.key == item.key }
                            val nextItems = if (exists) {
                                ch.items.filterNot { it.key == item.key }
                            } else {
                                ch.items + item
                            }
                            ch.copy(items = nextItems)
                        }
                    }
                    val nextState = cur.copy(chapters = updatedChapters)
                    interactiveSelection = nextState
                    syncInteractiveSelectionToWebView(nextState, activateIfNeeded = false)
                }
            }
        }
        webHolder.onInteractiveSelectAll = { rawJson ->
            val cur = interactiveSelectionLatest
            if (cur.isActive && !cur.isPreparingDownload && !isCreatingWebManga) {
                val pageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrlState
                val ua = webView.settings.userAgentString.orEmpty()
                val cookies = runCatching { CookieManager.getInstance().getCookie(pageUrl).orEmpty() }.getOrDefault("")
                val parsed = WebInteractiveImageSelector.parseItemsArray(rawJson, pageUrl, cookies, ua)
                val targetChId = cur.activeChapter?.id ?: cur.chapters.firstOrNull()?.id.orEmpty()
                val updatedChapters = cur.chapters.map { ch ->
                    if (ch.id != targetChId) {
                        ch
                    } else {
                        val existingKeys = ch.items.map { it.key }.toHashSet()
                        val toAppend = parsed.filter { it.key !in existingKeys }
                        ch.copy(items = ch.items + toAppend)
                    }
                }
                val nextState = cur.copy(chapters = updatedChapters)
                interactiveSelection = nextState
                syncInteractiveSelectionToWebView(nextState, activateIfNeeded = false)
            }
        }
        webHolder.onInteractiveDeselectAll = {
            val cur = interactiveSelectionLatest
            if (cur.isActive && !cur.isPreparingDownload && !isCreatingWebManga) {
                val targetChId = cur.activeChapter?.id ?: cur.chapters.firstOrNull()?.id.orEmpty()
                val updatedChapters = cur.chapters.map { ch ->
                    if (ch.id == targetChId) ch.copy(items = emptyList()) else ch
                }
                val nextState = cur.copy(chapters = updatedChapters)
                interactiveSelection = nextState
                syncInteractiveSelectionToWebView(nextState, activateIfNeeded = false)
            }
        }
        webHolder.onInteractiveDetectedCount = { count ->
            val cur = interactiveSelectionLatest
            if (cur.isActive) {
                interactiveSelection = cur.copy(detectedOnPageCount = count)
            }
        }
        webHolder.onInteractiveToggleVideo = { rawJson ->
            val cur = videoSelectionLatest
            if (cur.isActive && !cur.isDownloading) {
                val pageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrlState
                val ua = webView.settings.userAgentString.orEmpty()
                val cookies = runCatching { CookieManager.getInstance().getCookie(pageUrl).orEmpty() }.getOrDefault("")
                if (TelegramWebVideoEngine.isTelegramPageUrl(pageUrl)) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
                }
                val item = WebInteractiveVideoSelector.parseSingleItem(rawJson, pageUrl, cookies, ua, activeWebTabId)
                if (item != null) {
                    val exists = cur.items.any { it.key == item.key }
                    val nextItems = if (exists) {
                        cur.items.filterNot { it.key == item.key }
                    } else {
                        cur.items + item
                    }
                    val nextState = cur.copy(items = nextItems)
                    videoSelection = nextState
                    syncVideoSelectionToWebView(nextState, activateIfNeeded = false)
                }
            }
        }
        webHolder.onInteractiveSelectAllVideos = { rawJson ->
            val cur = videoSelectionLatest
            if (cur.isActive && !cur.isDownloading) {
                val pageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrlState
                val ua = webView.settings.userAgentString.orEmpty()
                val cookies = runCatching { CookieManager.getInstance().getCookie(pageUrl).orEmpty() }.getOrDefault("")
                if (TelegramWebVideoEngine.isTelegramPageUrl(pageUrl)) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
                }
                val parsed = WebInteractiveVideoSelector.parseItemsArray(rawJson, pageUrl, cookies, ua, activeWebTabId)
                val existingKeys = cur.items.map { it.key }.toHashSet()
                val nextItems = cur.items + parsed.filter { it.key !in existingKeys }
                val nextState = cur.copy(items = nextItems)
                videoSelection = nextState
                syncVideoSelectionToWebView(nextState, activateIfNeeded = false)
            }
        }
        webHolder.onInteractiveDeselectAllVideos = {
            val cur = videoSelectionLatest
            if (cur.isActive && !cur.isDownloading) {
                val nextState = cur.copy(items = emptyList())
                videoSelection = nextState
                syncVideoSelectionToWebView(nextState, activateIfNeeded = false)
            }
        }
        webHolder.onInteractiveVideoDetectedCount = { count ->
            val cur = videoSelectionLatest
            if (cur.isActive) {
                videoSelection = cur.copy(detectedOnPageCount = count)
            }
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

        var lastShieldUrl = ""
        var lastShieldAtMs = 0L

        fun injectAdGuardShield(targetWebView: WebView?, pageUrl: String?) {
            if (!adGuardEnabledState && !braveShieldsEnabledState && !blockPopupsState) return
            val now = SystemClock.elapsedRealtime()
            val normalizedPageUrl = pageUrl.orEmpty()
            if (normalizedPageUrl == lastShieldUrl && (now - lastShieldAtMs) < 750L) return
            lastShieldUrl = normalizedPageUrl
            lastShieldAtMs = now
            val currentHost = AdGuardDnsBlocker.extractHost(normalizedPageUrl).orEmpty()
            if (currentHost.isNotBlank() && currentHost == allowOnceHostState) {
                return
            }
            val script = if (braveShieldsEnabledState) {
                BraveShieldsEngine.buildBraveShieldsScript(
                    blockPopups = blockPopupsState,
                    aggressive = braveShieldsAggressiveState
                )
            } else {
                AdGuardDnsBlocker.buildCosmeticAndPopupShieldJs(blockPopupsState)
            }
            targetWebView?.evaluateJavascript(script, null)
        }

        val recentMainRedirectKeys = ArrayDeque<Pair<Long, String>>()

        fun isRedirectLoopingMainNav(rawUrl: String): Boolean {
            val now = SystemClock.elapsedRealtime()
            val norm = rawUrl.substringBefore('#')
            while (recentMainRedirectKeys.isNotEmpty() && now - recentMainRedirectKeys.first().first > 6_000L) {
                recentMainRedirectKeys.removeFirst()
            }
            recentMainRedirectKeys.addLast(now to norm)
            val sameCount = recentMainRedirectKeys.count { it.second == norm }
            if (sameCount >= 4) return true
            if (recentMainRedirectKeys.size >= 10) {
                val distinctHosts = recentMainRedirectKeys.mapNotNull { AdGuardDnsBlocker.extractHost(it.second) }.toSet()
                if (distinctHosts.size <= 3) return true
            }
            return false
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                val recoverUrl = activeLoadedUrlState.ifBlank { currentUrl.orEmpty() }
                val didCrash = detail?.didCrash() == true
                webHolder.handleRenderProcessGone(activeWebTabId, view)
                isPageLoading = false
                loadProgress = 0
                if (recoverUrl.isNotBlank() && recoverUrl != "about:blank") {
                    rendererCrashNotice = if (didCrash) {
                        s.t("La página consumió demasiada memoria y se recuperó automáticamente.", "The page ran out of memory and was recovered automatically.")
                    } else {
                        s.t("Pestaña reciclada por el sistema para evitar que se cierre la app.", "Tab recycled by the system to prevent an app crash.")
                    }
                    webViewGeneration++
                    showMessageState(
                        s.t("Página recuperada sin cerrar la app", "Page recovered without closing the app")
                    )
                } else {
                    webViewGeneration++
                }
                return true
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return try {
                    val reqUrl = request?.url?.toString().orEmpty()
                    if (reqUrl.isBlank()) return false
                    if ((blockPopupsState || adGuardEnabledState || braveShieldsEnabledState) &&
                        AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)
                    ) {
                        view?.post { onIncrementBlocked() }
                        return true
                    }
                    if (!reqUrl.startsWith("http://", true) &&
                        !reqUrl.startsWith("https://", true) &&
                        !reqUrl.startsWith("about:", true) &&
                        !reqUrl.startsWith("blob:", true) &&
                        !reqUrl.startsWith("data:", true)
                    ) {
                        runCatching {
                            val intent = if (reqUrl.startsWith("intent://", true)) {
                                Intent.parseUri(reqUrl, Intent.URI_INTENT_SCHEME).apply {
                                    addCategory(Intent.CATEGORY_BROWSABLE)
                                    component = null
                                    selector = null
                                }
                            } else {
                                Intent(Intent.ACTION_VIEW, Uri.parse(reqUrl))
                            }
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            if (intent.resolveActivity(context.packageManager) != null) {
                                context.startActivity(intent)
                            }
                        }
                        return true
                    }
                    val host = request?.url?.host?.lowercase().orEmpty()
                    val allowedOnce = host.isNotBlank() && host == allowOnceHostState
                    val currentGalleryUrl = activeLoadedUrlState

                    if (BraveShieldsEngine.isAdParkedDownloadHost(host)) {
                        view?.post {
                            onIncrementBlocked()
                            if (request?.isForMainFrame == true) {
                                view.stopLoading()
                            }
                            resolveGalleryZipFallbackOrPrompt(view, currentGalleryUrl, reqUrl)
                        }
                        return true
                    }

                    val shieldActive = adGuardEnabledState || braveShieldsEnabledState
                    if (shieldActive && !allowedOnce && !TelegramWebVideoEngine.isTelegramHost(host) && (
                            (adGuardEnabledState && AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) ||
                                AdGuardDnsBlocker.isAdRequestUrl(reqUrl, currentGalleryUrl) ||
                                BraveShieldsEngine.isBlockedRequest(
                                    url = reqUrl,
                                    host = host,
                                    pageUrl = currentGalleryUrl,
                                    braveEnabled = braveShieldsEnabledState,
                                    aggressive = braveShieldsAggressiveState
                                )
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
                    if (isInteractiveSelectionActive && request?.isForMainFrame == true) {
                        val hitType = view?.hitTestResult?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                        if (hitType == WebView.HitTestResult.IMAGE_TYPE ||
                            hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                        ) {
                            return true
                        }
                    }
                    if (reqUrl.startsWith("blob:", ignoreCase = true) ||
                        reqUrl.startsWith("data:", ignoreCase = true) ||
                        isDirectDownloadDocumentUrl(reqUrl)
                    ) {
                        queueExternalHttpDownload(
                            url = reqUrl,
                            userAgent = runCatching { view?.settings?.userAgentString }.getOrNull()
                        )
                        return true
                    }
                    if (request?.isForMainFrame == true && looksLikeDownloadEndpoint(reqUrl) &&
                        !AdGuardDnsBlocker.isSearchEngineHost(host) &&
                        !verifiedNormalHtmlUrls.remove(reqUrl)
                    ) {
                        probeDownloadEndpointOrGalleryFallback(view, reqUrl, currentGalleryUrl)
                        return true
                    }
                    if (request?.isForMainFrame == true && request.isRedirect && isRedirectLoopingMainNav(reqUrl)) {
                        view?.stopLoading()
                        showMessageState(
                            s.t(
                                "Bucle de redirección detenido. Si es una descarga ZIP, mantén pulsado el botón y elige descargar o revisa tu sesión.",
                                "Redirect loop stopped. If this is a ZIP download, long-press the link or verify your session."
                            )
                        )
                        return true
                    }
                    false
                } catch (_: Throwable) {
                    true
                }
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                return try {
                    val reqUrl = request?.url?.toString().orEmpty()
                    val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                    val currentUrlSnapshot = webHolder.ioActiveLoadedUrl
                    val adGuardOn = webHolder.ioAdGuardEnabled
                    val braveOn = webHolder.ioBraveShieldsEnabled
                    val braveAggressive = webHolder.ioBraveShieldsAggressive
                    val allowedOnce = host == webHolder.ioAllowOnceHost
                    val tabIdSnapshot = webHolder.ioActiveTabId
                    val isImageReq = reqUrl.startsWith("http", ignoreCase = true) &&
                        (request.requestHeaders?.get("Sec-Fetch-Dest").equals("image", ignoreCase = true) ||
                            SNIFFED_IMAGE_EXT_REGEX.containsMatchIn(reqUrl))

                    val isShieldOn = adGuardOn || braveOn
                    val shouldBlock = isShieldOn && !allowedOnce &&
                        !TelegramWebVideoEngine.isTelegramHost(host) &&
                        !(isImageReq && AdGuardDnsBlocker.isSafeBypassHost(host)) && (
                        (adGuardOn && AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) ||
                            AdGuardDnsBlocker.isAdRequestUrl(reqUrl, currentUrlSnapshot) ||
                            BraveShieldsEngine.isBlockedRequest(
                                url = reqUrl,
                                host = host,
                                pageUrl = currentUrlSnapshot,
                                braveEnabled = braveOn,
                                aggressive = braveAggressive
                            )
                        )
                    if (shouldBlock) {
                        pendingBlockedCount.incrementAndGet()
                        if (request.isForMainFrame) {
                            view?.post {
                                if (!webHolder.isWebViewDead(view)) {
                                    blockedMainHost = host
                                }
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
                    if (isImageReq) {
                        webHolder.recordSniffedImage(tabIdSnapshot, reqUrl)
                    } else if (UniversalPageVideoEngine.looksLikeVideoRequest(reqUrl, request.requestHeaders)) {
                        val uaHeader = request.requestHeaders?.get("User-Agent").orEmpty()
                        val refHeader = request.requestHeaders?.get("Referer").orEmpty().ifBlank { currentUrlSnapshot }
                        val acceptHdr = request.requestHeaders?.entries
                            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value.orEmpty()
                        val fetchDestHdr = request.requestHeaders?.entries
                            ?.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }?.value.orEmpty()
                        val mimeHint = when {
                            acceptHdr.contains("mpegurl", ignoreCase = true) -> "application/x-mpegURL"
                            acceptHdr.contains("dash+xml", ignoreCase = true) -> "application/dash+xml"
                            fetchDestHdr.equals("video", ignoreCase = true) || acceptHdr.contains("video/", ignoreCase = true) -> "video/mp4"
                            else -> ""
                        }
                        webHolder.recordSniffedVideo(
                            tabIdSnapshot,
                            SniffedVideoStream(url = reqUrl, referer = refHeader, userAgent = uaHeader, mimeHint = mimeHint)
                        )
                    }
                    null
                } catch (_: Throwable) {
                    null
                }
            }

            override fun onLoadResource(view: WebView?, url: String?) {
                super.onLoadResource(view, url)
                if (webHolder.isWebViewDead(view)) return
                val u = url.orEmpty()
                if (UniversalPageVideoEngine.looksLikeVideoRequest(u, null)) {
                    webHolder.recordSniffedVideo(
                        webHolder.ioActiveTabId,
                        SniffedVideoStream(
                            url = u,
                            referer = webHolder.ioActiveLoadedUrl,
                            userAgent = runCatching { view?.settings?.userAgentString.orEmpty() }.getOrDefault("")
                        )
                    )
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (webHolder.isWebViewDead(view)) return
                pilotPageStartedSeq++
                isPageLoading = true
                blockedMainHost = null
                rendererCrashNotice = null
                webHolder.clearSniffedVideos(activeWebTabId)
                webHolder.clearSniffedImages(activeWebTabId)
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                    if (!autoPilotActiveState) {
                        updateTabMetaState(null, url, null, null, null)
                    }
                }
                canGoBack = runCatching { view?.canGoBack() == true }.getOrDefault(false)
                canGoForward = runCatching { view?.canGoForward() == true }.getOrDefault(false)
                runCatching { view?.evaluateJavascript(blobHookJs, null) }
                runCatching { view?.evaluateJavascript(UniversalPageVideoEngine.NETWORK_HOOK_JS, null) }
                if (TelegramWebVideoEngine.isTelegramPageUrl(url)) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, view)
                    runCatching { view?.evaluateJavascript(TelegramWebVideoEngine.TELEGRAM_EARLY_HOOK_JS, null) }
                }
                injectAdGuardShield(view, url)
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (webHolder.isWebViewDead(view)) return
                runCatching { view?.evaluateJavascript(blobHookJs, null) }
                runCatching { view?.evaluateJavascript(UniversalPageVideoEngine.NETWORK_HOOK_JS, null) }
                if (TelegramWebVideoEngine.isTelegramPageUrl(url)) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, view)
                    runCatching { view?.evaluateJavascript(TelegramWebVideoEngine.TELEGRAM_EARLY_HOOK_JS, null) }
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (webHolder.isWebViewDead(view)) return
                runCatching { view?.evaluateJavascript(blobHookJs, null) }
                runCatching { view?.evaluateJavascript(UniversalPageVideoEngine.NETWORK_HOOK_JS, null) }
                if (TelegramWebVideoEngine.isTelegramPageUrl(url)) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, view)
                    runCatching { view?.evaluateJavascript(TelegramWebVideoEngine.TELEGRAM_EARLY_HOOK_JS, null) }
                }
                injectAdGuardShield(view, url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (webHolder.isWebViewDead(view)) return
                pilotPageFinishedSeq++
                pilotLastFinishedUrl = url.orEmpty()
                isPageLoading = false
                loadProgress = 100
                runCatching { view?.evaluateJavascript("window.__kuroPilotPageLoaded = true;", null) }
                runCatching { view?.evaluateJavascript(blobHookJs, null) }
                runCatching { view?.evaluateJavascript(UniversalPageVideoEngine.NETWORK_HOOK_JS, null) }
                if (TelegramWebVideoEngine.isTelegramPageUrl(url)) {
                    TelegramWebVideoEngine.registerWebView(activeWebTabId, view)
                    runCatching { view?.evaluateJavascript(TelegramWebVideoEngine.TELEGRAM_EARLY_HOOK_JS, null) }
                }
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
                val resolvedTitle = runCatching { view?.title.orEmpty() }.getOrDefault("")
                pageTitle = resolvedTitle
                canGoBack = runCatching { view?.canGoBack() == true }.getOrDefault(false)
                canGoForward = runCatching { view?.canGoForward() == true }.getOrDefault(false)
                val cachedFavPath = resolveCachedFaviconFile(context, url)?.absolutePath
                if (!autoPilotActiveState) {
                    updateTabMetaState(resolvedTitle, url, null, null, cachedFavPath)
                }

                if (!autoPilotActiveState && !incognitoModeState && !url.isNullOrBlank() && url != "about:blank" && blockedMainHost == null) {
                    recordHistoryState(resolvedTitle, url)
                }

                val scrollToRestore = pendingRestoreScrollState
                if (scrollToRestore > 0 && view != null) {
                    consumeRestoreScrollState()
                    view.postDelayed({
                        if (!webHolder.isWebViewDead(view)) {
                            runCatching { view.scrollTo(0, scrollToRestore) }
                        }
                    }, 240L)
                }

                if (webTranslationEnabledState && url != null && url != "about:blank" && blockedMainHost == null) {
                    view?.postDelayed({
                        if (!webHolder.isWebViewDead(view) && webTranslationEnabledState) {
                            applyInPageTranslationState(true, webTranslationTargetLangState)
                        }
                    }, 280L)
                }

                if (isInteractiveSelectionActive && !autoPilotActiveState && url != null && url != "about:blank" && blockedMainHost == null) {
                    view?.postDelayed({
                        val latest = interactiveSelectionLatest
                        if (!webHolder.isWebViewDead(view) && latest.isActive && !latest.isPreparingDownload && !isCreatingWebMangaLatest && !interactiveSelectionMinimizedLatest) {
                            syncInteractiveSelectionToWebView(latest, activateIfNeeded = true)
                        }
                    }, 220L)
                }

                if (isVideoSelectionActive && !autoPilotActiveState && url != null && url != "about:blank" && blockedMainHost == null) {
                    view?.postDelayed({
                        val latestV = videoSelectionLatest
                        if (!webHolder.isWebViewDead(view) && latestV.isActive && !latestV.isDownloading) {
                            syncVideoSelectionToWebView(latestV, activateIfNeeded = true)
                        }
                    }, 220L)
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
                    updateTabMetaState(title, null, null, null, null)
                }
            }

            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                if (webHolder.isWebViewDead(view)) return
                val pageUrlNow = runCatching { view?.url }.getOrNull() ?: activeLoadedUrlState
                if (icon == null || pageUrlNow.isBlank()) return
                ioScope.launch(Dispatchers.IO) {
                    val savedPath = saveFaviconBitmapToCache(context, pageUrlNow, icon)
                    if (!savedPath.isNullOrBlank()) {
                        withContext(Dispatchers.Main) {
                            updateTabMetaState(null, null, null, null, savedPath)
                        }
                    }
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
                val sourceUrl = activeLoadedUrlState
                val sourceHost = AdGuardDnsBlocker.extractHost(sourceUrl).orEmpty()
                val refererHeaders = if (sourceUrl.isNotBlank()) mapOf("Referer" to sourceUrl) else emptyMap()
                val hitResult = runCatching { view?.hitTestResult }.getOrNull()
                val hitType = hitResult?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                val hitExtra = hitResult?.extra.orEmpty()
                if (hitExtra.isNotBlank() && (hitExtra.startsWith("http://", true) || hitExtra.startsWith("https://", true))) {
                    if (isDirectDownloadDocumentUrl(hitExtra)) {
                        queueExternalHttpDownload(
                            url = hitExtra,
                            userAgent = runCatching { view?.settings?.userAgentString }.getOrNull()
                        )
                        return false
                    }
                    val hitHostDirect = AdGuardDnsBlocker.extractHost(hitExtra).orEmpty()
                    if (BraveShieldsEngine.isAdParkedDownloadHost(hitHostDirect)) {
                        onIncrementBlocked()
                        resolveGalleryZipFallbackOrPrompt(view, sourceUrl, hitExtra)
                        return false
                    }
                    // If target="_blank" hits a download endpoint (/download, zip, etc.), let popup WebView resolve headers/DownloadListener without leaving or looping the gallery page
                    val transportHint = resultMsg?.obj as? WebView.WebViewTransport
                    if (!looksLikeDownloadEndpoint(hitExtra) || transportHint == null) {
                        if (view != null && !webHolder.isWebViewDead(view)) {
                            runCatching { view.loadUrl(hitExtra, refererHeaders) }
                        }
                        return false
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                if (!webHolder.tryAcquirePopupSlot()) {
                    return false
                }

                val popupBlocked = AtomicBoolean(false)
                val popupDisposed = AtomicBoolean(false)
                val popupHopCount = AtomicInteger(0)
                val popup = runCatching {
                    WebView(context).apply {
                        this.settings.javaScriptEnabled = true
                        this.settings.domStorageEnabled = true
                        this.settings.loadsImagesAutomatically = false
                        this.settings.blockNetworkImage = true
                        this.settings.userAgentString = view?.settings?.userAgentString
                        runCatching {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                        }
                    }
                }.getOrNull() ?: run {
                    webHolder.releasePopupSlot()
                    return false
                }

                fun disposePopup() {
                    if (!popupDisposed.compareAndSet(false, true)) return
                    webHolder.releasePopupSlot()
                    popup.post {
                        runCatching { popup.webViewClient = WebViewClient() }
                        runCatching { popup.webChromeClient = null }
                        runCatching { popup.stopLoading() }
                        runCatching { popup.removeAllViews() }
                        runCatching { (popup.parent as? ViewGroup)?.removeView(popup) }
                        runCatching { popup.destroy() }
                    }
                }
                // Safety auto-cleanup so leaked invisible popups never pile up in RAM
                popup.postDelayed({ disposePopup() }, 18_000L)

                popup.setDownloadListener { dlUrl, ua, disposition, mime, len ->
                    queueExternalHttpDownload(dlUrl, disposition, mime, len, ua)
                    disposePopup()
                }
                popup.webChromeClient = object : WebChromeClient() {
                    override fun onCloseWindow(window: WebView?) {
                        disposePopup()
                    }
                }
                popup.webViewClient = object : WebViewClient() {
                    override fun onRenderProcessGone(pv: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                        disposePopup()
                        return true
                    }

                    override fun shouldOverrideUrlLoading(pv: WebView?, req: WebResourceRequest?): Boolean {
                        return try {
                            val nextUrl = req?.url?.toString().orEmpty()
                            if ((blockPopupsState || adGuardEnabledState || braveShieldsEnabledState) &&
                                AdGuardDnsBlocker.isMaliciousRedirectScheme(nextUrl)
                            ) {
                                popupBlocked.set(true)
                                onIncrementBlocked()
                                disposePopup()
                                return true
                            }
                            val host = req?.url?.host?.lowercase().orEmpty()
                            if (BraveShieldsEngine.isAdParkedDownloadHost(host)) {
                                popupBlocked.set(true)
                                onIncrementBlocked()
                                disposePopup()
                                resolveGalleryZipFallbackOrPrompt(view, sourceUrl, nextUrl)
                                return true
                            }
                            val allowedOnce = host.isNotBlank() && host == allowOnceHostState
                            val shieldActive = adGuardEnabledState || braveShieldsEnabledState
                            if (shieldActive && !allowedOnce && (
                                    (adGuardEnabledState && AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) ||
                                        AdGuardDnsBlocker.isAdRequestUrl(nextUrl, sourceUrl) ||
                                        BraveShieldsEngine.isBlockedRequest(
                                            url = nextUrl,
                                            host = host,
                                            pageUrl = sourceUrl,
                                            braveEnabled = braveShieldsEnabledState,
                                            aggressive = braveShieldsAggressiveState
                                        )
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
                                queueExternalHttpDownload(
                                    url = nextUrl,
                                    userAgent = runCatching { pv?.settings?.userAgentString }.getOrNull()
                                )
                                disposePopup()
                                return true
                            }
                            if (nextUrl.startsWith("http://", true) || nextUrl.startsWith("https://", true)) {
                                if (popupHopCount.incrementAndGet() > 8) {
                                    popupBlocked.set(true)
                                    disposePopup()
                                    return true
                                }
                                if (blockPopupsState && !allowedOnce) {
                                    val isThirdParty = AdGuardDnsBlocker.isThirdPartyUrl(nextUrl, sourceUrl)
                                    val hitHost = AdGuardDnsBlocker.extractHost(hitExtra)
                                    val isAnchorMatch = (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                        hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                                        !hitHost.isNullOrBlank() &&
                                        AdGuardDnsBlocker.registrableBaseDomain(hitHost) == AdGuardDnsBlocker.registrableBaseDomain(host)
                                    val isTrustedSourceOrDest = AdGuardDnsBlocker.isSearchEngineHost(sourceHost) ||
                                        AdGuardDnsBlocker.isSafeBypassHost(host) ||
                                        looksLikeDownloadEndpoint(nextUrl)
                                    if (isThirdParty && !isAnchorMatch && !isTrustedSourceOrDest) {
                                        popupBlocked.set(true)
                                        onIncrementBlocked()
                                        disposePopup()
                                        return true
                                    }
                                }
                                // Let Chromium execute the popup request naturally (preserving Referer, POST forms, cookies, and redirects)
                                // so popup.setDownloadListener catches Content-Disposition / application/zip responses cleanly.
                                return false
                            }
                            true
                        } catch (_: Throwable) {
                            disposePopup()
                            true
                        }
                    }

                    override fun shouldInterceptRequest(pv: WebView?, req: WebResourceRequest?): WebResourceResponse? {
                        return try {
                            val reqUrl = req?.url?.toString().orEmpty()
                            val host = req?.url?.host?.lowercase() ?: return null
                            val allowedOnce = host == webHolder.ioAllowOnceHost
                            if (webHolder.ioAdGuardEnabled && !allowedOnce && (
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
                            null
                        } catch (_: Throwable) {
                            null
                        }
                    }

                    override fun onPageStarted(pv: WebView?, url: String?, favicon: Bitmap?) {
                        if (popupBlocked.get() || popupDisposed.get()) {
                            disposePopup()
                            return
                        }
                        val u = url.orEmpty()
                        if (u.startsWith("blob:", true) || u.startsWith("data:", true) || isDirectDownloadDocumentUrl(u)) {
                            queueExternalHttpDownload(
                                url = u,
                                userAgent = runCatching { pv?.settings?.userAgentString }.getOrNull()
                            )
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
                    }

                    override fun onPageFinished(pv: WebView?, url: String?) {
                        if (popupBlocked.get() || popupDisposed.get()) return
                        val settledUrl = url.orEmpty()
                        if (!settledUrl.startsWith("http://", true) && !settledUrl.startsWith("https://", true)) return
                        // Give JS redirects or delayed blob downloads a short window to trigger before promoting to main tab
                        pv?.postDelayed({
                            if (popupBlocked.get() || popupDisposed.get()) return@postDelayed
                            val latestUrl = runCatching { pv.url.orEmpty() }.getOrDefault(settledUrl)
                            if (latestUrl.startsWith("http://", true) || latestUrl.startsWith("https://", true)) {
                                if (!latestUrl.equals(sourceUrl, ignoreCase = true) && view != null && !webHolder.isWebViewDead(view)) {
                                    view.post {
                                        if (!webHolder.isWebViewDead(view)) {
                                            runCatching { view.loadUrl(latestUrl, refererHeaders) }
                                        }
                                    }
                                }
                            }
                            disposePopup()
                        }, 450L)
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
            webHolder.onInteractiveToggleImage = null
            webHolder.onInteractiveSelectAll = null
            webHolder.onInteractiveDeselectAll = null
            webHolder.onInteractiveDetectedCount = null
            webHolder.onInteractiveAssetsPrepared = null
            webHolder.onInteractiveToggleVideo = null
            webHolder.onInteractiveSelectAllVideos = null
            webHolder.onInteractiveDeselectAllVideos = null
            webHolder.onInteractiveVideoDetectedCount = null
            webView.evaluateJavascript("window.__kuroSelectMode && window.__kuroSelectMode.destroy();", null)
            webView.evaluateJavascript("window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.destroy();", null)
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

    LaunchedEffect(activeWebTabId, webViewGeneration, currentUrl) {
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
    val imagesCapturedCb by rememberUpdatedState(onImagesCaptured)
    val isScanningLatest by rememberUpdatedState(isScanning)
    val activeCaptureJobLatest by rememberUpdatedState(activeCaptureJob)
    val extractionProgressLatest by rememberUpdatedState(extractionProgressText)

    LaunchedEffect(autoPilotState.taskId, autoPilotState.completedChaptersCount) {
        if (autoPilotState.completedChaptersCount > 0 && autoPilotState.taskId.isNotBlank()) {
            pilotChapterPlusOneText = s.t("Capítulo + 1", "Chapter + 1")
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
            autoPilotFailedCb(autoPilotState.taskId, chapterIdx, s.t("La URL del capítulo está vacía", "Chapter URL is empty"))
            return@LaunchedEffect
        }

        val previousLiveUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
        val baselineStarted = pilotPageStartedSeq
        val baselineFinished = pilotPageFinishedSeq
        autoPilotStepCb(
            MangaAutoPilotStep.NAVEGANDO,
            s.t("Cap. ${chapterIdx + 1}/$totalChapters: Navegando a ${chapter.title}…", "Ch. ${chapterIdx + 1}/$totalChapters: Navigating to ${chapter.title}…")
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
            s.t("Cap. ${chapterIdx + 1}/$totalChapters: Esperando carga completa…", "Ch. ${chapterIdx + 1}/$totalChapters: Waiting for full load…")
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
                    autoPilotStatusCb(s.t("AdGuard bloqueó $blockedHostNow. Toca Permitir y Seguir.", "AdGuard blocked $blockedHostNow. Tap Allow and Resume."))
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
            autoPilotStatusCb(s.t("Cap. ${chapterIdx + 1}/$totalChapters: Preparando texto…", "Ch. ${chapterIdx + 1}/$totalChapters: Preparing text…"))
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

            autoPilotStatusCb(s.t("Cap. ${chapterIdx + 1}/$totalChapters: Reconociendo texto…", "Ch. ${chapterIdx + 1}/$totalChapters: Recognizing text…"))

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
                autoPilotStatusCb(
                    s.t(
                        "Cap. ${chapterIdx + 1}: Página protegida (${novelDraft.protectionReason ?: "verificación requerida"}). Resuelve y toca Seguir.",
                        "Ch. ${chapterIdx + 1}: Protected page (${novelDraft.protectionReason ?: "verification required"}). Solve and tap Resume."
                    )
                )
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
                    title = chapter.title.ifBlank { validChs.first().title.ifBlank { s.t("Capítulo ${chapterIdx + 1}", "Chapter ${chapterIdx + 1}") } },
                    htmlBody = combinedHtml,
                    wordCount = totalWords,
                    selected = true
                )
                autoPilotStatusCb(s.t("Cap. ${chapterIdx + 1}/$totalChapters: Capítulo + 1 ($totalWords pal.)", "Ch. ${chapterIdx + 1}/$totalChapters: Chapter + 1 ($totalWords words)"))
                delay(220L)
                if (!isActive) return@LaunchedEffect
                autoPilotNovelExtractedCb(
                    autoPilotState.taskId,
                    chapterIdx,
                    primaryCh,
                    novelDraft
                )
            } else {
                autoPilotStatusCb(s.t("Cap. ${chapterIdx + 1}/$totalChapters: Sin texto legible, omitiendo…", "Ch. ${chapterIdx + 1}/$totalChapters: No readable text, skipping…"))
                delay(200L)
                if (!isActive) return@LaunchedEffect
                autoPilotSkippedCb(autoPilotState.taskId, chapterIdx, s.t("Sin texto legible de novela en el capítulo", "No readable novel text in chapter"))
            }
            return@LaunchedEffect
        }

        // Captura automática completamente invisible para Manga por URL (sin abrir menús ni simular botones)
        while (isActive && (isScanningLatest || activeCaptureJobLatest?.isActive == true)) {
            delay(150L)
        }
        if (!isActive) return@LaunchedEffect

        autoPilotStepCb(
            MangaAutoPilotStep.ACTIVANDO_CAPTURA,
            s.t("Cap. ${chapterIdx + 1}/$totalChapters: Reconociendo imágenes…", "Ch. ${chapterIdx + 1}/$totalChapters: Scanning images…")
        )
        val capturedPageUrl = withContext(Dispatchers.Main) { webView.url?.takeIf { it.isNotBlank() } ?: targetUrl }
        val capturedPageTitle = withContext(Dispatchers.Main) { webView.title?.takeIf { it.isNotBlank() } ?: chapter.title }
        val useAutoScroll = settings.webCaptureAutoScrollEnabled

        withContext(Dispatchers.Main) {
            showCaptureMenu = false
            isScanning = true
            extractionProgressText = s.t("Reconociendo imágenes…", "Scanning images…")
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
                                s.t("Reconociendo imágenes ($done/$total)…", "Scanning images ($done/$total)…")
                            } else {
                                s.t("Reconociendo imágenes…", "Scanning images…")
                            }
                        }
                    )
                    withContext(Dispatchers.Main) {
                        isScanning = false
                        extractionProgressText = null
                        activeCaptureJob = null
                        if (draft == null || draft.images.isEmpty()) {
                            autoPilotFailedCb(
                                autoPilotState.taskId,
                                chapterIdx,
                                s.t("No se encontraron imágenes descargables en este capítulo.", "No downloadable images found in this chapter.")
                            )
                        } else {
                            imagesCapturedCb(draft)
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
                        autoPilotFailedCb(
                            autoPilotState.taskId,
                            chapterIdx,
                            e.message ?: s.t("Error al reconocer imágenes de este capítulo.", "Error scanning images for this chapter.")
                        )
                    }
                }
            }
        }
        delay(120L)

        // Esperar a que finalice la captura interna antes de pasar al siguiente capítulo
        autoPilotStepCb(
            MangaAutoPilotStep.ESPERANDO_CAPTURA,
            s.t("Cap. ${chapterIdx + 1}/$totalChapters: Reconociendo imágenes…", "Ch. ${chapterIdx + 1}/$totalChapters: Scanning images…")
        )
        val captureStartMono = SystemClock.elapsedRealtime()
        var lastReportedCaptureProgress = ""
        while (isActive && (isScanningLatest || activeCaptureJobLatest?.isActive == true)) {
            val curProg = extractionProgressLatest.orEmpty()
            if (curProg.isNotBlank() && curProg != lastReportedCaptureProgress) {
                lastReportedCaptureProgress = curProg
                autoPilotStepCb(
                    MangaAutoPilotStep.ESPERANDO_CAPTURA,
                    s.t("Cap. ${chapterIdx + 1}/$totalChapters: $curProg", "Ch. ${chapterIdx + 1}/$totalChapters: $curProg")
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
                    s.t("Tiempo de espera agotado al reconocer imágenes de este capítulo.", "Timed out while scanning images for this chapter.")
                )
                return@LaunchedEffect
            }
            delay(150L)
        }

        // Esperar brevemente a que KuroViewModel procese la entrega del capítulo extraído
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
                s.t("No se encontraron imágenes descargables en este capítulo.", "No downloadable images found in this chapter.")
            )
        }
    }

    BackHandler(enabled = interactiveSelection.isActive && !interactiveSelectionMinimized) {
        if (interactiveSelection.isPreparingDownload || isCreatingWebManga) {
            minimizeInteractiveSelectionToBackground()
        } else {
            closeInteractiveSelection(cleanWebView = true)
        }
    }

    BackHandler(enabled = videoSelection.isActive) {
        if (videoSelectionLatest.isDownloading) {
            onCancelSelectedWebVideos()
        }
        closeVideoSelection(cleanWebView = true)
    }

    BackHandler(enabled = currentUrl != null && !interactiveSelection.isActive && !videoSelection.isActive) {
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
        // 1. Barra Superior estilo Google Chrome (mínima en inicio; omnibox compacto en páginas; menú ⋮ arriba a la derecha)
        val chromeSurfaceColor = if (incognitoMode) kuro.bgElevated else kuro.bgBase
        Surface(
            color = if (currentUrl == null) chromeSurfaceColor else kuro.bgSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    // Home button (always top-left, like Chrome)
                    IconButton(
                        onClick = {
                            if (settings.webHomepageMode == "custom" && settings.webHomepageUrl.isNotBlank() && currentUrl == null) {
                                val target = resolveUrlOrSearch(settings.webHomepageUrl, settings.webSearchEngine)
                                if (target != null) {
                                    blockedMainHost = null
                                    allowOnceHost = null
                                    onOpenUrl(target)
                                }
                            } else {
                                onOpenUrl(null)
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("web_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = if (s.isEnglish) "Home" else "Inicio",
                            tint = if (currentUrl == null) kuro.textPrimary else kuro.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (currentUrl == null) {
                        // Start page: airy Chrome spacer + optional incognito / shield indicator
                        Spacer(modifier = Modifier.weight(1f))
                        if (incognitoMode) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
                                    .clickable { incognitoMode = false }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = kuro.textPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = s.t("Incógnito", "Incognito"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary
                                )
                            }
                        } else {
                            val braveOrange = Color(0xFFFB542B)
                            val shieldActive = settings.braveShieldsEnabled || settings.adGuardDnsEnabled
                            val pillColor = when {
                                settings.braveShieldsEnabled -> braveOrange.copy(alpha = 0.14f)
                                settings.adGuardDnsEnabled -> kuro.success.copy(alpha = 0.12f)
                                else -> kuro.bgCard
                            }
                            val tintColor = when {
                                settings.braveShieldsEnabled -> braveOrange
                                settings.adGuardDnsEnabled -> kuro.success
                                else -> kuro.textMuted
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(pillColor)
                                    .border(0.8.dp, tintColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                    .clickable { showBraveShieldsSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("web_top_security_indicator")
                            ) {
                                Icon(
                                    imageVector = if (shieldActive) Icons.Default.Shield else Icons.Default.GppBad,
                                    contentDescription = s.t("Escudos Brave", "Brave Shields"),
                                    tint = tintColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = when {
                                        settings.braveShieldsEnabled && adGuardBlockedCount > 0 -> "Brave · $adGuardBlockedCount"
                                        settings.braveShieldsEnabled -> "Brave"
                                        settings.adGuardDnsEnabled && adGuardBlockedCount > 0 -> "DNS · $adGuardBlockedCount"
                                        settings.adGuardDnsEnabled -> "DNS"
                                        else -> "Off"
                                    },
                                    fontFamily = KuroMonoFont,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tintColor
                                )
                            }
                        }
                    } else {
                        // Active webpage: Chrome rounded pill omnibox
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (incognitoMode) kuro.bgCard else kuro.bgInput)
                                .border(
                                    width = if (isOmniboxFocused || blockedMainHost != null) 1.3.dp else 0.8.dp,
                                    color = when {
                                        blockedMainHost != null -> kuro.danger.copy(alpha = 0.7f)
                                        isOmniboxFocused -> kuro.accent
                                        settings.webTranslationEnabled -> kuro.accent.copy(alpha = 0.55f)
                                        else -> kuro.border.copy(alpha = 0.7f)
                                    },
                                    shape = RoundedCornerShape(24.dp)
                                )
                                .padding(start = 12.dp, end = 6.dp, top = 3.dp, bottom = 3.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    blockedMainHost != null -> Icons.Default.GppBad
                                    incognitoMode && !isOmniboxFocused -> Icons.Default.VisibilityOff
                                    activeLoadedUrl.startsWith("https://") && !isOmniboxFocused -> Icons.Default.Lock
                                    !isOmniboxFocused -> Icons.Default.Public
                                    else -> Icons.Default.Search
                                },
                                contentDescription = s.t("Seguridad", "Security"),
                                tint = when {
                                    blockedMainHost != null -> kuro.danger
                                    activeLoadedUrl.startsWith("https://") && !isOmniboxFocused -> kuro.success
                                    else -> kuro.textSecondary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (omniboxText.isEmpty()) {
                                    Text(
                                        text = s.webGeneralSearchPlaceholder,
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
                                        .onFocusChanged { isOmniboxFocused = it.isFocused }
                                        .testTag("web_omnibox_input")
                                )
                            }
                            if (omniboxText.isNotEmpty() && isOmniboxFocused) {
                                IconButton(
                                    onClick = { omniboxText = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = s.t("Limpiar", "Clear"),
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else {
                                val braveOrange = Color(0xFFFB542B)
                                val shieldTint = when {
                                    blockedMainHost != null -> kuro.danger
                                    settings.braveShieldsEnabled -> braveOrange
                                    settings.adGuardDnsEnabled -> kuro.success
                                    else -> kuro.textMuted
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(shieldTint.copy(alpha = if (settings.braveShieldsEnabled || blockedMainHost != null) 0.14f else 0.08f))
                                        .clickable { showBraveShieldsSheet = true }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                        .testTag("web_top_security_indicator")
                                ) {
                                    Icon(
                                        imageVector = if (blockedMainHost != null) Icons.Default.GppBad else Icons.Default.Shield,
                                        contentDescription = s.t("Escudos Brave", "Brave Shields"),
                                        tint = shieldTint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    if (adGuardBlockedCount > 0) {
                                        Text(
                                            text = "$adGuardBlockedCount",
                                            fontFamily = KuroMonoFont,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = shieldTint
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Reload / Stop button on active page
                        IconButton(
                            onClick = { if (isPageLoading) webView.stopLoading() else webView.reload() },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("web_reload_stop_button")
                        ) {
                            Icon(
                                imageVector = if (isPageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = if (isPageLoading) s.t("Detener", "Stop") else s.t("Recargar", "Reload"),
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Chrome-style tab counter badge ([ N ])
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { showTabSwitcherSheet = true }
                            .testTag("web_tab_switcher_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    width = 1.6.dp,
                                    color = if (currentUrl == null) kuro.textPrimary else kuro.textSecondary,
                                    shape = RoundedCornerShape(6.dp)
                                )
                        ) {
                            Text(
                                text = if (webTabs.size > 99) ":D" else "${webTabs.size}",
                                fontFamily = KuroMonoFont,
                                fontSize = if (webTabs.size > 9) 9.sp else 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (currentUrl == null) kuro.textPrimary else kuro.textSecondary
                            )
                        }
                    }

                    // Chrome-style Three-Dots Overflow Menu (⋮) containing bookmarks, history, downloads & all tools
                    Box {
                        IconButton(
                            onClick = { showChromeOverflowMenu = true },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("web_chrome_overflow_button")
                        ) {
                            Box {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = s.t("Más opciones", "More options"),
                                    tint = if (currentUrl == null) kuro.textPrimary else kuro.textSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (activeBackgroundTasksCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(kuro.accent)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showChromeOverflowMenu,
                            onDismissRequest = { showChromeOverflowMenu = false },
                            containerColor = kuro.bgCard,
                            modifier = Modifier.widthIn(min = 248.dp, max = 290.dp)
                        ) {
                            // Top icon bar inside ⋮ menu (exact Google Chrome Android layout!)
                            Row(
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        if (webView.canGoBack()) webView.goBack() else onOpenUrl(null)
                                    },
                                    enabled = currentUrl != null,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = s.t("Atrás", "Back"),
                                        tint = if (currentUrl != null) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.4f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        webView.goForward()
                                    },
                                    enabled = currentUrl != null && canGoForward,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = s.t("Adelante", "Forward"),
                                        tint = if (currentUrl != null && canGoForward) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.4f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        if (activeLoadedUrl.isNotBlank()) {
                                            onToggleBookmark(pageTitle, activeLoadedUrl)
                                        }
                                    },
                                    enabled = currentUrl != null && activeLoadedUrl.isNotBlank(),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isBookmarked) Icons.Default.Star else Icons.Default.BookmarkBorder,
                                        contentDescription = s.t("Marcador", "Bookmark"),
                                        tint = when {
                                            currentUrl == null -> kuro.textMuted.copy(alpha = 0.4f)
                                            isBookmarked -> kuro.accent
                                            else -> kuro.textPrimary
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        onOpenDownloadsTab()
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = s.tabDownloads,
                                        tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        if (currentUrl != null) {
                                            if (isPageLoading) webView.stopLoading() else webView.reload()
                                        }
                                    },
                                    enabled = currentUrl != null,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = s.t("Recargar", "Reload"),
                                        tint = if (currentUrl != null) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.4f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

                            DropdownMenuItem(
                                text = { Text(s.t("Nueva pestaña", "New tab"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Default.Add, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    onNewTab(null)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (incognitoMode) s.t("Salir de incógnito", "Exit incognito") else s.t("Nueva pestaña de incógnito", "New incognito tab"),
                                        color = kuro.textPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.VisibilityOff, null, tint = if (incognitoMode) kuro.accent else kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    incognitoMode = !incognitoMode
                                    if (incognitoMode) {
                                        onShowMessage(s.t("Modo incógnito activado (no guarda historial)", "Incognito mode enabled (no history saved)"))
                                    }
                                }
                            )
                            HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(s.t("Marcadores", "Bookmarks"), color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                                        Text("${settings.webBookmarks.size}", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.Star, null, tint = kuro.accent, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    showBookmarksSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(s.tabHistory, color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                                        Text("${settings.webHistory.size}", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.History, null, tint = kuro.infoAccent, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    showHistorySheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(s.tabDownloads, color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                                        if (activeBackgroundTasksCount > 0) {
                                            Text("$activeBackgroundTasksCount", style = MaterialTheme.typography.labelSmall, color = kuro.accent, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.CloudDownload, null, tint = if (activeBackgroundTasksCount > 0) kuro.success else kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    onOpenDownloadsTab()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.t("Fijar acceso rápido", "Pin shortcut"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Default.PushPin, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    if (currentUrl != null && activeLoadedUrl.isNotBlank()) {
                                        showSavePageDialog = true
                                    } else {
                                        showAddShortcutDialog = true
                                    }
                                }
                            )

                            HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

                            if (currentUrl != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (settings.webTranslationEnabled) {
                                                s.t("Traducir: Activo (${langOption.code.uppercase()})", "Translate: On (${langOption.code.uppercase()})")
                                            } else {
                                                s.t("Traducir página", "Translate page")
                                            },
                                            color = if (settings.webTranslationEnabled) kuro.accent else kuro.textPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Default.Translate, null, tint = if (settings.webTranslationEnabled) kuro.accent else kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        if (!settings.webTranslationEnabled) {
                                            showExternalTranslateConfirm = true
                                        } else {
                                            onUpdateSettings { it.copy(webTranslationEnabled = false) }
                                            applyInPageTranslationState(false, langOption.code)
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.t("Copiar enlace", "Copy link"), color = kuro.textPrimary) },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("url", activeLoadedUrl))
                                        onShowMessage(s.t("Enlace copiado", "Link copied"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.t("Abrir en navegador externo", "Open in external browser"), color = kuro.textPrimary) },
                                    leadingIcon = { Icon(Icons.Default.OpenInBrowser, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                    onClick = {
                                        showChromeOverflowMenu = false
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeLoadedUrl)))
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(s.t("Manga por URL", "Manga by URL"), color = kuro.textPrimary) },
                                leadingIcon = { Icon(Icons.Default.Collections, null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    onOpenAutoMangaPipeline(activeLoadedUrl.takeIf { it.startsWith("http") }.orEmpty())
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.t("Novela por URL", "Novel by URL"), color = kuro.textPrimary) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    onOpenAutoNovelPipeline(activeLoadedUrl.takeIf { it.startsWith("http") }.orEmpty())
                                }
                            )

                            HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))

                            val braveOrange = Color(0xFFFB542B)
                            val shieldsOn = settings.braveShieldsEnabled || settings.adGuardDnsEnabled
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = when {
                                            settings.braveShieldsEnabled -> s.t("Escudos Brave ($adGuardBlockedCount)", "Brave Shields ($adGuardBlockedCount)")
                                            settings.adGuardDnsEnabled -> s.t("AdGuard DNS ($adGuardBlockedCount)", "AdGuard DNS ($adGuardBlockedCount)")
                                            else -> s.t("Escudos Brave: Apagado", "Brave Shields: Off")
                                        },
                                        color = if (settings.braveShieldsEnabled) braveOrange else if (shieldsOn) kuro.success else kuro.textPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Shield,
                                        null,
                                        tint = if (settings.braveShieldsEnabled) braveOrange else if (shieldsOn) kuro.success else kuro.textMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    showBraveShieldsSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.t("Borrar caché 100% (con sesiones)", "Clear 100% cache (keep logins)"), color = kuro.accent, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    onClearWebCacheOnly()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.t("Borrar cookies y caché", "Clear cookies & cache"), color = kuro.danger) },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    showClearCookiesConfirm = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.t("Configuración", "Settings"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Default.Settings, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    showBrowserSettingsSheet = true
                                }
                            )
                        }
                    }
                }

                if (currentUrl != null) {
                    HorizontalDivider(color = kuro.border.copy(alpha = 0.65f), thickness = 0.7.dp)
                }

                if (currentUrl != null && isPageLoading && loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = kuro.accent,
                        trackColor = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }
            }
        }

        // Subtle recovery notice if Chromium renderer crashed on a heavy webpage (instead of closing the app)
        AnimatedVisibility(visible = rendererCrashNotice != null && currentUrl != null) {
            Surface(
                color = kuro.bgElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.6.dp, kuro.accent.copy(alpha = 0.4f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = rendererCrashNotice.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { rendererCrashNotice = null },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(Icons.Default.Close, null, tint = kuro.textMuted, modifier = Modifier.size(14.dp))
                    }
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
                        text = if (isTranslatingNow) {
                            s.t("Traduciendo (${langOption.localizedLabel(s)})...", "Translating (${langOption.localizedLabel(s)})...")
                        } else {
                            s.t("Página traducida (${langOption.localizedLabel(s)})", "Page translated (${langOption.localizedLabel(s)})")
                        },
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
                    val pagesSuffix = if (stagedWebPagesCount > 0) {
                        s.t(" ($stagedWebPagesCount págs.)", " ($stagedWebPagesCount pgs.)")
                    } else ""
                    Text(
                        text = "${stagedMangaTitle.ifBlank { s.t("Manga Web", "Web Manga") }} · $stagedWebChaptersCount ${s.t("cap.", "ch.")}$pagesSuffix",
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kuro.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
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
                        text = "${stagedNovelTitle.ifBlank { s.t("Novela Web", "Web Novel") }} · $stagedNovelChaptersCount ${s.t("cap.", "ch.")} EPUB",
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kuro.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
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

        // Persistent top bar for minimized running or unfinished image download sessions
        if (autoWebImgPilotState.isActive && (!autoWebImgPilotState.isRunning || autoWebImgPilotState.isMinimized)) {
            AutoWebImgPilotBar(
                state = autoWebImgPilotState,
                onRestore = {
                    autoWebImgPilotState = autoWebImgPilotState.copy(isMinimized = false)
                },
                onPause = {
                    autoWebImgPilotJob?.cancel()
                },
                onContinue = {
                    val ses = autoWebImgPilotState.session ?: com.example.data.web.AutoWebPageCbzPilot.loadActiveSession(context)
                    if (ses != null) {
                        if (ses.isComplete) {
                            autoWebImgPilotState = autoWebImgPilotState.copy(isMinimized = false)
                            finalizeAutoWebImgSession(ses)
                        } else {
                            if (currentUrl == null && ses.originalGalleryUrl.startsWith("http", true)) {
                                submitInput(ses.originalGalleryUrl)
                            }
                            runAutoWebImgSession(ses)
                        }
                    }
                },
                onBuildCbzNow = {
                    val ses = autoWebImgPilotState.session ?: com.example.data.web.AutoWebPageCbzPilot.loadActiveSession(context)
                    if (ses != null) {
                        autoWebImgPilotState = autoWebImgPilotState.copy(isMinimized = false)
                        finalizeAutoWebImgSession(ses)
                    }
                },
                onDiscard = {
                    autoWebImgPilotJob?.cancel()
                    com.example.data.web.AutoWebPageCbzPilot.discardSession(context)
                    autoWebImgPilotState = AutoWebImgPilotState()
                }
            )
        }

        // Centered progress screen while actively downloading (dismissable to Segundo plano or Cancelar)
        if (autoWebImgPilotState.isActive && autoWebImgPilotState.isRunning && !autoWebImgPilotState.isMinimized) {
            AutoWebImgPilotCenterDialog(
                state = autoWebImgPilotState,
                onBackground = {
                    autoWebImgPilotState = autoWebImgPilotState.copy(isMinimized = true)
                },
                onCancel = {
                    autoWebImgPilotJob?.cancel()
                }
            )
        }

        // Main Content: Chrome-inspired Start Page OR Live Multi-Tab WebView
        if (currentUrl == null) {
            WebStartPortal(
                settings = settings,
                adGuardBlockedCount = adGuardBlockedCount,
                activeBackgroundTasksCount = activeBackgroundTasksCount,
                stagedWebChaptersCount = stagedWebChaptersCount,
                stagedWebPagesCount = stagedWebPagesCount,
                stagedMangaTitle = stagedMangaTitle,
                incognitoMode = incognitoMode,
                onToggleIncognito = {
                    incognitoMode = !incognitoMode
                    if (incognitoMode) {
                        onShowMessage(s.t("Modo incógnito activado (no guarda historial)", "Incognito mode enabled (no history saved)"))
                    }
                },
                onOpenBookmarksSheet = { showBookmarksSheet = true },
                onOpenHistorySheet = { showHistorySheet = true },
                onOpenAddShortcut = { showAddShortcutDialog = true },
                onOpenStagedMangaReview = onOpenStagedMangaReview,
                onDiscardStagedManga = onDiscardStagedManga,
                onOpenUrl = { submitInput(it) },
                onUpdateSettings = onUpdateSettings,
                onToggleAdGuard = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
                onOpenBraveShields = { showBraveShieldsSheet = true },
                onOpenBackgroundTasks = onOpenBackgroundTasks,
                onOpenBrowserSettings = { showBrowserSettingsSheet = true },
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

                androidx.compose.runtime.key(activeWebTabId, webViewGeneration) {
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
                                        text = s.t("Piloto automático · ${autoPilotState.seriesTitle}", "Auto-Pilot · ${autoPilotState.seriesTitle}"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val unitLabel = if (autoPilotState.targetType == CrawlTargetType.NOVEL) {
                                        s.t("palabras", "words")
                                    } else {
                                        s.t("págs.", "pgs.")
                                    }
                                    val stepPrefix = if (autoPilotState.step != MangaAutoPilotStep.IDLE) "[${autoPilotState.step.localizedLabel(s)}] " else ""
                                    Text(
                                        text = stepPrefix + autoPilotState.statusText.ifBlank {
                                            s.t(
                                                "Cap. ${autoPilotState.currentIndex + 1}/${autoPilotState.queue.size} · ${autoPilotState.extractedPagesTotal} $unitLabel",
                                                "Ch. ${autoPilotState.currentIndex + 1}/${autoPilotState.queue.size} · ${autoPilotState.extractedPagesTotal} $unitLabel"
                                            )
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
                                            text = s.t("${autoPilotState.failedChapters.size} fallido(s)", "${autoPilotState.failedChapters.size} failed"),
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
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = kuro.accent,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 40.dp)
                                            .testTag("autopilot_retry_btn")
                                    ) {
                                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.retryWord, maxLines = 1)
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
                                        Text(if (autoPilotState.isPaused) s.t("Seguir", "Resume") else s.t("Pausar", "Pause"), maxLines = 1, color = kuro.textPrimary)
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
                                    Text(s.t("Omitir", "Skip"), maxLines = 1, color = kuro.textPrimary)
                                }
                                if (stagedWebChaptersCount > 0 && autoPilotState.targetType == CrawlTargetType.MANGA) {
                                    OutlinedButton(
                                        onClick = onFinishAutoPilotToReview,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .testTag("autopilot_finish_review_btn")
                                    ) {
                                        Text(s.t("Revisar ($stagedWebChaptersCount)", "Review ($stagedWebChaptersCount)"), maxLines = 1, color = kuro.accent)
                                    }
                                }
                                IconButton(
                                    onClick = onCancelAutoPilot,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("autopilot_cancel_btn")
                                ) {
                                    Icon(Icons.Default.Close, s.t("Detener piloto", "Stop auto-pilot"), tint = kuro.danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Interactive In-Page Image Selection HUD
                if (interactiveSelection.isActive && !interactiveSelectionMinimized) {
                    WebImageSelectionHud(
                        state = interactiveSelection,
                        isDownloading = isCreatingWebManga,
                        downloadProgress = webCreateProgress,
                        onSelectAll = {
                            webView.evaluateJavascript(
                                "window.__kuroSelectMode && window.__kuroSelectMode.selectAll();",
                                null
                            )
                        },
                        onDeselectAll = {
                            webView.evaluateJavascript(
                                "window.__kuroSelectMode && window.__kuroSelectMode.deselectAll();",
                                null
                            )
                        },
                        onSwitchChapter = { targetId ->
                            val nextState = interactiveSelection.copy(activeChapterId = targetId)
                            interactiveSelection = nextState
                            syncInteractiveSelectionToWebView(nextState, activateIfNeeded = false)
                        },
                        onAddChapter = {
                            val nextNum = interactiveSelection.chapters.size + 1
                            val newId = "sel_ch_${System.currentTimeMillis()}_$nextNum"
                            val newCh = InteractiveSelectionChapter(
                                id = newId,
                                title = s.t("Capítulo $nextNum", "Chapter $nextNum")
                            )
                            val nextState = interactiveSelection.copy(
                                chapters = interactiveSelection.chapters + newCh,
                                activeChapterId = newId
                            )
                            interactiveSelection = nextState
                            syncInteractiveSelectionToWebView(nextState, activateIfNeeded = false)
                        },
                        onRenameChapter = { chapterId, newTitle ->
                            val nextState = interactiveSelection.copy(
                                chapters = interactiveSelection.chapters.map { ch ->
                                    if (ch.id == chapterId) ch.copy(title = newTitle) else ch
                                }
                            )
                            interactiveSelection = nextState
                            syncInteractiveSelectionToWebView(nextState, activateIfNeeded = false)
                        },
                        onRenameMangaTitle = { newTitle ->
                            interactiveSelection = interactiveSelection.copy(mangaTitle = newTitle)
                        },
                        // Legacy download/fast-zip functions kept intact in code; disabled in UI by default
                        onDownload = { triggerInteractiveSelectionDownload() },
                        onFastZip = { triggerFastZipFromInteractiveSelection() },
                        onTestAuto1 = { triggerPrueba1AutoFromInteractiveSelection() },
                        showLegacyDownloadButtons = false,
                        onBackground = { minimizeInteractiveSelectionToBackground() },
                        onCancelDownload = {
                            cancelInteractivePrepareOnly()
                            onCancelInteractiveDownload()
                        },
                        onClose = {
                            if (interactiveSelectionLatest.isPreparingDownload || isCreatingWebManga) {
                                cancelInteractivePrepareOnly()
                                onCancelInteractiveDownload()
                            }
                            closeInteractiveSelection(cleanWebView = true)
                        }
                    )
                }

                if (videoSelection.isActive) {
                    WebVideoSelectionHud(
                        state = videoSelection,
                        onSelectAll = {
                            if (!videoSelectionLatest.isDownloading) {
                                webView.post {
                                    webView.evaluateJavascript(
                                        "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.selectAll();",
                                        null
                                    )
                                }
                            }
                        },
                        onDeselectAll = {
                            if (!videoSelectionLatest.isDownloading) {
                                val nextState = videoSelectionLatest.copy(items = emptyList())
                                videoSelection = nextState
                                syncVideoSelectionToWebView(nextState, activateIfNeeded = false)
                            }
                        },
                        onSelectDestination = { dest ->
                            if (!videoSelectionLatest.isDownloading) {
                                videoSelection = videoSelectionLatest.copy(destination = dest)
                            }
                        },
                        onSaveSelected = {
                            val cur = videoSelectionLatest
                            if (cur.isActive && !cur.isDownloading && cur.items.isNotEmpty()) {
                                val detected = WebInteractiveVideoSelector.toDetectedVideoItems(cur.items)
                                if (detected.isEmpty()) {
                                    showMessageState(s.t("No hay vídeos válidos seleccionados.", "No valid videos selected."))
                                } else {
                                    if (detected.any { item -> item.options.any { opt -> TelegramWebVideoEngine.isTelegramSchemeUrl(opt.downloadUrl) } }) {
                                        TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
                                    }
                                    webView.post {
                                        webView.evaluateJavascript(
                                            "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.setSuspended && window.__kuroVideoSelectMode.setSuspended(true);",
                                            null
                                        )
                                    }
                                    videoSelection = cur.copy(
                                        isDownloading = true,
                                        downloadCurrentIndex = 1,
                                        downloadTotalCount = detected.size,
                                        downloadCurrentTitle = detected.first().title,
                                        downloadStatusText = s.t("Preparando descarga de vídeo…", "Preparing video download…"),
                                        downloadedBytes = 0L,
                                        totalBytes = detected.first().options.firstOrNull()?.fileSizeBytes ?: -1L,
                                        speedBytesPerSec = 0L
                                    )
                                    onDownloadSelectedWebVideos(
                                        detected,
                                        cur.destination,
                                        { idx, total, title, status, doneBytes, totalBytes, speedBps ->
                                            val st = videoSelectionLatest
                                            if (st.isActive) {
                                                videoSelection = st.copy(
                                                    isDownloading = true,
                                                    downloadCurrentIndex = idx,
                                                    downloadTotalCount = total,
                                                    downloadCurrentTitle = title,
                                                    downloadStatusText = status,
                                                    downloadedBytes = doneBytes,
                                                    totalBytes = totalBytes,
                                                    speedBytesPerSec = speedBps
                                                )
                                            }
                                        },
                                        { savedCount, errorMsg ->
                                            if (savedCount > 0 && errorMsg.isNullOrBlank()) {
                                                closeVideoSelection(cleanWebView = true)
                                            } else {
                                                val st = videoSelectionLatest
                                                if (st.isActive) {
                                                    videoSelection = st.copy(
                                                        isDownloading = false,
                                                        downloadStatusText = "",
                                                        speedBytesPerSec = 0L
                                                    )
                                                    webView.post {
                                                        webView.evaluateJavascript(
                                                            "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.setSuspended && window.__kuroVideoSelectMode.setSuspended(false);",
                                                            null
                                                        )
                                                    }
                                                }
                                                if (!errorMsg.isNullOrBlank()) {
                                                    showMessageState(errorMsg)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        },
                        onCancelDownload = {
                            onCancelSelectedWebVideos()
                            val st = videoSelectionLatest
                            if (st.isActive) {
                                videoSelection = st.copy(
                                    isDownloading = false,
                                    downloadStatusText = "",
                                    speedBytesPerSec = 0L
                                )
                                webView.post {
                                    webView.evaluateJavascript(
                                        "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.setSuspended && window.__kuroVideoSelectMode.setSuspended(false);",
                                        null
                                    )
                                }
                            }
                        },
                        onClose = {
                            if (videoSelectionLatest.isDownloading) {
                                onCancelSelectedWebVideos()
                            }
                            closeVideoSelection(cleanWebView = true)
                        }
                    )
                }

                if (autoCbzState.isActive) {
                    AutoCbzRunnerOverlay(
                        state = autoCbzState,
                        onMinimize = {
                            autoCbzState = autoCbzState.copy(isMinimized = true, previewBitmap = null)
                        },
                        onRestore = {
                            autoCbzState = autoCbzState.copy(isMinimized = false)
                        },
                        onCancelOrClose = {
                            if (autoCbzState.isRunning) {
                                autoCbzJob?.cancel()
                            } else {
                                autoCbzState = AutoCbzRunnerState()
                            }
                        },
                        modifier = Modifier.align(
                            if (autoCbzState.isMinimized) Alignment.BottomEnd else Alignment.BottomCenter
                        )
                    )
                }

                // Compact Draggable Floating Capture Action Pill (hidden during visible interactive selection HUD)
                if ((!interactiveSelection.isActive || interactiveSelectionMinimized) && !videoSelection.isActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 18.dp)
                        .offset { IntOffset(fabOffsetX.roundToInt(), fabOffsetY.roundToInt()) }
                ) {
                    val fabContentColor = MaterialTheme.colorScheme.onPrimary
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
                            .border(1.dp, fabContentColor.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                            .clickable {
                                if (isScanning) {
                                    activeCaptureJob?.cancel()
                                    activeCaptureJob = null
                                    isScanning = false
                                    extractionProgressText = null
                                    onShowMessage(s.t("Escaneo cancelado", "Scan cancelled"))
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
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = fabContentColor, modifier = Modifier.size(19.dp))
                                }
                                isScanning -> {
                                    CircularProgressIndicator(color = fabContentColor, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                }
                                else -> {
                                    Icon(Icons.Default.Collections, contentDescription = s.capturePageBtn, tint = fabContentColor, modifier = Modifier.size(19.dp))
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
                                color = fabContentColor
                            )
                            if (isScanning) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = s.t("Cancelar escaneo", "Cancel scan"),
                                    tint = fabContentColor,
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
                            text = { Text(s.t("Descargar vídeo de esta página", "Download video from this page"), color = kuro.textPrimary, fontWeight = FontWeight.SemiBold) },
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
                                val isTelegramPage = TelegramWebVideoEngine.isTelegramPageUrl(currentPageUrl)
                                val isTelegramWebApp = TelegramWebVideoEngine.isTelegramWebAppUrl(currentPageUrl)
                                if (isTelegramPage) {
                                    TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
                                }
                                if (isTelegramWebApp) {
                                    ioScope.launch {
                                        val tgItems = TelegramWebVideoEngine.scanLiveWebView(
                                            webView = webView,
                                            pageUrl = currentPageUrl,
                                            pageTitle = currentPageTitle,
                                            cookies = cookies,
                                            userAgent = ua,
                                            tabId = activeWebTabId
                                        )
                                        withContext(Dispatchers.Main) {
                                            isScanning = false
                                            onVideosCaptured(currentPageUrl, currentPageTitle, tgItems)
                                        }
                                    }
                                } else {
                                    runCatching { webView.evaluateJavascript(UniversalPageVideoEngine.NETWORK_HOOK_JS, null) }
                                    webView.evaluateJavascript(UniversalPageVideoEngine.DEEP_SCAN_JS) { raw ->
                                        ioScope.launch {
                                            val tgItems = if (isTelegramPage) {
                                                TelegramWebVideoEngine.scanLiveWebView(
                                                    webView = webView,
                                                    pageUrl = currentPageUrl,
                                                    pageTitle = currentPageTitle,
                                                    cookies = cookies,
                                                    userAgent = ua,
                                                    tabId = activeWebTabId
                                                )
                                            } else emptyList()
                                            val resolvedVideos = UniversalPageVideoEngine.scanAndResolve(
                                                context = context,
                                                rawEvalResult = raw,
                                                pageUrl = currentPageUrl,
                                                pageTitle = currentPageTitle,
                                                sniffedStreams = sniffed,
                                                cookies = cookies,
                                                userAgent = ua
                                            )
                                            val tgUrls = tgItems.flatMap { it.options.map { opt -> opt.downloadUrl } }.toHashSet()
                                            val merged = tgItems + resolvedVideos.filterNot { item ->
                                                item.options.all { opt -> opt.downloadUrl in tgUrls }
                                            }
                                            withContext(Dispatchers.Main) {
                                                isScanning = false
                                                onVideosCaptured(currentPageUrl, currentPageTitle, merged)
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_video")
                        )
                        val highlightNovelCapture = autoPilotState.isActive &&
                            !autoPilotState.isPaused &&
                            autoPilotState.targetType == CrawlTargetType.NOVEL
                        DropdownMenuItem(
                            text = {
                                Text(
                                    s.t("Seleccionar imágenes", "Select images"),
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Collections, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                val curTitle = webView.title?.takeIf { it.isNotBlank() } ?: pageTitle
                                val initState = WebInteractiveImageSelector.createInitialState(curTitle)
                                interactiveSelectionMinimized = false
                                interactiveSelection = initState
                                syncInteractiveSelectionToWebView(initState, activateIfNeeded = true)
                            },
                            modifier = Modifier.testTag("capture_mode_images")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    s.t("Seleccionar vídeos", "Select videos"),
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.VideoLibrary, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                if (interactiveSelectionLatest.isActive) {
                                    closeInteractiveSelection(cleanWebView = true)
                                }
                                val liveUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrl
                                if (TelegramWebVideoEngine.isTelegramPageUrl(liveUrl)) {
                                    TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
                                }
                                val initState = WebInteractiveVideoSelector.createInitialState()
                                videoSelection = initState
                                syncVideoSelectionToWebView(initState, activateIfNeeded = true)
                            },
                            modifier = Modifier.testTag("capture_mode_videos")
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
                                            text = s.t("Auto-desplazar página", "Auto-scroll page"),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = if (settings.webCaptureAutoScrollEnabled) {
                                                s.t("Activado al capturar", "Enabled on capture")
                                            } else {
                                                s.t("Desactivado (no mueve)", "Disabled (stays still)")
                                            },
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
                                    contentDescription = s.t("Auto-desplazar página al capturar", "Auto-scroll page on capture"),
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
                                    s.t("Capturar Novela / Libro (EPUB)", "Capture Novel / Book (EPUB)"),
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
                                        onShowMessage(s.t("No se pudo extraer texto legible de esta página", "Could not extract readable text from this page"))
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
                            text = { Text(s.t("Extraer y Editar Texto Largo", "Extract & Edit Long Text"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.EditNote, null, tint = kuro.accentSecondary) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                captureNovelAfterSettlingTranslation { draft ->
                                    isScanning = false
                                    if (draft == null || (draft.chapters.isEmpty() && !draft.isProtectedOrLocked)) {
                                        onShowMessage(s.t("No se pudo extraer texto legible de esta página", "Could not extract readable text from this page"))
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
                            text = { Text(s.t("Traducir Texto y Guardar", "Translate Text & Save"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.Translate, null, tint = kuro.success) },
                            onClick = {
                                showCaptureMenu = false
                                showTranslateLangPicker = true
                            },
                            modifier = Modifier.testTag("capture_mode_translate")
                        )
                        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            DropdownMenuItem(
                                text = { Text(s.t("Manga por enlace (Auto por capítulos)", "Manga by link (Auto chapters)"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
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
                            text = { Text(s.t("Novela por enlace (Auto EPUB + Traducción)", "Novel by link (Auto EPUB + Translate)"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.success) },
                            onClick = {
                                showCaptureMenu = false
                                onOpenAutoNovelPipeline(activeLoadedUrl)
                            },
                            modifier = Modifier.testTag("capture_mode_auto_novel_pipeline")
                        )
                        DropdownMenuItem(
                            text = { Text(s.t("Detectar capítulos de esta página (Auto)", "Detect chapters on this page (Auto)"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                webView.evaluateJavascript(WebSeriesCrawler.CHAPTER_DISCOVERY_JS) { raw ->
                                    isScanning = false
                                    val crawlDraft = WebSeriesCrawler.parseDiscoveredChaptersJson(raw, activeLoadedUrl, pageTitle)
                                    if (crawlDraft == null) {
                                        onShowMessage(s.t("No se pudo analizar la página actual", "Could not analyze current page"))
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
        }

    }

    // 5. Gestión de Pestañas (Título, Favicon, Nueva, Cerrar individual, Cerrar todas)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.Tab, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text(
                                text = s.t("Pestañas abiertas (${webTabs.size})", "Open tabs (${webTabs.size})"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = s.t("Toca una pestaña para cambiar al instante", "Tap any tab to switch immediately"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showTabSwitcherSheet = false
                                onCloseAllTabs()
                                onShowMessage(s.t("Todas las pestañas cerradas", "All tabs closed"))
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .testTag("tab_switcher_close_all")
                        ) {
                            Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = s.t("Cerrar todas", "Close all"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.danger,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Button(
                            onClick = {
                                showTabSwitcherSheet = false
                                onNewTab(null)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kuro.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .testTag("tab_switcher_new_tab")
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(s.t("Nueva", "New"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                ) {
                    items(webTabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeWebTabId
                        Surface(
                            color = if (isActive) kuro.accentSubtle.copy(alpha = 0.5f) else kuro.bgElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) kuro.accent else kuro.border,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showTabSwitcherSheet = false
                                    onSwitchTab(tab.id)
                                }
                                .testTag("web_tab_card_${tab.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                SiteFaviconAvatar(
                                    url = tab.url,
                                    faviconPath = tab.faviconPath,
                                    showFavicons = settings.webShowFavicons,
                                    fallbackIcon = if (tab.url == null) Icons.Default.Home else Icons.Default.Public,
                                    tint = if (isActive) kuro.accent else kuro.textSecondary,
                                    containerColor = if (isActive) kuro.accent.copy(alpha = 0.18f) else kuro.bgCard,
                                    size = 36.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = tab.title.ifBlank { if (tab.url == null) s.tabHome else s.t("Nueva pestaña", "New tab") },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.accent.copy(alpha = 0.22f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(s.t("Activa", "Active"), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = kuro.accent, maxLines = 1, softWrap = false)
                                            }
                                        }
                                        if (tab.isTranslated) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.infoAccent.copy(alpha = 0.18f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(s.t("Traducida", "Translated"), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = kuro.infoAccent, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    Text(
                                        text = tab.url?.removePrefix("https://")?.removePrefix("http://") ?: s.t("Portal principal de Kuro", "Kuro Main Portal"),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isActive) kuro.accentSecondary else kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("close_tab_${tab.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = s.t("Cerrar pestaña", "Close tab"),
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 4b. Menú de Herramientas Organizado (Marcadores, Historial, Descargas, Configuración y Acciones Web)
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
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.Tune, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text(
                                text = s.t("Herramientas del navegador", "Browser tools"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = s.t("Acceso rápido a secciones y utilidades web", "Quick access to sections and web utilities"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                    IconButton(onClick = { showToolsSheet = false }) {
                        Icon(Icons.Default.Close, s.t("Cerrar herramientas", "Close tools"), tint = kuro.textMuted)
                    }
                }

                // Secciones principales: Marcadores, Historial, Descargas, Configuración
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ToolsMenuTile(
                        icon = Icons.Default.Star,
                        title = s.t("Marcadores", "Bookmarks"),
                        subtitle = "${settings.webBookmarks.size}",
                        tint = kuro.accent,
                        onClick = {
                            showToolsSheet = false
                            showBookmarksSheet = true
                        },
                        modifier = Modifier.weight(1f).testTag("tools_open_bookmarks")
                    )
                    ToolsMenuTile(
                        icon = Icons.Default.History,
                        title = s.tabHistory,
                        subtitle = "${settings.webHistory.size}",
                        tint = kuro.infoAccent,
                        onClick = {
                            showToolsSheet = false
                            showHistorySheet = true
                        },
                        modifier = Modifier.weight(1f).testTag("tools_open_history")
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ToolsMenuTile(
                        icon = Icons.Default.CloudDownload,
                        title = s.tabDownloads,
                        subtitle = if (activeBackgroundTasksCount > 0) {
                            s.t("$activeBackgroundTasksCount activas", "$activeBackgroundTasksCount active")
                        } else {
                            s.t("Cola", "Queue")
                        },
                        tint = if (activeBackgroundTasksCount > 0) kuro.success else kuro.accentSecondary,
                        onClick = {
                            showToolsSheet = false
                            onOpenDownloadsTab()
                        },
                        modifier = Modifier.weight(1f).testTag("tools_open_downloads")
                    )
                    ToolsMenuTile(
                        icon = Icons.Default.Settings,
                        title = s.t("Configuración", "Settings"),
                        subtitle = settings.webSearchEngine.replaceFirstChar { it.uppercase() },
                        tint = kuro.accent,
                        onClick = {
                            showToolsSheet = false
                            showBrowserSettingsSheet = true
                        },
                        modifier = Modifier.weight(1f).testTag("tools_open_settings")
                    )
                }

                HorizontalDivider(color = kuro.border)

                // Acciones de página y navegación
                Text(
                    text = s.t("Navegación y página", "Navigation & page"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textSecondary
                )

                ToolsMenuActionRow(
                    icon = Icons.Default.Add,
                    label = s.t("Nueva pestaña", "New tab"),
                    tint = kuro.accent,
                    onClick = {
                        showToolsSheet = false
                        onNewTab(null)
                    },
                    modifier = Modifier.testTag("menu_new_tab")
                )

                if (currentUrl != null) {
                    ToolsMenuActionRow(
                        icon = if (isBookmarked) Icons.Default.Star else Icons.Default.BookmarkBorder,
                        label = if (isBookmarked) s.t("Quitar de marcadores", "Remove bookmark") else s.t("Añadir a marcadores", "Add bookmark"),
                        tint = if (isBookmarked) kuro.accent else kuro.textSecondary,
                        onClick = {
                            showToolsSheet = false
                            onToggleBookmark(pageTitle, activeLoadedUrl)
                        }
                    )
                    ToolsMenuActionRow(
                        icon = Icons.Default.BookmarkAdd,
                        label = s.t("Añadir a Accesos rápidos", "Add to Quick Access"),
                        tint = kuro.accentSecondary,
                        onClick = {
                            showToolsSheet = false
                            showSavePageDialog = true
                        },
                        modifier = Modifier.testTag("web_save_page_button")
                    )
                    ToolsMenuActionRow(
                        icon = Icons.Default.Translate,
                        label = if (settings.webTranslationEnabled) {
                            s.t("Traducir página: Activado (${langOption.code.uppercase()})", "Translate page: On (${langOption.code.uppercase()})")
                        } else {
                            s.t("Traducir página (${langOption.localizedLabel(s)})", "Translate page (${langOption.localizedLabel(s)})")
                        },
                        tint = if (settings.webTranslationEnabled) kuro.accent else kuro.textSecondary,
                        onClick = {
                            showToolsSheet = false
                            if (!settings.webTranslationEnabled) {
                                showExternalTranslateConfirm = true
                            } else {
                                onUpdateSettings { it.copy(webTranslationEnabled = false) }
                                applyInPageTranslationState(false, langOption.code)
                            }
                        },
                        modifier = Modifier.testTag("web_inpage_translate_toggle")
                    )
                    ToolsMenuActionRow(
                        icon = Icons.Default.Home,
                        label = s.t("Ir al Portal Kuro (Explorador y marcadores)", "Go to Kuro Portal (Explorer & bookmarks)"),
                        tint = kuro.textSecondary,
                        onClick = {
                            showToolsSheet = false
                            onOpenUrl(null)
                        }
                    )
                }

                ToolsMenuActionRow(
                    icon = Icons.Default.CloudDownload,
                    label = if (activeBackgroundTasksCount > 0) {
                        s.t("Procesos en 2do plano ($activeBackgroundTasksCount activos)", "Background tasks ($activeBackgroundTasksCount active)")
                    } else {
                        s.t("Procesos y tareas en 2do plano", "Background tasks & queue")
                    },
                    tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary,
                    onClick = {
                        showToolsSheet = false
                        onOpenBackgroundTasks()
                    },
                    modifier = Modifier.testTag("menu_background_tasks")
                )

                HorizontalDivider(color = kuro.border)

                // Protección y AdGuard agrupado
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Shield, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                            Text(
                                text = s.adGuardTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                        }
                        Text(s.adGuardDesc, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)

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
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgCard)
                                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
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
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.accent,
                                modifier = Modifier.clickable { onResetBlocked() }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        showToolsSheet = false
                        showClearCookiesConfirm = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("web_clear_cookies_button")
                ) {
                    Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.t("Borrar cookies, caché y sesión web", "Clear cookies, cache & web session"), color = kuro.danger)
                }
            }
        }
    }

    if (showBraveShieldsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentHost = remember(activeLoadedUrl, currentUrl) {
            AdGuardDnsBlocker.extractHost(activeLoadedUrl.ifBlank { currentUrl.orEmpty() }).orEmpty()
        }
        val braveOrange = Color(0xFFFB542B)
        var braveRulesCount by remember { mutableIntStateOf(BraveShieldsEngine.activeRuleCount()) }
        var braveSyncing by remember { mutableStateOf(BraveShieldsEngine.isSyncingNow()) }
        val isSitePaused = currentHost.isNotBlank() && allowOnceHost == currentHost

        ModalBottomSheet(
            onDismissRequest = { showBraveShieldsSheet = false },
            sheetState = sheetState,
            containerColor = kuro.bgCard,
            dragHandle = null
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(braveOrange.copy(alpha = 0.16f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = if (settings.braveShieldsEnabled) braveOrange else kuro.textMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = s.t("Escudos Brave", "Brave Shields"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = if (currentHost.isNotBlank()) currentHost else s.t("Protección global del navegador", "Global browser protection"),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = settings.braveShieldsEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(braveShieldsEnabled = enabled) }
                            if (currentUrl != null) webView.reload()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = braveOrange
                        )
                    )
                }

                // Live stats card
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (settings.braveShieldsEnabled) braveOrange.copy(alpha = 0.4f) else kuro.border, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "$adGuardBlockedCount",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (settings.braveShieldsEnabled) braveOrange else kuro.textSecondary
                            )
                            Text(
                                text = s.t("Rastreadores y anuncios bloqueados", "Trackers & ads blocked"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = s.t("$braveRulesCount dominios", "$braveRulesCount domains"),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = s.t("Reiniciar contador", "Reset counter"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = braveOrange,
                                modifier = Modifier.clickable { onResetBlocked() }
                            )
                        }
                    }
                }

                // Mode selector (Standard vs Aggressive)
                Text(
                    text = s.t("Nivel de bloqueo", "Blocking level"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        false to s.t("Estándar", "Standard"),
                        true to s.t("Agresivo (Total)", "Aggressive (Full)")
                    ).forEach { (isAggr, label) ->
                        val selected = settings.braveShieldsAggressive == isAggr
                        Surface(
                            color = if (selected) braveOrange.copy(alpha = 0.16f) else kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (selected) braveOrange else kuro.border,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(braveShieldsEnabled = true, braveShieldsAggressive = isAggr) }
                                }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) braveOrange else kuro.textPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                            )
                        }
                    }
                }

                // Pop-ups & AdGuard DNS extra switches
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.t("Bloquear pop-ups y redirecciones", "Block pop-ups & redirects"), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = kuro.textPrimary)
                                Text(s.t("Evita pestañas falsas sin bloquear descargas ZIP", "Stops fake tabs without blocking ZIP downloads"), style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            }
                            Switch(
                                checked = settings.adGuardBlockPopups,
                                onCheckedChange = { enabled -> onUpdateSettings { it.copy(adGuardBlockPopups = enabled) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = braveOrange)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.t("Capa extra AdGuard DNS", "Extra AdGuard DNS layer"), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = kuro.textPrimary)
                                Text(s.t("Refuerza el bloqueo con listas locales AdGuard", "Reinforces blocking with local AdGuard lists"), style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            }
                            Switch(
                                checked = settings.adGuardDnsEnabled,
                                onCheckedChange = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.success)
                            )
                        }
                    }
                }

                if (currentHost.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            if (isSitePaused) {
                                allowOnceHost = null
                            } else {
                                allowOnceHost = currentHost
                                blockedMainHost = null
                            }
                            showBraveShieldsSheet = false
                            webView.reload()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isSitePaused) {
                                s.t("Reactivar Escudos Brave en $currentHost", "Re-enable Brave Shields on $currentHost")
                            } else {
                                s.t("Pausar Escudos temporalmente en $currentHost", "Pause Shields temporarily on $currentHost")
                            },
                            color = if (isSitePaused) braveOrange else kuro.textPrimary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        enabled = !braveSyncing,
                        onClick = {
                            braveSyncing = true
                            ioScope.launch {
                                val total = BraveShieldsEngine.syncFilterListsIfNeeded(context, force = true)
                                braveRulesCount = total
                                braveSyncing = false
                                onShowMessage(s.t("Listas Brave actualizadas ($total dominios)", "Brave lists updated ($total domains)"))
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (braveSyncing) s.t("Actualizando...", "Updating...") else s.t("Actualizar filtros", "Update filters"),
                            color = braveOrange,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showBraveShieldsSheet = false
                            onClearWebCacheOnly()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = s.t("Borrar caché 100%", "Clear 100% cache"),
                            color = kuro.accent,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (showBookmarksSheet) {
        WebBookmarksQuickSheet(
            settings = settings,
            onOpenUrl = { url ->
                showBookmarksSheet = false
                submitInput(url)
            },
            onAddBookmarkWithFolder = onAddBookmarkWithFolder,
            onEditBookmark = onEditBookmark,
            onBatchAssignBookmarkFolder = onBatchAssignBookmarkFolder,
            onBatchDeleteBookmarks = onBatchDeleteBookmarks,
            onRemoveBookmarkById = onDeleteBookmarkById,
            onDismiss = { showBookmarksSheet = false }
        )
    }

    if (showHistorySheet) {
        WebHistoryQuickSheet(
            history = settings.webHistory,
            showFavicons = settings.webShowFavicons,
            onOpenUrl = { url ->
                showHistorySheet = false
                submitInput(url)
            },
            onDeleteHistoryItem = onDeleteHistoryItem,
            onClearHistory = onClearHistory,
            onDismiss = { showHistorySheet = false }
        )
    }

    if (showBrowserSettingsSheet) {
        WebBrowserSettingsSheet(
            settings = settings,
            adGuardBlockedCount = adGuardBlockedCount,
            activeBackgroundTasksCount = activeBackgroundTasksCount,
            onUpdateSettings = onUpdateSettings,
            onResetBlocked = onResetBlocked,
            onOpenBookmarks = {
                showBrowserSettingsSheet = false
                showBookmarksSheet = true
            },
            onOpenHistory = {
                showBrowserSettingsSheet = false
                showHistorySheet = true
            },
            onOpenDownloads = {
                showBrowserSettingsSheet = false
                onOpenDownloadsTab()
            },
            onOpenBackgroundTasks = {
                showBrowserSettingsSheet = false
                onOpenBackgroundTasks()
            },
            onClearCookies = {
                showBrowserSettingsSheet = false
                showClearCookiesConfirm = true
            },
            onClearCacheOnly = {
                onClearWebCacheOnly()
            },
            onDismiss = { showBrowserSettingsSheet = false }
        )
    }

    if (showExternalTranslateConfirm) {
        AlertDialog(
            onDismissRequest = { showExternalTranslateConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Traducción en página (servicio externo)", "In-page translation (external service)"), color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    s.t(
                        "Los fragmentos de texto visibles de la página se enviarán al servicio de Google Translate para traducirse al idioma destino (${langOption.localizedLabel(s)}). ¿Deseas activar la traducción en esta página?",
                        "Visible text snippets on this page will be sent to Google Translate to translate into ${langOption.localizedLabel(s)}. Enable translation for this page?"
                    ),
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(s.t("Activar traducción", "Enable translation"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExternalTranslateConfirm = false }) {
                    Text(s.cancelWord, color = kuro.textMuted)
                }
            }
        )
    }

    if (showClearCookiesConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCookiesConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Borrar cookies y caché web?", "Clear cookies and web cache?"), color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    s.t(
                        "Se cerrarán las sesiones web activas y se eliminará la caché del navegador integrado.",
                        "Active web sessions will be signed out and built-in browser cache will be cleared."
                    ),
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
                ) { Text(s.t("Borrar", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearCookiesConfirm = false }) {
                    Text(s.cancelWord, color = kuro.textMuted)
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

    if (showAddShortcutDialog) {
        SaveOrEditWebPageDialog(
            initialTitle = "",
            initialUrl = "",
            initialCategory = "General",
            initialNotes = "",
            isEditing = false,
            onConfirm = { t, u, c, n ->
                onSaveOrUpdatePage(null, t, u, c, n)
                showAddShortcutDialog = false
            },
            onDismiss = { showAddShortcutDialog = false }
        )
    }

    if (showLinkContextModal) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLinkContextModal = false },
            sheetState = sheetState,
            containerColor = kuro.bgCard,
            contentColor = kuro.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text(
                    text = if (s.isEnglish) "Link Options" else "Opciones de Enlace",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (pendingLinkUrl.isNotBlank()) {
                    Text(
                        text = pendingLinkUrl,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (pendingLinkText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "\"$pendingLinkText\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))

                // 1. Open in new tab
                if (pendingLinkUrl.isNotBlank()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onNewTab(pendingLinkUrl)
                                showLinkContextModal = false
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.Tab, null, tint = kuro.accent)
                            Text(if (s.isEnglish) "Open in new tab" else "Abrir en nueva pestaña", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    // 2. Open in Incognito tab
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onNewTab(pendingLinkUrl)
                                Toast.makeText(context, if (s.isEnglish) "Opened in private tab" else "Abierto en pestaña privada", Toast.LENGTH_SHORT).show()
                                showLinkContextModal = false
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.Lock, null, tint = kuro.accent)
                            Text(if (s.isEnglish) "Open in Incognito tab" else "Abrir en pestaña de incógnito", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // 3. Copy link address
                if (pendingLinkUrl.isNotBlank()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Kuro Link URL", pendingLinkUrl))
                                Toast.makeText(context, if (s.isEnglish) "Link URL copied" else "Dirección de enlace copiada", Toast.LENGTH_SHORT).show()
                                showLinkContextModal = false
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, tint = kuro.accent)
                            Text(if (s.isEnglish) "Copy link address" else "Copiar dirección de enlace", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // 4. Copy link text
                if (pendingLinkText.isNotBlank()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Kuro Link Text", pendingLinkText))
                                Toast.makeText(context, if (s.isEnglish) "Link text copied" else "Texto del enlace copiado", Toast.LENGTH_SHORT).show()
                                showLinkContextModal = false
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, tint = kuro.accent)
                            Text(if (s.isEnglish) "Copy link text" else "Copiar texto del enlace", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // 5. Download link
                if (pendingLinkUrl.isNotBlank()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                queueExternalHttpDownload(pendingLinkUrl)
                                showLinkContextModal = false
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.accent)
                            Text(if (s.isEnglish) "Download link" else "Descargar enlace", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // 6. Share link
                if (pendingLinkUrl.isNotBlank()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching {
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(Intent.EXTRA_TEXT, pendingLinkUrl)
                                        type = "text/plain"
                                    }
                                    val shareIntent = Intent.createChooser(sendIntent, null).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(shareIntent)
                                }
                                showLinkContextModal = false
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.Share, null, tint = kuro.accent)
                            Text(if (s.isEnglish) "Share link" else "Compartir enlace", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showTranslateLangPicker) {
        AlertDialog(
            onDismissRequest = { showTranslateLangPicker = false },
            containerColor = kuro.bgCard,
            title = {
                Text(s.t("Traducir texto de la página a:", "Translate page text to:"), color = kuro.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        s.t(
                            "Extrae el texto completo, lo traduce por bloques (servicio externo Google Translate) y abre el editor para revisarlo antes de guardar el EPUB.",
                            "Extracts the full text, translates it in chunks (external Google Translate service), and opens the editor to review before saving the EPUB."
                        ),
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
                                        onShowMessage(s.t("No se encontró texto traducible en esta página.", "No translatable text found on this page."))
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
                    Text(s.cancelWord, color = kuro.textMuted)
                }
            }
        )
    }

    pendingExternalDownload?.let { dlReq ->
        ExternalWebDownloadDialog(
            request = dlReq,
            onImportIntoApp = onImportDownloadedFile,
            onStartBackgroundDownload = { url, ref, ck, ua, name, mime, dest ->
                onStartBackgroundWebDownload(url, ref, ck, ua, name, mime, dest)
            },
            onStartAutoCbzJob = { req, finalName, dest ->
                startAutoCbzRunner(req, finalName, dest)
            },
            onShowMessage = showMessageState,
            onDismiss = {
                pendingExternalDownload = null
            }
        )
    }
}

private data class ChromeShortcut(
    val key: String,
    val title: String,
    val url: String,
    val isPinnedPage: Boolean,
    val savedPage: SavedWebPage? = null
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WebStartPortal(
    settings: AppSettings,
    adGuardBlockedCount: Int,
    activeBackgroundTasksCount: Int,
    stagedWebChaptersCount: Int = 0,
    stagedWebPagesCount: Int = 0,
    stagedMangaTitle: String = "",
    incognitoMode: Boolean = false,
    onToggleIncognito: () -> Unit = {},
    onOpenBookmarksSheet: () -> Unit = {},
    onOpenHistorySheet: () -> Unit = {},
    onOpenAddShortcut: () -> Unit = {},
    onOpenStagedMangaReview: () -> Unit = {},
    onDiscardStagedManga: () -> Unit = {},
    onOpenUrl: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleAdGuard: (Boolean) -> Unit,
    onOpenBraveShields: () -> Unit = {},
    onOpenBackgroundTasks: () -> Unit,
    onOpenBrowserSettings: () -> Unit,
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
    var searchQuery by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<SavedWebPage?>(null) }
    var deleteShortcutTarget by remember { mutableStateOf<SavedWebPage?>(null) }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    val shortcuts = remember(settings.savedWebPages, settings.webBookmarks) {
        val seenUrls = HashSet<String>()
        val list = mutableListOf<ChromeShortcut>()
        settings.savedWebPages.forEach { page ->
            val norm = page.url.trim().lowercase().removeSuffix("/")
            if (norm.isNotBlank() && seenUrls.add(norm)) {
                list.add(
                    ChromeShortcut(
                        key = "sp_${page.id}",
                        title = page.title.ifBlank { page.url.removePrefix("https://").removePrefix("http://").substringBefore("/") },
                        url = page.url,
                        isPinnedPage = true,
                        savedPage = page
                    )
                )
            }
        }
        settings.webBookmarks.forEach { bm ->
            val norm = bm.url.trim().lowercase().removeSuffix("/")
            if (norm.isNotBlank() && seenUrls.add(norm)) {
                list.add(
                    ChromeShortcut(
                        key = "bm_${bm.id}",
                        title = bm.title.ifBlank { bm.url.removePrefix("https://").removePrefix("http://").substringBefore("/") },
                        url = bm.url,
                        isPinnedPage = false
                    )
                )
            }
        }
        list.take(16)
    }

    val recentHistory = remember(settings.webHistory) {
        settings.webHistory.take(5)
    }

    val pageBg = if (incognitoMode) kuro.bgElevated else kuro.bgBase
    val pillBg = if (incognitoMode) kuro.bgCard else kuro.accentSubtle.copy(alpha = 0.72f)
    val cardBg = if (incognitoMode) kuro.bgCard.copy(alpha = 0.92f) else kuro.bgSurface

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            // 1. Centered Chrome-style Wordmark (or Incognito emblem)
            item {
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (incognitoMode) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(kuro.bgCard)
                                .border(1.dp, kuro.border, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = null,
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = s.t("Incógnito", "Incognito"),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            letterSpacing = (-0.5).sp
                        )
                        Text(
                            text = s.t(
                                "Las páginas visitadas no se guardarán en tu historial de Kuro.",
                                "Visited pages won't be saved to your Kuro history."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    } else {
                        Text(
                            text = "Kuro",
                            fontSize = 46.sp,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent,
                            letterSpacing = (-1.2).sp
                        )
                    }
                }
            }

            // 2. Chrome-style big rounded pill search bar
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .background(pillBg)
                        .border(
                            width = if (searchFocused) 1.4.dp else 0.8.dp,
                            color = if (searchFocused) kuro.accent else kuro.border.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(32.dp)
                        )
                        .padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = if (incognitoMode) kuro.textSecondary else kuro.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (searchQuery.isEmpty()) {
                            val isBraveSearch = settings.webSearchEngine.equals("brave", ignoreCase = true)
                            Text(
                                text = if (isBraveSearch) {
                                    s.t("Buscar con Brave o escribir URL", "Search with Brave or type URL")
                                } else {
                                    s.t("Buscar o escribir URL", "Search or type URL")
                                },
                                fontSize = 16.sp,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = kuro.textPrimary,
                                fontSize = 16.sp
                            ),
                            cursorBrush = SolidColor(kuro.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    val q = searchQuery.trim()
                                    if (q.isNotBlank()) {
                                        searchQuery = ""
                                        onOpenUrl(q)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { searchFocused = it.isFocused }
                                .testTag("web_ntp_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = s.t("Limpiar", "Clear"),
                                tint = kuro.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(kuro.accent)
                                .clickable {
                                    val q = searchQuery.trim()
                                    if (q.isNotBlank()) {
                                        searchQuery = ""
                                        onOpenUrl(q)
                                    }
                                }
                                .size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = s.t("Buscar", "Search"),
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            // 3. Two Chrome-style rounded quick-action pills (Modo Manga | Incógnito)
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = pillBg,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable {
                                if (stagedWebChaptersCount > 0) {
                                    onOpenStagedMangaReview()
                                } else {
                                    onOpenAutoMangaPipeline("")
                                }
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = if (stagedWebChaptersCount > 0) Icons.Default.CheckCircle else Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = if (incognitoMode) kuro.textPrimary else kuro.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (stagedWebChaptersCount > 0) {
                                    s.t("Finalizar ($stagedWebChaptersCount)", "Finish ($stagedWebChaptersCount)")
                                } else {
                                    s.t("Modo Manga", "Manga Mode")
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        color = if (incognitoMode) kuro.accent.copy(alpha = 0.22f) else pillBg,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .border(
                                width = if (incognitoMode) 1.dp else 0.dp,
                                color = if (incognitoMode) kuro.accent.copy(alpha = 0.55f) else Color.Transparent,
                                shape = RoundedCornerShape(24.dp)
                            )
                            .clickable { onToggleIncognito() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = null,
                                tint = if (incognitoMode) kuro.accentSecondary else kuro.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = s.t("Incógnito", "Incognito"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (incognitoMode) kuro.accentSecondary else kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 3b. Visible Brave Shields summary pill (opens Brave Shields sheet directly)
            item {
                val braveOrange = Color(0xFFFB542B)
                val isBraveOn = settings.braveShieldsEnabled
                val ruleCount = remember { BraveShieldsEngine.activeRuleCount() }
                Surface(
                    color = if (isBraveOn) braveOrange.copy(alpha = 0.11f) else cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(
                            0.9.dp,
                            if (isBraveOn) braveOrange.copy(alpha = 0.45f) else kuro.border.copy(alpha = 0.55f),
                            RoundedCornerShape(20.dp)
                        )
                        .clickable { onOpenBraveShields() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (isBraveOn) braveOrange else kuro.textMuted,
                            modifier = Modifier.size(19.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBraveOn) {
                                    if (settings.braveShieldsAggressive) {
                                        s.t("Escudos Brave: Agresivo", "Brave Shields: Aggressive")
                                    } else {
                                        s.t("Escudos Brave: Activo", "Brave Shields: Active")
                                    }
                                } else {
                                    s.t("Escudos Brave: Desactivado", "Brave Shields: Off")
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isBraveOn) braveOrange else kuro.textSecondary
                            )
                            Text(
                                text = s.t(
                                    "$adGuardBlockedCount bloqueos · $ruleCount dominios filtrados",
                                    "$adGuardBlockedCount blocked · $ruleCount filter domains"
                                ),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        Text(
                            text = s.t("Ajustar", "Tune"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isBraveOn) braveOrange else kuro.accent
                        )
                    }
                }
            }

            // 4. Chrome-style rounded horizontal Shortcuts Card (circular favicons + pin icon + label)
            item {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.8.dp, kuro.border.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(shortcuts, key = { it.key }) { item ->
                            var itemMenuOpen by remember { mutableStateOf(false) }
                            Box {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier
                                        .width(66.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .combinedClickable(
                                            onClick = { onOpenUrl(item.url) },
                                            onLongClick = { if (item.isPinnedPage) itemMenuOpen = true }
                                        )
                                        .padding(vertical = 2.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(kuro.bgInput.copy(alpha = 0.78f))
                                    ) {
                                        SiteFaviconAvatar(
                                            url = item.url,
                                            faviconPath = null,
                                            showFavicons = settings.webShowFavicons,
                                            fallbackIcon = Icons.Default.Public,
                                            tint = kuro.textSecondary,
                                            containerColor = Color.Transparent,
                                            size = 34.dp
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (item.isPinnedPage) {
                                            Icon(
                                                imageVector = Icons.Default.PushPin,
                                                contentDescription = null,
                                                tint = kuro.textMuted,
                                                modifier = Modifier.size(10.dp)
                                            )
                                        }
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = itemMenuOpen,
                                    onDismissRequest = { itemMenuOpen = false },
                                    containerColor = kuro.bgCard
                                ) {
                                    item.savedPage?.let { sp ->
                                        DropdownMenuItem(
                                            text = { Text(s.t("Editar", "Edit"), color = kuro.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.textSecondary) },
                                            onClick = {
                                                itemMenuOpen = false
                                                editingShortcut = sp
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(s.deleteWord, color = kuro.danger) },
                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                            onClick = {
                                                itemMenuOpen = false
                                                deleteShortcutTarget = sp
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // "+" circle at end to pin a new shortcut directly
                        item(key = "add_shortcut_btn") {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .width(66.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenAddShortcut() }
                                    .padding(vertical = 2.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(CircleShape)
                                        .background(kuro.bgInput.copy(alpha = 0.55f))
                                        .border(1.dp, kuro.border.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = s.t("Añadir acceso rápido", "Add shortcut"),
                                        tint = kuro.textSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = s.t("Añadir", "Add"),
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

            // 5. Optional pending staged manga card (only appears if user has captured chapters waiting)
            if (stagedWebChaptersCount > 0) {
                item {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                            .clickable { onOpenStagedMangaReview() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(kuro.accentSubtle)
                            ) {
                                Icon(Icons.Default.Collections, null, tint = kuro.accent, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stagedMangaTitle.ifBlank { s.t("Manga en progreso", "Manga in progress") },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = s.t(
                                        "$stagedWebChaptersCount cap. · $stagedWebPagesCount págs. listas",
                                        "$stagedWebChaptersCount ch. · $stagedWebPagesCount pgs. ready"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                            IconButton(
                                onClick = onDiscardStagedManga,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Close, s.t("Descartar", "Discard"), tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 6. Clean Chrome Discover-style card with latest recent visits (hidden in Incognito)
            if (!incognitoMode && recentHistory.isNotEmpty()) {
                item {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, kuro.border.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = s.t("Recientes", "Recent"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textSecondary
                                )
                                Text(
                                    text = s.t("Ver todo", "See all"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = kuro.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenHistorySheet() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            recentHistory.forEachIndexed { idx, entry ->
                                val hostLabel = remember(entry.url) {
                                    entry.url
                                        .removePrefix("https://")
                                        .removePrefix("http://")
                                        .substringBefore("/")
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenUrl(entry.url) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    SiteFaviconAvatar(
                                        url = entry.url,
                                        faviconPath = null,
                                        showFavicons = settings.webShowFavicons,
                                        fallbackIcon = Icons.Default.Public,
                                        tint = kuro.textSecondary,
                                        containerColor = kuro.bgInput.copy(alpha = 0.7f),
                                        size = 38.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title.ifBlank { hostLabel },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$hostLabel · ${dateFmt.format(Date(entry.visitedAt))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = kuro.textMuted.copy(alpha = 0.55f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                if (idx < recentHistory.lastIndex) {
                                    HorizontalDivider(
                                        color = kuro.border.copy(alpha = 0.28f),
                                        modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    editingShortcut?.let { existing ->
        SaveOrEditWebPageDialog(
            initialTitle = existing.title,
            initialUrl = existing.url,
            initialCategory = existing.category.ifBlank { "General" },
            initialNotes = existing.notes,
            isEditing = true,
            onConfirm = { t, u, c, n ->
                onSaveOrUpdatePage(existing.id, t, u, c, n)
                editingShortcut = null
            },
            onDismiss = { editingShortcut = null }
        )
    }

    deleteShortcutTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteShortcutTarget = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Quitar acceso rápido?", "Remove shortcut?"), color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(s.t("Se quitará «${target.title}» de la pantalla de inicio.", "\"${target.title}\" will be removed from the start page."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSavedPage(target.id)
                        deleteShortcutTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.deleteWord) }
            },
            dismissButton = {
                TextButton(onClick = { deleteShortcutTarget = null }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }
}


@Composable
private fun ToolsMenuTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .heightIn(min = 66.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.16f))
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ToolsMenuActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(kuro.bgElevated)
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = kuro.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun resolveCachedFaviconFile(context: Context, pageUrl: String?): File? {
    val host = AdGuardDnsBlocker.extractHost(pageUrl)?.lowercase()?.trim().orEmpty()
    if (host.isBlank()) return null
    val safeKey = host.replace(Regex("[^a-z0-9._-]"), "_")
    val dir = File(context.cacheDir, "kuro_favicons")
    val file = File(dir, "$safeKey.png")
    return file.takeIf { it.isFile && it.length() > 32L }
}

private fun saveFaviconBitmapToCache(context: Context, pageUrl: String, icon: Bitmap): String? {
    return runCatching {
        val host = AdGuardDnsBlocker.extractHost(pageUrl)?.lowercase()?.trim().orEmpty()
        if (host.isBlank() || icon.isRecycled || icon.width <= 0 || icon.height <= 0) return null
        val safeKey = host.replace(Regex("[^a-z0-9._-]"), "_")
        val dir = File(context.cacheDir, "kuro_favicons").apply { mkdirs() }
        val file = File(dir, "$safeKey.png")
        val targetSize = 64
        val scaled = if (icon.width != targetSize || icon.height != targetSize) {
            Bitmap.createScaledBitmap(icon, targetSize, targetSize, true)
        } else {
            icon
        }
        FileOutputStream(file).use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        if (scaled !== icon && !scaled.isRecycled) {
            scaled.recycle()
        }
        file.takeIf { it.exists() && it.length() > 0L }?.absolutePath
    }.getOrNull()
}

@Composable
private fun SiteFaviconAvatar(
    url: String?,
    faviconPath: String?,
    showFavicons: Boolean,
    fallbackIcon: ImageVector,
    tint: Color,
    containerColor: Color,
    size: Dp
) {
    val context = LocalContext.current
    val resolvedFile = remember(url, faviconPath, showFavicons) {
        if (!showFavicons) null
        else faviconPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isFile }
            ?: resolveCachedFaviconFile(context, url)
    }
    val bitmap = remember(resolvedFile?.absolutePath, resolvedFile?.lastModified()) {
        resolvedFile?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(containerColor)
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size - 8.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size((size.value * 0.54f).dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun WebBookmarksQuickSheet(
    settings: AppSettings,
    onOpenUrl: (String) -> Unit,
    onAddBookmarkWithFolder: (String, String, String) -> Unit,
    onEditBookmark: (String, String, String, String) -> Unit,
    onBatchAssignBookmarkFolder: (Set<String>, String) -> Unit,
    onBatchDeleteBookmarks: (Set<String>) -> Unit,
    onRemoveBookmarkById: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun folderLabel(raw: String): String = when (raw.lowercase()) {
        "todas" -> s.allWord
        "novelas" -> s.t("Novelas", "Novels")
        "archivo" -> s.t("Archivo", "Archive")
        "buscadores" -> s.t("Buscadores", "Search Engines")
        "guías" -> s.t("Guías", "Guides")
        "descargas" -> s.t("Descargas", "Downloads")
        "lectura" -> s.t("Lectura", "Reading")
        "favoritos" -> s.t("Favoritos", "Favorites")
        else -> raw
    }
    val coreFolders = remember { listOf("Manga", "Novelas", "Archivo", "Buscadores", "General") }
    val folders = remember(settings.webBookmarks) {
        val existing = settings.webBookmarks.map { it.folder.ifBlank { "General" } }.distinct()
        listOf("Todas") + (coreFolders + existing.filter { f -> coreFolders.none { it.equals(f, ignoreCase = true) } }.sorted())
    }
    var selectedFolder by remember { mutableStateOf("Todas") }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<WebBookmark?>(null) }
    var movingTarget by remember { mutableStateOf<WebBookmark?>(null) }
    var deletingTarget by remember { mutableStateOf<WebBookmark?>(null) }

    val filtered = remember(settings.webBookmarks, selectedFolder) {
        if (selectedFolder == "Todas") settings.webBookmarks
        else settings.webBookmarks.filter { it.folder.ifBlank { "General" }.equals(selectedFolder, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    Icon(Icons.Default.Star, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                    Text(
                        text = s.t("Marcadores (${settings.webBookmarks.size})", "Bookmarks (${settings.webBookmarks.size})"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Default.Add, s.t("Nuevo marcador", "New bookmark"), tint = kuro.accent)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, s.closeWord, tint = kuro.textMuted)
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                folders.forEach { folder ->
                    val sel = selectedFolder.equals(folder, ignoreCase = true)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                            .clickable { selectedFolder = folder }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = folderLabel(folder),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sel) kuro.accent else kuro.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                items(filtered, key = { it.id }) { bm ->
                    val isProtected = isProtectedDefaultBookmark(bm.id)
                    var menuOpen by remember(bm.id) { mutableStateOf(false) }
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenUrl(bm.url) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp)
                        ) {
                            SiteFaviconAvatar(
                                url = bm.url,
                                faviconPath = null,
                                showFavicons = settings.webShowFavicons,
                                fallbackIcon = if (isProtected) Icons.Default.Star else Icons.Default.Public,
                                tint = kuro.accent,
                                containerColor = kuro.accentSubtle,
                                size = 32.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${folderLabel(bm.folder.ifBlank { "General" })} · ${bm.url.removePrefix("https://").removePrefix("http://")}",
                                    fontFamily = KuroMonoFont,
                                    fontSize = 11.sp,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.MoreVert, s.t("Opciones", "Options"), tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = kuro.bgCard) {
                                    DropdownMenuItem(
                                        text = { Text(s.t("Abrir", "Open"), color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.OpenInBrowser, null, tint = kuro.accent) },
                                        onClick = { menuOpen = false; onOpenUrl(bm.url) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(s.t("Editar", "Edit"), color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.textSecondary) },
                                        onClick = { menuOpen = false; editing = bm }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(s.t("Mover a carpeta", "Move to folder"), color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accentSecondary) },
                                        onClick = { menuOpen = false; movingTarget = bm }
                                    )
                                    if (!isProtected) {
                                        DropdownMenuItem(
                                            text = { Text(s.deleteWord, color = kuro.danger) },
                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                            onClick = { menuOpen = false; deletingTarget = bm }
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

    if (showAdd || editing != null) {
        val target = editing
        BookmarkEditDialog(
            initialTitle = target?.title.orEmpty(),
            initialUrl = target?.url.orEmpty(),
            initialFolder = target?.folder ?: "General",
            existingFolders = folders.filter { it != "Todas" },
            isEditing = target != null,
            onConfirm = { t, u, folder ->
                if (target != null) onEditBookmark(target.id, t, u, folder)
                else onAddBookmarkWithFolder(t, u, folder)
                showAdd = false
                editing = null
            },
            onDismiss = { showAdd = false; editing = null }
        )
    }

    movingTarget?.let { target ->
        BookmarkFolderPickerDialog(
            count = 1,
            existingFolders = folders.filter { it != "Todas" },
            onConfirm = { chosenFolder ->
                onBatchAssignBookmarkFolder(setOf(target.id), chosenFolder)
                movingTarget = null
            },
            onDismiss = { movingTarget = null }
        )
    }

    deletingTarget?.let { bm ->
        AlertDialog(
            onDismissRequest = { deletingTarget = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar marcador?", "Delete bookmark?"), color = kuro.textPrimary) },
            text = { Text(s.t("Se eliminará \"${bm.title}\" de tus marcadores.", "\"${bm.title}\" will be removed from your bookmarks."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveBookmarkById(bm.id)
                        deletingTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.deleteWord) }
            },
            dismissButton = {
                TextButton(onClick = { deletingTarget = null }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebHistoryQuickSheet(
    history: List<WebHistoryItem>,
    showFavicons: Boolean,
    onOpenUrl: (String) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    var confirmClearAll by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    Icon(Icons.Default.History, null, tint = kuro.infoAccent, modifier = Modifier.size(20.dp))
                    Text(
                        text = s.t("Historial web (${history.size})", "Web history (${history.size})"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (history.isNotEmpty()) {
                        TextButton(onClick = { confirmClearAll = true }) {
                            Text(s.t("Borrar todo", "Clear all"), color = kuro.danger, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, s.closeWord, tint = kuro.textMuted)
                    }
                }
            }

            if (history.isEmpty()) {
                Text(s.t("No hay páginas visitadas en el historial.", "No visited pages in history."), style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    items(history, key = { it.id }) { hItem ->
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenUrl(hItem.url) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp)
                            ) {
                                SiteFaviconAvatar(
                                    url = hItem.url,
                                    faviconPath = null,
                                    showFavicons = showFavicons,
                                    fallbackIcon = Icons.Default.History,
                                    tint = kuro.infoAccent,
                                    containerColor = kuro.infoAccent.copy(alpha = 0.14f),
                                    size = 30.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(hItem.title, style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${dateFmt.format(Date(hItem.visitedAt))} · ${hItem.url}",
                                        fontFamily = KuroMonoFont,
                                        fontSize = 11.sp,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onDeleteHistoryItem(hItem.id) }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.Close, s.deleteWord, tint = kuro.textMuted, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Borrar todo el historial?", "Clear all history?"), color = kuro.textPrimary) },
            text = { Text(s.t("Se eliminarán todos los registros de navegación.", "All browsing history records will be deleted."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        confirmClearAll = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Borrar", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WebBrowserSettingsSheet(
    settings: AppSettings,
    adGuardBlockedCount: Int,
    activeBackgroundTasksCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onResetBlocked: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBackgroundTasks: () -> Unit,
    onClearCookies: () -> Unit,
    onClearCacheOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var homepageUrlDraft by remember(settings.webHomepageUrl) { mutableStateOf(settings.webHomepageUrl) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(Icons.Default.Settings, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text(
                            text = s.t("Configuración del navegador", "Browser settings"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = s.t("Buscador, inicio, privacidad, apariencia y captura", "Search engine, homepage, privacy, appearance & capture"),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, s.closeWord, tint = kuro.textMuted)
                }
            }

            // 1. Buscador predeterminado
            Text(s.t("Buscador predeterminado", "Default search engine"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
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
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                            .clickable {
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
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (sel) "$label ✓" else label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) kuro.accent else kuro.textSecondary
                        )
                    }
                }
            }

            HorizontalDivider(color = kuro.border)

            // 2. Página de inicio
            Text(s.t("Página de inicio", "Home page"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("portal" to s.t("Portal Kuro", "Kuro Portal"), "custom" to s.t("URL personalizada", "Custom URL")).forEach { (mode, label) ->
                    val sel = settings.webHomepageMode == mode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                            .clickable { onUpdateSettings { it.copy(webHomepageMode = mode) } }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) kuro.accent else kuro.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
            if (settings.webHomepageMode == "custom") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = homepageUrlDraft,
                        onValueChange = { homepageUrlDraft = it },
                        label = { Text(s.t("URL de inicio", "Home URL")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = homepageUrlDraft.isNotBlank(),
                        onClick = {
                            val clean = homepageUrlDraft.trim()
                            onUpdateSettings { it.copy(webHomepageUrl = clean) }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(s.saveWord)
                    }
                }
            }

            HorizontalDivider(color = kuro.border)

            // 3. Gestión de Descargas, Historial y Marcadores
            Text(s.t("Gestión rápida", "Quick management"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ToolsMenuTile(
                    icon = Icons.Default.Star,
                    title = s.t("Marcadores", "Bookmarks"),
                    subtitle = s.t("${settings.webBookmarks.size} guardados", "${settings.webBookmarks.size} saved"),
                    tint = kuro.accent,
                    onClick = onOpenBookmarks,
                    modifier = Modifier.weight(1f)
                )
                ToolsMenuTile(
                    icon = Icons.Default.History,
                    title = s.t("Historial", "History"),
                    subtitle = s.t("${settings.webHistory.size} visitas", "${settings.webHistory.size} visits"),
                    tint = kuro.infoAccent,
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ToolsMenuTile(
                    icon = Icons.Default.CloudDownload,
                    title = s.t("Descargas", "Downloads"),
                    subtitle = s.t("Abrir pestaña", "Open tab"),
                    tint = kuro.accentSecondary,
                    onClick = onOpenDownloads,
                    modifier = Modifier.weight(1f)
                )
                ToolsMenuTile(
                    icon = Icons.Default.Tune,
                    title = s.t("Procesos", "Tasks"),
                    subtitle = s.t("$activeBackgroundTasksCount en curso", "$activeBackgroundTasksCount active"),
                    tint = if (activeBackgroundTasksCount > 0) kuro.success else kuro.textSecondary,
                    onClick = onOpenBackgroundTasks,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = kuro.border)

            // 4. Escudos Brave & AdGuard DNS
            val braveContext = LocalContext.current
            val braveScope = rememberCoroutineScope()
            var braveRulesCount by remember { mutableIntStateOf(BraveShieldsEngine.activeRuleCount()) }
            var braveSyncing by remember { mutableStateOf(BraveShieldsEngine.isSyncingNow()) }

            Text(s.t("Escudos Brave y AdGuard", "Brave Shields & AdGuard"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("Escudo Brave (Bloqueo total)", "Brave Shields (Full Blocker)"), style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    Text(
                        text = s.t(
                            "${braveRulesCount} dominios de filtros + cosmético • Sesión: $adGuardBlockedCount bloqueos",
                            "${braveRulesCount} filter domains + cosmetic • Session: $adGuardBlockedCount blocked"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
                Switch(
                    checked = settings.braveShieldsEnabled,
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(braveShieldsEnabled = enabled) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.success)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("Modo agresivo Brave", "Brave Aggressive mode"), style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                    Text(s.t("Bloquea rastreadores, scripts de terceros y clics trampa", "Blocks trackers, third-party scripts & click-hijacks"), style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                }
                Switch(
                    checked = settings.braveShieldsAggressive,
                    onCheckedChange = { agg -> onUpdateSettings { it.copy(braveShieldsAggressive = agg) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("AdGuard DNS activo", "AdGuard DNS active"), style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    Text(s.t("Capa DNS adicional sin límite local", "Extra DNS protection layer"), style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                }
                Switch(
                    checked = settings.adGuardDnsEnabled,
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.success)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(s.t("Bloquear pop-ups y redirecciones", "Block pop-ups & redirects"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.adGuardBlockPopups,
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(adGuardBlockPopups = enabled) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onClearCacheOnly,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.t("Caché 100% (con sesiones)", "100% Cache (keep logins)"), color = kuro.accent, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onClearCookies,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.t("Borrar cookies/caché", "Clear cookies/cache"), color = kuro.danger, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    enabled = !braveSyncing,
                    onClick = {
                        braveSyncing = true
                        braveScope.launch {
                            val total = BraveShieldsEngine.syncFilterListsIfNeeded(braveContext, force = true)
                            braveRulesCount = total
                            braveSyncing = false
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (braveSyncing) s.t("Actualizando...", "Updating...") else s.t("Actualizar filtros Brave", "Update Brave filters"),
                        color = kuro.accent,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onResetBlocked,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.t("Reiniciar bloqueos", "Reset counter"), color = kuro.textPrimary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }

            HorizontalDivider(color = kuro.border)

            // 4b. Limpieza automática de caché
            Text(s.t("Limpieza automática de caché", "Auto-clear cache"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("Activar limpieza periódica", "Enable scheduled cleanup"), style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    Text(
                        text = if (settings.webAutoClearCacheEnabled) {
                            s.t("Cada ${settings.webAutoClearCacheIntervalMinutes} min", "Every ${settings.webAutoClearCacheIntervalMinutes} min")
                        } else {
                            s.t("Desactivado por defecto", "Disabled by default")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.webAutoClearCacheEnabled) kuro.accent else kuro.textMuted
                    )
                }
                Switch(
                    checked = settings.webAutoClearCacheEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings {
                            it.copy(
                                webAutoClearCacheEnabled = enabled,
                                webAutoClearCacheIntervalMinutes = it.webAutoClearCacheIntervalMinutes.coerceAtLeast(1)
                            )
                        }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("Conservar inicios de sesión", "Keep logins & sessions"), style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                    Text(
                        text = if (settings.webAutoClearCacheKeepLogins) {
                            s.t("Borra toda la caché sin cerrar tus cuentas abiertas", "Clears all cache without signing out active accounts")
                        } else {
                            s.t("También cerrará sesiones y cookies en cada limpieza", "Also clears cookies and signs out sessions on each cleanup")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.webAutoClearCacheKeepLogins) kuro.success else kuro.danger
                    )
                }
                Switch(
                    checked = settings.webAutoClearCacheKeepLogins,
                    onCheckedChange = { keep -> onUpdateSettings { it.copy(webAutoClearCacheKeepLogins = keep) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.success)
                )
            }
            Text(s.t("Intervalo de limpieza", "Cleanup interval"), style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf(1, 5, 10, 15, 30, 60).forEach { mins ->
                    val sel = settings.webAutoClearCacheIntervalMinutes == mins
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                            .clickable { onUpdateSettings { it.copy(webAutoClearCacheIntervalMinutes = mins) } }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (sel) "$mins min ✓" else "$mins min",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) kuro.accent else kuro.textSecondary
                        )
                    }
                }
            }

            HorizontalDivider(color = kuro.border)

            // 5. Configuración visual
            Text(s.t("Configuración visual", "Visual settings"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(s.t("Distribución compacta de marcadores", "Compact bookmark layout"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.webCompactBookmarks,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(webCompactBookmarks = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(s.t("Mostrar favicons en pestañas y listas", "Show favicons in tabs & lists"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.webShowFavicons,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(webShowFavicons = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(s.t("Mostrar sección Accesos rápidos", "Show Quick Access section"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.webShowQuickAccess,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(webShowQuickAccess = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }

            HorizontalDivider(color = kuro.border)

            // 6. Opciones de navegación y captura existentes
            Text(s.t("Navegación y captura", "Browsing & capture"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("Auto-scroll al capturar manga", "Auto-scroll when capturing manga"), style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                    Text(s.t("Desplaza la página para cargar imágenes lazy", "Scrolls the page to load lazy images"), style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                }
                Switch(
                    checked = settings.webCaptureAutoScrollEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(webCaptureAutoScrollEnabled = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }

            Text(s.t("Idioma de traducción web", "Web translation language"), style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.take(6).forEach { lang ->
                    val sel = settings.webTranslationTargetLang.equals(lang.code, ignoreCase = true)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                            .clickable { onUpdateSettings { it.copy(webTranslationTargetLang = lang.code) } }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(lang.localizedLabel(s), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                    }
                }
            }

            Text(s.t("WebViews en segundo plano", "Background WebViews"), style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 3, 4, 6).forEach { count ->
                    val sel = settings.offscreenWebViewConcurrency == count
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                            .clickable { onUpdateSettings { it.copy(offscreenWebViewConcurrency = count) } }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("${count}x", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                    }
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
    val s = LocalKuroStrings.current
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var category by remember { mutableStateOf(initialCategory.ifBlank { "General" }) }
    var notes by remember { mutableStateOf(initialNotes) }

    fun catLabel(raw: String): String = when (raw.lowercase()) {
        "novelas" -> s.t("Novelas", "Novels")
        "guías" -> s.t("Guías", "Guides")
        else -> raw
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Text(
                if (isEditing) s.t("Editar página guardada", "Edit saved page") else s.t("Guardar página web", "Save web page"),
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(s.t("Nombre / Título", "Name / Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text(s.t("Dirección URL", "URL address")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                            Text(catLabel(preset), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                        }
                    }
                }
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text(s.t("Categoría", "Category")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(s.t("Notas (opcional)", "Notes (optional)")) }, maxLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onConfirm(title, url, category, notes) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = kuro.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(s.saveWord)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancelWord, color = kuro.textMuted) }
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
    val s = LocalKuroStrings.current
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var folder by remember { mutableStateOf(initialFolder.ifBlank { "General" }) }
    val presets = remember(existingFolders) {
        (listOf("General", "Manga", "Novelas", "Descargas", "Lectura") + existingFolders).distinct()
    }
    fun folderLabel(raw: String): String = when (raw.lowercase()) {
        "novelas" -> s.t("Novelas", "Novels")
        "archivo" -> s.t("Archivo", "Archive")
        "buscadores" -> s.t("Buscadores", "Search Engines")
        "descargas" -> s.t("Descargas", "Downloads")
        "lectura" -> s.t("Lectura", "Reading")
        "favoritos" -> s.t("Favoritos", "Favorites")
        else -> raw
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Text(
                if (isEditing) s.t("Editar marcador", "Edit bookmark") else s.t("Nuevo marcador", "New bookmark"),
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(s.t("Nombre", "Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                            Text(folderLabel(preset), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary, maxLines = 1, softWrap = false)
                        }
                    }
                }
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text(s.t("Carpeta", "Folder")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onConfirm(title, url, folder) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = kuro.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(s.saveWord)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancelWord, color = kuro.textMuted) }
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
    val s = LocalKuroStrings.current
    var folder by remember { mutableStateOf("General") }
    val presets = remember(existingFolders) {
        (listOf("General", "Manga", "Novelas", "Descargas", "Favoritos") + existingFolders).distinct()
    }
    fun folderLabel(raw: String): String = when (raw.lowercase()) {
        "novelas" -> s.t("Novelas", "Novels")
        "archivo" -> s.t("Archivo", "Archive")
        "buscadores" -> s.t("Buscadores", "Search Engines")
        "descargas" -> s.t("Descargas", "Downloads")
        "lectura" -> s.t("Lectura", "Reading")
        "favoritos" -> s.t("Favoritos", "Favorites")
        else -> raw
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text(s.t("Mover $count marcador(es) a carpeta", "Move $count bookmark(s) to folder"), color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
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
                            Text(folderLabel(preset), style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                        }
                    }
                }
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text(s.t("Nombre de carpeta", "Folder name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = folder.isNotBlank(),
                onClick = { onConfirm(folder.trim()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = kuro.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) { Text(s.t("Mover", "Move")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancelWord, color = kuro.textMuted) }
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
    val preCapturedFile: File? = null,
    val galleryPageUrls: List<String> = emptyList(),
    val galleryCandidateChains: List<List<String>> = emptyList()
)

private val DIRECT_DOWNLOAD_DOC_EXTS = setOf(
    "epub", "pdf", "docx", "doc", "odt", "fb2", "rtf",
    "cbz", "cbr", "cb7", "zip", "rar", "7z", "apk"
)

private fun looksLikeDownloadEndpoint(rawUrl: String): Boolean {
    val clean = rawUrl.trim().lowercase(Locale.ROOT)
    if (clean.isBlank()) return false
    if (isDirectDownloadDocumentUrl(clean)) return true
    val pathAndQuery = clean.substringAfter("://", clean)
    return pathAndQuery.contains("/download") ||
        pathAndQuery.contains("download=") ||
        pathAndQuery.contains("action=download") ||
        pathAndQuery.contains("/dl/") ||
        pathAndQuery.contains("get_file") ||
        pathAndQuery.contains("/archive") ||
        pathAndQuery.contains(".zip") ||
        pathAndQuery.contains("format=zip")
}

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
    onStartBackgroundDownload: ((url: String, referer: String, cookies: String, userAgent: String, filename: String, mimeType: String?, destination: ExternalDownloadDestination) -> Unit)? = null,
    onStartAutoCbzJob: ((request: ExternalWebDownloadRequest, finalName: String, destination: ExternalDownloadDestination) -> Unit)? = null,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filenameText by remember(request) { mutableStateOf(request.initialFilename) }
    var destination by remember(request) { mutableStateOf(ExternalDownloadDestination.APP_ONLY) }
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
                val msg = s.t(
                    "Guardado en la carpeta elegida (${filenameText.ifBlank { request.initialFilename }})",
                    "Saved to selected folder (${filenameText.ifBlank { request.initialFilename }})"
                )
                deviceResultMsg = msg
                onShowMessage(msg)
            }.onFailure { err ->
                errorMessage = err.message ?: s.t("No se pudo guardar en la ubicación elegida.", "Could not save to selected location.")
            }
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        return if (kb >= 1024.0) String.format(Locale.ROOT, "%.1f MB", kb / 1024.0)
        else String.format(Locale.ROOT, "%.0f KB", kb)
    }

    fun destLabel(dest: ExternalDownloadDestination): String = when (dest) {
        ExternalDownloadDestination.APP_ONLY -> s.t("Solo en la app", "App only")
        ExternalDownloadDestination.DEVICE_ONLY -> s.t("Solo en el dispositivo", "Device only")
        ExternalDownloadDestination.APP_AND_DEVICE -> s.t("App y dispositivo", "App & device")
    }

    var galleryPagesDone by remember(request) { mutableIntStateOf(0) }
    var galleryCurrentLabel by remember(request) { mutableStateOf("") }
    var activeAutoWebView by remember(request) { mutableStateOf<WebView?>(null) }
    val isGalleryZipPack = request.galleryPageUrls.isNotEmpty()

    fun startDownload(targetDest: ExternalDownloadDestination) {
        if (isDownloading) return
        val remoteUrl = request.url?.trim().orEmpty()
        val hasPreCaptured = capturedFile?.let { it.exists() && it.length() > 0L } == true
        if (isGalleryZipPack && !hasPreCaptured && onStartAutoCbzJob != null) {
            val finalName = DeviceDownloadExporter.sanitizeFilename(
                filenameText.ifBlank { request.initialFilename },
                fallback = "imagenes_kuro"
            )
            onStartAutoCbzJob(request, finalName, targetDest)
            onDismiss()
            return
        }
        if (!isGalleryZipPack && !hasPreCaptured && remoteUrl.isNotBlank() && onStartBackgroundDownload != null) {
            val finalName = DeviceDownloadExporter.sanitizeFilename(
                filenameText.ifBlank { request.initialFilename },
                fallback = "descarga_kuro"
            )
            onStartBackgroundDownload(
                remoteUrl,
                request.referer,
                request.cookies,
                request.userAgent,
                finalName,
                resolvedMime,
                targetDest
            )
            onDismiss()
            return
        }
        scope.launch {
            isDownloading = true
            errorMessage = null
            appResultMsg = null
            appRejectedReason = null
            deviceResultMsg = null
            isCompleted = false
            galleryPagesDone = 0

            runCatching {
                var workingFile = capturedFile
                var finalName = DeviceDownloadExporter.sanitizeFilename(
                    filenameText.ifBlank { request.initialFilename },
                    fallback = "descarga_kuro"
                )
                var finalMime = resolvedMime

                if (workingFile == null || !workingFile.exists() || workingFile.length() == 0L) {
                    if (isGalleryZipPack) {
                        val dlDir = File(context.cacheDir, "kuro_web_downloads").apply { mkdirs() }
                        val cbzName = when {
                            finalName.endsWith(".cbz", true) -> finalName
                            finalName.endsWith(".zip", true) -> finalName.dropLast(4) + ".cbz"
                            else -> "$finalName.cbz"
                        }
                        val outZip = File(dlDir, "gallery_${System.currentTimeMillis()}.cbz")
                        finalName = cbzName
                        finalMime = "application/vnd.comicbook+zip"
                        galleryCurrentLabel = ""
                        packGalleryPagesToZip(
                            context = context,
                            urls = request.galleryPageUrls,
                            destZip = outZip,
                            referer = request.referer,
                            cookies = request.cookies,
                            userAgent = request.userAgent,
                            onWebViewReady = { wv -> activeAutoWebView = wv },
                            onProgress = { done, total, _, _, label, _ ->
                                galleryPagesDone = done
                                downloadedBytes = done.toLong()
                                totalBytes = total.toLong()
                                if (label.isNotBlank()) galleryCurrentLabel = label
                            }
                        )
                        workingFile = outZip
                        capturedFile = outZip
                        filenameText = finalName
                        resolvedMime = finalMime
                        downloadedBytes = outZip.length()
                        totalBytes = outZip.length()
                    } else {
                        val srcUrl = request.url ?: error(s.t("No hay archivo ni URL válida para descargar.", "No valid file or URL to download."))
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
                    }
                } else {
                    finalName = DeviceDownloadExporter.resolveFilenameWithExtension(finalName, finalMime, workingFile)
                    filenameText = finalName
                }

                val readyFile = workingFile ?: error(s.t("Archivo descargado no disponible.", "Downloaded file is not available."))

                if (targetDest == ExternalDownloadDestination.APP_ONLY ||
                    targetDest == ExternalDownloadDestination.APP_AND_DEVICE
                ) {
                    val impRes = onImportIntoApp(readyFile, finalName, finalMime)
                    if (impRes.isSuccess) {
                        appResultMsg = impRes.getOrNull() ?: s.t("Guardado dentro de Kuro", "Saved inside Kuro")
                    } else {
                        appRejectedReason = impRes.exceptionOrNull()?.message
                            ?: s.t(
                                "Este documento no es legible dentro de Kuro, pero puedes guardarlo en el dispositivo.",
                                "This document cannot be opened inside Kuro, but you can save it to your device."
                            )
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
                    deviceResultMsg = s.t("Dispositivo: ${devRes.displayLocation}", "Device: ${devRes.displayLocation}")
                }

                isCompleted = appResultMsg != null || deviceResultMsg != null
                if (targetDest == ExternalDownloadDestination.APP_ONLY && appResultMsg != null) {
                    runCatching { readyFile.delete() }
                    capturedFile = null
                }
            }.onFailure { err ->
                errorMessage = err.message ?: s.t("Error al descargar el archivo externo.", "Error downloading external file.")
            }
            isDownloading = false
        }
    }

    val detectedExtBadge = remember(filenameText, resolvedMime, s.isEnglish) {
        val ext = filenameText.substringAfterLast('.', "").uppercase(Locale.ROOT)
        if (ext.length in 2..5) ext
        else DeviceDownloadExporter.inferExtensionFromMime(resolvedMime)?.uppercase(Locale.ROOT) ?: s.t("ARCHIVO", "FILE")
    }

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading && isCompleted && appRejectedReason == null) {
                runCatching { capturedFile?.delete() }
            }
            onDismiss()
        },
        containerColor = kuro.bgCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CloudDownload, null, tint = kuro.accent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.t("Descarga externa", "External download"), color = kuro.textPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        text = when {
                            capturedFile != null -> s.t("Archivo listo (${formatSize(capturedFile!!.length())})", "Ready file (${formatSize(capturedFile!!.length())})")
                            isGalleryZipPack -> s.t("Empaquetado CBZ (${request.galleryPageUrls.size} imágenes)", "CBZ package (${request.galleryPageUrls.size} images)")
                            else -> s.t("Descarga directa ilimitada", "Unlimited direct download")
                        },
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
                    label = { Text(s.t("Nombre del archivo", "File name")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("web_dl_filename_input")
                )

                Text(s.t("¿Dónde guardar este archivo?", "Where should this file be saved?"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExternalDownloadDestination.entries.forEach { dest ->
                        val selected = destination == dest
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                .border(
                                    1.dp,
                                    if (selected) kuro.accent else kuro.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = !isDownloading) { destination = dest }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("web_dl_dest_${dest.id}")
                        ) {
                            Text(
                                text = destLabel(dest),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) kuro.accent else kuro.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isGalleryZipPack && capturedFile == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.bgElevated)
                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                            ) {
                                AndroidView(
                                    factory = { ctx -> android.widget.FrameLayout(ctx) },
                                    update = { container ->
                                        val wv = activeAutoWebView
                                        if (wv == null) {
                                            if (container.childCount > 0) container.removeAllViews()
                                        } else if (wv.parent !== container) {
                                            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                                            container.removeAllViews()
                                            container.addView(
                                                wv,
                                                android.widget.FrameLayout.LayoutParams(
                                                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(kuro.bgCard.copy(alpha = 0.88f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = s.t("Extracción automática", "Auto extraction"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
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
                            text = if (isGalleryZipPack && capturedFile == null) {
                                s.t(
                                    "Descargando imágenes $galleryPagesDone / ${request.galleryPageUrls.size}...",
                                    "Downloading images $galleryPagesDone / ${request.galleryPageUrls.size}..."
                                )
                            } else {
                                buildString {
                                    append(s.t("Descargando ", "Downloading "))
                                    append(formatSize(downloadedBytes).ifBlank { "..." })
                                    if (totalBytes > 0L) append(" / ${formatSize(totalBytes)}")
                                }
                            },
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                        if (isGalleryZipPack && capturedFile == null && galleryCurrentLabel.isNotBlank()) {
                            Text(
                                text = galleryCurrentLabel,
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                            text = s.t(
                                "No compatible para leer en la app ($reason). El archivo está listo abajo para guardarlo en tu dispositivo.",
                                "Not readable in app ($reason). The file is ready below to save to your device."
                            ),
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
                                        val msg = s.t("Guardado en ${devRes.displayLocation}", "Saved to ${devRes.displayLocation}")
                                        deviceResultMsg = msg
                                        onShowMessage(msg)
                                    }.onFailure { e ->
                                        errorMessage = e.message ?: s.t("Error al guardar en Descargas.", "Error saving to Downloads.")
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
                            Text(s.t("Descargas/Kuro", "Downloads/Kuro"), color = kuro.accent, maxLines = 1, softWrap = false)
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
                            Text(s.t("Elegir carpeta", "Choose folder"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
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
                    Text(if (errorMessage != null) s.retryWord else s.t("Descargar", "Download"))
                }
            } else {
                Button(
                    onClick = {
                        runCatching { capturedFile?.delete() }
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("web_dl_done_button")
                ) {
                    Text(s.doneWord)
                }
            }
        },
        dismissButton = {
            if (!isCompleted) {
                TextButton(
                    onClick = {
                        if (!isDownloading) {
                            runCatching { capturedFile?.delete() }
                        }
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (isDownloading) s.t("Segundo plano", "Background") else s.cancelWord,
                        color = if (isDownloading) kuro.accent else kuro.textMuted
                    )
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
    return when (searchEngine.lowercase()) {
        "duckduckgo" -> "https://duckduckgo.com/?q=$encoded"
        "bing" -> "https://www.bing.com/search?q=$encoded"
        "brave" -> "https://search.brave.com/search?q=$encoded"
        else -> "https://www.google.com/search?q=$encoded"
    }
}

private sealed interface EndpointProbeOutcome {
    data class BinaryDownload(
        val finalUrl: String,
        val disposition: String?,
        val mimeType: String?,
        val contentLength: Long
    ) : EndpointProbeOutcome
    data class AdParkedDeadMirror(val blockedUrl: String) : EndpointProbeOutcome
    data class NormalHtmlPage(val finalUrl: String) : EndpointProbeOutcome
}

private val WEB_PROBE_HTTP_CLIENT: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()
}

private suspend fun probeExternalDownloadEndpoint(
    urlStr: String,
    referer: String,
    userAgent: String
): EndpointProbeOutcome = withContext(Dispatchers.IO) {
    var cur = urlStr.trim()
    var ref = referer
    val ua = userAgent.ifBlank {
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    }
    for (hop in 0..7) {
        val host = AdGuardDnsBlocker.extractHost(cur).orEmpty()
        if (BraveShieldsEngine.isAdParkedDownloadHost(host)) {
            return@withContext EndpointProbeOutcome.AdParkedDeadMirror(cur)
        }
        val cookieHeader = runCatching { CookieManager.getInstance().getCookie(cur).orEmpty() }.getOrDefault("")
        val reqBuilder = Request.Builder()
            .url(cur)
            .header("User-Agent", ua)
            .header("Range", "bytes=0-1023")
            .get()
        if (ref.isNotBlank()) reqBuilder.header("Referer", ref)
        if (cookieHeader.isNotBlank()) reqBuilder.header("Cookie", cookieHeader)

        val outcome = runCatching {
            WEB_PROBE_HTTP_CLIENT.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = resp.header("Location")?.trim().orEmpty()
                    if (loc.isNotBlank()) {
                        val nextResolved = runCatching { java.net.URI(cur).resolve(loc).toString() }.getOrDefault(loc)
                        ref = cur
                        cur = nextResolved
                        return@use null
                    }
                }
                val disp = resp.header("Content-Disposition")
                val mime = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val peekBytes = runCatching { resp.body?.bytes() }.getOrNull() ?: ByteArray(0)
                val isZipMagic = peekBytes.size >= 4 && peekBytes[0] == 0x50.toByte() && peekBytes[1] == 0x4B.toByte()
                val isPdfMagic = peekBytes.size >= 4 && peekBytes[0] == 0x25.toByte() && peekBytes[1] == 0x50.toByte()
                val isAttachment = disp?.contains("attachment", ignoreCase = true) == true
                val isBinaryMime = mime != null && !mime.contains("text/html") && !mime.contains("xhtml") &&
                    (mime.contains("zip") || mime.contains("octet-stream") || mime.contains("pdf") ||
                        mime.contains("epub") || mime.contains("comicbook") || mime.contains("rar") || mime.contains("7z"))
                if (isAttachment || isBinaryMime || isZipMagic || isPdfMagic) {
                    return@use EndpointProbeOutcome.BinaryDownload(cur, disp, mime, len)
                }
                val snippet = peekBytes.decodeToString()
                if (BraveShieldsEngine.isAdParkedHtml(snippet)) {
                    return@use EndpointProbeOutcome.AdParkedDeadMirror(cur)
                }
                EndpointProbeOutcome.NormalHtmlPage(cur)
            }
        }.getOrNull()

        if (outcome != null) return@withContext outcome
    }
    EndpointProbeOutcome.NormalHtmlPage(cur)
}

private val GALLERY_ZIP_EXTRACTOR_JS = """
    (function(){
      try {
        var title = (document.title || 'imagenes_kuro').trim() || 'imagenes_kuro';
        var urls = [];
        var seen = new Set();
        var imgs = document.querySelectorAll('img');
        for (var i = 0; i < imgs.length; i++) {
          var im = imgs[i];
          var u = im.currentSrc || im.src || im.getAttribute('data-src') || '';
          if (!u) continue;
          if (u.startsWith('//')) u = 'https:' + u;
          if (!/^https?:\/\//i.test(u) && u.indexOf('data:image/') !== 0) continue;
          if (u.indexOf('data:image/svg') === 0) continue;
          if (!seen.has(u)) {
            seen.add(u);
            urls.push(u);
          }
        }
        return JSON.stringify({ title: title, urls: urls });
      } catch(e) {
        return JSON.stringify({ title: '', urls: [] });
      }
    })();
""".trimIndent()

private fun parseGalleryZipMetadata(rawEval: String?, sourceUrl: String): Pair<String, List<String>>? {
    if (rawEval.isNullOrBlank() || rawEval == "null") return null
    return runCatching {
        val clean = unwrapScannedJsonPayload(rawEval)
        val obj = JSONObject(clean)
        val title = obj.optString("title", "").ifBlank {
            Uri.parse(sourceUrl).lastPathSegment?.takeIf { it.isNotBlank() } ?: "imagenes_kuro"
        }
        val arr = obj.optJSONArray("urls") ?: return null
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val u = arr.optString(i).trim()
            if (u.startsWith("http", ignoreCase = true) || u.startsWith("data:image/", ignoreCase = true)) {
                list.add(u)
            }
        }
        if (list.isEmpty()) null else title to list
    }.getOrNull()
}

private fun quickExtFromUrlOrMime(url: String, contentType: String?): String {
    val pathExt = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (pathExt in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")) {
        return if (pathExt == "jpeg") "jpg" else pathExt
    }
    val mime = contentType.orEmpty().lowercase(Locale.ROOT)
    return when {
        mime.contains("png") -> "png"
        mime.contains("webp") -> "webp"
        mime.contains("gif") -> "gif"
        mime.contains("avif") -> "avif"
        mime.contains("bmp") -> "bmp"
        else -> "jpg"
    }
}

private fun originOfUrl(rawUrl: String): String {
    return runCatching {
        val u = java.net.URI(rawUrl)
        val scheme = u.scheme?.lowercase(Locale.ROOT) ?: return ""
        val host = u.host?.lowercase(Locale.ROOT) ?: return ""
        val port = u.port
        if (port > 0 && !((scheme == "https" && port == 443) || (scheme == "http" && port == 80))) {
            "$scheme://$host:$port"
        } else {
            "$scheme://$host"
        }
    }.getOrDefault("")
}

private fun shortLabelForUrl(rawUrl: String): String {
    val clean = rawUrl.substringBefore('?').substringBefore('#')
    return clean.substringAfterLast('/').takeIf { it.isNotBlank() } ?: clean.takeLast(40)
}

private data class AutoCbzRunnerState(
    val isActive: Boolean = false,
    val isMinimized: Boolean = false,
    val isRunning: Boolean = false,
    val isDone: Boolean = false,
    val filename: String = "",
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val currentLabel: String = "",
    val lastResolutionText: String = "",
    val engineTag: String = "",
    val currentPageNumber: Int = 0,
    val previewBitmap: Bitmap? = null,
    val fallbackWebView: WebView? = null,
    val resultMessage: String? = null,
    val errorMessage: String? = null
)

private data class AutoWebImgPilotState(
    val isActive: Boolean = false,
    val isRunning: Boolean = false,
    val isMinimized: Boolean = false,
    val filename: String = "",
    val title: String = "",
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val downloadedBytes: Long = 0L,
    val resolutionText: String = "",
    val phaseText: String = "",
    val previewBitmap: Bitmap? = null,
    val session: com.example.data.web.AutoWebPageCbzPilot.SavedSession? = null,
    val errorMessage: String? = null
)

@Composable
private fun AutoWebImgPilotCenterDialog(
    state: AutoWebImgPilotState,
    onBackground: () -> Unit,
    onCancel: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val progress = if (state.totalCount > 0) {
        (state.doneCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onBackground,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .testTag("web_auto_download_center_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = kuro.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.t("Descargando imágenes", "Downloading images"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.title.isNotBlank()) {
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                ) {
                    val bmp = state.previewBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        androidx.compose.foundation.Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp)
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                color = kuro.accent,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = state.phaseText.ifBlank { s.t("Preparando…", "Preparing…") },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${state.doneCount} / ${state.totalCount}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = buildString {
                                append(formatCbzBytes(state.downloadedBytes))
                                if (state.resolutionText.isNotBlank()) append(" · ${state.resolutionText}")
                            },
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = state.phaseText.ifBlank { s.t("Descargando imágenes…", "Downloading images…") },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onBackground,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .testTag("web_auto_download_background")
                    ) {
                        Text(
                            text = s.t("Segundo plano", "Background"),
                            color = kuro.accent,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .testTag("web_auto_download_cancel")
                    ) {
                        Text(
                            text = s.t("Cancelar", "Cancel"),
                            color = kuro.danger,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoWebImgPilotBar(
    state: AutoWebImgPilotState,
    onRestore: () -> Unit,
    onPause: () -> Unit,
    onContinue: () -> Unit,
    onBuildCbzNow: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val progress = if (state.totalCount > 0) {
        (state.doneCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(0.dp),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(0.8.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(0.dp))
            .clickable(enabled = state.isRunning) { onRestore() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(7.dp))
                ) {
                    val bmp = state.previewBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        androidx.compose.foundation.Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (state.isRunning) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = kuro.accent,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Collections,
                            contentDescription = null,
                            tint = kuro.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(
                                if (state.isRunning) {
                                    s.t("Descargando imágenes · ${state.doneCount}/${state.totalCount}", "Downloading images · ${state.doneCount}/${state.totalCount}")
                                } else {
                                    s.t("Descarga sin terminar · ${state.doneCount}/${state.totalCount}", "Unfinished download · ${state.doneCount}/${state.totalCount}")
                                }
                            )
                            if (state.title.isNotBlank()) append(" · ${state.title}")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(
                                state.errorMessage?.takeIf { it.isNotBlank() && !state.isRunning }
                                    ?: state.phaseText.ifBlank { s.t("Sin terminar", "Unfinished") }
                            )
                            if (state.downloadedBytes > 0L) append(" · ${formatCbzBytes(state.downloadedBytes)}")
                            if (state.resolutionText.isNotBlank()) append(" · ${state.resolutionText}")
                        },
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!state.isRunning && !state.errorMessage.isNullOrBlank()) kuro.danger else kuro.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (state.isRunning) {
                    TextButton(
                        onClick = onRestore,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            text = s.t("Ver", "View"),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    TextButton(
                        onClick = onPause,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            text = s.t("Cancelar", "Cancel"),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = kuro.accent,
                trackColor = kuro.bgElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            if (!state.isRunning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onDiscard,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            text = s.t("Descartar", "Discard"),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.doneCount > 0 && state.doneCount < state.totalCount) {
                        OutlinedButton(
                            onClick = onBuildCbzNow,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                text = s.t("Crear CBZ (${state.doneCount})", "Build CBZ (${state.doneCount})"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Button(
                        onClick = onContinue,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            text = if (state.doneCount >= state.totalCount) {
                                s.t("Crear CBZ", "Build CBZ")
                            } else {
                                s.t("Continuar", "Continue")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

private fun formatCbzBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.ROOT, "%.1f MB", mb)
    else String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
}

@Composable
private fun AutoCbzRunnerOverlay(
    state: AutoCbzRunnerState,
    onMinimize: () -> Unit,
    onRestore: () -> Unit,
    onCancelOrClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val progress = if (state.totalCount > 0) {
        (state.doneCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    if (state.isMinimized) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 6.dp,
            modifier = modifier
                .padding(end = 12.dp, bottom = 84.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                .clickable { onRestore() }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (state.isDone) {
                    Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                } else if (state.errorMessage != null) {
                    Icon(Icons.Default.Close, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                } else {
                    CircularProgressIndicator(
                        progress = { progress },
                        strokeWidth = 2.dp,
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = when {
                        state.isDone -> s.t("CBZ listo (${state.doneCount})", "CBZ ready (${state.doneCount})")
                        state.errorMessage != null -> s.t("Error CBZ", "CBZ error")
                        else -> buildString {
                            append("CBZ ${state.doneCount}/${state.totalCount}")
                            if (state.speedBytesPerSec > 0L) {
                                append(" · ${formatCbzBytes(state.speedBytesPerSec)}/s")
                            }
                        }
                    },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            }
        }
        return
    }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 14.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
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
                    imageVector = if (state.isDone) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = if (state.isDone) kuro.success else if (state.errorMessage != null) kuro.danger else kuro.accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.filename.ifBlank { s.t("Descarga automática CBZ", "Auto CBZ download") },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("${state.doneCount} / ${state.totalCount}")
                            if (state.downloadedBytes > 0L) append(" · ${formatCbzBytes(state.downloadedBytes)}")
                            if (state.lastResolutionText.isNotBlank()) append(" · ${state.lastResolutionText}")
                            if (state.isRunning && state.speedBytesPerSec > 0L) {
                                append(" · ${formatCbzBytes(state.speedBytesPerSec)}/s")
                            }
                            if (state.engineTag.isNotBlank()) append(" · ${state.engineTag}")
                        },
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isRunning) kuro.accent else kuro.textMuted
                    )
                }
                if (state.isRunning) {
                    TextButton(
                        onClick = onMinimize,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = s.t("Segundo plano", "Background"),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(
                    onClick = onCancelOrClose,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = s.cancelWord,
                        tint = if (state.isRunning) kuro.danger else kuro.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Live visible image viewport (shows each image as it's extracted or live fallback WebView)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            ) {
                val fbWv = state.fallbackWebView
                if (fbWv != null && state.isRunning) {
                    // Keep fallback WebView attached invisibly so Chromium stays prioritized while user sees real downloaded images
                    AndroidView(
                        factory = { ctx -> android.widget.FrameLayout(ctx) },
                        update = { container ->
                            if (fbWv.parent !== container) {
                                (fbWv.parent as? android.view.ViewGroup)?.removeView(fbWv)
                                container.removeAllViews()
                                container.addView(
                                    fbWv,
                                    android.widget.FrameLayout.LayoutParams(
                                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .size(1.dp)
                            .alpha(0f)
                    )
                }
                if (state.previewBitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = state.previewBitmap.asImageBitmap(),
                        contentDescription = state.currentLabel,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (state.isRunning) {
                    CircularProgressIndicator(color = kuro.accent, modifier = Modifier.size(30.dp))
                } else if (state.isDone) {
                    Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(46.dp))
                } else if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.danger,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (state.currentPageNumber > 0 && state.totalCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(kuro.bgCard.copy(alpha = 0.88f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = s.t(
                                "Imagen #${state.currentPageNumber} / ${state.totalCount}",
                                "Image #${state.currentPageNumber} / ${state.totalCount}"
                            ),
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = if (state.isDone) kuro.success else kuro.accent,
                trackColor = kuro.bgElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = when {
                        state.isDone -> state.resultMessage ?: s.t("CBZ guardado", "CBZ saved")
                        state.errorMessage != null -> state.errorMessage
                        else -> state.currentLabel.ifBlank { s.t("Descargando…", "Downloading…") }
                    },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        state.isDone -> kuro.success
                        state.errorMessage != null -> kuro.danger
                        else -> kuro.textMuted
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = onCancelOrClose,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (state.isRunning) s.cancelWord else s.t("Cerrar", "Close"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isRunning) kuro.danger else kuro.accent
                    )
                }
            }
        }
    }
}

private fun decodeFastPreviewBitmap(bytes: ByteArray, maxDim: Int = 320): Bitmap? {
    if (bytes.size < 32) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return@runCatching null
        var sample = 1
        while (w / sample > maxDim * 2 || h / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()
}

private fun buildFastFullResCandidates(
    preferredUrl: String,
    rawUrl: String,
    existingCandidates: List<String>,
    pageUrl: String = ""
): List<String> {
    return com.example.data.web.MaxUrlResolver.resolve(
        rawUrl = rawUrl,
        preferredHighResUrl = preferredUrl,
        existingCandidates = existingCandidates,
        pageUrl = pageUrl
    ).candidates
}

private fun dirKeyOfUrl(url: String): String {
    val clean = url.substringBefore('?').substringBefore('#')
    return clean.substringBeforeLast('/', "")
}

private suspend fun packGalleryPagesToZip(
    context: Context,
    urls: List<String>,
    destZip: File,
    referer: String,
    cookies: String,
    userAgent: String,
    candidateChains: List<List<String>> = emptyList(),
    onWebViewReady: (WebView?) -> Unit = {},
    onPreviewBitmap: (bitmap: Bitmap, pageNumber: Int, label: String) -> Unit = { _, _, _ -> },
    onResolution: (String) -> Unit = {},
    onEngineTag: (String) -> Unit = {},
    onProgress: (done: Int, total: Int, bytes: Long, speedBps: Long, currentLabel: String, pageNumber: Int) -> Unit
): Int = withContext(Dispatchers.IO) {
    if (urls.isEmpty()) throw IllegalStateException("No se encontraron imágenes para empaquetar.")
    com.example.data.web.HighSpeedDownloadEngine.configureUnlimitedNetworking()

    val total = urls.size
    val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    val ua = userAgent.ifBlank {
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    }
    val doneFlags = Array(total) { AtomicBoolean(false) }
    val writtenFlags = Array(total) { AtomicBoolean(false) }
    val doneCount = AtomicInteger(0)
    val savedCount = AtomicInteger(0)
    val totalBytesCounter = java.util.concurrent.atomic.AtomicLong(0L)
    val lastLabelRef = java.util.concurrent.atomic.AtomicReference("")
    val lastPageNumRef = AtomicInteger(0)
    val lastPreviewMs = java.util.concurrent.atomic.AtomicLong(0L)
    val zipLock = Any()

    // Accurate rolling ~1s speed window so real MB/s updates immediately
    val speedSamples = java.util.ArrayDeque<Pair<Long, Long>>()
    speedSamples.addLast(android.os.SystemClock.elapsedRealtime() to 0L)
    var currentSpeedBps = 0L
    val tickerActive = AtomicBoolean(true)

    val speedTickerJob = launch {
        while (tickerActive.get()) {
            kotlinx.coroutines.delay(140L)
            val now = android.os.SystemClock.elapsedRealtime()
            val curBytes = totalBytesCounter.get()
            speedSamples.addLast(now to curBytes)
            while (speedSamples.size > 2 && now - speedSamples.first.first > 1200L) {
                speedSamples.removeFirst()
            }
            val oldest = speedSamples.first
            val dtMs = (now - oldest.first).coerceAtLeast(1L)
            val dBytes = (curBytes - oldest.second).coerceAtLeast(0L)
            currentSpeedBps = (dBytes * 1000L) / dtMs
            val curDone = doneCount.get()
            val lbl = lastLabelRef.get()
            val pg = lastPageNumRef.get()
            val spd = currentSpeedBps
            mainHandler.post { onProgress(curDone, total, curBytes, spd, lbl, pg) }
        }
    }

    fun emitPreview(idx: Int, bytes: ByteArray, force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastPreviewMs.get()
        if (!force && now - prev < 50L) return
        if (!force && !lastPreviewMs.compareAndSet(prev, now)) return
        if (force) lastPreviewMs.set(now)
        val bmp = decodeFastPreviewBitmap(bytes, 320) ?: return
        val lbl = shortLabelForUrl(urls[idx])
        mainHandler.post { onPreviewBitmap(bmp, idx + 1, lbl) }
    }

    fun reportDone(idx: Int, label: String) {
        if (doneFlags[idx].compareAndSet(false, true)) {
            val cur = doneCount.incrementAndGet()
            lastLabelRef.set(label)
            lastPageNumRef.set(idx + 1)
            val curBytes = totalBytesCounter.get()
            val spd = currentSpeedBps
            mainHandler.post { onProgress(cur, total, curBytes, spd, label, idx + 1) }
        }
    }

    var helperWebView: WebView? = null
    val chunkBuffers = ConcurrentHashMap<Int, Pair<String, StringBuilder>>()
    val activeOriginNav = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<Boolean>?>(null)
    val activeBatchDone = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<Unit>?>(null)
    val lastActivityMs = java.util.concurrent.atomic.AtomicLong(android.os.SystemClock.elapsedRealtime())

    try {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip), 512 * 1024)).use { zos ->
            fun writeEntry(idx: Int, ext: String, bytes: ByteArray, precomputedCrc: Long? = null): Boolean {
                if (bytes.isEmpty()) return false
                if (!writtenFlags[idx].compareAndSet(false, true)) return false
                val crcVal = precomputedCrc ?: java.util.zip.CRC32().apply { update(bytes) }.value
                val entry = ZipEntry(String.format(Locale.ROOT, "%04d.%s", idx + 1, ext)).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    crc = crcVal
                }
                synchronized(zipLock) {
                    zos.putNextEntry(entry)
                    zos.write(bytes)
                    zos.closeEntry()
                }
                savedCount.incrementAndGet()
                return true
            }

            // 1. Decode inline data:image URLs immediately and collect HTTP(S) URLs
            val httpEntries = mutableListOf<Pair<Int, String>>()
            urls.forEachIndexed { idx, raw ->
                if (raw.startsWith("data:image/", ignoreCase = true)) {
                    runCatching {
                        val header = raw.substringBefore(",")
                        val payload = raw.substringAfter(",", "")
                        if (payload.isNotBlank() && header.contains(";base64", ignoreCase = true)) {
                            val bytes = android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                            if (bytes.isNotEmpty()) {
                                totalBytesCounter.addAndGet(bytes.size.toLong())
                                val mime = header.removePrefix("data:").substringBefore(';')
                                writeEntry(idx, quickExtFromUrlOrMime("", mime), bytes)
                                emitPreview(idx, bytes)
                            }
                        }
                    }
                    reportDone(idx, "#${idx + 1}")
                } else if (raw.startsWith("http", ignoreCase = true)) {
                    httpEntries.add(idx to raw)
                } else {
                    reportDone(idx, "#${idx + 1}")
                }
            }

            // 2. Primary engine: FastGalleryCbzEngine (Android 14+ native HttpEngine QUIC/H2 + multi-socket HTTP/1.1 + hedged mirror racing + early 403 escalation)
            val bestFallbackByIdx = ConcurrentHashMap<Int, Triple<Int, String, ByteArray>>()
            val lastResReported = java.util.concurrent.atomic.AtomicLong(0L)

            fun probeDimensions(bytes: ByteArray): Pair<Int, Int> {
                if (bytes.size < 32) return 0 to 0
                return runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
                }.getOrDefault(0 to 0)
            }

            fun reportResolutionIfFresh(w: Int, h: Int) {
                if (w <= 0 || h <= 0) return
                val now = android.os.SystemClock.elapsedRealtime()
                val prev = lastResReported.get()
                if (now - prev < 180L && prev != 0L) return
                if (lastResReported.compareAndSet(prev, now)) {
                    val txt = "${w}×${h}"
                    mainHandler.post { onResolution(txt) }
                }
            }

            val batchResult = com.example.data.web.FastGalleryCbzEngine.downloadBatch(
                context = context,
                httpEntries = httpEntries,
                candidateChains = candidateChains,
                referer = referer,
                cookies = cookies,
                userAgent = ua,
                totalPages = total,
                totalBytesCounter = totalBytesCounter,
                isThumbnailUrl = { WebPageImageScanner.isLikelyThumbnailUrl(it) },
                extFromUrlOrMime = { u, m -> quickExtFromUrlOrMime(u, m) },
                dirKeyOf = { dirKeyOfUrl(it) },
                originOf = { originOfUrl(it) },
                shortLabelOf = { shortLabelForUrl(it) },
                onWriteEntry = { idx, ext, bytes, crcVal -> writeEntry(idx, ext, bytes, crcVal) },
                onPreview = { idx, bytes, force -> emitPreview(idx, bytes, force) },
                onResolution = { resText -> mainHandler.post { onResolution(resText) } },
                onEngineTag = { tag -> mainHandler.post { onEngineTag(tag) } },
                onPageDone = { idx, label -> reportDone(idx, label) }
            )
            bestFallbackByIdx.putAll(batchResult.bestFallbackByIdx)

            // 3. Resilient full-chain WebView fallback for URLs blocked by Cloudflare/403/429 in direct engines
            val blockedEntries = batchResult.blockedForWebView.filter { !writtenFlags[it.first].get() }
            if (blockedEntries.isNotEmpty()) {
                mainHandler.post { onEngineTag("WV") }
                val originGroups = LinkedHashMap<String, MutableList<Pair<Int, List<String>>>>()
                blockedEntries.forEach { pair ->
                    val origin = originOfUrl(pair.second.firstOrNull().orEmpty())
                    if (origin.isNotBlank()) {
                        originGroups.getOrPut(origin) { mutableListOf() }.add(pair)
                    }
                }
                if (originGroups.isNotEmpty()) {
                    val bridge = object {
                        @JavascriptInterface
                        fun onImage(idx: Int, mime: String, b64: String) {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                            if (idx !in 0 until total) return
                            runCatching {
                                val cleanB64 = b64.substringAfter("base64,", b64)
                                val bytes = android.util.Base64.decode(cleanB64, android.util.Base64.DEFAULT)
                                if (bytes.isNotEmpty()) {
                                    val ext = quickExtFromUrlOrMime(urls[idx], mime)
                                    val (w, h) = probeDimensions(bytes)
                                    if (writeEntry(idx, ext, bytes)) {
                                        totalBytesCounter.addAndGet(bytes.size.toLong())
                                        emitPreview(idx, bytes)
                                        reportResolutionIfFresh(w, h)
                                    }
                                }
                            }
                            if (writtenFlags[idx].get()) reportDone(idx, shortLabelForUrl(urls[idx]))
                        }

                        @JavascriptInterface
                        fun onChunkStart(idx: Int, mime: String) {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                            chunkBuffers[idx] = mime to StringBuilder()
                        }

                        @JavascriptInterface
                        fun onChunk(idx: Int, chunk: String) {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                            chunkBuffers[idx]?.second?.append(chunk)
                        }

                        @JavascriptInterface
                        fun onChunkEnd(idx: Int) {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                            val entry = chunkBuffers.remove(idx) ?: return
                            if (idx !in 0 until total) return
                            runCatching {
                                val raw = entry.second.toString()
                                val cleanB64 = raw.substringAfter("base64,", raw)
                                val bytes = android.util.Base64.decode(cleanB64, android.util.Base64.DEFAULT)
                                if (bytes.isNotEmpty()) {
                                    val ext = quickExtFromUrlOrMime(urls[idx], entry.first)
                                    val (w, h) = probeDimensions(bytes)
                                    if (writeEntry(idx, ext, bytes)) {
                                        totalBytesCounter.addAndGet(bytes.size.toLong())
                                        emitPreview(idx, bytes)
                                        reportResolutionIfFresh(w, h)
                                    }
                                }
                            }
                            if (writtenFlags[idx].get()) reportDone(idx, shortLabelForUrl(urls[idx]))
                        }

                        @JavascriptInterface
                        fun onPing() {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                        }

                        @JavascriptInterface
                        fun onFail(idx: Int) {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                            chunkBuffers.remove(idx)
                        }

                        @JavascriptInterface
                        fun onBatchDone() {
                            lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                            activeBatchDone.get()?.complete(Unit)
                        }
                    }

                    // Ephemeral authenticated 127.0.0.1 loopback pipe streams raw binary Blobs
                    // straight to Kotlin (zero FileReader/Base64 CPU overhead or 33% bloat!)
                    val pipeToken = java.util.UUID.randomUUID().toString().replace("-", "")
                    val pipeRunning = AtomicBoolean(true)
                    val pipeServer: java.net.ServerSocket? = runCatching {
                        java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
                    }.getOrNull()
                    val pipePort = pipeServer?.localPort ?: 0
                    val pipeAcceptJob = if (pipeServer != null && pipePort > 0) {
                        launch(Dispatchers.IO) {
                            try {
                                while (pipeRunning.get() && !pipeServer.isClosed) {
                                    val sock = try {
                                        pipeServer.accept()
                                    } catch (_: Throwable) {
                                        break
                                    }
                                    launch(Dispatchers.IO) {
                                        sock.use { s ->
                                            runCatching {
                                                s.soTimeout = 20_000
                                                val ins = java.io.BufferedInputStream(s.getInputStream(), 64 * 1024)
                                                val outs = s.getOutputStream()
                                                fun readHttpLine(): String {
                                                    val sb = StringBuilder()
                                                    while (true) {
                                                        val b = ins.read()
                                                        if (b == -1 || b == '\n'.code) break
                                                        if (b != '\r'.code) sb.append(b.toChar())
                                                        if (sb.length > 8192) break
                                                    }
                                                    return sb.toString()
                                                }
                                                val reqLine = readHttpLine()
                                                if (reqLine.isBlank()) return@runCatching
                                                val parts = reqLine.split(' ')
                                                val method = parts.getOrNull(0).orEmpty().uppercase(Locale.ROOT)
                                                val target = parts.getOrNull(1).orEmpty()
                                                var contentLen = 0
                                                while (true) {
                                                    val hdr = readHttpLine()
                                                    if (hdr.isEmpty()) break
                                                    if (hdr.startsWith("Content-Length:", ignoreCase = true)) {
                                                        contentLen = hdr.substringAfter(':').trim().toIntOrNull() ?: 0
                                                    }
                                                }
                                                val corsHdrs = "Access-Control-Allow-Origin: *\r\n" +
                                                    "Access-Control-Allow-Methods: POST, OPTIONS\r\n" +
                                                    "Access-Control-Allow-Headers: *\r\n" +
                                                    "Access-Control-Allow-Private-Network: true\r\n" +
                                                    "Connection: close\r\n"
                                                if (method == "OPTIONS") {
                                                    outs.write(("HTTP/1.1 204 No Content\r\n$corsHdrs\r\n").toByteArray(Charsets.US_ASCII))
                                                    outs.flush()
                                                    return@runCatching
                                                }
                                                if (method != "POST" || contentLen !in 1024..(24 * 1024 * 1024)) {
                                                    outs.write(("HTTP/1.1 400 Bad Request\r\n${corsHdrs}Content-Length: 0\r\n\r\n").toByteArray(Charsets.US_ASCII))
                                                    outs.flush()
                                                    return@runCatching
                                                }
                                                val query = target.substringAfter('?', "")
                                                val qParams = HashMap<String, String>(6)
                                                query.split('&').forEach { kv ->
                                                    val eq = kv.indexOf('=')
                                                    if (eq > 0) {
                                                        val k = kv.substring(0, eq)
                                                        val v = runCatching { java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8") }.getOrDefault("")
                                                        qParams[k] = v
                                                    }
                                                }
                                                if (qParams["t"] != pipeToken) {
                                                    outs.write(("HTTP/1.1 403 Forbidden\r\n${corsHdrs}Content-Length: 0\r\n\r\n").toByteArray(Charsets.US_ASCII))
                                                    outs.flush()
                                                    return@runCatching
                                                }
                                                val idx = qParams["i"]?.toIntOrNull() ?: -1
                                                val mime = qParams["m"].orEmpty()
                                                if (idx !in 0 until total) {
                                                    outs.write(("HTTP/1.1 400 Bad Request\r\n${corsHdrs}Content-Length: 0\r\n\r\n").toByteArray(Charsets.US_ASCII))
                                                    outs.flush()
                                                    return@runCatching
                                                }
                                                val bytes = ByteArray(contentLen)
                                                var off = 0
                                                while (off < contentLen) {
                                                    val r = ins.read(bytes, off, contentLen - off)
                                                    if (r <= 0) break
                                                    off += r
                                                }
                                                lastActivityMs.set(android.os.SystemClock.elapsedRealtime())
                                                if (off == contentLen) {
                                                    val ext = quickExtFromUrlOrMime(urls[idx], mime)
                                                    val (w, h) = probeDimensions(bytes)
                                                    if (writeEntry(idx, ext, bytes)) {
                                                        totalBytesCounter.addAndGet(bytes.size.toLong())
                                                        emitPreview(idx, bytes)
                                                        reportResolutionIfFresh(w, h)
                                                    }
                                                    if (writtenFlags[idx].get()) reportDone(idx, shortLabelForUrl(urls[idx]))
                                                    outs.write(("HTTP/1.1 200 OK\r\n${corsHdrs}Content-Length: 2\r\n\r\nOK").toByteArray(Charsets.US_ASCII))
                                                    outs.flush()
                                                } else {
                                                    outs.write(("HTTP/1.1 400 Bad Request\r\n${corsHdrs}Content-Length: 0\r\n\r\n").toByteArray(Charsets.US_ASCII))
                                                    outs.flush()
                                                }
                                            }
                                        }
                                    }
                                }
                            } finally {
                                runCatching { pipeServer.close() }
                            }
                        }
                    } else null

                    val wv = withContext(Dispatchers.Main) {
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                            settings.loadsImagesAutomatically = true
                            settings.blockNetworkImage = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                            settings.userAgentString = ua
                            runCatching {
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)
                            }
                            setDownloadListener { _, _, _, _, _ -> activeOriginNav.get()?.complete(false) }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    activeOriginNav.get()?.complete(true)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) activeOriginNav.get()?.complete(false)
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: android.webkit.SslErrorHandler?,
                                    error: android.net.http.SslError?
                                ) {
                                    handler?.cancel()
                                    activeOriginNav.get()?.complete(false)
                                }
                            }
                            addJavascriptInterface(bridge, "__kuroFastCbz")
                        }.also { onWebViewReady(it) }
                    }
                    helperWebView = wv

                    suspend fun runWebViewBatch(
                        pendingList: List<Pair<Int, List<String>>>,
                        concurrency: Int,
                        reqTimeoutMs: Long
                    ) {
                        if (pendingList.isEmpty()) return
                        val jsonArr = JSONArray()
                        pendingList.forEach { (idx, chain) ->
                            val cArr = JSONArray()
                            chain.take(10).forEach { cArr.put(it) }
                            jsonArr.put(JSONObject().put("i", idx).put("c", cArr))
                        }
                        val batchDeferred = CompletableDeferred<Unit>()
                        activeBatchDone.set(batchDeferred)
                        lastActivityMs.set(android.os.SystemClock.elapsedRealtime())

                        val js = """
                            (function(){
                              try {
                                var items = $jsonArr;
                                var concurrency = $concurrency;
                                var reqTimeoutMs = $reqTimeoutMs;
                                var ptr = 0;
                                var active = 0;
                                var finished = false;
                                var learnedDir = '';
                                var learnedExt = '';
                                var pipePort = $pipePort;
                                var pipeToken = '$pipeToken';
                                var pipeEnabled = (pipePort > 0);
                                function finish(){
                                  if (finished) return;
                                  finished = true;
                                  try { window.__kuroFastCbz.onBatchDone(); } catch(_){}
                                }
                                function ping(){
                                  try { window.__kuroFastCbz.onPing(); } catch(_){}
                                }
                                function reorderWithLearned(candidates){
                                  if (!learnedDir && !learnedExt) return candidates;
                                  var preferred = [];
                                  var rest = [];
                                  for (var k = 0; k < candidates.length; k++) {
                                    var u = candidates[k];
                                    var clean = u.split('?')[0].split('#')[0];
                                    var dir = clean.substring(0, clean.lastIndexOf('/'));
                                    var ext = clean.substring(clean.lastIndexOf('.') + 1).toLowerCase();
                                    if (learnedDir && dir === learnedDir && (!learnedExt || ext === learnedExt)) {
                                      preferred.push(u);
                                    } else {
                                      rest.push(u);
                                    }
                                  }
                                  return preferred.concat(rest);
                                }
                                function recordWin(url){
                                  var clean = url.split('?')[0].split('#')[0];
                                  var slash = clean.lastIndexOf('/');
                                  var dot = clean.lastIndexOf('.');
                                  if (slash > 8) learnedDir = clean.substring(0, slash);
                                  if (dot > slash) learnedExt = clean.substring(dot + 1).toLowerCase();
                                }
                                function sendDataUrl(idx, mime, dataUrl){
                                  var maxPart = 450000;
                                  if (dataUrl.length <= maxPart) {
                                    window.__kuroFastCbz.onImage(idx, mime, dataUrl);
                                  } else {
                                    window.__kuroFastCbz.onChunkStart(idx, mime);
                                    for (var p = 0; p < dataUrl.length; p += maxPart) {
                                      window.__kuroFastCbz.onChunk(idx, dataUrl.slice(p, p + maxPart));
                                    }
                                    window.__kuroFastCbz.onChunkEnd(idx);
                                  }
                                }
                                function deliverViaBase64(idx, mime, blob, targetUrl){
                                  return new Promise(function(resolve, reject){
                                    var fr = new FileReader();
                                    fr.onloadend = function(){
                                      if (typeof fr.result === 'string' && fr.result.length > 64) {
                                        recordWin(targetUrl);
                                        sendDataUrl(idx, mime || blob.type || '', fr.result);
                                        resolve(true);
                                      } else reject(new Error('empty'));
                                    };
                                    fr.onerror = function(){ reject(new Error('fr')); };
                                    fr.readAsDataURL(blob);
                                  });
                                }
                                function deliverBlob(idx, mime, blob, targetUrl){
                                  if (!pipeEnabled) {
                                    return deliverViaBase64(idx, mime, blob, targetUrl);
                                  }
                                  var ep = 'http://127.0.0.1:' + pipePort + '/img?t=' + pipeToken + '&i=' + idx + '&m=' + encodeURIComponent(mime || blob.type || '');
                                  return fetch(ep, { method: 'POST', body: blob, mode: 'cors', credentials: 'omit' }).then(function(pr){
                                    if (!pr || !pr.ok) throw new Error('pipe_http');
                                    recordWin(targetUrl);
                                    return true;
                                  }).catch(function(){
                                    pipeEnabled = false;
                                    return deliverViaBase64(idx, mime, blob, targetUrl);
                                  });
                                }
                                function tryCandidate(cands, item, pos){
                                  if (!cands || pos >= cands.length) {
                                    return Promise.reject(new Error('exhausted'));
                                  }
                                  ping();
                                  var targetUrl = cands[pos];
                                  var ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
                                  var timer = ctrl ? setTimeout(function(){ try { ctrl.abort(); } catch(_){} }, reqTimeoutMs) : null;
                                  var opts = { credentials: 'include', cache: 'force-cache' };
                                  if (ctrl) opts.signal = ctrl.signal;
                                  return fetch(targetUrl, opts).then(function(r){
                                    if (!r || !r.ok) throw new Error('http_' + (r ? r.status : 0));
                                    var mime = r.headers.get('content-type') || '';
                                    if (mime.indexOf('text/html') !== -1 || mime.indexOf('application/json') !== -1) throw new Error('not-img');
                                    return r.blob().then(function(blob){
                                      if (!blob || blob.size < 1024) throw new Error('tiny');
                                      ping();
                                      return deliverBlob(item.i, mime || blob.type || '', blob, targetUrl);
                                    });
                                  }).catch(function(){
                                    return tryCandidate(cands, item, pos + 1);
                                  }).finally(function(){
                                    if (timer) clearTimeout(timer);
                                  });
                                }
                                function next(){
                                  while (active < concurrency && ptr < items.length) {
                                    var it = items[ptr++];
                                    active++;
                                    (function(item){
                                      var ordered = reorderWithLearned(item.c || []);
                                      tryCandidate(ordered, item, 0).catch(function(){
                                        try { window.__kuroFastCbz.onFail(item.i); } catch(_){}
                                      }).finally(function(){
                                        active--;
                                        if (ptr >= items.length && active === 0) finish();
                                        else next();
                                      });
                                    })(it);
                                  }
                                  if (items.length === 0 && active === 0) finish();
                                }
                                next();
                              } catch(e) {
                                try { window.__kuroFastCbz.onBatchDone(); } catch(_){}
                              }
                            })();
                        """.trimIndent()
                        withContext(Dispatchers.Main) { wv.evaluateJavascript(js, null) }
                        while (!batchDeferred.isCompleted) {
                            currentCoroutineContext().ensureActive()
                            val doneNow = withTimeoutOrNull(1000L) { batchDeferred.await() } != null
                            if (doneNow) break
                            if (android.os.SystemClock.elapsedRealtime() - lastActivityMs.get() > 30_000L) break
                        }
                        activeBatchDone.set(null)
                        chunkBuffers.clear()
                    }

                    try {
                        for ((origin, group) in originGroups) {
                            currentCoroutineContext().ensureActive()
                            val navTargets = buildList {
                                add(group.first().second.first())
                                if (referer.startsWith("http", true)) add(referer)
                            }.distinct()
                            var ready = false
                            for (navUrl in navTargets) {
                                val navDeferred = CompletableDeferred<Boolean>()
                                activeOriginNav.set(navDeferred)
                                withContext(Dispatchers.Main) {
                                    val hdrs = if (referer.isNotBlank()) mapOf("Referer" to referer) else emptyMap()
                                    wv.loadUrl(navUrl, hdrs)
                                }
                                val navOk = withTimeoutOrNull(10_000L) { navDeferred.await() } ?: false
                                activeOriginNav.set(null)
                                if (navOk) {
                                    ready = true
                                    break
                                }
                            }
                            if (!ready) continue

                            // Pass 1: 3 parallel fetches with generous 25s timeout (prevents 8s mid-download aborts!)
                            val pendingPass1 = group.filter { !writtenFlags[it.first].get() }
                            runWebViewBatch(pendingPass1, concurrency = 3, reqTimeoutMs = 25_000L)

                            // Pass 2: sequential retry (concurrency = 1, 30s timeout) for any page missed on Pass 1
                            val pendingPass2 = group.filter { !writtenFlags[it.first].get() }
                            if (pendingPass2.isNotEmpty()) {
                                runWebViewBatch(pendingPass2, concurrency = 1, reqTimeoutMs = 30_000L)
                            }
                        }
                    } finally {
                        pipeRunning.set(false)
                        runCatching { pipeServer?.close() }
                        pipeAcceptJob?.cancel()
                    }
                }
            }

            // 4. Write best fallback bytes ONLY for pages that actually have valid fallback bytes (never fake progress!)
            for (i in 0 until total) {
                if (!writtenFlags[i].get()) {
                    val fb = bestFallbackByIdx[i]
                    if (fb != null) {
                        if (writeEntry(i, fb.second, fb.third)) {
                            totalBytesCounter.addAndGet(fb.third.size.toLong())
                            emitPreview(i, fb.third)
                            reportDone(i, shortLabelForUrl(urls[i]))
                        }
                    }
                }
            }
        }
        val finalSaved = savedCount.get()
        if (finalSaved == 0) {
            runCatching { destZip.delete() }
            throw IllegalStateException("No se pudieron descargar las imágenes.")
        }
        finalSaved
    } finally {
        tickerActive.set(false)
        speedTickerJob.cancel()
        activeOriginNav.get()?.cancel()
        activeBatchDone.get()?.cancel()
        chunkBuffers.clear()
        val wv = helperWebView
        if (wv != null) {
            withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                onWebViewReady(null)
                runCatching {
                    (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                    wv.stopLoading()
                    wv.removeJavascriptInterface("__kuroFastCbz")
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            }
        }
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
        val stepPx = (vh * 0.85f).roundToInt().coerceAtLeast(420)
        val totalSteps = ((maxH - vh).coerceAtLeast(0) / stepPx + 1).coerceIn(2, 10)
        for (step in 1..totalSteps) {
            val frac = step.toFloat() / totalSteps.toFloat()
            val targetY = ((maxH - vh).coerceAtLeast(0) * frac).roundToInt()
            withContext(Dispatchers.Main) {
                webView.evaluateJavascript(
                    "(function(){ window.scrollTo($origX, $targetY); window.dispatchEvent(new Event('scroll')); })();",
                    null
                )
            }
            delay(75L)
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
    } else if (unhydratedLazy > 0 || smallLoaded > 0) {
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
    currentCoroutineContext().ensureActive()
    val appContext = withContext(Dispatchers.Main) { webView.context.applicationContext }

    fun needsHighResLookup(img: ExtractedWebImage): Boolean =
        !img.qualityReason.contains("ruido", ignoreCase = true) &&
            !img.qualityReason.contains("fuera del visor", ignoreCase = true) &&
            !img.qualityReason.equals("Resolución original verificada", ignoreCase = true) &&
            (!img.viewerPageUrl.isNullOrBlank() ||
                img.highResUrl.isNullOrBlank() ||
                WebPageImageScanner.isLikelyThumbnailUrl(img.highResUrl ?: img.url) ||
                (maxOf(img.width, img.height) in 1..479))

    runCatching { CookieManager.getInstance().flush() }
    val initialCookies = runCatching {
        CookieManager.getInstance().getCookie(liveUrl).orEmpty()
    }.getOrDefault("").ifBlank { draft.cookies }

    // 0. Fast Direct-CDN HEAD/Range probe (only when image looks like a thumbnail or has upgrade candidates/viewer hints)
    val directProbeItems = draft.images
        .filter { needsHighResLookup(it) }
        .mapNotNull { img ->
            val rawBase = img.url.trim()
            val hiBase = img.highResUrl?.trim().orEmpty()
            val rawLooksThumb = rawBase.isNotBlank() && WebPageImageScanner.isLikelyThumbnailUrl(rawBase)
            val hasAlternateHint = (hiBase.isNotBlank() && !hiBase.equals(rawBase, ignoreCase = true)) ||
                img.candidateUrls.any { it.isNotBlank() && !it.equals(rawBase, ignoreCase = true) }
            if (img.viewerPageUrl.isNullOrBlank() && !rawLooksThumb && !hasAlternateHint && maxOf(img.width, img.height) >= 480) {
                return@mapNotNull null
            }
            val probeCandidates = (
                (if (hiBase.isNotBlank()) com.example.data.web.OriginalQualityOracle.predictCandidates(hiBase) else emptyList()) +
                    (if (rawBase.isNotBlank()) com.example.data.web.OriginalQualityOracle.predictCandidates(rawBase) else emptyList()) +
                    listOfNotNull(hiBase.takeIf { it.isNotBlank() && !it.equals(rawBase, ignoreCase = true) }) +
                    img.candidateUrls +
                    (if (hiBase.isNotBlank()) WebMangaCreator.deriveFullResolutionCandidates(hiBase, includeSpeculative = false) else emptyList()) +
                    (if (rawBase.isNotBlank()) WebMangaCreator.deriveFullResolutionCandidates(rawBase, includeSpeculative = false) else emptyList())
                )
                .filter { it.startsWith("http", ignoreCase = true) && !WebPageImageScanner.isLikelyThumbnailUrl(it) }
                .distinct()
                .take(12)
            if (probeCandidates.isEmpty()) null else img.id to probeCandidates
        }

    var workingDraft = if (initialCookies.isNotBlank()) draft.copy(cookies = initialCookies) else draft
    var verifiedByProbeIds: Set<String> = emptySet()

    // NEW Phase -1: One-Shot Chromium Gallery Manifest Harvesting (0-1 request inside live WebView)
    // Extracts real original URLs from PerformanceResourceTiming, inline <script> JSON (media_id/pages),
    // and page-1 viewer HTML without firing 100+ sequential OkHttp probes.
    val manifest = runCatching {
        com.example.data.web.ChromiumManifestAndPipeEngine.harvestGalleryManifestViaWebView(
            webView = webView,
            pageUrl = liveUrl
        )
    }.getOrNull()
    if (manifest != null) {
        manifest.discoveredPairs.forEach { (low, hi) ->
            com.example.data.web.OriginalQualityOracle.recordVerifiedPair(low, hi)
        }
        if (manifest.verifiedByPageNum.isNotEmpty()) {
            val pageNumRe = Regex("""/(\d+)t?\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$)|/(\d+)/?$""", RegexOption.IGNORE_CASE)
            val upgradedIds = hashSetOf<String>()
            workingDraft = workingDraft.copy(
                images = workingDraft.images.map { img ->
                    val probeTarget = img.viewerPageUrl?.takeIf { it.isNotBlank() } ?: img.highResUrl ?: img.url
                    val m = pageNumRe.find(probeTarget)
                    val pNum = (m?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                        ?: m?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() })?.toIntOrNull()
                    val exactUrl = pNum?.let { manifest.verifiedByPageNum[it] } ?: return@map img
                    upgradedIds.add(img.id)
                    if (img.url.isNotBlank() && !img.url.equals(exactUrl, ignoreCase = true)) {
                        com.example.data.web.OriginalQualityOracle.recordVerifiedPair(img.url, exactUrl)
                    }
                    img.copy(
                        url = exactUrl,
                        highResUrl = exactUrl,
                        candidateUrls = (listOf(exactUrl) + img.candidateUrls).distinct(),
                        isLowQuality = false,
                        qualityReason = "Resolución original verificada"
                    )
                }
            )
            if (upgradedIds.isNotEmpty()) {
                verifiedByProbeIds = verifiedByProbeIds + upgradedIds
            }
        }
    }

    val remainingProbeItems = directProbeItems.filter { it.first !in verifiedByProbeIds }
    if (remainingProbeItems.isNotEmpty()) {
        val probeTotal = remainingProbeItems.size
        onProgress(0, probeTotal)
        // Phase 0A: OkHttp HEAD/Range first (no CORS restrictions, instant HTTP/2 pool, real cookie jar)
        val probedById = WebMangaCreator.probeDirectHighResCandidatesFast(
            context = appContext,
            items = remainingProbeItems,
            pageReferer = liveUrl,
            userAgent = workingDraft.userAgent,
            cookies = workingDraft.cookies,
            onProgress = { done, total ->
                onProgress(done.coerceAtMost(probeTotal), maxOf(probeTotal, total))
            }
        )
        if (probedById.isNotEmpty()) {
            verifiedByProbeIds = verifiedByProbeIds + probedById.keys
            workingDraft = workingDraft.copy(
                images = workingDraft.images.map { img ->
                    val verifiedUrl = probedById[img.id] ?: return@map img
                    // Teach the oracle immediately so remaining sibling pages upgrade in 0.01ms
                    if (img.url.isNotBlank() && !img.url.equals(verifiedUrl, ignoreCase = true)) {
                        com.example.data.web.OriginalQualityOracle.recordVerifiedPair(img.url, verifiedUrl)
                    }
                    img.copy(
                        url = verifiedUrl,
                        highResUrl = verifiedUrl,
                        candidateUrls = (listOf(verifiedUrl) + img.candidateUrls).distinct(),
                        // Keep viewerPageUrl as a safety net so failed-page rescue / ChapterQualityGuard can still fall back
                        viewerPageUrl = img.viewerPageUrl,
                        isLowQuality = false,
                        qualityReason = "Resolución original verificada"
                    )
                }
            )
        }

        // Phase 0B: Chromium Promise.any() HTTP/2 racing only for leftovers OkHttp couldn't confirm (e.g. Cloudflare TLS)
        val chromiumLeftovers = remainingProbeItems.filter { it.first !in verifiedByProbeIds }
        if (chromiumLeftovers.isNotEmpty()) {
            val base = probedById.size
            val chromiumRacedById = runCatching {
                com.example.data.web.ChromiumManifestAndPipeEngine.raceOriginalCandidatesViaWebView(
                    webView = webView,
                    items = chromiumLeftovers,
                    concurrency = 24,
                    onProgress = { done, total ->
                        onProgress((base + done).coerceAtMost(probeTotal), maxOf(probeTotal, base + total))
                    }
                )
            }.getOrDefault(emptyMap())
            if (chromiumRacedById.isNotEmpty()) {
                verifiedByProbeIds = verifiedByProbeIds + chromiumRacedById.keys
                workingDraft = workingDraft.copy(
                    images = workingDraft.images.map { img ->
                        val verifiedUrl = chromiumRacedById[img.id] ?: return@map img
                        if (img.url.isNotBlank() && !img.url.equals(verifiedUrl, ignoreCase = true)) {
                            com.example.data.web.OriginalQualityOracle.recordVerifiedPair(img.url, verifiedUrl)
                        }
                        img.copy(
                            url = verifiedUrl,
                            highResUrl = verifiedUrl,
                            candidateUrls = (listOf(verifiedUrl) + img.candidateUrls).distinct(),
                            viewerPageUrl = img.viewerPageUrl,
                            isLowQuality = false,
                            qualityReason = "Resolución original verificada"
                        )
                    }
                )
            }
        }
    }

    currentCoroutineContext().ensureActive()

    val viewerUrls = workingDraft.images
        .filter { img ->
            img.id !in verifiedByProbeIds &&
                !img.viewerPageUrl.isNullOrBlank() &&
                needsHighResLookup(img)
        }
        .mapNotNull { it.viewerPageUrl?.trim()?.takeIf { u -> u.isNotBlank() } }
        .distinct()
    if (viewerUrls.isEmpty()) {
        val freshCookies = runCatching {
            CookieManager.getInstance().getCookie(liveUrl).orEmpty()
        }.getOrDefault("")
        return if (freshCookies.isNotBlank()) workingDraft.copy(cookies = freshCookies) else workingDraft
    }

    val total = viewerUrls.size
    onProgress(0, total)

    val combinedMap = LinkedHashMap<String, WebPageImageScanner.ViewerLinkResolution>()

    // 1. Fast parallel OkHttp HTML resolution across all hosts
    val fastMap = WebMangaCreator.resolveViewerPagesBatchFast(
        context = appContext,
        viewerUrls = viewerUrls,
        pageReferer = liveUrl,
        userAgent = workingDraft.userAgent,
        cookies = workingDraft.cookies,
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

    currentCoroutineContext().ensureActive()

    // 2. For any links blocked by Cloudflare/TLS or needing live WebView cookies, resolve via in-page JS (24 concurrent)
    val jsPendingUrls = viewerUrls.filter { it !in combinedMap }
    val remainingUrls = mutableListOf<String>()
    if (jsPendingUrls.isNotEmpty()) {
        val baseDone = combinedMap.size
        val urlsJson = JSONArray().apply { jsPendingUrls.forEach { put(it) } }.toString()
        val dynamicTimeoutMs = maxOf(15_000L, (jsPendingUrls.size * 450L).coerceAtMost(40_000L))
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

    currentCoroutineContext().ensureActive()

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

    val upgraded = if (combinedMap.isEmpty()) {
        workingDraft
    } else {
        WebPageImageScanner.applyViewerLinkResolutionsToDraft(workingDraft, combinedMap)
    }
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
    val preFiltered = WebPageImageScanner.filterRelevantMangaDraft(parsed)
    val resolved = resolveDraftViewerLinksInvisibly(
        draft = preFiltered,
        webView = webView,
        webHolder = webHolder,
        liveUrl = liveUrl,
        adGuardEnabled = adGuardEnabled,
        onProgress = onProgress
    )
    return WebPageImageScanner.filterRelevantMangaDraft(resolved)
}
