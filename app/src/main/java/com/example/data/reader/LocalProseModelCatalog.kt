package com.example.data.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

enum class LocalProseSpeedTier(val labelEs: String) {
    MUY_RAPIDO("Muy rápido"),
    RAPIDO("Rápido"),
    EQUILIBRADO("Equilibrado"),
    MODERADO("Moderado")
}

enum class LocalProseQualityTier(val labelEs: String) {
    BASICA_MEJORADA("Prosa fluida"),
    BUENA("Buena prosa"),
    MUY_BUENA("Gran prosa"),
    ALTA("Máxima offline")
}

enum class LocalProseCompatibilityTier(val labelEs: String) {
    OPTIMO("Óptimo"),
    BUENO("Bueno"),
    AJUSTADO("Ajustado"),
    NO_RECOMENDADO("RAM justa")
}

/**
 * Specification for a single-file open-weights `.litertlm` language model that runs 100% locally
 * on Android via LiteRT-LM (CPU/GPU), pinned to an immutable Hugging Face commit revision with
 * verified byte size and SHA-256 checksum.
 *
 * Strictly excludes Gemini/Gemma/cloud models — only permissive open-weights models (Apache 2.0).
 */
data class LocalProseModelSpec(
    val id: String,
    val displayName: String,
    val shortName: String,
    val author: String,
    val license: String,
    val quantizationLabel: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val contextTokens: Int,
    val minRamMb: Long,
    val recommendedRamMb: Long,
    val recommendedChunkMaxChars: Int,
    val recommendedSegmentsPerChunk: Int,
    val maxContextExcerptChars: Int,
    val speedTier: LocalProseSpeedTier,
    val qualityTier: LocalProseQualityTier,
    val supportsCjk: Boolean,
    val disableThinking: Boolean,
    val prependNoThinkInSystem: Boolean = false,
    val isRecommendedDefault: Boolean = false,
    val languagesLabelEs: String,
    val summaryEs: String,
    val speedHintEs: String
) {
    val sizeMb: Double get() = sizeBytes.toDouble() / (1024.0 * 1024.0)
    val sizeGb: Double get() = sizeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
}

data class LocalProseDeviceSnapshot(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val freeDiskBytes: Long,
    val primaryAbi: String,
    val cpuCores: Int,
    val isThermalThrottled: Boolean
)

data class LocalProseDeviceRating(
    val tier: LocalProseCompatibilityTier,
    val hasEnoughDisk: Boolean,
    val hasEnoughRam: Boolean,
    val requiredDiskBytes: Long,
    val reasonEs: String
)

enum class LocalProseDownloadStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    VERIFYING,
    READY,
    ERROR
}

