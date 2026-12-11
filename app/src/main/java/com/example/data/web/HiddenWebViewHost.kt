package com.example.data.web

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Mantiene un contenedor invisible y no interactivo dentro de la ventana activa de MainActivity
 * para que los WebViews automáticos reciban ticks reales del compositor (ViewRootImpl/vsync),
 * IntersectionObserver, requestAnimationFrame, decodificación de <img> y Cloudflare/SPAs
 * exactamente igual que el navegador manual en WebBrowserScreen.
 */
object HiddenWebViewHost {

    private const val HOST_CONTAINER_TAG = "kuro_hidden_webview_host"
    private const val VIEWPORT_WIDTH = 1080
    private const val VIEWPORT_HEIGHT = 1920

    private val lifecycleRegistered = AtomicBoolean(false)

    @Volatile
    private var activeActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var cachedBrowserUa: String? = null

    data class AttachedHiddenWebView(
        val webView: WebView,
        val isAttachedToWindow: Boolean,
        val cleanup: () -> Unit
    )

    private class NonInteractiveHiddenHostLayout(context: Context) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
        override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = false
        override fun requestFocus(direction: Int, previouslyFocusedRect: android.graphics.Rect?): Boolean = false
    }

    fun registerApp(context: Context) {
        val app = context.applicationContext as? Application ?: return
        if (!lifecycleRegistered.compareAndSet(false, true)) return
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                activeActivityRef = WeakReference(activity)
            }

            override fun onActivityStarted(activity: Activity) {
                activeActivityRef = WeakReference(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                activeActivityRef = WeakReference(activity)
            }

            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

            override fun onActivityDestroyed(activity: Activity) {
                if (activeActivityRef?.get() === activity) {
                    activeActivityRef = null
                }
            }
        })
    }

    fun attachActivity(activity: Activity) {
        registerApp(activity)
        if (!activity.isFinishing && !activity.isDestroyed) {
            activeActivityRef = WeakReference(activity)
        }
    }

    fun detachActivity(activity: Activity) {
        if (activeActivityRef?.get() === activity) {
            activeActivityRef = null
        }
    }

    fun stripWebViewToken(rawUa: String?): String {
        val trimmed = rawUa?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return trimmed.replace("; wv)", ")").replace("; wv", "")
    }

    fun syncBrowserUserAgent(rawUa: String?) {
        val cleaned = stripWebViewToken(rawUa)
        if (cleaned.isNotBlank()) {
            cachedBrowserUa = cleaned
        }
    }

    fun resolveBrowserUserAgent(context: Context?): String {
        cachedBrowserUa?.let { return it }
        val fallback = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        if (context == null) return fallback
        val systemUa = runCatching {
            stripWebViewToken(WebSettings.getDefaultUserAgent(context))
        }.getOrDefault("")
        val resolved = systemUa.ifBlank { fallback }
        cachedBrowserUa = resolved
        return resolved
    }

    fun flushCookies() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.flush()
        }
    }

    fun getCookiesForUrl(url: String): String {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return ""
        return runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.flush()
            val direct = cm.getCookie(cleanUrl).orEmpty()
            if (direct.isNotBlank()) return@runCatching direct
            val uri = java.net.URI(cleanUrl)
            val origin = buildString {
                if (!uri.scheme.isNullOrBlank() && !uri.host.isNullOrBlank()) {
                    append(uri.scheme).append("://").append(uri.host)
                    if (uri.port > 0) append(':').append(uri.port)
                    append('/')
                }
            }
            if (origin.isNotBlank()) cm.getCookie(origin).orEmpty() else ""
        }.getOrDefault("")
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureBrowserParitySettings(webView: WebView, allowImages: Boolean) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(webView, true)
            cm.flush()
        }
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = allowImages
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            val browserUa = cachedBrowserUa
            val stripped = stripWebViewToken(userAgentString)
            val resolvedUa = browserUa?.takeIf { it.isNotBlank() }
                ?: stripped.ifBlank { resolveBrowserUserAgent(webView.context) }
            userAgentString = resolvedUa
            if (cachedBrowserUa == null && resolvedUa.isNotBlank()) {
                cachedBrowserUa = resolvedUa
            }
        }
    }

    private fun destroyHiddenWebViewSafely(webView: WebView) {
        runCatching {
            webView.stopLoading()
            webView.clearHistory()
            webView.removeAllViews()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }

    /**
     * DEBE llamarse en Dispatchers.Main.
     */
    fun createAndAttachWebView(
        context: Context,
        allowImages: Boolean = true
    ): AttachedHiddenWebView {
        registerApp(context)
        val activity = activeActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        val decorView = runCatching { activity?.window?.decorView as? ViewGroup }.getOrNull()

        if (activity != null && decorView != null) {
            val hostContainer = findOrCreateHostContainer(activity, decorView)
            val webView = WebView(activity).apply {
                layoutParams = FrameLayout.LayoutParams(VIEWPORT_WIDTH, VIEWPORT_HEIGHT)
                alpha = 0f
                visibility = View.VISIBLE
                isClickable = false
                isFocusable = false
                isFocusableInTouchMode = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            configureBrowserParitySettings(webView, allowImages)
            hostContainer.addView(webView)
            runCatching { webView.setInitialScale(100) }
            return AttachedHiddenWebView(
                webView = webView,
                isAttachedToWindow = true,
                cleanup = { destroyHiddenWebViewSafely(webView) }
            )
        }

        // Fallback cuando no hay Activity activa (p. ej. app completamente en segundo plano)
        val webView = WebView(context.applicationContext)
        configureBrowserParitySettings(webView, allowImages)
        runCatching {
            webView.measure(
                View.MeasureSpec.makeMeasureSpec(VIEWPORT_WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(VIEWPORT_HEIGHT, View.MeasureSpec.EXACTLY)
            )
            webView.layout(0, 0, VIEWPORT_WIDTH, VIEWPORT_HEIGHT)
            webView.setInitialScale(100)
        }
        return AttachedHiddenWebView(
            webView = webView,
            isAttachedToWindow = false,
            cleanup = { destroyHiddenWebViewSafely(webView) }
        )
    }

    private fun findOrCreateHostContainer(activity: Activity, decorView: ViewGroup): ViewGroup {
        val existing = decorView.findViewWithTag<ViewGroup>(HOST_CONTAINER_TAG)
        if (existing != null) return existing
        val container = NonInteractiveHiddenHostLayout(activity).apply {
            tag = HOST_CONTAINER_TAG
            layoutParams = ViewGroup.LayoutParams(VIEWPORT_WIDTH, VIEWPORT_HEIGHT)
            // VISIBLE para que Chromium mantenga document.visibilityState === 'visible' y ejecute rAF / IntersectionObserver,
            // pero alpha = 0f y translationX fuera de pantalla para invisibilidad total y 0 interferencia visual o táctil.
            visibility = View.VISIBLE
            alpha = 0f
            translationX = -24000f
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        decorView.addView(container)
        return container
    }
}
