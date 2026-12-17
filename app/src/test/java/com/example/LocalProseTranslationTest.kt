package com.example

import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.GEMINI_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.reader.BookTranslationCache
import com.example.data.reader.BookTranslationContext
import com.example.data.reader.LocalProseCompatibilityTier
import com.example.data.reader.LocalProseDeviceSnapshot
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProsePromptCodec
import com.example.data.reader.UnifiedTranslationClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LocalProseTranslationTest {

    @Test
    fun catalogContainsOnlyOpenNonGeminiModelsWithPinnedHttpsUrlsAndSha256() {
        val models = LocalProseModelCatalog.models
        assertTrue("Expected at least 4 downloadable prose models", models.size >= 4)
        val ids = models.map { it.id }
        assertEquals("Model IDs must be unique", ids.size, ids.toSet().size)

        val shaRegex = Regex("^[0-9a-f]{64}$")
        val pinnedHfRegex = Regex("""^https://huggingface\.co/[^/]+/[^/]+/resolve/[0-9a-f]{40}/.+\.litertlm$""")

        for (spec in models) {
            val lower = "${spec.id} ${spec.displayName} ${spec.author} ${spec.downloadUrl}".lowercase(Locale.ROOT)
            assertFalse("Catalog must exclude Gemini: ${spec.id}", lower.contains("gemini"))
            assertFalse("Catalog must exclude Gemma: ${spec.id}", lower.contains("gemma"))
            assertTrue("Safe ID required: ${spec.id}", LocalProseModelCatalog.isSafeModelId(spec.id))
            assertTrue("Safe filename required: ${spec.fileName}", LocalProseModelCatalog.isSafeFileName(spec.fileName))
            assertTrue("Pinned 40-char HF URL required: ${spec.downloadUrl}", pinnedHfRegex.matches(spec.downloadUrl))
            assertTrue("Valid 64-char SHA-256 required: ${spec.sha256}", shaRegex.matches(spec.sha256))
            assertTrue("Positive size required: ${spec.id}", spec.sizeBytes > 100L * 1024L * 1024L)
            assertTrue("Chunk chars within BookChapterTranslator bounds", spec.recommendedChunkMaxChars in 700..2500)
            assertTrue("Chunk segments reasonable", spec.recommendedSegmentsPerChunk in 2..12)
        }

        // At least one recommended default model under 1 GiB
        val rec = models.firstOrNull { it.isRecommendedDefault }
        assertNotNull(rec)
        assertTrue(rec!!.sizeBytes < 1024L * 1024L * 1024L)
    }

    @Test
    fun pathSafetyRejectsTraversal() {
        assertFalse(LocalProseModelCatalog.isSafeModelId("../evil"))
        assertFalse(LocalProseModelCatalog.isSafeModelId("a/b"))
        assertFalse(LocalProseModelCatalog.isSafeModelId(""))
        assertFalse(LocalProseModelCatalog.isSafeFileName("../model.litertlm"))
        assertFalse(LocalProseModelCatalog.isSafeFileName("sub/model.litertlm"))
        assertFalse(LocalProseModelCatalog.isSafeFileName("model.bin"))
        assertTrue(LocalProseModelCatalog.isSafeFileName("Qwen3-1.7B.litertlm"))
    }

    @Test
    fun deviceCompatibilityTiersScaleWithRamAndDisk() {
        val small = LocalProseModelCatalog.findById("qwen3_0_6b_int4")!!
        val large = LocalProseModelCatalog.findById("qwen3_4b_int4")!!

        val phone4gb = LocalProseDeviceSnapshot(
            totalRamMb = 4096L,
            availableRamMb = 1600L,
            freeDiskBytes = 10L * 1024L * 1024L * 1024L,
            primaryAbi = "arm64-v8a",
            cpuCores = 8,
            isThermalThrottled = false
        )
        assertEquals(LocalProseCompatibilityTier.BUENO, LocalProseModelCatalog.evaluateForDevice(small, phone4gb).tier)
        assertEquals(LocalProseCompatibilityTier.NO_RECOMENDADO, LocalProseModelCatalog.evaluateForDevice(large, phone4gb).tier)

        val phone12gb = phone4gb.copy(totalRamMb = 12_288L, availableRamMb = 6000L)
        assertEquals(LocalProseCompatibilityTier.OPTIMO, LocalProseModelCatalog.evaluateForDevice(small, phone12gb).tier)
        assertEquals(LocalProseCompatibilityTier.OPTIMO, LocalProseModelCatalog.evaluateForDevice(large, phone12gb).tier)

        val lowDisk = phone12gb.copy(freeDiskBytes = 100L * 1024L * 1024L)
        assertFalse(LocalProseModelCatalog.evaluateForDevice(large, lowDisk, alreadyInstalled = false).hasEnoughDisk)
        assertTrue(LocalProseModelCatalog.evaluateForDevice(large, lowDisk, alreadyInstalled = true).hasEnoughDisk)

        val nonArm64 = phone12gb.copy(primaryAbi = "armeabi-v7a")
        assertEquals(LocalProseCompatibilityTier.NO_RECOMENDADO, LocalProseModelCatalog.evaluateForDevice(small, nonArm64).tier)
    }

    @Test
    fun fallbackSelectionAvoidsNonCjkModelForJapanese() {
        val ready = setOf("smollm3_3b_int4", "qwen3_0_6b_int4")
        val jaPick = LocalProseModelCatalog.pickBestFallbackModel(ready, sourceLang = "ja", targetLang = "es")
        assertEquals("qwen3_0_6b_int4", jaPick?.id)

        val enPick = LocalProseModelCatalog.pickBestFallbackModel(ready, sourceLang = "en", targetLang = "es")
        assertEquals("smollm3_3b_int4", enPick?.id)

        val allReady = LocalProseModelCatalog.models.map { it.id }.toSet()
        assertEquals("qwen3_1_7b_int4", LocalProseModelCatalog.pickBestFallbackModel(allReady, "en", "es")?.id)
        assertNotEquals(
            "qwen3_1_7b_int4",
            LocalProseModelCatalog.pickBestFallbackModel(allReady, "en", "es", excludeModelId = "qwen3_1_7b_int4")?.id
        )
        assertNull(LocalProseModelCatalog.pickBestFallbackModel(emptySet(), "en", "es"))
    }

    @Test
    fun promptCodecBuildsCompactPromptWithContextAndStripsThinking() {
        val segments = listOf(
            "seg_0" to "«Don't stop now,» Akira whispered.",
            "seg_1" to "She stepped into the [[i]]quiet[[/i]] rain."
        )
        val built = LocalProsePromptCodec.buildPrompt(
            sourceLangLabel = "Inglés",
            targetLangLabel = "Español",
            segments = segments,
            contextWindow = BookTranslationContext(
                previousContextExcerpt = "The hallway was dark and cold.",
                glossary = mapOf("Akira" to "Akira", "Moon Guild" to "Gremio Lunar")
            ),
            preserveInlineMarkers = true,
            maxContextExcerptChars = 240,
            prependNoThinkInSystem = true,
            maxModelContextTokens = 2048
        )
        assertTrue(built.systemPrompt.startsWith("/no_think"))
        assertTrue(built.systemPrompt.contains("[[i]]"))
        assertTrue(built.userPrompt.contains("Gremio Lunar"))
        assertTrue(built.userPrompt.contains("<<<1>>>"))
        assertTrue(built.userPrompt.contains("<<<2>>>"))
        assertTrue(built.maxOutputTokens in 160..1280)

        // Plain prompt omits inline marker instruction to save prompt tokens
        val plain = LocalProsePromptCodec.buildPrompt(
            sourceLangLabel = "Auto",
            targetLangLabel = "Español",
            segments = listOf("seg_0" to "Hello world."),
            contextWindow = null,
            preserveInlineMarkers = true,
            maxContextExcerptChars = 240
        )
        assertFalse(plain.systemPrompt.contains("[[i]]"))
        assertTrue(plain.systemPrompt.contains("automatically"))
    }

    @Test
    fun promptCodecParsesPrimaryAlternateJsonPartialAndSingleResponses() {
        val segments = listOf("p_0" to "First", "p_1" to "Second", "p_2" to "Third")

        // Primary <<<k>>> wrapped in <think> + code fence
        val primaryRaw = """
            <think>translating carefully...</think>
            ```text
            <<<1>>>
            —No te detengas ahora —susurró Akira.
            <<<2>>>
            Salió a la lluvia [[i]]silenciosa[[/i]].
            <<<3>>>
            «Todo saldrá bien», pensó.
            ```
        """.trimIndent()
        val parsedPrimary = LocalProsePromptCodec.parseResponse(primaryRaw, segments)
        assertEquals(3, parsedPrimary.size)
        assertEquals("—No te detengas ahora —susurró Akira.", parsedPrimary["p_0"])
        assertEquals("Salió a la lluvia [[i]]silenciosa[[/i]].", parsedPrimary["p_1"])
        assertEquals("«Todo saldrá bien», pensó.", parsedPrimary["p_2"])

        // Alternate [k] format with missing 3rd item (partial detection)
        val partialRaw = "[1] Primero.\n[2] Segundo."
        val parsedPartial = LocalProsePromptCodec.parseResponse(partialRaw, segments)
        assertEquals(2, parsedPartial.size)
        assertEquals("Primero.", parsedPartial["p_0"])
        assertEquals("Segundo.", parsedPartial["p_1"])
        assertFalse(parsedPartial.containsKey("p_2"))

        // JSON fallback
        val jsonRaw = """{"translations":[{"id":"1","text":"Uno"},{"id":"p_1","text":"Dos"},{"id":"3","text":"Tres"}]}"""
        val parsedJson = LocalProsePromptCodec.parseResponse(jsonRaw, segments)
        assertEquals(mapOf("p_0" to "Uno", "p_1" to "Dos", "p_2" to "Tres"), parsedJson)

        // Single-segment untagged fallback
        val single = listOf("only" to "Goodbye.")
        assertEquals(mapOf("only" to "Adiós."), LocalProsePromptCodec.parseResponse("Adiós.", single))

        // Unclosed <think> block never leaks reasoning as translation
        assertTrue(LocalProsePromptCodec.parseResponse("<think>still reasoning without closing", single).isEmpty())
    }

    @Test
    fun cacheKeysStayIsolatedAcrossOfflineEnginesAndGemini() {
        val localProfile = DEFAULT_TRANSLATION_PROVIDERS.first { it.id == MLKIT_OFFLINE_PROVIDER_ID }
        val geminiProfile = DEFAULT_TRANSLATION_PROVIDERS.first { it.id == GEMINI_BUILTIN_PROVIDER_ID }

        val mlKitTag = UnifiedTranslationClient.effectiveModelId(localProfile, "")
        val qwen17Tag = UnifiedTranslationClient.effectiveModelId(localProfile, "local_llm:qwen3_1_7b_int4")
        val qwen4Tag = UnifiedTranslationClient.effectiveModelId(localProfile, "local_llm:qwen3_4b_int4")
        val ignoredCloudOverride = UnifiedTranslationClient.effectiveModelId(localProfile, "gemini-2.5-flash")
        val geminiTag = UnifiedTranslationClient.effectiveModelId(geminiProfile, "")

        assertEquals(LocalProseModelCatalog.MLKIT_NATIVE_MODEL_TAG, mlKitTag)
        assertEquals(LocalProseModelCatalog.MLKIT_NATIVE_MODEL_TAG, ignoredCloudOverride)
        assertEquals("local_llm:qwen3_1_7b_int4", qwen17Tag)
        assertEquals("local_llm:qwen3_4b_int4", qwen4Tag)

        val keys = setOf(
            BookTranslationCache.buildEngineKey(localProfile, mlKitTag),
            BookTranslationCache.buildEngineKey(localProfile, qwen17Tag),
            BookTranslationCache.buildEngineKey(localProfile, qwen4Tag),
            BookTranslationCache.buildEngineKey(geminiProfile, geminiTag)
        )
        assertEquals("Every offline & cloud engine must have a distinct cache key", 4, keys.size)
    }

    @Test
    fun cpuThreadCountAvoidsOverSubscribingBigLittleCores() {
        assertEquals(2, LocalProseModelCatalog.optimalCpuThreads(2))
        assertEquals(3, LocalProseModelCatalog.optimalCpuThreads(4))
        assertEquals(4, LocalProseModelCatalog.optimalCpuThreads(8))
        assertEquals(6, LocalProseModelCatalog.optimalCpuThreads(12))
    }
}
