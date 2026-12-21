package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.WebSeriesCrawlDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Dynamic Manga-by-URL helper mirroring the Video Downloader workflow for any manga domain:
 * - Zero hardcoded manga/downloader site URLs
 * - Domain & title slug extraction for live web search ("Descargar en la web")
 * - Manual downloader/mirror page resolution (direct chapter crawl + form submission fallback)
 */
object DynamicWebSearchMangaService {

    data class MangaDomainInfo(
        val cleanUrl: String,
        val domain: String,
        val titleSlug: String
    )

    private val GENERIC_PATH_SEGMENTS = setOf(
        "manga", "mangas", "manhwa", "manhua", "webtoon", "webtoons", "comic", "comics",
        "series", "serie", "title", "titles", "library", "leer", "read", "reader",
        "chapter", "chapters", "capitulo", "capitulos", "cap", "ch", "viewer",
        "ver", "download", "descargar", "es", "en", "home", "index", "browse"
    )

    private val UUID_REGEX = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""", RegexOption.IGNORE_CASE)
    private val HEX_OR_NUM_REGEX = Regex("""^(?:\d+|[0-9a-f]{12,})$""", RegexOption.IGNORE_CASE)

    fun extractMangaDomainInfo(rawUrl: String): MangaDomainInfo {
        val cleanUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawUrl)
        if (cleanUrl.isBlank()) return MangaDomainInfo("", "", "")
        val parsed = runCatching { URL(cleanUrl) }.getOrNull() ?: return MangaDomainInfo(cleanUrl, "", "")
        val host = parsed.host.lowercase(Locale.ROOT)
            .removePrefix("www.")
            .removePrefix("m.")

        val segments = parsed.path.split('/')
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val candidateSlug = segments.lastOrNull { seg ->
            val low = seg.lowercase(Locale.ROOT).substringBefore('.')
            low.length >= 3 &&
                low !in GENERIC_PATH_SEGMENTS &&
                !UUID_REGEX.matches(low) &&
                !HEX_OR_NUM_REGEX.matches(low) &&
                !low.startsWith("chapter-") &&
                !low.startsWith("capitulo-")
        }?.substringBefore('.')
            ?.replace('-', ' ')
            ?.replace('_', ' ')
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()

        return MangaDomainInfo(
            cleanUrl = cleanUrl,
            domain = host,
            titleSlug = candidateSlug
        )
    }

    fun buildMangaWebSearchQuery(rawMangaUrl: String): String {
        val info = extractMangaDomainInfo(rawMangaUrl)
        return when {
            info.domain.isBlank() -> "descargar manga gratis online"
            info.titleSlug.length >= 3 -> "descargar manga ${info.titleSlug} de ${info.domain} gratis"
            else -> "descargar manga de ${info.domain} gratis"
        }
    }

    fun buildMangaWebSearchUrl(
        rawMangaUrl: String,
        searchEngine: String = "duckduckgo"
    ): String {
        val query = buildMangaWebSearchQuery(rawMangaUrl)
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
        return if (searchEngine.equals("google", ignoreCase = true)) {
            "https://www.google.com/search?q=$encoded"
        } else {
            "https://duckduckgo.com/?q=$encoded"
        }
    }

    /**
     * Resolves a user-provided manual manga mirror or online manga downloader webpage.
     * Supports both:
     * 1) Direct chapter index / mirror pages (standard WebSeriesCrawler discovery)
     * 2) Form-based online downloader web pages that accept [rawMangaUrl] in an input field
     */
    suspend fun resolveManualMangaPage(
        context: Context,
        rawMangaUrl: String,
        rawManualPageUrl: String,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit = {}
    ): Result<WebSeriesCrawlDraft> = withContext(Dispatchers.IO) {
        try {
            val cleanManualUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawManualPageUrl)
            val parsedManual = runCatching { URL(cleanManualUrl) }.getOrNull()
            val manualHost = parsedManual?.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
            if (cleanManualUrl.isBlank() || manualHost.isBlank() || !manualHost.contains('.')) {
                return@withContext Result.failure(
                    IllegalArgumentException("Pega un enlace válido de la página de descarga o lectura.")
                )
            }

            // 1. Try discovering manga chapters directly on the manually entered page
            onStatus("Escaneando capítulos en $manualHost…")
            val directDraft = runCatching {
                WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
                    context = context,
                    url = cleanManualUrl,
                    adGuardEnabled = adGuardEnabled,
                    onStatus = onStatus
                )?.copy(suggestedType = CrawlTargetType.MANGA)
            }.getOrNull()

            if (directDraft != null && directDraft.chapters.isNotEmpty()) {
                return@withContext Result.success(
                    directDraft.copy(siteName = "Manual: $manualHost")
                )
            }

            // 2. If user also provided the original manga link, try filling & submitting the manual downloader webpage form
            val cleanSourceMangaUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawMangaUrl)
            if (cleanSourceMangaUrl.isNotBlank()) {
                onStatus("Enviando tu enlace de manga a $manualHost…")
                val formDraft = runCatching {
                    automateMangaDownloaderTool(
                        context = context,
                        toolUrl = cleanManualUrl,
                        toolHost = manualHost,
                        sourceMangaUrl = cleanSourceMangaUrl,
                        adGuardEnabled = adGuardEnabled
                    )
                }.getOrNull()
                if (formDraft != null && formDraft.chapters.isNotEmpty()) {
                    return@withContext Result.success(formDraft)
                }
            }

            val warning = directDraft?.warningMessage?.takeIf { it.isNotBlank() }
            Result.failure(
                IllegalStateException(
                    warning ?: "No se detectaron capítulos descargables automáticamente en $manualHost. " +
                        "Puedes abrir esa página en el Navegador Web de Kuro para copiar imágenes o descargar allí."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    t.message?.takeIf { it.isNotBlank() }
                        ?: "No se pudo procesar esa página de manga manual."
                )
            )
        }
    }

    private suspend fun automateMangaDownloaderTool(
        context: Context,
        toolUrl: String,
        toolHost: String,
        sourceMangaUrl: String,
        adGuardEnabled: Boolean
    ): WebSeriesCrawlDraft? {
        val rawJson = runCatching {
            withTimeoutOrNull(15_000L) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<String?> { cont ->
                        val handler = Handler(Looper.getMainLooper())
                        val finished = AtomicBoolean(false)
                        val formSubmitted = AtomicBoolean(false)
                        val attached = runCatching {
                            HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
                        }.getOrNull()
                        if (attached == null) {
                            if (cont.isActive) cont.resume(null)
                            return@suspendCancellableCoroutine
                        }
                        val webView = attached.webView

                        fun complete(res: String?) {
                            if (!finished.compareAndSet(false, true)) return
                            handler.post {
                                runCatching { handler.removeCallbacksAndMessages(null) }
                                runCatching { attached.cleanup() }
                            }
                            if (cont.isActive) cont.resume(res)
                        }

                        cont.invokeOnCancellation { complete(null) }

                        runCatching {
                            webView.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                runCatching {
                    view?.stopLoading()
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                    view?.destroy()
                }
                return true
            }
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                                    if (adGuardEnabled && host.isNotBlank() && AdGuardDnsBlocker.isHostBlocked(host, true, false)) {
                                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                    }
                                    return null
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (finished.get()) return
                                    if (formSubmitted.compareAndSet(false, true)) {
                                        handler.postDelayed({
                                            if (finished.get()) return@postDelayed
                                            runCatching {
                                                webView.evaluateJavascript(buildFillMangaUrlJs(sourceMangaUrl), null)
                                            }
                                        }, 450L)

                                        val pollDelays = listOf(2_000L, 4_200L, 6_800L, 9_500L)
                                        pollDelays.forEachIndexed { idx, delayMs ->
                                            val isLast = idx == pollDelays.lastIndex
                                            handler.postDelayed({
                                                if (finished.get()) return@postDelayed
                                                runCatching {
                                                    webView.evaluateJavascript(buildMangaLinksScanJs()) { res ->
                                                        val parsed = parseFormMangaDraft(res, url ?: toolUrl, toolHost)
                                                        if ((parsed != null && parsed.chapters.isNotEmpty()) || isLast) {
                                                            complete(res)
                                                        }
                                                    }
                                                }.onFailure { if (isLast) complete(null) }
                                            }, delayMs)
                                        }
                                    } else {
                                        handler.postDelayed({
                                            if (finished.get()) return@postDelayed
                                            runCatching {
                                                webView.evaluateJavascript(buildMangaLinksScanJs()) { res ->
                                                    val parsed = parseFormMangaDraft(res, url ?: toolUrl, toolHost)
                                                    if (parsed != null && parsed.chapters.isNotEmpty()) {
                                                        complete(res)
                                                    }
                                                }
                                            }
                                        }, 1_400L)
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) complete(null)
                                }
                            }
                            webView.loadUrl(toolUrl)
                        }.onFailure { complete(null) }
                    }
                }
            }
        }.getOrNull() ?: return null

        return parseFormMangaDraft(rawJson, toolUrl, toolHost)
    }

    internal fun parseFormMangaDraft(
        rawEvalResult: String?,
        sourceUrl: String,
        host: String
    ): WebSeriesCrawlDraft? {
        if (rawEvalResult.isNullOrBlank() || rawEvalResult == "null") return null
        val trimmed = rawEvalResult.trim()
        val unwrapped = if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            runCatching { Json.parseToJsonElement(trimmed).jsonPrimitive.contentOrNull }.getOrNull()
        } else {
            trimmed
        } ?: return null

        return runCatching {
            val root = Json.parseToJsonElement(unwrapped) as? JsonObject ?: return null
            val title = (root["title"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() } ?: "Manga Web"
            val arr = root["chapters"] as? JsonArray ?: return null
            val seen = HashSet<String>()
            val chapters = mutableListOf<DiscoveredChapterLink>()
            arr.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val href = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (!href.startsWith("http", ignoreCase = true) || !seen.add(href)) return@forEach
                val label = (obj["label"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() } ?: "Capítulo ${chapters.size + 1}"
                val order = chapters.size + 1
                chapters.add(
                    DiscoveredChapterLink(
                        id = "manual_ch_$order",
                        index = order,
                        title = label.take(100),
                        url = href,
                        canonicalUrl = href,
                        discoveryOrder = order
                    )
                )
            }
            if (chapters.isEmpty()) return null
            WebSeriesCrawlDraft(
                sourceUrl = sourceUrl,
                siteName = "Manual: $host",
                seriesTitle = title.take(120),
                author = host,
                suggestedType = CrawlTargetType.MANGA,
                chapters = chapters
            )
        }.getOrNull()
    }

    private fun buildFillMangaUrlJs(targetUrl: String): String {
        val escaped = JsonPrimitive(targetUrl).toString()
        return """
            (function(){
              try {
                var target = $escaped;
                var inputs = Array.prototype.slice.call(document.querySelectorAll('input, textarea'));
                var best = null;
                var bestScore = -1;
                for (var i = 0; i < inputs.length; i++) {
                  var el = inputs[i];
                  if (el.disabled || el.readOnly) continue;
                  var tp = (el.getAttribute('type') || 'text').toLowerCase();
                  if (tp === 'hidden' || tp === 'submit' || tp === 'button' || tp === 'checkbox' || tp === 'radio' || tp === 'file') continue;
                  var r = el.getBoundingClientRect();
                  if (r.width < 80 || r.height < 18) continue;
                  var hints = ((el.placeholder || '') + ' ' + (el.name || '') + ' ' + (el.id || '') + ' ' + (el.className || '')).toLowerCase();
                  var sc = 10;
                  if (tp === 'url' || tp === 'search') sc += 30;
                  if (/url|link|enlace|manga|series|chapter|search|buscar|paste|pegar/.test(hints)) sc += 50;
                  if (r.width >= 200) sc += 20;
                  if (sc > bestScore) { bestScore = sc; best = el; }
                }
                if (!best) return 'NO_INPUT';
                best.focus();
                var proto = best.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                if (setter && setter.set) setter.set.call(best, target); else best.value = target;
                best.dispatchEvent(new Event('input', { bubbles: true }));
                best.dispatchEvent(new Event('change', { bubbles: true }));
                var form = best.closest('form');
                var btn = form ? form.querySelector('button[type="submit"], input[type="submit"], button') : null;
                if (btn) { btn.click(); return 'CLICKED'; }
                if (form) { if (form.requestSubmit) form.requestSubmit(); else form.submit(); return 'SUBMITTED'; }
                return 'FILLED';
              } catch(e) { return 'ERR'; }
            })();
        """.trimIndent()
    }

    private fun buildMangaLinksScanJs(): String {
        return """
            (function(){
              try {
                var pageUrl = window.location.href || '';
                var anchors = document.querySelectorAll('a[href]');
                var chapters = [];
                var seen = {};
                for (var i = 0; i < anchors.length && chapters.length < 300; i++) {
                  var a = anchors[i];
                  var raw = a.getAttribute('href') || '';
                  if (!raw || raw === '#' || raw.indexOf('javascript:') === 0) continue;
                  var abs = '';
                  try { abs = new URL(raw, pageUrl).href; } catch(e) { continue; }
                  if (!abs || seen[abs]) continue;
                  var txt = (a.innerText || a.textContent || a.getAttribute('title') || '').replace(/\s+/g, ' ').trim();
                  var low = (abs + ' ' + txt).toLowerCase();
                  if (/chapter|capitulo|cap\.?|ch\.?|\bep\.?\s*\d|download|descargar|\.cbz|\.zip|manga/.test(low) &&
                      !/login|register|privacy|terms|contact|discord|twitter|facebook|instagram|donate/.test(low)) {
                    seen[abs] = true;
                    chapters.push({ url: abs, label: txt.slice(0, 100) });
                  }
                }
                var h1 = document.querySelector('h1, .post-title, .series-title, title');
                var title = h1 ? (h1.innerText || h1.textContent || '').replace(/\s+/g, ' ').trim() : (document.title || '');
                return JSON.stringify({ title: title.slice(0, 120), chapters: chapters });
              } catch(err) {
                return JSON.stringify({ title: '', chapters: [] });
              }
            })();
        """.trimIndent()
    }
}