data class LocalProseDownloadState(
    val modelId: String,
    val status: LocalProseDownloadStatus = LocalProseDownloadStatus.NOT_INSTALLED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val hasPartialBytes: Boolean = false,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Curated catalog of verified, public (non-gated), open-weights `.litertlm` models compatible with
 * `com.google.ai.edge.litertlm:litertlm-android:0.16.1` (pinned to pre-0.18 immutable commits so
 * upstream metadata changes never break downloads, SHA-256 verification, or runtime loading).
 */
object LocalProseModelCatalog {

    const val NATIVE_MLKIT_ENGINE_ID = ""
    const val LOCAL_LLM_MODEL_PREFIX = "local_llm:"
    const val MLKIT_NATIVE_MODEL_TAG = "mlkit_native"

    /** Extra free-space margin kept when validating disk availability before downloading. */
    private const val DISK_SAFETY_MARGIN_BYTES = 256L * 1024L * 1024L

    val models: List<LocalProseModelSpec> = listOf(
        LocalProseModelSpec(
            id = "qwen3_0_6b_int4",
            displayName = "Qwen 3 0.6B (INT4 ligero)",
            shortName = "Qwen 3 0.6B",
            author = "Alibaba Qwen",
            license = "Apache 2.0",
            quantizationLabel = "INT4 · 329 MB",
            fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8414150f2e9dcc82449bcc9c5abc404b399a4d06/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            sizeBytes = 344_437_808L,
            sha256 = "e3e290109da4388d65a17510a0c66af91c8039f52d2c465868dbc43c09a776cf",
            contextTokens = 2048,
            minRamMb = 3500L,
            recommendedRamMb = 5500L,
            recommendedChunkMaxChars = 1350,
            recommendedSegmentsPerChunk = 7,
            maxContextExcerptChars = 280,
            speedTier = LocalProseSpeedTier.MUY_RAPIDO,
            qualityTier = LocalProseQualityTier.BASICA_MEJORADA,
            supportsCjk = true,
            disableThinking = true,
            languagesLabelEs = "Multilingüe (EN, ES, JA, ZH, KO, EU)",
            summaryEs = "Opción ultraligera para móviles de gama baja o media. Más natural que ML Kit en diálogos cortos sin ocupar espacio.",
            speedHintEs = "Muy ágil en GPU; ideal como primer respaldo rápido."
        ),
        LocalProseModelSpec(
            id = "qwen3_1_7b_int4",
            displayName = "Qwen 3 1.7B (INT4 equilibrado)",
            shortName = "Qwen 3 1.7B",
            author = "Alibaba Qwen",
            license = "Apache 2.0",
            quantizationLabel = "INT4 · 932 MB",
            fileName = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/73fbc3fe8271c162a603ee66f6e7ed25b6211195/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
            sizeBytes = 977_184_032L,
            sha256 = "2eeffef7b51bc3e1225ea69fe7aa5f417397934b56a5b6c20cc068d6fd2c918b",
            contextTokens = 2048,
            minRamMb = 4000L,
            recommendedRamMb = 6000L,
            recommendedChunkMaxChars = 1250,
            recommendedSegmentsPerChunk = 6,
            maxContextExcerptChars = 340,
            speedTier = LocalProseSpeedTier.RAPIDO,
            qualityTier = LocalProseQualityTier.BUENA,
            supportsCjk = true,
            disableThinking = true,
            isRecommendedDefault = true,
            languagesLabelEs = "Multilingüe (EN, ES, JA, ZH, KO, EU)",
            summaryEs = "Mejor equilibrio entre velocidad y calidad literaria. Cuantización INT4 por debajo de 1 GB, excelente para novelas y novelas ligeras.",
            speedHintEs = "Rápido con aceleración GPU OpenCL; fluido en CPU moderna."
        ),
        LocalProseModelSpec(
            id = "qwen2_5_1_5b_q8",
            displayName = "Qwen 2.5 1.5B Instruct (INT8)",
            shortName = "Qwen 2.5 1.5B",
            author = "Alibaba Qwen",
            license = "Apache 2.0",
            quantizationLabel = "INT8 · 1.49 GB",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/19edb84c69a0212f29a6ef17ba0d6f278b6a1614/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            sizeBytes = 1_597_931_520L,
            sha256 = "faa60663b333290c1496c499828b21d3e3254a788cacd8cce917ce0f761a2dc9",
            contextTokens = 2048,
            minRamMb = 5500L,
            recommendedRamMb = 8000L,
            recommendedChunkMaxChars = 1200,
            recommendedSegmentsPerChunk = 6,
            maxContextExcerptChars = 340,
            speedTier = LocalProseSpeedTier.EQUILIBRADO,
            qualityTier = LocalProseQualityTier.BUENA,
            supportsCjk = true,
            disableThinking = false,
            languagesLabelEs = "Multilingüe (EN, ES, JA, ZH, KO, EU)",
            summaryEs = "Modelo clásico sin modo de pensamiento interno, cuantizado en INT8 para conservar mejor matices, tono y vocabulario estable.",
            speedHintEs = "Estable en CPU y GPU; sin sobrecarga de razonamiento."
        ),
        LocalProseModelSpec(
            id = "smollm3_3b_int4",
            displayName = "SmolLM 3 3B (INT4 prosa)",
            shortName = "SmolLM 3 3B",
            author = "Hugging Face",
            license = "Apache 2.0",
            quantizationLabel = "INT4 · 1.86 GB",
            fileName = "SmolLM3-3B_q4_block32_ekv4096.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/SmolLM3-3B/resolve/f14a1ad45627c6f11f9db53aa241870ebe2efebd/SmolLM3-3B_q4_block32_ekv4096.litertlm",
            sizeBytes = 2_002_257_840L,
            sha256 = "2d989ddf434a25682e580eb45dcf65c2cbd6a57f76278b8f651a8cf195c2273e",
            contextTokens = 2048,
            minRamMb = 6000L,
            recommendedRamMb = 8000L,
            recommendedChunkMaxChars = 1050,
            recommendedSegmentsPerChunk = 5,
            maxContextExcerptChars = 360,
            speedTier = LocalProseSpeedTier.EQUILIBRADO,
            qualityTier = LocalProseQualityTier.MUY_BUENA,
            supportsCjk = false,
            disableThinking = true,
            prependNoThinkInSystem = true,
            languagesLabelEs = "Europeos (EN, ES, FR, DE, IT, PT)",
            summaryEs = "Prosa muy rica y natural para novelas en inglés, español y otros idiomas europeos. No está optimizado para japonés, chino ni coreano.",
            speedHintEs = "Buen ritmo con GPU en equipos de 6–8 GB RAM."
        ),
        LocalProseModelSpec(
            id = "qwen3_4b_int4",
            displayName = "Qwen 3 4B (INT4 alta calidad)",
            shortName = "Qwen 3 4B",
            author = "Alibaba Qwen",
            license = "Apache 2.0",
            quantizationLabel = "INT4 · 2.48 GB",
            fileName = "qwen3_4b_mixed_int4.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-4B/resolve/84cc5a35c9c65cd18fcd65bb1f3a7d77a4acfe6e/qwen3_4b_mixed_int4.litertlm",
            sizeBytes = 2_659_057_664L,
            sha256 = "f0794bc77efeaaf4f7af815f04c483b19b8f2ae4a102cef1b7b760a25848a18e",
            contextTokens = 2048,
            minRamMb = 7600L,
            recommendedRamMb = 11500L,
            recommendedChunkMaxChars = 950,
            recommendedSegmentsPerChunk = 5,
            maxContextExcerptChars = 360,
            speedTier = LocalProseSpeedTier.MODERADO,
            qualityTier = LocalProseQualityTier.ALTA,
            supportsCjk = true,
            disableThinking = true,
            languagesLabelEs = "Multilingüe (EN, ES, JA, ZH, KO, EU)",
            summaryEs = "Máxima fidelidad narrativa, diálogos y traducciones desde japonés/chino/inglés sin internet. Pensado para móviles potentes de 8–12 GB RAM.",
            speedHintEs = "Más lento que 1.7B, pero conserva mejor el estilo literario."
        )
    )

    fun findById(id: String?): LocalProseModelSpec? {
        val clean = id?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return models.firstOrNull { it.id == clean }
    }

    fun isSafeModelId(id: String): Boolean {
        if (id.isBlank() || id.length > 64) return false
        return id.all { it.isLetterOrDigit() || it == '_' || it == '-' }
    }

    fun isSafeFileName(name: String): Boolean {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) return false
        return name.endsWith(".litertlm", ignoreCase = true)
    }

    fun toModelTag(specId: String): String =
        if (specId.isBlank()) MLKIT_NATIVE_MODEL_TAG else "$LOCAL_LLM_MODEL_PREFIX${specId.trim()}"

    fun parseModelTag(tag: String?): String? {
        val clean = tag?.trim().orEmpty()
        if (!clean.startsWith(LOCAL_LLM_MODEL_PREFIX)) return null
        return clean.removePrefix(LOCAL_LLM_MODEL_PREFIX).trim().takeIf { it.isNotEmpty() }
    }

    fun isCjkLanguageCode(code: String?): Boolean {
        val c = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return c.startsWith("ja") || c.startsWith("zh") || c.startsWith("ko") || c == "jp" || c == "kr"
    }

    fun evaluateForDevice(
        spec: LocalProseModelSpec,
        device: LocalProseDeviceSnapshot,
        alreadyInstalled: Boolean = false
    ): LocalProseDeviceRating {
        val requiredDisk = if (alreadyInstalled) 0L else spec.sizeBytes + DISK_SAFETY_MARGIN_BYTES
        val hasDisk = alreadyInstalled || device.freeDiskBytes >= requiredDisk
        val isArm64 = device.primaryAbi.contains("arm64", ignoreCase = true)
        val hasRam = device.totalRamMb >= spec.minRamMb

        val tier = when {
            !isArm64 -> LocalProseCompatibilityTier.NO_RECOMENDADO
            device.totalRamMb < spec.minRamMb - 600L -> LocalProseCompatibilityTier.NO_RECOMENDADO
            device.totalRamMb >= spec.recommendedRamMb -> LocalProseCompatibilityTier.OPTIMO
            device.totalRamMb >= spec.minRamMb -> LocalProseCompatibilityTier.BUENO
            else -> LocalProseCompatibilityTier.AJUSTADO
        }

        val ramGbStr = formatRamGb(device.totalRamMb)
        val minRamGbStr = formatRamGb(spec.minRamMb)
        val reason = buildString {
            when (tier) {
                LocalProseCompatibilityTier.OPTIMO ->
                    append("Tu equipo ($ramGbStr RAM) tiene margen holgado para este modelo.")
                LocalProseCompatibilityTier.BUENO ->
                    append("Compatible con tu equipo ($ramGbStr RAM). Cierra apps pesadas para mantener buen ritmo.")
                LocalProseCompatibilityTier.AJUSTADO ->
                    append("RAM ajustada ($ramGbStr frente a $minRamGbStr sugeridos). Puede ir más lento o requerir CPU.")
                LocalProseCompatibilityTier.NO_RECOMENDADO ->
                    if (!isArm64) append("Requiere arquitectura arm64-v8a.")
                    else append("Poca RAM ($ramGbStr frente a $minRamGbStr mínimos). Riesgo de cierre por memoria.")
            }
            if (!hasDisk) {
                append(" Faltan ${formatSizeEs((requiredDisk - device.freeDiskBytes).coerceAtLeast(1L))} libres.")
            }
        }

        return LocalProseDeviceRating(
            tier = tier,
            hasEnoughDisk = hasDisk,
            hasEnoughRam = hasRam,
            requiredDiskBytes = requiredDisk,
            reasonEs = reason
        )
    }

    /**
     * Picks the best ready model for automatic fallback when the native ML Kit engine fails
     * or lacks a language pack. Avoids non-CJK models when translating from Japanese/Chinese/Korean.
     */
    fun pickBestFallbackModel(
        readyModelIds: Set<String>,
        sourceLang: String,
        targetLang: String,
        excludeModelId: String? = null
    ): LocalProseModelSpec? {
        if (readyModelIds.isEmpty()) return null
        val needsCjk = isCjkLanguageCode(sourceLang) || isCjkLanguageCode(targetLang)
        val candidates = models.filter {
            it.id in readyModelIds && it.id != excludeModelId
        }
        if (candidates.isEmpty()) return null
        val languageFiltered = if (needsCjk) candidates.filter { it.supportsCjk } else candidates
        val pool = languageFiltered.ifEmpty { candidates }
        // Prefer balanced default (Qwen3 1.7B) > Qwen2.5 1.5B > SmolLM3 3B > Qwen3 0.6B > Qwen3 4B
        val priority = listOf(
            "qwen3_1_7b_int4",
            "qwen2_5_1_5b_q8",
            "smollm3_3b_int4",
            "qwen3_0_6b_int4",
            "qwen3_4b_int4"
        )
        return pool.minByOrNull { spec ->
            val idx = priority.indexOf(spec.id)
            if (idx >= 0) idx else Int.MAX_VALUE
        }
    }

    /**
     * Returns an optimal thread count for ARM big.LITTLE CPUs. Using every single core (including
     * slow efficiency cores) causes memory-bandwidth contention and stalls LLM token decode.
     */
    fun optimalCpuThreads(availableCores: Int): Int {
        return when {
            availableCores <= 2 -> 2
            availableCores <= 4 -> 3
            availableCores <= 6 -> 4
            availableCores <= 8 -> 4
            else -> 6
        }
    }

    fun recommendedMangaBlocksPerChunk(spec: LocalProseModelSpec): Int {
        return if (spec.contextTokens >= 2048) {
            (spec.recommendedSegmentsPerChunk * 2).coerceIn(12, 18)
        } else {
            10
        }
    }

    fun formatSizeEs(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L * 1024L) {
            return String.format(Locale.US, "%.0f KB", safe / 1024.0)
        }
        val mb = safe / (1024.0 * 1024.0)
        if (mb < 1024.0) {
            return String.format(Locale.US, "%.0f MB", mb)
        }
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatRamGb(ramMb: Long): String {
        val gb = (ramMb / 1024.0).coerceAtLeast(1.0)
        return if (gb >= 9.5) String.format(Locale.US, "%.0f GB", gb)
        else String.format(Locale.US, "%.1f GB", gb)
    }

    fun formatSpeedEs(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        val mb = bytesPerSec / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB/s", mb)
        else String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
    }
}

