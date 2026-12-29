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
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.filled.Extension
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.runtime.collectAsState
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
import com.example.data.web.ChromeExtensionEngine
import com.example.data.web.DetectedWebVideoItem
import com.example.data.web.InstalledChromeExtension
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.DocumentWebTranslatorEngine
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.InPageWebTranslator
import com.example.data.web.InteractiveImageSelectionState
import com.example.data.web.InteractiveSelectedImageItem
import com.example.data.web.InteractiveSelectedVideoItem
import com.example.data.web.InteractiveSelectionChapter
import com.example.data.web.InteractiveVideoSelectionState
import com.example.data.web.KuroWebTranslatorBridge
import com.example.data.web.SniffedVideoStream
import com.example.data.web.TelegramWebPhotoEngine
import com.example.data.web.TelegramWebVideoEngine
import com.example.data.web.UniversalPageVideoEngine
import com.example.data.web.VideoQualityOption
import com.example.data.web.WebBlobChunkAssembler
import com.example.data.web.WebInteractiveImageSelector
import com.example.data.web.WebInteractiveVideoSelector
import com.example.data.web.WebNovelExtractor
import com.example.data.web.WebPageVideoScanner
import com.example.data.web.WebSeriesCrawler
import com.example.ui.components.KuroHairlineChip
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
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.hypot
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private val SNIFFED_IMAGE_EXT_REGEX = Regex("""\.(?:jpe?g|png|webp|avif|gif|bmp)(?:\?|$)""", RegexOption.IGNORE_CASE)

data class LongPressVideoCandidate(
    val kind: String,
    val url: String,
    val title: String,
    val mimeType: String,
    val ext: String,
    val isHls: Boolean,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationText: String,
    val posterUrl: String,
    val mid: String,
    val peerId: String,
    val subIdx: Int,
    val scrollTop: Int,
    val distFromBottom: Int,
    val shared: Int,
    val clientKind: String,
    val isTelegram: Boolean,
    val rawBlobUrl: String = ""
)

private fun parseLongPressVideoCandidate(obj: JSONObject?): LongPressVideoCandidate? {
    if (obj == null || !obj.optBoolean("found", false)) return null
    val kind = obj.optString("kind", "").trim().lowercase(Locale.ROOT)
    if (kind.isBlank()) return null
    val url = obj.optString("url", "").trim()
    val rawBlobUrl = obj.optString("rawBlobUrl", "").trim()
    val mimeType = obj.optString("mimeType", "video/mp4").trim().ifBlank { "video/mp4" }
    val title = obj.optString("title", "").trim().ifBlank { "Vídeo Web" }
    val isHls = obj.optBoolean("isHls", false) ||
        url.contains(".m3u8", ignoreCase = true) ||
        mimeType.contains("mpegurl", ignoreCase = true)
    val extHint = obj.optString("ext", "").trim().lowercase(Locale.ROOT)
    val ext = when {
        isHls -> "mp4"
        extHint in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v") -> extHint
        else -> WebPageVideoScanner.inferExtAndMime(url.ifBlank { title }, mimeType).first
    }
    return LongPressVideoCandidate(
        kind = kind,
        url = url,
        title = title,
        mimeType = mimeType,
        ext = ext,
        isHls = isHls,
        sizeBytes = obj.optLong("sizeBytes", -1L),
        width = obj.optInt("width", 0).coerceAtLeast(0),
        height = obj.optInt("height", 0).coerceAtLeast(0),
        durationText = obj.optString("duration", "").trim(),
        posterUrl = obj.optString("poster", "").trim(),
        mid = obj.optString("mid", "").trim(),
        peerId = obj.optString("peerId", "").trim(),
        subIdx = obj.optInt("subIdx", 0).coerceAtLeast(0),
        scrollTop = obj.optInt("scrollTop", -1),
        distFromBottom = obj.optInt("distFromBottom", -1),
        shared = obj.optInt("shared", 0),
        clientKind = obj.optString("clientKind", "any").trim().ifBlank { "any" },
        isTelegram = obj.optBoolean("isTelegram", false),
        rawBlobUrl = rawBlobUrl
    )
}

data class LongPressImageCandidate(
    val url: String,
    val title: String,
    val width: Int,
    val height: Int,
    val mid: String = "",
    val peerId: String = "",
    val subIdx: Int = 0,
    val scrollTop: Int = -1,
    val distFromBottom: Int = -1,
    val shared: Boolean = false,
    val key: String = "",
    val isTelegram: Boolean = false
)

private fun parseLongPressImageCandidate(obj: JSONObject?): LongPressImageCandidate? {
    if (obj == null || !obj.optBoolean("found", false)) return null
    val url = obj.optString("url", "").trim()
    val mid = obj.optString("mid", "").trim()
    val isTelegram = obj.optBoolean("isTelegram", false)
    if (url.isBlank() && !(isTelegram && mid.isNotBlank())) return null
    val title = obj.optString("title", "").trim().ifBlank { "imagen_kuro" }
    return LongPressImageCandidate(
        url = url,
        title = title,
        width = obj.optInt("width", 0).coerceAtLeast(0),
        height = obj.optInt("height", 0).coerceAtLeast(0),
        mid = mid,
        peerId = obj.optString("peerId", "").trim(),
        subIdx = obj.optInt("subIdx", 0).coerceAtLeast(0),
        scrollTop = obj.optInt("scrollTop", -1),
        distFromBottom = obj.optInt("distFromBottom", -1),
        shared = obj.optInt("shared", 0) == 1,
        key = obj.optString("key", "").trim(),
        isTelegram = isTelegram
    )
}

private fun isDefiniteHttpVideoUrl(rawUrl: String, mimeHint: String = ""): Boolean {
    val clean = rawUrl.trim()
    if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
        return false
    }
    val m = mimeHint.trim().lowercase(Locale.ROOT)
    if (m.startsWith("video/") || m.contains("mpegurl") || m.contains("dash+xml")) return true
    val low = clean.lowercase(Locale.ROOT)
    if (Regex("""\.(mp4|m4v|webm|mov|mkv|flv|3gp|m3u8|mpd)(\?|$|#|&)""").containsMatchIn(low)) return true
    if (Regex("""/(videoplayback|get_file|get_video)(\?|$|#|/|\.)""").containsMatchIn(low)) return true
    return false
}

