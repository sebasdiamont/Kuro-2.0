package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Message
import android.os.SystemClock
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.Toast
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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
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
import com.example.data.model.WebHistoryItem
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
import com.example.data.web.InteractiveImageSelectionState
import com.example.data.web.InteractiveSelectionChapter
import com.example.data.web.KuroWebTranslatorBridge
import com.example.data.web.SniffedVideoStream
import com.example.data.web.WebBlobChunkAssembler
import com.example.data.web.WebInteractiveImageSelector
import com.example.data.web.WebNovelExtractor
import com.example.data.web.WebPageVideoScanner
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.KuroStrings
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.isKuroEnglish
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
    private val sniffedImagesByTab = ConcurrentHashMap<String, MutableList<String>>()
    var onBlobDownloadCaptured: ((file: File, filename: String, mimeType: String?) -> Unit)? = null
    var onBlobDownloadError: ((String) -> Unit)? = null
    var onManualBlobImagesResolved: ((String) -> Unit)? = null
    var onManualExtractionProgress: ((done: Int, total: Int) -> Unit)? = null
    var onInteractiveToggleImage: ((String) -> Unit)? = null
    var onInteractiveSelectAll: ((String) -> Unit)? = null
    var onInteractiveDeselectAll: (() -> Unit)? = null
    var onInteractiveDetectedCount: ((Int) -> Unit)? = null
    var onInteractiveAssetsPrepared: ((String) -> Unit)? = null
    var onLongPressLink: ((url: String, type: Int) -> Unit)? = null
    var onLongPressLinkDetails: ((url: String, text: String, imgUrl: String, type: Int) -> Unit)? = null

    fun recordSniffedImage(tabId: String, imageUrl: String) {
        if (!imageUrl.startsWith("http", ignoreCase = true)) return
        val list = sniffedImagesByTab.getOrPut(tabId) {
            Collections.synchronizedList(mutableListOf())
        }
        synchronized(list) {
            if (!list.contains(imageUrl)) {
                if (list.size >= 180) list.removeAt(0)
                list.add(imageUrl)
            }
        }
    }

    fun clearSniffedImages(tabId: String) {
        sniffedImagesByTab[tabId]?.clear()
    }

    fun getSniffedImages(tabId: String): List<String> {
        val list = sniffedImagesByTab[tabId] ?: return emptyList()
        return synchronized(list) { list.toList() }
    }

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
    var pilotChapterPlusOneText by remember { mutableStateOf<String?>(null) }
    var pilotPageStartedSeq by remember { mutableIntStateOf(0) }
    var pilotPageFinishedSeq by remember { mutableIntStateOf(0) }
    var pilotLastFinishedUrl by remember { mutableStateOf("") }
    val autoPilotActiveState by rememberUpdatedState(autoPilotState.isActive && !autoPilotState.isPaused)

    // Kuro Web UI menus & sheets
    var showTabSwitcherSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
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

                // 1. Materialize any canvas:// or blob: items via live WebView before downloading
                val specialKeys = refreshedChapters.flatMap { it.items }
                    .filter {
                        it.isCanvasDataUri ||
                            it.url.startsWith("canvas://", ignoreCase = true) ||
                            it.url.startsWith("blob:", ignoreCase = true) ||
                            it.highResUrl?.startsWith("blob:", ignoreCase = true) == true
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
                    val needsInvisibleResolution = ch.images.any { img ->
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
                }
                throw ce
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    interactiveSelection = interactiveSelectionLatest.copy(
                        isPreparingDownload = false,
                        prepareStatusText = null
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

    LaunchedEffect(currentUrl) {
        if (currentUrl == null && interactiveSelectionLatest.isActive) {
            closeInteractiveSelection(cleanWebView = true)
        }
    }

    LaunchedEffect(activeWebTabId) {
        if (interactiveSelectionLatest.isActive || interactivePrepareJob != null) {
            interactivePrepareJob?.cancel()
            interactivePrepareJob = null
            interactiveSelectionMinimized = false
            interactiveSelection = InteractiveImageSelectionState()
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
                } else if (reqUrl.startsWith("http", ignoreCase = true) &&
                    (request.requestHeaders?.get("Sec-Fetch-Dest").equals("image", ignoreCase = true) ||
                        Regex("""\.(?:jpe?g|png|webp|avif|bmp)(?:\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(reqUrl))
                ) {
                    webHolder.recordSniffedImage(activeWebTabId, reqUrl)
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
                webHolder.clearSniffedImages(activeWebTabId)
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                    if (!autoPilotActiveState) {
                        updateTabMetaState(null, url, null, null, null)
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
                val cachedFavPath = resolveCachedFaviconFile(context, url)?.absolutePath
                if (!autoPilotActiveState) {
                    updateTabMetaState(resolvedTitle, url, null, null, cachedFavPath)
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

                if (isInteractiveSelectionActive && !autoPilotActiveState && url != null && url != "about:blank" && blockedMainHost == null) {
                    view?.postDelayed({
                        val latest = interactiveSelectionLatest
                        if (latest.isActive && !latest.isPreparingDownload && !isCreatingWebMangaLatest && !interactiveSelectionMinimizedLatest) {
                            syncInteractiveSelectionToWebView(latest, activateIfNeeded = true)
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
                val pageUrlNow = view?.url ?: activeLoadedUrlState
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
                val hitResult = view?.hitTestResult
                val hitType = hitResult?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                val hitExtra = hitResult?.extra.orEmpty()
                if (hitExtra.isNotBlank() && (hitExtra.startsWith("http://", true) || hitExtra.startsWith("https://", true))) {
                    view?.loadUrl(hitExtra)
                    return true
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                if (transport != null && view != null) {
                    transport.webView = view
                    resultMsg?.sendToTarget()
                    return true
                }
                // Block automated background popups immediately
                if (blockPopupsState && !isUserGesture) {
                    onIncrementBlocked()
                    return false
                }
                val sourceUrl = activeLoadedUrlState
                val sourceHost = AdGuardDnsBlocker.extractHost(sourceUrl).orEmpty()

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
                if (transport != null && resultMsg != null) {
                    transport.webView = popup
                    resultMsg.sendToTarget()
                    return true
                }
                return false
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
            webView.evaluateJavascript("window.__kuroSelectMode && window.__kuroSelectMode.destroy();", null)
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

    BackHandler(enabled = currentUrl != null && !interactiveSelection.isActive) {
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
        // 1. Barra Superior: Navegación General (Google por defecto, independiente del Explorador de Lectura)
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(kuro.bgInput)
                            .border(
                                width = if (isOmniboxFocused || blockedMainHost != null) 1.4.dp else 1.dp,
                                color = when {
                                    blockedMainHost != null -> kuro.danger.copy(alpha = 0.75f)
                                    isOmniboxFocused -> kuro.accent
                                    settings.webTranslationEnabled -> kuro.accent.copy(alpha = 0.65f)
                                    else -> kuro.accent.copy(alpha = 0.34f)
                                },
                                shape = RoundedCornerShape(16.dp)
                            )
                            .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                blockedMainHost != null -> Icons.Default.GppBad
                                currentUrl != null && activeLoadedUrl.startsWith("https://") && !isOmniboxFocused -> Icons.Default.Lock
                                currentUrl != null && !isOmniboxFocused -> Icons.Default.Public
                                else -> Icons.Default.Search
                            },
                            contentDescription = s.t("Búsqueda general o estado de seguridad", "Search or security status"),
                            tint = when {
                                blockedMainHost != null -> kuro.danger
                                currentUrl != null && activeLoadedUrl.startsWith("https://") && !isOmniboxFocused -> kuro.success
                                else -> kuro.accent
                            },
                            modifier = Modifier.size(18.dp)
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
                        if (omniboxText.isNotEmpty() && (isOmniboxFocused || currentUrl == null)) {
                            IconButton(
                                onClick = { omniboxText = "" },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = s.t("Limpiar barra", "Clear address bar"),
                                    tint = kuro.textMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        if (omniboxText.isNotBlank() && isOmniboxFocused) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.accent)
                                    .clickable { submitInput(omniboxText) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (s.isEnglish) "Go" else "Ir",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        // Right-side Protection & Security Indicator (always visible)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        blockedMainHost != null -> kuro.danger.copy(alpha = 0.16f)
                                        settings.adGuardDnsEnabled -> kuro.success.copy(alpha = 0.14f)
                                        else -> kuro.bgElevated
                                    }
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = when {
                                        blockedMainHost != null -> kuro.danger.copy(alpha = 0.45f)
                                        settings.adGuardDnsEnabled -> kuro.success.copy(alpha = 0.35f)
                                        else -> kuro.border
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { showToolsSheet = true }
                                .padding(horizontal = 7.dp, vertical = 5.dp)
                                .testTag("web_top_security_indicator")
                        ) {
                            Icon(
                                imageVector = when {
                                    blockedMainHost != null -> Icons.Default.GppBad
                                    settings.adGuardDnsEnabled -> Icons.Default.GppGood
                                    else -> Icons.Default.Shield
                                },
                                contentDescription = if (settings.adGuardDnsEnabled) {
                                    s.t("Protección AdGuard activa", "AdGuard protection active")
                                } else {
                                    s.t("Protección desactivada", "Protection disabled")
                                },
                                tint = when {
                                    blockedMainHost != null -> kuro.danger
                                    settings.adGuardDnsEnabled -> kuro.success
                                    else -> kuro.textMuted
                                },
                                modifier = Modifier.size(14.dp)
                            )
                            if (settings.adGuardDnsEnabled && adGuardBlockedCount > 0) {
                                Text(
                                    text = "$adGuardBlockedCount",
                                    fontFamily = KuroMonoFont,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.success,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (currentUrl != null) {
                        IconButton(
                            onClick = { if (isPageLoading) webView.stopLoading() else webView.reload() },
                            modifier = Modifier
                                .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(kuro.bgElevated)
                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                .testTag("web_reload_stop_button")
                        ) {
                            Icon(
                                imageVector = if (isPageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = if (isPageLoading) s.t("Detener carga", "Stop loading") else s.t("Recargar página", "Reload page"),
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = kuro.border, thickness = 0.8.dp)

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

        // Main Content: Kuro Browser Home Portal OR Live Multi-Tab WebView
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
                onOpenUrl = { submitInput(it) },
                onUpdateSettings = onUpdateSettings,
                onToggleAdGuard = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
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
                        onDownload = { triggerInteractiveSelectionDownload() },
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

                // Compact Draggable Floating Capture Action Pill (hidden during visible interactive selection HUD)
                if (!interactiveSelection.isActive || interactiveSelectionMinimized) {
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

        // 4. Barra Inferior Durante la Navegación (Atrás, Adelante, Inicio, Pestañas, Herramientas)
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = kuro.border, thickness = 0.8.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                ) {
                    val backEnabled = currentUrl != null
                    BottomNavActionItem(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = if (s.isEnglish) "Back" else "Atrás",
                        enabled = backEnabled,
                        highlighted = false,
                        onClick = {
                            if (webView.canGoBack()) webView.goBack() else onOpenUrl(null)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_bottom_back_button")
                    )

                    val forwardEnabled = currentUrl != null && canGoForward
                    BottomNavActionItem(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        label = if (s.isEnglish) "Forward" else "Adelante",
                        enabled = forwardEnabled,
                        highlighted = false,
                        onClick = { webView.goForward() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_bottom_forward_button")
                    )

                    val isAtHome = currentUrl == null ||
                        (settings.webHomepageMode == "custom" &&
                            activeLoadedUrl.equals(settings.webHomepageUrl.trim(), ignoreCase = true))
                    BottomNavActionItem(
                        icon = Icons.Default.Home,
                        label = if (s.isEnglish) "Home" else "Inicio",
                        enabled = true,
                        highlighted = isAtHome,
                        onClick = {
                            if (settings.webHomepageMode == "custom" && settings.webHomepageUrl.isNotBlank()) {
                                val target = resolveUrlOrSearch(settings.webHomepageUrl, settings.webSearchEngine)
                                if (target != null && currentUrl != target) {
                                    blockedMainHost = null
                                    allowOnceHost = null
                                    onOpenUrl(target)
                                    if (webView.url != target) webView.loadUrl(target)
                                } else {
                                    onOpenUrl(null)
                                }
                            } else {
                                onOpenUrl(null)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_home_button")
                    )

                    // Pestañas abiertas con contador
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showTabSwitcherSheet = true }
                            .padding(vertical = 4.dp)
                            .testTag("web_tab_switcher_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(kuro.accentSubtle)
                                .border(1.4.dp, kuro.accent, RoundedCornerShape(6.dp))
                        ) {
                            Text(
                                text = "${webTabs.size}",
                                fontFamily = KuroMonoFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (s.isEnglish) "Tabs" else "Pestañas",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Menú de herramientas
                    BottomNavActionItem(
                        icon = Icons.Default.Tune,
                        label = if (s.isEnglish) "Tools" else "Menú",
                        enabled = true,
                        highlighted = showToolsSheet || showBrowserSettingsSheet,
                        badgeCount = activeBackgroundTasksCount,
                        onClick = { showToolsSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_chrome_overflow_button")
                    )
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
    onOpenUrl: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleAdGuard: (Boolean) -> Unit,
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

    var historyExpanded by remember { mutableStateOf(false) }
    var selectedQuickCategory by remember { mutableStateOf("Todas") }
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

    val coreFolders = remember { listOf("Manga", "Novelas", "Archivo", "Buscadores", "General") }
    val bookmarkFolders = remember(settings.webBookmarks) {
        val existing = settings.webBookmarks.map { it.folder.ifBlank { "General" } }.distinct()
        listOf("Todas") + (coreFolders + existing.filter { f -> coreFolders.none { it.equals(f, ignoreCase = true) } }.sorted())
    }
    val filteredBookmarks = remember(settings.webBookmarks, selectedBookmarkFolder) {
        if (selectedBookmarkFolder == "Todas") settings.webBookmarks
        else settings.webBookmarks.filter { it.folder.ifBlank { "General" }.equals(selectedBookmarkFolder, ignoreCase = true) }
    }

    val quickCategories = remember(settings.savedWebPages) {
        listOf("Todas") + settings.savedWebPages.map { it.category.ifBlank { "General" } }.distinct().sorted()
    }
    val filteredSavedPages = remember(settings.savedWebPages, selectedQuickCategory) {
        if (selectedQuickCategory == "Todas") settings.savedWebPages
        else settings.savedWebPages.filter { it.category.ifBlank { "General" }.equals(selectedQuickCategory, ignoreCase = true) }
    }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    Box(contentAlignment = Alignment.TopCenter, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize()
        ) {
            // B. Explorador Web de Lectura (Compacto e independiente de la barra superior)
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.32f), RoundedCornerShape(18.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .background(Brush.linearGradient(listOf(kuro.accent.copy(alpha = 0.10f), Color.Transparent)))
                            .padding(14.dp)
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
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.accentSubtle)
                            ) {
                                Icon(Icons.Default.TravelExplore, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.webStartTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = s.webStartSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onOpenBrowserSettings,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = s.t("Configuración del navegador", "Browser settings"),
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Controles de protección y procesos + acciones de lectura directa
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.14f) else kuro.bgElevated)
                                    .border(1.dp, if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.50f) else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onToggleAdGuard(!settings.adGuardDnsEnabled) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(
                                        Icons.Default.Shield,
                                        null,
                                        tint = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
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
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (activeBackgroundTasksCount > 0) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (activeBackgroundTasksCount > 0) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onOpenBackgroundTasks() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("portal_background_tasks_chip")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(
                                        Icons.Default.CloudDownload,
                                        null,
                                        tint = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (activeBackgroundTasksCount > 0) s.t("Procesos ($activeBackgroundTasksCount)", "Tasks ($activeBackgroundTasksCount)") else s.t("Procesos", "Tasks"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (activeBackgroundTasksCount > 0) kuro.accent else kuro.textSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        // Herramientas de lectura directa: Manga por URL y Novela por URL
                        val prefillUrl = ""
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                                Button(
                                    onClick = { onOpenAutoMangaPipeline(prefillUrl) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("portal_auto_manga_pipeline_button")
                                ) {
                                    Icon(Icons.Default.Collections, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = s.t("Manga por URL", "Manga by URL"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenAutoNovelPipeline(prefillUrl) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("portal_auto_novel_pipeline_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.infoAccent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = s.t("Novela por URL", "Novel by URL"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Reanudar manga manual si hay capítulos capturados en espera
            if (stagedWebChaptersCount > 0) {
                item {
                    Surface(
                        color = kuro.accentSubtle.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.2.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                            .testTag("portal_resume_manual_manga_card")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.accent)
                                ) {
                                    Icon(Icons.Default.Collections, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = s.t(
                                            "Manga manual guardado: ${stagedMangaTitle.ifBlank { "Sin título" }}",
                                            "Saved manual manga: ${stagedMangaTitle.ifBlank { "Untitled" }}"
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = s.t(
                                            "$stagedWebChaptersCount capítulo(s) · $stagedWebPagesCount páginas listas",
                                            "$stagedWebChaptersCount chapter(s) · $stagedWebPagesCount pages ready"
                                        ),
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
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .testTag("portal_discard_manual_manga_btn")
                                ) {
                                    Text(s.t("Descartar", "Discard"), color = kuro.danger, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = onOpenStagedMangaReview,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .testTag("portal_resume_manual_manga_btn")
                                ) {
                                    Text(s.t("Reanudar / Guardar", "Resume / Save"), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            // C. Marcadores y favoritos (Compacto, carpetas preservadas, 3 puntos, selección múltiple, contraíble)
            item {
                CollapsibleWebSectionCard(
                    title = s.t("Marcadores y favoritos (${settings.webBookmarks.size})", "Bookmarks & favorites (${settings.webBookmarks.size})"),
                    subtitle = if (selectedBookmarkFolder == "Todas") s.t("Carpetas y acceso compacto", "Folders & compact access") else s.t("Carpeta: ${folderLabel(selectedBookmarkFolder)}", "Folder: ${folderLabel(selectedBookmarkFolder)}"),
                    icon = Icons.Default.Star,
                    expanded = settings.webBookmarksExpanded,
                    onToggle = {
                        onUpdateSettings { it.copy(webBookmarksExpanded = !it.webBookmarksExpanded) }
                    },
                    headerAction = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (!settings.webBookmarksExpanded) {
                                        onUpdateSettings { it.copy(webBookmarksExpanded = true) }
                                    }
                                    bookmarkSelectionMode = !bookmarkSelectionMode
                                    if (!bookmarkSelectionMode) selectedBookmarkIds = emptySet()
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("web_bookmarks_multiselect_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Checklist,
                                    contentDescription = s.t("Selección múltiple", "Multi-select"),
                                    tint = if (bookmarkSelectionMode) kuro.accent else kuro.textSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { showAddBookmark = true },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("web_add_bookmark_button")
                            ) {
                                Icon(Icons.Default.Add, s.t("Añadir marcador", "Add bookmark"), tint = kuro.accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    },
                    modifier = Modifier.testTag("web_section_bookmarks")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Carpetas (Todas, Manga, Novelas, Archivo, Buscadores, General + personalizadas)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            bookmarkFolders.forEach { folder ->
                                val sel = selectedBookmarkFolder.equals(folder, ignoreCase = true)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                        .clickable { selectedBookmarkFolder = folder }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (folder != "Todas") {
                                            Icon(Icons.Default.Folder, null, tint = if (sel) kuro.accent else kuro.textMuted, modifier = Modifier.size(12.dp))
                                        }
                                        Text(
                                            text = folderLabel(folder),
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

                        // Barra de acciones en selección múltiple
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
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${selectedBookmarkIds.size}/${filteredBookmarks.size}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelMedium,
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
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Default.SelectAll, s.t("Seleccionar todos", "Select all"), tint = kuro.textPrimary, modifier = Modifier.size(19.dp))
                                        }
                                        IconButton(
                                            enabled = selectedBookmarkIds.isNotEmpty(),
                                            onClick = { showMoveBookmarkFolderDialog = true },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Default.DriveFileMove, s.t("Mover a carpeta", "Move to folder"), tint = kuro.accent, modifier = Modifier.size(19.dp))
                                        }
                                        val deletableCount = selectedBookmarkIds.count { !isProtectedDefaultBookmark(it) }
                                        IconButton(
                                            enabled = deletableCount > 0,
                                            onClick = { showBatchDeleteBookmarksConfirm = true },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                s.t("Eliminar seleccionados", "Delete selected"),
                                                tint = if (deletableCount > 0) kuro.danger else kuro.textMuted,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                bookmarkSelectionMode = false
                                                selectedBookmarkIds = emptySet()
                                            },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Default.Close, s.t("Cerrar selección", "Close selection"), tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredBookmarks.isEmpty()) {
                            Text(
                                text = s.t(
                                    "No hay marcadores en la carpeta \"$selectedBookmarkFolder\".",
                                    "No bookmarks in folder \"${folderLabel(selectedBookmarkFolder)}\"."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val columns = if (settings.webCompactBookmarks && maxWidth >= 460.dp) 2 else 1
                                val rows = remember(filteredBookmarks, columns) {
                                    filteredBookmarks.chunked(columns)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    rows.forEach { rowItems ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            rowItems.forEach { bm ->
                                                val isSelected = bm.id in selectedBookmarkIds
                                                val isProtected = isProtectedDefaultBookmark(bm.id)
                                                var menuOpen by remember(bm.id) { mutableStateOf(false) }

                                                Surface(
                                                    color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.35f) else kuro.bgElevated,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .border(
                                                            width = if (isSelected) 1.4.dp else 1.dp,
                                                            color = if (isSelected) kuro.accent else kuro.border,
                                                            shape = RoundedCornerShape(12.dp)
                                                        )
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .combinedClickable(
                                                            onClick = {
                                                                if (bookmarkSelectionMode) {
                                                                    selectedBookmarkIds = if (isSelected) selectedBookmarkIds - bm.id else selectedBookmarkIds + bm.id
                                                                } else {
                                                                    onOpenUrl(bm.url)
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
                                                        modifier = Modifier.padding(
                                                            start = 10.dp,
                                                            end = 2.dp,
                                                            top = if (settings.webCompactBookmarks) 6.dp else 9.dp,
                                                            bottom = if (settings.webCompactBookmarks) 6.dp else 9.dp
                                                        )
                                                    ) {
                                                        if (bookmarkSelectionMode) {
                                                            Box(
                                                                contentAlignment = Alignment.Center,
                                                                modifier = Modifier
                                                                    .size(32.dp)
                                                                    .clip(RoundedCornerShape(9.dp))
                                                                    .background(kuro.accentSubtle)
                                                            ) {
                                                                Icon(
                                                                    imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                                    contentDescription = null,
                                                                    tint = kuro.accent,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        } else {
                                                            SiteFaviconAvatar(
                                                                url = bm.url,
                                                                faviconPath = null,
                                                                showFavicons = settings.webShowFavicons,
                                                                fallbackIcon = if (isProtected) Icons.Default.Star else Icons.Default.Public,
                                                                tint = kuro.accent,
                                                                containerColor = kuro.accentSubtle,
                                                                size = 32.dp
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                            Text(
                                                                text = bm.title,
                                                                style = MaterialTheme.typography.labelLarge,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = kuro.textPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                            ) {
                                                                Text(
                                                                    text = bm.url.removePrefix("https://").removePrefix("http://").substringBefore('/'),
                                                                    fontFamily = KuroMonoFont,
                                                                    fontSize = 11.sp,
                                                                    color = kuro.textMuted,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f, fill = false)
                                                                )
                                                                if (selectedBookmarkFolder == "Todas") {
                                                                    Text(
                                                                        text = "· ${folderLabel(bm.folder.ifBlank { "General" })}",
                                                                        fontSize = 10.sp,
                                                                        color = kuro.accentSecondary,
                                                                        maxLines = 1,
                                                                        softWrap = false
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        if (!bookmarkSelectionMode) {
                                                            Box {
                                                                IconButton(
                                                                    onClick = { menuOpen = true },
                                                                    modifier = Modifier
                                                                        .size(40.dp)
                                                                        .testTag("web_bookmark_menu_${bm.id}")
                                                                ) {
                                                                    Icon(
                                                                        Icons.Default.MoreVert,
                                                                        s.t("Opciones de ${bm.title}", "Options for ${bm.title}"),
                                                                        tint = kuro.textMuted,
                                                                        modifier = Modifier.size(18.dp)
                                                                    )
                                                                }
                                                                DropdownMenu(
                                                                    expanded = menuOpen,
                                                                    onDismissRequest = { menuOpen = false },
                                                                    containerColor = kuro.bgCard
                                                                ) {
                                                                    DropdownMenuItem(
                                                                        text = { Text(s.t("Abrir", "Open"), color = kuro.textPrimary) },
                                                                        leadingIcon = { Icon(Icons.Default.OpenInBrowser, null, tint = kuro.accent) },
                                                                        onClick = { menuOpen = false; onOpenUrl(bm.url) }
                                                                    )
                                                                    DropdownMenuItem(
                                                                        text = { Text(s.t("Editar", "Edit"), color = kuro.textPrimary) },
                                                                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.textSecondary) },
                                                                        onClick = { menuOpen = false; editingBookmark = bm }
                                                                    )
                                                                    DropdownMenuItem(
                                                                        text = { Text(s.t("Mover a carpeta", "Move to folder"), color = kuro.textPrimary) },
                                                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accentSecondary) },
                                                                        onClick = { menuOpen = false; singleMoveBookmarkTarget = bm }
                                                                    )
                                                                    if (!isProtected) {
                                                                        DropdownMenuItem(
                                                                            text = { Text(s.deleteWord, color = kuro.danger) },
                                                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                                                            onClick = {
                                                                                menuOpen = false
                                                                                deleteBookmarkTarget = bm
                                                                            }
                                                                        )
                                                                    } else {
                                                                        DropdownMenuItem(
                                                                            enabled = false,
                                                                            text = { Text(s.t("Predeterminado protegido", "Protected default"), color = kuro.textMuted) },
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
                                            if (columns == 2 && rowItems.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // D. Accesos rápidos (Añadir, editar, eliminar y reorganizar páginas favoritas)
            if (settings.webShowQuickAccess) {
                item {
                    CollapsibleWebSectionCard(
                        title = s.t("Accesos rápidos (${settings.savedWebPages.size})", "Quick access (${settings.savedWebPages.size})"),
                        subtitle = s.t("Añade, edita, elimina o reordena tus páginas favoritas", "Add, edit, delete, or reorder your favorite pages"),
                        icon = Icons.Default.Bookmark,
                        expanded = settings.webQuickAccessExpanded,
                        onToggle = {
                            onUpdateSettings { it.copy(webQuickAccessExpanded = !it.webQuickAccessExpanded) }
                        },
                        headerAction = {
                            IconButton(
                                onClick = { showCreateSavedPage = true },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("web_add_saved_page_button")
                            ) {
                                Icon(Icons.Default.Add, s.t("Añadir acceso rápido", "Add quick access"), tint = kuro.accent, modifier = Modifier.size(20.dp))
                            }
                        },
                        modifier = Modifier.testTag("web_section_saved_pages")
                    ) {
                        if (settings.savedWebPages.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgElevated)
                                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                    .clickable { showCreateSavedPage = true }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = s.t("Sin accesos rápidos todavía", "No quick access links yet"),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = s.t("Guarda tus sitios favoritos para entrar con un toque y ordenarlos.", "Save your favorite sites for one-tap access and easy sorting."),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = s.t("+ Añadir", "+ Add"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (quickCategories.size > 2) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        quickCategories.forEach { cat ->
                                            val sel = selectedQuickCategory.equals(cat, ignoreCase = true)
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .heightIn(min = 34.dp)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                                    .clickable { selectedQuickCategory = cat }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = folderLabel(cat),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (sel) kuro.accent else kuro.textSecondary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }

                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                    val columns = if (maxWidth >= 460.dp) 2 else 1
                                    val indexedPages = filteredSavedPages.mapIndexed { idx, p -> idx to p }
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        indexedPages.chunked(columns).forEach { rowPairs ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                rowPairs.forEach { (idx, page) ->
                                                    var pageMenuOpen by remember(page.id) { mutableStateOf(false) }
                                                    Surface(
                                                        color = kuro.bgElevated,
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .clickable { onOpenUrl(page.url) }
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp)
                                                        ) {
                                                            SiteFaviconAvatar(
                                                                url = page.url,
                                                                faviconPath = null,
                                                                showFavicons = settings.webShowFavicons,
                                                                fallbackIcon = Icons.Default.Bookmark,
                                                                tint = kuro.accentSecondary,
                                                                containerColor = kuro.accentSubtle,
                                                                size = 32.dp
                                                            )
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                                    Text(
                                                                        text = page.title,
                                                                        style = MaterialTheme.typography.labelLarge,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = kuro.textPrimary,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                        modifier = Modifier.weight(1f, fill = false)
                                                                    )
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .clip(RoundedCornerShape(5.dp))
                                                                            .background(kuro.accentSubtle)
                                                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                                                    ) {
                                                                        Text(
                                                                            text = folderLabel(page.category.ifBlank { "General" }),
                                                                            fontSize = 10.sp,
                                                                            color = kuro.accent,
                                                                            maxLines = 1,
                                                                            softWrap = false
                                                                        )
                                                                    }
                                                                }
                                                                Text(
                                                                    text = page.url.removePrefix("https://").removePrefix("http://"),
                                                                    fontFamily = KuroMonoFont,
                                                                    fontSize = 11.sp,
                                                                    color = kuro.textMuted,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                            Box {
                                                                IconButton(
                                                                    onClick = { pageMenuOpen = true },
                                                                    modifier = Modifier.size(40.dp)
                                                                ) {
                                                                    Icon(Icons.Default.MoreVert, s.t("Opciones de acceso rápido", "Quick access options"), tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                                                }
                                                                DropdownMenu(
                                                                    expanded = pageMenuOpen,
                                                                    onDismissRequest = { pageMenuOpen = false },
                                                                    containerColor = kuro.bgCard
                                                                ) {
                                                                    DropdownMenuItem(
                                                                        text = { Text(s.t("Abrir", "Open"), color = kuro.textPrimary) },
                                                                        leadingIcon = { Icon(Icons.Default.OpenInBrowser, null, tint = kuro.accent) },
                                                                        onClick = { pageMenuOpen = false; onOpenUrl(page.url) }
                                                                    )
                                                                    if (selectedQuickCategory == "Todas" && idx > 0) {
                                                                        DropdownMenuItem(
                                                                            text = { Text(s.t("Mover antes", "Move earlier"), color = kuro.textPrimary) },
                                                                            leadingIcon = { Icon(Icons.Default.ArrowUpward, null, tint = kuro.textSecondary) },
                                                                            onClick = { pageMenuOpen = false; onMoveSavedPage(page.id, -1) }
                                                                        )
                                                                    }
                                                                    if (selectedQuickCategory == "Todas" && idx < filteredSavedPages.lastIndex) {
                                                                        DropdownMenuItem(
                                                                            text = { Text(s.t("Mover después", "Move later"), color = kuro.textPrimary) },
                                                                            leadingIcon = { Icon(Icons.Default.ArrowDownward, null, tint = kuro.textSecondary) },
                                                                            onClick = { pageMenuOpen = false; onMoveSavedPage(page.id, 1) }
                                                                        )
                                                                    }
                                                                    DropdownMenuItem(
                                                                        text = { Text(s.t("Editar", "Edit"), color = kuro.textPrimary) },
                                                                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.accentSecondary) },
                                                                        onClick = { pageMenuOpen = false; editingSavedPage = page }
                                                                    )
                                                                    DropdownMenuItem(
                                                                        text = { Text(s.deleteWord, color = kuro.danger) },
                                                                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger) },
                                                                        onClick = { pageMenuOpen = false; deleteSavedPageTarget = page }
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                if (columns == 2 && rowPairs.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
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

            // E. Historial reciente (Contraíble)
            item {
                CollapsibleWebSectionCard(
                    title = s.t("Historial (${settings.webHistory.size})", "History (${settings.webHistory.size})"),
                    subtitle = s.t("Páginas visitadas recientemente", "Recently visited pages"),
                    icon = Icons.Default.History,
                    expanded = historyExpanded,
                    onToggle = { historyExpanded = !historyExpanded },
                    headerAction = {
                        if (settings.webHistory.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearHistoryConfirm = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .testTag("web_clear_history_button")
                            ) {
                                Text(s.t("Borrar todo", "Clear all"), style = MaterialTheme.typography.labelSmall, color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                        }
                    },
                    modifier = Modifier.testTag("web_section_history")
                ) {
                    if (settings.webHistory.isEmpty()) {
                        Text(s.t("Tu historial web está vacío.", "Your web history is empty."), style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            settings.webHistory.take(25).forEach { hItem ->
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(11.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(11.dp))
                                        .clip(RoundedCornerShape(11.dp))
                                        .clickable { onOpenUrl(hItem.url) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp)
                                    ) {
                                        SiteFaviconAvatar(
                                            url = hItem.url,
                                            faviconPath = null,
                                            showFavicons = settings.webShowFavicons,
                                            fallbackIcon = Icons.Default.History,
                                            tint = kuro.infoAccent,
                                            containerColor = kuro.infoAccent.copy(alpha = 0.14f),
                                            size = 28.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = hItem.title,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${dateFmt.format(Date(hItem.visitedAt))} · ${hItem.url}",
                                                fontFamily = KuroMonoFont,
                                                fontSize = 11.sp,
                                                color = kuro.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { deleteHistoryTarget = hItem.id to hItem.title }, modifier = Modifier.size(40.dp)) {
                                            Icon(Icons.Default.Close, s.t("Eliminar del historial", "Remove from history"), tint = kuro.textMuted, modifier = Modifier.size(17.dp))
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
            title = { Text(s.t("¿Eliminar marcador?", "Delete bookmark?"), color = kuro.textPrimary) },
            text = { Text(s.t("Se eliminará \"${bm.title}\" de tus marcadores web.", "\"${bm.title}\" will be removed from your web bookmarks."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveBookmarkById(bm.id)
                        selectedBookmarkIds = selectedBookmarkIds - bm.id
                        deleteBookmarkTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.deleteWord) }
            },
            dismissButton = {
                TextButton(onClick = { deleteBookmarkTarget = null }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }

    if (showBatchDeleteBookmarksConfirm) {
        val deletableCount = selectedBookmarkIds.count { !isProtectedDefaultBookmark(it) }
        AlertDialog(
            onDismissRequest = { showBatchDeleteBookmarksConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar $deletableCount marcador(es)?", "Delete $deletableCount bookmark(s)?"), color = kuro.textPrimary) },
            text = { Text(s.t("Los favoritos predeterminados protegidos permanecerán intactos.", "Protected default bookmarks will remain intact."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onBatchDeleteBookmarks(selectedBookmarkIds)
                        selectedBookmarkIds = emptySet()
                        bookmarkSelectionMode = false
                        showBatchDeleteBookmarksConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.deleteWord) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteBookmarksConfirm = false }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }

    deleteSavedPageTarget?.let { page ->
        AlertDialog(
            onDismissRequest = { deleteSavedPageTarget = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar acceso rápido?", "Delete quick access?"), color = kuro.textPrimary) },
            text = { Text(s.t("Se eliminará \"${page.title}\" de tus accesos rápidos.", "\"${page.title}\" will be removed from your quick access links."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSavedPage(page.id)
                        deleteSavedPageTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.deleteWord) }
            },
            dismissButton = {
                TextButton(onClick = { deleteSavedPageTarget = null }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Borrar todo el historial web?", "Clear all web history?"), color = kuro.textPrimary) },
            text = { Text(s.t("Esta acción vaciará el registro de páginas visitadas recientemente.", "This will clear the list of recently visited pages."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearHistoryConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Borrar todo", "Clear all")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }

    deleteHistoryTarget?.let { (historyId, historyTitle) ->
        AlertDialog(
            onDismissRequest = { deleteHistoryTarget = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar del historial?", "Remove from history?"), color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(s.t("Se quitará «$historyTitle» del historial web.", "\"$historyTitle\" will be removed from web history."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteHistoryItem(historyId)
                        deleteHistoryTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.deleteWord) }
            },
            dismissButton = {
                TextButton(onClick = { deleteHistoryTarget = null }) { Text(s.cancelWord, color = kuro.textMuted) }
            }
        )
    }
}

@Composable
private fun BottomNavActionItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    highlighted: Boolean,
    badgeCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val tint = when {
        !enabled -> kuro.textMuted.copy(alpha = 0.42f)
        highlighted -> kuro.accent
        else -> kuro.textSecondary
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) kuro.accentSubtle.copy(alpha = 0.55f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
            if (badgeCount > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = 6.dp, y = (-4).dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(kuro.accent)
                ) {
                    Text(
                        text = if (badgeCount > 9) "9+" else "$badgeCount",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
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
                            .clickable { onUpdateSettings { it.copy(webSearchEngine = id) } }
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

            // 4. Protección y AdGuard
            Text(s.t("Protección y AdGuard", "Protection & AdGuard"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.t("AdGuard DNS activo", "AdGuard DNS active"), style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    Text(s.t("Bloqueos en esta sesión: $adGuardBlockedCount", "Blocked this session: $adGuardBlockedCount"), style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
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
                    onClick = onResetBlocked,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.t("Reiniciar contador", "Reset counter"), color = kuro.textPrimary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onClearCookies,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.t("Borrar cookies/caché", "Clear cookies/cache"), color = kuro.danger, style = MaterialTheme.typography.labelSmall, maxLines = 1)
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
    val s = LocalKuroStrings.current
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
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        if (expanded) s.t("Contraer", "Collapse") else s.t("Desplegar", "Expand"),
                        tint = kuro.textSecondary
                    )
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
    onStartBackgroundDownload: ((url: String, referer: String, cookies: String, userAgent: String, filename: String, mimeType: String?, destination: ExternalDownloadDestination) -> Unit)? = null,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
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

    fun startDownload(targetDest: ExternalDownloadDestination) {
        if (isDownloading) return
        val remoteUrl = request.url?.trim().orEmpty()
        val hasPreCaptured = capturedFile?.let { it.exists() && it.length() > 0L } == true
        if (!hasPreCaptured && remoteUrl.isNotBlank() && onStartBackgroundDownload != null) {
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

            runCatching {
                var workingFile = capturedFile
                var finalName = DeviceDownloadExporter.sanitizeFilename(
                    filenameText.ifBlank { request.initialFilename },
                    fallback = "descarga_kuro"
                )
                var finalMime = resolvedMime

                if (workingFile == null || !workingFile.exists() || workingFile.length() == 0L) {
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
                        text = if (capturedFile != null) s.t("Archivo capturado (${formatSize(capturedFile!!.length())})", "Captured file (${formatSize(capturedFile!!.length())})")
                        else s.t("Descarga directa ilimitada", "Unlimited direct download"),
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
                                append(s.t("Descargando ", "Downloading "))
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
                    concurrency = 16,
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