/**
 * Pure-JVM prompt builder and response parser for compact, high-speed on-device literary translation.
 *
 * Uses lightweight `<<<1>>>` numeric block tags instead of verbose JSON so small 0.6B–4B models
 * spend ~15–20% fewer decode tokens and never break syntax on Spanish dialogue quotes (`«»`, `""`, `—`).
 * Includes tolerant fallbacks for `<<1>>`, `[1]`, JSON arrays, and single-segment plain replies.
 */
object LocalProsePromptCodec {

    private val THINK_BLOCK_REGEX = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
    private val UNCLOSED_THINK_REGEX = Regex("""<think>[\s\S]*$""", RegexOption.IGNORE_CASE)
    private val CODE_FENCE_REGEX = Regex("""^```[a-zA-Z0-9_-]*\s*\n?([\s\S]*?)\n?```$""")
    private val PRIMARY_TAG_REGEX = Regex("""<<<\s*(\d+)\s*>>>""")
    private val ALT_ANGLE_TAG_REGEX = Regex("""(?m)^\s*<<\s*(\d+)\s*>>\s*""")
    private val ALT_BRACKET_TAG_REGEX = Regex("""(?m)^\s*\[{1,2}\s*(\d+)\s*\]{1,2}\s*""")
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    data class BuiltPrompt(
        val systemPrompt: String,
        val userPrompt: String,
        val maxOutputTokens: Int
    )