private fun isLikelyHtmlVideoPageError(errorMsg: String?): Boolean {
    val low = errorMsg?.lowercase(Locale.ROOT).orEmpty()
    if (low.isBlank()) return false
    return low.contains("html") ||
        low.contains("corrupt") ||
        low.contains("dañad") ||
        low.contains("no contiene un stream") ||
        low.contains("no corresponde") ||
        low.contains("no es un vídeo válido") ||
        low.contains("no es un video válido") ||
        low.contains("not a valid video")
}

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
    var onLongPressVideoDetails: ((video: LongPressVideoCandidate?, url: String, text: String, imgUrl: String, type: Int) -> Unit)? = null
    var onLongPressImageDetails: ((image: LongPressImageCandidate?, video: LongPressVideoCandidate?, url: String, text: String, imgUrl: String, type: Int) -> Unit)? = null
    var onExtensionOpenTab: ((String) -> Unit)? = null
    var onExtensionNavigateActiveTab: ((String) -> Unit)? = null
    var onExtensionReloadActiveTab: (() -> Unit)? = null
    var onExtensionOpenOptions: ((String) -> Unit)? = null

    fun isWebViewDead(wv: WebView?): Boolean = wv == null || deadWebViews.contains(wv)

    private fun safeDestroyWebView(wv: WebView?) {
        if (wv == null) return
        if (!deadWebViews.add(wv)) return
        TelegramWebVideoEngine.unregisterWebView(wv)
        ChromeExtensionEngine.unregisterWebView(wv)
        runCatching {
            wv.removeJavascriptInterface(InPageWebTranslator.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface("__kuroBrowserDl")
            wv.removeJavascriptInterface("__kuroManualBlobBridge")
            wv.removeJavascriptInterface(WebInteractiveImageSelector.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(WebInteractiveVideoSelector.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(TelegramWebVideoEngine.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(TelegramWebPhotoEngine.JS_BRIDGE_NAME)
            wv.removeJavascriptInterface(ChromeExtensionEngine.JS_BRIDGE_NAME)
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
    var lastWebViewError: String? = null
        private set

    fun peekWebView(): WebView? = activeWebView?.takeUnless { isWebViewDead(it) }

    val webView: WebView
        get() = peekWebView() ?: getOrCreateWebViewForTab("tab_main")

    fun getOrCreateWebViewForTabOrNull(tabId: String): WebView? = try {
        getOrCreateWebViewForTab(tabId).also { lastWebViewError = null }
    } catch (t: Throwable) {
        lastWebViewError = t.message?.takeIf { it.isNotBlank() } ?: t::class.java.simpleName
        null
    }

    fun getOrCreateWebViewForTab(tabId: String): WebView {
        val existing = tabPool[tabId]
        if (existing != null && !isWebViewDead(existing)) {
            activeWebView = existing
            runCatching { TelegramWebVideoEngine.registerWebView(tabId, existing) }
            runCatching { ChromeExtensionEngine.registerActiveTabWebView(existing) }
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
        runCatching { TelegramWebVideoEngine.registerWebView(tabId, created) }
        runCatching { ChromeExtensionEngine.registerActiveTabWebView(created) }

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
            if (desired == android.view.View.GONE && !translating) {
                runCatching { wv.onPause() }
                if (wv !== current) {
                    runCatching { wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true) }
                }
            } else if (desired == android.view.View.VISIBLE) {
                runCatching { wv.onResume() }
                runCatching { wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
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
        runCatching {
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = true
                blockNetworkImage = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    runCatching { safeBrowsingEnabled = false }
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
                runCatching { HiddenWebViewHost.syncBrowserUserAgent(userAgentString) }
            }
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
        runCatching { wv.addJavascriptInterface(bridge, InPageWebTranslator.JS_BRIDGE_NAME) }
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
        runCatching { wv.addJavascriptInterface(dlBridge, "__kuroBrowserDl") }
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
        runCatching { wv.addJavascriptInterface(manualBlobBridge, "__kuroManualBlobBridge") }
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
        runCatching { wv.addJavascriptInterface(selectBridge, WebInteractiveImageSelector.JS_BRIDGE_NAME) }
        runCatching {
            wv.addJavascriptInterface(
                TelegramWebVideoEngine.createJavascriptBridge(),
                TelegramWebVideoEngine.JS_BRIDGE_NAME
            )
        }
        runCatching {
            wv.addJavascriptInterface(
                TelegramWebPhotoEngine.createJavascriptBridge(context),
                TelegramWebPhotoEngine.JS_BRIDGE_NAME
            )
        }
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
        runCatching { wv.addJavascriptInterface(videoSelectBridge, WebInteractiveVideoSelector.JS_BRIDGE_NAME) }
        runCatching {
            wv.addJavascriptInterface(
                ChromeExtensionEngine.createJavascriptBridge(
                    context = context,
                    onOpenTab = { url -> onExtensionOpenTab?.invoke(url) },
                    onNavigateActiveTab = { url -> onExtensionNavigateActiveTab?.invoke(url) },
                    onReloadActiveTab = { onExtensionReloadActiveTab?.invoke() },
                    onOpenExtensionOptions = { extId -> onExtensionOpenOptions?.invoke(extId) }
                ),
                ChromeExtensionEngine.JS_BRIDGE_NAME
            )
        }
        var lastTouchX = 0f
        var lastTouchY = 0f
        var downTouchX = 0f
        var downTouchY = 0f
        var lastLongPressHandledMs = 0L
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(12f)
        val fallbackLongPressDelayMs = ViewConfiguration.getLongPressTimeout().coerceIn(380, 520).toLong() + 45L
        val lpHandler = Handler(Looper.getMainLooper())
        var runLongPressProbeRef: ((fromFallbackTimer: Boolean) -> Unit)? = null
        val fallbackLongPressRunnable = Runnable {
            if (!isWebViewDead(wv) && wv.isAttachedToWindow) {
                val now = SystemClock.uptimeMillis()
                if (now - lastLongPressHandledMs >= 700L) {
                    runLongPressProbeRef?.invoke(true)
                }
            }
        }
        wv.isLongClickable = true
        wv.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downTouchX = event.x
                    downTouchY = event.y
                    lastTouchX = event.x
                    lastTouchY = event.y
                    lpHandler.removeCallbacks(fallbackLongPressRunnable)
                    lpHandler.postDelayed(fallbackLongPressRunnable, fallbackLongPressDelayMs)
                }
                MotionEvent.ACTION_MOVE -> {
                    lastTouchX = event.x
                    lastTouchY = event.y
                    if (hypot(event.x - downTouchX, event.y - downTouchY) > touchSlop) {
                        lpHandler.removeCallbacks(fallbackLongPressRunnable)
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    lpHandler.removeCallbacks(fallbackLongPressRunnable)
                }
            }
            false
        }
        wv.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) = Unit
            override fun onViewDetachedFromWindow(v: android.view.View) {
                lpHandler.removeCallbacks(fallbackLongPressRunnable)
            }
        })
        fun runLongPressProbe(fromFallbackTimer: Boolean) {
            if (isWebViewDead(wv)) return
            val hit = wv.hitTestResult
            val type = hit.type
            val extra = hit.extra.orEmpty()
            val scale = wv.scale.let { if (it > 0f) it else context.resources.displayMetrics.density.coerceAtLeast(1f) }
            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            val touchX = lastTouchX
            val touchY = lastTouchY
            val vwPx = wv.width.toFloat()
            val vhPx = wv.height.toFloat()
            val ratioX = if (vwPx > 1f) (touchX / vwPx).coerceIn(0f, 1f) else -1f
            val ratioY = if (vhPx > 1f) (touchY / vhPx).coerceIn(0f, 1f) else -1f
            val jsX1 = (touchX / scale).toInt()
            val jsY1 = (touchY / scale).toInt()
            val jsX2 = (touchX / density).toInt()
            val jsY2 = (touchY / density).toInt()

            val js = """
                (function() {
                    var ratioX = $ratioX;
                    var ratioY = $ratioY;
                    var pts = [];
                    function addPt(x, y) {
                        var rx = Math.round(x);
                        var ry = Math.round(y);
                        if (!isFinite(rx) || !isFinite(ry)) return;
                        for (var pi = 0; pi < pts.length; pi++) {
                            if (Math.abs(pts[pi][0] - rx) <= 4 && Math.abs(pts[pi][1] - ry) <= 4) return;
                        }
                        pts.push([rx, ry]);
                    }
                    var vv = window.visualViewport || null;
                    var vvw = (vv && vv.width) || window.innerWidth || document.documentElement.clientWidth || 0;
                    var vvh = (vv && vv.height) || window.innerHeight || document.documentElement.clientHeight || 0;
                    if (ratioX >= 0 && ratioY >= 0 && vvw > 0 && vvh > 0) {
                        addPt(ratioX * vvw, ratioY * vvh);
                    }
                    addPt($jsX1, $jsY1);
                    addPt($jsX2, $jsY2);
                    if (pts.length === 0) pts.push([0, 0]);
                    var pageUrl = String(location.href || '');
                    var pageHost = String(location.hostname || '').toLowerCase();
                    var pagePath = String(location.pathname || '').toLowerCase();
                    var isTgWeb = (pageHost === 'web.telegram.org' || pageHost.endsWith('.web.telegram.org') ||
                        ((pageHost === 'telegram.org' || pageHost.endsWith('.telegram.org')) &&
                         (pagePath.indexOf('/k') === 0 || pagePath.indexOf('/a') === 0 || pagePath.indexOf('/z') === 0)) ||
                        !!window.__kuroTgHooks);
                    var isTgPage = isTgWeb || pageHost === 't.me' || pageHost === 'telegram.me' || pageHost.endsWith('.t.me');
                    var tgClientKind = (pagePath.indexOf('/a') === 0 || pagePath.indexOf('/z') === 0) ? 'a' : (pagePath.indexOf('/k') === 0 ? 'k' : 'any');

                    function cleanText(t) {
                        return String(t || '').replace(/\s+/g, ' ').trim();
                    }
                    function absUrl(u, base) {
                        if (!u) return '';
                        u = String(u).trim();
                        if (!u || u.indexOf('javascript:') === 0 || u.indexOf('about:') === 0 || u.indexOf('data:') === 0) return '';
                        if (u.indexOf('blob:') === 0) return u;
                        try { return new URL(u, base || pageUrl).href; } catch (_) { return ''; }
                    }
                    function isBadMediaUrl(u) {
                        var low = String(u || '').toLowerCase();
                        if (!low) return true;
                        if (low.indexOf('doubleclick') !== -1 || low.indexOf('googlesyndication') !== -1 ||
                            low.indexOf('adsystem') !== -1 || low.indexOf('/ads/') !== -1 ||
                            low.indexOf('/adserver') !== -1 || low.indexOf('analytics') !== -1 ||
                            low.indexOf('/beacon') !== -1 || low.indexOf('pixel.') !== -1) return true;
                        if (/\.(png|jpe?g|webp|gif|svg|ico|css|woff2?|ttf|otf|vtt|srt|ass|mp3|ogg|oga|opus|wav|flac|m4a|pdf|zip|rar|7z|apk|txt|tgs|json)(\?|$|#)/.test(low)) return true;
                        if (/(\.ts|\.m4s)(\?|$|#)|\/init\.mp4|init_\d+\.mp4|segment[-_]?\d+\.(?:m4s|ts|mp4)|googlevideo\.com\/.*[?&]range=/.test(low)) return true;
                        return false;
                    }
                    function isDefiniteVideoExtUrl(u, mime) {
                        var s = absUrl(u);
                        if (!s || s.indexOf('http') !== 0) return false;
                        if (isBadMediaUrl(s)) return false;
                        var m = String(mime || '').toLowerCase();
                        if (m.indexOf('video/') === 0 || m.indexOf('mpegurl') !== -1 || m.indexOf('dash+xml') !== -1) return true;
                        var low = s.toLowerCase();
                        if (/\.(mp4|m4v|webm|mov|mkv|flv|3gp|m3u8|mpd)(\?|$|#|&)/.test(low)) return true;
                        if (/\/(videoplayback|get_file|get_video)(\?|$|#|\/|\.)/.test(low)) return true;
                        return false;
                    }
                    function isLikelyHtmlEmbedUrl(u) {
                        var low = String(u || '').toLowerCase();
                        if (!low) return true;
                        if (/\.(mp4|m4v|webm|mov|mkv|flv|3gp|m3u8|mpd)(\?|$|#|&)/.test(low)) return false;
                        return /\.(html?|php|aspx?|jsp)(\?|$|#)/.test(low) ||
                            /\/(embed|watch|player|reproductor|movie|pelicula|redirect|go|out|link|dl|download-page)\b/.test(low);
                    }
                    function looksHttpVideoUrl(u, mime) {
                        var s = absUrl(u);
                        if (!s || s.indexOf('http') !== 0) return false;
                        if (isBadMediaUrl(s)) return false;
                        var m = String(mime || '').toLowerCase();
                        if (m.indexOf('video/') === 0 || m.indexOf('mpegurl') !== -1 || m.indexOf('dash+xml') !== -1) return true;
                        var low = s.toLowerCase();
                        if (/\.(mp4|m4v|webm|mov|mkv|flv|3gp|m3u8|mpd)(\?|$|#|&)/.test(low)) return true;
                        if (/\/(hls|dash|videoplayback|get_file|get_video|play_video|manifest|playlist|master|stream|progressive)\b/.test(low)) return true;
                        return false;
                    }
                    function isHlsUrl(u, mime) {
                        var low = String(u || '').toLowerCase();
                        var m = String(mime || '').toLowerCase();
                        return low.indexOf('.m3u8') !== -1 || m.indexOf('mpegurl') !== -1;
                    }
                    function fmtDur(sec) {
                        if (!sec || !isFinite(sec) || sec <= 0) return '';
                        var s = Math.floor(sec);
                        var h = Math.floor(s / 3600);
                        var m = Math.floor((s % 3600) / 60);
                        var r = s % 60;
                        var mm = (m < 10 && h > 0 ? '0' : '') + m;
                        var rr = (r < 10 ? '0' : '') + r;
                        return h > 0 ? (h + ':' + mm + ':' + rr) : (mm + ':' + rr);
                    }
                    function parseSizeText(raw) {
                        var m = String(raw || '').match(/(\d+(?:[.,]\d+)?)\s*(GB|MB|KB|B)\b/i);
                        if (!m) return -1;
                        var n = parseFloat(m[1].replace(',', '.'));
                        if (!isFinite(n) || n <= 0) return -1;
                        var u = m[2].toUpperCase();
                        if (u === 'GB') return Math.round(n * 1024 * 1024 * 1024);
                        if (u === 'MB') return Math.round(n * 1024 * 1024);
                        if (u === 'KB') return Math.round(n * 1024);
                        return Math.round(n);
                    }
                    function getPeerScope() {
                        try {
                            if (window.__kuroTgHooks && typeof window.__kuroTgHooks.getPeerScope === 'function') {
                                return window.__kuroTgHooks.getPeerScope();
                            }
                        } catch (_) {}
                        try {
                            var h = String(location.hash || '').split('?')[0];
                            if (h && h.length > 1) return h.replace(/^#/, '');
                        } catch (_) {}
                        return pagePath || 'tg';
                    }
                    function findScrollInfo(el) {
                        var cur = el;
                        while (cur && cur !== document.body && cur !== document.documentElement) {
                            try {
                                var cs = window.getComputedStyle ? window.getComputedStyle(cur) : null;
                                var oy = (cs && cs.overflowY) || '';
                                if ((oy === 'auto' || oy === 'scroll' || oy === 'overlay') && cur.scrollHeight > cur.clientHeight + 40) {
                                    var st = Math.round(cur.scrollTop || 0);
                                    var db = Math.max(0, Math.round((cur.scrollHeight - cur.clientHeight) - st));
                                    var shared = !!(cur.closest && cur.closest('.search-super, .SharedMedia, .search-super-content-media, .shared-media-tab'));
                                    return { st: st, db: db, shared: shared ? 1 : 0 };
                                }
                            } catch (_) {}
                            cur = cur.parentElement;
                        }
                        return { st: -1, db: -1, shared: 0 };
                    }
                    function isTgIgnored(el) {
                        if (!el || !el.closest) return false;
                        return !!el.closest('.Avatar, .avatar-photo, .peer-avatar, .Sticker, .sticker, .sticker-container, .custom-emoji, .Emoji, .Reaction, .reaction, .media-audio, .audio-waveform, .Audio, .Voice, .media-sticker-wrapper, .animated-super-sticker');
                    }
                    function isNonVideoTgDocText(txt) {
                        var t = String(txt || '').toLowerCase();
                        return /\.(webp|tgs|png|jpe?g|gif|mp3|ogg|oga|opus|wav|flac|m4a|pdf|zip|rar|7z|apk|txt|doc|docx|xls|xlsx|ppt|pptx)\b/.test(t);
                    }
                    function extractTgMeta(el) {
                        var container = el && el.closest
                            ? el.closest('[data-mid], [data-message-id], .grid-item[data-mid], .Media[data-message-id], .bubble, .Message, .tgme_widget_message, .media-viewer-whole, #MediaViewer, .MediaViewer, article, figure')
                            : null;
                        var mid = '';
                        var peerId = getPeerScope();
                        var subIdx = 0;
                        var caption = '';
                        var fileName = '';
                        var durBadge = '';
                        var sizeBytes = -1;
                        var poster = '';
                        var scrollInfo = { st: -1, db: -1, shared: 0 };
                        if (container) {
                            mid = container.getAttribute('data-mid') || container.getAttribute('data-message-id') || '';
                            if (!mid && container.getAttribute && container.getAttribute('data-post')) {
                                mid = 'post:' + container.getAttribute('data-post');
                            }
                            if (!mid && container.id) {
                                var idMatch = container.id.match(/^(?:message|shared-media)-?(-?\d+)$/i);
                                if (idMatch && idMatch[1]) mid = idMatch[1];
                            }
                            var dp = container.getAttribute('data-peer-id') || (container.closest && container.closest('[data-peer-id]') ? container.closest('[data-peer-id]').getAttribute('data-peer-id') : '');
                            if (dp) peerId = dp;
                            var albumSlot = el && el.closest ? el.closest('.album-item, .grouped-item, .media-container, .Media, .grid-item') : null;
                            if (albumSlot && container !== albumSlot) {
                                var siblings = container.querySelectorAll('.album-item, .grouped-item');
                                for (var si = 0; si < siblings.length; si++) {
                                    if (siblings[si] === albumSlot) {
                                        subIdx = si;
                                        break;
                                    }
                                }
                            }
                            scrollInfo = findScrollInfo(container);
                            var capEl = container.querySelector('.translatable-message, .text-content, .tgme_widget_message_text, .media-viewer-caption, .caption, figcaption, h1, h2, h3');
                            if (capEl) caption = cleanText(capEl.innerText || capEl.textContent);
                            var fnEl = container.querySelector('.document-name, .file-title, .audio-title');
                            if (fnEl) fileName = cleanText(fnEl.innerText || fnEl.textContent);
                            var timeEl = container.querySelector('.video-time, .video-duration, .tgme_widget_message_video_duration, .message-media-duration, .duration');
                            if (timeEl) durBadge = cleanText(timeEl.innerText || timeEl.textContent);
                            var sizeEl = container.querySelector('.document-size, .file-subtitle, .video-size');
                            if (sizeEl) sizeBytes = parseSizeText(sizeEl.innerText || sizeEl.textContent);
                            if (sizeBytes <= 0 && durBadge) sizeBytes = parseSizeText(durBadge);
                            var imgEl = container.querySelector('img.media-photo, img.full-media, img.thumbnail');
                            if (imgEl && !isTgIgnored(imgEl)) {
                                var imgSrc = imgEl.currentSrc || imgEl.src || '';
                                if (imgSrc.indexOf('http') === 0 || imgSrc.indexOf('blob:') === 0) poster = imgSrc;
                            }
                        }
                        return {
                            mid: mid, peerId: peerId, subIdx: subIdx,
                            scrollTop: scrollInfo.st, distFromBottom: scrollInfo.db, shared: scrollInfo.shared,
                            caption: caption, fileName: fileName, durBadge: durBadge, sizeBytes: sizeBytes, poster: poster
                        };
                    }
                    function collectAllElements(doc, selector, out, depth) {
                        if (!doc || depth > 4 || out.length > 240) return;
                        try {
                            var found = doc.querySelectorAll(selector);
                            for (var i = 0; i < found.length && out.length <= 240; i++) {
                                out.push(found[i]);
                            }
                        } catch (_) {}
                        try {
                            // Always walk every same-origin iframe directly (no low node cap hiding movie embeds)
                            var iframes = doc.querySelectorAll('iframe');
                            for (var fi = 0; fi < iframes.length && out.length <= 240; fi++) {
                                try {
                                    if (iframes[fi].contentDocument) {
                                        collectAllElements(iframes[fi].contentDocument, selector, out, depth + 1);
                                    }
                                } catch (_) {}
                            }
                        } catch (_) {}
                        try {
                            var all = doc.querySelectorAll('*');
                            var limit = Math.min(all.length, 2500);
                            for (var j = 0; j < limit && out.length <= 240; j++) {
                                var node = all[j];
                                if (node && node.shadowRoot) {
                                    collectAllElements(node.shadowRoot, selector, out, depth + 1);
                                }
                            }
                        } catch (_) {}
                    }
                    function pointInRect(rect, x, y, pad) {
                        if (!rect || rect.width < 32 || rect.height < 24) return false;
                        return x >= rect.left - pad && x <= rect.right + pad && y >= rect.top - pad && y <= rect.bottom + pad;
                    }
                    function getRectInTopViewport(el) {
                        if (!el || !el.getBoundingClientRect) return null;
                        var r = el.getBoundingClientRect();
                        var left = r.left, top = r.top, right = r.right, bottom = r.bottom;
                        var curWin = el.ownerDocument ? el.ownerDocument.defaultView : null;
                        var guard = 0;
                        while (curWin && curWin !== window && guard < 4) {
                            guard++;
                            try {
                                var fe = curWin.frameElement;
                                if (!fe) break;
                                var fr = fe.getBoundingClientRect();
                                left += fr.left;
                                top += fr.top;
                                right += fr.left;
                                bottom += fr.top;
                                curWin = curWin.parent;
                            } catch (_) { break; }
                        }
                        return { left: left, top: top, right: right, bottom: bottom, width: r.width, height: r.height };
                    }
                    function getDirectVideoSrc(videoEl) {
                        if (!videoEl) return { httpUrl: '', blobUrl: '', mime: '' };
                        var httpUrl = '';
                        var blobUrl = '';
                        var mime = '';
                        var candidates = [];
                        try {
                            if (videoEl.currentSrc) candidates.push({ u: videoEl.currentSrc, m: '' });
                            if (videoEl.src) candidates.push({ u: videoEl.src, m: '' });
                            if (videoEl.getAttribute) {
                                var attrSrc = videoEl.getAttribute('src');
                                if (attrSrc) candidates.push({ u: attrSrc, m: '' });
                            }
                            var srcs = videoEl.querySelectorAll ? videoEl.querySelectorAll('source') : [];
                            for (var i = 0; i < srcs.length; i++) {
                                var su = srcs[i].src || (srcs[i].getAttribute ? (srcs[i].getAttribute('src') || srcs[i].getAttribute('data-src')) : '');
                                var sm = srcs[i].type || (srcs[i].getAttribute ? srcs[i].getAttribute('type') : '') || '';
                                if (su) candidates.push({ u: su, m: sm });
                            }
                        } catch (_) {}
                        for (var k = 0; k < candidates.length; k++) {
                            var raw = String(candidates[k].u || '').trim();
                            var cm = String(candidates[k].m || '').trim();
                            if (!raw) continue;
                            if (raw.indexOf('blob:') === 0) {
                                if (!blobUrl) blobUrl = raw;
                                continue;
                            }
                            var ab = absUrl(raw, videoEl.ownerDocument ? videoEl.ownerDocument.location.href : pageUrl);
                            if (ab && ab.indexOf('http') === 0 && !isBadMediaUrl(ab)) {
                                if (!httpUrl || (isHlsUrl(ab, cm) && !isHlsUrl(httpUrl, mime))) {
                                    httpUrl = ab;
                                    if (cm) mime = cm;
                                }
                            }
                        }
                        return { httpUrl: httpUrl, blobUrl: blobUrl, mime: mime };
                    }
                    function findAttrVideoUrl(startEl) {
                        var attrs = ['data-video', 'data-video-url', 'data-video-src', 'data-hls', 'data-hls-url', 'data-m3u8', 'data-mp4', 'data-mp4-url', 'data-stream', 'data-stream-url', 'data-file', 'data-media-url', 'data-src', 'data-download', 'data-download-url', 'data-url', 'data-href'];
                        var cur = startEl;
                        var hops = 0;
                        while (cur && hops < 7) {
                            hops++;
                            try {
                                if (cur.getAttribute) {
                                    for (var i = 0; i < attrs.length; i++) {
                                        var v = cur.getAttribute(attrs[i]);
                                        if (v && isDefiniteVideoExtUrl(v, '') && !isLikelyHtmlEmbedUrl(v)) {
                                            return absUrl(v);
                                        }
                                    }
                                    if (cur.tagName === 'A' && cur.href && isDefiniteVideoExtUrl(cur.href, '') && !isLikelyHtmlEmbedUrl(cur.href)) {
                                        return absUrl(cur.href);
                                    }
                                }
                            } catch (_) {}
                            cur = cur.parentElement || (cur.getRootNode && cur.getRootNode().host) || null;
                        }
                        return '';
                    }
                    function findPlayerOrHookStream() {
                        var best = '';
                        var bestMime = '';
                        var bestScore = -1;
                        function consider(raw, mime, bonus) {
                            if (!raw) return;
                            var u = absUrl(raw);
                            if (!u || u.indexOf('http') !== 0 || isBadMediaUrl(u)) return;
                            var low = u.toLowerCase();
                            var m = String(mime || '').toLowerCase();
                            var score = bonus || 0;
                            if (/(?:preview|trailer|teaser|thumb|hover|promo|sample|sprite)[._/-]/.test(low)) score -= 40;
                            if (m.indexOf('video/') === 0) score += 20;
                            if (isHlsUrl(u, m)) score += 35;
                            else if (/\.mp4(\?|$|#|&)/.test(low)) score += 30;
                            else if (/\.(webm|mov|mkv|m4v)(\?|$|#|&)/.test(low)) score += 24;
                            else if (/\.mpd(\?|$|#|&)/.test(low)) score += 10;
                            if (score >= bestScore) {
                                bestScore = score;
                                best = u;
                                bestMime = mime || (isHlsUrl(u, m) ? 'application/x-mpegURL' : 'video/mp4');
                            }
                        }
                        try {
                            if (typeof window.jwplayer === 'function') {
                                for (var jwIdx = -1; jwIdx < 4; jwIdx++) {
                                    try {
                                        var jp = (jwIdx < 0) ? window.jwplayer() : window.jwplayer(jwIdx);
                                        var item = jp && jp.getPlaylistItem ? jp.getPlaylistItem() : null;
                                        if (item) {
                                            if (item.file) consider(item.file, item.type, 50);
                                            if (item.sources && item.sources.length) {
                                                for (var ji = 0; ji < item.sources.length; ji++) {
                                                    consider(item.sources[ji].file, item.sources[ji].type, 55);
                                                }
                                            }
                                        }
                                    } catch (_) {}
                                }
                            }
                        } catch (_) {}
                        try {
                            if (window.videojs && typeof window.videojs.getPlayers === 'function') {
                                var vjsPlayers = window.videojs.getPlayers();
                                if (vjsPlayers) {
                                    var vjsKeys = Object.keys(vjsPlayers);
                                    for (var vk = 0; vk < vjsKeys.length; vk++) {
                                        var vp = vjsPlayers[vjsKeys[vk]];
                                        if (!vp) continue;
                                        if (typeof vp.currentSrc === 'function') consider(vp.currentSrc(), '', 52);
                                        if (typeof vp.currentSources === 'function') {
                                            var vsArr = vp.currentSources() || [];
                                            for (var vsi = 0; vsi < vsArr.length; vsi++) {
                                                consider(vsArr[vsi].src, vsArr[vsi].type, 54);
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (_) {}
                        try {
                            var hlsObj = window.hls || window.hlsPlayer || null;
                            if (hlsObj && hlsObj.url) consider(hlsObj.url, 'application/x-mpegURL', 56);
                        } catch (_) {}
                        try {
                            var gp = window.player || null;
                            if (gp && typeof gp === 'object') {
                                if (typeof gp.currentSrc === 'string') consider(gp.currentSrc, '', 46);
                                if (typeof gp.src === 'string') consider(gp.src, '', 46);
                                if (typeof gp.url === 'string') consider(gp.url, '', 46);
                                if (gp.source && typeof gp.source === 'string') consider(gp.source, '', 46);
                                if (gp.options && gp.options.video && gp.options.video.url) consider(gp.options.video.url, '', 48);
                                if (gp.options && typeof gp.options.source === 'string') consider(gp.options.source, '', 48);
                            }
                        } catch (_) {}
                        try {
                            if (window.html5player) {
                                consider(window.html5player.url_hls, 'application/x-mpegURL', 60);
                                consider(window.html5player.url_high, 'video/mp4', 58);
                                consider(window.html5player.url_low, 'video/mp4', 45);
                            }
                        } catch (_) {}
                        try {
                            var captured = window.__kuroCapturedStreams;
                            if (captured && captured.length) {
                                for (var ci = captured.length - 1; ci >= Math.max(0, captured.length - 24); ci--) {
                                    var rec = captured[ci];
                                    if (rec && rec.url && looksHttpVideoUrl(rec.url, rec.mime)) {
                                        consider(rec.url, rec.mime, 40 + (ci === captured.length - 1 ? 8 : 0));
                                    }
                                }
                            }
                        } catch (_) {}
                        try {
                            if (window.performance && performance.getEntriesByType) {
                                var perf = performance.getEntriesByType('resource');
                                for (var pi = perf.length - 1; pi >= Math.max(0, perf.length - 100); pi--) {
                                    var pname = perf[pi] && perf[pi].name ? perf[pi].name : '';
                                    if (pname && looksHttpVideoUrl(pname, '')) {
                                        consider(pname, '', 25);
                                    }
                                }
                            }
                        } catch (_) {}
                        return { url: best, mime: bestMime };
                    }
                    function isVideoEmbedIframe(frame) {
                        if (!frame || frame.tagName !== 'IFRAME') return false;
                        var r = getRectInTopViewport(frame);
                        if (!r || r.width < 120 || r.height < 80) return false;
                        var src = String(frame.getAttribute('src') || frame.getAttribute('data-src') || frame.getAttribute('data-lazy-src') || '').toLowerCase();
                        if (/(recaptcha|hcaptcha|turnstile|google\.com\/maps|accounts\.google|facebook\.com\/plugins|platform\.twitter|analytics|doubleclick|adserver|\/ads\/|banners?|popads|exoclick|juicyads|trafficjunky|syndication|disqus|cloudflare\.com\/cdn-cgi)/.test(src)) return false;
                        if (/(embed|player|video|watch|stream|play|\/e\/|\/v\/|\/emb\/|\/media\/|vimeo|dailymotion|youtube|ok\.ru|vk\.com|streamtape|dood|dsvplay|voe|mixdrop|filemoon|vidyard|wistia|bunny|cloudflarestream|vidsrc|vidplay|vidcloud|vidhide|filelions|streamwish|wishfast|swish|lulustream|uqload|vidoza|upstream|sbembed|streamsb|fembed|netu|waaw|hqq|sibnet|sendvid|megacloud|rabbitstream|mycloud|vizcloud|streamhub|supervideo|dropload|mp4upload|yourupload|streamlare|goodstream|fastream|embedsu|2embed|multiembed|autoembed|pelis|cine|cuevana)/.test(src)) return true;
                        var ratio = r.width / Math.max(1, r.height);
                        return r.width >= 180 && r.height >= 100 && ratio >= 0.4 && ratio <= 3.2;
                    }
                    function isReasonablePlayerBox(el) {
                        if (!el || !el.getBoundingClientRect) return false;
                        var tag = String(el.tagName || '').toUpperCase();
                        if (tag === 'BODY' || tag === 'HTML' || tag === 'MAIN') return false;
                        var r = getRectInTopViewport(el);
                        if (!r || r.width < 100 || r.height < 60) return false;
                        var vw = window.innerWidth || 1080;
                        if (r.height > Math.max(1100, vw * 2.2)) return false;
                        return true;
                    }
                    function stackAt(px, py) {
                        var list = [];
                        try {
                            if (document.elementsFromPoint) {
                                list = document.elementsFromPoint(px, py) || [];
                            } else if (document.elementFromPoint) {
                                var one = document.elementFromPoint(px, py);
                                if (one) list = [one];
                            }
                        } catch (_) {}
                        return list;
                    }
                    function findAnchorAndImg(stack) {
                        var primary = stack && stack.length ? stack[0] : null;
                        var anchor = null;
                        var img = null;
                        for (var i = 0; i < (stack ? stack.length : 0); i++) {
                            var el = stack[i];
                            if (!anchor && el && el.closest) {
                                var a = el.closest('a');
                                if (a) anchor = a;
                            }
                            if (!img && el && el.tagName === 'IMG') img = el;
                            if (anchor && img) break;
                        }
                        if (!img && anchor && anchor.querySelector) img = anchor.querySelector('img');
                        return {
                            linkUrl: anchor ? (anchor.href || '') : (primary && primary.tagName === 'A' ? (primary.href || '') : ''),
                            linkText: anchor ? (anchor.innerText || anchor.textContent || '') : (primary ? (primary.innerText || primary.textContent || '') : ''),
                            imgUrl: img ? (img.currentSrc || img.src || '') : ''
                        };
                    }
                    function isBadImageUrl(u) {
                        var low = String(u || '').toLowerCase().trim();
                        if (!low) return true;
                        if (low.indexOf('data:image/svg') === 0 || low.indexOf('data:image/gif;base64,r0lgodlh') === 0) return true;
                        if (/blank\.(gif|png)|spacer\.(gif|png)|pixel\.(gif|png)|1x1\.(gif|png)/.test(low)) return true;
                        return false;
                    }
                    function pickBestSrcset(srcset) {
                        if (!srcset) return '';
                        var bestUrl = '';
                        var bestW = -1;
                        var parts = String(srcset).split(',');
                        for (var i = 0; i < parts.length; i++) {
                            var seg = parts[i].trim();
                            if (!seg) continue;
                            var toks = seg.split(/\s+/);
                            var u = toks[0] || '';
                            if (!u || isBadImageUrl(u)) continue;
                            var w = 1;
                            if (toks[1]) {
                                var wm = toks[1].match(/^(\d+(?:\.\d+)?)(w|x)$/i);
                                if (wm) w = parseFloat(wm[1]) * (wm[2].toLowerCase() === 'x' ? 1000 : 1);
                            }
                            if (w >= bestW) {
                                bestW = w;
                                bestUrl = u;
                            }
                        }
                        return bestUrl ? absUrl(bestUrl) : '';
                    }
                    function extractBestImgUrl(img) {
                        if (!img) return '';
                        var attrs = ['data-original', 'data-full-src', 'data-full', 'data-zoom-image', 'data-large', 'data-highres', 'data-hd', 'data-src', 'data-lazy-src'];
                        for (var i = 0; i < attrs.length; i++) {
                            var av = img.getAttribute && img.getAttribute(attrs[i]);
                            if (av && !isBadImageUrl(av)) return absUrl(av);
                        }
                        var ss = pickBestSrcset(img.getAttribute && img.getAttribute('srcset'));
                        if (ss) return ss;
                        var cur = img.currentSrc || img.src || '';
                        if (cur && !isBadImageUrl(cur)) return absUrl(cur);
                        return '';
                    }
                    function resolveImageFromEl(imgEl, refEl) {
                        var el = imgEl || refEl;
                        if (!el) return null;
                        if (isTgPage && isTgIgnored(el)) return null;
                        var r = getRectInTopViewport(el);
                        var w = (imgEl && imgEl.naturalWidth) || Math.round((r && r.width) || 0);
                        var h = (imgEl && imgEl.naturalHeight) || Math.round((r && r.height) || 0);
                        if (r && (r.width < 60 || r.height < 60)) {
                            if (!isTgPage) return null;
                            if (r.width < 44 || r.height < 44) return null;
                        }
                        var url = '';
                        if (imgEl && imgEl.tagName === 'IMG') {
                            url = extractBestImgUrl(imgEl);
                        } else if (imgEl && imgEl.tagName === 'CANVAS') {
                            if (!isTgPage && ((imgEl.width || 0) < 180 || (imgEl.height || 0) < 180)) return null;
                            if (imgEl.closest && imgEl.closest('.video-player, .media-video, .jwplayer, .video-js, .plyr')) return null;
                            try { url = imgEl.toDataURL('image/png'); } catch (_) { url = ''; }
                        } else {
                            var bgRaw = el.getAttribute && (el.getAttribute('data-bg') || el.getAttribute('data-background-image') || el.getAttribute('data-background') || '');
                            if (bgRaw && !isBadImageUrl(bgRaw)) url = absUrl(bgRaw);
                            if (!url) {
                                try {
                                    var cs = window.getComputedStyle(el);
                                    if (cs && cs.backgroundImage && cs.backgroundImage !== 'none') {
                                        var bm = cs.backgroundImage.match(/url\(\s*["']?([^"')]+)["']?\s*\)/i);
                                        if (bm && bm[1] && !isBadImageUrl(bm[1])) url = absUrl(bm[1]);
                                    }
                                } catch (_) {}
                            }
                        }
                        var meta = isTgPage ? extractTgMeta(el) : null;
                        if (!url && !(isTgPage && meta && meta.mid)) return null;
                        var title = cleanText((imgEl && (imgEl.getAttribute('alt') || imgEl.getAttribute('title'))) || (meta && (meta.fileName || meta.caption)) || document.title || 'imagen_kuro');
                        if (title.length > 80) title = title.slice(0, 80);
                        var tgKey = (isTgPage && meta && meta.mid) ? ('tg:' + (meta.peerId || 'tg') + ':' + meta.mid + (meta.subIdx > 0 ? ('#' + meta.subIdx) : '')) : '';
                        return {
                            found: true,
                            url: url || '',
                            title: title || 'imagen_kuro',
                            width: w || 0,
                            height: h || 0,
                            mid: (meta && meta.mid) || '',
                            peerId: (meta && meta.peerId) || '',
                            subIdx: (meta && meta.subIdx) || 0,
                            scrollTop: (meta && typeof meta.scrollTop === 'number') ? meta.scrollTop : -1,
                            distFromBottom: (meta && typeof meta.distFromBottom === 'number') ? meta.distFromBottom : -1,
                            shared: (meta && meta.shared) ? 1 : 0,
                            key: tgKey,
                            isTelegram: !!(isTgPage && meta && meta.mid)
                        };
                    }
                    function detectImageAtPoint(stack, cx, cy) {
                        for (var i = 0; i < (stack ? stack.length : 0); i++) {
                            var el = stack[i];
                            if (!el) continue;
                            if (el.tagName === 'IMG') {
                                var ir = resolveImageFromEl(el, el);
                                if (ir) return ir;
                            }
                            if (el.tagName === 'PICTURE' && el.querySelector) {
                                var pimg = el.querySelector('img');
                                if (pimg) {
                                    var pr = resolveImageFromEl(pimg, el);
                                    if (pr) return pr;
                                }
                            }
                            if (el.tagName === 'IFRAME') {
                                try {
                                    var idoc = el.contentDocument;
                                    if (idoc && idoc.elementsFromPoint) {
                                        var ifr = el.getBoundingClientRect();
                                        var ist = idoc.elementsFromPoint(cx - ifr.left, cy - ifr.top);
                                        for (var ii = 0; ii < ist.length; ii++) {
                                            if (ist[ii] && ist[ii].tagName === 'IMG') {
                                                var iir = resolveImageFromEl(ist[ii], el);
                                                if (iir) return iir;
                                            }
                                        }
                                    }
                                } catch (_) {}
                            }
                            if (el.shadowRoot && el.shadowRoot.elementsFromPoint) {
                                try {
                                    var sst = el.shadowRoot.elementsFromPoint(cx, cy);
                                    for (var si = 0; si < sst.length; si++) {
                                        if (sst[si] && sst[si].tagName === 'IMG') {
                                            var sir = resolveImageFromEl(sst[si], el);
                                            if (sir) return sir;
                                        }
                                    }
                                } catch (_) {}
                            }
                            if (el.tagName === 'CANVAS') {
                                var cr = resolveImageFromEl(el, el);
                                if (cr) return cr;
                            }
                        }
                        // Geometry hit-test over all <img> (bypasses overlays & pointer-events: none)
                        var bestImg = null;
                        var bestArea = 1e15;
                        function scanImgRoot(root, depth) {
                            if (!root || depth > 3) return;
                            var imgs = [];
                            try { imgs = root.querySelectorAll('img'); } catch (_) {}
                            for (var j = 0; j < imgs.length; j++) {
                                var im = imgs[j];
                                if (isTgPage && isTgIgnored(im)) continue;
                                var rc = getRectInTopViewport(im);
                                if (!rc || rc.width < 60 || rc.height < 60) continue;
                                if (!pointInRect(rc, cx, cy, 4)) continue;
                                var area = rc.width * rc.height;
                                if (area < bestArea) {
                                    var cand = resolveImageFromEl(im, im);
                                    if (cand) {
                                        bestArea = area;
                                        bestImg = cand;
                                    }
                                }
                            }
                            try {
                                var all = root.querySelectorAll('iframe, *');
                                var lim = Math.min(all.length, 1600);
                                for (var k = 0; k < lim; k++) {
                                    var n = all[k];
                                    if (n.shadowRoot) scanImgRoot(n.shadowRoot, depth + 1);
                                    if (n.tagName === 'IFRAME') {
                                        try { if (n.contentDocument) scanImgRoot(n.contentDocument, depth + 1); } catch (_) {}
                                    }
                                }
                            } catch (_) {}
                        }
                        scanImgRoot(document, 0);
                        if (bestImg) return bestImg;
                        // Background-image fallback for tiles/lightbox wrappers
                        for (var b = 0; b < (stack ? stack.length : 0); b++) {
                            var bel = stack[b];
                            if (!bel || bel.tagName === 'VIDEO' || bel.tagName === 'BODY' || bel.tagName === 'HTML') continue;
                            var br = resolveImageFromEl(null, bel);
                            if (br) return br;
                        }
                        return null;
                    }
                    function resolveVideoFromElement(videoEl, wrapperEl) {
                        var title = cleanText((document.querySelector('meta[property="og:title"]') || {}).content || document.title || '');
                        var refEl = videoEl || wrapperEl;
                        var width = videoEl ? (videoEl.videoWidth || Math.round((videoEl.getBoundingClientRect ? videoEl.getBoundingClientRect().width : 0) || 0)) : 0;
                        var height = videoEl ? (videoEl.videoHeight || Math.round((videoEl.getBoundingClientRect ? videoEl.getBoundingClientRect().height : 0) || 0)) : 0;
                        var duration = videoEl ? fmtDur(videoEl.duration) : '';
                        var poster = (videoEl && videoEl.poster) ? absUrl(videoEl.poster) : '';

                        if (isTgPage) {
                            if (isTgIgnored(refEl)) return null;
                            var meta = extractTgMeta(refEl);
                            if (meta.fileName && isNonVideoTgDocText(meta.fileName) && !videoEl) return null;
                            if (!duration && meta.durBadge) duration = meta.durBadge;
                            if (!poster && meta.poster) poster = meta.poster;
                            var tgTitle = cleanText(meta.fileName || meta.caption || title || 'Vídeo de Telegram');
                            if (tgTitle.length > 90) tgTitle = tgTitle.slice(0, 90);
                            var tgSrc = getDirectVideoSrc(videoEl);
                            var hooks = window.__kuroTgHooks || null;
                            var directRaw = tgSrc.httpUrl || tgSrc.blobUrl || '';
                            if (directRaw && (directRaw.indexOf('/stream/') !== -1 || directRaw.indexOf('/progressive/') !== -1)) {
                                if (hooks && hooks.isStreamUrlVideo && !hooks.isStreamUrlVideo(directRaw)) return null;
                                return {
                                    found: true, kind: 'stream', url: directRaw, rawBlobUrl: tgSrc.blobUrl,
                                    title: tgTitle, mimeType: tgSrc.mime || 'video/mp4', ext: 'mp4', isHls: false,
                                    sizeBytes: meta.sizeBytes, width: width, height: height, duration: duration, poster: poster,
                                    mid: meta.mid, peerId: meta.peerId, subIdx: meta.subIdx,
                                    scrollTop: meta.scrollTop, distFromBottom: meta.distFromBottom, shared: meta.shared,
                                    clientKind: tgClientKind, isTelegram: true
                                };
                            }
                            if (tgSrc.blobUrl) {
                                var isMse = !!(hooks && hooks.msByUrl && hooks.msByUrl[tgSrc.blobUrl]);
                                return {
                                    found: true, kind: isMse ? 'mse' : 'blob', url: tgSrc.blobUrl, rawBlobUrl: tgSrc.blobUrl,
                                    title: tgTitle, mimeType: tgSrc.mime || 'video/mp4', ext: 'mp4', isHls: false,
                                    sizeBytes: meta.sizeBytes, width: width, height: height, duration: duration, poster: poster,
                                    mid: meta.mid, peerId: meta.peerId, subIdx: meta.subIdx,
                                    scrollTop: meta.scrollTop, distFromBottom: meta.distFromBottom, shared: meta.shared,
                                    clientKind: tgClientKind, isTelegram: true
                                };
                            }
                            if (tgSrc.httpUrl) {
                                return {
                                    found: true, kind: isHlsUrl(tgSrc.httpUrl, tgSrc.mime) ? 'hls' : 'http',
                                    url: tgSrc.httpUrl, rawBlobUrl: '',
                                    title: tgTitle, mimeType: tgSrc.mime || (isHlsUrl(tgSrc.httpUrl, tgSrc.mime) ? 'application/x-mpegURL' : 'video/mp4'),
                                    ext: 'mp4', isHls: isHlsUrl(tgSrc.httpUrl, tgSrc.mime),
                                    sizeBytes: meta.sizeBytes, width: width, height: height, duration: duration, poster: poster,
                                    mid: meta.mid, peerId: meta.peerId, subIdx: meta.subIdx,
                                    scrollTop: meta.scrollTop, distFromBottom: meta.distFromBottom, shared: meta.shared,
                                    clientKind: tgClientKind, isTelegram: true
                                };
                            }
                            if (isTgWeb && (meta.mid || (wrapperEl && wrapperEl.closest && wrapperEl.closest('.media-video, .video-player, .media-round, .Media, .grid-item')))) {
                                return {
                                    found: true, kind: 'activate', url: '', rawBlobUrl: '',
                                    title: tgTitle, mimeType: 'video/mp4', ext: 'mp4', isHls: false,
                                    sizeBytes: meta.sizeBytes, width: width, height: height, duration: duration, poster: poster,
                                    mid: meta.mid, peerId: meta.peerId, subIdx: meta.subIdx,
                                    scrollTop: meta.scrollTop, distFromBottom: meta.distFromBottom, shared: meta.shared,
                                    clientKind: tgClientKind, isTelegram: true
                                };
                            }
                            if (meta.mid && meta.poster && pageHost.indexOf('t.me') !== -1) {
                                return {
                                    found: true, kind: 'page_blob_or_player', url: '', rawBlobUrl: '',
                                    title: tgTitle, mimeType: 'video/mp4', ext: 'mp4', isHls: false,
                                    sizeBytes: meta.sizeBytes, width: width, height: height, duration: duration, poster: poster,
                                    mid: meta.mid, peerId: meta.peerId, subIdx: meta.subIdx,
                                    scrollTop: meta.scrollTop, distFromBottom: meta.distFromBottom, shared: meta.shared,
                                    clientKind: tgClientKind, isTelegram: false
                                };
                            }
                            return null;
                        }

                        var vs = getDirectVideoSrc(videoEl);
                        var attrUrl = findAttrVideoUrl(refEl);
                        var finalUrl = vs.httpUrl || attrUrl || '';
                        var finalMime = vs.mime || (isHlsUrl(finalUrl, vs.mime) ? 'application/x-mpegURL' : 'video/mp4');
                        if (!finalUrl && (vs.blobUrl || videoEl || wrapperEl)) {
                            var hookHit = findPlayerOrHookStream();
                            if (hookHit.url) {
                                finalUrl = hookHit.url;
                                finalMime = hookHit.mime || finalMime;
                            }
                        }
                        if (title.length > 90) title = title.slice(0, 90);
                        if (finalUrl && isDefiniteVideoExtUrl(finalUrl, finalMime) && !isLikelyHtmlEmbedUrl(finalUrl)) {
                            var hls = isHlsUrl(finalUrl, finalMime);
                            return {
                                found: true, kind: hls ? 'hls' : 'http', url: finalUrl, rawBlobUrl: vs.blobUrl,
                                title: title || 'Vídeo Web', mimeType: finalMime, ext: 'mp4', isHls: hls,
                                sizeBytes: -1, width: width, height: height, duration: duration, poster: poster,
                                mid: '', peerId: '', subIdx: 0, scrollTop: -1, distFromBottom: -1, shared: 0,
                                clientKind: 'any', isTelegram: false
                            };
                        }
                        return {
                            found: true, kind: 'page_blob_or_player', url: '', rawBlobUrl: vs.blobUrl,
                            title: title || 'Vídeo Web', mimeType: finalMime, ext: 'mp4', isHls: false,
                            sizeBytes: -1, width: width, height: height, duration: duration, poster: poster,
                            mid: '', peerId: '', subIdx: 0, scrollTop: -1, distFromBottom: -1, shared: 0,
                            clientKind: 'any', isTelegram: false
                        };
                    }

                    function probePoint(px, py) {
                        var vv = window.visualViewport || null;
                        var vw = (vv && vv.width) || window.innerWidth || document.documentElement.clientWidth || 1080;
                        var vh = (vv && vv.height) || window.innerHeight || document.documentElement.clientHeight || 1920;
                        var cx = Math.max(0, Math.min(vw - 1, px));
                        var cy = Math.max(0, Math.min(vh - 1, py));
                        var stack = stackAt(cx, cy);
                        var linkInfo = findAnchorAndImg(stack);
                        var videoResult = null;
                        var overPlayerArea = false;

                        // Pass 1: walk elementsFromPoint stack (sees beneath transparent z-index overlays)
                        for (var i = 0; i < stack.length && !videoResult; i++) {
                            var el = stack[i];
                            if (!el) continue;
                            if (el.tagName === 'VIDEO') {
                                overPlayerArea = true;
                                videoResult = resolveVideoFromElement(el, el);
                                break;
                            }
                            if (el.tagName === 'IFRAME') {
                                try {
                                    var idoc = el.contentDocument;
                                    if (idoc) {
                                        var ir = el.getBoundingClientRect();
                                        var istack = idoc.elementsFromPoint ? idoc.elementsFromPoint(cx - ir.left, cy - ir.top) : [];
                                        for (var ii = 0; ii < istack.length; ii++) {
                                            var iel = istack[ii];
                                            if (iel && iel.tagName === 'VIDEO') {
                                                overPlayerArea = true;
                                                videoResult = resolveVideoFromElement(iel, el);
                                                break;
                                            }
                                            if (iel && iel.querySelector) {
                                                var iv = iel.querySelector('video');
                                                if (iv && pointInRect(getRectInTopViewport(iv), cx, cy, 14)) {
                                                    overPlayerArea = true;
                                                    videoResult = resolveVideoFromElement(iv, el);
                                                    break;
                                                }
                                            }
                                        }
                                    }
                                } catch (_) {
                                    if (isVideoEmbedIframe(el)) {
                                        overPlayerArea = true;
                                        videoResult = resolveVideoFromElement(null, el);
                                    }
                                }
                                if (videoResult) break;
                            }
                            if (el.shadowRoot) {
                                try {
                                    var sstack = el.shadowRoot.elementsFromPoint ? el.shadowRoot.elementsFromPoint(cx, cy) : [];
                                    for (var si = 0; si < sstack.length; si++) {
                                        if (sstack[si] && sstack[si].tagName === 'VIDEO') {
                                            overPlayerArea = true;
                                            videoResult = resolveVideoFromElement(sstack[si], el);
                                            break;
                                        }
                                    }
                                    if (!videoResult) {
                                        var sv = el.shadowRoot.querySelector('video');
                                        if (sv && pointInRect(getRectInTopViewport(sv), cx, cy, 14)) {
                                            overPlayerArea = true;
                                            videoResult = resolveVideoFromElement(sv, el);
                                        }
                                    }
                                } catch (_) {}
                                if (videoResult) break;
                            }
                            if (isTgPage && !isTgIgnored(el) && el.closest) {
                                var tgBox = el.closest('.media-video, .video-player, .media-round, .tgme_widget_message_video_player, .search-super-item, .grid-item, .Media');
                                if (tgBox && !isTgIgnored(tgBox)) {
                                    var tv = tgBox.querySelector ? tgBox.querySelector('video') : null;
                                    var hasVidMarker = !!tv ||
                                        tgBox.classList.contains('media-video') ||
                                        tgBox.classList.contains('video-player') ||
                                        tgBox.classList.contains('media-round') ||
                                        tgBox.classList.contains('tgme_widget_message_video_player') ||
                                        !!(tgBox.querySelector && tgBox.querySelector('.video-time, .video-duration, .video-play, .media-play, .tgme_widget_message_video_duration, .icon-play, [class*="video-time"], [class*="play-icon"]'));
                                    if (hasVidMarker) {
                                        overPlayerArea = true;
                                        videoResult = resolveVideoFromElement(tv, tgBox);
                                        if (videoResult) break;
                                    }
                                }
                            }
                            if (el.closest) {
                                var pWrap = el.closest('.video-js, .vjs-tech, .jwplayer, .jw-wrapper, .jw-media, .plyr, .dplayer, .artplayer, .fp-player, .flowplayer, .clappr-player, .fluid_video_wrapper, .html5-video-player, .video-player, .video-container, .video-wrapper, .player-container, .player-wrapper, .embed-responsive, .embed-container, .movie-player, .reproductor, #player, #video-player, #iframe-player, [data-testid="videoPlayer"], [data-testid="videoComponent"], shreddit-player, [data-video], [data-video-url], [data-hls], [data-mp4], [data-embed], [data-iframe]');
                                if (pWrap && isReasonablePlayerBox(pWrap)) {
                                    overPlayerArea = true;
                                    var pv = pWrap.querySelector ? pWrap.querySelector('video') : null;
                                    if (!pv && pWrap.shadowRoot) pv = pWrap.shadowRoot.querySelector('video');
                                    var piFrame = (!pv && pWrap.querySelector) ? pWrap.querySelector('iframe') : null;
                                    if (pv || (piFrame && isVideoEmbedIframe(piFrame)) || findAttrVideoUrl(pWrap)) {
                                        videoResult = resolveVideoFromElement(pv, pWrap);
                                        if (videoResult) break;
                                    }
                                }
                            }
                        }

                        // Pass 2: Geometry hit-test over ALL <video> elements (bypasses `pointer-events: none` & fake overlays!)
                        if (!videoResult) {
                            var allVideos = [];
                            collectAllElements(document, 'video', allVideos, 0);
                            var bestArea = Infinity;
                            var hitVideo = null;
                            for (var vi = 0; vi < allVideos.length; vi++) {
                                var v = allVideos[vi];
                                var vr = getRectInTopViewport(v);
                                if (pointInRect(vr, cx, cy, 20)) {
                                    var area = vr.width * vr.height;
                                    if (area < bestArea) {
                                        bestArea = area;
                                        hitVideo = v;
                                    }
                                }
                            }
                            if (hitVideo) {
                                overPlayerArea = true;
                                videoResult = resolveVideoFromElement(hitVideo, hitVideo);
                            }
                        }

                        // Pass 3: Geometry hit-test over ALL <iframe> video embeds (bypasses `pointer-events: none` & ad shield divs!)
                        if (!videoResult) {
                            var allIframes = [];
                            collectAllElements(document, 'iframe', allIframes, 0);
                            var bestFrameArea = Infinity;
                            var hitFrame = null;
                            for (var fi = 0; fi < allIframes.length; fi++) {
                                var frEl = allIframes[fi];
                                if (!isVideoEmbedIframe(frEl)) continue;
                                var frRect = getRectInTopViewport(frEl);
                                if (pointInRect(frRect, cx, cy, 22)) {
                                    var fArea = frRect.width * frRect.height;
                                    if (fArea < bestFrameArea) {
                                        bestFrameArea = fArea;
                                        hitFrame = frEl;
                                    }
                                }
                            }
                            if (hitFrame) {
                                overPlayerArea = true;
                                videoResult = resolveVideoFromElement(null, hitFrame);
                            }
                        }

                        // Pass 4: Fuzzy movie player container check (covers custom players / canvases / pre-play posters under overlays)
                        if (!videoResult && !isTgPage) {
                            var pBoxes = [];
                            try {
                                pBoxes = document.querySelectorAll('[id*="player" i], [class*="player" i], [class*="video-box" i], [class*="video-wrap" i], [class*="embed-wrap" i], [class*="jw-" i], [class*="vjs-" i], [class*="reproductor" i], [data-embed], [data-iframe], canvas');
                            } catch (_) {}
                            for (var bi = 0; bi < pBoxes.length && bi < 120; bi++) {
                                var pb = pBoxes[bi];
                                if (!isReasonablePlayerBox(pb)) continue;
                                var pbr = getRectInTopViewport(pb);
                                if (!pointInRect(pbr, cx, cy, 10)) continue;
                                var pbAttr = findAttrVideoUrl(pb);
                                var pbVid = pb.querySelector ? pb.querySelector('video') : null;
                                var pbRatio = pbr.width / Math.max(1, pbr.height);
                                if (pb.tagName === 'CANVAS' && (pbr.width < 180 || pbr.height < 110 || pbRatio < 0.4 || pbRatio > 3.2)) continue;
                                overPlayerArea = true;
                                if (pbVid || pbAttr || findPlayerOrHookStream().url) {
                                    videoResult = resolveVideoFromElement(pbVid, pb);
                                    if (videoResult) break;
                                }
                            }
                        }

                        // Pass 5: Direct movie download link (<a href="...mp4/.mkv/.m3u8"> or button data-url)
                        if (!videoResult && !isTgPage) {
                            var linkCandidate = linkInfo.linkUrl && isDefiniteVideoExtUrl(linkInfo.linkUrl, '') && !isLikelyHtmlEmbedUrl(linkInfo.linkUrl) ? absUrl(linkInfo.linkUrl) : '';
                            if (!linkCandidate && stack.length > 0) {
                                linkCandidate = findAttrVideoUrl(stack[0]);
                            }
                            if (linkCandidate) {
                                var lcHls = isHlsUrl(linkCandidate, '');
                                var lcTitle = cleanText(linkInfo.linkText || (document.querySelector('meta[property="og:title"]') || {}).content || document.title || 'Vídeo Web');
                                if (lcTitle.length > 90) lcTitle = lcTitle.slice(0, 90);
                                videoResult = {
                                    found: true, kind: lcHls ? 'hls' : 'http', url: linkCandidate, rawBlobUrl: '',
                                    title: lcTitle || 'Vídeo Web', mimeType: lcHls ? 'application/x-mpegURL' : 'video/mp4',
                                    ext: lcHls ? 'mp4' : ((linkCandidate.match(/\.(mp4|mkv|webm|mov|m4v|avi|3gp|flv)(\?|$|#)/i) || [])[1] || 'mp4').toLowerCase(),
                                    isHls: lcHls, sizeBytes: -1, width: 0, height: 0, duration: '', poster: linkInfo.imgUrl || '',
                                    mid: '', peerId: '', subIdx: 0, scrollTop: -1, distFromBottom: -1, shared: 0,
                                    clientKind: 'any', isTelegram: false
                                };
                            }
                        }

                        // Pass 6: Telegram Web tile geometry fallback
                        if (!videoResult && isTgWeb) {
                            var tgTiles = document.querySelectorAll('.media-video, .video-player, .media-round, .search-super-item, .grid-item, .Media');
                            for (var ti = 0; ti < tgTiles.length; ti++) {
                                var tile = tgTiles[ti];
                                if (isTgIgnored(tile)) continue;
                                var tr = getRectInTopViewport(tile);
                                if (!pointInRect(tr, cx, cy, 8)) continue;
                                var tileVid = tile.querySelector ? tile.querySelector('video') : null;
                                var tileIsVid = !!tileVid ||
                                    tile.classList.contains('media-video') ||
                                    tile.classList.contains('video-player') ||
                                    tile.classList.contains('media-round') ||
                                    !!(tile.querySelector && tile.querySelector('.video-time, .video-duration, .video-play, .media-play, .icon-play'));
                                if (tileIsVid) {
                                    overPlayerArea = true;
                                    videoResult = resolveVideoFromElement(tileVid, tile);
                                    if (videoResult) break;
                                }
                            }
                        }

                        var imageResult = !videoResult ? detectImageAtPoint(stack, cx, cy) : null;
                        return { linkInfo: linkInfo, video: videoResult, image: imageResult, overPlayerArea: overPlayerArea, pageTitle: cleanText(document.title || '') };
                    }

                    var out = probePoint(pts[0][0], pts[0][1]);
                    for (var pk = 1; pk < pts.length && !out.video; pk++) {
                        var outNext = probePoint(pts[pk][0], pts[pk][1]);
                        if (outNext.video) out.video = outNext.video;
                        if (!out.image && outNext.image) out.image = outNext.image;
                        if (outNext.overPlayerArea) out.overPlayerArea = true;
                        if (!out.linkInfo.linkUrl && outNext.linkInfo.linkUrl) out.linkInfo = outNext.linkInfo;
                    }
                    return JSON.stringify({
                        linkUrl: out.linkInfo.linkUrl || '',
                        linkText: out.linkInfo.linkText || '',
                        imgUrl: out.linkInfo.imgUrl || (out.image ? out.image.url : '') || '',
                        overPlayerArea: !!out.overPlayerArea,
                        pageTitle: out.pageTitle || '',
                        video: out.video || null,
                        image: out.image || null
                    });
                })();
            """.trimIndent()

            wv.evaluateJavascript(js) { res ->
                var resolvedUrl = extra
                var resolvedText = ""
                var resolvedImg = ""
                var overPlayerArea = false
                var pageTitleJs = ""
                var resolvedVideo: LongPressVideoCandidate? = null
                var resolvedImage: LongPressImageCandidate? = null
                runCatching {
                    val decoded = if (res.isNullOrBlank() || res == "null") {
                        "{}"
                    } else {
                        val trimmed = res.trim()
                        if (trimmed.startsWith("\"")) {
                            (JSONTokener(trimmed).nextValue() as? String) ?: "{}"
                        } else {
                            trimmed
                        }
                    }
                    val obj = JSONObject(decoded)
                    val u = obj.optString("linkUrl", "").trim()
                    val t = obj.optString("linkText", "").trim()
                    val im = obj.optString("imgUrl", "").trim()
                    overPlayerArea = obj.optBoolean("overPlayerArea", false)
                    pageTitleJs = obj.optString("pageTitle", "").trim()
                    if (u.isNotBlank()) resolvedUrl = u
                    if (t.isNotBlank()) resolvedText = t
                    if (im.isNotBlank()) resolvedImg = im
                    resolvedVideo = parseLongPressVideoCandidate(obj.optJSONObject("video"))
                    resolvedImage = parseLongPressImageCandidate(obj.optJSONObject("image"))
                }
                wv.post {
                    if (isWebViewDead(wv)) return@post
                    // Fallback 1: direct video URL from WebView HitTestResult or resolved anchor
                    if (resolvedVideo == null && resolvedUrl.startsWith("http", ignoreCase = true) &&
                        !TelegramWebVideoEngine.isTelegramPageUrl(wv.url)
                    ) {
                        val lowUrl = resolvedUrl.lowercase(Locale.ROOT)
                        val isDirectVideo = Regex("""\.(mp4|m4v|mkv|webm|mov|avi|3gp|flv|m3u8|mpd)(\?|$|#|&)""").containsMatchIn(lowUrl)
                        if (isDirectVideo) {
                            val isHls = lowUrl.contains(".m3u8")
                            val ext = if (isHls) "mp4" else WebPageVideoScanner.inferExtAndMime(resolvedUrl, "").first
                            resolvedVideo = LongPressVideoCandidate(
                                kind = if (isHls) "hls" else "http",
                                url = resolvedUrl,
                                title = resolvedText.ifBlank { pageTitleJs.ifBlank { "Vídeo Web" } }.take(90),
                                mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                                ext = ext,
                                isHls = isHls,
                                sizeBytes = -1L,
                                width = 0,
                                height = 0,
                                durationText = "",
                                posterUrl = resolvedImg,
                                mid = "",
                                peerId = "",
                                subIdx = 0,
                                scrollTop = -1,
                                distFromBottom = -1,
                                shared = 0,
                                clientKind = "any",
                                isTelegram = false
                            )
                        }
                    }
                    // Fallback 2: user long-pressed a player/iframe/overlay area while WebView already sniffed an active stream
                    if (resolvedVideo == null && overPlayerArea && !TelegramWebVideoEngine.isTelegramPageUrl(wv.url)) {
                        val latestSniffed = getSniffedVideos(ioActiveTabId).asReversed().firstOrNull { st ->
                            st.url.startsWith("http", ignoreCase = true)
                        }
                        if (latestSniffed != null) {
                            val isHls = latestSniffed.url.contains(".m3u8", ignoreCase = true) ||
                                latestSniffed.mimeHint.contains("mpegurl", ignoreCase = true)
                            val ext = if (isHls) "mp4" else WebPageVideoScanner.inferExtAndMime(latestSniffed.url, latestSniffed.mimeHint).first
                            val mime = latestSniffed.mimeHint.ifBlank { if (isHls) "application/x-mpegURL" else "video/mp4" }
                            resolvedVideo = LongPressVideoCandidate(
                                kind = if (isHls) "hls" else "http",
                                url = latestSniffed.url,
                                title = pageTitleJs.ifBlank { wv.title.orEmpty().ifBlank { "Vídeo Web" } }.take(90),
                                mimeType = mime,
                                ext = ext,
                                isHls = isHls,
                                sizeBytes = -1L,
                                width = 0,
                                height = 0,
                                durationText = "",
                                posterUrl = resolvedImg,
                                mid = "",
                                peerId = "",
                                subIdx = 0,
                                scrollTop = -1,
                                distFromBottom = -1,
                                shared = 0,
                                clientKind = "any",
                                isTelegram = false
                            )
                        }
                    }

                    // Fallback 1 for images: WebView HitTestResult reported an image
                    if (resolvedVideo == null && resolvedImage == null &&
                        (type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
                    ) {
                        val hitImgUrl = resolvedImg.ifBlank {
                            if (extra.startsWith("http", ignoreCase = true) || extra.startsWith("data:image", ignoreCase = true)) extra else ""
                        }
                        if (hitImgUrl.isNotBlank()) {
                            resolvedImage = LongPressImageCandidate(
                                url = hitImgUrl,
                                title = resolvedText.ifBlank { pageTitleJs.ifBlank { "imagen_kuro" } }.take(80),
                                width = 0,
                                height = 0,
                                isTelegram = TelegramWebVideoEngine.isTelegramPageUrl(wv.url)
                            )
                        }
                    }

                    val hasVideo = resolvedVideo != null
                    val hasImage = resolvedImage != null
                    val hasAny = hasVideo || hasImage ||
                        resolvedUrl.isNotBlank() ||
                        resolvedText.isNotBlank() ||
                        resolvedImg.isNotBlank() ||
                        type != WebView.HitTestResult.UNKNOWN_TYPE

                    if (fromFallbackTimer) {
                        // Only interrupt when we actually detected a video or genuine image (keeps normal text selection untouched)
                        if (!hasVideo && !hasImage) return@post
                        val now = SystemClock.uptimeMillis()
                        if (now - lastLongPressHandledMs < 700L) return@post
                        lastLongPressHandledMs = now
                        runCatching {
                            val cancelEv = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, touchX, touchY, 0)
                            wv.dispatchTouchEvent(cancelEv)
                            cancelEv.recycle()
                        }
                        runCatching { wv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
                    } else {
                        lastLongPressHandledMs = SystemClock.uptimeMillis()
                    }

                    if (hasAny) {
                        val iHandler = onLongPressImageDetails
                        val vHandler = onLongPressVideoDetails
                        if (iHandler != null) {
                            iHandler.invoke(resolvedImage, resolvedVideo, resolvedUrl, resolvedText, resolvedImg, type)
                        } else if (vHandler != null) {
                            vHandler.invoke(resolvedVideo, resolvedUrl, resolvedText, resolvedImg, type)
                        } else {
                            onLongPressLinkDetails?.invoke(resolvedUrl, resolvedText, resolvedImg, type)
                            onLongPressLink?.invoke(resolvedUrl.ifBlank { extra }, type)
                        }
                    } else if (extra.isNotBlank() && !fromFallbackTimer) {
                        val iHandler = onLongPressImageDetails
                        val vHandler = onLongPressVideoDetails
                        if (iHandler != null) {
                            iHandler.invoke(null, null, extra, "", "", type)
                        } else if (vHandler != null) {
                            vHandler.invoke(null, extra, "", "", type)
                        } else {
                            onLongPressLinkDetails?.invoke(extra, "", "", type)
                            onLongPressLink?.invoke(extra, type)
                        }
                    }
                }
            }
        }
        runLongPressProbeRef = { fromFallback -> runLongPressProbe(fromFallback) }
        wv.setOnLongClickListener {
            lpHandler.removeCallbacks(fallbackLongPressRunnable)
            val now = SystemClock.uptimeMillis()
            if (now - lastLongPressHandledMs < 700L) {
                return@setOnLongClickListener true
            }
            lastLongPressHandledMs = now
            runLongPressProbe(false)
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
        onItemCompleted: (itemId: String, success: Boolean, errorMsg: String?) -> Unit,
        onFinished: (savedCount: Int, errorMsg: String?) -> Unit
    ) -> Unit = { _, _, _, _, cb -> cb(0, null) },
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

    val webViewOrNull = remember(webHolder, activeWebTabId, webViewGeneration) {
        webHolder.getOrCreateWebViewForTabOrNull(activeWebTabId)
    }
    if (webViewOrNull == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
                .padding(24.dp)
        ) {
            Surface(
                color = kuro.bgSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.danger.copy(alpha = 0.14f))
                            .border(0.75.dp, kuro.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = kuro.danger,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = s.t("Navegador no disponible", "Browser unavailable"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = s.t(
                            "Android WebView no pudo iniciarse en este dispositivo. Puedes reintentar o volver al inicio.",
                            "Android WebView could not start on this device. You can retry or return home."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    val errDetail = webHolder.lastWebViewError
                    if (!errDetail.isNullOrBlank()) {
                        Text(
                            text = errDetail,
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onOpenUrl(null) },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(s.t("Inicio", "Home"))
                        }
                        Button(
                            onClick = { webViewGeneration++ },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.t("Reintentar", "Retry"))
                        }
                    }
                }
            }
        }
        return
    }
    val webView = webViewOrNull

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
            if (currentUrl != null) runCatching { webView.url }.getOrNull() ?: currentUrl else ""
        )
    }
    var isOmniboxFocused by remember { mutableStateOf(false) }
    var pageTitle by remember(activeWebTabId) { mutableStateOf(runCatching { webView.title.orEmpty() }.getOrDefault("")) }
    var activeLoadedUrl by remember(activeWebTabId, currentUrl) {
        mutableStateOf(if (currentUrl != null) runCatching { webView.url }.getOrNull() ?: currentUrl else "")
    }
    var loadProgress by remember(activeWebTabId) {
        mutableIntStateOf(runCatching { webView.progress }.getOrDefault(0).let { if (it in 1..99) it else 0 })
    }
    var isPageLoading by remember(activeWebTabId) {
        mutableStateOf(runCatching { webView.progress in 1..99 }.getOrDefault(false))
    }
    var canGoBack by remember(activeWebTabId) { mutableStateOf(runCatching { webView.canGoBack() }.getOrDefault(false)) }
    var canGoForward by remember(activeWebTabId) { mutableStateOf(runCatching { webView.canGoForward() }.getOrDefault(false)) }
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
    var showExtensionsManagerSheet by remember { mutableStateOf(false) }
    var activeExtensionModal by remember { mutableStateOf<Pair<InstalledChromeExtension, Boolean>?>(null) }
    var isInstallingStoreExt by remember { mutableStateOf(false) }
    val installedExtensions by ChromeExtensionEngine.extensionsFlow.collectAsState()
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
    var pendingAutoImgLaunch by remember { mutableStateOf<PendingAutoImgLaunch?>(null) }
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
    var pendingLongPressVideo by remember { mutableStateOf<LongPressVideoCandidate?>(null) }
    var pendingLongPressImage by remember { mutableStateOf<LongPressImageCandidate?>(null) }

    LaunchedEffect(webHolder) {
        webHolder.onLongPressImageDetails = { image, video, url, text, img, type ->
            pendingLongPressImage = image
            pendingLongPressVideo = video
            pendingLinkUrl = url
            pendingLinkText = text
            pendingLinkImgUrl = img
            pendingLinkType = type
            if (image != null || video != null || url.isNotBlank() || text.isNotBlank() || img.isNotBlank()) {
                showLinkContextModal = true
            }
        }
        webHolder.onLongPressVideoDetails = { video, url, text, img, type ->
            pendingLongPressImage = null
            pendingLongPressVideo = video
            pendingLinkUrl = url
            pendingLinkText = text
            pendingLinkImgUrl = img
            pendingLinkType = type
            if (video != null || url.isNotBlank() || text.isNotBlank() || img.isNotBlank()) {
                showLinkContextModal = true
            }
        }
        webHolder.onLongPressLinkDetails = { url, text, img, type ->
            pendingLongPressImage = null
            pendingLongPressVideo = null
            pendingLinkUrl = url
            pendingLinkText = text
            pendingLinkImgUrl = img
            pendingLinkType = type
            if (url.isNotBlank() || text.isNotBlank() || img.isNotBlank()) {
                showLinkContextModal = true
            }
        }
        webHolder.onLongPressLink = { url, type ->
            if (url.isNotBlank() && pendingLinkUrl.isBlank() && pendingLongPressVideo == null && pendingLongPressImage == null) {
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

    LaunchedEffect(context) {
        withContext(Dispatchers.IO) {
            runCatching { BraveShieldsEngine.ensureInitializedFromDisk(context) }
            runCatching { ChromeExtensionEngine.ensureInitialized(context) }
        }
    }

    SideEffect {
        runCatching { ChromeExtensionEngine.registerActiveTabWebView(webView) }
        webHolder.ioActiveLoadedUrl = activeLoadedUrl
        webHolder.ioAdGuardEnabled = settings.adGuardDnsEnabled
        webHolder.ioBraveShieldsEnabled = settings.braveShieldsEnabled
        webHolder.ioBraveShieldsAggressive = settings.braveShieldsAggressive
        webHolder.ioBlockPopups = settings.adGuardBlockPopups
        webHolder.ioAllowOnceHost = allowOnceHost
        webHolder.ioActiveTabId = activeWebTabId
        webHolder.onExtensionOpenTab = { targetUrl -> onNewTab(targetUrl) }
        webHolder.onExtensionNavigateActiveTab = { targetUrl ->
            onOpenUrl(targetUrl)
            runCatching { webView.loadUrl(targetUrl) }
        }
        webHolder.onExtensionReloadActiveTab = { runCatching { webView.reload() } }
        webHolder.onExtensionOpenOptions = { extId ->
            runCatching { ChromeExtensionEngine.listExtensions(context) }
                .getOrDefault(emptyList())
                .firstOrNull { it.id == extId }?.let { ext ->
                    activeExtensionModal = ext to true
                }
        }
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

    fun triggerDirectLongPressVideoDownload(candidate: LongPressVideoCandidate) {
        val currentPageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrlState
        val currentPageTitle = webView.title?.takeIf { it.isNotBlank() } ?: pageTitle
        val ua = webView.settings.userAgentString.orEmpty()
        val dest = ExternalDownloadDestination.APP_ONLY

        fun mergedCookies(targetUrl: String): String = runCatching {
            listOfNotNull(
                targetUrl.takeIf { it.startsWith("http", ignoreCase = true) }?.let { CookieManager.getInstance().getCookie(it) },
                currentPageUrl.takeIf { it.isNotBlank() }?.let { CookieManager.getInstance().getCookie(it) }
            ).filter { it.isNotBlank() }.distinct().joinToString("; ")
        }.getOrDefault("")

        fun fallbackBlobOrFail(msgOverride: String? = null) {
            if (candidate.rawBlobUrl.startsWith("blob:", ignoreCase = true)) {
                val safeName = (candidate.title.ifBlank { "video_kuro" } + ".${candidate.ext}")
                webView.post {
                    val js = """
                        (function(){
                          if (window.__kuroSendBlobToBridge) {
                            window.__kuroSendBlobToBridge(${JSONObject.quote(candidate.rawBlobUrl)}, ${JSONObject.quote(safeName)}, ${JSONObject.quote(candidate.mimeType)});
                          } else if (window.__kuroBrowserDl && window.__kuroBrowserDl.onDownloadError) {
                            window.__kuroBrowserDl.onDownloadError(${JSONObject.quote(s.t("No se pudo descargar este vídeo.", "Could not download this video."))});
                          }
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(js, null)
                }
            } else {
                showMessageState(
                    msgOverride ?: s.t(
                        "No se pudo obtener el enlace real de vídeo de esta página.",
                        "Could not get the real video stream from this page."
                    )
                )
            }
        }

        lateinit var startDirectItem: (DetectedWebVideoItem, Boolean) -> Unit

        fun resolveViaPageEngine(failedUrl: String? = null, allowDirectFallbackUrl: String? = null) {
            val sniffedSnapshot = webHolder.getSniffedVideos(activeWebTabId)
            val pageCookies = mergedCookies(currentPageUrl)
            val failedNorm = failedUrl?.trim()?.lowercase(Locale.ROOT).orEmpty()

            runCatching { webView.evaluateJavascript(UniversalPageVideoEngine.NETWORK_HOOK_JS, null) }
            webView.evaluateJavascript(UniversalPageVideoEngine.DEEP_SCAN_JS) { raw ->
                ioScope.launch {
                    val resolved = runCatching {
                        UniversalPageVideoEngine.scanAndResolve(
                            context = context,
                            rawEvalResult = raw,
                            pageUrl = currentPageUrl,
                            pageTitle = candidate.title.ifBlank { currentPageTitle },
                            sniffedStreams = sniffedSnapshot,
                            cookies = pageCookies,
                            userAgent = ua
                        )
                    }.getOrDefault(emptyList())

                    val eligibleOpts = resolved.flatMap { item ->
                        item.options
                            .filter { opt ->
                                opt.downloadUrl.isNotBlank() &&
                                    opt.downloadUrl.trim().lowercase(Locale.ROOT) != failedNorm
                            }
                            .map { opt -> item to opt }
                    }
                    val bestPair = eligibleOpts.firstOrNull { (_, opt) ->
                        isDefiniteHttpVideoUrl(opt.downloadUrl, opt.mimeType) || opt.isHls
                    } ?: eligibleOpts.firstOrNull()

                    if (bestPair != null) {
                        val (bestResolved, bestOpt) = bestPair
                        val singleItem = bestResolved.copy(
                            title = candidate.title.ifBlank { bestResolved.title.ifBlank { currentPageTitle.ifBlank { "Vídeo Web" } } },
                            thumbnailUrl = candidate.posterUrl.ifBlank { bestResolved.thumbnailUrl },
                            durationText = candidate.durationText.ifBlank { bestResolved.durationText },
                            options = listOf(bestOpt)
                        )
                        withContext(Dispatchers.Main) {
                            startDirectItem(singleItem, failedUrl != null)
                        }
                        return@launch
                    }

                    // Fallback to most recent sniffed network stream on this tab (preferring definite media URLs)
                    val sniffedCandidates = sniffedSnapshot.asReversed().filter { st ->
                        st.url.startsWith("http", ignoreCase = true) &&
                            st.url.trim().lowercase(Locale.ROOT) != failedNorm
                    }
                    val bestSniffed = sniffedCandidates.firstOrNull { st ->
                        isDefiniteHttpVideoUrl(st.url, st.mimeHint)
                    } ?: sniffedCandidates.firstOrNull()

                    if (bestSniffed != null) {
                        val isHls = bestSniffed.url.contains(".m3u8", ignoreCase = true) ||
                            bestSniffed.mimeHint.contains("mpegurl", ignoreCase = true)
                        val ext = if (isHls) "mp4" else WebPageVideoScanner.inferExtAndMime(bestSniffed.url, bestSniffed.mimeHint).first
                        val mime = bestSniffed.mimeHint.ifBlank { if (isHls) "application/x-mpegURL" else "video/mp4" }
                        val item = DetectedWebVideoItem(
                            id = "lp_sniff_${System.currentTimeMillis()}",
                            title = candidate.title.ifBlank { currentPageTitle.ifBlank { "Vídeo Web" } },
                            sourcePageUrl = currentPageUrl,
                            thumbnailUrl = candidate.posterUrl,
                            durationText = candidate.durationText,
                            options = listOf(
                                VideoQualityOption(
                                    id = "lp_sniff_opt",
                                    label = (if (isHls) "HLS" else "Original") + " · ${ext.uppercase(Locale.ROOT)}",
                                    qualityLabel = if (isHls) "HLS" else "Original",
                                    ext = ext,
                                    mimeType = mime,
                                    downloadUrl = bestSniffed.url,
                                    referer = bestSniffed.referer.ifBlank { currentPageUrl },
                                    userAgent = bestSniffed.userAgent.ifBlank { ua },
                                    cookies = mergedCookies(bestSniffed.url),
                                    isHls = isHls
                                )
                            )
                        )
                        withContext(Dispatchers.Main) {
                            startDirectItem(item, failedUrl != null)
                        }
                        return@launch
                    }

                    if (!allowDirectFallbackUrl.isNullOrBlank()) {
                        val isHls = candidate.isHls ||
                            allowDirectFallbackUrl.contains(".m3u8", ignoreCase = true) ||
                            candidate.mimeType.contains("mpegurl", ignoreCase = true)
                        val ext = if (isHls) "mp4" else candidate.ext
                        val item = DetectedWebVideoItem(
                            id = "lp_fb_${System.currentTimeMillis()}",
                            title = candidate.title.ifBlank { currentPageTitle.ifBlank { "Vídeo Web" } },
                            sourcePageUrl = currentPageUrl,
                            thumbnailUrl = candidate.posterUrl,
                            durationText = candidate.durationText,
                            options = listOf(
                                VideoQualityOption(
                                    id = "lp_fb_opt",
                                    label = (if (isHls) "HLS" else "Original") + " · ${ext.uppercase(Locale.ROOT)}",
                                    qualityLabel = if (isHls) "HLS" else "Original",
                                    ext = ext,
                                    mimeType = candidate.mimeType,
                                    downloadUrl = allowDirectFallbackUrl,
                                    referer = currentPageUrl,
                                    userAgent = ua,
                                    cookies = mergedCookies(allowDirectFallbackUrl),
                                    fileSizeBytes = candidate.sizeBytes,
                                    isHls = isHls
                                )
                            )
                        )
                        withContext(Dispatchers.Main) {
                            startDirectItem(item, true)
                        }
                        return@launch
                    }

                    withContext(Dispatchers.Main) {
                        fallbackBlobOrFail(
                            if (failedUrl != null) {
                                s.t(
                                    "Esta página protegió el enlace o devolvió HTML; reproduce el vídeo unos segundos e inténtalo de nuevo.",
                                    "This page returned HTML or protected the link; play the video for a few seconds and try again."
                                )
                            } else null
                        )
                    }
                }
            }
        }

        startDirectItem = { item, retriedViaEngine ->
            if (item.options.any { TelegramWebVideoEngine.isTelegramSchemeUrl(it.downloadUrl) }) {
                TelegramWebVideoEngine.registerWebView(activeWebTabId, webView)
            }
            val attemptedUrl = item.options.firstOrNull()?.downloadUrl
            showMessageState(
                if (retriedViaEngine) {
                    s.t("Reintentando con el stream real del reproductor…", "Retrying with the real player stream…")
                } else {
                    s.t("Descargando vídeo directamente…", "Downloading video directly…")
                }
            )
            onDownloadSelectedWebVideos(
                listOf(item),
                dest,
                { _, _, _, _, _, _, _ -> },
                { _, _, _ -> },
                { savedCount, errorMsg ->
                    if (savedCount == 0 && !errorMsg.isNullOrBlank()) {
                        val isNonTgHttp = !candidate.isTelegram &&
                            !attemptedUrl.isNullOrBlank() &&
                            attemptedUrl.startsWith("http", ignoreCase = true)
                        if (!retriedViaEngine && isNonTgHttp && isLikelyHtmlVideoPageError(errorMsg)) {
                            showMessageState(
                                s.t(
                                    "El enlace devolvió HTML; buscando el stream real de vídeo…",
                                    "Link returned HTML; searching for the real video stream…"
                                )
                            )
                            webView.post { resolveViaPageEngine(failedUrl = attemptedUrl) }
                        } else {
                            showMessageState(errorMsg)
                        }
                    }
                }
            )
        }

        // 1. Telegram Web K/A live authenticated streams (stream, blob, mse, unplayed activate)
        if (candidate.isTelegram && candidate.kind in setOf("stream", "blob", "mse", "activate")) {
            val kuroTgUri = when (candidate.kind) {
                "stream" -> TelegramWebVideoEngine.buildKuroTgUri(
                    hostMode = "stream",
                    params = mapOf(
                        "src" to candidate.url,
                        "mid" to candidate.mid,
                        "sub" to candidate.subIdx.toString(),
                        "peer" to candidate.peerId,
                        "st" to candidate.scrollTop.toString(),
                        "db" to candidate.distFromBottom.toString(),
                        "sh" to candidate.shared.toString(),
                        "size" to candidate.sizeBytes.toString(),
                        "mime" to candidate.mimeType,
                        "tab" to activeWebTabId
                    )
                )
                "blob" -> TelegramWebVideoEngine.buildKuroTgUri(
                    hostMode = "blob",
                    params = mapOf(
                        "blobUrl" to candidate.url,
                        "mid" to candidate.mid,
                        "sub" to candidate.subIdx.toString(),
                        "peer" to candidate.peerId,
                        "st" to candidate.scrollTop.toString(),
                        "db" to candidate.distFromBottom.toString(),
                        "sh" to candidate.shared.toString(),
                        "size" to candidate.sizeBytes.toString(),
                        "mime" to candidate.mimeType,
                        "tab" to activeWebTabId
                    )
                )
                "mse" -> TelegramWebVideoEngine.buildKuroTgUri(
                    hostMode = "mse",
                    params = mapOf(
                        "blobUrl" to candidate.url,
                        "mid" to candidate.mid,
                        "sub" to candidate.subIdx.toString(),
                        "peer" to candidate.peerId,
                        "st" to candidate.scrollTop.toString(),
                        "db" to candidate.distFromBottom.toString(),
                        "sh" to candidate.shared.toString(),
                        "size" to candidate.sizeBytes.toString(),
                        "mime" to candidate.mimeType,
                        "tab" to activeWebTabId
                    )
                )
                else -> TelegramWebVideoEngine.buildKuroTgUri(
                    hostMode = "activate",
                    params = mapOf(
                        "mid" to candidate.mid,
                        "kind" to candidate.clientKind,
                        "sub" to candidate.subIdx.toString(),
                        "peer" to candidate.peerId,
                        "st" to candidate.scrollTop.toString(),
                        "db" to candidate.distFromBottom.toString(),
                        "sh" to candidate.shared.toString(),
                        "size" to candidate.sizeBytes.toString(),
                        "mime" to candidate.mimeType,
                        "tab" to activeWebTabId
                    )
                )
            }
            val qLabel = if (candidate.height > 0) "${candidate.height}p" else "Telegram"
            val item = DetectedWebVideoItem(
                id = "lp_tg_${System.currentTimeMillis()}",
                title = candidate.title.ifBlank { currentPageTitle.ifBlank { "Vídeo de Telegram" } },
                sourcePageUrl = currentPageUrl,
                thumbnailUrl = candidate.posterUrl,
                durationText = candidate.durationText,
                options = listOf(
                    VideoQualityOption(
                        id = "lp_tg_opt",
                        label = "$qLabel · ${candidate.ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = if (candidate.width > 0 && candidate.height > 0) "${candidate.width}x${candidate.height}" else "",
                        ext = candidate.ext,
                        mimeType = candidate.mimeType,
                        downloadUrl = kuroTgUri,
                        referer = currentPageUrl,
                        userAgent = ua,
                        cookies = mergedCookies(currentPageUrl),
                        fileSizeBytes = candidate.sizeBytes,
                        isHls = false
                    )
                )
            )
            startDirectItem(item, false)
            return
        }

        // 2. Direct HTTP(S) or HLS URL already identified on the long-pressed video
        if (candidate.url.startsWith("http://", ignoreCase = true) || candidate.url.startsWith("https://", ignoreCase = true)) {
            if (!isDefiniteHttpVideoUrl(candidate.url, candidate.mimeType)) {
                showMessageState(
                    s.t("Resolviendo vídeo para descarga directa…", "Resolving video for direct download…")
                )
                resolveViaPageEngine(failedUrl = null, allowDirectFallbackUrl = candidate.url)
                return
            }
            val isHls = candidate.isHls ||
                candidate.url.contains(".m3u8", ignoreCase = true) ||
                candidate.mimeType.contains("mpegurl", ignoreCase = true)
            val ext = if (isHls) "mp4" else candidate.ext
            val qLabel = when {
                candidate.height > 0 -> "${candidate.height}p"
                isHls -> "HLS"
                else -> "Original"
            }
            val item = DetectedWebVideoItem(
                id = "lp_${System.currentTimeMillis()}",
                title = candidate.title.ifBlank { currentPageTitle.ifBlank { "Vídeo Web" } },
                sourcePageUrl = currentPageUrl,
                thumbnailUrl = candidate.posterUrl,
                durationText = candidate.durationText,
                options = listOf(
                    VideoQualityOption(
                        id = "lp_opt",
                        label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = if (candidate.width > 0 && candidate.height > 0) "${candidate.width}x${candidate.height}" else "",
                        ext = ext,
                        mimeType = candidate.mimeType,
                        downloadUrl = candidate.url,
                        referer = currentPageUrl,
                        userAgent = ua,
                        cookies = mergedCookies(candidate.url),
                        fileSizeBytes = candidate.sizeBytes,
                        isHls = isHls
                    )
                )
            )
            startDirectItem(item, false)
            return
        }

        // 3. Blob / MSE / custom overlay / cross-origin iframe: resolve silently in the background (never opens the scanner modal)
        showMessageState(
            s.t("Resolviendo vídeo para descarga directa…", "Resolving video for direct download…")
        )
        resolveViaPageEngine(failedUrl = null, allowDirectFallbackUrl = null)
    }

    fun triggerDirectLongPressImageDownload(candidate: LongPressImageCandidate) {
        val currentPageUrl = webView.url?.takeIf { it.isNotBlank() } ?: activeLoadedUrlState
        val ua = webView.settings.userAgentString.orEmpty()
        val safeBaseName = DeviceDownloadExporter.sanitizeFilename(
            candidate.title.ifBlank { "imagen_kuro" },
            fallback = "imagen_kuro"
        )

        fun saveDirectHttpOrData(rawUrl: String, folderName: String) {
            ioScope.launch(Dispatchers.IO) {
                var tmpFile: File? = null
                try {
                    val dir = File(context.cacheDir, "kuro_web_chunks").apply { mkdirs() }
                    val destTmp = File(dir, "lp_img_${System.currentTimeMillis()}.tmp")
                    tmpFile = destTmp
                    var detectedMime: String? = null

                    if (rawUrl.startsWith("data:", ignoreCase = true)) {
                        val comma = rawUrl.indexOf(',')
                        require(comma > 5) { s.t("Imagen data: inválida.", "Invalid data: image.") }
                        val meta = rawUrl.substring(5, comma)
                        val payload = rawUrl.substring(comma + 1)
                        detectedMime = meta.substringBefore(';').ifBlank { "image/png" }
                        val bytes = if (meta.contains(";base64", ignoreCase = true)) {
                            Base64.decode(payload, Base64.DEFAULT)
                        } else {
                            Uri.decode(payload).toByteArray(Charsets.UTF_8)
                        }
                        FileOutputStream(destTmp).use { it.write(bytes) }
                    } else if (rawUrl.startsWith("http://", ignoreCase = true) || rawUrl.startsWith("https://", ignoreCase = true)) {
                        var activeUrl = rawUrl
                        var hops = 0
                        while (hops < 6) {
                            hops++
                            val c = (URL(activeUrl).openConnection() as HttpURLConnection).apply {
                                instanceFollowRedirects = true
                                connectTimeout = 20_000
                                readTimeout = 30_000
                                requestMethod = "GET"
                                setRequestProperty("User-Agent", ua.ifBlank { "Mozilla/5.0" })
                                if (currentPageUrl.isNotBlank()) setRequestProperty("Referer", currentPageUrl)
                                val cookieStr = runCatching {
                                    listOfNotNull(
                                        CookieManager.getInstance().getCookie(activeUrl),
                                        currentPageUrl.takeIf { it.isNotBlank() }?.let { CookieManager.getInstance().getCookie(it) }
                                    ).filter { it.isNotBlank() }.distinct().joinToString("; ")
                                }.getOrDefault("")
                                if (cookieStr.isNotBlank()) setRequestProperty("Cookie", cookieStr)
                                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                            }
                            val code = c.responseCode
                            if (code in 300..399) {
                                val loc = c.getHeaderField("Location")?.trim().orEmpty()
                                c.disconnect()
                                if (loc.isBlank()) throw IOException("Redirección vacía al descargar la imagen.")
                                activeUrl = URL(URL(activeUrl), loc).toString()
                                continue
                            }
                            if (code !in 200..299) {
                                c.disconnect()
                                throw IOException("Error HTTP $code al descargar la imagen.")
                            }
                            detectedMime = c.contentType?.substringBefore(';')?.trim()
                            c.inputStream.use { inp ->
                                FileOutputStream(destTmp).use { out -> inp.copyTo(out) }
                            }
                            c.disconnect()
                            break
                        }
                        if (detectedMime?.contains("text/html", ignoreCase = true) == true) {
                            throw IOException(
                                s.t(
                                    "La URL devolvió una página HTML en lugar de una imagen.",
                                    "The URL returned an HTML page instead of an image."
                                )
                            )
                        }
                    } else {
                        throw IOException(s.t("Formato de enlace de imagen no compatible.", "Unsupported image URL format."))
                    }

                    if (!destTmp.exists() || destTmp.length() <= 0L) {
                        throw IOException(s.t("La imagen descargada está vacía.", "The downloaded image is empty."))
                    }
                    val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(
                        rawName = safeBaseName,
                        mimeType = detectedMime ?: "image/jpeg",
                        downloadedFile = destTmp
                    )
                    val saved = DeviceDownloadExporter.saveImageToDevicePictures(
                        context = context,
                        sourceFile = destTmp,
                        folderName = folderName,
                        desiredFilename = finalName,
                        mimeType = detectedMime
                    )
                    withContext(Dispatchers.Main) {
                        showMessageState(
                            s.t("Imagen guardada: ${saved.finalFilename}", "Image saved: ${saved.finalFilename}")
                        )
                    }
                } catch (err: Exception) {
                    withContext(Dispatchers.Main) {
                        showMessageState(
                            err.message ?: s.t("No se pudo descargar la imagen.", "Could not download the image.")
                        )
                    }
                } finally {
                    runCatching { tmpFile?.delete() }
                }
            }
        }

        showMessageState(
            s.t("Descargando imagen…", "Downloading image…")
        )

        // 1. Telegram Web full-res photo via TelegramWebPhotoEngine
        if (candidate.isTelegram && candidate.mid.isNotBlank()) {
            ioScope.launch {
                val target = TelegramWebPhotoEngine.PhotoTarget(
                    key = candidate.key.ifBlank { "tg:${candidate.peerId}:${candidate.mid}${if (candidate.subIdx > 0) "#${candidate.subIdx}" else ""}" },
                    url = candidate.url,
                    mid = candidate.mid,
                    subIdx = candidate.subIdx,
                    scrollTop = candidate.scrollTop,
                    distFromBottom = candidate.distFromBottom,
                    shared = candidate.shared
                )
                val resolvedMap = runCatching {
                    TelegramWebPhotoEngine.resolveSelectedPhotosToLocalFiles(
                        context = context,
                        webView = webView,
                        targets = listOf(target),
                        onProgress = { _, _ -> }
                    )
                }.getOrDefault(emptyMap())
                val resolved = resolvedMap[target.key] ?: resolvedMap.values.firstOrNull()
                if (resolved != null) {
                    val file = runCatching {
                        val u = Uri.parse(resolved.fileUri)
                        if (u.scheme == "file") File(u.path.orEmpty()) else File(resolved.fileUri)
                    }.getOrNull()
                    if (file != null && file.exists() && file.length() > 0L) {
                        val saved = runCatching {
                            val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(
                                rawName = safeBaseName,
                                mimeType = null,
                                downloadedFile = file
                            )
                            DeviceDownloadExporter.saveImageToDevicePictures(
                                context = context,
                                sourceFile = file,
                                folderName = "Telegram_Kuro",
                                desiredFilename = finalName,
                                mimeType = null
                            )
                        }.getOrNull()
                        if (saved != null) {
                            withContext(Dispatchers.Main) {
                                showMessageState(
                                    s.t("Imagen guardada: ${saved.finalFilename}", "Image saved: ${saved.finalFilename}")
                                )
                            }
                            return@launch
                        }
                    }
                }
                // Fallback if Telegram viewer didn't return a local file
                if (candidate.url.startsWith("http", ignoreCase = true) || candidate.url.startsWith("data:image", ignoreCase = true)) {
                    saveDirectHttpOrData(candidate.url, "Telegram_Kuro")
                } else if (candidate.url.startsWith("blob:", ignoreCase = true)) {
                    withContext(Dispatchers.Main) {
                        webView.post {
                            val js = """
                                (function(){
                                  if (window.__kuroSendBlobToBridge) {
                                    window.__kuroSendBlobToBridge(${JSONObject.quote(candidate.url)}, ${JSONObject.quote("$safeBaseName.jpg")}, 'image/jpeg');
                                  }
                                })();
                            """.trimIndent()
                            webView.evaluateJavascript(js, null)
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        showMessageState(
                            s.t("No se pudo descargar la imagen de Telegram.", "Could not download the Telegram image.")
                        )
                    }
                }
            }
            return
        }

        // 2. blob: image URL via JS bridge
        if (candidate.url.startsWith("blob:", ignoreCase = true)) {
            webView.post {
                val js = """
                    (function(){
                      if (window.__kuroSendBlobToBridge) {
                        window.__kuroSendBlobToBridge(${JSONObject.quote(candidate.url)}, ${JSONObject.quote("$safeBaseName.jpg")}, 'image/jpeg');
                      } else if (window.__kuroBrowserDl && window.__kuroBrowserDl.onDownloadError) {
                        window.__kuroBrowserDl.onDownloadError(${JSONObject.quote(s.t("No se pudo descargar esta imagen.", "Could not download this image."))});
                      }
                    })();
                """.trimIndent()
                webView.evaluateJavascript(js, null)
            }
            return
        }

        // 3. Direct http(s) or data:image URL
        saveDirectHttpOrData(candidate.url, "Imagenes_Kuro")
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
        val dest = session.destination
        val saveSeparate = session.saveSeparate
        val needsCbzInKuro = dest != ExternalDownloadDestination.DEVICE_ONLY
        val needsCbzOnDevice = !saveSeparate && dest != ExternalDownloadDestination.APP_ONLY
        val needsSeparateOnDevice = saveSeparate && dest != ExternalDownloadDestination.APP_ONLY
        val folderTitle = session.title.ifBlank {
            session.cbzName.removeSuffix(".cbz").removeSuffix(".zip").ifBlank { "Imagenes_Kuro" }
        }
        autoWebImgPilotJob?.cancel()
        autoWebImgPilotState = autoWebImgPilotState.copy(
            isActive = true,
            isRunning = true,
            phaseText = if (needsSeparateOnDevice) {
                s.t("Guardando imágenes (${session.savedCount})…", "Saving images (${session.savedCount})…")
            } else {
                s.t("Creando CBZ (${session.savedCount})…", "Building CBZ (${session.savedCount})…")
            },
            errorMessage = null
        )
        autoWebImgPilotJob = ioScope.launch {
            val dlDir = File(context.cacheDir, "kuro_web_downloads").apply { mkdirs() }
            val outZip = File(dlDir, "auto1_${System.currentTimeMillis()}.cbz")
            try {
                var exportedSeparateCount = 0
                var exportedSeparateLoc = ""
                if (needsSeparateOnDevice) {
                    val savedPairs = withContext(Dispatchers.IO) {
                        com.example.data.web.AutoWebPageCbzPilot.listSavedSessionFiles(context, session)
                    }
                    if (savedPairs.isEmpty()) {
                        autoWebImgPilotState = autoWebImgPilotState.copy(
                            isRunning = false,
                            errorMessage = s.t("No se pudieron leer las imágenes guardadas.", "Could not read saved images.")
                        )
                        return@launch
                    }
                    for ((pos, pair) in savedPairs.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        val (item, file) = pair
                        val cleanExt = item.ext.lowercase(Locale.ROOT)
                            .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp") }
                            ?.let { if (it == "jpeg") "jpg" else it }
                            ?: "jpg"
                        val desiredName = String.format(Locale.ROOT, "%04d.%s", item.index + 1, cleanExt)
                        val exp = DeviceDownloadExporter.saveImageToDevicePictures(
                            context = context,
                            sourceFile = file,
                            folderName = folderTitle,
                            desiredFilename = desiredName
                        )
                        exportedSeparateCount++
                        exportedSeparateLoc = exp.displayLocation.substringBeforeLast('/')
                        if (pos == 0 || (pos + 1) % 3 == 0 || pos + 1 == savedPairs.size) {
                            autoWebImgPilotState = autoWebImgPilotState.copy(
                                phaseText = s.t(
                                    "Exportando ${pos + 1}/${savedPairs.size} a Galería…",
                                    "Exporting ${pos + 1}/${savedPairs.size} to Gallery…"
                                )
                            )
                        }
                    }
                }

                var cbzSavedCount = 0
                var kuroOk = !needsCbzInKuro
                var kuroErr: String? = null
                var deviceCbzLoc = ""
                if (needsCbzInKuro || needsCbzOnDevice) {
                    autoWebImgPilotState = autoWebImgPilotState.copy(
                        phaseText = s.t("Creando CBZ (${session.savedCount})…", "Building CBZ (${session.savedCount})…")
                    )
                    val packed = withContext(Dispatchers.IO) {
                        com.example.data.web.AutoWebPageCbzPilot.packSessionToCbz(context, session, outZip)
                    }
                    cbzSavedCount = packed.savedCount
                    if (packed.savedCount <= 0) {
                        runCatching { outZip.delete() }
                        if (!needsSeparateOnDevice || exportedSeparateCount <= 0) {
                            autoWebImgPilotState = autoWebImgPilotState.copy(
                                isRunning = false,
                                errorMessage = s.t("No se pudieron leer las imágenes guardadas.", "Could not read saved images.")
                            )
                            return@launch
                        }
                    } else {
                        if (needsCbzOnDevice) {
                            val expZip = DeviceDownloadExporter.saveFileToDeviceDownloads(
                                context = context,
                                sourceFile = outZip,
                                desiredFilename = session.cbzName,
                                mimeType = "application/vnd.comicbook+zip"
                            )
                            deviceCbzLoc = expZip.displayLocation
                        }
                        if (needsCbzInKuro) {
                            val impRes = onImportDownloadedFile(outZip, session.cbzName, "application/vnd.comicbook+zip")
                            kuroOk = impRes.isSuccess
                            kuroErr = impRes.exceptionOrNull()?.message
                        }
                    }
                }
                runCatching { outZip.delete() }

                val totalDone = maxOf(exportedSeparateCount, cbzSavedCount)
                if (kuroOk && totalDone > 0) {
                    withContext(Dispatchers.IO) {
                        com.example.data.web.AutoWebPageCbzPilot.discardSession(context)
                    }
                    autoWebImgPilotState = AutoWebImgPilotState()
                    val msg = when {
                        saveSeparate && dest == ExternalDownloadDestination.DEVICE_ONLY ->
                            s.t("$exportedSeparateCount imágenes guardadas en $exportedSeparateLoc", "$exportedSeparateCount images saved to $exportedSeparateLoc")
                        saveSeparate && dest == ExternalDownloadDestination.APP_AND_DEVICE ->
                            s.t("$exportedSeparateCount imágenes en $exportedSeparateLoc y CBZ en Kuro", "$exportedSeparateCount images in $exportedSeparateLoc and CBZ in Kuro")
                        !saveSeparate && dest == ExternalDownloadDestination.DEVICE_ONLY ->
                            s.t("CBZ guardado en $deviceCbzLoc ($cbzSavedCount/${session.totalCount})", "CBZ saved to $deviceCbzLoc ($cbzSavedCount/${session.totalCount})")
                        !saveSeparate && dest == ExternalDownloadDestination.APP_AND_DEVICE ->
                            s.t("CBZ guardado en Kuro y $deviceCbzLoc ($cbzSavedCount/${session.totalCount})", "CBZ saved in Kuro & $deviceCbzLoc ($cbzSavedCount/${session.totalCount})")
                        else ->
                            s.t("CBZ guardado: ${session.cbzName} ($cbzSavedCount/${session.totalCount})", "CBZ saved: ${session.cbzName} ($cbzSavedCount/${session.totalCount})")
                    }
                    showMessageState(msg)
                } else {
                    autoWebImgPilotState = autoWebImgPilotState.copy(
                        isRunning = false,
                        session = session,
                        phaseText = s.t("Sin guardar en Kuro", "Not saved in Kuro"),
                        errorMessage = kuroErr ?: s.t("No se pudo guardar el CBZ en Kuro.", "Could not save CBZ in Kuro.")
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
                    errorMessage = e.message ?: s.t("Error al guardar las imágenes.", "Error saving images.")
                )
            } finally {
                autoWebImgPilotJob = null
            }
        }
    }

    fun runAutoWebImgSession(
        session: com.example.data.web.AutoWebPageCbzPilot.SavedSession,
        startMinimized: Boolean = false
    ) {
        val liveUa = runCatching { webView.settings.userAgentString.orEmpty() }.getOrDefault("")
        autoWebImgPilotJob?.cancel()
        autoWebImgPilotState = AutoWebImgPilotState(
            isActive = true,
            isRunning = true,
            isMinimized = startMinimized,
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
            var handedOffToFinalize = false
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
                    handedOffToFinalize = true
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
                if (!handedOffToFinalize) {
                    autoWebImgPilotJob = null
                }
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

        pendingAutoImgLaunch = PendingAutoImgLaunch(
            selectedItems = orderedItems,
            title = cleanTitle,
            cbzName = cbzName,
            originalGalleryUrl = originalGalleryUrl
        )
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
                    val nextFailedKeys = if (exists) cur.failedItemKeys - item.key else cur.failedItemKeys
                    val nextState = cur.copy(
                        items = nextItems,
                        failedItemKeys = nextFailedKeys,
                        batchFailedCount = nextFailedKeys.size
                    )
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
                val nextState = cur.copy(
                    items = emptyList(),
                    batchTotalCount = 0,
                    batchSucceededCount = 0,
                    batchFailedCount = 0,
                    failedItemKeys = emptySet(),
                    lastBatchError = null
                )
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
            val normalizedPageUrl = pageUrl.orEmpty()
            if (ChromeExtensionEngine.isExtensionPageUrl(normalizedPageUrl)) return
            if (!adGuardEnabledState && !braveShieldsEnabledState && !blockPopupsState) return
            val now = SystemClock.elapsedRealtime()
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
            private var lastExtStartUrl = ""
            private var lastExtFullUrl = ""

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
                    if (ChromeExtensionEngine.isExtensionHost(host)) {
                        return false
                    }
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
                    val fetchDestHdr = request?.requestHeaders?.entries
                        ?.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }?.value.orEmpty()
                    val currentUrlSnapshot = webHolder.ioActiveLoadedUrl
                    ChromeExtensionEngine.maybeInterceptRequest(
                        context = context,
                        reqUrl = reqUrl,
                        pageUrl = currentUrlSnapshot,
                        resourceType = fetchDestHdr
                    )?.let { extResp -> return extResp }
                    val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                    val adGuardOn = webHolder.ioAdGuardEnabled
                    val braveOn = webHolder.ioBraveShieldsEnabled
                    val braveAggressive = webHolder.ioBraveShieldsAggressive
                    val allowedOnce = host == webHolder.ioAllowOnceHost
                    val tabIdSnapshot = webHolder.ioActiveTabId
                    val isImageReq = reqUrl.startsWith("http", ignoreCase = true) &&
                        (fetchDestHdr.equals("image", ignoreCase = true) ||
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
                    ChromeExtensionEngine.updateActiveTabInfo(url, view?.title)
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
                val targetStartUrl = url.orEmpty()
                if (targetStartUrl.isNotBlank() && view != null &&
                    (targetStartUrl.startsWith("http://", true) || targetStartUrl.startsWith("https://", true))
                ) {
                    if (lastExtStartUrl != targetStartUrl) {
                        lastExtStartUrl = targetStartUrl
                        lastExtFullUrl = ""
                        val appCtx = context.applicationContext
                        ioScope.launch(Dispatchers.IO) {
                            val extStartJs = runCatching {
                                ChromeExtensionEngine.buildPageInjectionJs(appCtx, targetStartUrl, setOf("document_start"))
                            }.getOrNull()
                            if (!extStartJs.isNullOrBlank()) {
                                withContext(Dispatchers.Main) {
                                    if (!webHolder.isWebViewDead(view) && lastExtStartUrl == targetStartUrl) {
                                        runCatching { view.evaluateJavascript(extStartJs, null) }
                                    }
                                }
                            }
                        }
                    }
                }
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
                val targetCommitUrl = url.orEmpty()
                if (targetCommitUrl.isNotBlank() && view != null && lastExtStartUrl != targetCommitUrl &&
                    (targetCommitUrl.startsWith("http://", true) || targetCommitUrl.startsWith("https://", true))
                ) {
                    lastExtStartUrl = targetCommitUrl
                    val appCtx = context.applicationContext
                    ioScope.launch(Dispatchers.IO) {
                        val extStartJs = runCatching {
                            ChromeExtensionEngine.buildPageInjectionJs(appCtx, targetCommitUrl, setOf("document_start"))
                        }.getOrNull()
                        if (!extStartJs.isNullOrBlank()) {
                            withContext(Dispatchers.Main) {
                                if (!webHolder.isWebViewDead(view) && lastExtStartUrl == targetCommitUrl) {
                                    runCatching { view.evaluateJavascript(extStartJs, null) }
                                }
                            }
                        }
                    }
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
                val targetFinishUrl = url.orEmpty()
                if (targetFinishUrl.isNotBlank() && view != null && lastExtFullUrl != targetFinishUrl &&
                    (targetFinishUrl.startsWith("http://", true) || targetFinishUrl.startsWith("https://", true))
                ) {
                    lastExtFullUrl = targetFinishUrl
                    val appCtx = context.applicationContext
                    ioScope.launch(Dispatchers.IO) {
                        val extFullJs = runCatching {
                            ChromeExtensionEngine.buildPageInjectionJs(
                                appCtx,
                                targetFinishUrl,
                                setOf("document_start", "document_end", "document_idle")
                            )
                        }.getOrNull()
                        if (!extFullJs.isNullOrBlank()) {
                            withContext(Dispatchers.Main) {
                                if (!webHolder.isWebViewDead(view) && lastExtFullUrl == targetFinishUrl) {
                                    runCatching { view.evaluateJavascript(extFullJs, null) }
                                }
                            }
                        }
                    }
                }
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
                ChromeExtensionEngine.updateActiveTabInfo(url, resolvedTitle)
                pageTitle = resolvedTitle
                canGoBack = runCatching { view?.canGoBack() == true }.getOrDefault(false)
                canGoForward = runCatching { view?.canGoForward() == true }.getOrDefault(false)
                if (!autoPilotActiveState) {
                    updateTabMetaState(resolvedTitle, url, null, null, null)
                    if (!url.isNullOrBlank()) {
                        val appCtx = context.applicationContext
                        ioScope.launch(Dispatchers.IO) {
                            val cachedFavPath = runCatching { resolveCachedFaviconFile(appCtx, url)?.absolutePath }.getOrNull()
                            if (!cachedFavPath.isNullOrBlank()) {
                                withContext(Dispatchers.Main) {
                                    if (!autoPilotActiveState) {
                                        updateTabMetaState(resolvedTitle, url, null, null, cachedFavPath)
                                    }
                                }
                            }
                        }
                    }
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
                    ChromeExtensionEngine.updateActiveTabInfo(
                        runCatching { view?.url }.getOrNull() ?: activeLoadedUrlState,
                        title
                    )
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
            runCatching { webView.removeCallbacks(flushBlockedRunnable) }
            val remainingBlocked = pendingBlockedCount.getAndSet(0)
            if (remainingBlocked > 0) {
                onIncrementBlockedBatch(remainingBlocked)
            }
            if (!webHolder.isWebViewDead(webView)) {
                runCatching { saveWebScrollYState(webView.scrollY) }
            }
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
            if (!webHolder.isWebViewDead(webView)) {
                runCatching { webView.evaluateJavascript("window.__kuroSelectMode && window.__kuroSelectMode.destroy();", null) }
                runCatching { webView.evaluateJavascript("window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.destroy();", null) }
                runCatching { (webView.parent as? ViewGroup)?.removeView(webView) }
            }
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
        if (webHolder.isWebViewDead(webView)) return@LaunchedEffect
        if (!currentUrl.isNullOrBlank()) {
            val safeTitle = runCatching { webView.title.orEmpty() }.getOrDefault("")
            ChromeExtensionEngine.updateActiveTabInfo(currentUrl, safeTitle)
            val liveUrl = runCatching { webView.url }.getOrNull()
            if (liveUrl.isNullOrBlank() || (liveUrl != currentUrl && activeLoadedUrl != currentUrl)) {
                runCatching { webView.loadUrl(currentUrl) }
            } else {
                activeLoadedUrl = liveUrl
                omniboxText = liveUrl
                pageTitle = safeTitle
                canGoBack = runCatching { webView.canGoBack() }.getOrDefault(false)
                canGoForward = runCatching { webView.canGoForward() }.getOrDefault(false)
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
        val st = videoSelection
        if (st.isDownloading) {
            onCancelSelectedWebVideos()
            videoSelection = st.copy(
                isDownloading = false,
                downloadStatusText = "",
                speedBytesPerSec = 0L,
                lastBatchError = st.lastBatchError ?: if (st.batchSucceededCount > 0) {
                    s.t(
                        "Descarga detenida. ${st.batchSucceededCount} guardados; faltan ${st.selectedCount}.",
                        "Download stopped. ${st.batchSucceededCount} saved; ${st.selectedCount} remaining."
                    )
                } else {
                    s.t("Descarga detenida.", "Download stopped.")
                }
            )
            webView.post {
                webView.evaluateJavascript(
                    "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.setSuspended && window.__kuroVideoSelectMode.setSuspended(false);",
                    null
                )
            }
        } else {
            closeVideoSelection(cleanWebView = true)
        }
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
        } ?: SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull { it.code == "es" }
            ?: SUPPORTED_TRANSLATION_LANGUAGES.first()
    }
    val isTranslatingNow = webHolder.activeTranslationCount.intValue > 0

    val currentDisplayUrl = activeLoadedUrl.ifBlank { currentUrl.orEmpty() }
    val activeExtId = remember(currentDisplayUrl) {
        ChromeExtensionEngine.extractExtensionIdFromUrl(currentDisplayUrl)
    }
    val activeTabExtension = remember(activeExtId, installedExtensions) {
        activeExtId?.let { id -> installedExtensions.firstOrNull { it.id == id } }
    }
    val enabledExtCount = remember(installedExtensions) {
        installedExtensions.count { it.enabled }
    }
    val braveOrange = Color(0xFFFB542B)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        // 1. Sleek Vibe-Coded Browser Top Command Bar
        val chromeSurfaceColor = if (incognitoMode) kuro.bgElevated else kuro.bgBase
        Surface(
            color = if (currentUrl == null) chromeSurfaceColor else kuro.bgSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                if (currentUrl == null) {
                    // Clean atmospheric header on Web Portal
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.accentSubtle)
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                                .clickable {
                                    if (settings.webHomepageMode == "custom" && settings.webHomepageUrl.isNotBlank()) {
                                        val target = resolveUrlOrSearch(settings.webHomepageUrl, settings.webSearchEngine)
                                        if (target != null) {
                                            blockedMainHost = null
                                            allowOnceHost = null
                                            onOpenUrl(target)
                                        }
                                    } else {
                                        onOpenUrl(null)
                                    }
                                }
                                .testTag("web_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = if (s.isEnglish) "Home" else "Inicio",
                                tint = kuro.accent,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        if (incognitoMode) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(kuro.bgCard)
                                    .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                                    .clickable { incognitoMode = false }
                                    .padding(horizontal = 11.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Default.VisibilityOff, null, tint = kuro.accentSecondary, modifier = Modifier.size(14.dp))
                                Text(
                                    text = s.t("Incógnito", "Incognito"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                            }
                        } else {
                            val shieldActive = settings.braveShieldsEnabled || settings.adGuardDnsEnabled
                            val tintColor = when {
                                settings.braveShieldsEnabled -> braveOrange
                                settings.adGuardDnsEnabled -> kuro.success
                                else -> kuro.textMuted
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(tintColor.copy(alpha = if (shieldActive) 0.13f else 0.08f))
                                    .border(0.75.dp, tintColor.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                                    .clickable { showBraveShieldsSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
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

                        // Quick Chrome Extensions chip on top bar
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (enabledExtCount > 0) kuro.accentSubtle else kuro.bgSurface)
                                .border(
                                    0.75.dp,
                                    if (enabledExtCount > 0) kuro.accent.copy(alpha = 0.55f) else kuro.border.copy(alpha = 0.7f),
                                    RoundedCornerShape(11.dp)
                                )
                                .clickable { showExtensionsManagerSheet = true }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Extension,
                                contentDescription = s.t("Extensiones", "Extensions"),
                                tint = if (enabledExtCount > 0) kuro.accent else kuro.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (enabledExtCount > 0) "$enabledExtCount" else "Ext",
                                fontFamily = KuroMonoFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (enabledExtCount > 0) kuro.accent else kuro.textSecondary
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // Sleek Tab Switcher capsule
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.bgSurface)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(11.dp))
                                .clickable { showTabSwitcherSheet = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("web_tab_switcher_button")
                        ) {
                            Icon(Icons.Default.Tab, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = if (webTabs.size > 99) ":D" else "${webTabs.size}",
                                fontFamily = KuroMonoFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.bgSurface)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(11.dp))
                                .clickable { showChromeOverflowMenu = true }
                                .testTag("web_chrome_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = s.t("Más opciones", "More options"),
                                tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                } else {
                    // Active Web Page: Sleek Layered Vibe-Code Omnibox Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.bgElevated)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(11.dp))
                                .clickable { onOpenUrl(null) }
                                .testTag("web_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = if (s.isEnglish) "Home" else "Inicio",
                                tint = kuro.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        // Glassmorphic Omnibox Capsule
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (incognitoMode) kuro.bgCard else kuro.bgInput)
                                .border(
                                    width = if (isOmniboxFocused || blockedMainHost != null || activeTabExtension != null) 1.25.dp else 0.75.dp,
                                    color = when {
                                        blockedMainHost != null -> kuro.danger.copy(alpha = 0.75f)
                                        isOmniboxFocused -> kuro.accent
                                        activeTabExtension != null -> kuro.accentSecondary.copy(alpha = 0.65f)
                                        settings.webTranslationEnabled -> kuro.accent.copy(alpha = 0.55f)
                                        else -> kuro.border.copy(alpha = 0.75f)
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .padding(start = 11.dp, end = 6.dp, top = 3.dp, bottom = 3.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    blockedMainHost != null -> Icons.Default.GppBad
                                    activeExtId != null -> Icons.Default.Extension
                                    incognitoMode && !isOmniboxFocused -> Icons.Default.VisibilityOff
                                    activeLoadedUrl.startsWith("https://") && !isOmniboxFocused -> Icons.Default.Lock
                                    !isOmniboxFocused -> Icons.Default.Public
                                    else -> Icons.Default.Search
                                },
                                contentDescription = s.t("Seguridad", "Security"),
                                tint = when {
                                    blockedMainHost != null -> kuro.danger
                                    activeExtId != null -> kuro.accent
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
                                    value = if (!isOmniboxFocused && activeExtId != null) {
                                        s.t("Extensión · ${activeTabExtension?.name ?: activeExtId}", "Extension · ${activeTabExtension?.name ?: activeExtId}")
                                    } else {
                                        omniboxText
                                    },
                                    onValueChange = { omniboxText = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = if (!isOmniboxFocused && activeExtId != null) kuro.accent else kuro.textPrimary,
                                        fontWeight = if (!isOmniboxFocused && activeExtId != null) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    cursorBrush = SolidColor(kuro.accent),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { submitInput(omniboxText) }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { focusState ->
                                            isOmniboxFocused = focusState.isFocused
                                            if (focusState.isFocused && activeExtId != null && omniboxText.contains("kuro-ext.local")) {
                                                omniboxText = ""
                                            }
                                        }
                                        .testTag("web_omnibox_input")
                                )
                            }
                            if (omniboxText.isNotEmpty() && isOmniboxFocused) {
                                IconButton(
                                    onClick = { omniboxText = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, s.t("Limpiar", "Clear"), tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                                }
                            } else {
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
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(shieldTint.copy(alpha = if (settings.braveShieldsEnabled || blockedMainHost != null) 0.15f else 0.08f))
                                        .clickable { showBraveShieldsSheet = true }
                                        .padding(horizontal = 7.dp, vertical = 5.dp)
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

                        // Compact Reload / Stop pill
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.bgElevated)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(11.dp))
                                .clickable { if (isPageLoading) webView.stopLoading() else webView.reload() }
                                .testTag("web_reload_stop_button")
                        ) {
                            Icon(
                                imageVector = if (isPageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = if (isPageLoading) s.t("Detener", "Stop") else s.t("Recargar", "Reload"),
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Tab Switcher badge pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.bgElevated)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(11.dp))
                                .clickable { showTabSwitcherSheet = true }
                                .padding(horizontal = 9.dp)
                                .testTag("web_tab_switcher_button")
                        ) {
                            Text(
                                text = if (webTabs.size > 99) ":D" else "${webTabs.size}",
                                fontFamily = KuroMonoFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent
                            )
                        }

                        // Overflow command menu
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.bgElevated)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(11.dp))
                                .clickable { showChromeOverflowMenu = true }
                                .testTag("web_chrome_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = s.t("Más opciones", "More options"),
                                tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // Shared Styled Dropdown Command Menu
                Box(modifier = Modifier.align(Alignment.End).padding(end = 10.dp)) {
                    DropdownMenu(
                        expanded = showChromeOverflowMenu,
                        onDismissRequest = { showChromeOverflowMenu = false },
                        containerColor = kuro.bgCard,
                        modifier = Modifier.widthIn(min = 256.dp, max = 304.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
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
                            leadingIcon = { Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(20.dp)) },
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
                                    Text("${settings.webBookmarks.size}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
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
                                    Text("${settings.webHistory.size}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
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
                                        Text("$activeBackgroundTasksCount", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent, fontWeight = FontWeight.Bold)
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
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = s.t("Extensiones Chrome", "Chrome Extensions"),
                                        color = kuro.textPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (enabledExtCount > 0) {
                                        Text(
                                            text = "$enabledExtCount",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Extension,
                                    null,
                                    tint = if (enabledExtCount > 0) kuro.accent else kuro.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            onClick = {
                                showChromeOverflowMenu = false
                                showExtensionsManagerSheet = true
                            }
                        )
                        val quickExts = installedExtensions.filter { it.enabled && (it.hasPopup || it.hasOptions) }.take(4)
                        quickExts.forEach { qExt ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "  ${qExt.name}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = s.t("Pestaña", "Tab"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.accent,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(kuro.accentSubtle)
                                                .clickable {
                                                    showChromeOverflowMenu = false
                                                    val rel = qExt.popupRelPath.ifBlank { qExt.optionsRelPath }
                                                    onNewTab(ChromeExtensionEngine.getExtensionPageUrl(qExt.id, rel))
                                                }
                                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        null,
                                        tint = kuro.accent.copy(alpha = 0.85f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    showChromeOverflowMenu = false
                                    activeExtensionModal = qExt to !qExt.hasPopup
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(s.t("Herramientas del navegador", "Browser tools"), color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.Tune, null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp)) },
                            onClick = {
                                showChromeOverflowMenu = false
                                showToolsSheet = true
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

                // Extension Tab Dedicated Banner (when browsing an extension in its own tab)
                AnimatedVisibility(visible = currentUrl != null && activeTabExtension != null) {
                    activeTabExtension?.let { ext ->
                        Surface(
                            color = kuro.accentSubtle.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Extension, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${ext.name} · v${ext.version}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = s.t("Ejecutando extensión en pestaña independiente", "Running extension in dedicated tab"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (ext.hasPopup) {
                                    Text(
                                        text = "Popup",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.bgCard)
                                            .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                            .clickable {
                                                val url = ChromeExtensionEngine.getExtensionPageUrl(ext.id, ext.popupRelPath)
                                                onOpenUrl(url)
                                                webView.loadUrl(url)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                if (ext.hasOptions) {
                                    Text(
                                        text = s.t("Opciones", "Options"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accentSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.bgCard)
                                            .border(0.75.dp, kuro.accentSecondary.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                            .clickable {
                                                val url = ChromeExtensionEngine.getExtensionPageUrl(ext.id, ext.optionsRelPath)
                                                onOpenUrl(url)
                                                webView.loadUrl(url)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (currentUrl != null) {
                    HorizontalDivider(color = kuro.border.copy(alpha = 0.55f), thickness = 0.75.dp)
                }

                if (currentUrl != null && isPageLoading && loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = kuro.accent,
                        trackColor = kuro.accent.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                }
            }
        }

        // Subtle recovery notice if Chromium renderer crashed on a heavy webpage (instead of closing the app)
        AnimatedVisibility(visible = rendererCrashNotice != null && currentUrl != null) {
            Surface(
                color = kuro.bgElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, null, tint = kuro.textMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                }
            }
        }

        // One-tap Chrome Web Store install helper bar when browsing an extension detail page
        val currentStoreUrl = activeLoadedUrl.ifBlank { currentUrl.orEmpty() }
        val isChromeStoreDetail = currentUrl != null && ChromeExtensionEngine.isChromeWebStoreDetailUrl(currentStoreUrl)
        val matchedStoreExtId = if (isChromeStoreDetail) ChromeExtensionEngine.extractChromeStoreExtensionId(currentStoreUrl) else null
        val alreadyInstalledFromStore = matchedStoreExtId != null && installedExtensions.any { it.id == matchedStoreExtId }
        AnimatedVisibility(visible = isChromeStoreDetail && matchedStoreExtId != null) {
            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Extension, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (alreadyInstalledFromStore) {
                                s.t("Extensión ya instalada en Kuro", "Extension installed in Kuro")
                            } else {
                                s.t("¿Instalar esta extensión en Kuro?", "Install this extension in Kuro?")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (!alreadyInstalledFromStore) {
                            Button(
                                enabled = !isInstallingStoreExt,
                                onClick = {
                                    if (!isInstallingStoreExt && matchedStoreExtId != null) {
                                        isInstallingStoreExt = true
                                        ioScope.launch {
                                            val res = ChromeExtensionEngine.installFromInput(context, currentStoreUrl)
                                            isInstallingStoreExt = false
                                            res.onSuccess { ext ->
                                                showMessageState(s.t("Instalada: ${ext.name}", "Installed: ${ext.name}"))
                                                showExtensionsManagerSheet = true
                                            }.onFailure { err ->
                                                showMessageState(err.message ?: s.t("No se pudo instalar desde Store", "Could not install from Store"))
                                            }
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 34.dp)
                            ) {
                                Text(
                                    text = if (isInstallingStoreExt) s.t("Instalando...", "Installing...") else s.t("Instalar", "Install"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { showExtensionsManagerSheet = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 34.dp)
                            ) {
                                Text(
                                    text = s.t("Administrar", "Manage"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.accent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.accent.copy(alpha = 0.35f))
                }
            }
        }

        // Compact Translator Status Strip (only visible when page translation is active or translating)
        AnimatedVisibility(visible = currentUrl != null && settings.webTranslationEnabled) {
            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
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
                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable {
                                    onUpdateSettings { it.copy(webTranslationEnabled = false) }
                                    applyInPageTranslationState(false, langOption.code)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.accent.copy(alpha = 0.35f))
                }
            }
        }

        // Staged Manual Multi-Chapter Banners (when user builds chapter-by-chapter)
        if (stagedWebChaptersCount > 0) {
            Surface(
                color = kuro.accentSubtle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                            ) {
                                Text(if (s.isEnglish) "Discard" else "Descartar", style = MaterialTheme.typography.labelSmall, color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = onOpenStagedMangaReview,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .testTag("web_finalize_staged_manga_button")
                            ) {
                                Text(if (s.isEnglish) "Review & Finish" else "Finalizar manga", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.accent.copy(alpha = 0.35f))
                }
            }
        }

        if (stagedNovelChaptersCount > 0) {
            Surface(
                color = kuro.bgCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (s.isEnglish) "Discard" else "Descartar", style = MaterialTheme.typography.labelSmall, color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { onFinalizeStagedNovel(true) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("web_finalize_staged_novel_button")
                            ) {
                                Text(if (s.isEnglish) "Build EPUB" else "Crear EPUB", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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

        pendingAutoImgLaunch?.let { launchCfg ->
            AutoWebImgDownloadOptionsDialog(
                title = launchCfg.title,
                count = launchCfg.selectedItems.size,
                onDismiss = { pendingAutoImgLaunch = null },
                onStart = { destination, saveSeparate, startInBackground ->
                    pendingAutoImgLaunch = null
                    closeInteractiveSelection(cleanWebView = true)
                    val session = com.example.data.web.AutoWebPageCbzPilot.createSession(
                        context = context,
                        selectedItems = launchCfg.selectedItems,
                        title = launchCfg.title,
                        cbzName = launchCfg.cbzName,
                        originalGalleryUrl = launchCfg.originalGalleryUrl,
                        destination = destination,
                        saveSeparate = saveSeparate
                    )
                    runAutoWebImgSession(session, startMinimized = startInBackground)
                }
            )
        }

        if (currentUrl == null) {
            WebStartPortal(
                settings = settings,
                adGuardBlockedCount = adGuardBlockedCount,
                activeBackgroundTasksCount = activeBackgroundTasksCount,
                installedExtensionsCount = enabledExtCount,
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
                onOpenExtensionsManager = { showExtensionsManagerSheet = true },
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
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.75.dp, kuro.danger.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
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
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (s.isEnglish) "Go back" else "Volver", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                    Button(
                                        onClick = {
                                            allowOnceHost = blocked
                                            blockedMainHost = null
                                            webView.reload()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (s.isEnglish) "Allow once" else "Permitir", maxLines = 1, softWrap = false)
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
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .border(
                                0.75.dp,
                                if (isErrorStep) kuro.danger.copy(alpha = 0.8f) else kuro.accent.copy(alpha = 0.7f),
                                RoundedCornerShape(14.dp)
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
                            if (!videoSelection.isDownloading) {
                                webView.post {
                                    webView.evaluateJavascript(
                                        "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.selectAll();",
                                        null
                                    )
                                }
                            }
                        },
                        onDeselectAll = {
                            val cur = videoSelection
                            if (!cur.isDownloading) {
                                val nextState = cur.copy(
                                    items = emptyList(),
                                    batchTotalCount = 0,
                                    batchSucceededCount = 0,
                                    batchFailedCount = 0,
                                    failedItemKeys = emptySet(),
                                    lastBatchError = null
                                )
                                videoSelection = nextState
                                syncVideoSelectionToWebView(nextState, activateIfNeeded = false)
                            }
                        },
                        onSelectDestination = { dest ->
                            val cur = videoSelection
                            if (!cur.isDownloading) {
                                videoSelection = cur.copy(destination = dest)
                            }
                        },
                        onSaveSelected = {
                            val cur = videoSelection
                            if (cur.isActive && !cur.isDownloading && cur.items.isNotEmpty()) {
                                val detected = WebInteractiveVideoSelector.toDetectedVideoItems(cur.items)
                                if (detected.isEmpty()) {
                                    showMessageState(s.t("No hay vídeos válidos seleccionados.", "No valid videos selected."))
                                } else {
                                    val keyByDetectedId = detected.indices.associate { idx ->
                                        detected[idx].id to cur.items[idx].key
                                    }
                                    val priorSucceeded = cur.batchSucceededCount
                                    val plannedTotal = if (priorSucceeded > 0) {
                                        priorSucceeded + detected.size
                                    } else {
                                        detected.size
                                    }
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
                                        speedBytesPerSec = 0L,
                                        batchTotalCount = plannedTotal,
                                        batchSucceededCount = priorSucceeded,
                                        batchFailedCount = 0,
                                        lastBatchError = null
                                    )
                                    onDownloadSelectedWebVideos(
                                        detected,
                                        cur.destination,
                                        { idx, total, title, status, doneBytes, totalBytes, speedBps ->
                                            val st = videoSelection
                                            if (st.isActive && st.isDownloading) {
                                                videoSelection = st.copy(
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
                                        { itemId, success, errMsg ->
                                            val st = videoSelection
                                            val itemKey = keyByDetectedId[itemId]
                                            if (st.isActive && itemKey != null) {
                                                if (success) {
                                                    val remainingItems = st.items.filterNot { it.key == itemKey }
                                                    val nextFailedKeys = st.failedItemKeys - itemKey
                                                    val nextState = st.copy(
                                                        items = remainingItems,
                                                        failedItemKeys = nextFailedKeys,
                                                        batchSucceededCount = st.batchSucceededCount + 1,
                                                        batchFailedCount = nextFailedKeys.size
                                                    )
                                                    videoSelection = nextState
                                                    syncVideoSelectionToWebView(nextState, activateIfNeeded = false)
                                                } else {
                                                    val nextFailedKeys = st.failedItemKeys + itemKey
                                                    videoSelection = st.copy(
                                                        failedItemKeys = nextFailedKeys,
                                                        batchFailedCount = nextFailedKeys.size,
                                                        lastBatchError = errMsg ?: st.lastBatchError
                                                    )
                                                }
                                            }
                                        },
                                        { _, errorMsg ->
                                            val st = videoSelection
                                            if (!st.isActive) return@onDownloadSelectedWebVideos
                                            if (st.items.isEmpty() && errorMsg.isNullOrBlank()) {
                                                closeVideoSelection(cleanWebView = true)
                                            } else {
                                                videoSelection = st.copy(
                                                    isDownloading = false,
                                                    downloadStatusText = "",
                                                    speedBytesPerSec = 0L,
                                                    lastBatchError = errorMsg ?: st.lastBatchError
                                                )
                                                webView.post {
                                                    webView.evaluateJavascript(
                                                        "window.__kuroVideoSelectMode && window.__kuroVideoSelectMode.setSuspended && window.__kuroVideoSelectMode.setSuspended(false);",
                                                        null
                                                    )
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
                            val st = videoSelection
                            if (st.isActive) {
                                videoSelection = st.copy(
                                    isDownloading = false,
                                    downloadStatusText = "",
                                    speedBytesPerSec = 0L,
                                    lastBatchError = if (st.batchSucceededCount > 0) {
                                        s.t(
                                            "Descarga detenida. ${st.batchSucceededCount} guardados; faltan ${st.selectedCount}.",
                                            "Download stopped. ${st.batchSucceededCount} saved; ${st.selectedCount} remaining."
                                        )
                                    } else {
                                        s.t("Descarga detenida.", "Download stopped.")
                                    }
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
                            if (videoSelection.isDownloading) {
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
                            .shadow(8.dp, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isScanning) {
                                    Brush.linearGradient(listOf(kuro.danger, kuro.accent))
                                } else {
                                    Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                                }
                            )
                            .border(0.75.dp, fabContentColor.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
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

            // Sleek Bottom Ergonomic Navigation Bar for Active Web Pages
            Surface(
                color = kuro.bgSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.border.copy(alpha = 0.55f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        IconButton(
                            onClick = { if (webView.canGoBack()) webView.goBack() else onOpenUrl(null) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = s.t("Atrás", "Back"),
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { webView.goForward() },
                            enabled = canGoForward,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = s.t("Adelante", "Forward"),
                                tint = if (canGoForward) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.35f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        // Quick Chrome Extensions button with badge
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (enabledExtCount > 0) kuro.accentSubtle else kuro.bgElevated)
                                .border(
                                    0.75.dp,
                                    if (enabledExtCount > 0) kuro.accent.copy(alpha = 0.5f) else kuro.border.copy(alpha = 0.7f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { showExtensionsManagerSheet = true }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Extension,
                                contentDescription = s.t("Extensiones Chrome", "Chrome Extensions"),
                                tint = if (enabledExtCount > 0) kuro.accent else kuro.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (enabledExtCount > 0) "Ext · $enabledExtCount" else "Ext",
                                fontFamily = KuroMonoFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (enabledExtCount > 0) kuro.accent else kuro.textSecondary
                            )
                        }
                        IconButton(
                            onClick = {
                                if (activeLoadedUrl.isNotBlank()) {
                                    onToggleBookmark(pageTitle, activeLoadedUrl)
                                }
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Star else Icons.Default.BookmarkBorder,
                                contentDescription = s.t("Marcador", "Bookmark"),
                                tint = if (isBookmarked) kuro.accent else kuro.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { showToolsSheet = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = s.t("Herramientas", "Tools"),
                                tint = kuro.accentSecondary,
                                modifier = Modifier.size(19.dp)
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.accentSubtle)
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                        ) {
                            Icon(Icons.Default.Tab, null, tint = kuro.accent, modifier = Modifier.size(19.dp))
                        }
                        Column {
                            Text(
                                text = s.t("Pestañas (${webTabs.size})", "Tabs (${webTabs.size})"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = s.t("Vista Bento · Toca para cambiar", "Bento grid · Tap to switch"),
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
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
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
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("tab_switcher_new_tab")
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(s.t("Nueva", "New"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                val tabRows = remember(webTabs) { webTabs.chunked(2) }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                ) {
                    items(tabRows, key = { row -> row.joinToString("_") { it.id } }) { rowTabs ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowTabs.forEach { tab ->
                                val isActive = tab.id == activeWebTabId
                                val isExtTab = ChromeExtensionEngine.isExtensionPageUrl(tab.url)
                                val tabUrlLabel = when {
                                    isExtTab -> s.t("Extensión Chrome", "Chrome Extension")
                                    tab.url != null -> tab.url.removePrefix("https://").removePrefix("http://").substringBefore("/")
                                    else -> s.t("Portal Kuro", "Kuro Portal")
                                }
                                Surface(
                                    color = if (isActive) kuro.accentSubtle.copy(alpha = 0.55f) else kuro.bgElevated,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(
                                            width = if (isActive) 1.4.dp else 0.75.dp,
                                            color = if (isActive) kuro.accent else kuro.borderSubtle,
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            showTabSwitcherSheet = false
                                            onSwitchTab(tab.id)
                                        }
                                        .testTag("web_tab_card_${tab.id}")
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            SiteFaviconAvatar(
                                                url = tab.url,
                                                faviconPath = tab.faviconPath,
                                                showFavicons = settings.webShowFavicons,
                                                fallbackIcon = when {
                                                    isExtTab -> Icons.Default.Extension
                                                    tab.url == null -> Icons.Default.Home
                                                    else -> Icons.Default.Public
                                                },
                                                tint = if (isActive) kuro.accent else kuro.textSecondary,
                                                containerColor = if (isActive) kuro.accent.copy(alpha = 0.16f) else kuro.bgCard,
                                                size = 34.dp
                                            )
                                            IconButton(
                                                onClick = { onCloseTab(tab.id) },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(kuro.bgCard.copy(alpha = 0.8f))
                                                    .testTag("close_tab_${tab.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = s.t("Cerrar pestaña", "Close tab"),
                                                    tint = kuro.textMuted,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = tab.title.ifBlank {
                                                when {
                                                    isExtTab -> s.t("Extensión", "Extension")
                                                    tab.url == null -> s.tabHome
                                                    else -> s.t("Nueva pestaña", "New tab")
                                                }
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.heightIn(min = 34.dp)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isActive) kuro.accent else kuro.textMuted.copy(alpha = 0.45f))
                                            )
                                            Text(
                                                text = tabUrlLabel,
                                                fontFamily = KuroMonoFont,
                                                fontSize = 10.sp,
                                                color = if (isActive) kuro.accent else kuro.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowTabs.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    // 4b. Menú de Herramientas Organizado (Marcadores, Historial, Descargas, Extensiones y Acciones Web)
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
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(kuro.accentSubtle.copy(alpha = 0.55f), Color.Transparent)))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(kuro.accent.copy(alpha = 0.16f))
                            ) {
                                Icon(Icons.Default.Tune, null, tint = kuro.accent, modifier = Modifier.size(19.dp))
                            }
                            Column {
                                Text(
                                    text = s.t("Centro de Control Web", "Web Control Hub"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = s.t("Extensiones, escudos, descargas y utilidades", "Extensions, shields, downloads & utilities"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                            }
                        }
                        IconButton(onClick = { showToolsSheet = false }) {
                            Icon(Icons.Default.Close, s.t("Cerrar herramientas", "Close tools"), tint = kuro.textMuted)
                        }
                    }
                }

                // Extensiones + Brave Shields Spotlight Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ToolsMenuTile(
                        icon = Icons.Default.Extension,
                        title = s.t("Extensiones Chrome", "Chrome Extensions"),
                        subtitle = if (enabledExtCount > 0) s.t("$enabledExtCount activas", "$enabledExtCount active") else s.t("Instalar .crx/.zip", "Install .crx/.zip"),
                        tint = kuro.accent,
                        onClick = {
                            showToolsSheet = false
                            showExtensionsManagerSheet = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ToolsMenuTile(
                        icon = Icons.Default.Shield,
                        title = s.t("Escudos Brave", "Brave Shields"),
                        subtitle = "$adGuardBlockedCount ${s.t("bloqueos", "blocked")}",
                        tint = braveOrange,
                        onClick = {
                            showToolsSheet = false
                            showBraveShieldsSheet = true
                        },
                        modifier = Modifier.weight(1f)
                    )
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

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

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

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                // Protección y AdGuard agrupado
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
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
                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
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
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("web_clear_cookies_button")
                ) {
                    Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.t("Borrar cookies, caché y sesión web", "Clear cookies, cache & web session"), color = kuro.danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showBraveShieldsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentHost = remember(activeLoadedUrl, currentUrl) {
            AdGuardDnsBlocker.extractHost(activeLoadedUrl.ifBlank { currentUrl.orEmpty() }).orEmpty()
        }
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
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, if (settings.braveShieldsEnabled) braveOrange.copy(alpha = 0.45f) else kuro.borderSubtle, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(braveOrange.copy(alpha = 0.14f), Color.Transparent)))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(braveOrange.copy(alpha = 0.18f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = if (settings.braveShieldsEnabled) braveOrange else kuro.textMuted,
                                    modifier = Modifier.size(21.dp)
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
                }

                // Live stats card
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, if (settings.braveShieldsEnabled) braveOrange.copy(alpha = 0.4f) else kuro.borderSubtle, RoundedCornerShape(14.dp))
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
                            color = if (selected) braveOrange.copy(alpha = 0.14f) else kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    if (selected) 1.25.dp else 0.75.dp,
                                    if (selected) braveOrange else kuro.borderSubtle,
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
                                maxLines = 1,
                                softWrap = false,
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
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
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
                        shape = RoundedCornerShape(10.dp),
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
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (braveSyncing) s.t("Actualizando...", "Updating...") else s.t("Actualizar filtros", "Update filters"),
                            color = braveOrange,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showBraveShieldsSheet = false
                            onClearWebCacheOnly()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = s.t("Borrar caché 100%", "Clear 100% cache"),
                            color = kuro.accent,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    val enabledBgSignature = remember(installedExtensions) {
        installedExtensions
            .filter { it.enabled && it.hasBackground }
            .sortedBy { it.id }
            .joinToString("|") { "${it.id}:${it.version}" }
    }
    var allowBgHostMount by remember { mutableStateOf(false) }
    LaunchedEffect(enabledBgSignature) {
        if (enabledBgSignature.isNotBlank() && !allowBgHostMount) {
            delay(900L)
            allowBgHostMount = true
        }
    }
    if (enabledBgSignature.isNotBlank() && allowBgHostMount) {
        ChromeExtensionBackgroundHost(
            enabledBackgroundSignature = enabledBgSignature,
            onOpenTab = { url -> onNewTab(url) },
            onNavigateActiveTab = { url ->
                onOpenUrl(url)
                if (!webHolder.isWebViewDead(webView)) {
                    runCatching { webView.loadUrl(url) }
                }
            },
            onReloadActiveTab = {
                if (!webHolder.isWebViewDead(webView)) {
                    runCatching { webView.reload() }
                }
            },
            onOpenExtensionOptions = { extId ->
                runCatching { ChromeExtensionEngine.listExtensions(context) }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.id == extId }?.let { ext ->
                        activeExtensionModal = ext to true
                    }
            }
        )
    }

    if (showExtensionsManagerSheet) {
        ChromeExtensionsManagerSheet(
            onOpenChromeWebStore = {
                submitInput("https://chromewebstore.google.com")
            },
            onOpenExtensionModal = { ext, openOptions ->
                showExtensionsManagerSheet = false
                activeExtensionModal = ext to openOptions
            },
            onOpenExtensionInTab = { ext, openOptions ->
                showExtensionsManagerSheet = false
                val rel = if (openOptions && ext.hasOptions) {
                    ext.optionsRelPath
                } else {
                    ext.popupRelPath.ifBlank { ext.optionsRelPath }
                }
                onNewTab(ChromeExtensionEngine.getExtensionPageUrl(ext.id, rel))
            },
            onReloadActiveTab = {
                if (currentUrl != null && !webHolder.isWebViewDead(webView)) {
                    runCatching { webView.reload() }
                }
            },
            onShowMessage = { msg -> showMessageState(msg) },
            onDismiss = { showExtensionsManagerSheet = false }
        )
    }

    activeExtensionModal?.let { (ext, openOptions) ->
        ChromeExtensionWebModalDialog(
            extension = ext,
            openOptions = openOptions,
            onOpenTab = { url -> onNewTab(url) },
            onNavigateActiveTab = { url ->
                onOpenUrl(url)
                webView.loadUrl(url)
            },
            onReloadActiveTab = {
                if (currentUrl != null) webView.reload()
            },
            onSwitchToOptions = {
                if (ext.hasOptions) activeExtensionModal = ext to true
            },
            onDismiss = { activeExtensionModal = null }
        )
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
        val lpVideo = pendingLongPressVideo
        val lpImage = pendingLongPressImage
        ModalBottomSheet(
            onDismissRequest = {
                showLinkContextModal = false
                pendingLongPressVideo = null
                pendingLongPressImage = null
            },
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
                    text = when {
                        lpVideo != null -> if (s.isEnglish) "Video Options" else "Opciones de Vídeo"
                        lpImage != null -> if (s.isEnglish) "Image Options" else "Opciones de Imagen"
                        else -> if (s.isEnglish) "Link Options" else "Opciones de Enlace"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (lpVideo != null) {
                    Text(
                        text = lpVideo.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = kuro.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        if (lpVideo.width > 0 && lpVideo.height > 0) add("${lpVideo.height}p")
                        if (lpVideo.durationText.isNotBlank()) add(lpVideo.durationText)
                        if (lpVideo.sizeBytes > 0L) add(formatCbzBytes(lpVideo.sizeBytes))
                        if (lpVideo.isHls) add("HLS")
                    }
                    if (metaParts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        color = kuro.accent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showLinkContextModal = false
                                pendingLongPressVideo = null
                                pendingLongPressImage = null
                                triggerDirectLongPressVideoDownload(lpVideo)
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = Color.White)
                            Text(
                                text = if (s.isEnglish) "Download video" else "Descargar vídeo",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (lpImage != null || pendingLinkUrl.isNotBlank() || pendingLinkText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
                if (lpImage != null) {
                    if (lpVideo == null) {
                        Text(
                            text = lpImage.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = kuro.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (lpImage.width > 0 && lpImage.height > 0) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${lpImage.width} × ${lpImage.height}",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    Surface(
                        color = if (lpVideo == null) kuro.accent else kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showLinkContextModal = false
                                pendingLongPressVideo = null
                                pendingLongPressImage = null
                                triggerDirectLongPressImageDownload(lpImage)
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                Icons.Default.CloudDownload,
                                null,
                                tint = if (lpVideo == null) Color.White else kuro.accent
                            )
                            Text(
                                text = if (s.isEnglish) "Download image" else "Descargar imagen",
                                color = if (lpVideo == null) Color.White else kuro.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (pendingLinkUrl.isNotBlank() || pendingLinkText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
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
    installedExtensionsCount: Int = 0,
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
    onOpenExtensionsManager: () -> Unit = {},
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
        list.take(15)
    }

    val recentHistory = remember(settings.webHistory) {
        settings.webHistory.take(5)
    }

    val pageBg = if (incognitoMode) kuro.bgElevated else kuro.bgBase
    val cardBg = if (incognitoMode) kuro.bgCard.copy(alpha = 0.94f) else kuro.bgSurface
    val braveOrange = Color(0xFFFB542B)
    val isBraveOn = settings.braveShieldsEnabled

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
    ) {
        // Clean flat portal backdrop (no ambient gradient wash)

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            // 1. Vibe-Code Browser Hero Brand
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.bgSurface.copy(alpha = 0.85f))
                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (incognitoMode) kuro.accentSecondary else if (isBraveOn) kuro.success else kuro.accent)
                        )
                        Text(
                            text = if (incognitoMode) {
                                "INCOGNITO SANDBOX"
                            } else {
                                "KURO WEB · ${settings.webSearchEngine.uppercase()}"
                            },
                            fontFamily = KuroMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textSecondary
                        )
                    }

                    Text(
                        text = if (incognitoMode) s.t("Incógnito", "Incognito") else "Kuro",
                        fontSize = if (incognitoMode) 32.sp else 44.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (incognitoMode) kuro.textPrimary else kuro.accent,
                        letterSpacing = (-1.1).sp
                    )
                    if (incognitoMode) {
                        Text(
                            text = s.t(
                                "Navegación aislada sin historial ni rastro.",
                                "Isolated browsing with zero history saved."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // 2. Spotlight Command Search Bar
            item {
                Surface(
                    color = if (incognitoMode) kuro.bgCard else kuro.bgSurface,
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = if (searchFocused) 6.dp else 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (searchFocused) 1.4.dp else 0.85.dp,
                            color = if (searchFocused) kuro.accent else kuro.border.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(start = 15.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = kuro.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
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
                                    fontSize = 15.5.sp,
                                    color = kuro.textMuted,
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
                                    fontSize = 15.5.sp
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
                                Icon(Icons.Default.Close, s.t("Limpiar", "Clear"), tint = kuro.textMuted, modifier = Modifier.size(17.dp))
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.accent)
                                    .clickable {
                                        val q = searchQuery.trim()
                                        if (q.isNotBlank()) {
                                            searchQuery = ""
                                            onOpenUrl(q)
                                        }
                                    }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, s.t("Buscar", "Search"), tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 3. Asymmetric Bento Utility Matrix (Manga Extraction | Extensions | Shields | Incognito)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        // Left Bento Card: Manga / Extractor Mode
                        Surface(
                            color = cardBg,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    if (stagedWebChaptersCount > 0) {
                                        onOpenStagedMangaReview()
                                    } else {
                                        onOpenAutoMangaPipeline("")
                                    }
                                }
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.accent.copy(alpha = 0.16f))
                                ) {
                                    Icon(
                                        imageVector = if (stagedWebChaptersCount > 0) Icons.Default.CheckCircle else Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = kuro.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = if (stagedWebChaptersCount > 0) {
                                        s.t("Finalizar ($stagedWebChaptersCount)", "Finish ($stagedWebChaptersCount)")
                                    } else {
                                        s.t("Modo Manga", "Manga Mode")
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = s.t("Capturar capítulos y CBZ", "Auto chapter & CBZ"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Right Bento Card: Chrome Extensions Studio
                        Surface(
                            color = cardBg,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(0.75.dp, kuro.accentSecondary.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenExtensionsManager() }
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(kuro.accentSecondary.copy(alpha = 0.16f))
                                    ) {
                                        Icon(Icons.Default.Extension, null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    Text(
                                        text = "$installedExtensionsCount",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accentSecondary
                                    )
                                }
                                Text(
                                    text = s.t("Extensiones", "Extensions"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = s.t("Chrome Store & .crx", "Chrome Store & .crx"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Secondary compact Bento row: Shields | Incognito | Downloads
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            color = if (isBraveOn) braveOrange.copy(alpha = 0.10f) else cardBg,
                            shape = RoundedCornerShape(13.dp),
                            modifier = Modifier
                                .weight(1.35f)
                                .border(0.75.dp, if (isBraveOn) braveOrange.copy(alpha = 0.45f) else kuro.borderSubtle, RoundedCornerShape(13.dp))
                                .clip(RoundedCornerShape(13.dp))
                                .clickable { onOpenBraveShields() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Shield, null, tint = if (isBraveOn) braveOrange else kuro.textMuted, modifier = Modifier.size(17.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isBraveOn) s.t("Brave Activo", "Brave On") else s.t("Escudos Off", "Shields Off"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBraveOn) braveOrange else kuro.textSecondary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "$adGuardBlockedCount ${s.t("bloqueos", "blocked")}",
                                        fontFamily = KuroMonoFont,
                                        fontSize = 10.sp,
                                        color = kuro.textMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Surface(
                            color = if (incognitoMode) kuro.accent.copy(alpha = 0.16f) else cardBg,
                            shape = RoundedCornerShape(13.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    0.75.dp,
                                    if (incognitoMode) kuro.accent.copy(alpha = 0.55f) else kuro.borderSubtle,
                                    RoundedCornerShape(13.dp)
                                )
                                .clip(RoundedCornerShape(13.dp))
                                .clickable { onToggleIncognito() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 13.dp)
                            ) {
                                Icon(
                                    Icons.Default.VisibilityOff,
                                    null,
                                    tint = if (incognitoMode) kuro.accent else kuro.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = s.t("Incógnito", "Incognito"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (incognitoMode) kuro.accent else kuro.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 4. 4-Column Speed-Dial Bento Grid
            if (settings.webShowQuickAccess) {
                item {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = s.t("Accesos rápidos", "Speed Dial"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = s.t("Marcadores", "Bookmarks"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.accent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable { onOpenBookmarksSheet() }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                    Text(
                                        text = "+ ${s.t("Añadir", "Add")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accentSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(kuro.accentSecondary.copy(alpha = 0.12f))
                                            .clickable { onOpenAddShortcut() }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            val gridEntries: List<ChromeShortcut?> = shortcuts.map { it as ChromeShortcut? } + null
                            gridEntries.chunked(4).forEach { rowItems ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowItems.forEach { item ->
                                        if (item == null) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { onOpenAddShortcut() }
                                                    .padding(vertical = 4.dp)
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(46.dp)
                                                        .clip(RoundedCornerShape(13.dp))
                                                        .background(kuro.bgInput.copy(alpha = 0.65f))
                                                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(13.dp))
                                                ) {
                                                    Icon(Icons.Default.Add, s.t("Añadir acceso rápido", "Add shortcut"), tint = kuro.accent, modifier = Modifier.size(20.dp))
                                                }
                                                Text(
                                                    text = s.t("Añadir", "Add"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        } else {
                                            var itemMenuOpen by remember(item.key) { mutableStateOf(false) }
                                            Box(modifier = Modifier.weight(1f)) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .combinedClickable(
                                                            onClick = { onOpenUrl(item.url) },
                                                            onLongClick = { if (item.isPinnedPage) itemMenuOpen = true }
                                                        )
                                                        .padding(vertical = 4.dp)
                                                ) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .size(46.dp)
                                                            .clip(RoundedCornerShape(13.dp))
                                                            .background(kuro.bgElevated)
                                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(13.dp))
                                                    ) {
                                                        SiteFaviconAvatar(
                                                            url = item.url,
                                                            faviconPath = null,
                                                            showFavicons = settings.webShowFavicons,
                                                            fallbackIcon = Icons.Default.Public,
                                                            tint = kuro.accent,
                                                            containerColor = Color.Transparent,
                                                            size = 32.dp
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        if (item.isPinnedPage) {
                                                            Icon(Icons.Default.PushPin, null, tint = kuro.accent, modifier = Modifier.size(9.dp))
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
                                                            onClick = { itemMenuOpen = false; editingShortcut = sp }
                                                        )
                                                        DropdownMenuItem(
                                                            text = { Text(s.deleteWord, color = kuro.danger) },
                                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                                            onClick = { itemMenuOpen = false; deleteShortcutTarget = sp }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    repeat(4 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Optional pending staged manga card
            if (stagedWebChaptersCount > 0) {
                item {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                            .clickable { onOpenStagedMangaReview() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.Collections, null, tint = kuro.accent, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stagedMangaTitle.ifBlank { s.t("Manga en progreso", "Manga in progress") },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = s.t(
                                        "$stagedWebChaptersCount cap. · $stagedWebPagesCount págs. listas",
                                        "$stagedWebChaptersCount ch. · $stagedWebPagesCount pgs. ready"
                                    ),
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.accent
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

            // 6. Editorial recent visits timeline card (hidden in Incognito)
            if (!incognitoMode && recentHistory.isNotEmpty()) {
                item {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(18.dp))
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
                                    .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = s.t("Actividad reciente", "Recent activity"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = s.t("Ver todo", "See all"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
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
                                        containerColor = kuro.bgElevated,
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
                                            fontFamily = KuroMonoFont,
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
                                        thickness = 0.75.dp,
                                        color = kuro.borderSubtle,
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
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 64.dp)
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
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
                    fontFamily = KuroMonoFont,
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
            .clip(RoundedCornerShape(10.dp))
            .background(kuro.bgElevated)
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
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
    var bitmap by remember(url, faviconPath, showFavicons) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url, faviconPath, showFavicons) {
        if (!showFavicons) {
            bitmap = null
            return@LaunchedEffect
        }
        val appCtx = context.applicationContext
        val decoded = withContext(Dispatchers.IO) {
            val file = faviconPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isFile }
                ?: resolveCachedFaviconFile(appCtx, url)
            file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
        }
        bitmap = decoded
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(containerColor)
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null && !currentBitmap.isRecycled) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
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
                    KuroHairlineChip(
                        label = folderLabel(folder),
                        selected = selectedFolder.equals(folder, ignoreCase = true),
                        onClick = { selectedFolder = folder }
                    )
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            Surface(
                color = kuro.bgElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    itemsIndexed(filtered, key = { _, it -> it.id }) { idx, bm ->
                        val isProtected = isProtectedDefaultBookmark(bm.id)
                        var menuOpen by remember(bm.id) { mutableStateOf(false) }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenUrl(bm.url) }
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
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
                            if (idx < filtered.lastIndex) {
                                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(horizontal = 10.dp))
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
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                    ) {
                        itemsIndexed(history, key = { _, it -> it.id }) { idx, hItem ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenUrl(hItem.url) }
                                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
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
                                if (idx < history.lastIndex) {
                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(horizontal = 10.dp))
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
                    Icon(Icons.Default.Settings, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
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
                    KuroHairlineChip(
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

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            // 2. Página de inicio
            Text(s.t("Página de inicio", "Home page"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("portal" to s.t("Portal Kuro", "Kuro Portal"), "custom" to s.t("URL personalizada", "Custom URL")).forEach { (mode, label) ->
                    val sel = settings.webHomepageMode == mode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(if (sel) 1.25.dp else 0.75.dp, if (sel) kuro.accent else kuro.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { onUpdateSettings { it.copy(webHomepageMode = mode) } }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) kuro.accent else kuro.textSecondary,
                            maxLines = 1,
                            softWrap = false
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
                    KuroHairlineChip(
                        label = "$mins min",
                        selected = settings.webAutoClearCacheIntervalMinutes == mins,
                        onClick = { onUpdateSettings { it.copy(webAutoClearCacheIntervalMinutes = mins) } }
                    )
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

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

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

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
                    KuroHairlineChip(
                        label = lang.localizedLabel(s),
                        selected = settings.webTranslationTargetLang.equals(lang.code, ignoreCase = true),
                        onClick = { onUpdateSettings { it.copy(webTranslationTargetLang = lang.code) } }
                    )
                }
            }

            Text(s.t("WebViews en segundo plano", "Background WebViews"), style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 3, 4, 6).forEach { count ->
                    KuroHairlineChip(
                        label = "${count}x",
                        selected = settings.offscreenWebViewConcurrency == count,
                        onClick = { onUpdateSettings { it.copy(offscreenWebViewConcurrency = count) } }
                    )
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
        shape = RoundedCornerShape(16.dp),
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
                        KuroHairlineChip(
                            label = catLabel(preset),
                            selected = category.equals(preset, ignoreCase = true),
                            onClick = { category = preset }
                        )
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
        shape = RoundedCornerShape(16.dp),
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
                        KuroHairlineChip(
                            label = folderLabel(preset),
                            selected = sel,
                            onClick = { folder = preset }
                        )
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
        shape = RoundedCornerShape(16.dp),
        title = { Text(s.t("Mover $count marcador(es) a carpeta", "Move $count bookmark(s) to folder"), color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    presets.forEach { preset ->
                        val sel = folder.equals(preset, ignoreCase = true)
                        KuroHairlineChip(
                            label = folderLabel(preset),
                            selected = sel,
                            onClick = { folder = preset }
                        )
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
        shape = RoundedCornerShape(16.dp),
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
                        } + " · $detectedExtBadge",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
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
                        KuroHairlineChip(
                            label = destLabel(dest),
                            selected = selected,
                            onClick = { if (!isDownloading) destination = dest },
                            modifier = Modifier.testTag("web_dl_dest_${dest.id}")
                        )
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
                                    .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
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

private data class PendingAutoImgLaunch(
    val selectedItems: List<InteractiveSelectedImageItem>,
    val title: String,
    val cbzName: String,
    val originalGalleryUrl: String
)

@Composable
private fun AutoWebImgDownloadOptionsDialog(
    title: String,
    count: Int,
    onDismiss: () -> Unit,
    onStart: (destination: ExternalDownloadDestination, saveSeparate: Boolean, startInBackground: Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var destination by remember { mutableStateOf(ExternalDownloadDestination.APP_ONLY) }
    var saveSeparate by remember { mutableStateOf(false) }
    var startInBackground by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = s.t("Descargar imágenes ($count)", "Download images ($count)"),
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = s.t("¿Dónde guardar?", "Where to save?"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textSecondary
                    )
                    listOf(
                        ExternalDownloadDestination.APP_ONLY to s.t("Solo en Kuro", "Kuro only"),
                        ExternalDownloadDestination.DEVICE_ONLY to s.t("Solo en dispositivo", "Device only"),
                        ExternalDownloadDestination.APP_AND_DEVICE to s.t("Ambas (Kuro y dispositivo)", "Both (Kuro & device)")
                    ).forEach { (opt, label) ->
                        val selected = destination == opt
                        Surface(
                            color = if (selected) kuro.accentSubtle else kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (selected) 1.dp else 0.75.dp,
                                    color = if (selected) kuro.accent else kuro.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { destination = opt }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(selectedColor = kuro.accent)
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = kuro.textPrimary
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = s.t("¿Cómo guardar?", "How to save?"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            false to s.t("Juntas (.cbz)", "Combined (.cbz)"),
                            true to s.t("Por separado", "Separate")
                        ).forEach { (sep, label) ->
                            val selected = saveSeparate == sep
                            Surface(
                                color = if (selected) kuro.accentSubtle else kuro.bgElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = if (selected) 1.dp else 0.75.dp,
                                        color = if (selected) kuro.accent else kuro.border,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        saveSeparate = sep
                                        if (sep && destination == ExternalDownloadDestination.APP_ONLY) {
                                            destination = ExternalDownloadDestination.DEVICE_ONLY
                                        }
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) kuro.accent else kuro.textPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (saveSeparate) {
                        Text(
                            text = if (destination == ExternalDownloadDestination.APP_ONLY) {
                                s.t("En Kuro se agrupa como CBZ. Elige Dispositivo o Ambas para guardar cada imagen suelta en Pictures/Kuro.", "Kuro stores them as CBZ. Pick Device or Both to save each loose image to Pictures/Kuro.")
                            } else {
                                s.t("Cada imagen se guardará por separado en Pictures/Kuro/.", "Each image will be saved separately in Pictures/Kuro/.")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }

                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                        .clickable { startInBackground = !startInBackground }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Checkbox(
                            checked = startInBackground,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                        )
                        Text(
                            text = s.t("Iniciar en segundo plano", "Start in background"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = kuro.textPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStart(destination, saveSeparate, startInBackground) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = kuro.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(s.t("Descargar ($count)", "Download ($count)"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.t("Cancelar", "Cancel"), color = kuro.textMuted)
            }
        }
    )
}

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
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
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
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = kuro.accent,
                        modifier = Modifier.size(22.dp)
                    )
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
                                text = if (state.session?.saveSeparate == true) {
                                    s.t("Guardar (${state.doneCount})", "Save (${state.doneCount})")
                                } else {
                                    s.t("Crear CBZ (${state.doneCount})", "Build CBZ (${state.doneCount})")
                                },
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
                                if (state.session?.saveSeparate == true) {
                                    s.t("Guardar", "Save")
                                } else {
                                    s.t("Crear CBZ", "Build CBZ")
                                }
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
            shape = RoundedCornerShape(10.dp),
            shadowElevation = 6.dp,
            modifier = modifier
                .padding(end = 12.dp, bottom = 84.dp)
                .border(0.75.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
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
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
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
