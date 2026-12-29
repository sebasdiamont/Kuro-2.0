package com.example.data.aichat

import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.web.HiddenWebViewHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.Inflater
import kotlin.coroutines.resume

data class AiChatLinkImportResult(
    val characters: List<AiChatCharacter>,
    val avatarBytes: ByteArray? = null,
    val avatarMimeType: String? = null,
    val sourceHost: String = ""
)

sealed class AiChatLinkImportOutcome {
    data class Success(val result: AiChatLinkImportResult) : AiChatLinkImportOutcome()
    data class NeedsInteractiveVerification(val url: String, val reason: String) : AiChatLinkImportOutcome()
    data class Failure(val message: String) : AiChatLinkImportOutcome()
}

/**
 * Imports AI chat characters directly from public URLs:
 * - Direct character JSON links & SillyTavern/V2/V3 PNG cards (`chara` / `ccv3` metadata)
 * - Chub.ai / CharacterHub public character API & cards
 * - JanitorAI & other SPA/Cloudflare character pages via fetch/XHR interception,
 *   same-origin cookie API calls, hydrated DOM extraction, and interactive verification fallback.
 */
object AiChatLinkImporter {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private const val FALLBACK_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val JANITOR_UUID_REGEX = Regex(
        "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})"
    )

    private val GENERIC_SITE_NAMES = setOf(
        "janitor", "janitorai", "janitor ai", "janitor.ai",
        "chub", "chub ai", "chub.ai", "characterhub",
        "spicychat", "spicychat ai", "crushon", "crushon.ai",
        "jannyai", "janny ai", "pygmalion", "wyvern", "wyvernchat",
        "character tavern", "just a moment", "just a moment...",
        "attention required", "attention required!", "cloudflare",
        "verify you are human", "access denied", "checking your browser",
        "loading", "loading...", "cargando", "home", "characters",
        "personaje", "personaje importado", "untitled", "error", "403", "404"
    )

    /**
     * Injected into both hidden and interactive WebViews so SPA API JSON responses
     * (`fetch` / `XMLHttpRequest`) and expanded definitions are captured reliably.
     */
    const val WEB_EXTRACTOR_HOOK_JS = """
        (function() {
            try {
                if (window.__kuroNetHookInstalled) return;
                window.__kuroNetHookInstalled = true;
                window.__kuroCapturedPayloads = window.__kuroCapturedPayloads || [];

                function maybeStore(url, text) {
                    if (!text || typeof text !== 'string' || text.length < 30 || text.length > 650000) return;
                    var trimmed = text.trim();
                    if (trimmed[0] !== '{' && trimmed[0] !== '[') return;
                    var low = trimmed.toLowerCase();
                    var hits = 0;
                    if (low.indexOf('"personality"') >= 0) hits++;
                    if (low.indexOf('"first_message"') >= 0 || low.indexOf('"first_mes"') >= 0 || low.indexOf('"char_greeting"') >= 0 || low.indexOf('"greeting"') >= 0) hits++;
                    if (low.indexOf('"scenario"') >= 0 || low.indexOf('"world_scenario"') >= 0) hits++;
                    if (low.indexOf('"example_dialogs"') >= 0 || low.indexOf('"mes_example"') >= 0) hits++;
                    if (low.indexOf('"description"') >= 0 && (low.indexOf('"name"') >= 0 || low.indexOf('"char_name"') >= 0)) hits++;
                    if (low.indexOf('"definition"') >= 0 || low.indexOf('"alternate_greetings"') >= 0 || low.indexOf('"character_book"') >= 0) hits++;
                    if (hits >= 1) {
                        var list = window.__kuroCapturedPayloads;
                        if (list.indexOf(trimmed) < 0) {
                            list.push(trimmed);
                            if (list.length > 18) list.shift();
                        }
                    }
                }

                if (window.fetch) {
                    var origFetch = window.fetch;
                    window.fetch = function() {
                        var reqArg = arguments[0];
                        var url = typeof reqArg === 'string' ? reqArg : (reqArg && reqArg.url ? reqArg.url : '');
                        return origFetch.apply(this, arguments).then(function(resp) {
                            try {
                                var ct = (resp.headers && resp.headers.get('content-type')) || '';
                                if (!ct || ct.indexOf('json') >= 0 || ct.indexOf('text/plain') >= 0) {
                                    resp.clone().text().then(function(txt) {
                                        maybeStore(url, txt);
                                    }).catch(function(){});
                                }
                            } catch (e) {}
                            return resp;
                        });
                    };
                }

                if (window.XMLHttpRequest) {
                    var origOpen = XMLHttpRequest.prototype.open;
                    var origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        this.__kuroUrl = url || '';
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        var self = this;
                        try {
                            self.addEventListener('load', function() {
                                try {
                                    if (self.responseType === '' || self.responseType === 'text') {
                                        maybeStore(self.__kuroUrl || '', self.responseText);
                                    } else if (self.responseType === 'json' && self.response) {
                                        maybeStore(self.__kuroUrl || '', JSON.stringify(self.response));
                                    }
                                } catch (e) {}
                            });
                        } catch (e) {}
                        return origSend.apply(this, arguments);
                    };
                }
            } catch (e) {}
        })();
    """

