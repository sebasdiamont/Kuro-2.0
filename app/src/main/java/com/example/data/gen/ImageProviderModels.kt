package com.example.data.gen

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val IMAGE_PROVIDER_LOCAL_ONNX_ID = "provider_local_onnx"
const val IMAGE_PROVIDER_PERCHANCE_ID = "provider_perchance_web"
const val IMAGE_PROVIDER_AI_HORDE_ID = "provider_ai_horde"
const val IMAGE_PROVIDER_POLLINATIONS_ID = "provider_pollinations"
const val IMAGE_PROVIDER_VENICE_ID = "provider_venice_ai"
const val IMAGE_PROVIDER_OPENAI_COMPAT_ID = "provider_openai_compat"

@Serializable
enum class ImageProviderKind(
    val id: String,
    val labelEs: String,
    val shortLabelEs: String
) {
    @SerialName("local_onnx")
    LOCAL_ONNX("local_onnx", "Motor local en dispositivo (ONNX)", "Local"),

    @SerialName("perchance_web")
    PERCHANCE_WEB("perchance_web", "Perchance AI (Web controlada)", "Perchance"),

    @SerialName("custom_rest_api")
    CUSTOM_REST_API("custom_rest_api", "API REST / Cloud personalizada", "API REST"),

    @SerialName("custom_web_url")
    CUSTOM_WEB_URL("custom_web_url", "Servicio web por URL (WebView)", "Web URL")
}

@Serializable
enum class ImageProviderAuthMode(val labelEs: String) {
    NONE("Sin API Key"),
    BEARER("Authorization: Bearer <key>"),
    HEADER_KEY("Cabecera personalizada (<header>: <key>)"),
    QUERY_PARAM("Parámetro URL (?<param>=<key>)")
}

@Serializable
enum class ImageResponseFormat(val labelEs: String) {
    AUTO_JSON("Auto JSON (URL o Base64)"),
    JSON_URL("JSON con URL(s) de imagen"),
    JSON_BASE64("JSON con imagen(es) Base64"),
    DIRECT_BINARY("Archivo de imagen directo (PNG/JPG/WEBP)"),
    ASYNC_JOB_POLL("Proceso asíncrono (ID + sondeo)")
}

@Serializable
enum class ImageAspectOption(
    val id: String,
    val label: String,
    val widthRatio: Float,
    val heightRatio: Float,
    val width512: Int,
    val height512: Int,
    val width1024: Int,
    val height1024: Int
) {
    SQUARE("1:1", "1:1", 1f, 1f, 512, 512, 1024, 1024),
    PORTRAIT_2_3("2:3", "2:3", 2f, 3f, 512, 768, 832, 1216),
    PORTRAIT_3_4("3:4", "3:4", 3f, 4f, 512, 640, 896, 1152),
    LANDSCAPE_3_2("3:2", "3:2", 3f, 2f, 768, 512, 1216, 832),
    WIDESCREEN_16_9("16:9", "16:9", 16f, 9f, 768, 448, 1280, 720);

    companion object {
        fun fromId(raw: String?): ImageAspectOption =
            entries.firstOrNull { it.id == raw } ?: SQUARE
    }
}

@Serializable
data class ImageStyleOption(
    val id: String,
    val labelEs: String,
    val promptSuffix: String = "",
    val negativeAddition: String = ""
)

val DEFAULT_CHAT_IMAGE_STYLES: List<ImageStyleOption> = listOf(
    ImageStyleOption("none", "Ninguno", "", ""),
    ImageStyleOption("anime", "Anime", "anime style, cel shading, crisp lineart, vibrant anime illustration", "photorealistic, 3d render, live action"),
    ImageStyleOption("realistic", "Realista", "photorealistic, natural lighting, 35mm photography, lifelike skin texture, sharp focus", "anime, cartoon, illustration, drawing"),
    ImageStyleOption("semi_realistic", "Semi-realista", "semi-realistic digital painting, stylized realism, expressive lighting, detailed textures", "flat vector, sketch, watermark"),
    ImageStyleOption("illustration", "Ilustración", "detailed digital illustration, clean brushwork, rich color harmony, artstation quality", "blurry, photograph, grain"),
    ImageStyleOption("cinematic", "Cinematográfico", "cinematic film still, dramatic lighting, shallow depth of field, atmospheric color grading", "flat lighting, amateur, snapshot"),
    ImageStyleOption("fantasy", "Fantasía", "high fantasy concept art, ethereal atmosphere, intricate details, dramatic illumination", "modern plain snapshot, blurry"),
    ImageStyleOption("manga", "Manga", "japanese manga style, detailed ink hatching, expressive screentone shading, clean linework", "3d render, blurry photo"),
    ImageStyleOption("3d", "3D", "stylized 3D render, global illumination, subsurface scattering, clean PBR materials", "flat 2d sketch, blurry"),
    ImageStyleOption("custom", "Personalizado", "", "")
)

