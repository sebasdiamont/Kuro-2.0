package com.example.data.aichat

import com.example.data.model.TranslationAuthMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Shared JSON codec for AI Chat persistence and character import/export.
 * Unknown fields are ignored so forward/backward schema evolution and third-party
 * exports stay safe without deserializing unexpected properties.
 */
val AiChatJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
    explicitNulls = false
}

val AiChatPrettyJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
    explicitNulls = false
}

const val AI_CHAT_DEFAULT_USER_NAME = "Usuario"
const val AI_CHAT_ROLE_SYSTEM_IMAGE = "system_image"
const val AI_CHAT_MAX_IMPORT_BYTES = 8 * 1024 * 1024 // 8 MB
const val AI_CHAT_MAX_MEDIA_BYTES = 12 * 1024 * 1024 // 12 MB
const val AI_CHAT_EXPORT_SCHEMA_VERSION = 1
const val AI_CHAT_MAX_PERSONAS = 100

data class AiChatProviderCapabilities(
    val supportsTemperature: Boolean = true,
    val supportsTopP: Boolean = true,
    val supportsTopK: Boolean = false,
    val supportsFrequencyPenalty: Boolean = false,
    val supportsPresencePenalty: Boolean = false,
    val supportsMaxOutputTokens: Boolean = true,
    val supportsStopSequences: Boolean = false,
    val supportsStreaming: Boolean = true,
    val minTemperature: Float = 0.0f,
    val maxTemperature: Float = 2.0f,
    val maxTopK: Int = 100,
    val maxOutputTokensLimit: Int = 32768,
    val maxStopSequences: Int = 4
)

@Serializable
enum class AiChatProviderFormat(
    val id: String,
    val labelEs: String,
    val shortLabelEs: String,
    val descriptionEs: String
) {
    @SerialName("gemini_api")
    GEMINI_API(
        id = "gemini_api",
        labelEs = "Gemini (Google AI)",
        shortLabelEs = "Gemini",
        descriptionEs = "API oficial de Google Gemini con streaming SSE, parámetro topK y selección manual del modelo."
    ),

    @SerialName("openai_compatible")
    OPENAI_COMPATIBLE(
        id = "openai_compatible",
        labelEs = "OpenAI / Compatible",
        shortLabelEs = "OpenAI API",
        descriptionEs = "Compatible con OpenAI y endpoints /chat/completions (DeepSeek, OpenRouter, Groq, Ollama, LM Studio y proxies)."
    ),

    @SerialName("custom_rest_json")
    CUSTOM_REST_JSON(
        id = "custom_rest_json",
        labelEs = "Endpoint REST / JSON personalizado",
        shortLabelEs = "REST JSON",
        descriptionEs = "Adaptador POST JSON flexible para servidores o proxies propios con cabeceras y autenticación configurables."
    ),

    @SerialName("local_private_model")
    LOCAL_PRIVATE_MODEL(
        id = "local_private_model",
        labelEs = "Modelo privado local (en dispositivo)",
        shortLabelEs = "Local privado",
        descriptionEs = "Importa y usa tus propios modelos locales (GGUF, LiteRT-LM, Task, Safetensors, etc.) directamente en el dispositivo, sin internet ni servidores externos."
    );

    val capabilities: AiChatProviderCapabilities
        get() = when (this) {
            GEMINI_API -> AiChatProviderCapabilities(
                supportsTemperature = true,
                supportsTopP = true,
                supportsTopK = true,
                supportsFrequencyPenalty = true,
                supportsPresencePenalty = true,
                supportsMaxOutputTokens = true,
                supportsStopSequences = true,
                supportsStreaming = true,
                minTemperature = 0.0f,
                maxTemperature = 2.0f,
                maxTopK = 100,
                maxOutputTokensLimit = 65536,
                maxStopSequences = 5
            )

            OPENAI_COMPATIBLE -> AiChatProviderCapabilities(
                supportsTemperature = true,
                supportsTopP = true,
                supportsTopK = false, // Standard OpenAI-compatible endpoints reject unknown top_k
                supportsFrequencyPenalty = true,
                supportsPresencePenalty = true,
                supportsMaxOutputTokens = true,
                supportsStopSequences = true,
                supportsStreaming = true,
                minTemperature = 0.0f,
                maxTemperature = 2.0f,
                maxTopK = 0,
                maxOutputTokensLimit = 128000,
                maxStopSequences = 4
            )

            CUSTOM_REST_JSON -> AiChatProviderCapabilities(
                supportsTemperature = true,
                supportsTopP = true,
                supportsTopK = false,
                supportsFrequencyPenalty = false,
                supportsPresencePenalty = false,
                supportsMaxOutputTokens = true,
                supportsStopSequences = false,
                supportsStreaming = true, // Enabled when server replies with text/event-stream
                minTemperature = 0.0f,
                maxTemperature = 2.0f,
                maxTopK = 0,
                maxOutputTokensLimit = 32768,
                maxStopSequences = 0
            )

            LOCAL_PRIVATE_MODEL -> AiChatProviderCapabilities(
                supportsTemperature = true,
                supportsTopP = true,
                supportsTopK = true,
                supportsFrequencyPenalty = false,
                supportsPresencePenalty = false,
                supportsMaxOutputTokens = true,
                supportsStopSequences = false,
                supportsStreaming = true,
                minTemperature = 0.0f,
                maxTemperature = 2.0f,
                maxTopK = 100,
                maxOutputTokensLimit = 8192,
                maxStopSequences = 0
            )
        }
}

@Serializable
data class AiChatProviderProfile(
    val id: String,
    val name: String,
    val format: AiChatProviderFormat,
    val baseUrl: String = "",
    val endpointPath: String = "",
    val modelId: String = "",
    val authMode: TranslationAuthMode = TranslationAuthMode.BEARER,
    val authHeaderName: String = "Authorization",
    val extraHeadersJson: String = "",
    val timeoutSeconds: Int = 60,
    val isBuiltInTemplate: Boolean = false,
    val modelExamples: List<String> = emptyList()
) {
    val requiresApiKey: Boolean
        get() = format != AiChatProviderFormat.LOCAL_PRIVATE_MODEL && authMode != TranslationAuthMode.NONE

    val requiresBaseUrl: Boolean
        get() = format != AiChatProviderFormat.LOCAL_PRIVATE_MODEL

    val requiresManualModelId: Boolean
        get() = format == AiChatProviderFormat.OPENAI_COMPATIBLE || format == AiChatProviderFormat.GEMINI_API
}

const val AI_CHAT_PROVIDER_GEMINI_ID = "aichat_gemini"
const val AI_CHAT_PROVIDER_OPENAI_ID = "aichat_openai"
const val AI_CHAT_PROVIDER_DEEPSEEK_ID = "aichat_deepseek"
const val AI_CHAT_PROVIDER_OPENROUTER_ID = "aichat_openrouter"
const val AI_CHAT_PROVIDER_LOCAL_ID = "aichat_local_ollama"
const val AI_CHAT_PROVIDER_ON_DEVICE_ID = "aichat_on_device"
const val AI_CHAT_PROVIDER_CUSTOM_ID = "aichat_custom_proxy"

val DEFAULT_AI_CHAT_PROVIDERS: List<AiChatProviderProfile> = listOf(
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_GEMINI_ID,
        name = "Gemini (Google AI)",
        format = AiChatProviderFormat.GEMINI_API,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        modelId = "gemini-2.5-flash",
        authMode = TranslationAuthMode.HEADER_KEY,
        authHeaderName = "x-goog-api-key",
        timeoutSeconds = 60,
        isBuiltInTemplate = true,
        modelExamples = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
    ),
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_OPENAI_ID,
        name = "OpenAI",
        format = AiChatProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://api.openai.com/v1",
        modelId = "gpt-4.1",
        authMode = TranslationAuthMode.BEARER,
        authHeaderName = "Authorization",
        timeoutSeconds = 60,
        isBuiltInTemplate = true,
        modelExamples = listOf("gpt-4.1", "gpt-4o", "gpt-4.1-mini", "o4-mini")
    ),
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_DEEPSEEK_ID,
        name = "DeepSeek",
        format = AiChatProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://api.deepseek.com/v1",
        modelId = "deepseek-chat",
        authMode = TranslationAuthMode.BEARER,
        authHeaderName = "Authorization",
        timeoutSeconds = 75,
        isBuiltInTemplate = true,
        modelExamples = listOf("deepseek-chat", "deepseek-reasoner")
    ),
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_OPENROUTER_ID,
        name = "OpenRouter",
        format = AiChatProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://openrouter.ai/api/v1",
        modelId = "",
        authMode = TranslationAuthMode.BEARER,
        authHeaderName = "Authorization",
        timeoutSeconds = 75,
        isBuiltInTemplate = true,
        modelExamples = listOf(
            "google/gemini-2.5-flash",
            "deepseek/deepseek-chat-v3-0324",
            "meta-llama/llama-3.3-70b-instruct"
        )
    ),
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_LOCAL_ID,
        name = "Ollama / LM Studio (Local)",
        format = AiChatProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "http://127.0.0.1:11434/v1",
        modelId = "",
        authMode = TranslationAuthMode.NONE,
        authHeaderName = "",
        timeoutSeconds = 120,
        isBuiltInTemplate = true,
        modelExamples = listOf("llama3.2", "gemma3", "qwen2.5", "mistral")
    ),
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_ON_DEVICE_ID,
        name = "Modelo privado local (en dispositivo)",
        format = AiChatProviderFormat.LOCAL_PRIVATE_MODEL,
        baseUrl = "",
        modelId = "",
        authMode = TranslationAuthMode.NONE,
        authHeaderName = "",
        timeoutSeconds = 180,
        isBuiltInTemplate = true,
        modelExamples = emptyList()
    ),
    AiChatProviderProfile(
        id = AI_CHAT_PROVIDER_CUSTOM_ID,
        name = "Proxy / Endpoint compatible",
        format = AiChatProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "",
        modelId = "",
        authMode = TranslationAuthMode.NONE,
        authHeaderName = "Authorization",
        timeoutSeconds = 60,
        isBuiltInTemplate = true,
        modelExamples = listOf("gemini-2.5-flash", "gpt-4o", "deepseek-chat")
    )
)

/**
 * Explicit HTTP/SOCKS proxy settings. The proxy password is NEVER stored here;
 * it lives encrypted in [AiChatCredentialVault].
 */
@Serializable
data class AiChatProxyConfig(
    val enabled: Boolean = false,
    val type: String = "HTTP", // "HTTP" or "SOCKS"
    val host: String = "",
    val port: Int = 8080,
    val username: String = ""
)

enum class AiChatThinkingLevel(
    val id: String,
    val shortLabel: String,
    val menuLabel: String,
    val descriptionEs: String
) {
    AUTO("auto", "Auto", "Automático", "Rápido en Qwen 3 local / por defecto en API"),
    OFF("off", "Off", "Desactivado", "Respuesta directa y más rápida"),
    LOW("low", "Mínimo", "Mínimo", "Razonamiento breve"),
    MEDIUM("medium", "Medio", "Medio", "Razonamiento equilibrado"),
    HIGH("high", "Alto", "Alto", "Razonamiento profundo");

    companion object {
        fun fromId(raw: String?): AiChatThinkingLevel {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean } ?: AUTO
        }
    }
}

@Serializable
data class AiChatGenerationParams(
    val temperature: Float = 0.85f,
    val topP: Float = 0.95f,
    val topK: Int? = 40,
    val frequencyPenalty: Float? = null,
    val presencePenalty: Float? = null,
    val maxOutputTokens: Int = 1024,
    val stopSequences: List<String> = emptyList(),
    val thinkingLevel: String = AiChatThinkingLevel.AUTO.id
) {
    val resolvedThinkingLevel: AiChatThinkingLevel
        get() = AiChatThinkingLevel.fromId(thinkingLevel)

    /**
     * Returns a copy strictly clamped and stripped to what [format] supports so
     * unsupported fields (such as top_k on OpenAI) are never transmitted.
     */
    fun validatedFor(format: AiChatProviderFormat): AiChatGenerationParams {
        val caps = format.capabilities
        val cleanStops = if (caps.supportsStopSequences) {
            stopSequences.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(caps.maxStopSequences)
        } else {
            emptyList()
        }
        return AiChatGenerationParams(
            temperature = temperature.coerceIn(caps.minTemperature, caps.maxTemperature).round2(),
            topP = topP.coerceIn(0.05f, 1.0f).round2(),
            topK = if (caps.supportsTopK && topK != null) topK.coerceIn(1, caps.maxTopK) else null,
            frequencyPenalty = if (caps.supportsFrequencyPenalty && frequencyPenalty != null) {
                frequencyPenalty.coerceIn(-2.0f, 2.0f).round2()
            } else {
                null
            },
            presencePenalty = if (caps.supportsPresencePenalty && presencePenalty != null) {
                presencePenalty.coerceIn(-2.0f, 2.0f).round2()
            } else {
                null
            },
            maxOutputTokens = maxOutputTokens.coerceIn(32, caps.maxOutputTokensLimit),
            stopSequences = cleanStops,
            thinkingLevel = AiChatThinkingLevel.fromId(thinkingLevel).id
        )
    }

    fun validationErrorsFor(format: AiChatProviderFormat): List<String> {
        val caps = format.capabilities
        val errors = mutableListOf<String>()
        if (temperature < caps.minTemperature || temperature > caps.maxTemperature) {
            errors += "Temperatura debe estar entre ${caps.minTemperature} y ${caps.maxTemperature}."
        }
        if (topP < 0.05f || topP > 1.0f) {
            errors += "Top P debe estar entre 0.05 y 1.0."
        }
        if (caps.supportsTopK && topK != null && (topK < 1 || topK > caps.maxTopK)) {
            errors += "Top K debe estar entre 1 y ${caps.maxTopK}."
        }
        if (caps.supportsFrequencyPenalty && frequencyPenalty != null && frequencyPenalty !in -2.0f..2.0f) {
            errors += "Penalización de frecuencia debe estar entre -2.0 y 2.0."
        }
        if (caps.supportsPresencePenalty && presencePenalty != null && presencePenalty !in -2.0f..2.0f) {
            errors += "Penalización de presencia debe estar entre -2.0 y 2.0."
        }
        if (maxOutputTokens < 32 || maxOutputTokens > caps.maxOutputTokensLimit) {
            errors += "Máximo de tokens debe estar entre 32 y ${caps.maxOutputTokensLimit}."
        }
        if (caps.supportsStopSequences && stopSequences.size > caps.maxStopSequences) {
            errors += "Máximo ${caps.maxStopSequences} secuencias de parada."
        }
        return errors
    }

    companion object {
        val DEFAULT = AiChatGenerationParams()
    }
}

private fun Float.round2(): Float = (this * 100f).roundToInt() / 100f

