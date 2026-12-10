package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppSettings
import com.example.data.model.DEFAULT_WEB_BOOKMARKS
import com.example.data.model.ExtractedWebImage
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedWebPage
import com.example.data.model.WebBookmark
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebNovelDraft
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.InPageWebTranslator
import com.example.data.web.KuroWebTranslatorBridge
import com.example.data.web.WebNovelExtractor
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class PersistentKuroWebHolder(
    val webView: WebView
) {
    val activeTranslationCount = mutableIntStateOf(0)
}

@SuppressLint("SetJavaScriptEnabled")
fun createPersistentKuroWebHolder(
    context: Context,
    scope: CoroutineScope
): PersistentKuroWebHolder {
    val webView = WebView(context)
    val holder = PersistentKuroWebHolder(webView)

    runCatching {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)
    }

    webView.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    webView.settings.apply {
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
            holder.activeTranslationCount.intValue++
            val resultJson = runCatching {
                InPageWebTranslator.translateBatchPayload(payloadJson, targetLang)
            }.getOrDefault("{}")
            holder.webView.post {
                val js = "window.__kuroTranslator && window.__kuroTranslator.applyBatch(${JSONObject.quote(reqId)}, ${JSONObject.quote(targetLang)}, ${JSONObject.quote(resultJson)});"
                holder.webView.evaluateJavascript(js) {
                    holder.activeTranslationCount.intValue = (holder.activeTranslationCount.intValue - 1).coerceAtLeast(0)
                }
            }
        }
    }
    webView.addJavascriptInterface(bridge, InPageWebTranslator.JS_BRIDGE_NAME)
    return holder
}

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
    function addItem(url, highResUrl, viewerPageUrl, w, h, alt, top, isCanvas) {
      var u = absUrl(url);
      if (!u || seen[u]) return;
      if (u.indexOf('data:image/svg') === 0 || u.toLowerCase().indexOf('.svg') !== -1) return;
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
        el.getAttribute('data-zoom-image') ||
        el.getAttribute('data-large') ||
        picSource ||
        pickFromSrcset(el.getAttribute('data-srcset')) ||
        pickFromSrcset(el.getAttribute('srcset')) ||
        '';
      var candidates = [
        el.getAttribute('data-src'),
        el.getAttribute('data-original'),
        el.getAttribute('data-lazy-src'),
        el.getAttribute('data-url'),
        el.getAttribute('data-echo'),
        hiResCand,
        el.currentSrc,
        el.getAttribute('src')
      ];
      var chosen = '';
      for (var c = 0; c < candidates.length; c++) {
        if (candidates[c] && ('' + candidates[c]).trim().length > 0 && ('' + candidates[c]).indexOf('data:image/gif') !== 0) {
          chosen = candidates[c];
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
        addItem(chosen || highUrl, highUrl, viewerUrl, w, h, el.alt || el.title || '', top, false);
      }
    }
    var canvases = document.querySelectorAll('canvas');
    for (var k = 0; k < canvases.length; k++) {
      var cv = canvases[k];
      var crect = cv.getBoundingClientRect();
      if (cv.width >= 200 && cv.height >= 200) {
        try {
          var dataUrl = cv.toDataURL('image/jpeg', 0.92);
          addItem(dataUrl, '', '', cv.width, cv.height, 'Canvas page', crect.top + window.scrollY, true);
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
          addItem(m[1], '', '', srect.width, srect.height, '', srect.top + window.scrollY, false);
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(
    webHolder: PersistentKuroWebHolder,
    currentUrl: String?,
    pendingRestoreScrollY: Int = 0,
    settings: AppSettings,
    adGuardBlockedCount: Int,
    stagedWebChaptersCount: Int = 0,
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
    onEditBookmark: (id: String, title: String, url: String) -> Unit = { _, _, _ -> },
    onRecordHistory: (title: String, url: String) -> Unit = { _, _ -> },
    onDeleteHistoryItem: (id: String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onSaveOrUpdatePage: (id: String?, title: String, url: String, category: String, notes: String) -> Unit = { _, _, _, _, _ -> },
    onDeleteSavedPage: (id: String) -> Unit = {},
    onMoveSavedPage: (id: String, delta: Int) -> Unit = { _, _ -> },
    onIncrementBlocked: () -> Unit,
    onResetBlocked: () -> Unit,
    onImagesCaptured: (WebCaptureDraft) -> Unit,
    onNovelCaptured: (WebNovelDraft) -> Unit,
    onOpenNovelInTextEditor: (WebNovelDraft) -> Unit = {},
    onTranslatePageToEditor: (WebNovelDraft, sourceLang: String, targetLang: String) -> Unit = { _, _, _ -> },
    onChaptersDiscovered: (WebSeriesCrawlDraft) -> Unit = {},
    onFinalizeStagedManga: (Boolean) -> Unit,
    onDiscardStagedManga: () -> Unit,
    onFinalizeStagedNovel: (Boolean) -> Unit,
    onDiscardStagedNovel: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val focusManager = LocalFocusManager.current
    val webView = webHolder.webView

    var omniboxText by remember(currentUrl) { mutableStateOf(webView.url ?: currentUrl.orEmpty()) }
    var pageTitle by remember { mutableStateOf(webView.title.orEmpty()) }
    var activeLoadedUrl by remember { mutableStateOf(webView.url ?: currentUrl.orEmpty()) }
    var loadProgress by remember { mutableIntStateOf(if (webView.progress in 1..99) webView.progress else 0) }
    var isPageLoading by remember { mutableStateOf(webView.progress in 1..99) }
    var canGoBack by remember { mutableStateOf(webView.canGoBack()) }
    var canGoForward by remember { mutableStateOf(webView.canGoForward()) }
    var isScanning by remember { mutableStateOf(false) }
    var showCaptureModeMenu by remember { mutableStateOf(false) }
    var showTranslateLangPicker by remember { mutableStateOf(false) }
    var showInPageLangDropdown by remember { mutableStateOf(false) }
    var showSavePageDialog by remember { mutableStateOf(false) }
    var showAdGuardMenu by remember { mutableStateOf(false) }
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

    fun applyInPageTranslationState(enabled: Boolean, targetLang: String) {
        if (enabled) {
            val safeLang = JSONObject.quote(targetLang.ifBlank { "es" })
            webView.evaluateJavascript(InPageWebTranslator.TRANSLATOR_RUNTIME_JS) {
                webView.evaluateJavascript("window.__kuroTranslator && window.__kuroTranslator.enable($safeLang);", null)
            }
        } else {
            webView.evaluateJavascript("window.__kuroTranslator && window.__kuroTranslator.restoreOriginal();", null)
        }
    }

    DisposableEffect(webHolder) {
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
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoading = false
                loadProgress = 100
                runCatching { CookieManager.getInstance().flush() }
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
                if (!url.isNullOrBlank() && url != "about:blank" && blockedMainHost == null) {
                    recordHistoryState(resolvedTitle, url)
                }

                val scrollToRestore = pendingRestoreScrollState
                if (scrollToRestore > 0 && view != null) {
                    consumeRestoreScrollState()
                    view.postDelayed({ view.scrollTo(0, scrollToRestore) }, 260L)
                }

                if (webTranslationEnabledState && url != null && url != "about:blank" && blockedMainHost == null) {
                    view?.postDelayed({
                        if (webTranslationEnabledState) {
                            applyInPageTranslationState(true, webTranslationTargetLangState)
                        }
                    }, 300L)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
                isPageLoading = newProgress in 1..99
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) pageTitle = title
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
            runCatching { CookieManager.getInstance().flush() }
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

    LaunchedEffect(currentUrl) {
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

    Column(modifier = modifier.fillMaxSize().background(kuro.bgBase)) {
        // Top Browser Omnibox + AdGuard DNS Bar
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, kuro.border)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (currentUrl != null) {
                        IconButton(
                            onClick = {
                                if (webView.canGoBack()) webView.goBack() else onOpenUrl(null)
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = kuro.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            enabled = canGoForward,
                            onClick = { webView.goForward() },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                "Adelante",
                                tint = if (canGoForward) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.35f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { onOpenUrl(null) },
                            modifier = Modifier.size(38.dp).testTag("web_home_button")
                        ) {
                            Icon(Icons.Default.Home, "Inicio Web", tint = kuro.textSecondary, modifier = Modifier.size(19.dp))
                        }
                    }

                    // Omnibox input
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(kuro.bgInput)
                            .border(1.dp, kuro.border, RoundedCornerShape(13.dp))
                            .padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = if (activeLoadedUrl.startsWith("https://")) Icons.Default.Lock else Icons.Default.Search,
                            contentDescription = null,
                            tint = if (activeLoadedUrl.startsWith("https://")) kuro.success else kuro.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (omniboxText.isEmpty()) {
                                Text(
                                    text = s.webSearchPlaceholder,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = omniboxText,
                                onValueChange = { omniboxText = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = kuro.textPrimary),
                                cursorBrush = SolidColor(kuro.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitInput(omniboxText) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("web_omnibox_input")
                            )
                        }
                        if (omniboxText.isNotEmpty()) {
                            IconButton(
                                onClick = { omniboxText = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.Close, "Limpiar", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    }

                    if (currentUrl != null) {
                        IconButton(
                            onClick = { if (isPageLoading) webView.stopLoading() else webView.reload() },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = if (isPageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = "Recargar",
                                tint = kuro.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { onToggleBookmark(pageTitle, activeLoadedUrl) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Star else Icons.Default.BookmarkBorder,
                                contentDescription = "Marcador",
                                tint = if (isBookmarked) kuro.accent else kuro.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { showSavePageDialog = true },
                            modifier = Modifier.size(36.dp).testTag("web_save_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.BookmarkAdd,
                                contentDescription = "Guardar página",
                                tint = kuro.accentSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // AdGuard DNS Shield Chip + Quick Menu
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.16f) else kuro.bgElevated)
                                .border(
                                    1.dp,
                                    if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.55f) else kuro.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { showAdGuardMenu = true }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("web_adguard_shield_button")
                        ) {
                            Icon(
                                imageVector = if (settings.adGuardDnsEnabled) Icons.Default.GppGood else Icons.Default.GppBad,
                                contentDescription = s.adGuardTitle,
                                tint = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (settings.adGuardDnsEnabled && adGuardBlockedCount > 0) "$adGuardBlockedCount" else if (settings.adGuardDnsEnabled) "DNS" else "OFF",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted
                            )
                        }

                        DropdownMenu(
                            expanded = showAdGuardMenu,
                            onDismissRequest = { showAdGuardMenu = false },
                            containerColor = kuro.bgCard
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .width(280.dp)
                                    .padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Shield, null, tint = kuro.success, modifier = Modifier.size(20.dp))
                                    Text(s.adGuardTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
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
                                        onCheckedChange = { enabled ->
                                            onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) }
                                        },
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
                                        onCheckedChange = { enabled ->
                                            onUpdateSettings { it.copy(adGuardBlockPopups = enabled) }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgElevated)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${s.adGuardBlockedSession}: $adGuardBlockedCount",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = s.clearLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent,
                                        modifier = Modifier.clickable { onResetBlocked() }
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        showAdGuardMenu = false
                                        runCatching {
                                            CookieManager.getInstance().removeAllCookies(null)
                                            CookieManager.getInstance().flush()
                                            WebStorage.getInstance().deleteAllData()
                                        }
                                        onClearWebCookies()
                                        if (currentUrl != null) webView.reload()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("web_clear_cookies_button")
                                ) {
                                    Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (s.isEnglish) "Clear cookies & web session" else "Borrar cookies y sesión web",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.danger
                                    )
                                }
                            }
                        }
                    }
                }

                if (currentUrl != null && isPageLoading && loadProgress in 1..99) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                }
            }
        }

        // Chrome-style Live In-Page Translator Bar (modifies DOM text nodes in place)
        if (currentUrl != null) {
            val langOption = SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull {
                it.code.equals(settings.webTranslationTargetLang, ignoreCase = true)
            } ?: SUPPORTED_TRANSLATION_LANGUAGES.first { it.code == "es" }
            val isTranslatingNow = webHolder.activeTranslationCount.intValue > 0

            Surface(
                color = if (settings.webTranslationEnabled) kuro.accentSubtle.copy(alpha = 0.7f) else kuro.bgCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.5.dp, if (settings.webTranslationEnabled) kuro.accent.copy(alpha = 0.45f) else kuro.border)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    if (isTranslatingNow) {
                        CircularProgressIndicator(
                            color = kuro.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.Translate,
                            contentDescription = null,
                            tint = if (settings.webTranslationEnabled) kuro.accent else kuro.textMuted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        text = if (settings.webTranslationEnabled) {
                            if (s.isEnglish) "Translated (${langOption.labelEn})" else "Traducido (${langOption.labelEs})"
                        } else {
                            if (s.isEnglish) "Original page" else "Idioma original"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (settings.webTranslationEnabled) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (settings.webTranslationEnabled) kuro.accent else kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.bgElevated)
                                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                .clickable { showInPageLangDropdown = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("web_inpage_lang_picker")
                        ) {
                            Text(
                                text = langOption.code.uppercase(),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Icon(Icons.Default.ExpandMore, null, tint = kuro.textMuted, modifier = Modifier.size(14.dp))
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

                    Box(
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (settings.webTranslationEnabled) kuro.bgElevated else kuro.accent)
                            .border(
                                1.dp,
                                if (settings.webTranslationEnabled) kuro.border else kuro.accent,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                val nextEnabled = !settings.webTranslationEnabled
                                onUpdateSettings { it.copy(webTranslationEnabled = nextEnabled) }
                                applyInPageTranslationState(nextEnabled, langOption.code)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("web_inpage_translate_toggle")
                    ) {
                        Text(
                            text = if (settings.webTranslationEnabled) {
                                if (s.isEnglish) "Original" else "Ver original"
                            } else {
                                if (s.isEnglish) "Translate" else "Traducir"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (settings.webTranslationEnabled) kuro.textPrimary else Color.White
                        )
                    }
                }
            }
        }

        // Staged Multi-Chapter Banner (Manga or Novel)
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${stagedMangaTitle.ifBlank { "Manga Web" }} · $stagedWebChaptersCount cap. listos",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onDiscardStagedManga,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(if (s.isEnglish) "Discard" else "Descartar", style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                        }
                        Button(
                            onClick = { onFinalizeStagedManga(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("web_finalize_staged_manga_button")
                        ) {
                            Text(if (s.isEnglish) "Finish & Save" else "Finalizar manga", style = MaterialTheme.typography.labelSmall)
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

        // Main Content: Either Start Portal or Live WebView + Draggable Floating Capture Button
        if (currentUrl == null) {
            WebStartPortal(
                settings = settings,
                onSearchSubmit = { submitInput(it) },
                onSelectEngine = { eng -> onUpdateSettings { it.copy(webSearchEngine = eng) } },
                onToggleAdGuard = { enabled -> onUpdateSettings { it.copy(adGuardDnsEnabled = enabled) } },
                onAddBookmark = { title, url -> onToggleBookmark(title, url) },
                onEditBookmark = onEditBookmark,
                onRemoveBookmark = { title, url -> onToggleBookmark(title, url) },
                onDeleteHistoryItem = onDeleteHistoryItem,
                onClearHistory = onClearHistory,
                onSaveOrUpdatePage = onSaveOrUpdatePage,
                onDeleteSavedPage = onDeleteSavedPage,
                onMoveSavedPage = onMoveSavedPage,
                modifier = Modifier.weight(1f)
            )
        } else {
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }
                val maxH = with(density) { maxHeight.toPx() }
                var fabOffsetX by remember { mutableFloatStateOf(0f) }
                var fabOffsetY by remember { mutableFloatStateOf(0f) }

                AndroidView(
                    factory = {
                        (webView.parent as? ViewGroup)?.removeView(webView)
                        webView
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Blocked site warning overlay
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

                // Draggable Floating Capture Button ("Botón flotando") with Image Manga / Novel EPUB menu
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
                                Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                            .clickable(enabled = !isScanning) {
                                showCaptureModeMenu = true
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp)
                            .testTag("web_floating_capture_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Collections,
                                    contentDescription = s.capturePageBtn,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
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
                        expanded = showCaptureModeMenu,
                        onDismissRequest = { showCaptureModeMenu = false },
                        containerColor = kuro.bgCard
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (s.isEnglish) {
                                        "Capture Images (Manga / Comic)"
                                    } else {
                                        "Capturar Imágenes (Manga)"
                                    },
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Collections, null, tint = kuro.accent)
                            },
                            onClick = {
                                showCaptureModeMenu = false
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
                            text = {
                                Text(
                                    text = if (s.isEnglish) {
                                        "Capture Novel / Book (EPUB)"
                                    } else {
                                        "Capturar Novela / Libro (EPUB)"
                                    },
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.accentSecondary)
                            },
                            onClick = {
                                showCaptureModeMenu = false
                                isScanning = true
                                webView.evaluateJavascript(WebNovelExtractor.NOVEL_PAGE_SCANNER_JS) { raw ->
                                    isScanning = false
                                    val draft = WebNovelExtractor.parseScannedNovelJson(raw, activeLoadedUrl, pageTitle)
                                    if (draft == null) {
                                        onShowMessage(
                                            if (s.isEnglish) "Could not extract readable text from this page"
                                            else "No se pudo extraer texto legible de esta página"
                                        )
                                    } else {
                                        onNovelCaptured(draft)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("capture_mode_novel")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (s.isEnglish) {
                                        "Extract & Edit Long Text (EPUB)"
                                    } else {
                                        "Extraer y Editar Texto Largo"
                                    },
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.EditNote, null, tint = kuro.accentSecondary)
                            },
                            onClick = {
                                showCaptureModeMenu = false
                                isScanning = true
                                webView.evaluateJavascript(WebNovelExtractor.NOVEL_PAGE_SCANNER_JS) { raw ->
                                    isScanning = false
                                    val draft = WebNovelExtractor.parseScannedNovelJson(raw, activeLoadedUrl, pageTitle)
                                    if (draft == null || (draft.chapters.isEmpty() && !draft.isProtectedOrLocked)) {
                                        onShowMessage(
                                            if (s.isEnglish) "Could not extract readable text from this page"
                                            else "No se pudo extraer texto legible de esta página"
                                        )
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
                            text = {
                                Text(
                                    text = if (s.isEnglish) {
                                        "Translate Page Before Saving"
                                    } else {
                                        "Traducir Página y Guardar"
                                    },
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Translate, null, tint = kuro.success)
                            },
                            onClick = {
                                showCaptureModeMenu = false
                                showTranslateLangPicker = true
                            },
                            modifier = Modifier.testTag("capture_mode_translate")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (s.isEnglish) {
                                        "Auto-Detect All Chapters (URL)"
                                    } else {
                                        "Detectar Capítulos (URL)"
                                    },
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent)
                            },
                            onClick = {
                                showCaptureModeMenu = false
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
                Text(
                    text = if (s.isEnglish) "Translate Page To..." else "Traducir texto de la página a:",
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (s.isEnglish) {
                            "Extracts the page text, translates it chunk-by-chunk, and opens the editor so you can review it before saving."
                        } else {
                            "Extrae el texto completo, lo traduce por bloques manteniendo el orden y abre el editor para revisarlo antes de guardar el EPUB."
                        },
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
                    Text(if (s.isEnglish) "Cancel" else "Cancelar", color = kuro.textMuted)
                }
            }
        )
    }
}

@Composable
private fun WebStartPortal(
    settings: AppSettings,
    onSearchSubmit: (String) -> Unit,
    onSelectEngine: (String) -> Unit,
    onToggleAdGuard: (Boolean) -> Unit,
    onAddBookmark: (String, String) -> Unit,
    onEditBookmark: (String, String, String) -> Unit,
    onRemoveBookmark: (String, String) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onSaveOrUpdatePage: (id: String?, title: String, url: String, category: String, notes: String) -> Unit,
    onDeleteSavedPage: (String) -> Unit,
    onMoveSavedPage: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var query by remember { mutableStateOf("") }

    // Collapsible sections (independent Bookmarks / Saved Pages / History)
    var bookmarksExpanded by remember { mutableStateOf(true) }
    var savedPagesExpanded by remember { mutableStateOf(false) }
    var historyExpanded by remember { mutableStateOf(false) }
    var selectedCategoryFilter by remember { mutableStateOf("Todas") }

    var editingSavedPage by remember { mutableStateOf<SavedWebPage?>(null) }
    var showCreateSavedPage by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<WebBookmark?>(null) }
    var showAddBookmark by remember { mutableStateOf(false) }

    val savedCategories = remember(settings.savedWebPages) {
        listOf("Todas") + settings.savedWebPages.map { it.category.ifBlank { "General" } }.distinct().sorted()
    }
    val filteredSavedPages = remember(settings.savedWebPages, selectedCategoryFilter) {
        if (selectedCategoryFilter == "Todas") settings.savedWebPages
        else settings.savedWebPages.filter { it.category.equals(selectedCategoryFilter, ignoreCase = true) }
    }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Hero Search Card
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
                        .background(
                            Brush.linearGradient(
                                listOf(kuro.accent.copy(alpha = 0.16f), Color.Transparent)
                            )
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.TravelExplore, null, tint = kuro.accent, modifier = Modifier.size(24.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.webStartTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = s.webStartSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(kuro.bgInput)
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Search, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = s.webSearchPlaceholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = kuro.textPrimary),
                                cursorBrush = SolidColor(kuro.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit(query) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("web_portal_search_input")
                            )
                        }
                        if (query.isNotBlank()) {
                            Button(
                                onClick = { onSearchSubmit(query) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (s.isEnglish) "Go" else "Ir", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf("duckduckgo" to "DuckDuckGo", "google" to "Google").forEach { (id, label) ->
                            val sel = settings.webSearchEngine == id
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onSelectEngine(id) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.16f) else kuro.bgElevated)
                                .border(
                                    1.dp,
                                    if (settings.adGuardDnsEnabled) kuro.success.copy(alpha = 0.55f) else kuro.border,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onToggleAdGuard(!settings.adGuardDnsEnabled) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.Shield, null, tint = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted, modifier = Modifier.size(14.dp))
                                Text(
                                    text = if (settings.adGuardDnsEnabled) s.adGuardOn else s.adGuardOff,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (settings.adGuardDnsEnabled) kuro.success else kuro.textMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 1: Independent Collapsible Bookmarks
        item {
            CollapsibleWebSectionCard(
                title = "Marcadores (${settings.webBookmarks.size})",
                subtitle = "Accesos rápidos independientes para tus portales favoritos",
                icon = Icons.Default.Star,
                expanded = bookmarksExpanded,
                onToggle = { bookmarksExpanded = !bookmarksExpanded },
                headerAction = {
                    IconButton(
                        onClick = { showAddBookmark = true },
                        modifier = Modifier.size(34.dp).testTag("web_add_bookmark_button")
                    ) {
                        Icon(Icons.Default.Add, "Añadir marcador", tint = kuro.accent, modifier = Modifier.size(18.dp))
                    }
                },
                modifier = Modifier.testTag("web_section_bookmarks")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.webBookmarks.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { bm ->
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSearchSubmit(bm.url) }
                                        .testTag("web_bookmark_${bm.id}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.Public, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bm.title, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = bm.url.removePrefix("https://").removePrefix("http://").substringBefore("/"),
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { editingBookmark = bm }, modifier = Modifier.size(26.dp)) {
                                            Icon(Icons.Default.Edit, "Editar marcador", tint = kuro.textMuted, modifier = Modifier.size(13.dp))
                                        }
                                        if (DEFAULT_WEB_BOOKMARKS.none { it.id == bm.id }) {
                                            IconButton(onClick = { onRemoveBookmark(bm.title, bm.url) }, modifier = Modifier.size(26.dp)) {
                                                Icon(Icons.Default.Close, "Quitar", tint = kuro.danger, modifier = Modifier.size(13.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Collapsible Saved Pages (with Edit Title/URL/Category, Reorder & Delete)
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
                        modifier = Modifier.size(34.dp).testTag("web_add_saved_page_button")
                    ) {
                        Icon(Icons.Default.Add, "Guardar página", tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                    }
                },
                modifier = Modifier.testTag("web_section_saved_pages")
            ) {
                if (settings.savedWebPages.isEmpty()) {
                    Text(
                        text = "Aún no tienes páginas guardadas. Usa el botón + o el icono de guardar en cualquier página web.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            savedCategories.forEach { cat ->
                                val sel = selectedCategoryFilter == cat
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                        .clickable { selectedCategoryFilter = cat }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(cat, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                                }
                            }
                        }

                        filteredSavedPages.forEachIndexed { idx, page ->
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSearchSubmit(page.url) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = page.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.accentSubtle)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(page.category, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                                            }
                                        }
                                        Text(
                                            text = page.url,
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (page.notes.isNotBlank()) {
                                            Text(page.notes, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    if (selectedCategoryFilter == "Todas") {
                                        IconButton(enabled = idx > 0, onClick = { onMoveSavedPage(page.id, -1) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Default.ArrowUpward, "Subir", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                                        }
                                        IconButton(enabled = idx < filteredSavedPages.lastIndex, onClick = { onMoveSavedPage(page.id, 1) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Default.ArrowDownward, "Bajar", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    IconButton(onClick = { editingSavedPage = page }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Edit, "Editar", tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onDeleteSavedPage(page.id) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.DeleteOutline, "Eliminar", tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Collapsible Browsing History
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
                            onClick = onClearHistory,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp).testTag("web_clear_history_button")
                        ) {
                            Text("Borrar todo", style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                        }
                    }
                },
                modifier = Modifier.testTag("web_section_history")
            ) {
                if (settings.webHistory.isEmpty()) {
                    Text(
                        text = "Tu historial web está vacío.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        settings.webHistory.take(30).forEach { hItem ->
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSearchSubmit(hItem.url) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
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
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteHistoryItem(hItem.id) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Close, "Eliminar del historial", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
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
            isEditing = bm != null,
            onConfirm = { t, u ->
                if (bm != null) {
                    onEditBookmark(bm.id, t, u)
                } else {
                    onAddBookmark(t, u)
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
}

@Composable
private fun CollapsibleWebSectionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(kuro.accentSubtle)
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
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Contraer" else "Desplegar",
                        tint = kuro.textSecondary
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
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
            Text(
                text = if (isEditing) "Editar página guardada" else "Guardar página web",
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nombre / Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Dirección URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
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
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Categoría") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notas (opcional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onConfirm(title, url, category, notes) },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = kuro.textMuted)
            }
        }
    )
}

@Composable
private fun BookmarkEditDialog(
    initialTitle: String,
    initialUrl: String,
    isEditing: Boolean,
    onConfirm: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Text(
                text = if (isEditing) "Editar marcador" else "Nuevo marcador",
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onConfirm(title, url) },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = kuro.textMuted)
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