@Serializable
data class ImageCreditInfo(
    val balanceLabel: String = "",
    val costEstimateLabel: String = "",
    val pricingSummary: String = "",
    val lastCheckedMs: Long = 0L,
    val errorMessage: String? = null
)

@Serializable
data class ImageProviderProfile(
    val id: String,
    val name: String,
    val kind: ImageProviderKind,
    val enabled: Boolean = true,
    val endpointUrl: String = "",
    val pollEndpointTemplate: String = "",
    val modelsEndpointUrl: String = "",
    val creditsEndpointUrl: String = "",
    val httpMethod: String = "POST", // POST or GET
    val authMode: ImageProviderAuthMode = ImageProviderAuthMode.NONE,
    val authHeaderName: String = "Authorization",
    val authQueryParamName: String = "apikey",
    val allowAnonymousFallbackKey: String = "",
    val extraHeadersJson: String = "",
    val bodyTemplateJson: String = "",
    val responseFormat: ImageResponseFormat = ImageResponseFormat.AUTO_JSON,
    val imageJsonPath: String = "",
    val jobIdJsonPath: String = "id",
    val pollStatusJsonPath: String = "done",
    val pollDoneValue: String = "true",
    val pollErrorJsonPath: String = "faulted",
    val pollImageJsonPath: String = "",
    val creditsJsonPath: String = "",
    val creditsUnitLabel: String = "",
    val modelId: String = "",
    val availableModels: List<String> = emptyList(),
    val timeoutSeconds: Int = 90,
    val pollIntervalMs: Long = 2200L,
    val maxPollSeconds: Int = 120,
    val supportedAspectRatios: List<String> = ImageAspectOption.entries.map { it.id },
    val customStyles: List<ImageStyleOption> = emptyList(),
    val maxBatchCount: Int = 4,
    val supportsNegativePrompt: Boolean = true,
    val supportsSeed: Boolean = true,
    val supportsSteps: Boolean = true,
    val supportsCfg: Boolean = true,
    val supportsResolution: Boolean = true,
    val supportsNsfwToggle: Boolean = false,
    val nsfwParameterNote: String = "",
    val pricingNote: String = "",
    val documentationUrl: String = "",
    val isBuiltInPreset: Boolean = false
) {
    val requiresApiKey: Boolean
        get() = kind == ImageProviderKind.CUSTOM_REST_API &&
            authMode != ImageProviderAuthMode.NONE &&
            allowAnonymousFallbackKey.isBlank()

    val supportsCustomModelSelection: Boolean
        get() = kind == ImageProviderKind.LOCAL_ONNX ||
            availableModels.isNotEmpty() ||
            modelId.isNotBlank() ||
            modelsEndpointUrl.isNotBlank() ||
            bodyTemplateJson.contains("{{model}}") ||
            endpointUrl.contains("{{model}}")

    fun resolvedAspectOptions(): List<ImageAspectOption> {
        val allowed = supportedAspectRatios.toSet()
        return ImageAspectOption.entries.filter { it.id in allowed }.ifEmpty { listOf(ImageAspectOption.SQUARE) }
    }

    fun resolvedStyles(): List<ImageStyleOption> {
        if (customStyles.isEmpty()) return DEFAULT_CHAT_IMAGE_STYLES
        val merged = LinkedHashMap<String, ImageStyleOption>()
        DEFAULT_CHAT_IMAGE_STYLES.forEach { merged[it.id] = it }
        customStyles.forEach { merged[it.id] = it }
        return merged.values.toList()
    }
}