@Serializable
data class AiChatAppearance(
    val autoScroll: Boolean = true,
    val streamingEnabled: Boolean = true,
    val highlightColorsEnabled: Boolean = true,
    val themeId: String = "kuro_obsidian",
    val backgroundImagePath: String? = null,
    val backgroundOpacity: Float = 0.28f,
    val backgroundBlurDp: Float = 0f,
    val fontSizeSp: Float = 15f,
    val normalTextHex: String = "#F4F5FA",
    val italicTextHex: String = "#AEB5C9",
    val boldTextHex: String = "#FFFFFF",
    val codeTextHex: String = "#38BDF8",
    val dialogueTextHex: String = "#C4B5FD",
    val userBubbleHex: String = "#2A1F4D",
    val assistantBubbleHex: String = "#161822"
) {
    fun clamped(): AiChatAppearance = copy(
        backgroundOpacity = backgroundOpacity.coerceIn(0.0f, 0.90f),
        backgroundBlurDp = backgroundBlurDp.coerceIn(0.0f, 24.0f),
        fontSizeSp = fontSizeSp.coerceIn(12.0f, 22.0f),
        normalTextHex = AiChatUrlValidator.normalizeHexColor(normalTextHex, DEFAULT.normalTextHex),
        italicTextHex = AiChatUrlValidator.normalizeHexColor(italicTextHex, DEFAULT.italicTextHex),
        boldTextHex = AiChatUrlValidator.normalizeHexColor(boldTextHex, DEFAULT.boldTextHex),
        codeTextHex = AiChatUrlValidator.normalizeHexColor(codeTextHex, DEFAULT.codeTextHex),
        dialogueTextHex = AiChatUrlValidator.normalizeHexColor(dialogueTextHex, DEFAULT.dialogueTextHex),
        userBubbleHex = AiChatUrlValidator.normalizeHexColor(userBubbleHex, DEFAULT.userBubbleHex),
        assistantBubbleHex = AiChatUrlValidator.normalizeHexColor(assistantBubbleHex, DEFAULT.assistantBubbleHex)
    )

    companion object {
        val DEFAULT = AiChatAppearance()
    }
}

data class AiChatThemePreset(
    val id: String,
    val labelEs: String,
    val normalTextHex: String,
    val italicTextHex: String,
    val boldTextHex: String,
    val codeTextHex: String,
    val dialogueTextHex: String,
    val userBubbleHex: String,
    val assistantBubbleHex: String
)

val AI_CHAT_THEME_PRESETS: List<AiChatThemePreset> = listOf(
    AiChatThemePreset(
        id = "kuro_obsidian",
        labelEs = "Kuro Obsidiana",
        normalTextHex = "#F4F5FA",
        italicTextHex = "#AEB5C9",
        boldTextHex = "#FFFFFF",
        codeTextHex = "#38BDF8",
        dialogueTextHex = "#C4B5FD",
        userBubbleHex = "#2A1F4D",
        assistantBubbleHex = "#161822"
    ),
    AiChatThemePreset(
        id = "amoled_ink",
        labelEs = "Tinta AMOLED",
        normalTextHex = "#F8FAFC",
        italicTextHex = "#94A3B8",
        boldTextHex = "#FFFFFF",
        codeTextHex = "#7DD3FC",
        dialogueTextHex = "#E2E8F0",
        userBubbleHex = "#1E1B2E",
        assistantBubbleHex = "#0D0E14"
    ),
    AiChatThemePreset(
        id = "amber_noir",
        labelEs = "Ámbar Nocturno",
        normalTextHex = "#F5F0E6",
        italicTextHex = "#B8AD9B",
        boldTextHex = "#FFFBEB",
        codeTextHex = "#FCD34D",
        dialogueTextHex = "#FBBF24",
        userBubbleHex = "#332618",
        assistantBubbleHex = "#171411"
    ),
    AiChatThemePreset(
        id = "crimson_dusk",
        labelEs = "Ocaso Carmesí",
        normalTextHex = "#F7EFF2",
        italicTextHex = "#B9A5AE",
        boldTextHex = "#FFFFFF",
        codeTextHex = "#FDA4AF",
        dialogueTextHex = "#FB7185",
        userBubbleHex = "#3A1B27",
        assistantBubbleHex = "#181217"
    ),
    AiChatThemePreset(
        id = "emerald_slate",
        labelEs = "Pizarra Esmeralda",
        normalTextHex = "#ECFDF5",
        italicTextHex = "#9CB8AE",
        boldTextHex = "#FFFFFF",
        codeTextHex = "#67E8F9",
        dialogueTextHex = "#6EE7B7",
        userBubbleHex = "#16302B",
        assistantBubbleHex = "#111918"
    )
)

fun AiChatAppearance.applyingPreset(preset: AiChatThemePreset): AiChatAppearance = copy(
    themeId = preset.id,
    normalTextHex = preset.normalTextHex,
    italicTextHex = preset.italicTextHex,
    boldTextHex = preset.boldTextHex,
    codeTextHex = preset.codeTextHex,
    dialogueTextHex = preset.dialogueTextHex,
    userBubbleHex = preset.userBubbleHex,
    assistantBubbleHex = preset.assistantBubbleHex
)

@Serializable
data class AiChatMemoryConfig(
    val enabled: Boolean = true,
    val autoSummarizeEnabled: Boolean = false,
    val autoSummarizeAfterMessages: Int = 24,
    val contextWindowMessages: Int = 30,
    val preserveEvents: Boolean = true,
    val preserveRelationships: Boolean = true,
    val preserveTraits: Boolean = true,
    val preserveFacts: Boolean = true
) {
    fun clamped(): AiChatMemoryConfig = copy(
        autoSummarizeAfterMessages = autoSummarizeAfterMessages.coerceIn(8, 120),
        contextWindowMessages = contextWindowMessages.coerceIn(1, 120)
    )

    companion object {
        val DEFAULT = AiChatMemoryConfig()
    }
}

@Serializable
data class AiChatPromptControlConfig(
    val includeDescription: Boolean = true,
    val includePersonality: Boolean = true,
    val includeBehaviorInstructions: Boolean = true,
    val includeScenario: Boolean = true,
    val includeExampleDialogues: Boolean = true,
    val includeExtraModelInstructions: Boolean = true,
    val includePersonaDescription: Boolean = true,
    val includeGlobalInstructions: Boolean = true,
    val includeGreetingInHistory: Boolean = true,
    val autoTrimToModelContext: Boolean = true
) {
    companion object {
        val DEFAULT = AiChatPromptControlConfig()
    }
}

@Serializable
data class AiChatExtraInstructions(
    val characterInstructions: String = "",
    val systemInstructions: String = "",
    val personalityAndStyle: String = "",
    val messageFormat: String = "",
    val additionalContext: String = ""
) {
    val isBlank: Boolean
        get() = characterInstructions.isBlank() &&
            systemInstructions.isBlank() &&
            personalityAndStyle.isBlank() &&
            messageFormat.isBlank() &&
            additionalContext.isBlank()

    companion object {
        val EMPTY = AiChatExtraInstructions()
    }
}

@Serializable
data class AiChatCharacterOverrides(
    val providerId: String? = null,
    val modelId: String? = null,
    val translationProviderId: String? = null,
    val translationModelId: String? = null,
    val generationParams: AiChatGenerationParams? = null,
    val appearance: AiChatAppearance? = null,
    val extraInstructions: AiChatExtraInstructions? = null,
    val memoryConfig: AiChatMemoryConfig? = null
) {
    val hasAnyOverride: Boolean
        get() = providerId != null ||
            !modelId.isNullOrBlank() ||
            translationProviderId != null ||
            !translationModelId.isNullOrBlank() ||
            generationParams != null ||
            appearance != null ||
            (extraInstructions != null && !extraInstructions.isBlank) ||
            memoryConfig != null
}