    fun buildPrompt(
        sourceLangLabel: String,
        targetLangLabel: String,
        segments: List<Pair<String, String>>,
        contextWindow: BookTranslationContext?,
        preserveInlineMarkers: Boolean,
        maxContextExcerptChars: Int,
        prependNoThinkInSystem: Boolean = false,
        maxModelContextTokens: Int = 2048,
        isMangaMode: Boolean = false,
        linkedContinuationPairs: List<Pair<Int, Int>> = emptyList()
    ): BuiltPrompt {
        val hasInlineMarkers = !isMangaMode && preserveInlineMarkers && segments.any { (_, txt) -> txt.contains("[[") }
        val isAutoSource = sourceLangLabel.isBlank() || sourceLangLabel.equals("Auto", ignoreCase = true) ||
            sourceLangLabel.equals("Detección automática", ignoreCase = true)
        val medium = if (isMangaMode) "manga and comic dialogue blocks" else "literary book passage"
        val langDirective = if (isAutoSource) {
            "Translate the $medium into natural, idiomatic $targetLangLabel (detect the source language automatically)."
        } else {
            "Translate the $medium from $sourceLangLabel into natural, idiomatic $targetLangLabel."
        }

        val system = buildString {
            if (prependNoThinkInSystem) append("/no_think\n")
            if (isMangaMode) {
                append("You are an expert manga, webtoon, and comic translator. ")
                append(langDirective)
                append("\nRules:\n")
                append("- Read ALL numbered blocks together first as one continuous scene/dialogue.\n")
                append("- Adjacent or linked blocks may be two halves of one split speech bubble or sentence; keep their grammar, pronouns, gender, tense, and tone coherent.\n")
                append("- Keep translations natural, expressive, and concise so they fit speech bubbles. Briefly adapt short sound effects.\n")
                append("- Do not merge or skip block markers. Do not add notes or explanations.\n")
            } else {
                append("You are an expert literary translator. ")
                append(langDirective)
                append("\nRules:\n")
                append("- Preserve narrative tone, emotion, dialogue style, character gender, and proper names.\n")
                append("- Write smooth, natural prose; avoid stiff word-for-word translation.\n")
                append("- Do not summarize, omit, censor, or invent sentences. Do not add notes or explanations.\n")
            }
            if (hasInlineMarkers) {
                append("- Keep inline formatting tags like [[i]], [[/i]], [[b]], [[/b]], [[br]] verbatim around the matching words.\n")
            }
            if (segments.size == 1) {
                append("- Output ONLY the translated text prefixed with <<<1>>>.")
            } else {
                append("- Output ONLY the translated blocks in exact order, each starting with its marker <<<1>>>, <<<2>>>, ... matching the input markers.")
            }
        }

        val user = buildString {
            val ctx = contextWindow
            if (ctx != null && !ctx.isEmpty) {
                if (ctx.glossary.isNotEmpty()) {
                    append("Glossary (keep consistent, DO NOT translate this section):\n")
                    ctx.glossary.entries.take(12).forEach { (k, v) ->
                        append("- ").append(k.trim()).append(" => ").append(v.trim()).append('\n')
                    }
                }
                val excerpt = ctx.previousContextExcerpt.trim().takeLast(maxContextExcerptChars.coerceIn(120, 600))
                if (excerpt.isNotEmpty()) {
                    append("Previous context (reference only, DO NOT repeat or translate):\n")
                    append(excerpt).append("\n\n")
                }
            }
            if (isMangaMode && linkedContinuationPairs.isNotEmpty()) {
                val validPairs = linkedContinuationPairs.filter { (curr, prev) ->
                    curr in 1..segments.size && prev in 1..segments.size && curr != prev
                }.take(10)
                if (validPairs.isNotEmpty()) {
                    append("Linked split-bubble pairs (same sentence/thought): ")
                    append(validPairs.joinToString(", ") { (curr, prev) -> "<<<$curr>>> continues <<<$prev>>>" })
                    append(".\n\n")
                }
            }
            append("Translate the following:\n")
            segments.forEachIndexed { idx, (_, text) ->
                if (idx > 0) append('\n')
                append("<<<").append(idx + 1).append(">>>\n")
                append(text.trim())
            }
        }

        val totalSourceChars = segments.sumOf { (_, txt) ->
            var score = 0
            for (ch in txt) {
                val c = ch.code
                val isCjk = c in 0x3040..0x30FF || c in 0x31F0..0x31FF ||
                    c in 0x4E00..0x9FFF || c in 0x3400..0x4DBF ||
                    c in 0xAC00..0xD7AF || c in 0x1100..0x11FF || c in 0xFF66..0xFF9F
                score += if (isCjk) 2 else 1
            }
            score
        }
        val maxOutputTokens = computeMaxOutputTokens(
            sourceChars = totalSourceChars,
            segmentCount = segments.size,
            promptChars = system.length + user.length,
            maxModelContextTokens = maxModelContextTokens
        )

        return BuiltPrompt(
            systemPrompt = system,
            userPrompt = user,
            maxOutputTokens = maxOutputTokens
        )
    }

