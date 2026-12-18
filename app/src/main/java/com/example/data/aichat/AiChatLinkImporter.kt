package com.example.data.aichat

import android.content.Context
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

/**
 * Imports AI chat characters directly from public URLs:
 * - Direct character JSON links & SillyTavern/V2/V3 PNG cards (`chara` / `ccv3` metadata)
 * - Chub.ai public character API/pages
 * - JanitorAI & other public character pages (with automatic HiddenWebViewHost hydration/Cloudflare fallback)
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

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    fun normalizeUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.contains("://")) trimmed else "https://$trimmed"
    }

    suspend fun importFromUrl(
        context: Context,
        rawUrl: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<AiChatLinkImportResult> = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl)
        if (!AiChatUrlValidator.isValidHttpUrl(normalized)) {
            return@withContext Result.failure(
                IllegalArgumentException("Introduce un enlace http:// o https:// válido.")
            )
        }
        val uri = runCatching { URI(normalized) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty()

        // 1. Fast path for Chub.ai / CharacterHub character pages
        if (host.contains("chub.ai") || host.contains("characterhub.org")) {
            tryChubApi(uri, nowMs)?.let { return@withContext Result.success(it) }
        }

        // 2. Direct HTTP fetch (JSON, PNG character card, or static/SSR HTML)
        val directFetch = fetchBytes(normalized)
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
                        return@withContext Result.success(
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
                        return@withContext Result.success(
                            AiChatLinkImportResult(
                                characters = chars,
                                sourceHost = host
                            )
                        )
                    }
                }
            }

            // 2c. HTML parsing if response wasn't a challenge block
            val isChallenge = code in setOf(403, 429, 503) || looksLikeChallengeHtml(textSample)
            if (code in 200..299 && !isChallenge && textSample.isNotEmpty()) {
                val htmlParsed = parseHtmlToCharacter(textSample, normalized, nowMs)
                if (htmlParsed != null && hasMeaningfulCharacterBody(htmlParsed.character)) {
                    val avatarDownload = htmlParsed.avatarUrl?.let { fetchAvatarBytes(it) }
                    return@withContext Result.success(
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

        // 3. HiddenWebViewHost fallback for JS-hydrated SPAs (JanitorAI, etc.) or Cloudflare
        val rendered = fetchRenderedHtmlViaWebView(context, normalized)
        if (!rendered.isNullOrBlank() && !looksLikeChallengeHtml(rendered)) {
            val htmlParsed = parseHtmlToCharacter(rendered, normalized, nowMs)
            if (htmlParsed != null) {
                val avatarDownload = htmlParsed.avatarUrl?.let { fetchAvatarBytes(it) }
                return@withContext Result.success(
                    AiChatLinkImportResult(
                        characters = listOf(assignFreshId(htmlParsed.character)),
                        avatarBytes = avatarDownload?.first,
                        avatarMimeType = avatarDownload?.second,
                        sourceHost = host
                    )
                )
            }
        }

        Result.failure(
            IllegalArgumentException(
                "No se pudo extraer un personaje público de ese enlace. Verifica que sea una página pública accesible o importa su JSON."
            )
        )
    }

    internal data class ParsedHtmlCharacter(
        val character: AiChatCharacter,
        val avatarUrl: String? = null
    )

    internal fun parseHtmlToCharacter(
        html: String,
        pageUrl: String,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedHtmlCharacter? {
        if (html.isBlank()) return null
        val doc = runCatching { Jsoup.parse(html, pageUrl) }.getOrNull() ?: return null
        val fallbackName = deriveFallbackNameFromUrl(pageUrl)

        val ogTitle = cleanSiteTitle(
            doc.selectFirst("meta[property=og:title]")?.attr("content")
                ?: doc.selectFirst("meta[name=twitter:title]")?.attr("content")
                ?: doc.selectFirst("h1")?.text()
                ?: doc.title()
        )
        val ogDesc = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim().orEmpty()
            .ifBlank { doc.selectFirst("meta[name=description]")?.attr("content")?.trim().orEmpty() }
        val ogImage = doc.selectFirst("meta[property=og:image]")?.absUrl("content")?.trim()
            ?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) }
            ?: doc.selectFirst("meta[name=twitter:image]")?.absUrl("content")?.trim()
                ?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) }

        // Strategy A: Embedded JSON scripts (__NEXT_DATA__, application/json, ld+json, hydration payloads)
        val scriptCandidates = mutableListOf<String>()
        doc.select("script").forEach { el ->
            val id = el.id()
            val type = el.attr("type").lowercase()
            val data = el.data()
            if (data.isBlank()) return@forEach
            if (id == "__NEXT_DATA__" || type.contains("json")) {
                scriptCandidates += data
            } else if (data.contains("first_mes") || data.contains("first_message") || data.contains("personality")) {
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
                fallbackName = ogTitle.ifBlank { fallbackName },
                nowMs = nowMs
            )
            if (charRes.isSuccess) {
                val c = charRes.getOrThrow()
                val score = scoreCharacterRichness(c)
                if (score > bestScore) {
                    bestScore = score
                    val avatarFromJson = extractAvatarUrlFromJson(candidateObj)
                        ?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) }
                        ?: ogImage
                    bestEmbedded = ParsedHtmlCharacter(c, avatarFromJson)
                }
            }
        }
        if (bestEmbedded != null && bestScore >= 2) {
            return bestEmbedded
        }

        // Strategy B: Hydrated DOM semantic extraction (JanitorAI / generic character pages)
        doc.select("script, style, noscript, svg").remove()
        val headingName = ogTitle
            .ifBlank { cleanSiteTitle(doc.selectFirst("h1")?.text()) }
            .ifBlank { fallbackName }
            .ifBlank { "Personaje importado" }

        val sections = extractDomSections(doc)
        val desc = sections["description"].orEmpty().ifBlank { ogDesc }
        val personality = sections["personality"].orEmpty()
        val scenario = sections["scenario"].orEmpty()
        val firstMsg = sections["first_message"].orEmpty()
        val examples = sections["example_dialogs"].orEmpty()
        val sysPrompt = sections["system_prompt"].orEmpty()

        val avatarFromDom = ogImage ?: doc.select("img[src]").firstOrNull { img ->
            val alt = img.attr("alt").lowercase()
            val cls = img.className().lowercase()
            val src = img.absUrl("src")
            AiChatUrlValidator.isValidHttpUrl(src) &&
                (alt.contains("avatar") || alt.contains("character") || cls.contains("avatar") || src.contains("avatar"))
        }?.absUrl("src")

        // Fallback if page has body text but no structured headers
        val finalDesc = if (desc.isBlank() && personality.isBlank() && firstMsg.isBlank()) {
            val bodySummary = doc.body()?.text()?.trim().orEmpty()
            if (bodySummary.length < 40) return bestEmbedded
            bodySummary.take(4000)
        } else {
            desc
        }

        val domCharacter = AiChatCharacter(
            id = "char_link_tmp",
            name = headingName,
            description = finalDesc,
            personality = personality,
            behaviorInstructions = sysPrompt,
            scenario = scenario,
            firstMessage = firstMsg.ifBlank {
                if (finalDesc.isNotBlank()) "*${headingName} te mira con atención.* \"Hola, {{user}}.\"" else ""
            },
            exampleDialogues = examples,
            createdAtMs = nowMs,
            updatedAtMs = nowMs
        )
        return ParsedHtmlCharacter(domCharacter, avatarFromDom)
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

    private fun tryChubApi(uri: URI?, nowMs: Long): AiChatLinkImportResult? {
        val path = uri?.path?.trim('/') ?: return null
        val slug = when {
            path.startsWith("characters/") -> path.removePrefix("characters/")
            else -> return null
        }.trim('/')
        if (slug.isBlank()) return null

        val apiUrl = "https://api.chub.ai/api/characters/$slug?full=true"
        val (_, _, bytes) = fetchBytes(apiUrl, acceptHeader = "application/json") ?: return null
        val rawText = bytes.toString(Charsets.UTF_8)
        val root = runCatching { AiChatJson.parseToJsonElement(rawText) as? JsonObject }.getOrNull() ?: return null
        val node = root["node"] as? JsonObject ?: root
        val definition = node["definition"] as? JsonObject ?: node
        val mergedJson = buildJsonCharacterString(definition, node)
        val parsed = AiChatCharacterImportParser.parseCharacters(mergedJson, fallbackName = slug.substringAfterLast('/'), nowMs = nowMs)
            .getOrNull()
            ?.map { assignFreshId(it) }
            ?: return null

        val avatarUrl = extractAvatarUrlFromJson(node)
        val avatar = avatarUrl?.takeIf { AiChatUrlValidator.isValidHttpUrl(it) }?.let { fetchAvatarBytes(it) }
        return AiChatLinkImportResult(
            characters = parsed,
            avatarBytes = avatar?.first,
            avatarMimeType = avatar?.second,
            sourceHost = uri.host.orEmpty()
        )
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
        url: String,
        acceptHeader: String = "text/html,application/json,image/png,*/*;q=0.8"
    ): Triple<Int, String, ByteArray>? {
        return runCatching {
            val cookies = HiddenWebViewHost.getCookiesForUrl(url)
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept", acceptHeader)
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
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

    private fun fetchAvatarBytes(url: String): Pair<ByteArray, String>? {
        val (code, contentType, bytes) = fetchBytes(url, "image/webp,image/png,image/jpeg,*/*") ?: return null
        if (code !in 200..299 || bytes.isEmpty() || bytes.size > AI_CHAT_MAX_MEDIA_BYTES) return null
        val lower = contentType.lowercase()
        val isImage = lower.startsWith("image/") ||
            isPngBytes(bytes) ||
            (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) ||
            (bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WEBP")
        return if (isImage) bytes to contentType else null
    }

    private suspend fun fetchRenderedHtmlViaWebView(context: Context, url: String): String? {
        return withContext(Dispatchers.Main) {
            val attached = runCatching {
                HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
            }.getOrNull() ?: return@withContext null

            try {
                val webView = attached.webView
                val pageFinished = AtomicBoolean(false)
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        pageFinished.set(true)
                    }
                }
                webView.loadUrl(url)

                val deadline = System.currentTimeMillis() + 14_000L
                var lastGoodHtml: String? = null
                while (System.currentTimeMillis() < deadline) {
                    delay(500L)
                    val snapshot = evaluateJsString(
                        webView,
                        "(function(){return JSON.stringify({t:document.title||'',len:(document.body&&document.body.innerText?document.body.innerText.trim().length:0),h:document.documentElement?document.documentElement.outerHTML:''});})()"
                    )
                    if (!snapshot.isNullOrBlank()) {
                        val obj = runCatching { AiChatJson.parseToJsonElement(snapshot) as? JsonObject }.getOrNull()
                        val title = (obj?.get("t") as? JsonPrimitive)?.content.orEmpty()
                        val len = (obj?.get("len") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
                        val html = (obj?.get("h") as? JsonPrimitive)?.content.orEmpty()
                        if (html.isNotBlank() && !looksLikeChallengeHtml(title) && !looksLikeChallengeHtml(html)) {
                            lastGoodHtml = html
                            if (pageFinished.get() && len > 180) {
                                // Extra short beat for async API definitions (e.g. JanitorAI character definition fetch)
                                delay(700L)
                                val finalHtml = evaluateJsString(
                                    webView,
                                    "document.documentElement ? document.documentElement.outerHTML : ''"
                                )
                                return@withContext finalHtml?.takeIf { it.isNotBlank() } ?: html
                            }
                        }
                    }
                }
                HiddenWebViewHost.flushCookies()
                lastGoodHtml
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
            if (depth > 10) return
            when (el) {
                is JsonObject -> {
                    val keysLower = el.keys.map { it.lowercase() }.toSet()
                    val hasName = "name" in keysLower || "char_name" in keysLower
                    val fieldHits = listOf(
                        "personality", "description", "first_mes", "first_message",
                        "firstmessage", "char_greeting", "scenario", "mes_example",
                        "example_dialogs", "alternate_greetings", "system_prompt", "definition"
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
        val markers = listOf("first_mes", "first_message", "\"personality\"")
        for (marker in markers) {
            val idx = scriptData.indexOf(marker, searchFrom)
            if (idx < 0) continue
            val objStart = scriptData.lastIndexOf('{', idx)
            if (objStart >= 0) {
                var depth = 0
                var inStr = false
                var escaped = false
                var end = -1
                val limit = (objStart + 250_000).coerceAtMost(scriptData.length)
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
        val candidates = doc.select("h2, h3, h4, dt, summary, strong, label, [class*=title], [class*=heading], [class*=label]")
        for (heading in candidates) {
            val label = heading.text().trim().lowercase()
            if (label.length > 48) continue
            val key = when {
                label == "personality" || label.startsWith("personality") || label.contains("personalidad") -> "personality"
                label == "scenario" || label.startsWith("scenario") || label.contains("escenario") -> "scenario"
                label.contains("first message") || label.contains("initial message") || label.contains("greeting") || label.contains("primer mensaje") -> "first_message"
                label.contains("example dialog") || label.contains("diálogo") -> "example_dialogs"
                label.contains("system prompt") || label.contains("instrucciones") -> "system_prompt"
                label == "description" || label.contains("character bio") || label == "bio" || label.contains("descripción") -> "description"
                else -> null
            } ?: continue

            val siblingText = heading.nextElementSibling()?.text()?.trim().orEmpty()
                .ifBlank { heading.parent()?.nextElementSibling()?.text()?.trim().orEmpty() }
            if (siblingText.isNotBlank() && !result.containsKey(key)) {
                result[key] = siblingText
            }
        }
        return result
    }

    private fun extractAvatarUrlFromJson(obj: JsonObject): String? {
        val keys = listOf("avatar", "avatar_url", "max_res_url", "image", "image_url", "thumbnail", "picture")
        for (key in keys) {
            val el = obj[key] as? JsonPrimitive ?: continue
            val v = el.content.trim()
            if (v.startsWith("http://") || v.startsWith("https://")) return v
        }
        return null
    }

    private fun scoreCharacterRichness(c: AiChatCharacter): Int {
        var s = 0
        if (c.name.isNotBlank() && c.name != "Personaje importado") s += 1
        if (c.description.isNotBlank()) s += 1
        if (c.personality.isNotBlank()) s += 2
        if (c.scenario.isNotBlank()) s += 1
        if (c.firstMessage.isNotBlank()) s += 2
        if (c.alternateGreetings.isNotEmpty()) s += 1
        if (c.exampleDialogues.isNotBlank()) s += 1
        return s
    }

    private fun hasMeaningfulCharacterBody(c: AiChatCharacter): Boolean =
        c.description.isNotBlank() || c.personality.isNotBlank() || c.firstMessage.isNotBlank() || c.scenario.isNotBlank()

    private fun assignFreshId(character: AiChatCharacter): AiChatCharacter =
        character.copy(id = "char_${UUID.randomUUID().toString().replace("-", "").take(14)}")

    private fun cleanSiteTitle(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isBlank()) return ""
        return cleaned
            .replace(Regex("\\s*[|\\-–—]\\s*(Janitor\\s*AI|Chub\\s*AI|CharacterHub|SpicyChat).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^Chat with\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun deriveFallbackNameFromUrl(url: String): String {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        val last = path.trimEnd('/').substringAfterLast('/').substringBefore('.')
        if (last.isBlank() || last.length > 60 && last.count { it == '-' } >= 4) return "Personaje"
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
            lower.contains("checking your browser") ||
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