@Serializable
data class AiChatUserPersona(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

@Serializable
data class AiChatCharacter(
    val id: String,
    val name: String,
    val avatarPath: String? = null,
    val description: String = "",
    val personality: String = "",
    val behaviorInstructions: String = "",
    val scenario: String = "",
    val firstMessage: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val exampleDialogues: String = "",
    val extraModelInstructions: String = "",
    val overrides: AiChatCharacterOverrides = AiChatCharacterOverrides(),
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    fun allGreetings(): List<String> =
        (listOf(firstMessage) + alternateGreetings).filter { it.isNotBlank() }
}

/**
 * Portable JSON card for exporting/importing characters.
 * Intentionally omits API keys, provider credentials, and device file paths.
 */
@Serializable
data class AiChatCharacterExport(
    val schemaVersion: Int = AI_CHAT_EXPORT_SCHEMA_VERSION,
    val name: String = "",
    val description: String = "",
    val personality: String = "",
    val behaviorInstructions: String = "",
    val scenario: String = "",
    val firstMessage: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val exampleDialogues: String = "",
    val extraModelInstructions: String = "",
    val extraInstructions: AiChatExtraInstructions = AiChatExtraInstructions.EMPTY
) {
    fun toCharacter(newId: String, nowMs: Long, fallbackName: String = ""): AiChatCharacter {
        val resolvedName = name.trim().ifEmpty { fallbackName.trim() }.ifEmpty { "Personaje importado" }
        val cleanAlternates = alternateGreetings.filter { it.isNotBlank() && it != firstMessage }
        return AiChatCharacter(
            id = newId,
            name = resolvedName,
            avatarPath = null, // Never import arbitrary local filesystem paths
            description = description,
            personality = personality,
            behaviorInstructions = behaviorInstructions,
            scenario = scenario,
            firstMessage = firstMessage,
            alternateGreetings = cleanAlternates,
            exampleDialogues = exampleDialogues,
            extraModelInstructions = extraModelInstructions,
            overrides = AiChatCharacterOverrides(
                extraInstructions = if (extraInstructions.isBlank) null else AiChatExtraInstructions(
                    characterInstructions = extraInstructions.characterInstructions,
                    systemInstructions = extraInstructions.systemInstructions,
                    personalityAndStyle = extraInstructions.personalityAndStyle,
                    messageFormat = extraInstructions.messageFormat,
                    additionalContext = extraInstructions.additionalContext
                )
            ),
            createdAtMs = nowMs,
            updatedAtMs = nowMs
        )
    }
}

fun AiChatCharacter.toExportCard(): AiChatCharacterExport = AiChatCharacterExport(
    schemaVersion = AI_CHAT_EXPORT_SCHEMA_VERSION,
    name = name,
    description = description,
    personality = personality,
    behaviorInstructions = behaviorInstructions,
    scenario = scenario,
    firstMessage = firstMessage,
    alternateGreetings = alternateGreetings,
    exampleDialogues = exampleDialogues,
    extraModelInstructions = extraModelInstructions,
    extraInstructions = overrides.extraInstructions ?: AiChatExtraInstructions.EMPTY
)

/**
 * Tolerant importer for character JSONs:
 * - Native [AiChatCharacterExport] (even when `name` is missing or blank)
 * - SillyTavern / Character Card V2 & V3 (`{ "spec": "chara_card_v2", "data": { ... } }`)
 * - TavernAI V1 / Pygmalion (`char_name`, `char_persona`, `world_scenario`, `char_greeting`, `example_dialogue`)
 * - Wrapped objects (`character`, `card`, `char`, `profile`), Spanish keys, arrays, or arbitrary JSON objects
 *   without requiring the user to add or edit fields manually.
 */
object AiChatCharacterImportParser {

    fun cleanFallbackName(rawFilename: String?): String {
        if (rawFilename.isNullOrBlank()) return ""
        val base = rawFilename.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return base.take(80)
    }

    fun parseCharacters(
        rawText: String,
        fallbackName: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Result<List<AiChatCharacter>> = runCatching {
        val cleanText = rawText.removePrefix("\uFEFF").trim()
        if (cleanText.isEmpty()) {
            throw IllegalArgumentException("El archivo JSON está vacío.")
        }
        val root = AiChatJson.parseToJsonElement(cleanText)
        val rawObjects = extractCandidateObjects(root)
        if (rawObjects.isEmpty()) {
            throw IllegalArgumentException("El JSON no contiene ningún objeto de personaje.")
        }
        val cleanedFilename = cleanFallbackName(fallbackName)
        rawObjects.mapIndexed { idx, obj ->
            val indexedFallback = when {
                cleanedFilename.isNotBlank() && rawObjects.size > 1 -> "$cleanedFilename (${idx + 1})"
                cleanedFilename.isNotBlank() -> cleanedFilename
                rawObjects.size > 1 -> "Personaje importado ${idx + 1}"
                else -> "Personaje importado"
            }
            parseSingleObject(obj, indexedFallback, nowMs)
        }
    }

    fun parseSingleCharacter(
        rawText: String,
        fallbackName: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Result<AiChatCharacter> = parseCharacters(rawText, fallbackName, nowMs).map { it.first() }

    private fun extractCandidateObjects(root: JsonElement): List<JsonObject> {
        return when (root) {
            is JsonObject -> {
                val multiKey = listOf("characters", "cards", "items", "list")
                    .firstNotNullOfOrNull { key -> findKeyCaseInsensitive(root, key) as? JsonArray }
                if (multiKey != null) {
                    val items = multiKey.mapNotNull { it as? JsonObject }
                    if (items.isNotEmpty()) return items
                }
                listOf(root)
            }
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }
    }

    private fun parseSingleObject(
        outer: JsonObject,
        fallbackName: String,
        nowMs: Long
    ): AiChatCharacter {
        val inner = listOf("data", "character", "bot", "card", "char", "profile", "character_data", "definition")
            .firstNotNullOfOrNull { key -> findKeyCaseInsensitive(outer, key) as? JsonObject }
        val nestedDef = inner?.let {
            (findKeyCaseInsensitive(it, "definition") ?: findKeyCaseInsensitive(it, "data")) as? JsonObject
        }
        val primary = inner ?: outer

        fun firstText(vararg keys: String): String {
            for (k in keys) {
                val fromPrimary = extractStringValue(findKeyCaseInsensitive(primary, k))
                if (fromPrimary.isNotBlank()) return fromPrimary
                if (nestedDef != null) {
                    val fromDef = extractStringValue(findKeyCaseInsensitive(nestedDef, k))
                    if (fromDef.isNotBlank()) return fromDef
                }
                if (inner != null) {
                    val fromOuter = extractStringValue(findKeyCaseInsensitive(outer, k))
                    if (fromOuter.isNotBlank()) return fromOuter
                }
            }
            return ""
        }

        val resolvedName = firstText(
            "name", "char_name", "character_name", "displayName", "display_name",
            "title", "nombre", "alias", "nick", "nickname", "persona_name", "characterName"
        ).ifBlank { fallbackName }

        var description = firstText(
            "description", "desc", "bio", "biography", "summary",
            "lore", "background", "descripcion", "descripción", "about"
        )
        val personality = firstText(
            "personality", "char_persona", "persona", "traits", "personalidad"
        )
        val behaviorInstructions = firstText(
            "behaviorInstructions", "behavior_instructions", "system_prompt", "systemPrompt",
            "system", "instructions", "instruction", "prompt", "instrucciones", "comportamiento"
        )
        val scenario = firstText(
            "scenario", "world_scenario", "context", "setting", "escenario", "contexto"
        )
        val rawAlternateGreetings = (
            extractAllArrayStrings(findKeyCaseInsensitive(primary, "alternate_greetings")) +
                extractAllArrayStrings(findKeyCaseInsensitive(primary, "alternateGreetings")) +
                extractAllArrayStrings(findKeyCaseInsensitive(primary, "greetings")) +
                extractAllArrayStrings(findKeyCaseInsensitive(outer, "alternate_greetings")) +
                extractAllArrayStrings(findKeyCaseInsensitive(outer, "alternateGreetings"))
            ).distinct()
        val rawFirstMessage = firstText(
            "firstMessage", "first_message", "first_mes", "char_greeting",
            "greeting", "welcome", "intro", "primer_mensaje", "saludo"
        )
        val firstMessage = rawFirstMessage.ifBlank { rawAlternateGreetings.firstOrNull().orEmpty() }
        val alternateGreetings = rawAlternateGreetings.filter { it.isNotBlank() && it != firstMessage }
        val exampleDialogues = firstText(
            "exampleDialogues", "example_dialogues", "mes_example",
            "example_dialogue", "examples", "dialogues", "ejemplos"
        )
        var extraModelInstructions = firstText(
            "extraModelInstructions", "extra_model_instructions",
            "post_history_instructions", "postHistoryInstructions",
            "creator_notes", "creatorNotes", "notes", "notas"
        )

        val loreSummary = extractCharacterBookSummary(
            findKeyCaseInsensitive(primary, "character_book")
                ?: findKeyCaseInsensitive(outer, "character_book")
                ?: findKeyCaseInsensitive(primary, "lorebook")
        )
        if (loreSummary.isNotBlank()) {
            extraModelInstructions = listOf(extraModelInstructions, loreSummary)
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
        }

        val overridesObj = (findKeyCaseInsensitive(primary, "overrides") ?: findKeyCaseInsensitive(outer, "overrides")) as? JsonObject
        val extraInstEl = findKeyCaseInsensitive(primary, "extraInstructions")
            ?: findKeyCaseInsensitive(primary, "extra_instructions")
            ?: overridesObj?.let { findKeyCaseInsensitive(it, "extraInstructions") }
            ?: findKeyCaseInsensitive(outer, "extraInstructions")
        val extraInstructions = if (extraInstEl is JsonObject) {
            runCatching { AiChatJson.decodeFromJsonElement(AiChatExtraInstructions.serializer(), extraInstEl) }
                .getOrDefault(AiChatExtraInstructions.EMPTY)
        } else {
            AiChatExtraInstructions.EMPTY
        }

        if (description.isBlank() &&
            personality.isBlank() &&
            behaviorInstructions.isBlank() &&
            scenario.isBlank() &&
            firstMessage.isBlank() &&
            alternateGreetings.isEmpty() &&
            exampleDialogues.isBlank() &&
            extraModelInstructions.isBlank() &&
            extraInstructions.isBlank
        ) {
            val ignoredKeys = setOf(
                "schemaversion", "spec", "spec_version", "id", "avatar", "avatarpath",
                "avatar_path", "apikey", "api_key", "createdatms", "updatedatms",
                "creator", "creatorcomment", "tags"
            )
            val fallbackLines = primary.entries
                .filterNot { (k, _) -> k.lowercase() in ignoredKeys }
                .mapNotNull { (k, v) ->
                    val txt = extractStringValue(v)
                    if (txt.isNotBlank()) "$k: $txt" else null
                }
            if (fallbackLines.isNotEmpty()) {
                description = fallbackLines.joinToString("\n")
            }
        }

        val card = AiChatCharacterExport(
            name = resolvedName,
            description = description,
            personality = personality,
            behaviorInstructions = behaviorInstructions,
            scenario = scenario,
            firstMessage = firstMessage,
            alternateGreetings = alternateGreetings,
            exampleDialogues = exampleDialogues,
            extraModelInstructions = extraModelInstructions,
            extraInstructions = extraInstructions
        )
        return card.toCharacter(
            newId = "char_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            nowMs = nowMs,
            fallbackName = fallbackName
        )
    }

    private fun findKeyCaseInsensitive(obj: JsonObject, target: String): JsonElement? {
        obj[target]?.let { return it }
        return obj.entries.firstOrNull { it.key.equals(target, ignoreCase = true) }?.value
    }

    private fun extractStringValue(el: JsonElement?): String {
        if (el == null || el is JsonNull) return ""
        return when (el) {
            is JsonPrimitive -> el.content.takeIf { it != "null" }?.trim().orEmpty()
            is JsonArray -> el.mapNotNull { item ->
                when (item) {
                    is JsonPrimitive -> item.content.takeIf { it.isNotBlank() && it != "null" }?.trim()
                    else -> null
                }
            }.joinToString("\n")
            else -> ""
        }
    }

    private fun extractAllArrayStrings(el: JsonElement?): List<String> {
        val arr = el as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            (item as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }?.trim()
        }
    }

    private fun extractCharacterBookSummary(bookEl: JsonElement?): String {
        val book = bookEl as? JsonObject ?: return ""
        val entries = findKeyCaseInsensitive(book, "entries") as? JsonArray ?: return ""
        val lines = entries.mapNotNull { entryEl ->
            val entry = entryEl as? JsonObject ?: return@mapNotNull null
            val enabledEl = findKeyCaseInsensitive(entry, "enabled") as? JsonPrimitive
            if (enabledEl != null && enabledEl.content.equals("false", ignoreCase = true)) return@mapNotNull null
            val content = extractStringValue(findKeyCaseInsensitive(entry, "content"))
            if (content.isBlank()) return@mapNotNull null
            val label = extractStringValue(findKeyCaseInsensitive(entry, "comment"))
                .ifBlank { extractStringValue(findKeyCaseInsensitive(entry, "keys")) }
            if (label.isNotBlank()) "[$label] $content" else content
        }
        return if (lines.isEmpty()) "" else lines.joinToString("\n")
    }
}

@Serializable
data class AiChatConversationMemory(
    val summary: String = "",
    val persistentNotes: String = "",
    val summarizedUpToMessageId: String? = null,
    val updatedAtMs: Long = 0L
) {
    val isEmpty: Boolean
        get() = summary.isBlank() && persistentNotes.isBlank()
}

@Serializable
data class AiChatGeneratedImageMeta(
    val localFilePath: String,
    val providerId: String = "",
    val providerName: String = "",
    val modelName: String = "",
    val positivePrompt: String = "",
    val negativePrompt: String = "",
    val styleId: String = "none",
    val styleLabel: String = "",
    val aspectRatio: String = "1:1",
    val width: Int = 512,
    val height: Int = 512,
    val seed: Long? = null,
    val steps: Int = 0,
    val guidanceScale: Float = 0f,
    val sourceKind: String = "",
    val sourceMessageId: String? = null,
    val sourceExcerpt: String = "",
    val interpretedByAi: Boolean = false,
    val sourceRecordId: String = ""
)

@Serializable
data class AiChatMessage(
    val id: String,
    val role: String, // "user", "assistant", or "system_image"
    val content: String,
    val createdAtMs: Long = 0L,
    val editedAtMs: Long? = null,
    val isError: Boolean = false,
    val swipes: List<String> = emptyList(),
    val activeSwipeIndex: Int = 0,
    val isGreeting: Boolean = false,
    val generatedImage: AiChatGeneratedImageMeta? = null
) {
    val isImageMessage: Boolean
        get() = role == AI_CHAT_ROLE_SYSTEM_IMAGE || generatedImage != null

    val resolvedSwipes: List<String>
        get() = if (swipes.isNotEmpty()) swipes else listOf(content)

    val resolvedSwipeIndex: Int
        get() = activeSwipeIndex.coerceIn(0, resolvedSwipes.lastIndex.coerceAtLeast(0))
}

@Serializable
data class AiChatConversation(
    val id: String,
    val characterId: String,
    val title: String,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val memory: AiChatConversationMemory = AiChatConversationMemory(),
    val messages: List<AiChatMessage> = emptyList(),
    val activePersonaId: String? = null
)

@Serializable
data class AiChatConversationSummary(
    val id: String,
    val characterId: String,
    val title: String,
    val updatedAtMs: Long = 0L,
    val messageCount: Int = 0,
    val lastPreview: String = ""
)

fun AiChatConversation.toSummary(): AiChatConversationSummary {
    val lastMsg = messages.lastOrNull { !it.isError }
    val lastText = when {
        lastMsg == null -> ""
        lastMsg.isImageMessage -> "[Imagen] ${lastMsg.generatedImage?.positivePrompt.orEmpty()}".trim().take(90)
        else -> lastMsg.content
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(90)
    }
    return AiChatConversationSummary(
        id = id,
        characterId = characterId,
        title = title,
        updatedAtMs = updatedAtMs,
        messageCount = messages.size,
        lastPreview = lastText
    )
}

/**
 * Metadata for a user-imported private LLM file stored strictly inside the
 * AI Chat module's internal directory (`filesDir/ai_chat_models/`).
 * Completely separate from the manga/book translator models and never exported.
 */
@Serializable
data class AiChatLocalModel(
    val id: String,
    val displayName: String,
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long = 0L,
    val contextTokens: Int = 4096,
    val preferGpu: Boolean = true,
    val notes: String = "",
    val importedAtMs: Long = 0L,
    val repoCatalogId: String? = null,
    val format: String = "",
    val architecture: String = "",
    val quantization: String = "",
    val cpuThreads: Int = 0
) {
    fun isGguf(): Boolean =
        format.equals("gguf", ignoreCase = true) || GgufMetadataParser.isGgufFileName(fileName)

    fun resolvedFormatLabel(): String = when {
        isGguf() -> "GGUF"
        fileName.endsWith(".task", ignoreCase = true) -> "MediaPipe Task"
        else -> "LiteRT-LM"
    }
}

@Serializable
data class AiChatGlobalConfig(
    val providers: List<AiChatProviderProfile> = DEFAULT_AI_CHAT_PROVIDERS,
    val defaultProviderId: String = AI_CHAT_PROVIDER_GEMINI_ID,
    val defaultModelId: String = "gemini-2.5-flash",
    val translationProviderId: String? = null,
    val translationModelId: String? = null,
    val userDisplayName: String = AI_CHAT_DEFAULT_USER_NAME,
    val personas: List<AiChatUserPersona> = emptyList(),
    val defaultPersonaId: String? = null,
    val proxy: AiChatProxyConfig = AiChatProxyConfig(),
    val defaultGenerationParams: AiChatGenerationParams = AiChatGenerationParams.DEFAULT,
    val defaultAppearance: AiChatAppearance = AiChatAppearance.DEFAULT,
    val defaultMemoryConfig: AiChatMemoryConfig = AiChatMemoryConfig.DEFAULT,
    val defaultExtraInstructions: AiChatExtraInstructions = AiChatExtraInstructions.EMPTY,
    val promptControl: AiChatPromptControlConfig = AiChatPromptControlConfig.DEFAULT,
    val localModels: List<AiChatLocalModel> = emptyList(),
    val activeCharacterId: String? = null,
    val activeConversationByCharacter: Map<String, String> = emptyMap(),
    val localApiServerEnabled: Boolean = false,
    val localApiServerPort: Int = AI_CHAT_DEFAULT_LOCAL_API_PORT,
    val localApiServerToken: String = ""
) {
    fun normalizedProviders(): List<AiChatProviderProfile> {
        val base = providers.ifEmpty { DEFAULT_AI_CHAT_PROVIDERS }
        if (base.any { it.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL }) return base
        val onDevice = DEFAULT_AI_CHAT_PROVIDERS.first { it.id == AI_CHAT_PROVIDER_ON_DEVICE_ID }
        return base + onDevice
    }

    fun resolvePersonaFor(conversation: AiChatConversation?): AiChatUserPersona? {
        return when (val overrideId = conversation?.activePersonaId) {
            "" -> null // Explicitly using base userDisplayName without persona
            null -> defaultPersonaId?.let { defId -> personas.firstOrNull { it.id == defId } }
            else -> personas.firstOrNull { it.id == overrideId }
                ?: defaultPersonaId?.let { defId -> personas.firstOrNull { it.id == defId } }
        }
    }

    fun resolveEffectiveUserName(conversation: AiChatConversation?): String {
        val personaName = resolvePersonaFor(conversation)?.name?.trim().orEmpty()
        if (personaName.isNotEmpty()) return personaName
        return userDisplayName.trim().ifEmpty { AI_CHAT_DEFAULT_USER_NAME }
    }
}

data class AiChatEffectiveConfig(
    val provider: AiChatProviderProfile,
    val modelId: String,
    val translationProvider: AiChatProviderProfile = provider,
    val translationModelId: String = modelId,
    val generationParams: AiChatGenerationParams,
    val appearance: AiChatAppearance,
    val memoryConfig: AiChatMemoryConfig,
    val globalInstructions: AiChatExtraInstructions,
    val characterInstructions: AiChatExtraInstructions,
    val usesProviderOverride: Boolean,
    val usesModelOverride: Boolean,
    val usesTranslationOverride: Boolean = false,
    val usesSeparateTranslationModel: Boolean = false,
    val usesParamsOverride: Boolean,
    val usesAppearanceOverride: Boolean,
    val usesMemoryOverride: Boolean
)

data class AiChatPromptMessage(
    val role: String, // "user" or "assistant"
    val content: String
)

data class AiChatBuiltPrompt(
    val systemPrompt: String,
    val messages: List<AiChatPromptMessage>,
    val omittedEarlierCount: Int
)

enum class AiChatPromptSectionKey(val labelEs: String, val toggleable: Boolean = true) {
    IDENTITY("Nombre del personaje", toggleable = false),
    DESCRIPTION("Descripción del personaje"),
    PERSONALITY("Personalidad"),
    BEHAVIOR("Instrucciones de comportamiento"),
    SCENARIO("Escenario y contexto"),
    EXAMPLES("Diálogos de ejemplo"),
    EXTRA_CHARACTER("Lorebook / Notas del personaje"),
    PERSONA("Descripción de tu Persona"),
    GLOBAL_INSTRUCTIONS("Instrucciones extra de la app"),
    MEMORY("Memoria (resumen y notas)"),
    GREETING("Saludo inicial en el historial"),
    HISTORY("Mensajes recientes del chat", toggleable = false),
    CURRENT_INPUT("Tu mensaje actual / borrador", toggleable = false)
}

data class AiChatPromptSectionStat(
    val key: AiChatPromptSectionKey,
    val label: String,
    val enabled: Boolean,
    val rawTokens: Int,
    val sentTokens: Int,
    val charCount: Int,
    val wasTrimmed: Boolean = false,
    val preview: String = ""
)

data class AiChatPromptInspection(
    val modelLabel: String,
    val isLocalModel: Boolean,
    val totalContextLimitTokens: Int?,
    val reservedOutputTokens: Int,
    val availableInputBudgetTokens: Int?,
    val systemPromptTokens: Int,
    val historyTokens: Int,
    val totalInputTokens: Int,
    val totalEstimatedTokens: Int,
    val sentHistoryCount: Int,
    val omittedHistoryCount: Int,
    val droppedForBudgetCount: Int,
    val wasAutoTrimmed: Boolean,
    val exceedsLimit: Boolean,
    val trimNotes: List<String>,
    val sections: List<AiChatPromptSectionStat>,
    val builtPrompt: AiChatBuiltPrompt,
    val localTranscriptPreview: String? = null
)

object AiChatPromptBuilder {

    fun resolveEffectiveConfig(
        global: AiChatGlobalConfig,
        @Suppress("UNUSED_PARAMETER") character: AiChatCharacter?
    ): AiChatEffectiveConfig {
        val providers = global.normalizedProviders()
        val resolvedProvider = providers.firstOrNull { it.id == global.defaultProviderId } ?: providers.first()

        val resolvedModel = when {
            global.defaultModelId.trim().isNotEmpty() -> global.defaultModelId.trim()
            resolvedProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL ->
                resolvedProvider.modelId.trim().ifEmpty { global.localModels.firstOrNull()?.id.orEmpty() }
            else -> resolvedProvider.modelId.trim()
        }

        // Resolve message translation provider & model from app-wide global settings
        val globalTxProvider = global.translationProviderId?.let { id -> providers.firstOrNull { it.id == id } }
        val globalTxModel = global.translationModelId?.trim().orEmpty()
        val hasGlobalTxConfig = globalTxProvider != null || globalTxModel.isNotEmpty()

        val resolvedTxProvider = globalTxProvider ?: resolvedProvider
        val resolvedTxModel = when {
            hasGlobalTxConfig -> when {
                globalTxModel.isNotEmpty() -> globalTxModel
                resolvedTxProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL ->
                    resolvedTxProvider.modelId.trim().ifEmpty { global.localModels.firstOrNull()?.id.orEmpty() }
                else -> resolvedTxProvider.modelId.trim()
            }
            else -> resolvedModel
        }
        val isSeparateTx = resolvedTxProvider.id != resolvedProvider.id || resolvedTxModel != resolvedModel

        val validatedParams = global.defaultGenerationParams.validatedFor(resolvedProvider.format)

        return AiChatEffectiveConfig(
            provider = resolvedProvider,
            modelId = resolvedModel,
            translationProvider = resolvedTxProvider,
            translationModelId = resolvedTxModel,
            generationParams = validatedParams,
            appearance = global.defaultAppearance.clamped(),
            memoryConfig = global.defaultMemoryConfig.clamped(),
            globalInstructions = global.defaultExtraInstructions,
            characterInstructions = AiChatExtraInstructions.EMPTY,
            usesProviderOverride = false,
            usesModelOverride = false,
            usesTranslationOverride = false,
            usesSeparateTranslationModel = isSeparateTx,
            usesParamsOverride = false,
            usesAppearanceOverride = false,
            usesMemoryOverride = false
        )
    }

    fun replacePlaceholders(text: String, charName: String, userName: String): String {
        if (text.isEmpty()) return text
        val safeChar = charName.trim().ifEmpty { "Personaje" }
        val safeUser = userName.trim().ifEmpty { AI_CHAT_DEFAULT_USER_NAME }
        return text
            .replace("{{char}}", safeChar, ignoreCase = true)
            .replace("{{user}}", safeUser, ignoreCase = true)
    }

    fun resolveLocalOutputReserve(contextTokens: Int, requestedMaxOutput: Int): Int {
        val safeCtx = AiChatLocalModelValidator.clampContextTokens(contextTokens)
        val sensibleMax = (safeCtx * 0.32f).roundToInt().coerceIn(192, 1024)
        return requestedMaxOutput.coerceIn(64, sensibleMax)
    }

    private data class PromptSystemPiece(
        val key: AiChatPromptSectionKey,
        val header: String,
        val body: String,
        val enabled: Boolean,
        val trimPriority: Int // higher = trimmed first when tight on context; 0 = protected
    ) {
        val formatted: String
            get() = if (body.isBlank()) "" else "[$header]\n$body"
    }

    private fun extractSystemPieces(
        character: AiChatCharacter,
        effective: AiChatEffectiveConfig,
        memory: AiChatConversationMemory,
        userName: String,
        activePersona: AiChatUserPersona?,
        control: AiChatPromptControlConfig
    ): List<PromptSystemPiece> {
        val effectiveUserName = activePersona?.name?.trim()?.ifEmpty { null } ?: userName
        val pieces = mutableListOf<PromptSystemPiece>()
        val seen = linkedSetOf<String>()

        fun addPiece(
            key: AiChatPromptSectionKey,
            header: String,
            rawBody: String,
            enabled: Boolean,
            trimPriority: Int
        ) {
            val cleaned = replacePlaceholders(rawBody.trim(), character.name, effectiveUserName)
            if (cleaned.isEmpty()) return
            val dedupKey = "$header::${cleaned.lowercase()}"
            if (seen.add(dedupKey)) {
                pieces += PromptSystemPiece(
                    key = key,
                    header = header,
                    body = cleaned,
                    enabled = enabled,
                    trimPriority = trimPriority
                )
            }
        }

        val safeCharName = character.name.trim().ifEmpty { "Personaje" }
        addPiece(
            AiChatPromptSectionKey.IDENTITY,
            "Identidad del personaje",
            "Eres $safeCharName. Habla y actúa SIEMPRE en primera persona como $safeCharName, manteniendo tu personalidad y contexto. Nunca respondas como un asistente de IA ni salgas del personaje. No antepongas «$safeCharName:» al inicio de tu respuesta.",
            true,
            0
        )
        addPiece(AiChatPromptSectionKey.DESCRIPTION, "Descripción", character.description, control.includeDescription, 2)
        addPiece(AiChatPromptSectionKey.PERSONALITY, "Personalidad", character.personality, control.includePersonality, 3)
        addPiece(AiChatPromptSectionKey.BEHAVIOR, "Instrucciones de comportamiento", character.behaviorInstructions, control.includeBehaviorInstructions, 4)
        addPiece(AiChatPromptSectionKey.SCENARIO, "Escenario y contexto", character.scenario, control.includeScenario, 5)
        addPiece(AiChatPromptSectionKey.EXAMPLES, "Diálogos de ejemplo", character.exampleDialogues, control.includeExampleDialogues, 9)
        addPiece(AiChatPromptSectionKey.EXTRA_CHARACTER, "Instrucciones adicionales del personaje", character.extraModelInstructions, control.includeExtraModelInstructions, 8)

        if (activePersona != null) {
            val pName = activePersona.name.trim()
            val pDesc = activePersona.description.trim()
            if (pDesc.isNotEmpty()) {
                addPiece(AiChatPromptSectionKey.PERSONA, "Usuario ($pName)", pDesc, control.includePersonaDescription, 4)
            } else if (pName.isNotEmpty()) {
                addPiece(AiChatPromptSectionKey.PERSONA, "Usuario", pName, true, 0)
            }
        }

        val g = effective.globalInstructions
        val combinedGlobal = buildList {
            if (g.systemInstructions.isNotBlank()) add(g.systemInstructions.trim())
            if (g.characterInstructions.isNotBlank()) add(g.characterInstructions.trim())
            if (g.personalityAndStyle.isNotBlank()) add("Estilo: ${g.personalityAndStyle.trim()}")
            if (g.messageFormat.isNotBlank()) add("Formato: ${g.messageFormat.trim()}")
            if (g.additionalContext.isNotBlank()) add(g.additionalContext.trim())
        }.joinToString("\n")
        addPiece(
            AiChatPromptSectionKey.GLOBAL_INSTRUCTIONS,
            "Instrucciones generales",
            combinedGlobal,
            control.includeGlobalInstructions,
            7
        )

        if (effective.memoryConfig.enabled && !memory.isEmpty) {
            val memParts = mutableListOf<String>()
            if (memory.persistentNotes.isNotBlank()) {
                memParts += "Notas persistentes:\n${memory.persistentNotes.trim()}"
            }
            if (memory.summary.isNotBlank()) {
                memParts += "Resumen de la conversación previa:\n${memory.summary.trim()}"
            }
            addPiece(
                AiChatPromptSectionKey.MEMORY,
                "Memoria de la conversación (hechos confirmados)",
                memParts.joinToString("\n\n"),
                true,
                6
            )
        }

        return pieces
    }

    fun buildSystemPrompt(
        character: AiChatCharacter,
        effective: AiChatEffectiveConfig,
        memory: AiChatConversationMemory,
        userName: String,
        activePersona: AiChatUserPersona? = null,
        promptControl: AiChatPromptControlConfig = AiChatPromptControlConfig.DEFAULT
    ): String {
        return extractSystemPieces(character, effective, memory, userName, activePersona, promptControl)
            .filter { it.enabled }
            .joinToString("\n\n") { it.formatted }
    }

    /**
     * Builds the request payload without mutating [conversation.messages] and without
     * duplicating the system prompt inside the message list.
     */
    fun buildRequest(
        character: AiChatCharacter,
        conversation: AiChatConversation,
        effective: AiChatEffectiveConfig,
        userName: String,
        activePersona: AiChatUserPersona? = null,
        promptControl: AiChatPromptControlConfig = AiChatPromptControlConfig.DEFAULT,
        localModel: AiChatLocalModel? = null
    ): AiChatBuiltPrompt {
        return inspectAndBuildRequest(
            character = character,
            conversation = conversation,
            effective = effective,
            userName = userName,
            activePersona = activePersona,
            promptControl = promptControl,
            localModel = localModel,
            draftMessage = null
        ).builtPrompt
    }

    /**
     * Full transparent prompt builder & budget inspector. Computes exact token costs per section,
     * optionally previews an unsent [draftMessage], and auto-fits to [localModel]'s context
     * window when [AiChatPromptControlConfig.autoTrimToModelContext] is enabled.
     */
    fun inspectAndBuildRequest(
        character: AiChatCharacter,
        conversation: AiChatConversation,
        effective: AiChatEffectiveConfig,
        userName: String,
        activePersona: AiChatUserPersona? = null,
        promptControl: AiChatPromptControlConfig = AiChatPromptControlConfig.DEFAULT,
        localModel: AiChatLocalModel? = null,
        draftMessage: String? = null
    ): AiChatPromptInspection {
        val effectiveUserName = activePersona?.name?.trim()?.ifEmpty { null } ?: userName
        val isLocal = effective.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL
        val rawPieces = extractSystemPieces(
            character = character,
            effective = effective,
            memory = conversation.memory,
            userName = effectiveUserName,
            activePersona = activePersona,
            control = promptControl
        )

        val validHistory = conversation.messages
            .filter {
                !it.isError &&
                    !it.isImageMessage &&
                    it.content.isNotBlank() &&
                    (it.role == "user" || it.role == "assistant")
            }

        val greetingMsg = validHistory.firstOrNull { msg ->
            msg.isGreeting || (msg == validHistory.firstOrNull() && msg.role == "assistant" && msg.editedAtMs == null)
        }
        val greetingIncluded = promptControl.includeGreetingInHistory

        val filteredMessages = if (greetingMsg != null && !greetingIncluded && validHistory.size > 1) {
            validHistory.filterNot { it.id == greetingMsg.id }
        } else {
            validHistory
        }

        val withDraft = if (!draftMessage.isNullOrBlank()) {
            filteredMessages + AiChatMessage(
                id = "__draft__",
                role = "user",
                content = draftMessage.trim()
            )
        } else {
            filteredMessages
        }

        val windowSize = effective.memoryConfig.contextWindowMessages.coerceIn(1, 120)
        val omittedByWindow = (withDraft.size - windowSize).coerceAtLeast(0)
        val windowedMessages = if (omittedByWindow > 0) withDraft.takeLast(windowSize) else withDraft

        var sentMessages = windowedMessages.map { msg ->
            AiChatPromptMessage(
                role = msg.role,
                content = replacePlaceholders(msg.content, character.name, effectiveUserName)
            )
        }

        val workingPieces = rawPieces.map { it.copy() }.toMutableList()
        val trimNotes = mutableListOf<String>()
        var droppedForBudget = 0

        val totalCtxLimit = if (isLocal && localModel != null) {
            AiChatLocalModelValidator.clampContextTokens(localModel.contextTokens)
        } else null

        val reservedOutput = if (totalCtxLimit != null) {
            resolveLocalOutputReserve(totalCtxLimit, effective.generationParams.maxOutputTokens)
        } else {
            effective.generationParams.maxOutputTokens
        }

        // Reserve ~40 tokens for model chat template delimiters (<start_of_turn>, role headers, etc.)
        val templateOverhead = if (isLocal) 40 else 16
        val inputBudget = totalCtxLimit?.let { (it - reservedOutput - templateOverhead).coerceAtLeast(160) }

        fun currentSystemString(): String =
            workingPieces.filter { it.enabled && it.body.isNotBlank() }.joinToString("\n\n") { it.formatted }

        fun currentTranscriptString(msgs: List<AiChatPromptMessage>): String = if (isLocal) {
            AiChatLocalModelValidator.buildTranscriptUserPrompt(msgs, character.name, effectiveUserName)
        } else {
            msgs.joinToString("\n") { "${it.role}: ${it.content}" }
        }

        fun totalInputTokensFor(sys: String, msgs: List<AiChatPromptMessage>): Int {
            val sysTok = AiChatLocalModelValidator.estimateTokens(sys)
            val msgTok = if (isLocal) {
                AiChatLocalModelValidator.estimateTokens(currentTranscriptString(msgs))
            } else {
                msgs.sumOf { AiChatLocalModelValidator.estimateTokens(it.content) + 6 }
            }
            return sysTok + msgTok
        }

        if (inputBudget != null && promptControl.autoTrimToModelContext) {
            // Step 1: Trim oldest conversation messages while preserving the latest message
            while (sentMessages.size > 1 &&
                totalInputTokensFor(currentSystemString(), sentMessages) > inputBudget
            ) {
                sentMessages = sentMessages.drop(1)
                droppedForBudget++
            }
            if (droppedForBudget > 0) {
                trimNotes += "Se omitieron $droppedForBudget mensaje(s) antiguos del historial para ajustar al límite local."
            }

            // Step 2: Trim or compact lower-priority system pieces if still over budget
            val sortedByTrimPriority = workingPieces.indices
                .filter { workingPieces[it].enabled && workingPieces[it].trimPriority > 0 }
                .sortedByDescending { workingPieces[it].trimPriority }

            for (idx in sortedByTrimPriority) {
                val sysNow = currentSystemString()
                val totalNow = totalInputTokensFor(sysNow, sentMessages)
                if (totalNow <= inputBudget) break

                val piece = workingPieces[idx]
                val pieceTokens = AiChatLocalModelValidator.estimateTokens(piece.formatted)
                val overflow = totalNow - inputBudget
                val targetPieceTokens = (pieceTokens - overflow - 6).coerceAtLeast(0)

                if (targetPieceTokens < 32) {
                    workingPieces[idx] = piece.copy(body = "")
                    trimNotes += "Se omitió «${piece.key.labelEs}» (-$pieceTokens tok) para no superar los $totalCtxLimit tokens."
                } else {
                    val compacted = AiChatLocalModelValidator.truncateToTokenBudget(piece.body, targetPieceTokens)
                    val newTokens = AiChatLocalModelValidator.estimateTokens("[${piece.header}]\n$compacted")
                    workingPieces[idx] = piece.copy(body = compacted)
                    val saved = (pieceTokens - newTokens).coerceAtLeast(0)
                    if (saved > 0) {
                        trimNotes += "Se compactó «${piece.key.labelEs}» (-$saved tok) para ajustarse a $totalCtxLimit tokens."
                    }
                }
            }

            // Step 3: Last-resort compaction if the single remaining user message itself exceeds budget
            val remainingAfterSys = totalInputTokensFor(currentSystemString(), sentMessages) - inputBudget
            if (remainingAfterSys > 0 && sentMessages.isNotEmpty()) {
                val last = sentMessages.last()
                val lastTok = AiChatLocalModelValidator.estimateTokens(last.content)
                val allowedLastTok = (lastTok - remainingAfterSys - 12).coerceAtLeast(48)
                if (allowedLastTok < lastTok) {
                    val compactedLast = AiChatLocalModelValidator.truncateToTokenBudget(last.content, allowedLastTok)
                    sentMessages = sentMessages.dropLast(1) + last.copy(content = compactedLast)
                    trimNotes += "Tu último mensaje era muy largo para $totalCtxLimit tokens y se compactó al final."
                }
            }
        }

        val finalSystem = currentSystemString()
        val sysTokens = AiChatLocalModelValidator.estimateTokens(finalSystem)
        val localTranscript = if (isLocal) {
            AiChatLocalModelValidator.buildTranscriptUserPrompt(sentMessages, character.name, effectiveUserName)
        } else null
        val histTokens = if (localTranscript != null) {
            AiChatLocalModelValidator.estimateTokens(localTranscript)
        } else {
            sentMessages.sumOf { AiChatLocalModelValidator.estimateTokens(it.content) + 6 }
        }
        val totalInput = sysTokens + histTokens
        val totalEst = totalInput + reservedOutput
        val exceeds = totalCtxLimit != null && totalInput > inputBudget!!

        // Build per-section breakdown stats
        val stats = mutableListOf<AiChatPromptSectionStat>()
        for (raw in rawPieces) {
            val working = workingPieces.firstOrNull { it.key == raw.key && it.header == raw.header }
            val rawTok = AiChatLocalModelValidator.estimateTokens(raw.formatted)
            val sentBody = if (raw.enabled) working?.body.orEmpty() else ""
            val sentTok = if (sentBody.isBlank()) 0 else AiChatLocalModelValidator.estimateTokens("[${raw.header}]\n$sentBody")
            stats += AiChatPromptSectionStat(
                key = raw.key,
                label = raw.key.labelEs,
                enabled = raw.enabled,
                rawTokens = rawTok,
                sentTokens = sentTok,
                charCount = sentBody.length,
                wasTrimmed = raw.enabled && sentTok < rawTok,
                preview = sentBody.replace('\n', ' ').trim().take(120)
            )
        }

        if (greetingMsg != null) {
            val renderedGreeting = replacePlaceholders(greetingMsg.content, character.name, effectiveUserName)
            val rawGreetingTok = AiChatLocalModelValidator.estimateTokens(renderedGreeting)
            val sentGreeting = if (greetingIncluded) {
                sentMessages.firstOrNull { it.role == "assistant" && it.content == renderedGreeting }
            } else null
            stats += AiChatPromptSectionStat(
                key = AiChatPromptSectionKey.GREETING,
                label = AiChatPromptSectionKey.GREETING.labelEs,
                enabled = greetingIncluded,
                rawTokens = rawGreetingTok,
                sentTokens = if (sentGreeting != null) rawGreetingTok else 0,
                charCount = if (sentGreeting != null) renderedGreeting.length else 0,
                wasTrimmed = greetingIncluded && sentGreeting == null,
                preview = renderedGreeting.replace('\n', ' ').trim().take(120)
            )
        }

        val newestIsDraft = !draftMessage.isNullOrBlank()
        val newestMsg = sentMessages.lastOrNull()
        val currentInputText = if (newestIsDraft || newestMsg?.role == "user") newestMsg?.content.orEmpty() else ""
        val currentInputTokens = AiChatLocalModelValidator.estimateTokens(currentInputText)
        val historyOnlyTokens = (histTokens - currentInputTokens).coerceAtLeast(0)

        stats += AiChatPromptSectionStat(
            key = AiChatPromptSectionKey.HISTORY,
            label = "${AiChatPromptSectionKey.HISTORY.labelEs} (${sentMessages.size} msgs)",
            enabled = true,
            rawTokens = historyOnlyTokens,
            sentTokens = historyOnlyTokens,
            charCount = sentMessages.sumOf { it.content.length },
            wasTrimmed = droppedForBudget > 0 || omittedByWindow > 0,
            preview = when {
                droppedForBudget > 0 -> "$droppedForBudget omitidos por límite · $omittedByWindow por ventana"
                omittedByWindow > 0 -> "$omittedByWindow omitidos por ventana de memoria"
                else -> "${sentMessages.size} mensaje(s) activos"
            }
        )
        if (currentInputText.isNotBlank()) {
            stats += AiChatPromptSectionStat(
                key = AiChatPromptSectionKey.CURRENT_INPUT,
                label = if (newestIsDraft) "Tu borrador actual" else "Tu último mensaje",
                enabled = true,
                rawTokens = currentInputTokens,
                sentTokens = currentInputTokens,
                charCount = currentInputText.length,
                wasTrimmed = false,
                preview = currentInputText.replace('\n', ' ').trim().take(120)
            )
        }

        val built = AiChatBuiltPrompt(
            systemPrompt = finalSystem,
            messages = sentMessages,
            omittedEarlierCount = omittedByWindow + droppedForBudget
        )

        val modelName = localModel?.displayName
            ?: effective.modelId.ifBlank { effective.provider.name }

        return AiChatPromptInspection(
            modelLabel = modelName,
            isLocalModel = isLocal,
            totalContextLimitTokens = totalCtxLimit,
            reservedOutputTokens = reservedOutput,
            availableInputBudgetTokens = inputBudget,
            systemPromptTokens = sysTokens,
            historyTokens = histTokens,
            totalInputTokens = totalInput,
            totalEstimatedTokens = totalEst,
            sentHistoryCount = sentMessages.size,
            omittedHistoryCount = omittedByWindow,
            droppedForBudgetCount = droppedForBudget,
            wasAutoTrimmed = trimNotes.isNotEmpty(),
            exceedsLimit = exceeds,
            trimNotes = trimNotes,
            sections = stats,
            builtPrompt = built,
            localTranscriptPreview = localTranscript
        )
    }

    fun buildSummaryPrompt(
        characterName: String,
        userName: String,
        existingMemory: AiChatConversationMemory,
        messagesToSummarize: List<AiChatMessage>,
        config: AiChatMemoryConfig
    ): Pair<String, String> {
        val priorities = mutableListOf<String>()
        if (config.preserveEvents) priorities += "eventos relevantes y decisiones tomadas"
        if (config.preserveRelationships) priorities += "relaciones, vínculos y cambios emocionales"
        if (config.preserveTraits) priorities += "rasgos, gustos o hábitos revelados"
        if (config.preserveFacts) priorities += "hechos concretos, lugares, objetos y nombres propios"
        val focus = priorities.ifEmpty { listOf("hechos y eventos importantes") }.joinToString(", ")

        val system = buildString {
            appendLine("Eres un asistente encargado de redactar un resumen factual y conciso de una conversación.")
            appendLine("Reglas estrictas:")
            appendLine("- Conserva únicamente información que aparezca explícitamente en el resumen previo o en los mensajes.")
            appendLine("- NO inventes recuerdos, suposiciones ni eventos que no hayan ocurrido.")
            appendLine("- NO cambies ni contradigas hechos ya confirmados salvo que la conversación los corrija explícitamente.")
            appendLine("- Prioriza: $focus.")
            appendLine("- Responde en español, en texto claro y compacto (máximo ~300 palabras), usando viñetas cortas si ayuda.")
        }

        val safeChar = characterName.trim().ifEmpty { "Personaje" }
        val safeUser = userName.trim().ifEmpty { AI_CHAT_DEFAULT_USER_NAME }
        val userPrompt = buildString {
            if (existingMemory.summary.isNotBlank()) {
                appendLine("RESUMEN ACTUAL:")
                appendLine(existingMemory.summary.trim())
                appendLine()
            }
            if (existingMemory.persistentNotes.isNotBlank()) {
                appendLine("NOTAS PERSISTENTES (solo referencia, no las repitas literalmente si no hace falta):")
                appendLine(existingMemory.persistentNotes.trim())
                appendLine()
            }
            appendLine("MENSAJES A INTEGRAR:")
            messagesToSummarize
                .filter { !it.isError && !it.isImageMessage && it.content.isNotBlank() && (it.role == "user" || it.role == "assistant") }
                .forEach { msg ->
                    val speaker = if (msg.role == "user") safeUser else safeChar
                    appendLine("$speaker: ${msg.content.trim()}")
                }
            appendLine()
            append("Devuelve el resumen actualizado e integrado.")
        }
        return system to userPrompt
    }
}

enum class AiChatTextSpanKind {
    NORMAL,
    ITALIC,
    BOLD,
    BOLD_ITALIC,
    INLINE_CODE,
    DIALOGUE
}

data class AiChatTextSpan(
    val text: String,
    val kind: AiChatTextSpanKind
)

sealed class AiChatTextBlock {
    data class Paragraph(val spans: List<AiChatTextSpan>) : AiChatTextBlock()
    data class Heading(val level: Int, val spans: List<AiChatTextSpan>) : AiChatTextBlock()
    data class BulletItem(val spans: List<AiChatTextSpan>) : AiChatTextBlock()
    data class NumberedItem(val marker: String, val spans: List<AiChatTextSpan>) : AiChatTextBlock()
    data class Blockquote(val spans: List<AiChatTextSpan>) : AiChatTextBlock()
    data object HorizontalRule : AiChatTextBlock()
    data class CodeBlock(val language: String, val code: String) : AiChatTextBlock()
}

data class AiChatParsedThinking(
    val thinking: String,
    val answer: String,
    val isUnclosedThinking: Boolean = false
)

/**
 * Pure-JVM markdown & roleplay text parser.
 * Recognizes fenced code blocks (```), headings (#), bullet/numbered lists,
 * blockquotes (>), horizontal rules (---), inline code (`), bold-italic (***),
 * bold (**), italic (*), quoted dialogues ("...", “...”, «...»), and
 * collapsible reasoning tags (<think>...</think>, <thought>...</thought>, <reasoning>...</reasoning>).
 */
object AiChatTextParser {

    private val THINK_BLOCK_REGEX = Regex(
        pattern = "<(think|thought|reasoning)>([\\s\\S]*?)</\\1>",
        option = RegexOption.IGNORE_CASE
    )
    private val UNCLOSED_THINK_REGEX = Regex(
        pattern = "<(think|thought|reasoning)>([\\s\\S]*)$",
        option = RegexOption.IGNORE_CASE
    )
    private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.+)$")
    private val BULLET_REGEX = Regex("^[-*•]\\s+(.+)$")
    private val NUMBERED_REGEX = Regex("^(\\d+[.)])\\s+(.+)$")
    private val HR_REGEX = Regex("^([-*_])\\1{2,}$")

    fun splitThinking(raw: String): AiChatParsedThinking {
        if (raw.isEmpty() || !raw.contains('<')) {
            return AiChatParsedThinking(thinking = "", answer = raw)
        }
        val thoughts = mutableListOf<String>()
        var working = THINK_BLOCK_REGEX.replace(raw) { match ->
            val inner = match.groupValues.getOrNull(2)?.trim().orEmpty()
            if (inner.isNotEmpty()) {
                thoughts += inner
            }
            ""
        }
        var unclosed = false
        val unclosedMatch = UNCLOSED_THINK_REGEX.find(working)
        if (unclosedMatch != null) {
            val inner = unclosedMatch.groupValues.getOrNull(2)?.trim().orEmpty()
            if (inner.isNotEmpty()) {
                thoughts += inner
            }
            working = working.substring(0, unclosedMatch.range.first)
            unclosed = true
        }
        val mergedThought = thoughts.joinToString("\n\n").trim()
        val cleanAnswer = if (mergedThought.isNotEmpty() || raw.contains("think", ignoreCase = true) ||
            raw.contains("thought", ignoreCase = true) || raw.contains("reasoning", ignoreCase = true)
        ) {
            working.replace(Regex("^\\s+"), "").trimEnd()
        } else {
            working
        }
        return AiChatParsedThinking(
            thinking = mergedThought,
            answer = cleanAnswer,
            isUnclosedThinking = unclosed
        )
    }

    fun stripSpeakerPrefix(text: String, charName: String): String {
        val safeChar = charName.trim()
        if (safeChar.isEmpty() || text.isEmpty()) return text
        val escaped = Regex.escape(safeChar)
        val regex = Regex("^\\s*(?:\\*\\*)?$escaped(?:\\*\\*)?\\s*[:\\-–—]\\s*", RegexOption.IGNORE_CASE)
        return text.replaceFirst(regex, "")
    }

    fun parseBlocks(raw: String): List<AiChatTextBlock> {
        if (raw.isEmpty()) return emptyList()
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = mutableListOf<AiChatTextBlock>()
        val textBuffer = StringBuilder()

        fun flushParagraph() {
            if (textBuffer.isNotEmpty()) {
                blocks += AiChatTextBlock.Paragraph(parseInline(textBuffer.toString()))
                textBuffer.setLength(0)
            }
        }

        val lines = normalized.split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trimStart()
            val fullTrimmed = trimmed.trimEnd()
            if (trimmed.startsWith("```")) {
                val closeIdx = ((i + 1) until lines.size).firstOrNull {
                    lines[it].trimStart().startsWith("```")
                }
                if (closeIdx != null) {
                    flushParagraph()
                    val lang = trimmed.removePrefix("```").trim().take(24)
                    val code = lines.subList(i + 1, closeIdx).joinToString("\n")
                    blocks += AiChatTextBlock.CodeBlock(language = lang, code = code)
                    i = closeIdx + 1
                    continue
                }
            }
            if (fullTrimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }
            if (HR_REGEX.matches(fullTrimmed)) {
                flushParagraph()
                blocks += AiChatTextBlock.HorizontalRule
                i++
                continue
            }
            val headingMatch = HEADING_REGEX.matchEntire(fullTrimmed)
            if (headingMatch != null) {
                flushParagraph()
                val level = headingMatch.groupValues[1].length
                blocks += AiChatTextBlock.Heading(level, parseInline(headingMatch.groupValues[2]))
                i++
                continue
            }
            if (trimmed.startsWith("> ")) {
                flushParagraph()
                val quoteLines = mutableListOf<String>()
                var j = i
                while (j < lines.size) {
                    val qt = lines[j].trimStart()
                    if (qt.startsWith("> ")) {
                        quoteLines += qt.removePrefix("> ")
                        j++
                    } else if (qt.trim() == ">") {
                        quoteLines += ""
                        j++
                    } else {
                        break
                    }
                }
                blocks += AiChatTextBlock.Blockquote(parseInline(quoteLines.joinToString("\n")))
                i = j
                continue
            }
            val bulletMatch = BULLET_REGEX.matchEntire(fullTrimmed)
            if (bulletMatch != null) {
                flushParagraph()
                blocks += AiChatTextBlock.BulletItem(parseInline(bulletMatch.groupValues[1]))
                i++
                continue
            }
            val numberedMatch = NUMBERED_REGEX.matchEntire(fullTrimmed)
            if (numberedMatch != null) {
                flushParagraph()
                blocks += AiChatTextBlock.NumberedItem(
                    marker = numberedMatch.groupValues[1],
                    spans = parseInline(numberedMatch.groupValues[2])
                )
                i++
                continue
            }
            if (textBuffer.isNotEmpty()) textBuffer.append('\n')
            textBuffer.append(line)
            i++
        }
        flushParagraph()
        return blocks
    }

    fun parseInline(text: String): List<AiChatTextSpan> {
        if (text.isEmpty()) return emptyList()
        val spans = mutableListOf<AiChatTextSpan>()
        val plain = StringBuilder()
        var i = 0
        val n = text.length

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                spans += AiChatTextSpan(plain.toString(), AiChatTextSpanKind.NORMAL)
                plain.setLength(0)
            }
        }

        while (i < n) {
            val ch = text[i]

            // Inline code: `...`
            if (ch == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1 && !text.substring(i + 1, end).contains('\n')) {
                    flushPlain()
                    spans += AiChatTextSpan(text.substring(i + 1, end), AiChatTextSpanKind.INLINE_CODE)
                    i = end + 1
                    continue
                }
            }

            // Bold + italic: ***...***
            if (ch == '*' && i + 2 < n && text[i + 1] == '*' && text[i + 2] == '*') {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    flushPlain()
                    spans += AiChatTextSpan(text.substring(i + 3, end), AiChatTextSpanKind.BOLD_ITALIC)
                    i = end + 3
                    continue
                }
            }

            // Bold: **...**
            if (ch == '*' && i + 1 < n && text[i + 1] == '*') {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flushPlain()
                    spans += AiChatTextSpan(text.substring(i + 2, end), AiChatTextSpanKind.BOLD)
                    i = end + 2
                    continue
                }
            }

            // Italic: *...*
            if (ch == '*' && (i + 1 >= n || !text[i + 1].isWhitespace())) {
                val end = findSingleAsteriskClose(text, i + 1)
                if (end > i + 1) {
                    flushPlain()
                    spans += AiChatTextSpan(text.substring(i + 1, end), AiChatTextSpanKind.ITALIC)
                    i = end + 1
                    continue
                }
            }

            // Quoted dialogue: "...", “...”, «...»
            val closingQuote = when (ch) {
                '"' -> '"'
                '\u201C' -> '\u201D'
                '\u00AB' -> '\u00BB'
                else -> null
            }
            if (closingQuote != null) {
                val end = findQuoteClose(text, i + 1, closingQuote)
                if (end > i + 1) {
                    flushPlain()
                    spans += AiChatTextSpan(text.substring(i, end + 1), AiChatTextSpanKind.DIALOGUE)
                    i = end + 1
                    continue
                }
            }

            plain.append(ch)
            i++
        }
        flushPlain()
        return spans
    }

    private fun findSingleAsteriskClose(text: String, start: Int): Int {
        var j = start
        while (j < text.length) {
            if (text[j] == '\n') return -1
            if (text[j] == '*') {
                val prevWs = text[j - 1].isWhitespace()
                val nextStar = j + 1 < text.length && text[j + 1] == '*'
                if (!prevWs && !nextStar) return j
            }
            j++
        }
        return -1
    }

    private fun findQuoteClose(text: String, start: Int, closing: Char): Int {
        var j = start
        while (j < text.length) {
            if (text[j] == '\n') return -1
            if (text[j] == closing && text[j - 1] != '\\') return j
            j++
        }
        return -1
    }
}