@Serializable
data class ImageProviderSettingsConfig(
    val providers: List<ImageProviderProfile> = ImageProviderPresets.defaultProviders(),
    val activeProviderId: String = IMAGE_PROVIDER_PERCHANCE_ID,
    val activeModelByProviderId: Map<String, String> = emptyMap(),
    val autoInterpretChatContextWithAi: Boolean = true
) {
    fun normalizedProviders(): List<ImageProviderProfile> {
        val base = if (providers.isEmpty()) ImageProviderPresets.defaultProviders() else providers
        val byId = LinkedHashMap<String, ImageProviderProfile>()
        base.forEach { p ->
            if (p.id.isNotBlank()) byId[p.id] = p
        }
        // Ensure Local ONNX bridge & Perchance stay present if missing from legacy saved file
        if (!byId.containsKey(IMAGE_PROVIDER_LOCAL_ONNX_ID)) {
            byId[IMAGE_PROVIDER_LOCAL_ONNX_ID] = ImageProviderPresets.localOnnxProfile()
        }
        if (!byId.containsKey(IMAGE_PROVIDER_PERCHANCE_ID)) {
            byId[IMAGE_PROVIDER_PERCHANCE_ID] = ImageProviderPresets.perchanceProfile()
        }
        return byId.values.toList()
    }

    fun resolveActiveProvider(): ImageProviderProfile {
        val list = normalizedProviders()
        return list.firstOrNull { it.id == activeProviderId && it.enabled }
            ?: list.firstOrNull { it.enabled }
            ?: list.first()
    }

    fun resolveModelFor(provider: ImageProviderProfile, fallbackLocalModelId: String = ""): String {
        val mapped = activeModelByProviderId[provider.id]?.trim().orEmpty()
        if (mapped.isNotEmpty()) return mapped
        if (provider.kind == ImageProviderKind.LOCAL_ONNX && fallbackLocalModelId.isNotBlank()) {
            return fallbackLocalModelId
        }
        return provider.modelId.trim().ifBlank { provider.availableModels.firstOrNull().orEmpty() }
    }
}

data class ImageGenerationBatchRequest(
    val providerId: String,
    val modelId: String,
    val positivePrompt: String,
    val negativePrompt: String = "",
    val styleId: String = "none",
    val customStyleText: String = "",
    val aspectOption: ImageAspectOption = ImageAspectOption.SQUARE,
    val width: Int = 512,
    val height: Int = 512,
    val count: Int = 1,
    val steps: Int = 20,
    val guidanceScale: Float = 7.0f,
    val seed: Long? = null,
    val allowNsfwFictional: Boolean = false
)

object ImageProviderPresets {

    fun localOnnxProfile(): ImageProviderProfile = ImageProviderProfile(
        id = IMAGE_PROVIDER_LOCAL_ONNX_ID,
        name = "Local en dispositivo (ONNX)",
        kind = ImageProviderKind.LOCAL_ONNX,
        enabled = true,
        supportedAspectRatios = listOf(
            ImageAspectOption.SQUARE.id,
            ImageAspectOption.PORTRAIT_2_3.id,
            ImageAspectOption.LANDSCAPE_3_2.id
        ),
        maxBatchCount = 4,
        supportsNegativePrompt = true,
        supportsSeed = true,
        supportsSteps = true,
        supportsCfg = true,
        supportsResolution = true,
        supportsNsfwToggle = false,
        pricingNote = "100% gratis y offline usando tus modelos ONNX descargados en Kuro.",
        isBuiltInPreset = true
    )

    fun perchanceProfile(): ImageProviderProfile = ImageProviderProfile(
        id = IMAGE_PROVIDER_PERCHANCE_ID,
        name = "Perchance AI",
        kind = ImageProviderKind.PERCHANCE_WEB,
        enabled = true,
        endpointUrl = "https://perchance.org/ai-text-to-image-generator",
        supportedAspectRatios = listOf(
            ImageAspectOption.SQUARE.id,
            ImageAspectOption.PORTRAIT_2_3.id,
            ImageAspectOption.PORTRAIT_3_4.id,
            ImageAspectOption.LANDSCAPE_3_2.id,
            ImageAspectOption.WIDESCREEN_16_9.id
        ),
        customStyles = listOf(
            ImageStyleOption("none", "No style (Original)", "", ""),
            ImageStyleOption("painted_anime", "Painted Anime", "painted anime style, vibrant detailed digital anime painting", ""),
            ImageStyleOption("casual_photo", "Casual Photo", "casual candid photography, natural ambient lighting", ""),
            ImageStyleOption("cinematic", "Cinematográfico", "cinematic still, dramatic lighting, shallow depth of field", ""),
            ImageStyleOption("digital_painting", "Digital Painting", "digital painting, rich brushstrokes, artistic composition", ""),
            ImageStyleOption("concept_art", "Concept Art", "concept art, detailed environment and character design", ""),
            ImageStyleOption("3d_disney", "3D Animado", "3D animated movie style, expressive lighting, polished materials", ""),
            ImageStyleOption("dark_fantasy", "Dark Fantasy", "dark fantasy art, moody chiaroscuro atmosphere, ornate details", "")
        ),
        maxBatchCount = 4,
        supportsNegativePrompt = true,
        supportsSeed = false,
        supportsSteps = false,
        supportsCfg = true,
        supportsResolution = false,
        supportsNsfwToggle = false,
        pricingNote = "Gratis sin clave mediante WebView aislada (sostenido por anuncios del sitio; no tiene API REST oficial).",
        documentationUrl = "https://perchance.org/ai-text-to-image-generator",
        isBuiltInPreset = true
    )

