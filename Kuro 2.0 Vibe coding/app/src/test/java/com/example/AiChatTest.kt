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
import com.example.data.aichat.AiChatLinkImporter
import com.example.data.aichat.AiChatLocalModel
import com.example.data.aichat.AiChatLocalModelValidator
import com.example.data.aichat.AiChatMemoryConfig
import com.example.data.aichat.AiChatMessage
import com.example.data.aichat.AiChatPromptBuilder
import com.example.data.aichat.AiChatPromptControlConfig
import com.example.data.aichat.AiChatPromptMessage
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatProviderProfile
import com.example.data.aichat.AiChatProxyConfig
import com.example.data.aichat.AiChatTextBlock
import com.example.data.aichat.AiChatTextParser
import com.example.data.aichat.AiChatTextSpanKind
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.aichat.AiChatUserPersona
import com.example.data.aichat.toExportCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64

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
    fun promptBuilderAppliesAppWideConfigAndNeverMutatesHistory() {
        val global = AiChatGlobalConfig(
            defaultProviderId = AI_CHAT_PROVIDER_GEMINI_ID,
            defaultModelId = "gemini-2.5-flash",
            userDisplayName = "Sebas",
            defaultMemoryConfig = AiChatMemoryConfig(contextWindowMessages = 4),
            defaultExtraInstructions = AiChatExtraInstructions(messageFormat = "Usa comillas para {{char}} y {{user}}.")
        )
        val charA = AiChatCharacter(
            id = "a",
            name = "Aoi",
            personality = "Serena",
            // Legacy overrides on a character must be ignored in favor of app-wide settings
            overrides = AiChatCharacterOverrides(
                providerId = AI_CHAT_PROVIDER_OPENAI_ID,
                modelId = "gpt-4.1",
                extraInstructions = AiChatExtraInstructions(messageFormat = "Ignorado")
            )
        )
        val charB = AiChatCharacter(id = "b", name = "Ren")

        val effA = AiChatPromptBuilder.resolveEffectiveConfig(global, charA)
        val effB = AiChatPromptBuilder.resolveEffectiveConfig(global, charB)

        assertEquals(AI_CHAT_PROVIDER_GEMINI_ID, effA.provider.id)
        assertEquals("gemini-2.5-flash", effA.modelId)
        assertEquals(AI_CHAT_PROVIDER_GEMINI_ID, effB.provider.id)
        assertEquals("gemini-2.5-flash", effB.modelId)
        assertFalse(effA.usesProviderOverride)
        assertFalse(effA.usesModelOverride)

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
        assertFalse(built.systemPrompt.contains("Ignorado"))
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
        assertTrue(gguf.isSupported)
        assertEquals("gguf", gguf.extension)
        assertNull(gguf.errorMessage)

        val safetensors = AiChatLocalModelValidator.classifyFileName("weights.safetensors")
        assertTrue(safetensors.isSupported)
        assertEquals("safetensors", safetensors.extension)
        assertNull(safetensors.errorMessage)

        val txt = AiChatLocalModelValidator.classifyFileName("readme.txt")
        assertTrue(txt.isSupported)
        assertEquals("txt", txt.extension)
        assertNull(txt.errorMessage)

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

        val safePreservedExt = AiChatLocalModelValidator.sanitizeModelFileName("...bad?.gguf")
        assertEquals("bad_.gguf", safePreservedExt)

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

    @Test
    fun unlimitedCharacterFieldsAndAlternateGreetingsRoundTrip() {
        val longPersonality = "Rasgo detallado. ".repeat(700) // > 11,000 chars
        val export = AiChatCharacterExport(
            name = "Lyra",
            personality = longPersonality,
            firstMessage = "Saludo principal para {{user}}.",
            alternateGreetings = listOf("Saludo alternativo 1", "Saludo alternativo 2", "  ")
        )
        val character = export.toCharacter("c_long", 500L)
        assertEquals(longPersonality.trim(), character.personality)
        assertTrue(character.personality.length > 10_000)
        assertEquals(listOf("Saludo alternativo 1", "Saludo alternativo 2"), character.alternateGreetings)
        assertEquals(
            listOf("Saludo principal para {{user}}.", "Saludo alternativo 1", "Saludo alternativo 2"),
            character.allGreetings()
        )

        val v2WithAlts = """
            {
              "spec": "chara_card_v2",
              "data": {
                "name": "Nyx",
                "first_mes": "Inicio A",
                "alternate_greetings": ["Inicio B", "Inicio C"]
              }
            }
        """.trimIndent()
        val parsed = AiChatCharacterImportParser.parseSingleCharacter(v2WithAlts).getOrThrow()
        assertEquals(listOf("Inicio A", "Inicio B", "Inicio C"), parsed.allGreetings())
    }

    @Test
    fun messageSwipesAndPersonaResolutionAndCompactPrompt() {
        val msg = AiChatMessage(
            id = "m_hist",
            role = "assistant",
            content = "Versión 2",
            swipes = listOf("Versión 1", "Versión 2", "Versión 3"),
            activeSwipeIndex = 1
        )
        assertEquals(3, msg.resolvedSwipes().size)
        assertEquals(1, msg.resolvedSwipeIndex())

        val singleMsg = AiChatMessage(id = "m_single", role = "assistant", content = "Única")
        assertEquals(listOf("Única"), singleMsg.resolvedSwipes())
        assertEquals(0, singleMsg.resolvedSwipeIndex())

        val personaDefault = AiChatUserPersona(id = "p1", name = "Kael", description = "Caballero cansado.")
        val personaAlt = AiChatUserPersona(id = "p2", name = "Sora", description = "Maga novata.")
        val config = AiChatGlobalConfig(
            userDisplayName = "Sebas",
            personas = listOf(personaDefault, personaAlt),
            defaultPersonaId = "p1"
        )

        assertEquals(personaDefault, config.resolvePersonaFor(null))
        assertEquals("Kael", config.resolveEffectiveUserName(null))
        assertEquals(personaAlt, config.resolvePersonaFor("p2"))
        assertEquals("Sora", config.resolveEffectiveUserName("p2"))
        assertNull(config.resolvePersonaFor("")) // Explicit name-only opt-out
        assertEquals("Sebas", config.resolveEffectiveUserName(""))

        val char = AiChatCharacter(id = "c1", name = "Aoi", personality = "Calm")
        val eff = AiChatPromptBuilder.resolveEffectiveConfig(config, char)
        val built = AiChatPromptBuilder.buildRequest(
            character = char,
            conversation = AiChatConversation(id = "conv1", characterId = "c1", title = "T"),
            effective = eff,
            userName = config.resolveEffectiveUserName("p2"),
            userPersona = config.resolvePersonaFor("p2")
        )
        assertTrue(built.systemPrompt.contains("[Usuario (Sora)]\nMaga novata."))
    }

    @Test
    fun linkImporterExtractsNextDataDomSectionsAndPngMetadata() {
        val nextDataHtml = """
            <html>
              <head><title>KuroBot | JanitorAI</title></head>
              <body>
                <script id="__NEXT_DATA__" type="application/json">
                  {"props":{"pageProps":{"character":{"name":"Vesper","personality":"Enigmática","scenario":"Estación orbital","first_mes":"Las luces parpadean, {{user}}."}}}}
                </script>
              </body>
            </html>
        """.trimIndent()
        val parsedNext = AiChatLinkImporter.parseHtmlToCharacter(nextDataHtml, "https://janitorai.com/characters/vesper")
        assertNotNull(parsedNext)
        assertEquals("Vesper", parsedNext!!.character.name)
        assertEquals("Enigmática", parsedNext.character.personality)
        assertEquals("Las luces parpadean, {{user}}.", parsedNext.character.firstMessage)

        val domHtml = """
            <html>
              <head>
                <meta property="og:title" content="Chat with Mira - JanitorAI" />
                <meta property="og:image" content="https://example.com/mira.png" />
              </head>
              <body>
                <h1>Mira</h1>
                <h3>Personality</h3><p>Valiente y sarcástica</p>
                <h3>Scenario</h3><p>Mercado nocturno</p>
                <h3>First Message</h3><p>¿Te perdiste, {{user}}?</p>
              </body>
            </html>
        """.trimIndent()
        val parsedDom = AiChatLinkImporter.parseHtmlToCharacter(domHtml, "https://example.com/char/mira")
        assertNotNull(parsedDom)
        assertEquals("Mira", parsedDom!!.character.name)
        assertEquals("Valiente y sarcástica", parsedDom.character.personality)
        assertEquals("Mercado nocturno", parsedDom.character.scenario)
        assertEquals("¿Te perdiste, {{user}}?", parsedDom.character.firstMessage)
        assertEquals("https://example.com/mira.png", parsedDom.avatarUrl)

        // Minimal synthetic PNG containing a `tEXt` chunk with key `chara`
        val cardJson = """{"name":"CardChar","first_mes":"Hola desde PNG"}"""
        val b64 = Base64.getEncoder().encodeToString(cardJson.toByteArray(Charsets.UTF_8))
        val chunkPayload = ("chara\u0000" + b64).toByteArray(Charsets.ISO_8859_1)
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        fun writeChunk(type: String, data: ByteArray) {
            val len = data.size
            out.write((len ushr 24) and 0xFF)
            out.write((len ushr 16) and 0xFF)
            out.write((len ushr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(type.toByteArray(Charsets.ISO_8859_1))
            out.write(data)
            out.write(byteArrayOf(0, 0, 0, 0)) // dummy CRC
        }
        writeChunk("tEXt", chunkPayload)
        writeChunk("IEND", ByteArray(0))
        val extracted = AiChatLinkImporter.extractPngCharacterCardJson(out.toByteArray())
        assertEquals(cardJson, extracted)

        // Shell/Cloudflare JanitorAI page MUST NOT fabricate a fake bot named "Janitor"
        val shellHtml = """
            <html>
              <head><title>Janitor</title></head>
              <body>
                <nav>Sign up Log in Explore Characters Trending</nav>
                <main><p>Loading character card please wait enable javascript and cookies...</p></main>
              </body>
            </html>
        """.trimIndent()
        val rejectedShell = AiChatLinkImporter.parseHtmlToCharacter(
            shellHtml,
            "https://janitorai.com/characters/11111111-2222-3333-4444-555555555555_character-test"
        )
        assertNull(rejectedShell)

        // Intercepted fetch/XHR JSON payload + relative JanitorAI avatar filename extraction
        val capturedPayload = """
            {
              "id": "11111111-2222-3333-4444-555555555555",
              "name": "Nyx Valen",
              "description": "Cazarrecompensas ciberpunk en Neo-Veridia.",
              "personality": "Fría, calculadora pero leal.",
              "scenario": "Bar clandestino bajo la lluvia ácida.",
              "first_message": "*Nyx ajusta su visor.* «Llegas tarde, {{user}}.»",
              "example_dialogs": "{{user}}: ¿Cuánto falta?\n{{char}}: Cinco minutos.",
              "avatar": "nyx_valen_01.webp"
            }
        """.trimIndent()
        val capturedParsed = AiChatLinkImporter.parseCapturedPayloadsAndHtml(
            html = shellHtml,
            capturedPayloads = listOf(capturedPayload),
            pageUrl = "https://janitorai.com/characters/11111111-2222-3333-4444-555555555555_character-nyx-valen"
        )
        assertNotNull(capturedParsed)
        assertEquals("Nyx Valen", capturedParsed!!.character.name)
        assertEquals("Fría, calculadora pero leal.", capturedParsed.character.personality)
        assertEquals("Bar clandestino bajo la lluvia ácida.", capturedParsed.character.scenario)
        assertEquals("*Nyx ajusta su visor.* «Llegas tarde, {{user}}.»", capturedParsed.character.firstMessage)
        assertEquals("https://ella.janitorai.com/bot-avatars/nyx_valen_01.webp", capturedParsed.avatarUrl)
    }

    @Test
    fun promptInspectorControlsSectionsAndFitsLocalContextBudget() {
        val localModel = AiChatLocalModel(
            id = "local_qwen",
            displayName = "Qwen 2.5 1.5B",
            fileName = "qwen.litertlm",
            filePath = "/tmp/qwen.litertlm",
            contextTokens = 1280
        )
        val global = AiChatGlobalConfig(
            defaultProviderId = AI_CHAT_PROVIDER_ON_DEVICE_ID,
            defaultModelId = localModel.id,
            localModels = listOf(localModel),
            defaultGenerationParams = AiChatGenerationParams(maxOutputTokens = 1024),
            defaultMemoryConfig = AiChatMemoryConfig(contextWindowMessages = 20)
        )
        val hugeLore = "Lorebook secreto muy extenso con detalles de facciones y magia antigua. ".repeat(40)
        val hugeExamples = "{{user}}: Hola.\n{{char}}: Respuesta de ejemplo muy larga. ".repeat(35)
        val charCard = AiChatCharacter(
            id = "nyx",
            name = "Nyx",
            description = "Cazarrecompensas ciberpunk.",
            personality = "Directa y astuta.",
            scenario = "Callejón bajo neón.",
            exampleDialogues = hugeExamples,
            extraModelInstructions = hugeLore,
            firstMessage = "Saludo inicial largo. ".repeat(25)
        )
        val conv = AiChatConversation(
            id = "c_local",
            characterId = "nyx",
            title = "Local",
            messages = listOf(
                AiChatMessage(id = "g1", role = "assistant", content = charCard.firstMessage, isGreeting = true),
                AiChatMessage(id = "u1", role = "user", content = "Hola Nyx, ¿qué ves en el callejón?")
            )
        )
        val effective = AiChatPromptBuilder.resolveEffectiveConfig(global, charCard)

        // 1. With autoTrim enabled on a 1280-token local model, huge card must fit within budget cleanly
        val autoFit = AiChatPromptBuilder.inspectAndBuildRequest(
            character = charCard,
            conversation = conv,
            effective = effective,
            userName = "Sebas",
            promptControl = AiChatPromptControlConfig(autoTrimToModelContext = true),
            localModel = localModel
        )
        assertFalse(autoFit.exceedsLimit)
        assertTrue(autoFit.wasAutoTrimmed)
        assertTrue(autoFit.totalInputTokens <= autoFit.availableInputBudgetTokens!!)
        assertTrue(autoFit.builtPrompt.messages.last().content.contains("¿qué ves en el callejón?"))
        assertNotNull(autoFit.localTranscriptPreview)

        // 2. Disabling autoTrim exposes exact overflow so the user is warned transparently
        val manualOver = AiChatPromptBuilder.inspectAndBuildRequest(
            character = charCard,
            conversation = conv,
            effective = effective,
            userName = "Sebas",
            promptControl = AiChatPromptControlConfig(autoTrimToModelContext = false),
            localModel = localModel
        )
        assertTrue(manualOver.exceedsLimit)
        assertFalse(manualOver.wasAutoTrimmed)

        // 3. Disabling heavy sections + greeting manually brings prompt back inside local limit without auto-trim
        val manualLight = AiChatPromptBuilder.inspectAndBuildRequest(
            character = charCard,
            conversation = conv,
            effective = effective,
            userName = "Sebas",
            promptControl = AiChatPromptControlConfig(
                includeExampleDialogues = false,
                includeExtraModelInstructions = false,
                includeGreetingInHistory = false,
                autoTrimToModelContext = false
            ),
            localModel = localModel
        )
        assertFalse(manualLight.exceedsLimit)
        assertFalse(manualLight.builtPrompt.systemPrompt.contains("Lorebook secreto"))
        assertFalse(manualLight.builtPrompt.systemPrompt.contains("Respuesta de ejemplo"))
        assertEquals(1, manualLight.builtPrompt.messages.size)
    }
}