data class AiChatLocalModelFileCheck(
    val isSupported: Boolean,
    val extension: String,
    val errorMessage: String? = null
)

object AiChatLocalModelValidator {

    val SUPPORTED_EXTENSIONS: Set<String> = emptySet()
    const val MIN_CONTEXT_TOKENS = 1024
    const val MAX_CONTEXT_TOKENS = 16384
    const val FREE_DISK_HEADROOM_BYTES = 150L * 1024L * 1024L

    fun classifyFileName(fileName: String): AiChatLocalModelFileCheck {
        val clean = fileName.trim()
        if (clean.isEmpty()) {
            return AiChatLocalModelFileCheck(false, "", "No se pudo determinar el nombre del archivo seleccionado.")
        }
        val dot = clean.lastIndexOf('.')
        val ext = if (dot >= 0 && dot < clean.lastIndex) clean.substring(dot + 1).lowercase() else "bin"
        return AiChatLocalModelFileCheck(true, ext)
    }

    fun deriveDisplayName(fileName: String): String {
        val clean = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        val stem = clean.substringBeforeLast('.', clean)
        return stem
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(60)
            .ifEmpty { "Modelo privado" }
    }

    fun sanitizeModelFileName(fileName: String): String {
        val clean = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        val ext = clean.substringAfterLast('.', "").lowercase()
            .takeIf { it.matches(Regex("[a-z0-9]{1,16}")) } ?: "bin"
        val stem = clean.substringBeforeLast('.', "model")
            .replace(Regex("[^A-Za-z0-9._\\-]"), "_")
            .trim('.')
            .take(64)
            .ifEmpty { "model" }
        return "$stem.$ext"
    }