    /**
     * Bounds output tokens tightly to prevent small quantized models from looping/rambling
     * while leaving generous headroom for Spanish expansion (often 15–30% longer than English
     * and ~2–3x more tokens than compact CJK characters).
     */
    fun computeMaxOutputTokens(
        sourceChars: Int,
        segmentCount: Int,
        promptChars: Int,
        maxModelContextTokens: Int = 2048
    ): Int {
        val estimatedOutput = (sourceChars * 0.72).toInt() + (segmentCount * 10) + 128
        val estimatedPromptTokens = (promptChars / 3.0).toInt() + 96
        val remainingBudget = (maxModelContextTokens - estimatedPromptTokens).coerceAtLeast(160)
        return estimatedOutput.coerceIn(160, minOf(1280, remainingBudget))
    }

    fun stripThinkingBlocks(raw: String): String {
        var cleaned = raw.trim()
        cleaned = THINK_BLOCK_REGEX.replace(cleaned, "")
        cleaned = UNCLOSED_THINK_REGEX.replace(cleaned, "")
        cleaned = cleaned.trim()
        val fenceMatch = CODE_FENCE_REGEX.matchEntire(cleaned)
        if (fenceMatch != null) {
            cleaned = fenceMatch.groupValues[1].trim()
        }
        return cleaned
    }

