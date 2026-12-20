package com.example.data.reader

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class GeminiConnectionStatus(val labelEs: String) {
    ONLINE_READY("En línea · Gemini listo"),
    ONLINE_NO_KEY("En línea · Falta clave API"),
    OFFLINE("Sin conexión a internet")
}

data class GeminiModelOption(
    val id: String,
    val displayName: String,
    val description: String
)

data class MangaBlockTranslationInput(
    val id: String,
    val text: String,
    val regionType: String,
    val detectedSourceLang: String? = null,
    val continuesFromId: String? = null,
    val bubbleGroup: Int? = null
)

data class BookSegmentTranslationInput(
    val id: String,
    val text: String,
    val tag: String
)

object GeminiTranslationClient {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    val DEFAULT_MODELS: List<GeminiModelOption> = listOf(
        GeminiModelOption(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            description = "Rápido y preciso para diálogos y capítulos"
        ),
        GeminiModelOption(
            id = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            description = "Máxima fidelidad literaria y matices"
        ),
        GeminiModelOption(
            id = "gemini-2.5-flash-lite",
            displayName = "Gemini 2.5 Flash-Lite",
            description = "Respuesta ligera y bajo consumo"
        ),
        GeminiModelOption(
            id = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            description = "Equilibrio estable"
        )
    )