    fun clampContextTokens(value: Int): Int = value.coerceIn(MIN_CONTEXT_TOKENS, MAX_CONTEXT_TOKENS)

    /**
     * Conservative multilingual token estimator (~3.2 chars/token average for ES/EN + roleplay
     * punctuation + UTF-8 accents) so on-device KV cache limits are never underestimated.
     */
    fun estimateTokens(text: String): Int {
        val clean = text.trim()
        if (clean.isEmpty()) return 0
        var weight = 0f
        for (ch in clean) {
            weight += when {
                ch == '\n' -> 0.55f
                ch.isWhitespace() -> 0.22f
                ch.code > 127 -> 0.62f
                ch.isLetterOrDigit() -> 0.29f
                else -> 0.45f
            }
        }
        return weight.roundToInt().coerceAtLeast(1)
    }

    /**
     * Compacts [text] cleanly to fit within [maxTokens] at a natural word/sentence boundary.
     */
    fun truncateToTokenBudget(text: String, maxTokens: Int): String {
        val clean = text.trim()
        if (clean.isEmpty() || maxTokens <= 0) return ""
        if (estimateTokens(clean) <= maxTokens) return clean

        val suffix = "… [recortado por límite]"
        val suffixTokens = estimateTokens(suffix)
        val target = (maxTokens - suffixTokens).coerceAtLeast(8)
        var lo = 0
        var hi = clean.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (estimateTokens(clean.substring(0, mid)) <= target) {
                lo = mid
            } else {
                hi = mid - 1
            }
        }
        if (lo <= 0) return ""
        var cut = clean.substring(0, lo)
        val lastSpace = cut.lastIndexOfAny(charArrayOf(' ', '\n', '.', ',', ';'))
        if (lastSpace > cut.length * 0.65f) {
            cut = cut.substring(0, lastSpace)
        }
        return cut.trimEnd() + suffix
    }

    /**
     * Formats multi-turn conversation messages for a single LiteRT-LM `sendMessageAsync`
     * call while keeping system instructions inside `ConversationConfig.systemInstruction`.
     */
    fun buildTranscriptUserPrompt(
        messages: List<AiChatPromptMessage>,
        charName: String,
        userName: String
    ): String {
        val safeChar = charName.trim().ifEmpty { "Personaje" }
        val safeUser = userName.trim().ifEmpty { AI_CHAT_DEFAULT_USER_NAME }
        val nonEmpty = messages.filter { it.content.isNotBlank() }
        if (nonEmpty.isEmpty()) return "Hola."
        if (nonEmpty.size == 1 && nonEmpty.first().role == "user") {
            return nonEmpty.first().content.trim()
        }
        val last = nonEmpty.last()
        val prior = nonEmpty.dropLast(1)
        return buildString {
            if (prior.isNotEmpty()) {
                appendLine("Conversación previa:")
                prior.forEach { msg ->
                    val speaker = if (msg.role == "user") safeUser else safeChar
                    appendLine("$speaker: ${msg.content.trim()}")
                }
                appendLine()
            }
            append(last.content.trim())
        }
    }
}