    /**
     * Parses model output back into `segmentId -> translatedText`.
     * Returns only segments with non-blank decoded text; callers should treat `result.size < segments.size`
     * as a partial response so missing items can be retried/bisected individually.
     */
    fun parseResponse(
        rawOutput: String,
        segments: List<Pair<String, String>>
    ): Map<String, String> {
        if (segments.isEmpty()) return emptyMap()
        val cleaned = stripThinkingBlocks(rawOutput)
        if (cleaned.isEmpty()) return emptyMap()

        // 1. Primary strict `<<<k>>>` markers
        parseByRegex(cleaned, PRIMARY_TAG_REGEX, segments)?.let { if (it.isNotEmpty()) return it }

        // 2. Alternate `<<k>>` markers
        parseByRegex(cleaned, ALT_ANGLE_TAG_REGEX, segments)?.let { if (it.isNotEmpty()) return it }

        // 3. Alternate `[k]` / `[[k]]` at start of line
        parseByRegex(cleaned, ALT_BRACKET_TAG_REGEX, segments)?.let { if (it.isNotEmpty()) return it }

        // 4. JSON fallback (`{"translations":[{"id":...,"text":...}]}` or array of strings)
        parseJsonFallback(cleaned, segments)?.let { if (it.isNotEmpty()) return it }

        // 5. Single-segment direct text fallback
        if (segments.size == 1) {
            val stripped = cleaned
                .removePrefix("<<<1>>>")
                .removePrefix("<<1>>")
                .removePrefix("[1]")
                .trim()
            if (stripped.isNotEmpty()) {
                return linkedMapOf(segments[0].first to stripped)
            }
        }

        // 6. Paragraph-split fallback ONLY when exact double-newline count matches segment count
        val paragraphs = cleaned.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.size == segments.size) {
            val out = LinkedHashMap<String, String>(segments.size)
            segments.forEachIndexed { idx, (id, _) -> out[id] = paragraphs[idx] }
            return out
        }

