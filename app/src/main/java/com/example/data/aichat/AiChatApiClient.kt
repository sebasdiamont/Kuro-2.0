package com.example.data.aichat

import android.content.Context
import com.example.data.model.TranslationAuthMode
import com.example.data.reader.UnifiedTranslationClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed class AiChatCompletionResult {
    data class Success(val text: String) : AiChatCompletionResult()
    data class Cancelled(val partialText: String) : AiChatCompletionResult()
    data class Failure(val message: String, val partialText: String = "") : AiChatCompletionResult()
}

/**
 * Multi-provider HTTP & SSE streaming client for AI character conversations.
 * Reuses [UnifiedTranslationClient] connectivity & OpenAI URL/content helpers,
 * supports optional HTTP/SOCKS proxies, and never logs API keys or credentials.
 */
object AiChatApiClient {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val MAX_ERROR_BODY_CHARS = 1600

    private val sharedBaseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun buildClient(
        timeoutSeconds: Int,
        proxyConfig: AiChatProxyConfig,
        proxyPassword: String
    ): OkHttpClient {
        val clampedSec = timeoutSeconds.coerceIn(15, 300).toLong()
        val builder = sharedBaseClient.newBuilder()
            .connectTimeout(minOf(clampedSec, 35L), TimeUnit.SECONDS)
            .writeTimeout(minOf(clampedSec, 45L), TimeUnit.SECONDS)
            .readTimeout(clampedSec, TimeUnit.SECONDS)

        if (proxyConfig.enabled) {
            val proxyType = if (proxyConfig.type.equals("SOCKS", ignoreCase = true)) {
                Proxy.Type.SOCKS
            } else {
                Proxy.Type.HTTP
            }
            val proxy = Proxy(proxyType, InetSocketAddress(proxyConfig.host.trim(), proxyConfig.port))
            builder.proxy(proxy)
            if (proxyType == Proxy.Type.HTTP && proxyConfig.username.isNotBlank()) {
                val user = proxyConfig.username
                builder.proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) return@proxyAuthenticator null
                    val cred = Credentials.basic(user, proxyPassword, Charsets.UTF_8)
                    response.request.newBuilder()
                        .header("Proxy-Authorization", cred)
                        .build()
                }
            }
        } else {
            builder.proxy(Proxy.NO_PROXY)
        }
        return builder.build()
    }

    suspend fun streamOrSendChat(
        context: Context,
        provider: AiChatProviderProfile,
        modelId: String,
        apiKey: String,
        proxyConfig: AiChatProxyConfig,
        proxyPassword: String,
        prompt: AiChatBuiltPrompt,
        params: AiChatGenerationParams,
        stream: Boolean,
        onCallCreated: (Call) -> Unit,
        onDelta: (String) -> Unit
    ): AiChatCompletionResult = withContext(Dispatchers.IO) {
        val cleanModel = modelId.trim()
        val cleanKey = apiKey.trim()

        if (provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            return@withContext AiChatCompletionResult.Failure(
                "Los modelos privados locales se ejecutan directamente en el dispositivo."
            )
        }
        if (provider.baseUrl.isBlank()) {
            return@withContext AiChatCompletionResult.Failure(
                "El proveedor «${provider.name}» no tiene URL base configurada."
            )
        }
        if (!AiChatUrlValidator.isValidHttpUrl(provider.baseUrl)) {
            return@withContext AiChatCompletionResult.Failure(
                "La URL base debe usar el esquema http:// o https:// y tener un host válido."
            )
        }
        if (provider.requiresManualModelId && cleanModel.isEmpty()) {
            return@withContext AiChatCompletionResult.Failure(
                "Indica el nombre o ID del modelo (por ejemplo: ${provider.modelExamples.firstOrNull() ?: "gemini-2.5-flash"})."
            )
        }
        if (provider.requiresApiKey && cleanKey.isEmpty()) {
            return@withContext AiChatCompletionResult.Failure(
                "Falta la clave API para «${provider.name}». Configúrala en Ajustes generales → Proveedores o cambia la autenticación a «Sin autenticación» si tu endpoint no la requiere."
            )
        }
        AiChatUrlValidator.validateProxy(proxyConfig)?.let { proxyErr ->
            return@withContext AiChatCompletionResult.Failure(proxyErr)
        }
        val headerParse = AiChatUrlValidator.parseExtraHeaders(provider.extraHeadersJson)
        if (headerParse.errorMessage != null) {
            return@withContext AiChatCompletionResult.Failure(headerParse.errorMessage)
        }

        // Skip Android internet check for loopback hosts (e.g. Ollama/Termux running on-device).
        if (!AiChatUrlValidator.isLocalOrLanHost(provider.baseUrl) &&
            !UnifiedTranslationClient.isInternetAvailable(context)
        ) {
            return@withContext AiChatCompletionResult.Failure(
                "Sin conexión a internet. Verifica tu red o usa un servidor local."
            )
        }

        val validatedParams = params.validatedFor(provider.format)
        val useStreaming = stream && provider.format.capabilities.supportsStreaming

        val endpointUrl = resolveEndpointUrl(provider, cleanModel, useStreaming)
            ?: return@withContext AiChatCompletionResult.Failure(
                "No se pudo construir la URL del endpoint. Revisa la URL base y el modelo."
            )

        val requestBodyJson = when (provider.format) {
            AiChatProviderFormat.GEMINI_API -> buildGeminiBody(cleanModel, prompt, validatedParams)
            AiChatProviderFormat.OPENAI_COMPATIBLE -> buildOpenAiBody(
                modelId = cleanModel,
                baseUrl = provider.baseUrl,
                prompt = prompt,
                params = validatedParams,
                stream = useStreaming
            )
            AiChatProviderFormat.CUSTOM_REST_JSON -> buildCustomRestBody(
                modelId = cleanModel,
                prompt = prompt,
                params = validatedParams,
                stream = useStreaming
            )
            AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> JSONObject()
        }

        val finalHttpUrl = endpointUrl.toHttpUrlOrNull()
            ?: return@withContext AiChatCompletionResult.Failure("La URL del endpoint no es válida.")

        val urlWithAuth = if (provider.format == AiChatProviderFormat.GEMINI_API) {
            if (cleanKey.isNotEmpty() && finalHttpUrl.queryParameter("key").isNullOrEmpty()) {
                finalHttpUrl.newBuilder().addQueryParameter("key", cleanKey).build()
            } else {
                finalHttpUrl
            }
        } else if (provider.authMode == TranslationAuthMode.QUERY_PARAM && cleanKey.isNotEmpty()) {
            val paramName = provider.authHeaderName.trim().ifEmpty { "key" }
                .takeIf { it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' } }
                ?: "key"
            finalHttpUrl.newBuilder().addQueryParameter(paramName, cleanKey).build()
        } else {
            finalHttpUrl
        }

        val reqBuilder = Request.Builder()
            .url(urlWithAuth)
            .header("Content-Type", "application/json")
            .header("Accept", if (useStreaming) "text/event-stream, application/json" else "application/json")
            .post(requestBodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))

        if (provider.format == AiChatProviderFormat.GEMINI_API) {
            if (cleanKey.isNotEmpty() && cleanKey.none { it == '\r' || it == '\n' }) {
                reqBuilder.header("x-goog-api-key", cleanKey)
            }
        } else {
            when (provider.authMode) {
                TranslationAuthMode.NONE, TranslationAuthMode.QUERY_PARAM -> Unit
                TranslationAuthMode.BEARER -> {
                    if (cleanKey.isNotEmpty() && cleanKey.none { it == '\r' || it == '\n' }) {
                        val headerName = provider.authHeaderName.trim()
                            .takeIf { AiChatUrlValidator.isValidHeaderName(it) }
                            ?: "Authorization"
                        reqBuilder.header(headerName, "Bearer $cleanKey")
                    }
                }
                TranslationAuthMode.HEADER_KEY -> {
                    if (cleanKey.isNotEmpty() && cleanKey.none { it == '\r' || it == '\n' }) {
                        val headerName = provider.authHeaderName.trim()
                            .takeIf { AiChatUrlValidator.isValidHeaderName(it) }
                            ?: "x-api-key"
                        reqBuilder.header(headerName, cleanKey)
                    }
                }
            }
        }

        for ((k, v) in headerParse.headers) {
            reqBuilder.header(k, v)
        }

        val client = buildClient(provider.timeoutSeconds, proxyConfig, proxyPassword)
        val call = client.newCall(reqBuilder.build())
        onCallCreated(call)

        val accumulated = StringBuilder()
        try {
            call.execute().use { response ->
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (!response.isSuccessful) {
                    val rawErr = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                    return@withContext AiChatCompletionResult.Failure(
                        message = formatHttpError(response.code, rawErr, cleanKey),
                        partialText = accumulated.toString()
                    )
                }

                val body = response.body
                    ?: return@withContext AiChatCompletionResult.Failure("El proveedor devolvió una respuesta vacía.")

                val isSse = contentType.contains("text/event-stream")
                if (useStreaming && isSse) {
                    val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                    reader.use { br ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val line = br.readLine() ?: break
                            if (line.isEmpty() || line.startsWith(":")) continue
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty() || data == "[DONE]") {
                                if (data == "[DONE]") break
                                continue
                            }
                            val delta = extractStreamDelta(provider.format, data)
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                onDelta(delta)
                            }
                        }
                    }
                    val finalText = accumulated.toString()
                    return@withContext if (finalText.isNotEmpty()) {
                        AiChatCompletionResult.Success(finalText)
                    } else {
                        AiChatCompletionResult.Failure("El modelo finalizó sin devolver texto.")
                    }
                } else {
                    val raw = body.string()
                    val text = extractNonStreamText(provider.format, raw)
                    return@withContext if (!text.isNullOrBlank()) {
                        AiChatCompletionResult.Success(text)
                    } else {
                        val maybeErr = extractProviderErrorMessage(raw, cleanKey)
                        AiChatCompletionResult.Failure(
                            maybeErr ?: "No se pudo extraer una respuesta de texto del proveedor."
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            return@withContext AiChatCompletionResult.Cancelled(accumulated.toString())
        } catch (e: IOException) {
            if (call.isCanceled()) {
                return@withContext AiChatCompletionResult.Cancelled(accumulated.toString())
            }
            val msg = when (e) {
                is SocketTimeoutException -> "Tiempo de espera agotado (${provider.timeoutSeconds}s). Puedes aumentarlo en los ajustes del proveedor."
                else -> "Error de red al conectar con «${provider.name}»."
            }
            return@withContext AiChatCompletionResult.Failure(msg, accumulated.toString())
        } catch (_: Exception) {
            if (call.isCanceled()) {
                return@withContext AiChatCompletionResult.Cancelled(accumulated.toString())
            }
            return@withContext AiChatCompletionResult.Failure(
                "Error inesperado al procesar la respuesta de «${provider.name}».",
                accumulated.toString()
            )
        }
    }

    suspend fun testConnection(
        context: Context,
        provider: AiChatProviderProfile,
        modelId: String,
        apiKey: String,
        proxyConfig: AiChatProxyConfig,
        proxyPassword: String
    ): Result<String> {
        val prompt = AiChatBuiltPrompt(
            systemPrompt = "Responde únicamente con la palabra OK.",
            messages = listOf(AiChatPromptMessage(role = "user", content = "OK")),
            omittedEarlierCount = 0
        )
        val params = AiChatGenerationParams(
            temperature = 0.0f,
            topP = 1.0f,
            topK = null,
            maxOutputTokens = 32
        )
        return when (
            val res = streamOrSendChat(
                context = context,
                provider = provider,
                modelId = modelId.ifBlank { provider.modelId },
                apiKey = apiKey,
                proxyConfig = proxyConfig,
                proxyPassword = proxyPassword,
                prompt = prompt,
                params = params,
                stream = false,
                onCallCreated = {},
                onDelta = {}
            )
        ) {
            is AiChatCompletionResult.Success -> Result.success("Conexión correcta (${modelId.ifBlank { provider.modelId }.ifBlank { provider.name }}).")
            is AiChatCompletionResult.Cancelled -> Result.failure(IllegalStateException("Prueba cancelada."))
            is AiChatCompletionResult.Failure -> Result.failure(IllegalStateException(res.message))
        }
    }

    private fun resolveEndpointUrl(
        provider: AiChatProviderProfile,
        modelId: String,
        stream: Boolean
    ): String? {
        return when (provider.format) {
            AiChatProviderFormat.OPENAI_COMPATIBLE -> {
                UnifiedTranslationClient.resolveOpenAiChatEndpoint(provider.baseUrl, provider.endpointPath)
            }
            AiChatProviderFormat.GEMINI_API -> {
                val cleanModel = modelId.trim().removePrefix("models/").ifBlank { "gemini-2.5-flash" }
                val action = if (stream) "streamGenerateContent" else "generateContent"
                val (resolved, _) = com.example.data.reader.UnifiedTranslationClient.resolveGeminiEndpoint(
                    rawBaseUrl = provider.baseUrl,
                    modelId = cleanModel,
                    apiKey = "",
                    action = action
                )
                if (stream) {
                    resolved.newBuilder().addQueryParameter("alt", "sse").build().toString()
                } else {
                    resolved.toString()
                }
            }
            AiChatProviderFormat.CUSTOM_REST_JSON -> {
                val base = provider.baseUrl.trim().trimEnd('/')
                val path = provider.endpointPath.trim()
                val combined = when {
                    path.startsWith("http://", true) || path.startsWith("https://", true) -> path
                    path.isNotEmpty() -> base + if (path.startsWith("/")) path else "/$path"
                    else -> base
                }
                combined.toHttpUrlOrNull()?.toString()
            }
            AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> null
        }
    }

    private fun buildOpenAiBody(
        modelId: String,
        baseUrl: String,
        prompt: AiChatBuiltPrompt,
        params: AiChatGenerationParams,
        stream: Boolean
    ): JSONObject {
        val messages = JSONArray()
        if (prompt.systemPrompt.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", prompt.systemPrompt))
        }
        prompt.messages.forEach { msg ->
            messages.put(JSONObject().put("role", msg.role).put("content", msg.content))
        }
        val body = JSONObject()
            .put("model", modelId)
            .put("messages", messages)
            .put("stream", stream)

        val lowerModel = modelId.lowercase()
        val isOpenAiReasoning = baseUrl.contains("api.openai.com", ignoreCase = true) &&
            (lowerModel.startsWith("o1") || lowerModel.startsWith("o3") || lowerModel.startsWith("o4"))

        if (!isOpenAiReasoning) {
            body.put("temperature", params.temperature.toDouble())
            body.put("top_p", params.topP.toDouble())
        }
        if (isOpenAiReasoning) {
            body.put("max_completion_tokens", params.maxOutputTokens)
            val effort = when (params.resolvedThinkingLevel) {
                AiChatThinkingLevel.LOW, AiChatThinkingLevel.OFF -> "low"
                AiChatThinkingLevel.MEDIUM -> "medium"
                AiChatThinkingLevel.HIGH -> "high"
                AiChatThinkingLevel.AUTO -> null
            }
            if (effort != null) {
                body.put("reasoning_effort", effort)
            }
        } else {
            body.put("max_tokens", params.maxOutputTokens)
        }
        params.frequencyPenalty?.let { body.put("frequency_penalty", it.toDouble()) }
        params.presencePenalty?.let { body.put("presence_penalty", it.toDouble()) }
        if (params.stopSequences.isNotEmpty()) {
            val stops = JSONArray()
            params.stopSequences.forEach { stops.put(it) }
            body.put("stop", stops)
        }
        return body
    }

    private fun buildGeminiBody(
        modelId: String,
        prompt: AiChatBuiltPrompt,
        params: AiChatGenerationParams
    ): JSONObject {
        val body = JSONObject()
        if (prompt.systemPrompt.isNotBlank()) {
            body.put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", prompt.systemPrompt))
                )
            )
        }
        val contents = JSONArray()
        prompt.messages.forEach { msg ->
            val geminiRole = if (msg.role == "assistant") "model" else "user"
            contents.put(
                JSONObject()
                    .put("role", geminiRole)
                    .put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
            )
        }
        if (contents.length() == 0) {
            contents.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", "Hola")))
            )
        }
        body.put("contents", contents)

        val genCfg = JSONObject()
            .put("temperature", params.temperature.toDouble())
            .put("topP", params.topP.toDouble())
            .put("maxOutputTokens", params.maxOutputTokens)
        params.topK?.let { genCfg.put("topK", it) }
        params.frequencyPenalty?.let { genCfg.put("frequencyPenalty", it.toDouble()) }
        params.presencePenalty?.let { genCfg.put("presencePenalty", it.toDouble()) }
        val lowerModel = modelId.lowercase()
        val supportsGeminiThinking = lowerModel.contains("2.5") || lowerModel.contains("gemini-3")
        val thinkingBudget = when (params.resolvedThinkingLevel) {
            AiChatThinkingLevel.OFF -> 0
            AiChatThinkingLevel.LOW -> 512
            AiChatThinkingLevel.MEDIUM -> 2048
            AiChatThinkingLevel.HIGH -> 8192
            AiChatThinkingLevel.AUTO -> null
        }
        if (supportsGeminiThinking && thinkingBudget != null) {
            genCfg.put("thinkingConfig", JSONObject().put("thinkingBudget", thinkingBudget))
        }
        if (params.stopSequences.isNotEmpty()) {
            val stops = JSONArray()
            params.stopSequences.forEach { stops.put(it) }
            genCfg.put("stopSequences", stops)
        }
        body.put("generationConfig", genCfg)
        return body
    }

    private fun buildCustomRestBody(
        modelId: String,
        prompt: AiChatBuiltPrompt,
        params: AiChatGenerationParams,
        stream: Boolean
    ): JSONObject {
        val messages = JSONArray()
        prompt.messages.forEach { msg ->
            messages.put(JSONObject().put("role", msg.role).put("content", msg.content))
        }
        val body = JSONObject()
            .put("messages", messages)
            .put("stream", stream)
            .put("temperature", params.temperature.toDouble())
            .put("top_p", params.topP.toDouble())
            .put("max_tokens", params.maxOutputTokens)
        if (modelId.isNotBlank()) body.put("model", modelId)
        if (prompt.systemPrompt.isNotBlank()) body.put("system", prompt.systemPrompt)
        return body
    }

    private fun extractStreamDelta(format: AiChatProviderFormat, jsonPayload: String): String {
        val root = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return ""
        return when (format) {
            AiChatProviderFormat.OPENAI_COMPATIBLE -> extractOpenAiDelta(root)
            AiChatProviderFormat.GEMINI_API -> extractGeminiText(root)
            AiChatProviderFormat.CUSTOM_REST_JSON -> {
                extractOpenAiDelta(root)
                    .ifEmpty { extractGeminiText(root) }
                    .ifEmpty { root.optJSONObject("delta")?.optString("text").orEmpty() }
                    .ifEmpty { root.optString("delta").takeIf { it.isNotEmpty() && !it.startsWith("{") }.orEmpty() }
                    .ifEmpty { root.optString("token") }
                    .ifEmpty { root.optString("text") }
                    .ifEmpty { root.optString("content") }
            }
            AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> ""
        }
    }

    private fun extractOpenAiDelta(root: JSONObject): String {
        val choices = root.optJSONArray("choices") ?: return ""
        val first = choices.optJSONObject(0) ?: return ""
        val delta = first.optJSONObject("delta")
        if (delta != null) {
            val content = delta.opt("content")
            if (content is String) return content
            if (content is JSONArray) {
                val sb = StringBuilder()
                for (i in 0 until content.length()) {
                    sb.append(content.optJSONObject(i)?.optString("text").orEmpty())
                }
                return sb.toString()
            }
        }
        return ""
    }

    private fun extractGeminiText(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val content = first.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            // Skip internal thought summaries if flagged by newer reasoning models.
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString()
    }

    private fun extractNonStreamText(format: AiChatProviderFormat, raw: String): String? {
        return when (format) {
            AiChatProviderFormat.OPENAI_COMPATIBLE -> UnifiedTranslationClient.extractOpenAiContent(raw)
            AiChatProviderFormat.GEMINI_API -> {
                val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
                extractGeminiText(root).takeIf { it.isNotBlank() }
            }
            AiChatProviderFormat.CUSTOM_REST_JSON -> {
                UnifiedTranslationClient.extractOpenAiContent(raw)?.let { return it }
                val root = runCatching { JSONObject(raw) }.getOrNull() ?: return raw.trim().takeIf { it.isNotEmpty() }
                extractGeminiText(root).takeIf { it.isNotBlank() }?.let { return it }
                listOf("content", "text", "reply", "response", "output", "message")
                    .firstNotNullOfOrNull { key ->
                        val v = root.opt(key)
                        when (v) {
                            is String -> v.trim().takeIf { it.isNotEmpty() }
                            is JSONObject -> v.optString("content").trim().takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    }
            }
            AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> null
        }
    }

    private fun extractProviderErrorMessage(raw: String, secretToScrub: String): String? {
        if (raw.isBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val errObj = root.opt("error")
        val msg = when (errObj) {
            is JSONObject -> errObj.optString("message").ifBlank { errObj.optString("status") }
            is String -> errObj
            else -> root.optString("message").ifBlank { root.optString("detail") }
        }.trim()
        if (msg.isEmpty()) return null
        val scrubbed = if (secretToScrub.length >= 4) msg.replace(secretToScrub, "[OCULTO]") else msg
        return scrubbed.take(280)
    }

    private fun formatHttpError(code: Int, rawBody: String, secretToScrub: String): String {
        val snippet = rawBody.take(MAX_ERROR_BODY_CHARS)
        val detail = extractProviderErrorMessage(snippet, secretToScrub)
        val base = when (code) {
            400 -> "Solicitud rechazada por el proveedor (HTTP 400)."
            401 -> "Clave API inválida o no autorizada (HTTP 401)."
            402 -> "Saldo o cuota insuficiente en el proveedor (HTTP 402)."
            403 -> "Acceso denegado por el proveedor (HTTP 403)."
            404 -> "Endpoint o modelo no encontrado (HTTP 404). Revisa la URL y el ID del modelo."
            429 -> "Límite de solicitudes alcanzado (HTTP 429). Espera unos segundos e inténtalo de nuevo."
            in 500..599 -> "Error temporal del servidor del proveedor (HTTP $code)."
            else -> "El proveedor devolvió un error HTTP $code."
        }
        return if (!detail.isNullOrBlank()) "$base $detail" else base
    }
}