    fun aiHordeProfile(): ImageProviderProfile = ImageProviderProfile(
        id = IMAGE_PROVIDER_AI_HORDE_ID,
        name = "AI Horde (API Gratis)",
        kind = ImageProviderKind.CUSTOM_REST_API,
        enabled = true,
        endpointUrl = "https://aihorde.net/api/v2/generate/async",
        pollEndpointTemplate = "https://aihorde.net/api/v2/generate/status/{{job_id}}",
        modelsEndpointUrl = "https://aihorde.net/api/v2/status/models?type=image",
        creditsEndpointUrl = "https://aihorde.net/api/v2/find_user",
        httpMethod = "POST",
        authMode = ImageProviderAuthMode.HEADER_KEY,
        authHeaderName = "apikey",
        allowAnonymousFallbackKey = "0000000000",
        extraHeadersJson = "{\"Client-Agent\":\"KuroLibrary:2.0:android\"}",
        bodyTemplateJson = """
{
  "prompt": "{{prompt_with_negative}}",
  "params": {
    "width": {{width}},
    "height": {{height}},
    "steps": {{steps}},
    "cfg_scale": {{cfg}},
    "n": {{count}},
    "seed": "{{seed_or_empty}}"
  },
  "nsfw": {{nsfw}},
  "censor_nsfw": {{censor_nsfw}},
  "models": ["{{model}}"],
  "r2": true
}
        """.trim(),
        responseFormat = ImageResponseFormat.ASYNC_JOB_POLL,
        jobIdJsonPath = "id",
        pollStatusJsonPath = "done",
        pollDoneValue = "true",
        pollErrorJsonPath = "faulted",
        pollImageJsonPath = "generations[*].img",
        creditsJsonPath = "kudos",
        creditsUnitLabel = "Kudos",
        modelId = "Deliberate",
        availableModels = listOf("Deliberate", "stable_diffusion", "Anything Diffusion", "Dreamshaper", "ICBINP - I Can't Believe It's Not Photography"),
        timeoutSeconds = 45,
        pollIntervalMs = 2500L,
        maxPollSeconds = 150,
        supportedAspectRatios = listOf(
            ImageAspectOption.SQUARE.id,
            ImageAspectOption.PORTRAIT_2_3.id,
            ImageAspectOption.PORTRAIT_3_4.id,
            ImageAspectOption.LANDSCAPE_3_2.id,
            ImageAspectOption.WIDESCREEN_16_9.id
        ),
        maxBatchCount = 4,
        supportsNegativePrompt = true,
        supportsSeed = true,
        supportsSteps = true,
        supportsCfg = true,
        supportsResolution = true,
        supportsNsfwToggle = true,
        nsfwParameterNote = "Envía nsfw=true a nodos voluntarios que aceptan contenido adulto ficticio; la red aplica bloqueos anti-CSAM/ilegalidad.",
        pricingNote = "API comunitaria 100% gratuita. Funciona sin clave (anónimo 0000000000, cola más lenta) o con API Key gratuita de aihorde.net + Kudos.",
        documentationUrl = "https://aihorde.net/api/",
        isBuiltInPreset = true
    )

    fun pollinationsProfile(): ImageProviderProfile = ImageProviderProfile(
        id = IMAGE_PROVIDER_POLLINATIONS_ID,
        name = "Pollinations AI",
        kind = ImageProviderKind.CUSTOM_REST_API,
        enabled = true,
        endpointUrl = "https://gen.pollinations.ai/image/{{url_prompt}}?model={{model}}&width={{width}}&height={{height}}&seed={{seed}}&nologo=true",
        modelsEndpointUrl = "https://gen.pollinations.ai/v1/models",
        httpMethod = "GET",
        authMode = ImageProviderAuthMode.BEARER,
        authHeaderName = "Authorization",
        responseFormat = ImageResponseFormat.DIRECT_BINARY,
        modelId = "flux",
        availableModels = listOf("flux", "turbo", "zimage"),
        timeoutSeconds = 90,
        maxBatchCount = 4,
        supportsNegativePrompt = false,
        supportsSeed = true,
        supportsSteps = false,
        supportsCfg = false,
        supportsResolution = true,
        supportsNsfwToggle = false,
        pricingNote = "Requiere API Key de enter.pollinations.ai (incluye créditos Pollen gratuitos/económicos en modelos estándar).",
        documentationUrl = "https://enter.pollinations.ai",
        isBuiltInPreset = true
    )