data class AiChatUncensoredRepoModel(
    val id: String,
    val displayName: String,
    val author: String,
    val license: String,
    val quantizationLabel: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String = "",
    val contextTokens: Int,
    val minRamMb: Long,
    val preferGpu: Boolean = true,
    val languagesLabel: String,
    val summaryEs: String,
    val format: String = "litertlm",
    val badgeLabel: String = "Sin censura"
) {
    val localModelId: String get() = "repo_$id"
    val isGguf: Boolean get() = format.equals("gguf", ignoreCase = true) || GgufMetadataParser.isGgufFileName(fileName)
}

enum class AiChatRepoDownloadStatus {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    ERROR
}

data class AiChatRepoDownloadState(
    val modelId: String,
    val status: AiChatRepoDownloadStatus = AiChatRepoDownloadStatus.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Curated mini-repository of offline/private models: includes the exact GGUF catalog from
 * `techjarves/Uncensored-Local-AI-Multiplatform` (`assets/models_catalog.json`) with verified
 * Hugging Face URLs and exact byte sizes, plus LiteRT-LM (`0.16.1`) models pinned to immutable
 * commits with verified SHA-256 hashes.
 */
object AiChatUncensoredCatalog {
    val models: List<AiChatUncensoredRepoModel> = listOf(
        AiChatUncensoredRepoModel(
            id = "gemma_2_2b_abliterated",
            displayName = "Gemma 2 2B Abliterated (GGUF)",
            author = "bartowski / Google",
            license = "Gemma",
            quantizationLabel = "GGUF Q4_K_M · 1.59 GB",
            fileName = "gemma-2-2b-it-abliterated-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/gemma-2-2b-it-abliterated-GGUF/resolve/main/gemma-2-2b-it-abliterated-Q4_K_M.gguf",
            sizeBytes = 1_708_582_784L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Recomendado y el más rápido (catálogo Uncensored Local AI). Abliterado sin filtros para móviles desde 4 GB de RAM.",
            format = "gguf",
            badgeLabel = "Recomendado · Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "gemma_4_heretic",
            displayName = "Gemma 4 E4B Heretic (GGUF)",
            author = "llmfan46 / Google",
            license = "Gemma",
            quantizationLabel = "GGUF Q4_K_M · 4.97 GB",
            fileName = "gemma-4-E4B-it-ultra-uncensored-heretic-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/llmfan46/gemma-4-E4B-it-ultra-uncensored-heretic-GGUF/resolve/main/gemma-4-E4B-it-ultra-uncensored-heretic-Q4_K_M.gguf",
            sizeBytes = 5_335_289_696L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Edición Heretic ultra sin censura (catálogo Uncensored Local AI). Alta calidad de respuesta; requiere 8 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Heretic · Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "dolphin_llama3_8b",
            displayName = "Dolphin 2.9 Llama 3 8B (GGUF)",
            author = "bartowski / Cognitive Computations",
            license = "Llama 3",
            quantizationLabel = "GGUF Q4_K_M · 4.58 GB",
            fileName = "dolphin-2.9-llama3-8b-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/dolphin-2.9-llama3-8b-GGUF/resolve/main/dolphin-2.9-llama3-8b-Q4_K_M.gguf",
            sizeBytes = 4_920_746_560L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Dolphin 2.9 sobre Llama 3 8B sin censura (catálogo Uncensored Local AI). Ideal en dispositivos con 8 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "phi_3_5_mini",
            displayName = "Phi-3.5 Mini 3.8B (GGUF)",
            author = "bartowski / Microsoft",
            license = "MIT",
            quantizationLabel = "GGUF Q4_K_M · 2.23 GB",
            fileName = "Phi-3.5-mini-instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF/resolve/main/Phi-3.5-mini-instruct-Q4_K_M.gguf",
            sizeBytes = 2_393_232_672L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Modelo estándar ligero (catálogo Uncensored Local AI) enfocado en razonamiento y análisis desde 4 GB de RAM.",
            format = "gguf",
            badgeLabel = "Estándar · Ligero"
        ),
        AiChatUncensoredRepoModel(
            id = "qwen2_5_1_5b_uncensored_wi8",
            displayName = "Qwen 2.5 1.5B Uncensored",
            author = "Shaurya2020 / ThirdeyeAI",
            license = "Apache 2.0",
            quantizationLabel = "INT8 · 1.68 GB",
            fileName = "Qwen2.5-1.5B-Instruct-uncensored_dynamic_wi8_afp32_ekv1280.litertlm",
            downloadUrl = "https://huggingface.co/Shaurya2020/Qwen2.5-1.5B-Instruct-uncensored-litert/resolve/3be3dd861757702033192e2789d6fc8e854a6234/Qwen2.5-1.5B-Instruct-uncensored_dynamic_wi8_afp32_ekv1280.litertlm",
            sizeBytes = 1_802_859_440L,
            sha256 = "9000d4e547e06e3e97393979c3452cc2ea0793132c51a08457f94b261357022e",
            contextTokens = 1280,
            minRamMb = 5000L,
            preferGpu = true,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "El más ligero y rápido sin censura. Ideal para móviles con 6 GB de RAM y charlas privadas 100% offline."
        ),
        AiChatUncensoredRepoModel(
            id = "gemma4_e2b_uncensored_max_int4",
            displayName = "Gemma 4 E2B Uncensored MAX",
            author = "PeppX / PrithivMLmods",
            license = "Apache 2.0",
            quantizationLabel = "INT4 · 2.37 GB",
            fileName = "gemma-4-E2B-it-Uncensored-MAX.litertlm",
            downloadUrl = "https://huggingface.co/PeppX/gemma-4-e2b-uncensored-litertlm/resolve/0adcc4e5497d0bd4202a7a6f2c72c00d1a0d4be9/gemma-4-E2B-it-Uncensored-MAX.litertlm",
            sizeBytes = 2_550_041_824L,
            sha256 = "34738f7eb50d04ee123d23dcea0df0b49e074b555134101251685f9416f39bb9",
            contextTokens = 4096,
            minRamMb = 6000L,
            preferGpu = true,
            languagesLabel = "EN / Multilingüe",
            summaryEs = "Solo texto en INT4 (sin pesos de visión/audio para reducir peso). Conversaciones largas y fluidas sin filtros."
        ),
        AiChatUncensoredRepoModel(
            id = "gemma4_e2b_abliterated_int4",
            displayName = "Gemma 4 E2B Abliterated",
            author = "DuoNeural / TurboGemma4",
            license = "Gemma",
            quantizationLabel = "INT4 · 2.38 GB",
            fileName = "Gemma-4-E2B-Abliterated.litertlm",
            downloadUrl = "https://huggingface.co/DuoNeural/Gemma-4-Abliterated-LiteRT/resolve/1c6b2a8b6866c5c6afad718ddec0dbacb6ad5eb8/Gemma-4-E2B-Abliterated.litertlm",
            sizeBytes = 2_556_215_296L,
            sha256 = "e8c197596ccf8ec20553eb467675291a30212f3a27a52f75e37f9c9b1b1c6db5",
            contextTokens = 4096,
            minRamMb = 6000L,
            preferGpu = true,
            languagesLabel = "EN / Multilingüe",
            summaryEs = "Modelo abliterado por proyección ortogonal para evitar negativas manteniendo buena coherencia y roleplay."
        ),
        AiChatUncensoredRepoModel(
            id = "gemmasutra_mini_2b_q8",
            displayName = "Gemmasutra Mini 2B Roleplay",
            author = "SuperPauly / TheDrummer",
            license = "Gemma",
            quantizationLabel = "INT8 · 2.46 GB",
            fileName = "gemmasutra_mini_2b_q8_ekv1024.litertlm",
            downloadUrl = "https://huggingface.co/SuperPauly/Gemmasutra_LiteRT-LM/resolve/64a926763d574044b233cbbcd02d153667b81f80/gemmasutra_mini_2b_q8_ekv1024.litertlm",
            sizeBytes = 2_644_836_352L,
            sha256 = "0af4a3ad61d2325d4c83cfb9f8dd2dbcd89bc232d3f302db6a41523fa5dbcb1c",
            contextTokens = 1024,
            minRamMb = 6000L,
            preferGpu = true,
            languagesLabel = "Inglés (Roleplay / Ficción)",
            summaryEs = "Ajustado para narrativa y rol sin censura en cuantización INT8 dentro de un paquete ligero de 2B."
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_1_5b_uncensored_q4km",
            displayName = "Qwen 2.5 1.5B Uncensored (GGUF)",
            author = "mradermacher / ThirdeyeAI",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · ~1.12 GB",
            fileName = "Qwen2.5-1.5B-Instruct-uncensored.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-1.5B-Instruct-uncensored-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-uncensored.Q4_K_M.gguf",
            sizeBytes = 1_117_321_536L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "Motor nativo llama.cpp (GGUF). Muy ligero y rápido en CPU sin filtros, ideal para teléfonos de 4–6 GB de RAM.",
            format = "gguf"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_dolphin3_qwen2_5_1_5b_q4km",
            displayName = "Dolphin 3.0 Qwen 2.5 1.5B (GGUF)",
            author = "itlwas / Cognitive Computations",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 940 MB",
            fileName = "dolphin3.0-qwen2.5-1.5b-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/itlwas/Dolphin3.0-Qwen2.5-1.5B-Q4_K_M-GGUF/resolve/main/dolphin3.0-qwen2.5-1.5b-q4_k_m.gguf",
            sizeBytes = 986_051_360L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Dolphin 3.0 sin censura en formato GGUF (940 MB), ejecutado 100% offline con llama.cpp.",
            format = "gguf"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_llama3_2_1b_instruct_q4km",
            displayName = "Llama 3.2 1B Instruct (GGUF)",
            author = "bartowski / Meta",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 770 MB",
            fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            sizeBytes = 807_694_464L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "El GGUF estándar más liviano (770 MB). Arranque rápido y bajo consumo de memoria en cualquier Android ARM64.",
            format = "gguf"
        ),
        // --- Ultra-ligeros abliterated / sin censura (0.5B – 1.7B) ---
        AiChatUncensoredRepoModel(
            id = "gguf_qwen3_0_6b_abliterated",
            displayName = "Qwen 3 0.6B Abliterated (GGUF)",
            author = "mradermacher / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 378 MB",
            fileName = "Qwen3-0.6B-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen3-0.6B-abliterated-GGUF/resolve/main/Qwen3-0.6B-abliterated.Q4_K_M.gguf",
            sizeBytes = 396_704_896L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 2000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Ultra rápido y minúsculo (378 MB). Qwen 3 abliterado sin negativas, ideal para velocidad máxima en CPU.",
            format = "gguf",
            badgeLabel = "Abliterated · Ultra rápido"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_0_5b_abliterated",
            displayName = "Qwen 2.5 0.5B Abliterated (GGUF)",
            author = "mradermacher / Qwen",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 379 MB",
            fileName = "Qwen2.5-0.5B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-0.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 397_808_512L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 2000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "Respuestas casi instantáneas en cualquier móvil ARM64. Ideal para pruebas rápidas o dispositivos con poca RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Ultra rápido"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_gemma3_1b_abliterated",
            displayName = "Gemma 3 1B Abliterated (GGUF)",
            author = "mradermacher / Google",
            license = "Gemma",
            quantizationLabel = "GGUF Q4_K_M · 769 MB",
            fileName = "gemma-3-1b-it-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/gemma-3-1b-it-abliterated-GGUF/resolve/main/gemma-3-1b-it-abliterated.Q4_K_M.gguf",
            sizeBytes = 806_058_784L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Gemma 3 compacto con abliteración para responder sin filtros y con excelente velocidad en CPU móvil.",
            format = "gguf",
            badgeLabel = "Abliterated · Rápido"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_llama3_2_1b_uncensored",
            displayName = "Llama 3.2 1B Uncensored (GGUF)",
            author = "mradermacher / Meta",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 770 MB",
            fileName = "Llama-3.2-1B-Instruct-Uncensored.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Llama-3.2-1B-Instruct-uncensored-GGUF/resolve/main/Llama-3.2-1B-Instruct-Uncensored.Q4_K_M.gguf",
            sizeBytes = 807_691_520L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Versión sin censura de Llama 3.2 1B. Muy liviano (770 MB) y ágil para charlas fluidas offline.",
            format = "gguf",
            badgeLabel = "Sin censura · Rápido"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_llama3_2_1b_abliterated",
            displayName = "Llama 3.2 1B Abliterated (GGUF)",
            author = "mradermacher / Meta",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 911 MB",
            fileName = "Llama-3.2-1B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Llama-3.2-1B-Instruct-abliterated-GGUF/resolve/main/Llama-3.2-1B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 955_445_792L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Llama 3.2 1B abliterado: elimina rechazos manteniendo buen seguimiento de instrucciones y rapidez en móvil.",
            format = "gguf",
            badgeLabel = "Abliterated · Rápido"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_1_5b_abliterated",
            displayName = "Qwen 2.5 1.5B Abliterated (GGUF)",
            author = "mradermacher / Qwen",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 940 MB",
            fileName = "Qwen2.5-1.5B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-1.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 986_049_088L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3500L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "Gran equilibrio entre peso (940 MB), velocidad en CPU y buen español gracias a Qwen 2.5 abliterado.",
            format = "gguf",
            badgeLabel = "Abliterated · Recomendado"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_smollm2_1_7b_abliterated",
            displayName = "SmolLM2 1.7B Abliterated (GGUF)",
            author = "mradermacher / HuggingFace",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 1.01 GB",
            fileName = "SmolLM2-1.7B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/SmolLM2-1.7B-Instruct-abliterated-GGUF/resolve/main/SmolLM2-1.7B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 1_055_610_304L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3500L,
            preferGpu = false,
            languagesLabel = "EN / Básico ES",
            summaryEs = "SmolLM2 1.7B abliterado: diseñado específicamente para ejecutarse rápido en dispositivos móviles.",
            format = "gguf",
            badgeLabel = "Abliterated · Ligero"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen3_1_7b_abliterated",
            displayName = "Qwen 3 1.7B Abliterated (GGUF)",
            author = "mradermacher / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 1.03 GB",
            fileName = "Qwen3-1.7B-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen3-1.7B-abliterated-GGUF/resolve/main/Qwen3-1.7B-abliterated.Q4_K_M.gguf",
            sizeBytes = 1_107_409_024L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Uno de los mejores abliterated ligeros (~1 GB): Qwen 3 con gran fluidez en español y muy buena velocidad.",
            format = "gguf",
            badgeLabel = "Abliterated · Recomendado"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_deepseek_r1_1_5b_abliterated",
            displayName = "DeepSeek R1 Distill 1.5B Abliterated",
            author = "mradermacher / DeepSeek",
            license = "MIT",
            quantizationLabel = "GGUF Q4_K_M · 1.04 GB",
            fileName = "DeepSeek-R1-Distill-Qwen-1.5B-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/DeepSeek-R1-Distill-Qwen-1.5B-abliterated-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B-abliterated.Q4_K_M.gguf",
            sizeBytes = 1_117_321_504L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Modelo de razonamiento compacto (destilado de DeepSeek R1) abliterado para pensar paso a paso sin censura.",
            format = "gguf",
            badgeLabel = "Abliterated · Razonamiento"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_josiefied_qwen2_5_1_5b_abliterated",
            displayName = "Josiefied Qwen 2.5 1.5B Abliterated",
            author = "mradermacher / Gökdeniz Gülmez",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 1.04 GB",
            fileName = "Josiefied-Qwen2.5-1.5B-Instruct-abliterated-v1.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Josiefied-Qwen2.5-1.5B-Instruct-abliterated-v1-GGUF/resolve/main/Josiefied-Qwen2.5-1.5B-Instruct-abliterated-v1.Q4_K_M.gguf",
            sizeBytes = 1_117_323_392L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Serie Josiefied (abliterated + afinado sin rechazos) sobre Qwen 2.5 1.5B, muy obediente y ligero.",
            format = "gguf",
            badgeLabel = "Abliterated · Josiefied"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_coder_1_5b_abliterated",
            displayName = "Qwen 2.5 Coder 1.5B Abliterated",
            author = "mradermacher / Qwen",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 1.04 GB",
            fileName = "Qwen2.5-Coder-1.5B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-Coder-1.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-Coder-1.5B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 1_117_321_856L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 4000L,
            preferGpu = false,
            languagesLabel = "Código + ES/EN",
            summaryEs = "Especializado en programación y scripts sin filtros, ultra ligero y rápido en CPU.",
            format = "gguf",
            badgeLabel = "Abliterated · Código"
        ),
        // --- Equilibrados abliterated / sin censura (3B – 4B) ---
        AiChatUncensoredRepoModel(
            id = "gguf_dolphin3_qwen2_5_3b",
            displayName = "Dolphin 3.0 Qwen 2.5 3B (GGUF)",
            author = "bartowski / Cognitive Computations",
            license = "Qwen / Dolphin",
            quantizationLabel = "GGUF Q4_K_M · 1.80 GB",
            fileName = "Dolphin3.0-Qwen2.5-3b-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Dolphin3.0-Qwen2.5-3b-GGUF/resolve/main/Dolphin3.0-Qwen2.5-3b-Q4_K_M.gguf",
            sizeBytes = 1_929_906_144L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Dolphin 3.0 sin censura sobre Qwen 2.5 3B. Excelente calidad general para móviles de 6 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_coder_3b_abliterated",
            displayName = "Qwen 2.5 Coder 3B Abliterated",
            author = "mradermacher / Qwen",
            license = "Qwen",
            quantizationLabel = "GGUF Q4_K_M · 1.80 GB",
            fileName = "Qwen2.5-Coder-3B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-Coder-3B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-Coder-3B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 1_929_903_680L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5000L,
            preferGpu = false,
            languagesLabel = "Código + ES/EN",
            summaryEs = "Asistente de código offline de 3B abliterado con buen equilibrio entre velocidad y precisión.",
            format = "gguf",
            badgeLabel = "Abliterated · Código"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_hermes3_llama3_2_3b",
            displayName = "Hermes 3 Llama 3.2 3B (GGUF)",
            author = "bartowski / NousResearch",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 1.88 GB",
            fileName = "Hermes-3-Llama-3.2-3B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Hermes-3-Llama-3.2-3B-GGUF/resolve/main/Hermes-3-Llama-3.2-3B-Q4_K_M.gguf",
            sizeBytes = 2_019_374_176L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Hermes 3 de NousResearch: excelente para roleplay, narrativa y seguimiento estricto de personajes.",
            format = "gguf",
            badgeLabel = "Roleplay · Sin filtros"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_dolphin3_llama3_2_3b",
            displayName = "Dolphin 3.0 Llama 3.2 3B (GGUF)",
            author = "bartowski / Cognitive Computations",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 1.88 GB",
            fileName = "Dolphin3.0-Llama3.2-3B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Dolphin3.0-Llama3.2-3B-GGUF/resolve/main/Dolphin3.0-Llama3.2-3B-Q4_K_M.gguf",
            sizeBytes = 2_019_382_400L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Dolphin 3.0 sobre Llama 3.2 3B: respuestas directas, creativas y sin sermones.",
            format = "gguf",
            badgeLabel = "Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_3b_abliterated",
            displayName = "Qwen 2.5 3B Abliterated (GGUF)",
            author = "mradermacher / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 1.96 GB",
            fileName = "Qwen2.5-3B-Instruct-Abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-3B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-3B-Instruct-Abliterated.Q4_K_M.gguf",
            sizeBytes = 2_104_933_600L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "Versión abliterada de Qwen 2.5 3B. Muy buen dominio del español y respuestas naturales en 6 GB+ RAM.",
            format = "gguf",
            badgeLabel = "Abliterated"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_llama3_2_3b_uncensored",
            displayName = "Llama 3.2 3B Uncensored (GGUF)",
            author = "mradermacher / Meta",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 2.09 GB",
            fileName = "Llama-3.2-3B-Instruct-uncensored.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Llama-3.2-3B-Instruct-uncensored-GGUF/resolve/main/Llama-3.2-3B-Instruct-uncensored.Q4_K_M.gguf",
            sizeBytes = 2_241_004_096L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5500L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Llama 3.2 3B sin censura en GGUF Q4_K_M, buen punto medio entre peso y coherencia.",
            format = "gguf",
            badgeLabel = "Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_llama3_2_3b_abliterated",
            displayName = "Llama 3.2 3B Abliterated (GGUF)",
            author = "mradermacher / Meta",
            license = "Llama 3.2",
            quantizationLabel = "GGUF Q4_K_M · 2.09 GB",
            fileName = "Llama-3.2-3B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Llama-3.2-3B-Instruct-abliterated-GGUF/resolve/main/Llama-3.2-3B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 2_241_004_512L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 5500L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Uno de los modelos 3B abliterated más populares: fluido, directo y compatible con llama.cpp móvil.",
            format = "gguf",
            badgeLabel = "Abliterated"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_gemma3_4b_abliterated",
            displayName = "Gemma 3 4B Abliterated (GGUF)",
            author = "bartowski / mlabonne",
            license = "Gemma",
            quantizationLabel = "GGUF Q4_K_M · 2.32 GB",
            fileName = "mlabonne_gemma-3-4b-it-abliterated-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/mlabonne_gemma-3-4b-it-abliterated-GGUF/resolve/main/mlabonne_gemma-3-4b-it-abliterated-Q4_K_M.gguf",
            sizeBytes = 2_489_894_304L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 6000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Gemma 3 4B abliterado por Maxime Labonne y cuantizado por bartowski. Excelente calidad en móviles de 6–8 GB RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Popular"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_phi4_mini_abliterated",
            displayName = "Phi-4 Mini 3.8B Abliterated (GGUF)",
            author = "mradermacher / Microsoft",
            license = "MIT",
            quantizationLabel = "GGUF Q4_K_M · 2.32 GB",
            fileName = "Phi-4-mini-instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Phi-4-mini-instruct-abliterated-GGUF/resolve/main/Phi-4-mini-instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 2_491_875_424L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 6000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Phi-4 Mini de Microsoft abliterado: muy fuerte en lógica, análisis y seguimiento de instrucciones.",
            format = "gguf",
            badgeLabel = "Abliterated · Lógica"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen3_4b_abliterated",
            displayName = "Qwen 3 4B Abliterated (GGUF)",
            author = "mradermacher / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 2.33 GB",
            fileName = "Qwen3-4B-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen3-4B-abliterated-GGUF/resolve/main/Qwen3-4B-abliterated.Q4_K_M.gguf",
            sizeBytes = 2_497_280_704L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 6000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Qwen 3 4B abliterado: calidad sorprendente para su tamaño, ideal en teléfonos con 6–8 GB de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Recomendado"
        ),
        // --- Potentes abliterated / sin censura (7B – 9B) ---
        AiChatUncensoredRepoModel(
            id = "gguf_mistral_7b_v03_abliterated",
            displayName = "Mistral 7B v0.3 Abliterated (GGUF)",
            author = "mradermacher / Mistral AI",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 4.07 GB",
            fileName = "Mistral-7B-Instruct-v0.3-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Mistral-7B-Instruct-v0.3-abliterated-GGUF/resolve/main/Mistral-7B-Instruct-v0.3-abliterated.Q4_K_M.gguf",
            sizeBytes = 4_372_816_576L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, FR)",
            summaryEs = "Clásico Mistral 7B v0.3 abliterado para narrativa y rol libre. Recomendado con 8 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_deepseek_r1_7b_abliterated",
            displayName = "DeepSeek R1 Distill 7B Abliterated",
            author = "mradermacher / DeepSeek",
            license = "MIT",
            quantizationLabel = "GGUF Q4_K_M · 4.36 GB",
            fileName = "DeepSeek-R1-Distill-Qwen-7B-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/DeepSeek-R1-Distill-Qwen-7B-abliterated-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-7B-abliterated.Q4_K_M.gguf",
            sizeBytes = 4_683_074_112L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Razonamiento profundo estilo DeepSeek R1 en 7B sin rechazos. Requiere 8 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Razonamiento"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_7b_abliterated_v2",
            displayName = "Qwen 2.5 7B Abliterated v2 (GGUF)",
            author = "mradermacher / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 4.36 GB",
            fileName = "Qwen2.5-7B-Instruct-abliterated-v2.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-7B-Instruct-abliterated-v2-GGUF/resolve/main/Qwen2.5-7B-Instruct-abliterated-v2.Q4_K_M.gguf",
            sizeBytes = 4_683_074_560L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "Qwen 2.5 7B abliterated v2: español muy natural, gran inteligencia general y cero censura.",
            format = "gguf",
            badgeLabel = "Abliterated · Popular"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_josiefied_qwen2_5_7b_abliterated",
            displayName = "Josiefied Qwen 2.5 7B Abliterated v2",
            author = "mradermacher / Gökdeniz Gülmez",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 4.36 GB",
            fileName = "Josiefied-Qwen2.5-7B-Instruct-abliterated-v2.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Josiefied-Qwen2.5-7B-Instruct-abliterated-v2-GGUF/resolve/main/Josiefied-Qwen2.5-7B-Instruct-abliterated-v2.Q4_K_M.gguf",
            sizeBytes = 4_683_074_592L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Edición Josiefied v2 sobre Qwen 2.5 7B: abliterado + reentrenado para máxima obediencia y creatividad.",
            format = "gguf",
            badgeLabel = "Abliterated · Josiefied"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_coder_7b_abliterated",
            displayName = "Qwen 2.5 Coder 7B Abliterated",
            author = "mradermacher / Qwen",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 4.36 GB",
            fileName = "Qwen2.5-Coder-7B-Instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-Coder-7B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-Coder-7B-Instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 4_683_074_560L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Código + ES/EN",
            summaryEs = "Modelo avanzado de programación abliterado para asistencia técnica offline en dispositivos de 8 GB+ RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Código"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_llama3_1_8b_abliterated",
            displayName = "Llama 3.1 8B Abliterated (GGUF)",
            author = "mlabonne / Meta",
            license = "Llama 3.1",
            quantizationLabel = "GGUF Q4_K_M · 4.58 GB",
            fileName = "meta-llama-3.1-8b-instruct-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mlabonne/Meta-Llama-3.1-8B-Instruct-abliterated-GGUF/resolve/main/meta-llama-3.1-8b-instruct-abliterated.Q4_K_M.gguf",
            sizeBytes = 4_920_734_784L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "El abliterated de referencia de Maxime Labonne sobre Llama 3.1 8B. Muy estable y sin filtros.",
            format = "gguf",
            badgeLabel = "Abliterated · Clásico"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_deepseek_r1_llama8b_abliterated",
            displayName = "DeepSeek R1 Llama 8B Abliterated",
            author = "mradermacher / DeepSeek",
            license = "Llama 3.1",
            quantizationLabel = "GGUF Q4_K_M · 4.58 GB",
            fileName = "DeepSeek-R1-Distill-Llama-8B-Abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/DeepSeek-R1-Distill-Llama-8B-abliterated-GGUF/resolve/main/DeepSeek-R1-Distill-Llama-8B-Abliterated.Q4_K_M.gguf",
            sizeBytes = 4_920_737_344L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Destilado de DeepSeek R1 sobre Llama 3.1 8B abliterado. Razonamiento extenso sin censura.",
            format = "gguf",
            badgeLabel = "Abliterated · Razonamiento"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_hermes3_llama3_1_8b",
            displayName = "Hermes 3 Llama 3.1 8B (GGUF)",
            author = "bartowski / NousResearch",
            license = "Llama 3",
            quantizationLabel = "GGUF Q4_K_M · 4.58 GB",
            fileName = "Hermes-3-Llama-3.1-8B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Hermes-3-Llama-3.1-8B-GGUF/resolve/main/Hermes-3-Llama-3.1-8B-Q4_K_M.gguf",
            sizeBytes = 4_920_734_624L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Hermes 3 8B: uno de los favoritos para roleplay profundo, historias y personajes sin filtros.",
            format = "gguf",
            badgeLabel = "Roleplay · Sin filtros"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_dolphin3_llama3_1_8b",
            displayName = "Dolphin 3.0 Llama 3.1 8B (GGUF)",
            author = "bartowski / Cognitive Computations",
            license = "Llama 3.1",
            quantizationLabel = "GGUF Q4_K_M · 4.58 GB",
            fileName = "Dolphin3.0-Llama3.1-8B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Dolphin3.0-Llama3.1-8B-GGUF/resolve/main/Dolphin3.0-Llama3.1-8B-Q4_K_M.gguf",
            sizeBytes = 4_920_749_472L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Dolphin 3.0 sobre Llama 3.1 8B: chat general y creativo totalmente sin censura.",
            format = "gguf",
            badgeLabel = "Sin censura"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen3_8b_abliterated",
            displayName = "Qwen 3 8B Abliterated (GGUF)",
            author = "bartowski / mlabonne",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 4.68 GB",
            fileName = "mlabonne_Qwen3-8B-abliterated-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/mlabonne_Qwen3-8B-abliterated-GGUF/resolve/main/mlabonne_Qwen3-8B-abliterated-Q4_K_M.gguf",
            sizeBytes = 5_027_784_288L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Qwen 3 8B abliterado por mlabonne y cuantizado por bartowski. Top en español y calidad general (8–12 GB RAM).",
            format = "gguf",
            badgeLabel = "Abliterated · Top"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_josiefied_qwen3_8b_abliterated",
            displayName = "Josiefied Qwen 3 8B Abliterated",
            author = "mradermacher / Gökdeniz Gülmez",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 4.68 GB",
            fileName = "Josiefied-Qwen3-8B-abliterated-v1.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Josiefied-Qwen3-8B-abliterated-v1-GGUF/resolve/main/Josiefied-Qwen3-8B-abliterated-v1.Q4_K_M.gguf",
            sizeBytes = 5_027_784_352L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 8000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Josiefied sobre Qwen 3 8B abliterado: excelente coherencia, creatividad y cero negativas.",
            format = "gguf",
            badgeLabel = "Abliterated · Josiefied"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_gemma2_9b_abliterated",
            displayName = "Gemma 2 9B Abliterated (GGUF)",
            author = "bartowski / Google",
            license = "Gemma",
            quantizationLabel = "GGUF Q4_K_M · 5.37 GB",
            fileName = "gemma-2-9b-it-abliterated-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/gemma-2-9b-it-abliterated-GGUF/resolve/main/gemma-2-9b-it-abliterated-Q4_K_M.gguf",
            sizeBytes = 5_761_057_760L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 10000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Prosa muy natural y creativa en rol y conversación libre. Ideal para equipos de 10–12 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Alta calidad"
        ),
        // --- Alta gama abliterated (12B – 14B) ---
        AiChatUncensoredRepoModel(
            id = "gguf_gemma3_12b_abliterated",
            displayName = "Gemma 3 12B Abliterated (GGUF)",
            author = "bartowski / mlabonne",
            license = "Gemma",
            quantizationLabel = "GGUF Q4_K_M · 6.80 GB",
            fileName = "mlabonne_gemma-3-12b-it-abliterated-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/mlabonne_gemma-3-12b-it-abliterated-GGUF/resolve/main/mlabonne_gemma-3-12b-it-abliterated-Q4_K_M.gguf",
            sizeBytes = 7_300_778_656L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 12000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN)",
            summaryEs = "Gemma 3 12B abliterado: gran calidad literaria y conversación natural en móviles gama alta (12–16 GB RAM).",
            format = "gguf",
            badgeLabel = "Abliterated · Gama alta"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_mistral_nemo_12b_abliterated",
            displayName = "Mistral Nemo 12B Abliterated (GGUF)",
            author = "mradermacher / Mistral AI",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 6.96 GB",
            fileName = "Mistral-Nemo-Instruct-2407-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Mistral-Nemo-Instruct-2407-abliterated-GGUF/resolve/main/Mistral-Nemo-Instruct-2407-abliterated.Q4_K_M.gguf",
            sizeBytes = 7_477_207_968L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 12000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, FR)",
            summaryEs = "Uno de los mejores 12B abliterated para roleplay extenso y diálogo creativo. Requiere 12 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Roleplay"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen2_5_14b_abliterated_v2",
            displayName = "Qwen 2.5 14B Abliterated v2 (GGUF)",
            author = "mradermacher / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 8.37 GB",
            fileName = "Qwen2.5-14B-Instruct-abliterated-v2.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-14B-Instruct-abliterated-v2-GGUF/resolve/main/Qwen2.5-14B-Instruct-abliterated-v2.Q4_K_M.gguf",
            sizeBytes = 8_988_111_328L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 14000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, JA, ZH)",
            summaryEs = "Potencia de escritorio en formato móvil para equipos con 16 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · 14B"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_deepseek_r1_14b_abliterated",
            displayName = "DeepSeek R1 Distill 14B Abliterated",
            author = "mradermacher / DeepSeek",
            license = "MIT",
            quantizationLabel = "GGUF Q4_K_M · 8.37 GB",
            fileName = "DeepSeek-R1-Distill-Qwen-14B-abliterated.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/DeepSeek-R1-Distill-Qwen-14B-abliterated-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-14B-abliterated.Q4_K_M.gguf",
            sizeBytes = 8_988_110_880L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 14000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Razonamiento avanzado de 14B sin filtros para dispositivos con 16 GB+ de RAM.",
            format = "gguf",
            badgeLabel = "Abliterated · Razonamiento"
        ),
        AiChatUncensoredRepoModel(
            id = "gguf_qwen3_14b_abliterated",
            displayName = "Qwen 3 14B Abliterated (GGUF)",
            author = "bartowski / huihui-ai",
            license = "Apache 2.0",
            quantizationLabel = "GGUF Q4_K_M · 8.38 GB",
            fileName = "huihui-ai_Qwen3-14B-abliterated-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/huihui-ai_Qwen3-14B-abliterated-GGUF/resolve/main/huihui-ai_Qwen3-14B-abliterated-Q4_K_M.gguf",
            sizeBytes = 9_001_749_568L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 14000L,
            preferGpu = false,
            languagesLabel = "Multilingüe (ES, EN, ZH)",
            summaryEs = "Tope de gama del catálogo: Qwen 3 14B abliterado por huihui-ai y cuantizado por bartowski (16 GB+ RAM).",
            format = "gguf",
            badgeLabel = "Abliterated · Tope de gama"
        )
    )

    fun findById(id: String?): AiChatUncensoredRepoModel? {
        val clean = id?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return models.firstOrNull { it.id == clean }
    }
}

