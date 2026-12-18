package com.example

import com.example.data.aichat.AI_CHAT_EXPORT_SCHEMA_VERSION
import com.example.data.aichat.AI_CHAT_PROVIDER_GEMINI_ID
import com.example.data.aichat.AI_CHAT_PROVIDER_LOCAL_ID
import com.example.data.aichat.AI_CHAT_PROVIDER_OPENAI_ID
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatCharacter
import com.example.data.aichat.AiChatCharacterExport
import com.example.data.aichat.AiChatCharacterImportParser
import com.example.data.aichat.AiChatCharacterOverrides
import com.example.data.aichat.AiChatConversation
import com.example.data.aichat.AiChatConversationMemory
import com.example.data.aichat.AiChatExtraInstructions
import com.example.data.aichat.AiChatGenerationParams
import com.example.data.aichat.AiChatGlobalConfig
import com.example.data.aichat.AiChatJson
import com.example.data.aichat.AiChatLocalModel
import com.example.data.aichat.AiChatLocalModelValidator
import com.example.data.aichat.AiChatMemoryConfig
import com.example.data.aichat.AiChatMessage
import com.example.data.aichat.AiChatPromptBuilder
import com.example.data.aichat.AiChatPromptMessage
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatProviderProfile
import com.example.data.aichat.AiChatProxyConfig
import com.example.data.aichat.AiChatTextBlock
import com.example.data.aichat.AiChatTextParser
import com.example.data.aichat.AiChatTextSpanKind
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.aichat.toExportCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiChatTest {

    @Test
    fun textParserRecognizesRoleplayAndMarkdownSpans() {
        val input = "*Suspira.* \"Hola, **{{user}}**.\" Usa `kuro` y ***atención***.\n«Otra frase»"
        val blocks = AiChatTextParser.parseBlocks(input)
        assertEquals(1, blocks.size)
        val spans = (blocks.first() as AiChatTextBlock.Paragraph).spans
        assertTrue(spans.any { it.kind == AiChatTextSpanKind.ITALIC && it.text == "Suspira." })
        assertTrue(spans.any { it.kind == AiChatTextSpanKind.DIALOGUE && it.text == "\"Hola, **{{user}}**.\"" })
        assertTrue(spans.any { it.kind == AiChatTextSpanKind.INLINE_CODE && it.text == "kuro" })
        assertTrue(spans.any { it.kind == AiChatTextSpanKind.BOLD_ITALIC && it.text == "atención" })
        assertTrue(spans.any { it.kind == AiChatTextSpanKind.DIALOGUE && it.text == "«Otra frase»" })
    }

    @Test
    fun textParserHandlesFencedCodeAndUnclosedMarkersSafely() {
        val input = "Inicio **bold** y *sin cerrar\n```kotlin\nval x = 1\n```\nFin"
        val blocks = AiChatTextParser.parseBlocks(input)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is AiChatTextBlock.Paragraph)
        val code = blocks[1] as AiChatTextBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1", code.code)
        val firstSpans = (blocks[0] as AiChatTextBlock.Paragraph).spans
        assertTrue(firstSpans.any { it.kind == AiChatTextSpanKind.BOLD && it.text == "bold" })
        assertTrue(firstSpans.any { it.kind == AiChatTextSpanKind.NORMAL && it.text.contains("*sin cerrar") })
    }

    @Test
    fun generationParamsValidatedForProviderCapabilities() {
        val raw = AiChatGenerationParams(
            temperature = 4.5f,
            topP = 1.4f,
            topK = 250,
            frequencyPenalty = 3.0f,
            presencePenalty = -5.0f,
            maxOutputTokens = 999999,
            stopSequences = listOf("A", "B", "C", "D", "E", "F", "")
        )

        val gemini = raw.validatedFor(AiChatProviderFormat.GEMINI_API)
        assertEquals(2.0f, gemini.temperature, 0.001f)
        assertEquals(1.0f, gemini.topP, 0.001f)
        assertEquals(100, gemini.topK)
        assertEquals(2.0f, gemini.frequencyPenalty!!, 0.001f)
        assertEquals(-2.0f, gemini.presencePenalty!!, 0.001f)
        assertEquals(65536, gemini.maxOutputTokens)
        assertEquals(5, gemini.stopSequences.size)

        val openai = raw.validatedFor(AiChatProviderFormat.OPENAI_COMPATIBLE)
        assertNull("OpenAI-compatible must drop unsupported topK", openai.topK)
        assertEquals(4, openai.stopSequences.size)
        assertEquals(128000, openai.maxOutputTokens)

        val custom = raw.validatedFor(AiChatProviderFormat.CUSTOM_REST_JSON)
        assertNull(custom.topK)
        assertNull(custom.frequencyPenalty)
        assertNull(custom.presencePenalty)
        assertTrue(custom.stopSequences.isEmpty())
    }

    @Test
    fun promptBuilderKeepsOverridesIsolatedAndNeverMutatesHistory() {
        val global = AiChatGlobalConfig(
            defaultProviderId = AI_CHAT_PROVIDER_GEMINI_ID,
            defaultModelId = "gemini-2.5-flash",
            userDisplayName = "Sebas",
            defaultMemoryConfig = AiChatMemoryConfig(contextWindowMessages = 4)
        )
        val charA = AiChatCharacter(
            id = "a",
            name = "Aoi",
            personality = "Serena",
            overrides = AiChatCharacterOverrides(
                providerId = AI_CHAT_PROVIDER_OPENAI_ID,
                modelId = "gpt-4.1",
                extraInstructions = AiChatExtraInstructions(messageFormat = "Usa comillas para {{char}} y {{user}}.")
            )
        )
        val charB = AiChatCharacter(id = "b", name = "Ren")

        val effA = AiChatPromptBuilder.resolveEffectiveConfig(global, charA)
        val effB = AiChatPromptBuilder.resolveEffectiveConfig(global, charB)

        assertEquals(AI_CHAT_PROVIDER_OPENAI_ID, effA.provider.id)
        assertEquals("gpt-4.1", effA.modelId)
        assertEquals(AI_CHAT_PROVIDER_GEMINI_ID, effB.provider.id)
        assertEquals("gemini-2.5-flash", effB.modelId)

        val originalMessages = (1..6).map { i ->
            AiChatMessage(
                id = "m$i",
                role = if (i % 2 == 1) "user" else "assistant",
                content = "Mensaje $i para {{char}}"
            )
        }
        val conv = AiChatConversation(
            id = "c1",
            characterId = "a",
            title = "Test",
            memory = AiChatConversationMemory(summary = "Se conocieron bajo la lluvia."),
            messages = originalMessages
        )

        val built = AiChatPromptBuilder.buildRequest(charA, conv, effA, "Sebas")
        assertEquals(6, conv.messages.size) // History untouched
        assertEquals(4, built.messages.size) // Sliding window applied
        assertEquals(2, built.omittedEarlierCount)
        assertTrue(built.systemPrompt.contains("Se conocieron bajo la lluvia."))
        assertTrue(built.systemPrompt.contains("Usa comillas para Aoi y Sebas."))
        assertTrue(built.messages.none { it.role == "system" }) // No duplicate system prompt
        assertEquals("Mensaje 6 para Aoi", built.messages.last().content)
    }

    @Test
    fun urlAndHeaderValidationRejectsUnsafeInputs() {
        assertTrue(AiChatUrlValidator.isValidHttpUrl("https://api.openai.com/v1"))
        assertTrue(AiChatUrlValidator.isValidHttpUrl("http://127.0.0.1:11434/v1"))
        assertFalse(AiChatUrlValidator.isValidHttpUrl("file:///etc/passwd"))
        assertFalse(AiChatUrlValidator.isValidHttpUrl("javascript:alert(1)"))
        assertFalse(AiChatUrlValidator.isValidHttpUrl("https://example.com\r\nX-Injected: 1"))

        assertTrue(AiChatUrlValidator.isLocalOrLanHost("http://127.0.0.1:11434"))
        assertTrue(AiChatUrlValidator.isLocalOrLanHost("http://192.168.1.25:8080"))
        assertFalse(AiChatUrlValidator.isLocalOrLanHost("http://example.com"))

        assertTrue(AiChatUrlValidator.shouldWarnCleartextKey("http://example.com/v1", sendsApiKey = true))
        assertFalse(AiChatUrlValidator.shouldWarnCleartextKey("https://example.com/v1", sendsApiKey = true))
        assertFalse(AiChatUrlValidator.shouldWarnCleartextKey("http://127.0.0.1:11434/v1", sendsApiKey = true))
        assertFalse(AiChatUrlValidator.shouldWarnCleartextKey("http://example.com/v1", sendsApiKey = false))

        assertNotNull(AiChatUrlValidator.parseExtraHeaders("{\"Bad\\r\\nHeader\": \"1\"}").errorMessage)
        assertNotNull(AiChatUrlValidator.parseExtraHeaders("{\"X-Test\": \"line1\\nline2\"}").errorMessage)
        assertNull(AiChatUrlValidator.parseExtraHeaders("{\"HTTP-Referer\": \"https://kuro.local\"}").errorMessage)

        assertNull(AiChatUrlValidator.validateProxy(AiChatProxyConfig(enabled = false, host = "", port = 0)))
        assertNotNull(AiChatUrlValidator.validateProxy(AiChatProxyConfig(enabled = true, host = "127.0.0.1", port = 70000)))
        assertNull(AiChatUrlValidator.validateProxy(AiChatProxyConfig(enabled = true, type = "SOCKS", host = "127.0.0.1", port = 1080)))
    }

    @Test
    fun characterExportOmitsPathsAndApiKeys() {
        val original = AiChatCharacter(
            id = "char_1",
            name = "Aoi",
            avatarPath = "/data/user/0/app/files/ai_chat_media/secret.png",
            description = "Bibliotecaria",
            overrides = AiChatCharacterOverrides(
                providerId = AI_CHAT_PROVIDER_LOCAL_ID,
                appearance = AiChatAppearance(backgroundImagePath = "/data/user/0/app/files/bg.png")
            )
        )
        val encoded = AiChatJson.encodeToString(AiChatCharacterExport.serializer(), original.toExportCard())
        assertFalse(encoded.contains("secret.png"))
        assertFalse(encoded.contains("bg.png"))
        assertFalse(encoded.contains("apiKey", ignoreCase = true))

        val decoded = AiChatJson.decodeFromString(
            AiChatCharacterExport.serializer(),
            """{"schemaVersion":$AI_CHAT_EXPORT_SCHEMA_VERSION,"name":"Imported","apiKey":"sk-should-ignore","avatarPath":"/etc/passwd"}"""
        )
        val imported = decoded.toCharacter("char_new", 123L)
        assertEquals("Imported", imported.name)
        assertNull(imported.avatarPath)
    }

    @Test
    fun localModelValidatorClassifiesSupportedAndUnsupportedFormats() {
        val litert = AiChatLocalModelValidator.classifyFileName("gemma-3-4b-it.litertlm")
        assertTrue(litert.isSupported)
        assertEquals("litertlm", litert.extension)
        assertNull(litert.errorMessage)

        val task = AiChatLocalModelValidator.classifyFileName("MyPrivateModel.TASK")
        assertTrue(task.isSupported)
        assertEquals("task", task.extension)
        assertNull(task.errorMessage)

        val gguf = AiChatLocalModelValidator.classifyFileName("llama-3.2-3b-q4_k_m.gguf")
        assertFalse(gguf.isSupported)
        assertEquals("gguf", gguf.extension)
        assertTrue(gguf.errorMessage!!.contains("Ollama", ignoreCase = true))

        val safetensors = AiChatLocalModelValidator.classifyFileName("weights.safetensors")
        assertFalse(safetensors.isSupported)
        assertEquals("safetensors", safetensors.extension)
        assertNotNull(safetensors.errorMessage)

        val txt = AiChatLocalModelValidator.classifyFileName("readme.txt")
        assertFalse(txt.isSupported)
        assertNotNull(txt.errorMessage)

        val empty = AiChatLocalModelValidator.classifyFileName("   ")
        assertFalse(empty.isSupported)
        assertEquals("", empty.extension)
        assertNotNull(empty.errorMessage)
    }

    @Test
    fun localModelValidatorSanitizesNamesClampsContextAndBuildsTranscript() {
        assertEquals("my custom model q4", AiChatLocalModelValidator.deriveDisplayName("path/to/my_custom-model__q4.litertlm"))
        assertEquals("Modelo privado", AiChatLocalModelValidator.deriveDisplayName("   "))

        val safe = AiChatLocalModelValidator.sanitizeModelFileName("../../evil name/..\\model (v1)!.litertlm")
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("\\"))
        assertFalse(safe.contains(".."))
        assertTrue(safe.endsWith(".litertlm"))

        val safeFallbackExt = AiChatLocalModelValidator.sanitizeModelFileName("...bad?.gguf")
        assertEquals("bad_.litertlm", safeFallbackExt)

        assertEquals(AiChatLocalModelValidator.MIN_CONTEXT_TOKENS, AiChatLocalModelValidator.clampContextTokens(128))
        assertEquals(4096, AiChatLocalModelValidator.clampContextTokens(4096))
        assertEquals(AiChatLocalModelValidator.MAX_CONTEXT_TOKENS, AiChatLocalModelValidator.clampContextTokens(99999))

        assertEquals("Hola.", AiChatLocalModelValidator.buildTranscriptUserPrompt(emptyList(), "Aoi", "Sebas"))
        assertEquals(
            "¿Qué lees?",
            AiChatLocalModelValidator.buildTranscriptUserPrompt(
                listOf(AiChatPromptMessage("user", "  ¿Qué lees?  ")),
                "Aoi",
                "Sebas"
            )
        )
        val multi = AiChatLocalModelValidator.buildTranscriptUserPrompt(
            listOf(
                AiChatPromptMessage("user", "Hola Aoi"),
                AiChatPromptMessage("assistant", "Bienvenido, Sebas."),
                AiChatPromptMessage("user", "Recomiéndame una novela")
            ),
            charName = "Aoi",
            userName = "Sebas"
        )
        assertTrue(multi.contains("Sebas: Hola Aoi"))
        assertTrue(multi.contains("Aoi: Bienvenido, Sebas."))
        assertTrue(multi.contains("Sebas: Recomiéndame una novela"))
        assertTrue(multi.contains("Aoi"))
    }

    @Test
    fun localPrivateProviderCapabilitiesAndUpgradeNormalization() {
        val caps = AiChatProviderFormat.LOCAL_PRIVATE_MODEL.capabilities
        assertTrue(caps.supportsTemperature)
        assertTrue(caps.supportsTopP)
        assertTrue(caps.supportsTopK)
        assertTrue(caps.supportsMaxOutputTokens)
        assertTrue(caps.supportsStreaming)
        assertFalse(caps.supportsFrequencyPenalty)
        assertFalse(caps.supportsPresencePenalty)
        assertFalse(caps.supportsStopSequences)
        assertEquals(8192, caps.maxOutputTokensLimit)

        val rawParams = AiChatGenerationParams(
            temperature = 3.0f,
            topP = 1.5f,
            topK = 200,
            frequencyPenalty = 1.0f,
            presencePenalty = 1.0f,
            maxOutputTokens = 32000,
            stopSequences = listOf("END")
        ).validatedFor(AiChatProviderFormat.LOCAL_PRIVATE_MODEL)
        assertEquals(2.0f, rawParams.temperature, 0.001f)
        assertEquals(1.0f, rawParams.topP, 0.001f)
        assertEquals(100, rawParams.topK)
        assertNull(rawParams.frequencyPenalty)
        assertNull(rawParams.presencePenalty)
        assertEquals(8192, rawParams.maxOutputTokens)
        assertTrue(rawParams.stopSequences.isEmpty())

        val legacyOnly = AiChatGlobalConfig(
            providers = listOf(
                AiChatProviderProfile(
                    id = AI_CHAT_PROVIDER_GEMINI_ID,
                    name = "Gemini",
                    format = AiChatProviderFormat.GEMINI_API
                )
            )
        )
        val normalized = legacyOnly.normalizedProviders()
        val onDevice = normalized.firstOrNull { it.id == AI_CHAT_PROVIDER_ON_DEVICE_ID }
        assertNotNull(onDevice)
        assertEquals(AiChatProviderFormat.LOCAL_PRIVATE_MODEL, onDevice!!.format)
        assertFalse(onDevice.requiresApiKey)
        assertFalse(onDevice.requiresBaseUrl)

        val characterWithLocal = AiChatCharacter(
            id = "c_local",
            name = "Kuro",
            overrides = AiChatCharacterOverrides(
                providerId = AI_CHAT_PROVIDER_ON_DEVICE_ID,
                modelId = AiChatLocalModel(
                    id = "lm_1",
                    displayName = "Privado",
                    fileName = "privado.litertlm",
                    filePath = "/data/user/0/app/files/ai_chat_models/lm_1/privado.litertlm"
                ).id
            )
        )
        val exported = AiChatJson.encodeToString(AiChatCharacterExport.serializer(), characterWithLocal.toExportCard())
        assertFalse(exported.contains("ai_chat_models"))
        assertFalse(exported.contains("privado.litertlm"))
    }

    @Test
    fun characterImportParserAcceptsMissingNameV2CardsTavernV1AndArrays() {
        // 1. JSON missing `name` at root (reproduces the reported error case) -> falls back to filename
        val noNameJson = """{"description":"Guerrera silenciosa","personality":"Directa","first_mes":"¿Vienes?"}"""
        val noNameRes = AiChatCharacterImportParser.parseSingleCharacter(noNameJson, fallbackName = "mi_personaje_v2.json")
        assertTrue(noNameRes.isSuccess)
        val noNameChar = noNameRes.getOrThrow()
        assertEquals("mi personaje v2", noNameChar.name)
        assertEquals("Guerrera silenciosa", noNameChar.description)
        assertEquals("Directa", noNameChar.personality)
        assertEquals("¿Vienes?", noNameChar.firstMessage)

        // 2. SillyTavern / Character Card V2 nested inside `data` + BOM + lorebook
        val v2Json = "\uFEFF" + """
            {
              "spec": "chara_card_v2",
              "spec_version": "2.0",
              "data": {
                "name": "Rin",
                "description": "Astrónoma",
                "personality": "Curiosa",
                "scenario": "Observatorio antiguo",
                "first_mes": "Mira ese cometa.",
                "mes_example": "<START>\n{{user}}: Hola\n{{char}}: Buenas noches.",
                "system_prompt": "Responde en español.",
                "post_history_instructions": "Mantén tono cálido.",
                "character_book": {
                  "entries": [
                    { "comment": "Telescopio", "content": "Regalo de su abuelo.", "enabled": true }
                  ]
                }
              }
            }
        """.trimIndent()
        val v2Char = AiChatCharacterImportParser.parseSingleCharacter(v2Json).getOrThrow()
        assertEquals("Rin", v2Char.name)
        assertEquals("Astrónoma", v2Char.description)
        assertEquals("Observatorio antiguo", v2Char.scenario)
        assertEquals("Mira ese cometa.", v2Char.firstMessage)
        assertEquals("Responde en español.", v2Char.behaviorInstructions)
        assertTrue(v2Char.extraModelInstructions.contains("Mantén tono cálido."))
        assertTrue(v2Char.extraModelInstructions.contains("[Telescopio] Regalo de su abuelo."))

        // 3. TavernAI V1 format
        val v1Json = """{"char_name":"Sora","char_persona":"Alegre","world_scenario":"Cafetería","char_greeting":"¡Bienvenido!","example_dialogue":"Hola"}"""
        val v1Char = AiChatCharacterImportParser.parseSingleCharacter(v1Json).getOrThrow()
        assertEquals("Sora", v1Char.name)
        assertEquals("Alegre", v1Char.personality)
        assertEquals("Cafetería", v1Char.scenario)
        assertEquals("¡Bienvenido!", v1Char.firstMessage)
        assertEquals("Hola", v1Char.exampleDialogues)

        // 4. JSON array of minimal/unnamed objects -> imports all without failing
        val arrJson = """[{"prompt":"Eres un oráculo antiguo."},{"nombre":"Kael","bio":"Mago errante"}]"""
        val arrChars = AiChatCharacterImportParser.parseCharacters(arrJson).getOrThrow()
        assertEquals(2, arrChars.size)
        assertEquals("Personaje importado 1", arrChars[0].name)
        assertEquals("Eres un oráculo antiguo.", arrChars[0].behaviorInstructions)
        assertEquals("Kael", arrChars[1].name)
        assertEquals("Mago errante", arrChars[1].description)
    }
}
