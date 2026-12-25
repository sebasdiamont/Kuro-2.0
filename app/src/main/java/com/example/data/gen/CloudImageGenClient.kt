package com.example.data.gen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.data.aichat.AiChatUrlValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.random.Random

data class CloudImageResultItem(
    val bitmap: Bitmap,
    val resolvedSeed: Long,
    val costHint: String = ""
)

/**
 * Separated HTTP client for cloud/custom image generation APIs (REST, OpenAI-compatible,
 * binary image endpoints, and async submit+poll services such as AI Horde).
 *
 * Security & stability:
 * - Validates HTTP/HTTPS endpoints and extra header names/values (prevents header/CRLF injection).
 * - Never logs or persists API keys.
 * - Supports active call registration for instant user cancellation.
 * - Bounds decoded image dimensions cleanly to avoid mobile OOM.
 */
object CloudImageGenClient {

    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val baseClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private const val MAX_IMAGE_PAYLOAD_BYTES = 24 * 1024 * 1024 // 24 MB
    private const val MAX_DECODED_EDGE_PX = 2560

    fun validateProfile(profile: ImageProviderProfile): String? {
        if (profile.name.trim().isEmpty()) return "El proveedor necesita un nombre."
        if (profile.kind == ImageProviderKind.CUSTOM_REST_API || profile.kind == ImageProviderKind.CUSTOM_WEB_URL) {
            if (!AiChatUrlValidator.isValidHttpUrl(profile.endpointUrl)) {
                return "La URL debe comenzar con http:// o https:// y tener un host válido."
            }
        }
        if (profile.kind == ImageProviderKind.CUSTOM_REST_API) {
            val pollTpl = profile.pollEndpointTemplate.trim()
            if (profile.responseFormat == ImageResponseFormat.ASYNC_JOB_POLL) {
                if (pollTpl.isEmpty() || !AiChatUrlValidator.isValidHttpUrl(pollTpl.replace("{{job_id}}", "test_id"))) {
                    return "El formato asíncrono requiere una URL de consulta válida con {{job_id}}."
                }
            }
            val modelsUrl = profile.modelsEndpointUrl.trim()
            if (modelsUrl.isNotEmpty() && !AiChatUrlValidator.isValidHttpUrl(modelsUrl)) {
                return "La URL de lista de modelos no es válida."
            }
            val creditsUrl = profile.creditsEndpointUrl.trim()
            if (creditsUrl.isNotEmpty() && !AiChatUrlValidator.isValidHttpUrl(creditsUrl)) {
                return "La URL de consulta de créditos no es válida."
            }
            val headersCheck = AiChatUrlValidator.parseExtraHeaders(profile.extraHeadersJson)
            if (headersCheck.errorMessage != null) {
                return headersCheck.errorMessage
            }
        }
        return null
    }

    suspend fun generateImages(
        profile: ImageProviderProfile,
        apiKey: String,
        request: ImageGenerationBatchRequest,
        onCallCreated: (Call) -> Unit,
        onProgress: (stageLabel: String, completed: Int, total: Int) -> Unit
    ): Result<List<CloudImageResultItem>> = withContext(Dispatchers.IO) {
        val validationErr = validateProfile(profile)
        if (validationErr != null) {
            return@withContext Result.failure(IllegalArgumentException(validationErr))
        }
        if (profile.kind != ImageProviderKind.CUSTOM_REST_API) {
            return@withContext Result.failure(IllegalArgumentException("Este proveedor no utiliza API REST directa."))
        }
        val effectiveKey = apiKey.trim().ifEmpty { profile.allowAnonymousFallbackKey.trim() }
        if (profile.requiresApiKey && effectiveKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Falta guardar la API Key de «${profile.name}».")
            )
        }

        val desiredCount = request.count.coerceIn(1, profile.maxBatchCount.coerceIn(1, 4))
        val client = baseClient.newBuilder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(profile.timeoutSeconds.coerceIn(15, 240).toLong(), TimeUnit.SECONDS)
            .build()

        val styleObj = profile.resolvedStyles().firstOrNull { it.id == request.styleId }
        val fullPositive = buildString {
            append(request.positivePrompt.trim())
            val styleSuffix = if (request.styleId == "custom") {
                request.customStyleText.trim()
            } else {
                styleObj?.promptSuffix.orEmpty().trim()
            }
            if (styleSuffix.isNotEmpty()) {
                if (isNotEmpty()) append(", ")
                append(styleSuffix)
            }
        }.trim()