data class AiChatHeaderParseResult(
    val headers: Map<String, String>,
    val errorMessage: String? = null
)

object AiChatUrlValidator {

    private val HEADER_NAME_REGEX = Regex("^[A-Za-z0-9!#$%&'*+\\-.^_`|~]+$")
    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val SAFE_ID_REGEX = Regex("[^A-Za-z0-9_\\-]")

    /**
     * Allows only http/https URLs with a non-blank host.
     * Local/LAN http URLs are permitted because users may connect to Ollama or
     * LM Studio on their device or home network.
     */
    fun isValidHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it == '\r' || it == '\n' }) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host ?: return false
            host.isNotBlank() && (uri.port == -1 || uri.port in 1..65535)
        }.getOrDefault(false)
    }

    fun isLocalOrLanHost(rawUrl: String): Boolean {
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase() }.getOrNull() ?: return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]" || host == "10.0.2.2") {
            return true
        }
        if (host.endsWith(".local")) return true
        val parts = host.split('.')
        if (parts.size == 4) {
            val nums = parts.map { it.toIntOrNull() }
            if (nums.all { it != null && it in 0..255 }) {
                val a = nums[0]!!
                val b = nums[1]!!
                return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || a == 127
            }
        }
        return false
    }

    fun shouldWarnCleartextKey(rawUrl: String, sendsApiKey: Boolean): Boolean {
        if (!sendsApiKey) return false
        val trimmed = rawUrl.trim().lowercase()
        if (!trimmed.startsWith("http://")) return false
        return !isLocalOrLanHost(trimmed)
    }

    fun isValidHeaderName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > 128) return false
        if (trimmed.any { it == '\r' || it == '\n' }) return false
        return HEADER_NAME_REGEX.matches(trimmed)
    }

    fun parseExtraHeaders(rawJson: String): AiChatHeaderParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return AiChatHeaderParseResult(emptyMap())
        val parsed = runCatching { AiChatJson.parseToJsonElement(trimmed) }.getOrElse {
            return AiChatHeaderParseResult(emptyMap(), "Las cabeceras extra deben ser un JSON válido (ej. {\"HTTP-Referer\": \"https://...\"}).")
        }
        if (parsed !is JsonObject) {
            return AiChatHeaderParseResult(emptyMap(), "Las cabeceras extra deben ser un objeto JSON clave/valor.")
        }
        val out = linkedMapOf<String, String>()
        for ((key, value) in parsed.entries) {
            if (!isValidHeaderName(key)) {
                return AiChatHeaderParseResult(emptyMap(), "Nombre de cabecera inválido: no se permiten espacios ni saltos de línea.")
            }
            if (value !is JsonPrimitive || !value.isString) {
                return AiChatHeaderParseResult(emptyMap(), "El valor de la cabecera '$key' debe ser texto.")
            }
            val v = value.content
            if (v.any { it == '\r' || it == '\n' }) {
                return AiChatHeaderParseResult(emptyMap(), "El valor de la cabecera '$key' no puede contener saltos de línea.")
            }
            out[key.trim()] = v
        }
        return AiChatHeaderParseResult(out)
    }

    fun validateProxy(proxy: AiChatProxyConfig): String? {
        if (!proxy.enabled) return null
        val type = proxy.type.uppercase()
        if (type != "HTTP" && type != "SOCKS") return "Tipo de proxy no soportado (usa HTTP o SOCKS)."
        val host = proxy.host.trim()
        if (host.isEmpty() || host.any { it.isWhitespace() || it == '\r' || it == '\n' || it == '/' }) {
            return "Indica un host de proxy válido (sin esquema ni espacios)."
        }
        if (proxy.port !in 1..65535) {
            return "El puerto del proxy debe estar entre 1 y 65535."
        }
        return null
    }

    fun normalizeHexColor(raw: String, fallback: String): String {
        val candidate = raw.trim().let { if (it.startsWith("#")) it else "#$it" }.uppercase()
        return if (HEX_COLOR_REGEX.matches(candidate)) candidate else fallback
    }

    fun sanitizeId(raw: String): String {
        return raw.replace(SAFE_ID_REGEX, "_").take(64).ifEmpty { "item" }
    }
}
