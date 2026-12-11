package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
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
import com.example.data.model.ExtractedWebImage
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedWebPage
import com.example.data.model.WebBookmark
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebNovelDraft
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.model.WebTabState
import com.example.data.model.isProtectedDefaultBookmark
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.InPageWebTranslator
import com.example.data.web.KuroWebTranslatorBridge
import com.example.data.web.WebNovelExtractor
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class PersistentKuroWebHolder(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val maxLiveTabs = 3
    private val tabPool = LinkedHashMap<String, WebView>(4, 0.75f, true)
    val activeTranslationCount = mutableIntStateOf(0)

    var webView: WebView = createConfiguredWebView()
        private set

    init {
        tabPool["tab_main"] = webView
    }

    fun getOrCreateWebViewForTab(tabId: String): WebView {
        val existing = tabPool[tabId]
        if (existing != null) {
            webView = existing
            return existing
        }
        val created = createConfiguredWebView()
        tabPool[tabId] = created
        webView = created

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
        val targetVis = if (visible) android.view.View.VISIBLE else android.view.View.GONE
        tabPool.values.forEach { wv ->
            val desired = if (wv === webView) targetVis else android.view.View.GONE
            if (wv.visibility != desired) {
                wv.visibility = desired
            }
        }
    }

    fun destroyAll() {
        tabPool.values.forEach { wv ->
            runCatching {
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
        }
        tabPool.clear()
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
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            val defaultUa = userAgentString.orEmpty()
            if (defaultUa.isNotBlank()) {
                userAgentString = defaultUa.replace("; wv)", ")").replace("; wv", "")
            }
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
        return wv
    }
}

fun createPersistentKuroWebHolder(
    context: Context,
    scope: CoroutineScope
): PersistentKuroWebHolder = PersistentKuroWebHolder(context, scope)

private val PAGE_IMAGE_SCANNER_JS = """
(function() {
  try {
    var results = [];
    var seen = {};
    function absUrl(u) {
      if (!u) return '';
      u = ('' + u).trim();
      if (!u || u.indexOf('javascript:') === 0) return '';
      if (u.indexOf('data:image/') === 0) return u;
      try { return new URL(u, window.location.href).href; } catch (e) { return u; }
    }
    function pickFromSrcset(ss) {
      if (!ss) return '';
      var parts = ss.split(',');
      var best = '';
      var bestW = -1;
      for (var i = 0; i < parts.length; i++) {
        var seg = parts[i].trim().split(/\s+/);
        if (!seg[0]) continue;
        var w = 0;
        if (seg[1]) w = parseFloat(seg[1]) || 0;
        if (w >= bestW) { bestW = w; best = seg[0]; }
      }
      return best;
    }
    function isDirectImageHref(h) {
      return /\.(jpe?g|png|webp|avif|gif|bmp)(\?|#|$)/i.test(h) || /\/(original|raw|full|download)\//i.test(h);
    }
    function isNoiseImage(u, w, h, el) {
      var low = (u || '').toLowerCase();
      if (!low) return true;
      if (low.indexOf('data:image/svg') === 0 || low.indexOf('.svg') !== -1) return true;
      if (/\/(favicon|apple-touch-icon|logo|avatar|banner-ad|ads|pixel|spacer|blank)\b/.test(low) && w < 180) return true;
      if ((w > 0 && w <= 4) || (h > 0 && h <= 4)) return true;
      if (el) {
        var cls = ((el.className || '') + ' ' + (el.id || '')).toLowerCase();
        if (/avatar|emoji|icon|logo|spinner|loader|ad-banner/.test(cls) && w < 200) return true;
      }
      return false;
    }
    function addItem(url, highResUrl, viewerPageUrl, w, h, alt, top, isCanvas, el) {
      var u = absUrl(url);
      if (!u || seen[u] || isNoiseImage(u, w, h, el)) return;
      var hr = absUrl(highResUrl);
      var vp = absUrl(viewerPageUrl);
      seen[u] = true;
      results.push({
        url: u,
        highResUrl: (hr && hr !== u) ? hr : '',
        viewerPageUrl: vp,
        w: Math.round(w || 0),
        h: Math.round(h || 0),
        alt: (alt || '').slice(0, 80),
        top: Math.round(top || 0),
        canvas: !!isCanvas
      });
    }
    var imgs = document.querySelectorAll('img');
    for (var i = 0; i < imgs.length; i++) {
      var el = imgs[i];
      var rect = el.getBoundingClientRect();
      var top = rect.top + window.scrollY;
      var picSource = '';
      var picParent = el.parentElement && el.parentElement.tagName === 'PICTURE' ? el.parentElement : null;
      if (picParent) {
        var sources = picParent.querySelectorAll('source[srcset], source[data-srcset]');
        for (var s = 0; s < sources.length; s++) {
          var ssCand = pickFromSrcset(sources[s].getAttribute('data-srcset') || sources[s].getAttribute('srcset'));
          if (ssCand) { picSource = ssCand; break; }
        }
      }
      var hiResCand =
        el.getAttribute('data-full') ||
        el.getAttribute('data-hires') ||
        el.getAttribute('data-original') ||
        el.getAttribute('data-raw') ||
        el.getAttribute('data-big') ||
        el.getAttribute('data-zoom-image') ||
        el.getAttribute('data-large') ||
        el.getAttribute('data-highres') ||
        picSource ||
        pickFromSrcset(el.getAttribute('data-srcset')) ||
        pickFromSrcset(el.getAttribute('srcset')) ||
        '';
      var candidates = [
        el.getAttribute('data-src'),
        el.getAttribute('data-original'),
        el.getAttribute('data-lazy-src'),
        el.getAttribute('data-lazy'),
        el.getAttribute('data-url'),
        el.getAttribute('data-echo'),
        el.getAttribute('data-cfsrc'),
        hiResCand,
        el.currentSrc,
        el.getAttribute('src')
      ];
      var chosen = '';
      for (var c = 0; c < candidates.length; c++) {
        var val = candidates[c] ? ('' + candidates[c]).trim() : '';
        if (val.length > 0 && val.indexOf('data:image/gif') !== 0 && val.indexOf('placeholder') === -1) {
          chosen = val;
          break;
        }
      }
      var anchor = el.closest ? el.closest('a[href]') : null;
      var aHref = anchor ? absUrl(anchor.getAttribute('href')) : '';
      var viewerUrl = '';
      var highUrl = absUrl(hiResCand);
      if (aHref) {
        if (isDirectImageHref(aHref)) {
          highUrl = aHref;
        } else if (aHref.indexOf(window.location.origin) === 0 && aHref !== window.location.href) {
          viewerUrl = aHref;
        }
      }
      var w = el.naturalWidth || rect.width || 0;
      var h = el.naturalHeight || rect.height || 0;
      if (chosen || highUrl) {
        addItem(chosen || highUrl, highUrl, viewerUrl, w, h, el.alt || el.title || '', top, false, el);
      }
    }
    var canvases = document.querySelectorAll('canvas');
    for (var k = 0; k < canvases.length; k++) {
      var cv = canvases[k];
      var crect = cv.getBoundingClientRect();
      if (cv.width >= 200 && cv.height >= 200) {
        try {
          var dataUrl = cv.toDataURL('image/jpeg', 0.92);
          addItem(dataUrl, '', '', cv.width, cv.height, 'Canvas page', crect.top + window.scrollY, true, cv);
        } catch (err) {}
      }
    }
    var styled = document.querySelectorAll('div, section, figure, a, span');
    for (var j = 0; j < styled.length; j++) {
      var node = styled[j];
      var srect = node.getBoundingClientRect();
      if (srect.width < 220 || srect.height < 220) continue;
      var bg = window.getComputedStyle(node).backgroundImage;
      if (bg && bg.indexOf('url(') !== -1) {
        var m = bg.match(/url\(["']?(.*?)["']?\)/);
        if (m && m[1]) {
          addItem(m[1], '', '', srect.width, srect.height, '', srect.top + window.scrollY, false, node);
        }
      }
    }
    if (results.length < 3) {
      var scripts = document.querySelectorAll('script');
      var jsonUrlRe = /https?:\/\/[^\s"'\\]+\.(?:jpe?g|png|webp|avif)(?:\?[^\s"'\\]*)?/gi;
      for (var si = 0; si < scripts.length; si++) {
        var txt = scripts[si].textContent || '';
        if (txt.length < 30 || txt.length > 350000) continue;
        var matched = txt.match(jsonUrlRe);
        if (matched && matched.length >= 2) {
          for (var mi = 0; mi < matched.length && results.length < 220; mi++) {
            addItem(matched[mi], matched[mi], '', 800, 1200, 'Page ' + (results.length + 1), 90000 + results.length, false, null);
          }
        }
      }
    }
    results.sort(function(a, b) { return a.top - b.top; });
    return JSON.stringify({
      title: document.title || '',
      url: window.location.href || '',
      ua: navigator.userAgent || '',
      images: results.slice(0, 220)
    });
  } catch (e) {
    return JSON.stringify({ title: document.title || '', url: window.location.href || '', ua: '', images: [] });
  }
})();
""".trimIndent()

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
    onOpenAutoNovelPipeline: (String) -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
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

    // Clean Chrome menus & sheets
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showTabSwitcherSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showInPageLangDropdown by remember { mutableStateOf(false) }
    var showSavePageDialog by remember { mutableStateOf(false) }
    var showTranslateLangPicker by remember { mutableStateOf(false) }
    var showExternalTranslateConfirm by remember { mutableStateOf(false) }
    var blockedMainHost by remember { mutableStateOf<String?>(null) }
    var allowOnceHost by remember { mutableStateOf<String?>(null) }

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
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val reqUrl = request?.url?.toString().orEmpty()
                if (blockPopupsState && AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) {
                    view?.post { onIncrementBlocked() }
                    return true
                }
                val host = request?.url?.host?.lowercase().orEmpty()
                if (adGuardEnabledState && host != allowOnceHostState && AdGuardDnsBlocker.matchesLocalAdBlocklist(host)) {
                    view?.post {
                        onIncrementBlocked()
                        if (request?.isForMainFrame == true) {
                            blockedMainHost = host
                        }
                    }
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val host = request?.url?.host?.lowercase() ?: return null
                if (!adGuardEnabledState || host == allowOnceHostState) return null
                if (AdGuardDnsBlocker.isHostBlocked(host, true)) {
                    view?.post {
                        onIncrementBlocked()
                        if (request.isForMainFrame) {
                            blockedMainHost = host
                        }
                    }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                isPageLoading = true
                blockedMainHost = null
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                    updateTabMetaState(null, url, null, null)
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoading = false
                loadProgress = 100
                ioScope.launch(Dispatchers.IO) {
                    runCatching { CookieManager.getInstance().flush() }
                }
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                    if (url != "about:blank") {
                        syncActiveUrlState(url)
                    }
                }
                val resolvedTitle = view?.title.orEmpty()
                pageTitle = resolvedTitle
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
                updateTabMetaState(resolvedTitle, url, null, null)

                if (!url.isNullOrBlank() && url != "about:blank" && blockedMainHost == null) {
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
                resultMsg: android.os.Message?
            ): Boolean {
                if (blockPopupsState) {
                    onIncrementBlocked()
                    return false
                }
                return super.onCreateWindow(view, isDialog, isUserGesture, resultMsg)
            }
        }

        onDispose {
            saveWebScrollYState(webView.scrollY)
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

                // Compact Draggable Floating Capture Action Pill
                var showCaptureMenu by remember { mutableStateOf(false) }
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
                            .background(Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary)))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                            .clickable(enabled = !isScanning) { showCaptureMenu = true }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("web_floating_capture_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(Icons.Default.Collections, contentDescription = s.capturePageBtn, tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                            Text(
                                text = if (isScanning) s.captureScanning else s.capturePageBtn,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showCaptureMenu,
                        onDismissRequest = { showCaptureMenu = false },
                        containerColor = kuro.bgCard
                    ) {
                        DropdownMenuItem(
                            text = { Text("Capturar Imágenes (Manga)", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.Collections, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                val cookies = runCatching {
                                    CookieManager.getInstance().getCookie(webView.url ?: activeLoadedUrl).orEmpty()
                                }.getOrDefault("")
                                webView.evaluateJavascript(PAGE_IMAGE_SCANNER_JS) { raw ->
                                    isScanning = false
                                    val draft = parseScannedImagesJson(raw, activeLoadedUrl, pageTitle, cookies)
                                    if (draft == null || draft.images.isEmpty()) {
                                        onShowMessage(s.captureNoImages)
                                    } else {
                                        onImagesCaptured(draft)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_images")
                        )
                        DropdownMenuItem(
                            text = { Text("Capturar Novela / Libro (EPUB)", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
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
                            modifier = Modifier.testTag("capture_mode_novel")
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
                        DropdownMenuItem(
                            text = { Text("URL de capítulos de manga", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
                            leadingIcon = { Icon(Icons.Default.Collections, null, tint = kuro.accent) },
                            onClick = {
                                showCaptureMenu = false
                                isScanning = true
                                webView.evaluateJavascript(WebSeriesCrawler.CHAPTER_DISCOVERY_JS) { raw ->
                                    isScanning = false
                                    val crawlDraft = WebSeriesCrawler.parseDiscoveredChaptersJson(raw, activeLoadedUrl, pageTitle)
                                    if (crawlDraft == null) {
                                        onShowMessage("No se pudo analizar la página actual para capítulos de manga")
                                    } else {
                                        onChaptersDiscovered(crawlDraft.copy(suggestedType = CrawlTargetType.MANGA))
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_manga_crawl")
                        )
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
                            text = { Text("Detectar Capítulos (URL)", color = kuro.textPrimary, fontWeight = FontWeight.Medium) },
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
                        runCatching {
                            CookieManager.getInstance().removeAllCookies(null)
                            WebStorage.getInstance().deleteAllData()
                        }
                        onClearWebCookies()
                        if (currentUrl != null) webView.reload()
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
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun WebStartPortal(
    settings: AppSettings,
    adGuardBlockedCount: Int,
    activeBackgroundTasksCount: Int,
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

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { onOpenAutoNovelPipeline(query.trim().takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty()) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("portal_auto_novel_pipeline_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Novela por enlace (WP Downloader · AO3 · Traducción)",
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                        IconButton(onClick = { onDeleteHistoryItem(hItem.id) }, modifier = Modifier.size(48.dp)) {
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

private fun parseScannedImagesJson(
    raw: String?,
    fallbackUrl: String,
    fallbackTitle: String,
    cookies: String
): WebCaptureDraft? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val unwrapped = when (val tok = JSONTokener(raw).nextValue()) {
            is String -> tok
            is JSONObject -> tok.toString()
            else -> raw
        }
        val obj = JSONObject(unwrapped)
        val title = obj.optString("title", fallbackTitle).ifBlank { fallbackTitle }
        val url = obj.optString("url", fallbackUrl).ifBlank { fallbackUrl }
        val ua = obj.optString("ua", "")
        val arr = obj.optJSONArray("images") ?: return null
        val list = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val imgUrl = item.optString("url").trim()
                if (imgUrl.isEmpty()) continue
                val w = item.optInt("w", 0)
                val h = item.optInt("h", 0)
                val isCanvas = item.optBoolean("canvas", false)
                val highResUrl = item.optString("highResUrl", "").takeIf { it.isNotBlank() }
                val viewerPageUrl = item.optString("viewerPageUrl", "").takeIf { it.isNotBlank() }
                val looksLikePage = isCanvas || w >= 220 || h >= 220 || (w == 0 && h == 0) || highResUrl != null || viewerPageUrl != null
                add(
                    ExtractedWebImage(
                        id = "webimg_${i}_${imgUrl.hashCode()}",
                        url = imgUrl,
                        width = w,
                        height = h,
                        alt = item.optString("alt", ""),
                        isCanvasDataUri = isCanvas,
                        selected = looksLikePage,
                        highResUrl = highResUrl,
                        viewerPageUrl = viewerPageUrl
                    )
                )
            }
        }
        WebCaptureDraft(
            pageUrl = url,
            pageTitle = title,
            userAgent = ua,
            cookies = cookies,
            images = list
        )
    }.getOrNull()
}