        val fullNegative = buildString {
            append(request.negativePrompt.trim())
            val styleNeg = styleObj?.negativeAddition.orEmpty().trim()
            if (styleNeg.isNotEmpty()) {
                if (isNotEmpty()) append(", ")
                append(styleNeg)
            }
        }.trim()

        if (fullPositive.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("El prompt visual no puede estar vacío."))
        }

        val baseSeed = request.seed ?: Random.nextLong(1L, 2_147_483_647L)
        val collected = mutableListOf<CloudImageResultItem>()

        return@withContext try {
            val supportsServerBatch = profile.httpMethod.equals("POST", ignoreCase = true) &&
                (profile.bodyTemplateJson.contains("{{count}}") || profile.responseFormat == ImageResponseFormat.ASYNC_JOB_POLL)

            var safetyLoops = 0
            while (collected.size < desiredCount && safetyLoops < desiredCount + 1) {
                currentCoroutineContext().ensureActive()
                safetyLoops++
                val remaining = desiredCount - collected.size
                val callBatchCount = if (supportsServerBatch) remaining else 1
                val iterationSeed = baseSeed + (safetyLoops - 1)

                onProgress(
                    if (desiredCount > 1) {
                        "Enviando solicitud (${collected.size}/$desiredCount)…"
                    } else {
                        "Conectando con ${profile.name}…"
                    },
                    collected.size,
                    desiredCount
                )

                val batchBitmaps = executeSingleApiAttempt(
                    client = client,
                    profile = profile,
                    apiKey = effectiveKey,
                    modelId = request.modelId.ifBlank { profile.modelId },
                    prompt = fullPositive,
                    negativePrompt = fullNegative,
                    styleLabel = if (request.styleId == "custom") request.customStyleText else styleObj?.labelEs.orEmpty(),
                    aspectRatio = request.aspectOption.id,
                    width = request.width,
                    height = request.height,
                    steps = request.steps,
                    cfg = request.guidanceScale,
                    seed = iterationSeed,
                    count = callBatchCount,
                    allowNsfw = request.allowNsfwFictional,
                    onCallCreated = onCallCreated,
                    onProgress = { msg -> onProgress(msg, collected.size, desiredCount) }
                )

                batchBitmaps.forEach { bmp ->
                    if (collected.size < desiredCount) {
                        collected += CloudImageResultItem(
                            bitmap = bmp,
                            resolvedSeed = iterationSeed
                        )
                    } else {
                        bmp.recycle()
                    }
                }

                if (batchBitmaps.isEmpty()) break
                if (supportsServerBatch && collected.size >= desiredCount) break
            }

            if (collected.isEmpty()) {
                Result.failure(IllegalStateException("${profile.name} no devolvió ninguna imagen válida."))
            } else {
                Result.success(collected)
            }
        } catch (ce: CancellationException) {
            collected.forEach { runCatching { it.bitmap.recycle() } }
            throw ce
        } catch (t: Throwable) {
            if (collected.isNotEmpty()) {
                // Keep partial images if some succeeded before a transient failure on subsequent image
                Result.success(collected)
            } else {
                Result.failure(IllegalStateException(t.message ?: "Error al generar imagen con ${profile.name}."))
            }
        }
    }

    suspend fun testConnection(
        profile: ImageProviderProfile,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val err = validateProfile(profile)
        if (err != null) return@withContext Result.failure(IllegalArgumentException(err))

        val effectiveKey = apiKey.trim().ifEmpty { profile.allowAnonymousFallbackKey.trim() }
        if (profile.requiresApiKey && effectiveKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Introduce primero la API Key de ${profile.name}."))
        }

        val checkUrl = profile.creditsEndpointUrl.trim().takeIf { it.isNotEmpty() }
            ?: profile.modelsEndpointUrl.trim().takeIf { it.isNotEmpty() }

        if (checkUrl != null) {
            val req = buildHttpRequest(
                url = checkUrl,
                method = "GET",
                bodyText = null,
                profile = profile,
                apiKey = effectiveKey
            )
            return@withContext runCatching {
                val client = baseClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IOException(friendlyHttpError(resp.code, raw, profile.name))
                    }
                    "Conexión correcta con ${profile.name} (HTTP ${resp.code})."
                }
            }
        }

        // For custom REST endpoints without models/credits endpoint, validate DNS + TLS handshake
        return@withContext runCatching {
            val uri = URI(profile.endpointUrl.trim())
            val rootUrl = "${uri.scheme}://${uri.authority}/"
            val req = buildHttpRequest(rootUrl, "HEAD", null, profile, effectiveKey)
            val client = baseClient.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    throw IOException(friendlyHttpError(resp.code, "", profile.name))
                }
                "Endpoint accesible en ${uri.host} (HTTP ${resp.code})."
            }
        }
    }

    suspend fun fetchRemoteModels(
        profile: ImageProviderProfile,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val modelsUrl = profile.modelsEndpointUrl.trim()
        if (modelsUrl.isEmpty() || !AiChatUrlValidator.isValidHttpUrl(modelsUrl)) {
            return@withContext Result.failure(IllegalArgumentException("Este proveedor no tiene URL de catálogo de modelos configurada."))
        }
        val effectiveKey = apiKey.trim().ifEmpty { profile.allowAnonymousFallbackKey.trim() }
        val req = buildHttpRequest(modelsUrl, "GET", null, profile, effectiveKey)
        return@withContext runCatching {
            val client = baseClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException(friendlyHttpError(resp.code, raw, profile.name))
                }
                val parsed = jsonCodec.parseToJsonElement(raw)
                val discovered = extractModelIdsFromJson(parsed)
                if (discovered.isEmpty()) {
                    throw IOException("No se encontraron IDs de modelos en la respuesta.")
                }
                discovered
            }
        }
    }

    suspend fun checkCredits(
        profile: ImageProviderProfile,
        apiKey: String
    ): Result<ImageCreditInfo> = withContext(Dispatchers.IO) {
        val url = profile.creditsEndpointUrl.trim()
        if (url.isEmpty() || !AiChatUrlValidator.isValidHttpUrl(url)) {
            return@withContext Result.success(
                ImageCreditInfo(
                    pricingSummary = profile.pricingNote,
                    lastCheckedMs = System.currentTimeMillis()
                )
            )
        }
        val effectiveKey = apiKey.trim().ifEmpty { profile.allowAnonymousFallbackKey.trim() }
        if (profile.requiresApiKey && effectiveKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Guarda una API Key para consultar tu saldo."))
        }
        val req = buildHttpRequest(url, "GET", null, profile, effectiveKey)
        return@withContext runCatching {
            val client = baseClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException(friendlyHttpError(resp.code, raw, profile.name))
                }
                val root = jsonCodec.parseToJsonElement(raw)
                val path = profile.creditsJsonPath.trim().ifBlank { "kudos" }
                val value = traverseJsonPath(root, path).firstOrNull()?.trim().orEmpty()
                val unit = profile.creditsUnitLabel.trim()
                val balanceText = when {
                    value.isNotEmpty() && unit.isNotEmpty() -> "$value $unit"
                    value.isNotEmpty() -> value
                    else -> "Cuenta verificada"
                }
                ImageCreditInfo(
                    balanceLabel = balanceText,
                    pricingSummary = profile.pricingNote,
                    lastCheckedMs = System.currentTimeMillis()
                )
            }
        }
    }

    private suspend fun executeSingleApiAttempt(
        client: OkHttpClient,
        profile: ImageProviderProfile,
        apiKey: String,
        modelId: String,
        prompt: String,
        negativePrompt: String,
        styleLabel: String,
        aspectRatio: String,
        width: Int,
        height: Int,
        steps: Int,
        cfg: Float,
        seed: Long,
        count: Int,
        allowNsfw: Boolean,
        onCallCreated: (Call) -> Unit,
        onProgress: (String) -> Unit
    ): List<Bitmap> {
        val values = buildPlaceholderMap(
            prompt = prompt,
            negativePrompt = negativePrompt,
            styleLabel = styleLabel,
            aspectRatio = aspectRatio,
            modelId = modelId,
            width = width,
            height = height,
            steps = steps,
            cfg = cfg,
            seed = seed,
            count = count,
            allowNsfw = allowNsfw,
            jobId = ""
        )

        val resolvedUrl = applyUrlPlaceholders(profile.endpointUrl.trim(), values)
        if (!AiChatUrlValidator.isValidHttpUrl(resolvedUrl)) {
            throw IllegalArgumentException("La URL generada no es válida: $resolvedUrl")
        }

        val method = if (profile.httpMethod.equals("GET", ignoreCase = true)) "GET" else "POST"
        val bodyText = if (method == "POST") {
            val rawTpl = profile.bodyTemplateJson.trim().ifBlank {
                """{"model":"{{model}}","prompt":{{prompt_json}},"n":{{count}},"size":"{{width}}x{{height}}"}"""
            }
            applyJsonPlaceholders(rawTpl, values)
        } else null

        val req = buildHttpRequest(resolvedUrl, method, bodyText, profile, apiKey)
        val call = client.newCall(req)
        onCallCreated(call)

        return call.execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            val bytes = readBytesLimited(resp)

            if (!resp.isSuccessful) {
                val errBody = bytes.toString(Charsets.UTF_8)
                throw IOException(friendlyHttpError(resp.code, errBody, profile.name))
            }

            if (profile.responseFormat == ImageResponseFormat.DIRECT_BINARY ||
                contentType.startsWith("image/")
            ) {
                val bmp = decodeSafeBitmap(bytes)
                    ?: throw IOException("La respuesta binaria de ${profile.name} no contenía una imagen válida.")
                return@use listOf(bmp)
            }

            val rawJson = bytes.toString(Charsets.UTF_8).trim()
            if (rawJson.startsWith("<html", ignoreCase = true) || rawJson.startsWith("<!doctype", ignoreCase = true)) {
                throw IOException("${profile.name} devolvió una página HTML (posible verificación o error de endpoint).")
            }

            val parsedRoot = runCatching { jsonCodec.parseToJsonElement(rawJson) }.getOrElse {
                throw IOException("Respuesta inesperada (no es JSON ni imagen) de ${profile.name}.")
            }

            if (profile.responseFormat == ImageResponseFormat.ASYNC_JOB_POLL) {
                val jobIdPath = profile.jobIdJsonPath.trim().ifBlank { "id" }
                val jobId = traverseJsonPath(parsedRoot, jobIdPath).firstOrNull()?.trim().orEmpty()
                if (jobId.isEmpty()) {
                    throw IOException("No se encontró el ID de tarea en '$jobIdPath'.")
                }
                return@use pollAsyncJob(
                    client = client,
                    profile = profile,
                    apiKey = apiKey,
                    jobId = jobId,
                    onCallCreated = onCallCreated,
                    onProgress = onProgress
                )
            }

            val pathsToCheck = buildList {
                if (profile.imageJsonPath.isNotBlank()) add(profile.imageJsonPath.trim())
                addAll(listOf("data[*].url", "data[*].b64_json", "images[*]", "output[*]", "artifacts[*].base64", "image", "url"))
            }

            val extracted = linkedSetOf<String>()
            for (p in pathsToCheck) {
                val hits = traverseJsonPath(parsedRoot, p)
                if (hits.isNotEmpty()) {
                    extracted.addAll(hits)
                    if (profile.imageJsonPath.isNotBlank() && p == profile.imageJsonPath.trim()) break
                }
            }
            if (extracted.isEmpty() && profile.responseFormat == ImageResponseFormat.AUTO_JSON) {
                collectLikelyImageStrings(parsedRoot, extracted)
            }

            resolveExtractedImageStrings(
                client = client,
                profile = profile,
                apiKey = apiKey,
                candidates = extracted.toList(),
                expectedMode = profile.responseFormat,
                onCallCreated = onCallCreated
            )
        }
    }

    private suspend fun pollAsyncJob(
        client: OkHttpClient,
        profile: ImageProviderProfile,
        apiKey: String,
        jobId: String,
        onCallCreated: (Call) -> Unit,
        onProgress: (String) -> Unit
    ): List<Bitmap> {
        val pollUrl = profile.pollEndpointTemplate.trim().replace("{{job_id}}", URLEncoder.encode(jobId, "UTF-8"))
        if (!AiChatUrlValidator.isValidHttpUrl(pollUrl)) {
            throw IllegalArgumentException("URL de sondeo inválida.")
        }
        val intervalMs = profile.pollIntervalMs.coerceIn(1000L, 10000L)
        val deadlineMs = System.currentTimeMillis() + profile.maxPollSeconds.coerceIn(20, 300) * 1000L
        var attempt = 0

        while (System.currentTimeMillis() < deadlineMs) {
            currentCoroutineContext().ensureActive()
            attempt++
            if (attempt > 1) delay(intervalMs)

            val req = buildHttpRequest(pollUrl, "GET", null, profile, apiKey)
            val call = client.newCall(req)
            onCallCreated(call)

            val pollJson = call.execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException(friendlyHttpError(resp.code, raw, profile.name))
                }
                jsonCodec.parseToJsonElement(raw)
            }

            val errPath = profile.pollErrorJsonPath.trim()
            if (errPath.isNotEmpty()) {
                val errVal = traverseJsonPath(pollJson, errPath).firstOrNull()?.trim().orEmpty()
                if (errVal.equals("true", ignoreCase = true) ||
                    (errVal.isNotEmpty() && !errVal.equals("false", ignoreCase = true) && !errVal.equals("null", ignoreCase = true))
                ) {
                    if (errVal.equals("true", ignoreCase = true)) {
                        throw IOException("El servidor indicó un fallo al procesar la imagen (job $jobId).")
                    }
                    if (!errVal.all { it.isDigit() }) {
                        throw IOException("Error remoto: $errVal")
                    }
                }
            }

            val queuePos = traverseJsonPath(pollJson, "queue_position").firstOrNull()
            val waitTime = traverseJsonPath(pollJson, "wait_time").firstOrNull()
            val statusMsg = buildString {
                append("Procesando en ${profile.name}")
                if (!queuePos.isNullOrBlank()) append(" · Cola #$queuePos")
                if (!waitTime.isNullOrBlank()) append(" · ~${waitTime}s")
            }
            onProgress(statusMsg)

            val donePath = profile.pollStatusJsonPath.trim().ifBlank { "done" }
            val statusVal = traverseJsonPath(pollJson, donePath).firstOrNull()?.trim().orEmpty()
            val expectedDone = profile.pollDoneValue.trim().ifBlank { "true" }
            val isDone = statusVal.equals(expectedDone, ignoreCase = true) ||
                statusVal.equals("completed", ignoreCase = true) ||
                statusVal.equals("succeeded", ignoreCase = true)

            if (isDone) {
                val imgPath = profile.pollImageJsonPath.trim().ifBlank {
                    profile.imageJsonPath.trim().ifBlank { "generations[*].img" }
                }
                val candidates = linkedSetOf<String>()
                candidates.addAll(traverseJsonPath(pollJson, imgPath))
                if (candidates.isEmpty()) {
                    collectLikelyImageStrings(pollJson, candidates)
                }
                return resolveExtractedImageStrings(
                    client = client,
                    profile = profile,
                    apiKey = apiKey,
                    candidates = candidates.toList(),
                    expectedMode = ImageResponseFormat.AUTO_JSON,
                    onCallCreated = onCallCreated
                )
            }
        }
        throw IOException("Tiempo de espera agotado esperando la respuesta de ${profile.name}.")
    }

    private fun resolveExtractedImageStrings(
        client: OkHttpClient,
        profile: ImageProviderProfile,
        apiKey: String,
        candidates: List<String>,
        expectedMode: ImageResponseFormat,
        onCallCreated: (Call) -> Unit
    ): List<Bitmap> {
        val out = mutableListOf<Bitmap>()
        for (raw in candidates.take(4)) {
            val clean = raw.trim()
            if (clean.isEmpty()) continue
            val isHttp = clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)
            if (isHttp && expectedMode != ImageResponseFormat.JSON_BASE64) {
                val dlReq = Request.Builder().url(clean).get().build()
                val call = client.newCall(dlReq)
                onCallCreated(call)
                val bytes = call.execute().use { r ->
                    if (!r.isSuccessful) throw IOException("No se pudo descargar la imagen resultante (HTTP ${r.code}).")
                    readBytesLimited(r)
                }
                decodeSafeBitmap(bytes)?.let { out += it }
            } else {
                val b64Payload = clean.substringAfter("base64,", clean)
                val decoded = runCatching { Base64.decode(b64Payload, Base64.DEFAULT) }.getOrNull()
                if (decoded != null) {
                    decodeSafeBitmap(decoded)?.let { out += it }
                }
            }
        }
        return out
    }

    private fun buildHttpRequest(
        url: String,
        method: String,
        bodyText: String?,
        profile: ImageProviderProfile,
        apiKey: String
    ): Request {
        var finalUrl = url
        if (profile.authMode == ImageProviderAuthMode.QUERY_PARAM && apiKey.isNotBlank()) {
            val param = profile.authQueryParamName.trim().ifBlank { "apikey" }
            val sep = if ('?' in finalUrl) '&' else '?'
            finalUrl = "$finalUrl$sep${URLEncoder.encode(param, "UTF-8")}=${URLEncoder.encode(apiKey, "UTF-8")}"
        }

        val builder = Request.Builder().url(finalUrl)
        val extra = AiChatUrlValidator.parseExtraHeaders(profile.extraHeadersJson).headers
        extra.forEach { (k, v) ->
            builder.header(k, v)
        }

        when (profile.authMode) {
            ImageProviderAuthMode.BEARER -> if (apiKey.isNotBlank()) {
                builder.header("Authorization", "Bearer $apiKey")
            }
            ImageProviderAuthMode.HEADER_KEY -> if (apiKey.isNotBlank()) {
                val headerName = profile.authHeaderName.trim().ifBlank { "X-API-Key" }
                if (AiChatUrlValidator.isValidHeaderName(headerName)) {
                    builder.header(headerName, apiKey)
                }
            }
            ImageProviderAuthMode.NONE, ImageProviderAuthMode.QUERY_PARAM -> Unit
        }

        when (method.uppercase()) {
            "GET" -> builder.get()
            "HEAD" -> builder.head()
            else -> {
                val payload = bodyText.orEmpty().toRequestBody("application/json; charset=utf-8".toMediaType())
                builder.post(payload)
            }
        }
        return builder.build()
    }

    private fun buildPlaceholderMap(
        prompt: String,
        negativePrompt: String,
        styleLabel: String,
        aspectRatio: String,
        modelId: String,
        width: Int,
        height: Int,
        steps: Int,
        cfg: Float,
        seed: Long,
        count: Int,
        allowNsfw: Boolean,
        jobId: String
    ): Map<String, String> {
        val promptWithNeg = if (negativePrompt.isNotBlank()) "$prompt ### $negativePrompt" else prompt
        return mapOf(
            "prompt" to prompt,
            "negative_prompt" to negativePrompt,
            "prompt_with_negative" to promptWithNeg,
            "style" to styleLabel,
            "aspect_ratio" to aspectRatio,
            "model" to modelId,
            "width" to width.toString(),
            "height" to height.toString(),
            "steps" to steps.toString(),
            "cfg" to String.format(java.util.Locale.US, "%.2f", cfg),
            "seed" to seed.toString(),
            "seed_or_empty" to seed.toString(),
            "count" to count.toString(),
            "nsfw" to allowNsfw.toString(),
            "censor_nsfw" to (!allowNsfw).toString(),
            "job_id" to jobId
        )
    }

    private fun applyUrlPlaceholders(template: String, values: Map<String, String>): String {
        var result = template
        values.forEach { (k, v) ->
            val encoded = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
            result = result.replace("{{url_$k}}", encoded)
            result = result.replace("{{$k}}", encoded)
        }
        return result
    }

    private fun applyJsonPlaceholders(template: String, values: Map<String, String>): String {
        var result = template
        values.forEach { (k, v) ->
            val jsonQuoted = JsonPrimitive(v).toString()
            val innerEscaped = jsonQuoted.removePrefix("\"").removeSuffix("\"")
            result = result.replace("{{${k}_json}}", jsonQuoted)
            result = result.replace("{{$k}}", innerEscaped)
        }
        return result
    }

    /**
     * Traverses JSON paths supporting dots and array brackets, e.g.:
     * `data[0].url`, `data[*].b64_json`, `images`, `generations[*].img`.
     */
    fun traverseJsonPath(root: JsonElement, path: String): List<String> {
        val clean = path.trim()
        if (clean.isEmpty()) return emptyList()
        val segments = clean.split('.')
        var current: List<JsonElement> = listOf(root)

        for (seg in segments) {
            if (current.isEmpty()) break
            val bracketIdx = seg.indexOf('[')
            val keyPart = if (bracketIdx >= 0) seg.substring(0, bracketIdx) else seg
            val arrayPart = if (bracketIdx >= 0) seg.substring(bracketIdx) else ""

            val afterKey = if (keyPart.isNotEmpty()) {
                current.mapNotNull { el -> (el as? JsonObject)?.get(keyPart) }
            } else {
                current
            }

            current = if (arrayPart.isNotEmpty()) {
                val inner = arrayPart.removePrefix("[").removeSuffix("]").trim()
                val next = mutableListOf<JsonElement>()
                afterKey.forEach { el ->
                    val arr = el as? JsonArray ?: return@forEach
                    if (inner == "*") {
                        next.addAll(arr)
                    } else {
                        val idx = inner.toIntOrNull()
                        if (idx != null && idx in arr.indices) {
                            next.add(arr[idx])
                        }
                    }
                }
                next
            } else {
                afterKey
            }
        }

        val out = mutableListOf<String>()
        current.forEach { el ->
            when (el) {
                is JsonPrimitive -> if (el !is JsonNull) out += el.content
                is JsonArray -> el.forEach { item ->
                    if (item is JsonPrimitive && item !is JsonNull) out += item.content
                }
                else -> Unit
            }
        }
        return out
    }

    private fun collectLikelyImageStrings(el: JsonElement, out: MutableSet<String>) {
        when (el) {
            is JsonPrimitive -> if (el.isString) {
                val s = el.content.trim()
                if (s.startsWith("https://") || s.startsWith("http://") ||
                    s.startsWith("data:image/") || (s.length > 256 && !s.contains(' ') && !s.contains('{'))
                ) {
                    out += s
                }
            }
            is JsonArray -> el.forEach { collectLikelyImageStrings(it, out) }
            is JsonObject -> el.entries.forEach { (_, v) -> collectLikelyImageStrings(v, out) }
            else -> Unit
        }
    }

    private fun extractModelIdsFromJson(root: JsonElement): List<String> {
        val found = linkedSetOf<String>()
        when (root) {
            is JsonArray -> root.forEach { item ->
                when (item) {
                    is JsonObject -> {
                        val id = (item["id"] as? JsonPrimitive)?.content
                            ?: (item["name"] as? JsonPrimitive)?.content
                        if (!id.isNullOrBlank()) found += id.trim()
                    }
                    is JsonPrimitive -> if (item.isString && item.content.isNotBlank()) found += item.content.trim()
                    else -> Unit
                }
            }
            is JsonObject -> {
                val listEl = root["data"] as? JsonArray ?: root["models"] as? JsonArray
                if (listEl != null) {
                    return extractModelIdsFromJson(listEl)
                }
            }
            else -> Unit
        }
        return found.toList().take(80)
    }

    private fun readBytesLimited(response: okhttp3.Response): ByteArray {
        val body = response.body ?: return ByteArray(0)
        val stream = body.byteStream()
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(chunk)
            if (read <= 0) break
            total += read
            if (total > MAX_IMAGE_PAYLOAD_BYTES) {
                throw IOException("La respuesta excede el límite seguro de ${MAX_IMAGE_PAYLOAD_BYTES / (1024 * 1024)} MB.")
            }
            buf.write(chunk, 0, read)
        }
        return buf.toByteArray()
    }

    fun decodeSafeBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.size < 32) return null
        val headText = bytes.copyOfRange(0, minOf(bytes.size, 64)).toString(Charsets.UTF_8).trimStart()
        if (headText.startsWith("<") || headText.startsWith("{")) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxSide = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxSide / sampleSize > MAX_DECODED_EDGE_PX) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun friendlyHttpError(code: Int, rawBody: String, providerName: String): String {
        val detail = runCatching {
            val obj = jsonCodec.parseToJsonElement(rawBody) as? JsonObject
            ((obj?.get("error") as? JsonObject)?.get("message") as? JsonPrimitive)?.content
                ?: (obj?.get("message") as? JsonPrimitive)?.content
                ?: (obj?.get("error") as? JsonPrimitive)?.content
                ?: (obj?.get("detail") as? JsonPrimitive)?.content
        }.getOrNull().orEmpty().trim().take(180)

        val base = when (code) {
            400 -> "Petición inválida (HTTP 400) en $providerName"
            401 -> "API Key inválida o ausente (HTTP 401) en $providerName"
            402 -> "Créditos insuficientes o plan de pago requerido (HTTP 402) en $providerName"
            403 -> "Acceso denegado o filtro del proveedor activado (HTTP 403) en $providerName"
            404 -> "Endpoint o modelo no encontrado (HTTP 404) en $providerName"
            429 -> "Límite de peticiones o cuota alcanzada (HTTP 429) en $providerName"
            in 500..599 -> "Error temporal del servidor de $providerName (HTTP $code)"
            else -> "Error HTTP $code en $providerName"
        }
        return if (detail.isNotBlank()) "$base: $detail" else "$base."
    }
}
