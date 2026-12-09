package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TravelExplore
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebNovelDraft
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.WebNovelExtractor
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import kotlin.math.roundToInt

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
        if (seg[1]) w = parseInt(seg[1], 10) || 0;
        if (w >= bestW) { bestW = w; best = seg[0]; }
      }
      return best;
    }
    function addItem(url, w, h, alt, top, isCanvas) {
      var u = absUrl(url);
      if (!u || seen[u]) return;
      if (u.indexOf('data:image/svg') === 0 || u.toLowerCase().indexOf('.svg') !== -1) return;
      seen[u] = true;
      results.push({
        url: u,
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
      var candidates = [
        el.getAttribute('data-src'),
        el.getAttribute('data-original'),
        el.getAttribute('data-lazy-src'),
        el.getAttribute('data-url'),
        el.getAttribute('data-echo'),
        pickFromSrcset(el.getAttribute('data-srcset')),
        pickFromSrcset(el.getAttribute('srcset')),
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
      var w = el.naturalWidth || rect.width || 0;
      var h = el.naturalHeight || rect.height || 0;
      if (chosen) {
        addItem(chosen, w, h, el.alt || el.title || '', top, false);
      }
    }
    var canvases = document.querySelectorAll('canvas');
    for (var k = 0; k < canvases.length; k++) {
      var cv = canvases[k];
      var crect = cv.getBoundingClientRect();
      if (cv.width >= 200 && cv.height >= 200) {
        try {
          var dataUrl = cv.toDataURL('image/jpeg', 0.92);
          addItem(dataUrl, cv.width, cv.height, 'Canvas page', crect.top + window.scrollY, true);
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
          addItem(m[1], srect.width, srect.height, '', srect.top + window.scrollY, false);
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
    currentUrl: String?,
    settings: AppSettings,
    adGuardBlockedCount: Int,
    stagedWebChaptersCount: Int = 0,
    stagedMangaTitle: String = "",
    stagedNovelChaptersCount: Int = 0,
    stagedNovelTitle: String = "",
    onOpenUrl: (String?) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleBookmark: (title: String, url: String) -> Unit,
    onIncrementBlocked: () -> Unit,
    onResetBlocked: () -> Unit,
    onImagesCaptured: (WebCaptureDraft) -> Unit,
    onNovelCaptured: (WebNovelDraft) -> Unit,
    onFinalizeStagedManga: (Boolean) -> Unit,
    onDiscardStagedManga: () -> Unit,
    onFinalizeStagedNovel: (Boolean) -> Unit,
    onDiscardStagedNovel: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var omniboxText by remember(currentUrl) { mutableStateOf(currentUrl.orEmpty()) }
    var pageTitle by remember { mutableStateOf("") }
    var activeLoadedUrl by remember { mutableStateOf(currentUrl.orEmpty()) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isPageLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var showCaptureModeMenu by remember { mutableStateOf(false) }
    var showAdGuardMenu by remember { mutableStateOf(false) }
    var blockedMainHost by remember { mutableStateOf<String?>(null) }
    var allowOnceHost by remember { mutableStateOf<String?>(null) }

    val adGuardEnabledState by rememberUpdatedState(settings.adGuardDnsEnabled)
    val blockPopupsState by rememberUpdatedState(settings.adGuardBlockPopups)
    val allowOnceHostState by rememberUpdatedState(allowOnceHost)

    val webView = remember(context) {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            this.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadsImagesAutomatically = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportMultipleWindows(false)
            }
        }
    }

    DisposableEffect(webView) {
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
                if (!url.isNullOrBlank()) {
                    activeLoadedUrl = url
                    omniboxText = url
                }
                pageTitle = view?.title.orEmpty()
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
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
            runCatching {
                webView.stopLoading()
                webView.destroy()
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

    LaunchedEffect(currentUrl) {
        if (!currentUrl.isNullOrBlank() && webView.url != currentUrl) {
            webView.loadUrl(currentUrl)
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
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Marcador",
                                tint = if (isBookmarked) kuro.accent else kuro.textSecondary,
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
                onRemoveBookmark = { title, url -> onToggleBookmark(title, url) },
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
                    factory = { webView },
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
                    }
                }
            }
        }
    }
}

@Composable
private fun WebStartPortal(
    settings: AppSettings,
    onSearchSubmit: (String) -> Unit,
    onSelectEngine: (String) -> Unit,
    onToggleAdGuard: (Boolean) -> Unit,
    onRemoveBookmark: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var query by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Hero Search Card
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

                // Search Engine & AdGuard quick strip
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

        Spacer(modifier = Modifier.height(14.dp))

        // Capture Hint Card
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(kuro.accentSubtle)
                ) {
                    Icon(Icons.Default.Collections, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = s.webCaptureHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(s.webBookmarksTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(settings.webBookmarks, key = { it.id }) { bm ->
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSearchSubmit(bm.url) }
                        .testTag("web_bookmark_${bm.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Public, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Column {
                                Text(bm.title, style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = bm.url.removePrefix("https://").removePrefix("http://").substringBefore("/"),
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (DEFAULT_WEB_BOOKMARKS.none { it.id == bm.id }) {
                            IconButton(
                                onClick = { onRemoveBookmark(bm.title, bm.url) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.Close, "Quitar", tint = kuro.textMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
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
                val looksLikePage = isCanvas || w >= 220 || h >= 220 || (w == 0 && h == 0)
                add(
                    ExtractedWebImage(
                        id = "webimg_${i}_${imgUrl.hashCode()}",
                        url = imgUrl,
                        width = w,
                        height = h,
                        alt = item.optString("alt", ""),
                        isCanvasDataUri = isCanvas,
                        selected = looksLikePage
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