        return emptyMap()
    }

    private fun parseByRegex(
        text: String,
        regex: Regex,
        segments: List<Pair<String, String>>
    ): Map<String, String>? {
        val matches = regex.findAll(text).toList()
        if (matches.isEmpty()) return null
        val out = LinkedHashMap<String, String>(segments.size)
        for (i in matches.indices) {
            val m = matches[i]
            val oneBased = m.groupValues[1].toIntOrNull() ?: continue
            val idx = oneBased - 1
            if (idx !in segments.indices) continue
            val start = m.range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
            if (end <= start) continue
            val body = text.substring(start, end).trim()
            if (body.isNotEmpty()) {
                out[segments[idx].first] = body
            }
        }
        return out
    }

    private fun parseJsonFallback(
        text: String,
        segments: List<Pair<String, String>>
    ): Map<String, String>? {
        if (!text.startsWith("{") && !text.startsWith("[")) return null
        return runCatching {
            val element = jsonParser.parseToJsonElement(text)
            val arr: JsonArray? = when (element) {
                is JsonArray -> element
                is JsonObject -> (element["translations"] ?: element["items"]) as? JsonArray
                else -> null
            }
            if (arr == null) return@runCatching null
            val validIds = segments.map { it.first }.toSet()
            val out = LinkedHashMap<String, String>(segments.size)
            arr.forEachIndexed { idx, item ->
                if (item is JsonObject) {
                    val rawId = item["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val body = (item["text"] ?: item["translation"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (body.isEmpty()) return@forEachIndexed
                    val targetId = when {
                        rawId in validIds -> rawId
                        rawId.toIntOrNull()?.let { it - 1 in segments.indices } == true ->
                            segments[rawId.toInt() - 1].first
                        idx in segments.indices -> segments[idx].first
                        else -> null
                    }
                    if (targetId != null) out[targetId] = body
                } else {
                    val body = item.jsonPrimitive.contentOrNull?.trim().orEmpty()
                    if (body.isNotEmpty() && idx in segments.indices) {
                        out[segments[idx].first] = body
                    }
                }
            }
            out
        }.getOrNull()
    }
}