    fun veniceAiProfile(): ImageProviderProfile = ImageProviderProfile(
        id = IMAGE_PROVIDER_VENICE_ID,
        name = "Venice AI (API)",
        kind = ImageProviderKind.CUSTOM_REST_API,
        enabled = true,
        endpointUrl = "https://api.venice.ai/api/v1/image/generate",
        modelsEndpointUrl = "https://api.venice.ai/api/v1/models?type=image",
        httpMethod = "POST",
        authMode = ImageProviderAuthMode.BEARER,
        authHeaderName = "Authorization",
        bodyTemplateJson = """
{
  "model": "{{model}}",
  "prompt": {{prompt_json}},
  "negative_prompt": {{negative_prompt_json}},
  "width": {{width}},
  "height": {{height}},
  "steps": {{steps}},
  "cfg_scale": {{cfg}},
  "seed": {{seed}},
  "variants": {{count}},
  "safe_mode": {{censor_nsfw}},
  "return_binary": false,
  "format": "webp"
}
        """.trim(),
        responseFormat = ImageResponseFormat.JSON_BASE64,
        imageJsonPath = "images[*]",
        modelId = "z-image-turbo",
        availableModels = listOf("z-image-turbo", "venice-sd35", "qwen-image", "lustify-sdxl"),
        timeoutSeconds = 90,
        maxBatchCount = 4,
        supportsNegativePrompt = true,
        supportsSeed = true,
        supportsSteps = true,
        supportsCfg = true,
        supportsResolution = true,
        supportsNsfwToggle = true,
        nsfwParameterNote = "Permite safe_mode=false y modelos sin censura para ficción adulta en cuentas con créditos API.",
        pricingNote = "API de pago por uso (créditos API en venice.ai). Los límites gratuitos de la web no otorgan créditos gratuitos para API.",
        documentationUrl = "https://docs.venice.ai",
        isBuiltInPreset = true
    )

    fun openAiCompatProfile(): ImageProviderProfile = ImageProviderProfile(
        id = IMAGE_PROVIDER_OPENAI_COMPAT_ID,
        name = "OpenAI / Compatible (/images/generations)",
        kind = ImageProviderKind.CUSTOM_REST_API,
        enabled = false,
        endpointUrl = "https://api.openai.com/v1/images/generations",
        httpMethod = "POST",
        authMode = ImageProviderAuthMode.BEARER,
        authHeaderName = "Authorization",
        bodyTemplateJson = """
{
  "model": "{{model}}",
  "prompt": {{prompt_json}},
  "n": {{count}},
  "size": "{{width}}x{{height}}"
}
        """.trim(),
        responseFormat = ImageResponseFormat.AUTO_JSON,
        imageJsonPath = "data[*].url",
        modelId = "gpt-image-1",
        availableModels = listOf("gpt-image-1", "dall-e-3"),
        timeoutSeconds = 90,
        supportedAspectRatios = listOf(
            ImageAspectOption.SQUARE.id,
            ImageAspectOption.PORTRAIT_2_3.id,
            ImageAspectOption.LANDSCAPE_3_2.id
        ),
        maxBatchCount = 4,
        supportsNegativePrompt = false,
        supportsSeed = false,
        supportsSteps = false,
        supportsCfg = false,
        supportsResolution = true,
        supportsNsfwToggle = false,
        pricingNote = "Compatible con OpenAI, Together AI, Fireworks, Grok/xAI u otros proxies /v1/images/generations (requiere tu clave API y saldo según proveedor).",
        documentationUrl = "https://platform.openai.com/docs/api-reference/images",
        isBuiltInPreset = true
    )

    fun defaultProviders(): List<ImageProviderProfile> = listOf(
        perchanceProfile(),
        aiHordeProfile(),
        pollinationsProfile(),
        veniceAiProfile(),
        openAiCompatProfile(),
        localOnnxProfile()
    )
}