    private const val WEB_PROBE_AND_DUMP_JS = """
        (function() {
            try {
                // Auto-accept simple 18+/cookie gates and expand character definition accordions
                var btns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"], summary'));
                for (var i = 0; i < btns.length; i++) {
                    var b = btns[i];
                    if (!b || (b.dataset && b.dataset.kuroClicked)) continue;
                    var txt = (b.innerText || b.textContent || '').trim().toLowerCase();
                    if (!txt || txt.length > 48) continue;
                    var isGate = (txt === 'i am 18 or older' || txt === 'i am over 18' || txt === 'yes, i am 18+' || txt === 'enter site' || txt === 'soy mayor de 18' || txt === 'accept all');
                    var isDefExpand = (txt.indexOf('character definition') >= 0 || txt.indexOf('show definition') >= 0 || txt.indexOf('view definition') >= 0 || txt.indexOf('ver definición') >= 0 || txt.indexOf('mostrar definición') >= 0);
                    if (isGate || isDefExpand) {
                        try {
                            if (b.dataset) b.dataset.kuroClicked = '1';
                            b.click();
                        } catch (e) {}
                    }
                }

                // Trigger same-origin JanitorAI API fetch inside browser session if nothing captured yet
                var captured = window.__kuroCapturedPayloads || [];
                var host = (window.location && window.location.hostname || '').toLowerCase();
                if (captured.length === 0 && host.indexOf('janitorai') >= 0 && !window.__kuroJanitorFetchStarted) {
                    var m = (window.location.pathname || '').match(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i);
                    if (m && m[0]) {
                        window.__kuroJanitorFetchStarted = true;
                        var uid = m[0];
                        var endpoints = [
                            '/hampter/characters/' + uid,
                            'https://kim.janitorai.com/characters/' + uid
                        ];
                        endpoints.forEach(function(ep) {
                            try {
                                window.fetch(ep, { credentials: 'include' }).catch(function(){});
                            } catch (e) {}
                        });
                    }
                }

                var title = document.title || '';
                var bodyTxt = (document.body && document.body.innerText) ? document.body.innerText.trim() : '';
                var html = document.documentElement ? document.documentElement.outerHTML : '';
                return JSON.stringify({
                    t: title,
                    len: bodyTxt.length,
                    captured: window.__kuroCapturedPayloads || [],
                    h: html
                });
            } catch (e) {
                return JSON.stringify({ t: '', len: 0, captured: [], h: '' });
            }
        })();
    """