    private val httpClient: OkHttpClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 16
        }
        OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(12, 2, TimeUnit.MINUTES))
            .dispatcher(dispatcher)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(75, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun checkConnectionStatus(context: Context, apiKey: String): GeminiConnectionStatus {
        val online = isInternetAvailable(context)
        return when {
            !online -> GeminiConnectionStatus.OFFLINE
            apiKey.trim().isEmpty() -> GeminiConnectionStatus.ONLINE_NO_KEY
            else -> GeminiConnectionStatus.ONLINE_READY
        }
    }

    fun isInternetAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        return hasTransport && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun fetchAvailableModels(apiKey: String): List<GeminiModelOption> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext DEFAULT_MODELS

        val req = Request.Builder()
            .url("$BASE_URL/models?key=$cleanKey&pageSize=100")
            .get()
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use DEFAULT_MODELS
                val body = resp.body?.string().orEmpty()
                parseModelsResponse(body).ifEmpty { DEFAULT_MODELS }
            }
        }.getOrDefault(DEFAULT_MODELS)
    }

    internal fun parseModelsResponse(rawJson: String): List<GeminiModelOption> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val modelsArr = root.optJSONArray("models") ?: return emptyList()
        val collected = ArrayList<GeminiModelOption>()
        val seen = HashSet<String>()

        for (i in 0 until modelsArr.length()) {
            val obj = modelsArr.optJSONObject(i) ?: continue
            val fullName = obj.optString("name", "").trim()
            if (fullName.isEmpty()) continue
            val id = fullName.removePrefix("models/").trim()
            if (!id.startsWith("gemini", ignoreCase = true)) continue
            if (id.contains("embedding", ignoreCase = true) ||
                id.contains("imagen", ignoreCase = true) ||
                id.contains("veo", ignoreCase = true) ||
                id.contains("tts", ignoreCase = true) ||
                id.contains("audio", ignoreCase = true)
            ) {
                continue
            }
            val methods = obj.optJSONArray("supportedGenerationMethods")
            var supportsGenerateContent = false
            if (methods != null) {
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        supportsGenerateContent = true
                        break
                    }
                }
            }
            if (!supportsGenerateContent || !seen.add(id)) continue

            val display = obj.optString("displayName", id).trim().ifBlank { id }
            val desc = obj.optString("description", "").trim().take(90)
            collected += GeminiModelOption(
                id = id,
                displayName = display,
                description = desc.ifBlank { "Modelo Gemini disponible" }
            )
        }

        val defaultOrder = DEFAULT_MODELS.map { it.id }
        return collected.sortedWith(
            compareBy<GeminiModelOption> { opt ->
                val idx = defaultOrder.indexOf(opt.id)
                if (idx >= 0) idx else 100
            }.thenBy { it.displayName }
        )
    }

    suspend fun translateMangaBlocks(
        apiKey: String,
        modelId: String,
        sourceLang: String,
        targetLang: String,
        blocks: List<MangaBlockTranslationInput>
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (blocks.isEmpty()) return@withContext Result.success(emptyMap())
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Configura tu clave API de Gemini en los ajustes para traducir con Gemini."))
        }

        val effectiveModel = modelId.trim()
        if (effectiveModel.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Introduce manualmente el identificador del modelo Gemini a utilizar."))
        }
        val targetLabel = languageDisplayName(targetLang)
        val sourceLabel = if (sourceLang.isBlank() || sourceLang.equals("auto", ignoreCase = true)) {
            "detectado automáticamente según cada bloque"
        } else {
            languageDisplayName(sourceLang)
        }

        val itemsArray = JSONArray()
        for (block in blocks) {
            itemsArray.put(
                JSONObject().apply {
                    put("id", block.id)
                    put("region", block.regionType)
                    put("text", block.text)
                }
            )
        }

        val systemInstruction = """
            Traductor de manga/cómics de $sourceLabel a $targetLabel.
            Reglas:
            1. Devuelve cada "id" intacto sin fusionar ni reordenar burbujas.
            2. Diálogos naturales y concisos; adapta brevemente "SFX_ONOMATOPOEIA".
            3. Solo JSON válido: {"translations":[{"id":"<id>","translatedText":"<texto>"}]}
        """.trimIndent()

        val userPayload = JSONObject().apply {
            put("targetLanguage", targetLabel)
            put("items", itemsArray)
        }.toString()

        callGeminiJson(
            apiKey = cleanKey,
            modelId = effectiveModel,
            systemInstruction = systemInstruction,
            userPrompt = userPayload,
            expectedIds = blocks.map { it.id }.toSet()
        )
    }

    suspend fun translateBookSegments(
        apiKey: String,
        modelId: String,
        sourceLang: String,
        targetLang: String,
        segments: List<BookSegmentTranslationInput>,
        chapterTitle: String? = null
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (segments.isEmpty()) return@withContext Result.success(emptyMap())
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Introduce una clave API de Gemini válida para traducir el capítulo."))
        }

        val effectiveModel = modelId.trim()
        if (effectiveModel.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Introduce manualmente el identificador del modelo Gemini a utilizar."))
        }
        val targetLabel = languageDisplayName(targetLang)
        val sourceLabel = if (sourceLang.isBlank() || sourceLang.equals("auto", ignoreCase = true)) {
            "automático"
        } else {
            languageDisplayName(sourceLang)
        }

        val itemsArray = JSONArray()
        for (seg in segments) {
            itemsArray.put(
                JSONObject().apply {
                    put("id", seg.id)
                    put("tag", seg.tag)
                    put("text", seg.text)
                }
            )
        }

        val systemInstruction = """
            Eres un traductor literario experto de novelas y libros al idioma destino: $targetLabel (idioma origen: $sourceLabel).
            ${if (!chapterTitle.isNullOrBlank()) "Contexto: capítulo \"$chapterTitle\"." else ""}
            Reglas obligatorias:
            1. Traduce cada segmento de "segments" devolviendo EXACTAMENTE su mismo "id" en el mismo orden, sin omitir ni duplicar ningún párrafo.
            2. Conserva intactos todos los marcadores de formato en línea como [[i]]...[[/i]], [[b]]...[[/b]], [[em]]...[[/em]], [[strong]]...[[/strong]] y [[br]] si aparecen en el texto original.
            3. Mantén el tono literario, los guiones de diálogo y la puntuación natural en $targetLabel.
            4. Devuelve ÚNICAMENTE JSON válido con el formato:
               {"translations":[{"id":"<id exacto>","translatedText":"<texto traducido>"}]}
        """.trimIndent()

        val userPayload = JSONObject().apply {
            put("targetLanguage", targetLabel)
            put("segments", itemsArray)
        }.toString()

        callGeminiJson(
            apiKey = cleanKey,
            modelId = effectiveModel,
            systemInstruction = systemInstruction,
            userPrompt = userPayload,
            expectedIds = segments.map { it.id }.toSet()
        )
    }

    private fun callGeminiJson(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        userPrompt: String,
        expectedIds: Set<String>
    ): Result<Map<String, String>> {
        var cleanModel = UnifiedTranslationClient.sanitizeGeminiModelId(modelId)
        val normModel = cleanModel.lowercase(Locale.ROOT)
        var thinkingBudget: Int? = when {
            normModel.startsWith("gemini-2.5-flash") -> 0
            normModel.startsWith("gemini-2.5-pro") -> 128
            else -> null
        }
        var url = "$BASE_URL/models/$cleanModel:generateContent"

        fun buildRequestBody(budget: Int?): String {
            return JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                    }
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                        }
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0.15)
                        put("responseMimeType", "application/json")
                        if (budget != null) {
                            put("thinkingConfig", JSONObject().put("thinkingBudget", budget))
                        }
                    }
                )
            }.toString()
        }

        return try {
            for (attempt in 0..2) {
                val req = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey)
                    .post(buildRequestBody(thinkingBudget).toRequestBody(JSON_MEDIA))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (resp.code == 400 && thinkingBudget != null) {
                            thinkingBudget = null
                            return@use
                        }
                        if ((resp.code == 400 || resp.code == 404) && cleanModel != "gemini-2.5-flash") {
                            cleanModel = "gemini-2.5-flash"
                            url = "$BASE_URL/models/$cleanModel:generateContent"
                            thinkingBudget = 0
                            return@use
                        }
                        val errMsg = parseGeminiErrorMessage(rawBody, resp.code)
                        return Result.failure(IOException(errMsg))
                    }
                    val candidateText = extractCandidateText(rawBody)
                        ?: return Result.failure(IllegalStateException("Gemini no devolvió texto traducido."))
                    val parsed = parseTranslationJsonResponse(candidateText, expectedIds)
                    if (parsed.isEmpty() && expectedIds.isNotEmpty()) {
                        return Result.failure(IllegalStateException("La respuesta de Gemini no incluyó traducciones válidas."))
                    }
                    return Result.success(parsed)
                }
            }
            Result.failure(IOException("Error de comunicación con Gemini."))
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Result.failure(t)
        }
    }

    internal fun parseGeminiErrorMessage(rawBody: String, httpCode: Int): String {
        val msg = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")
        }.getOrNull()?.trim().orEmpty()
        return when {
            httpCode == 400 || httpCode == 403 ->
                msg.ifBlank { "Clave API de Gemini inválida o sin permisos (HTTP $httpCode)." }
            httpCode == 404 ->
                msg.ifBlank { "El modelo Gemini seleccionado no está disponible (HTTP 404)." }
            httpCode == 429 ->
                "Límite de solicitudes de Gemini alcanzado (HTTP 429). Espera unos segundos o cambia a Flash."
            else ->
                msg.ifBlank { "Error de comunicación con Gemini (HTTP $httpCode)." }
        }
    }

    internal fun extractCandidateText(rawResponseJson: String): String? {
        val root = runCatching { JSONObject(rawResponseJson) }.getOrNull() ?: return null
        val candidates = root.optJSONArray("candidates") ?: return null
        for (i in 0 until candidates.length()) {
            val cand = candidates.optJSONObject(i) ?: continue
            val content = cand.optJSONObject("content") ?: continue
            val parts = content.optJSONArray("parts") ?: continue
            val sb = StringBuilder()
            for (p in 0 until parts.length()) {
                val partText = parts.optJSONObject(p)?.optString("text").orEmpty()
                if (partText.isNotEmpty()) sb.append(partText)
            }
            val result = sb.toString().trim()
            if (result.isNotEmpty()) return result
        }
        return null
    }

    internal fun parseTranslationJsonResponse(
        rawJsonText: String,
        expectedIds: Set<String>
    ): Map<String, String> {
        var cleaned = rawJsonText.trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*```$"), "")
                .trim()
        }

        val out = LinkedHashMap<String, String>()
        val expectedList = expectedIds.toList()

        val rootObj = runCatching { JSONObject(cleaned) }.getOrNull()
        if (rootObj != null) {
            val arr = rootObj.optJSONArray("translations")
                ?: rootObj.optJSONArray("items")
                ?: rootObj.optJSONArray("segments")
            if (arr != null) {
                extractFromJsonArray(arr, expectedIds, out)
            }
            // Fallback: map { "id": "translated" } directly
            val keys = rootObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key in expectedIds || key.startsWith("p") || key.startsWith("b")) {
                    val value = rootObj.optString(key, "").trim()
                    if (value.isNotEmpty()) out[key] = value
                }
            }
        }

        val rootArr = runCatching { JSONArray(cleaned) }.getOrNull()
        if (rootArr != null) {
            extractFromJsonArray(rootArr, expectedIds, out)
        }

        // Positional fallback: if any expectedIds are still missing, map them sequentially by index
        if (out.size < expectedIds.size && expectedList.isNotEmpty()) {
            val allStrings = mutableListOf<String>()
            if (rootArr != null) {
                for (i in 0 until rootArr.length()) {
                    val item = rootArr.opt(i)
                    if (item is String && item.isNotBlank()) allStrings.add(item.trim())
                    else if (item is JSONObject) {
                        val txt = item.optString("translatedText")
                            .ifBlank { item.optString("text") }
                            .ifBlank { item.optString("translation") }
                            .trim()
                        if (txt.isNotBlank()) allStrings.add(txt)
                    }
                }
            } else if (rootObj != null) {
                val arr = rootObj.optJSONArray("translations") ?: rootObj.optJSONArray("items") ?: rootObj.optJSONArray("segments")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i)
                        val txt = item?.optString("translatedText")?.ifBlank { item.optString("text") }?.trim().orEmpty()
                        if (txt.isNotBlank()) allStrings.add(txt)
                    }
                }
            }
            expectedList.forEachIndexed { idx, id ->
                if (out[id].isNullOrBlank() && idx < allStrings.size) {
                    out[id] = allStrings[idx]
                }
            }
        }

        return out
    }

    private fun extractFromJsonArray(
        arr: JSONArray,
        expectedIds: Set<String>,
        out: MutableMap<String, String>
    ) {
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim()
            if (id.isEmpty() || (expectedIds.isNotEmpty() && id !in expectedIds)) continue
            val translated = item.optString("translatedText", "")
                .ifBlank { item.optString("translation", "") }
                .ifBlank { item.optString("text", "") }
                .trim()
            if (translated.isNotEmpty()) {
                out[id] = translated
            }
        }
    }

    private fun languageDisplayName(code: String): String {
        val norm = code.trim().lowercase(Locale.ROOT)
        return MangaTranslationCatalog.labelForCode(norm)
    }
}