    fun normalizeUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.contains("://")) trimmed else "https://$trimmed"
    }

    suspend fun importFromUrl(
        context: Context,
        rawUrl: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<AiChatLinkImportResult> {
        return when (val outcome = importFromUrlDetailed(context, rawUrl, nowMs = nowMs)) {
            is AiChatLinkImportOutcome.Success -> Result.success(outcome.result)
            is AiChatLinkImportOutcome.NeedsInteractiveVerification ->
                Result.failure(IllegalArgumentException(outcome.reason))
            is AiChatLinkImportOutcome.Failure ->
                Result.failure(IllegalArgumentException(outcome.message))
        }
    }

    suspend fun importFromUrlDetailed(
        context: Context,
        rawUrl: String,
        onProgress: (String) -> Unit = {},
        nowMs: Long = System.currentTimeMillis()
    ): AiChatLinkImportOutcome = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl)
        if (!AiChatUrlValidator.isValidHttpUrl(normalized)) {
            return@withContext AiChatLinkImportOutcome.Failure(
                "Introduce un enlace http:// o https:// válido."
            )
        }
        val uri = runCatching { URI(normalized) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty()

        // 1. Fast API path for Chub.ai / CharacterHub
        if (host.contains("chub.ai") || host.contains("characterhub.org")) {
            onProgress("Consultando API pública de Chub…")
            tryChubApi(context, uri, nowMs)?.let {
                return@withContext AiChatLinkImportOutcome.Success(it)
            }
        }

        // 1b. Fast cookie-backed API path for JanitorAI (succeeds directly when Cloudflare cookies exist)
        if (host.contains("janitorai")) {
            onProgress("Consultando datos del personaje en JanitorAI…")
            tryJanitorApi(context, normalized, uri, nowMs)?.let {
                return@withContext AiChatLinkImportOutcome.Success(it)
            }
        }

        // 2. Direct HTTP fetch (direct JSON, PNG character card, or static/SSR HTML)
        onProgress("Descargando página o tarjeta…")
        val directFetch = fetchBytes(context, normalized)
        var sawHttpChallenge = false
        if (directFetch != null) {
            val (code, contentType, bytes) = directFetch

            // 2a. PNG character card (tEXt / zTXt / iTXt)
            if (contentType.contains("image/png", ignoreCase = true) || isPngBytes(bytes)) {
                val embeddedJson = extractPngCharacterCardJson(bytes)
                if (!embeddedJson.isNullOrBlank()) {
                    val parsed = AiChatCharacterImportParser.parseCharacters(
                        rawText = embeddedJson,
                        fallbackName = deriveFallbackNameFromUrl(normalized),
                        nowMs = nowMs
                    )
                    if (parsed.isSuccess) {
                        val chars = parsed.getOrThrow().map { assignFreshId(it) }
                        if (chars.any { isMeaningfulExtractedCharacter(it) }) {
                            return@withContext AiChatLinkImportOutcome.Success(
                                AiChatLinkImportResult(
                                    characters = chars,
                                    avatarBytes = bytes.takeIf { it.size <= AI_CHAT_MAX_MEDIA_BYTES },
                                    avatarMimeType = "image/png",
                                    sourceHost = host
                                )
                            )
                        }
                    }
                }
            }

            // 2b. Direct JSON response
            val textSample = if (bytes.size <= AI_CHAT_MAX_IMPORT_BYTES) {
                bytes.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            } else ""

            if (contentType.contains("application/json", ignoreCase = true) ||
                textSample.startsWith("{") ||
                textSample.startsWith("[")
            ) {
                if (textSample.isNotEmpty()) {
                    val parsed = AiChatCharacterImportParser.parseCharacters(
                        rawText = textSample,
                        fallbackName = deriveFallbackNameFromUrl(normalized),
                        nowMs = nowMs
                    )
                    if (parsed.isSuccess) {
                        val chars = parsed.getOrThrow().map { assignFreshId(it) }
                        if (chars.any { isMeaningfulExtractedCharacter(it) }) {
                            return@withContext AiChatLinkImportOutcome.Success(
                                AiChatLinkImportResult(
                                    characters = chars,
                                    sourceHost = host
                                )
                            )
                        }
                    }
                }
            }

            // 2c. SSR HTML parsing if not blocked by Cloudflare / challenge
            val isChallenge = code in setOf(401, 403, 429, 503) || looksLikeChallengeHtml(textSample)
            if (isChallenge) sawHttpChallenge = true
            if (code in 200..299 && !isChallenge && textSample.isNotEmpty()) {
                val htmlParsed = parseHtmlToCharacter(textSample, normalized, nowMs)
                if (htmlParsed != null && isMeaningfulExtractedCharacter(htmlParsed.character)) {
                    onProgress("Descargando avatar del personaje…")
                    val avatarDownload = htmlParsed.avatarUrl?.let { fetchAvatarBytes(context, it, normalized) }
                    return@withContext AiChatLinkImportOutcome.Success(
                        AiChatLinkImportResult(
                            characters = listOf(assignFreshId(htmlParsed.character)),
                            avatarBytes = avatarDownload?.first,
                            avatarMimeType = avatarDownload?.second,
                            sourceHost = host
                        )
                    )
                }
            }
        }

        // 3. HiddenWebViewHost with live fetch/XHR interception & SPA hydration
        onProgress("Cargando web real para extraer la ficha del bot…")
        val hiddenSnapshot = fetchHydratedStateViaHiddenWebView(context, normalized)
        if (hiddenSnapshot != null) {
            // 3a. Try Janitor API again now that HiddenWebViewHost may have solved CF cookies
            if (host.contains("janitorai")) {
                tryJanitorApi(context, normalized, uri, nowMs)?.let {
                    return@withContext AiChatLinkImportOutcome.Success(it)
                }
            }

            // 3b. Parse intercepted fetch/XHR payloads + hydrated DOM
            val parsed = parseCapturedPayloadsAndHtml(
                html = hiddenSnapshot.html,
                capturedPayloads = hiddenSnapshot.capturedPayloads,
                pageUrl = normalized,
                nowMs = nowMs
            )
            if (parsed != null && isMeaningfulExtractedCharacter(parsed.character)) {
                onProgress("Descargando avatar del personaje…")
                val avatarDownload = parsed.avatarUrl?.let { fetchAvatarBytes(context, it, normalized) }
                return@withContext AiChatLinkImportOutcome.Success(
                    AiChatLinkImportResult(
                        characters = listOf(assignFreshId(parsed.character)),
                        avatarBytes = avatarDownload?.first,
                        avatarMimeType = avatarDownload?.second,
                        sourceHost = host
                    )
                )
            }

            if (hiddenSnapshot.sawChallenge) {
                return@withContext AiChatLinkImportOutcome.NeedsInteractiveVerification(
                    url = normalized,
                    reason = "La web pide verificación humana (Cloudflare / +18). Complétala aquí y el personaje se extraerá automáticamente."
                )
            }
        }

        // If Cloudflare / bot check or SPA wall prevented hidden extraction on known dynamic sites,
        // offer interactive in-app browser verification so the user can actually load & extract it.
        if (sawHttpChallenge ||
            host.contains("janitorai") ||
            host.contains("spicychat") ||
            host.contains("jannyai") ||
            host.contains("crushon") ||
            host.contains("wyvern") ||
            host.contains("pygmalion")
        ) {
            return@withContext AiChatLinkImportOutcome.NeedsInteractiveVerification(
                url = normalized,
                reason = "La página requiere verificación o carga completa en navegador. Espera a que aparezca el personaje o resuelve el captcha."
            )
        }

        AiChatLinkImportOutcome.Failure(
            "No se encontró información de personaje en ese enlace. Verifica que sea público o importa su JSON / tarjeta PNG."
        )
    }

    /**
     * Called from the interactive verification WebView dialog either automatically while polling
     * or when the user manually taps "Extraer ahora".
     */
    suspend fun tryExtractFromLiveWebView(
        webView: WebView,
        pageUrl: String,
        allowNetworkApiAssist: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): AiChatLinkImportResult? {
        val context = webView.context.applicationContext
        val uri = runCatching { URI(pageUrl) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty()

        val snapshot = withContext(Dispatchers.Main) {
            runCatching {
                webView.evaluateJavascript(WEB_EXTRACTOR_HOOK_JS, null)
            }
            val raw = evaluateJsString(webView, WEB_PROBE_AND_DUMP_JS)
            HiddenWebViewHost.flushCookies()
            decodeSnapshot(raw)
        }

        return withContext(Dispatchers.IO) {
            if (allowNetworkApiAssist && host.contains("janitorai")) {
                tryJanitorApi(context, pageUrl, uri, nowMs)?.let { return@withContext it }
            }

            if (snapshot != null && !looksLikeChallengeHtml(snapshot.html) && !looksLikeChallengeHtml(snapshot.title)) {
                val parsed = parseCapturedPayloadsAndHtml(
                    html = snapshot.html,
                    capturedPayloads = snapshot.capturedPayloads,
                    pageUrl = pageUrl,
                    nowMs = nowMs
                )
                if (parsed != null && isMeaningfulExtractedCharacter(parsed.character)) {
                    val avatarDownload = parsed.avatarUrl?.let { fetchAvatarBytes(context, it, pageUrl) }
                    return@withContext AiChatLinkImportResult(
                        characters = listOf(assignFreshId(parsed.character)),
                        avatarBytes = avatarDownload?.first,
                        avatarMimeType = avatarDownload?.second,
                        sourceHost = host
                    )
                }
            }
            null
        }
    }

    internal data class ParsedHtmlCharacter(
        val character: AiChatCharacter,
        val avatarUrl: String? = null
    )

    internal fun parseCapturedPayloadsAndHtml(
        html: String,
        capturedPayloads: List<String>,
        pageUrl: String,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedHtmlCharacter? {
        val doc = if (html.isNotBlank()) runCatching { Jsoup.parse(html, pageUrl) }.getOrNull() else null
        val ogTitle = doc?.let { extractCleanPageTitle(it) }.orEmpty()
        val ogImage = doc?.let { extractMetaOrDomAvatarUrl(it, pageUrl) }

        var bestPayloadParsed: ParsedHtmlCharacter? = null
        var bestScore = -1

        for (rawJson in capturedPayloads) {
            val el = runCatching { AiChatJson.parseToJsonElement(rawJson) }.getOrNull() ?: continue
            val candidateObj = findBestCharacterJsonObject(el) ?: continue
            val charRes = AiChatCharacterImportParser.parseSingleCharacter(
                candidateObj.toString(),
                fallbackName = ogTitle.takeUnless { isGenericSiteName(it) } ?: deriveFallbackNameFromUrl(pageUrl),
                nowMs = nowMs
            )
            if (charRes.isSuccess) {
                val c = charRes.getOrThrow()
                if (!isMeaningfulExtractedCharacter(c)) continue
                val score = scoreCharacterRichness(c)
                if (score > bestScore) {
                    bestScore = score
                    val avatarFromJson = extractAvatarUrlFromJson(candidateObj, pageUrl) ?: ogImage
                    bestPayloadParsed = ParsedHtmlCharacter(c, avatarFromJson)
                }
            }
        }

        val htmlParsed = if (html.isNotBlank()) parseHtmlToCharacter(html, pageUrl, nowMs) else null
        val validHtmlParsed = htmlParsed?.takeIf { isMeaningfulExtractedCharacter(it.character) }

        return when {
            bestPayloadParsed != null && validHtmlParsed != null -> {
                if (scoreCharacterRichness(bestPayloadParsed.character) >= scoreCharacterRichness(validHtmlParsed.character)) {
                    bestPayloadParsed.copy(avatarUrl = bestPayloadParsed.avatarUrl ?: validHtmlParsed.avatarUrl)
                } else {
                    validHtmlParsed
                }
            }
            bestPayloadParsed != null -> bestPayloadParsed
            else -> validHtmlParsed
        }
    }

    internal fun parseHtmlToCharacter(
        html: String,
        pageUrl: String,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedHtmlCharacter? {
        if (html.isBlank() || looksLikeChallengeHtml(html)) return null
        val doc = runCatching { Jsoup.parse(html, pageUrl) }.getOrNull() ?: return null
        val fallbackName = deriveFallbackNameFromUrl(pageUrl)

        val ogTitle = extractCleanPageTitle(doc)
        val rawOgDesc = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim().orEmpty()
            .ifBlank { doc.selectFirst("meta[name=description]")?.attr("content")?.trim().orEmpty() }
        val ogDesc = rawOgDesc.takeUnless { isGenericSiteDescription(it) }.orEmpty()
        val ogImage = extractMetaOrDomAvatarUrl(doc, pageUrl)

        // Strategy A: Embedded JSON scripts (__NEXT_DATA__, application/json, ld+json, hydration payloads)
        val scriptCandidates = mutableListOf<String>()
        doc.select("script").forEach { el ->
            val id = el.id()
            val type = el.attr("type").lowercase()
            val data = el.data()
            if (data.isBlank()) return@forEach
            if (id == "__NEXT_DATA__" || id == "__NUXT_DATA__" || type.contains("json")) {
                scriptCandidates += data
            } else if (
                data.contains("first_mes") ||
                data.contains("first_message") ||
                data.contains("char_greeting") ||
                data.contains("\"personality\"")
            ) {
                extractEmbeddedJsonStrings(data).forEach { scriptCandidates += it }
            }
        }

        var bestEmbedded: ParsedHtmlCharacter? = null
        var bestScore = -1
        for (rawJson in scriptCandidates) {
            val el = runCatching { AiChatJson.parseToJsonElement(rawJson) }.getOrNull() ?: continue
            val candidateObj = findBestCharacterJsonObject(el) ?: continue
            val charRes = AiChatCharacterImportParser.parseSingleCharacter(
                candidateObj.toString(),
                fallbackName = ogTitle.takeUnless { isGenericSiteName(it) } ?: fallbackName,
                nowMs = nowMs
            )
            if (charRes.isSuccess) {
                val c = charRes.getOrThrow()
                if (!isMeaningfulExtractedCharacter(c)) continue
                val score = scoreCharacterRichness(c)
                if (score > bestScore) {
                    bestScore = score
                    val avatarFromJson = extractAvatarUrlFromJson(candidateObj, pageUrl) ?: ogImage
                    bestEmbedded = ParsedHtmlCharacter(c, avatarFromJson)
                }
            }
        }
        if (bestEmbedded != null && bestScore >= 2) {
            return bestEmbedded
        }

        // Strategy B: Hydrated DOM semantic extraction (JanitorAI / generic character pages)
        doc.select("script, style, noscript, svg, nav, footer").remove()
        val mainH1 = doc.select("main h1, article h1, h1")
            .firstOrNull { !isInsideNavOrHeader(it) }
            ?.text()
        val headingName = cleanSiteTitle(mainH1).takeUnless { isGenericSiteName(it) }.orEmpty()
            .ifBlank { ogTitle.takeUnless { isGenericSiteName(it) }.orEmpty() }
            .ifBlank { fallbackName.takeUnless { isGenericSiteName(it) }.orEmpty() }

        if (headingName.isBlank()) {
            return bestEmbedded
        }

        val sections = extractDomSections(doc)
        val desc = sections["description"].orEmpty()
            .ifBlank { ogDesc }
            .takeUnless { isGenericSiteDescription(it) }
            .orEmpty()
        val personality = sections["personality"].orEmpty()
        val scenario = sections["scenario"].orEmpty()
        val firstMsg = sections["first_message"].orEmpty()
        val examples = sections["example_dialogs"].orEmpty()
        val sysPrompt = sections["system_prompt"].orEmpty()

        // Require genuine character content — NEVER fabricate a character from generic page body/nav text
        val hasRealSections = personality.isNotBlank() ||
            scenario.isNotBlank() ||
            firstMsg.isNotBlank() ||
            examples.isNotBlank() ||
            sysPrompt.isNotBlank() ||
            desc.length >= 25
        if (!hasRealSections) {
            return bestEmbedded
        }

        val domCharacter = AiChatCharacter(
            id = "char_link_tmp",
            name = headingName,
            description = desc,
            personality = personality,
            behaviorInstructions = sysPrompt,
            scenario = scenario,
            firstMessage = firstMsg,
            exampleDialogues = examples,
            createdAtMs = nowMs,
            updatedAtMs = nowMs
        )
        return ParsedHtmlCharacter(domCharacter, ogImage)
    }

    /**
     * Extracts character JSON embedded inside SillyTavern / Character Card V2 & V3 PNGs
     * (`tEXt`, `iTXt`, or `zTXt` chunk with keyword `ccv3` or `chara`, Base64 encoded).
     */
    internal fun extractPngCharacterCardJson(pngBytes: ByteArray): String? {
        if (!isPngBytes(pngBytes)) return null
        var pos = 8
        var charaPayload: String? = null
        var ccv3Payload: String? = null

        while (pos + 12 <= pngBytes.size) {
            val length = readIntBE(pngBytes, pos)
            if (length < 0 || pos + 12 + length > pngBytes.size) break
            val type = String(pngBytes, pos + 4, 4, Charsets.ISO_8859_1)
            val dataStart = pos + 8
            val dataEnd = dataStart + length

            if (type == "tEXt") {
                val zeroIdx = indexOfByte(pngBytes, 0, dataStart, dataEnd)
                if (zeroIdx > dataStart) {
                    val key = String(pngBytes, dataStart, zeroIdx - dataStart, Charsets.ISO_8859_1).lowercase()
                    if (key == "chara" || key == "ccv3") {
                        val b64 = String(pngBytes, zeroIdx + 1, dataEnd - zeroIdx - 1, Charsets.ISO_8859_1)
                        val decoded = decodeBase64Utf8(b64)
                        if (key == "ccv3" && !decoded.isNullOrBlank()) ccv3Payload = decoded
                        if (key == "chara" && !decoded.isNullOrBlank()) charaPayload = decoded
                    }
                }
            } else if (type == "zTXt") {
                val zeroIdx = indexOfByte(pngBytes, 0, dataStart, dataEnd)
                if (zeroIdx > dataStart && zeroIdx + 2 <= dataEnd) {
                    val key = String(pngBytes, dataStart, zeroIdx - dataStart, Charsets.ISO_8859_1).lowercase()
                    if (key == "chara" || key == "ccv3") {
                        val compressed = pngBytes.copyOfRange(zeroIdx + 2, dataEnd)
                        val inflated = inflateZlib(compressed)?.toString(Charsets.UTF_8)
                        val decoded = inflated?.let { decodeBase64Utf8(it) ?: it }
                        if (key == "ccv3" && !decoded.isNullOrBlank()) ccv3Payload = decoded
                        if (key == "chara" && !decoded.isNullOrBlank()) charaPayload = decoded
                    }
                }
            } else if (type == "iTXt") {
                val zero1 = indexOfByte(pngBytes, 0, dataStart, dataEnd)
                if (zero1 > dataStart && zero1 + 3 <= dataEnd) {
                    val key = String(pngBytes, dataStart, zero1 - dataStart, Charsets.ISO_8859_1).lowercase()
                    if (key == "chara" || key == "ccv3") {
                        val compFlag = pngBytes[zero1 + 1].toInt()
                        val zero2 = indexOfByte(pngBytes, 0, zero1 + 3, dataEnd)
                        val zero3 = if (zero2 >= 0) indexOfByte(pngBytes, 0, zero2 + 1, dataEnd) else -1
                        if (zero3 >= 0 && zero3 + 1 <= dataEnd) {
                            val rawSlice = pngBytes.copyOfRange(zero3 + 1, dataEnd)
                            val rawStr = if (compFlag == 1) {
                                inflateZlib(rawSlice)?.toString(Charsets.UTF_8)
                            } else {
                                rawSlice.toString(Charsets.UTF_8)
                            }
                            val decoded = rawStr?.let { decodeBase64Utf8(it) ?: it }
                            if (key == "ccv3" && !decoded.isNullOrBlank()) ccv3Payload = decoded
                            if (key == "chara" && !decoded.isNullOrBlank()) charaPayload = decoded
                        }
                    }
                }
            } else if (type == "IEND") {
                break
            }
            pos += 12 + length
        }
        return ccv3Payload ?: charaPayload
    }

    private fun tryChubApi(context: Context, uri: URI?, nowMs: Long): AiChatLinkImportResult? {
        val path = uri?.path?.trim('/') ?: return null
        val slug = when {
            path.startsWith("characters/") -> path.removePrefix("characters/")
            else -> return null
        }.trim('/')
        if (slug.isBlank()) return null

        val apiUrl = "https://api.chub.ai/api/characters/$slug?full=true"
        val (_, _, bytes) = fetchBytes(context, apiUrl, acceptHeader = "application/json") ?: return null
        val rawText = bytes.toString(Charsets.UTF_8)
        val root = runCatching { AiChatJson.parseToJsonElement(rawText) as? JsonObject }.getOrNull() ?: return null
        val node = root["node"] as? JsonObject ?: root
        val definition = node["definition"] as? JsonObject ?: node
        val mergedJson = buildJsonCharacterString(definition, node)
        val parsed = AiChatCharacterImportParser.parseCharacters(
            mergedJson,
            fallbackName = slug.substringAfterLast('/'),
            nowMs = nowMs
        )
            .getOrNull()
            ?.map { assignFreshId(it) }
            ?.filter { isMeaningfulExtractedCharacter(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        val avatarUrl = extractAvatarUrlFromJson(node, uri.toString())
        val avatar = avatarUrl?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) }
            ?.let { fetchAvatarBytes(context, it, uri.toString()) }
        return AiChatLinkImportResult(
            characters = parsed,
            avatarBytes = avatar?.first,
            avatarMimeType = avatar?.second,
            sourceHost = uri.host.orEmpty()
        )
    }

    private fun tryJanitorApi(
        context: Context,
        pageUrl: String,
        uri: URI?,
        nowMs: Long
    ): AiChatLinkImportResult? {
        val match = JANITOR_UUID_REGEX.find(uri?.path.orEmpty().ifBlank { pageUrl }) ?: return null
        val uuid = match.groupValues[1]
        val endpoints = listOf(
            "https://janitorai.com/hampter/characters/$uuid",
            "https://kim.janitorai.com/characters/$uuid"
        )
        for (apiUrl in endpoints) {
            val res = fetchBytes(
                context = context,
                url = apiUrl,
                acceptHeader = "application/json, text/plain, */*",
                referer = pageUrl
            ) ?: continue
            val (code, _, bytes) = res
            if (code !in 200..299 || bytes.isEmpty()) continue
            val rawText = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            if (!rawText.startsWith("{")) continue

            val root = runCatching { AiChatJson.parseToJsonElement(rawText) as? JsonObject }.getOrNull() ?: continue
            val charObj = findBestCharacterJsonObject(root) ?: root
            val parsed = AiChatCharacterImportParser.parseCharacters(
                rawText = charObj.toString(),
                fallbackName = deriveFallbackNameFromUrl(pageUrl),
                nowMs = nowMs
            ).getOrNull()
                ?.map { assignFreshId(it) }
                ?.filter { isMeaningfulExtractedCharacter(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: continue

            val avatarUrl = extractAvatarUrlFromJson(charObj, pageUrl)
                ?: extractAvatarUrlFromJson(root, pageUrl)
            val avatar = avatarUrl?.let { fetchAvatarBytes(context, it, pageUrl) }
            return AiChatLinkImportResult(
                characters = parsed,
                avatarBytes = avatar?.first,
                avatarMimeType = avatar?.second,
                sourceHost = uri?.host.orEmpty()
            )
        }
        return null
    }

    private fun buildJsonCharacterString(definition: JsonObject, node: JsonObject): String {
        val combined = LinkedHashMap<String, JsonElement>(definition.size + 4)
        node.forEach { (k, v) ->
            if (k in setOf("name", "description", "tagline", "personality", "scenario", "first_message", "first_mes", "example_dialogs", "alternate_greetings")) {
                combined[k] = v
            }
        }
        definition.forEach { (k, v) -> combined[k] = v }
        if (!combined.containsKey("description") && node["tagline"] is JsonPrimitive) {
            combined["description"] = node["tagline"]!!
        }
        return JsonObject(combined).toString()
    }

    private fun fetchBytes(
        context: Context,
        url: String,
        acceptHeader: String = "text/html,application/json,image/png,*/*;q=0.8",
        referer: String? = null
    ): Triple<Int, String, ByteArray>? {
        return runCatching {
            val cookies = HiddenWebViewHost.getCookiesForUrl(url)
            val ua = HiddenWebViewHost.resolveBrowserUserAgent(context).ifBlank { FALLBACK_UA }
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Accept", acceptHeader)
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            if (!referer.isNullOrBlank()) {
                reqBuilder.header("Referer", referer)
                runCatching {
                    val u = URI(referer)
                    if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) {
                        reqBuilder.header("Origin", "${u.scheme}://${u.host}")
                    }
                }
            }
            if (cookies.isNotBlank()) {
                reqBuilder.header("Cookie", cookies)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val cType = resp.header("Content-Type").orEmpty()
                val body = resp.body ?: return@use Triple(resp.code, cType, ByteArray(0))
                val buf = ByteArray(16 * 1024)
                val out = ByteArrayOutputStream()
                var total = 0
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > AI_CHAT_MAX_MEDIA_BYTES) break
                        out.write(buf, 0, read)
                    }
                }
                Triple(resp.code, cType, out.toByteArray())
            }
        }.getOrNull()
    }

    private fun fetchAvatarBytes(
        context: Context,
        url: String,
        referer: String?
    ): Pair<ByteArray, String>? {
        val (code, contentType, bytes) = fetchBytes(
            context = context,
            url = url,
            acceptHeader = "image/webp,image/png,image/jpeg,*/*",
            referer = referer
        ) ?: return null
        if (code !in 200..299 || bytes.isEmpty() || bytes.size > AI_CHAT_MAX_MEDIA_BYTES) return null
        val lower = contentType.lowercase()
        val isImage = lower.startsWith("image/") ||
            isPngBytes(bytes) ||
            (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) ||
            (bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WEBP")
        return if (isImage) bytes to contentType else null
    }

    private data class HydratedWebSnapshot(
        val title: String,
        val html: String,
        val capturedPayloads: List<String>,
        val sawChallenge: Boolean
    )

    private fun decodeSnapshot(raw: String?): HydratedWebSnapshot? {
        if (raw.isNullOrBlank()) return null
        val obj = runCatching { AiChatJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        val title = (obj["t"] as? JsonPrimitive)?.content.orEmpty()
        val html = (obj["h"] as? JsonPrimitive)?.content.orEmpty()
        val captured = (obj["captured"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
            .orEmpty()
        val sawChallenge = looksLikeChallengeHtml(title) || looksLikeChallengeHtml(html)
        return HydratedWebSnapshot(title = title, html = html, capturedPayloads = captured, sawChallenge = sawChallenge)
    }

    private suspend fun fetchHydratedStateViaHiddenWebView(
        context: Context,
        url: String
    ): HydratedWebSnapshot? {
        return withContext(Dispatchers.Main) {
            val attached = runCatching {
                HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
            }.getOrNull() ?: return@withContext null

            try {
                val webView = attached.webView
                val pageFinished = AtomicBoolean(false)
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, startedUrl: String?, favicon: Bitmap?) {
                        view?.evaluateJavascript(WEB_EXTRACTOR_HOOK_JS, null)
                    }

                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        pageFinished.set(true)
                        view?.evaluateJavascript(WEB_EXTRACTOR_HOOK_JS, null)
                    }
                }
                webView.loadUrl(url)

                val deadline = System.currentTimeMillis() + 24_000L
                var sawChallenge = false
                var bestSnapshot: HydratedWebSnapshot? = null
                var readyTicks = 0

                while (System.currentTimeMillis() < deadline) {
                    delay(650L)
                    webView.evaluateJavascript(WEB_EXTRACTOR_HOOK_JS, null)
                    val raw = evaluateJsString(webView, WEB_PROBE_AND_DUMP_JS)
                    val snap = decodeSnapshot(raw) ?: continue
                    if (snap.sawChallenge) {
                        sawChallenge = true
                        readyTicks = 0
                        continue
                    }

                    // Did we already intercept a meaningful character JSON or meaningful DOM?
                    val parsedNow = parseCapturedPayloadsAndHtml(
                        html = snap.html,
                        capturedPayloads = snap.capturedPayloads,
                        pageUrl = url
                    )
                    if (parsedNow != null && isMeaningfulExtractedCharacter(parsedNow.character)) {
                        bestSnapshot = snap
                        // If we got full fields from captured API JSON or rich DOM, give one brief beat for avatar/definition expansion then return
                        val richness = scoreCharacterRichness(parsedNow.character)
                        if (richness >= 4 || (pageFinished.get() && readyTicks >= 1)) {
                            HiddenWebViewHost.flushCookies()
                            return@withContext snap
                        }
                        readyTicks++
                    } else if (snap.html.isNotBlank()) {
                        bestSnapshot = snap
                    }
                }
                HiddenWebViewHost.flushCookies()
                bestSnapshot?.copy(sawChallenge = bestSnapshot.sawChallenge || sawChallenge)
                    ?: if (sawChallenge) HydratedWebSnapshot("", "", emptyList(), true) else null
            } finally {
                attached.cleanup()
            }
        }
    }

    private suspend fun evaluateJsString(webView: WebView, script: String): String? =
        suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(script) { raw ->
                val decoded = decodeJsEvaluatedString(raw)
                if (cont.isActive) cont.resume(decoded)
            }
        }

    private fun decodeJsEvaluatedString(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return runCatching {
            val el = AiChatJson.parseToJsonElement(raw)
            (el as? JsonPrimitive)?.content ?: el.toString()
        }.getOrElse { raw }
    }

    private fun findBestCharacterJsonObject(root: JsonElement): JsonObject? {
        var bestObj: JsonObject? = null
        var bestScore = -1

        fun visit(el: JsonElement, depth: Int) {
            if (depth > 12) return
            when (el) {
                is JsonObject -> {
                    val keysLower = el.keys.map { it.lowercase() }.toSet()
                    val hasName = "name" in keysLower || "char_name" in keysLower || "character_name" in keysLower
                    val fieldHits = listOf(
                        "personality", "char_persona", "description", "first_mes", "first_message",
                        "firstmessage", "char_greeting", "greeting", "scenario", "world_scenario",
                        "mes_example", "example_dialogs", "example_dialogues",
                        "alternate_greetings", "system_prompt", "definition"
                    ).count { it in keysLower }

                    val candidateScore = fieldHits * 2 + (if (hasName) 2 else 0)
                    if (fieldHits >= 1 && (hasName || fieldHits >= 2) && candidateScore > bestScore) {
                        bestScore = candidateScore
                        bestObj = el
                    }
                    el.values.forEach { child -> visit(child, depth + 1) }
                }
                is JsonArray -> el.take(40).forEach { child -> visit(child, depth + 1) }
                else -> Unit
            }
        }
        visit(root, 0)
        return bestObj
    }

    private fun extractEmbeddedJsonStrings(scriptData: String): List<String> {
        val out = mutableListOf<String>()
        var searchFrom = 0
        val markers = listOf("first_mes", "first_message", "char_greeting", "\"personality\"")
        for (marker in markers) {
            val idx = scriptData.indexOf(marker, searchFrom)
            if (idx < 0) continue
            val objStart = scriptData.lastIndexOf('{', idx)
            if (objStart >= 0) {
                var depth = 0
                var inStr = false
                var escaped = false
                var end = -1
                val limit = (objStart + 300_000).coerceAtMost(scriptData.length)
                for (i in objStart until limit) {
                    val ch = scriptData[i]
                    if (escaped) {
                        escaped = false
                        continue
                    }
                    if (ch == '\\' && inStr) {
                        escaped = true
                        continue
                    }
                    if (ch == '"') {
                        inStr = !inStr
                        continue
                    }
                    if (!inStr) {
                        if (ch == '{') depth++
                        else if (ch == '}') {
                            depth--
                            if (depth == 0) {
                                end = i
                                break
                            }
                        }
                    }
                }
                if (end > objStart) {
                    out += scriptData.substring(objStart, end + 1)
                }
            }
            searchFrom = idx + marker.length
        }
        return out
    }

    private fun extractDomSections(doc: org.jsoup.nodes.Document): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val candidates = doc.select(
            "h2, h3, h4, dt, summary, strong, label, button, [role=button], [class*=title], [class*=heading], [class*=label]"
        )
        for (heading in candidates) {
            val label = heading.text().trim().lowercase()
            if (label.length > 52) continue
            val key = when {
                label == "personality" || label.startsWith("personality") || label.contains("personalidad") -> "personality"
                label == "scenario" || label.startsWith("scenario") || label.contains("escenario") -> "scenario"
                label.contains("first message") || label.contains("initial message") || label == "greeting" || label.contains("primer mensaje") -> "first_message"
                label.contains("example dialog") || label.contains("diálogo") -> "example_dialogs"
                label.contains("system prompt") || label.contains("instrucciones") -> "system_prompt"
                label == "description" || label.contains("character bio") || label == "bio" || label.contains("descripción") -> "description"
                else -> null
            } ?: continue

            val siblingText = heading.nextElementSibling()?.text()?.trim().orEmpty()
                .ifBlank { heading.parent()?.nextElementSibling()?.text()?.trim().orEmpty() }
            if (siblingText.isNotBlank() &&
                !isGenericSiteDescription(siblingText) &&
                !result.containsKey(key)
            ) {
                result[key] = siblingText
            }
        }
        return result
    }

    private fun extractCleanPageTitle(doc: org.jsoup.nodes.Document): String {
        val candidates = listOfNotNull(
            doc.selectFirst("meta[property=og:title]")?.attr("content"),
            doc.selectFirst("meta[name=twitter:title]")?.attr("content"),
            doc.select("main h1, article h1, h1").firstOrNull { !isInsideNavOrHeader(it) }?.text(),
            doc.title()
        )
        for (raw in candidates) {
            val cleaned = cleanSiteTitle(raw)
            if (cleaned.isNotBlank() && !isGenericSiteName(cleaned)) {
                return cleaned
            }
        }
        return ""
    }

    private fun extractMetaOrDomAvatarUrl(doc: org.jsoup.nodes.Document, pageUrl: String): String? {
        val metaImg = doc.selectFirst("meta[property=og:image]")?.absUrl("content")?.trim()
            ?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) && !looksLikeGenericSiteAsset(it) }
            ?: doc.selectFirst("meta[name=twitter:image]")?.absUrl("content")?.trim()
                ?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) && !looksLikeGenericSiteAsset(it) }
        if (metaImg != null) return metaImg

        return doc.select("img[src]").firstOrNull { img ->
            val alt = img.attr("alt").lowercase()
            val cls = img.className().lowercase()
            val src = img.absUrl("src")
            AiChatUrlValidator.isValidHttpUrl(src) &&
                !looksLikeGenericSiteAsset(src) &&
                (src.contains("bot-avatars") ||
                    alt.contains("avatar") ||
                    alt.contains("character") ||
                    cls.contains("avatar") ||
                    src.contains("avatar"))
        }?.absUrl("src")
    }

    private fun extractAvatarUrlFromJson(obj: JsonObject, pageUrl: String): String? {
        val keys = listOf("avatar", "avatar_url", "max_res_url", "image", "image_url", "thumbnail", "picture")
        for (key in keys) {
            val el = obj[key] as? JsonPrimitive ?: continue
            val v = el.content.trim()
            if (v.isBlank() || v == "null") continue
            if ((v.startsWith("http://") || v.startsWith("https://")) && !looksLikeGenericSiteAsset(v)) {
                return v
            }
            if (pageUrl.contains("janitorai", ignoreCase = true) && !v.contains('/')) {
                return "https://ella.janitorai.com/bot-avatars/$v"
            }
        }
        return null
    }

    private fun looksLikeGenericSiteAsset(url: String): Boolean {
        val low = url.lowercase()
        return low.contains("favicon") ||
            low.endsWith("/logo.png") ||
            low.endsWith("/logo.svg") ||
            low.contains("og-image") ||
            low.contains("janitorai.com/assets/")
    }

    private fun isInsideNavOrHeader(el: Element): Boolean {
        var cur: Element? = el
        while (cur != null) {
            val tag = cur.tagName().lowercase()
            if (tag == "nav" || tag == "header" || tag == "footer") return true
            cur = cur.parent()
        }
        return false
    }

    private fun scoreCharacterRichness(c: AiChatCharacter): Int {
        var s = 0
        if (c.name.isNotBlank() && !isGenericSiteName(c.name)) s += 1
        if (c.description.isNotBlank() && !isGenericSiteDescription(c.description)) s += 1
        if (c.personality.isNotBlank()) s += 2
        if (c.scenario.isNotBlank()) s += 1
        if (c.firstMessage.isNotBlank()) s += 2
        if (c.alternateGreetings.isNotEmpty()) s += 1
        if (c.exampleDialogues.isNotBlank()) s += 1
        return s
    }

    internal fun isMeaningfulExtractedCharacter(c: AiChatCharacter): Boolean {
        if (c.name.isBlank() || isGenericSiteName(c.name)) return false
        val hasCoreField = c.personality.isNotBlank() ||
            c.firstMessage.isNotBlank() ||
            c.scenario.isNotBlank() ||
            c.exampleDialogues.isNotBlank() ||
            c.behaviorInstructions.isNotBlank()
        if (hasCoreField) return true
        val desc = c.description.trim()
        return desc.length >= 25 && !isGenericSiteDescription(desc)
    }

    private fun isGenericSiteName(rawName: String): Boolean {
        val clean = rawName.trim().lowercase()
        if (clean.isEmpty()) return true
        if (clean in GENERIC_SITE_NAMES) return true
        return clean.startsWith("just a moment") ||
            clean.startsWith("attention required") ||
            clean.startsWith("janitorai") ||
            clean == "janitor"
    }

    private fun isGenericSiteDescription(text: String): Boolean {
        val low = text.trim().lowercase()
        if (low.isEmpty()) return true
        return low.contains("enable javascript and cookies") ||
            low.contains("checking if the site connection is secure") ||
            low.contains("verify you are human") ||
            low.contains("ray id:") ||
            low.contains("janitorai is an ai character platform") ||
            low.contains("create and chat with ai characters") ||
            (low.contains("sign up") && low.contains("log in") && low.length < 220)
    }

    private fun assignFreshId(character: AiChatCharacter): AiChatCharacter =
        character.copy(id = "char_${UUID.randomUUID().toString().replace("-", "").take(14)}")

    private fun cleanSiteTitle(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isBlank()) return ""
        return cleaned
            .replace(Regex("\\s*[|\\-–—]\\s*(Janitor\\s*AI|Chub\\s*AI|CharacterHub|SpicyChat|Janny\\s*AI).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^Chat with\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun deriveFallbackNameFromUrl(url: String): String {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        val last = path.trimEnd('/').substringAfterLast('/').substringBefore('.')
        if (last.isBlank()) return "Personaje"
        // Extract slug name after "_character-" if JanitorAI URL format
        val afterMarker = last.substringAfter("_character-", "")
        if (afterMarker.isNotBlank()) {
            return afterMarker
                .replace('-', ' ')
                .replace('_', ' ')
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        if (JANITOR_UUID_REGEX.matches(last)) return "Personaje"
        if (last.length > 60 && last.count { it == '-' } >= 4) return "Personaje"
        return last
            .replace(Regex("_[a-f0-9]{6,}$", RegexOption.IGNORE_CASE), "")
            .replace('-', ' ')
            .replace('_', ' ')
            .trim()
            .ifEmpty { "Personaje" }
    }

    private fun looksLikeChallengeHtml(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("just a moment") ||
            lower.contains("cf-browser-verification") ||
            lower.contains("cf-turnstile") ||
            lower.contains("challenges.cloudflare.com") ||
            lower.contains("__cf_chl_") ||
            lower.contains("checking your browser") ||
            lower.contains("verify you are human") ||
            lower.contains("review the security of your connection") ||
            lower.contains("enable javascript and cookies to continue") ||
            lower.contains("attention required! | cloudflare")
    }

    private fun isPngBytes(bytes: ByteArray): Boolean =
        bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()

    private fun readIntBE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun indexOfByte(bytes: ByteArray, target: Byte, start: Int, end: Int): Int {
        for (i in start until end) {
            if (bytes[i] == target) return i
        }
        return -1
    }

    private fun decodeBase64Utf8(b64: String): String? = runCatching {
        val clean = b64.trim().replace("\r", "").replace("\n", "")
        String(Base64.getDecoder().decode(clean), Charsets.UTF_8)
    }.getOrNull()

    private fun inflateZlib(data: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (!inflater.finished()) {
            val count = inflater.inflate(buf)
            if (count == 0 && inflater.needsInput()) break
            if (count > 0) out.write(buf, 0, count)
        }
        inflater.end()
        out.toByteArray()
    }.getOrNull()
}
