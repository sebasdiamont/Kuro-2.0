package com.example.data.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.parser.FileParserService
import com.example.data.parser.ReaderDocumentSession
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class MangaOcrScript(val id: String, val labelEs: String) {
    JAPANESE("ja", "Japonés"),
    KOREAN("ko", "Coreano"),
    CHINESE("zh", "Chino"),
    LATIN("latin", "Latino (EN/ES/PT/FR/DE...)")
}

enum class MangaTextRegionType(val labelEs: String) {
    DIALOGUE_BUBBLE("Diálogo"),
    NARRATION_BOX("Narración"),
    SMALL_DIALOGUE("Diálogo pequeño"),
    VERTICAL_TEXT("Texto vertical"),
    CURVED_TEXT("Texto curvado"),
    SFX_ONOMATOPOEIA("Onomatopeya"),
    OUTSIDE_BUBBLE("Texto libre")
}

enum class MangaBubbleMergeMode(
    val id: String,
    val labelEs: String,
    val summaryEs: String
) {
    WIDE(
        id = "wide",
        labelEs = "Unir más",
        summaryEs = "Junta líneas y burbujas cercanas con mayor tolerancia para evitar frases partidas."
    ),
    BALANCED(
        id = "balanced",
        labelEs = "Equilibrado",
        summaryEs = "Recomendado: une frases dentro de cada burbuja respetando bordes y separaciones."
    ),
    STRICT(
        id = "strict",
        labelEs = "Estricto",
        summaryEs = "Mantiene separadas burbujas muy pegadas en páginas con diálogos densos."
    );

    companion object {
        fun fromSetting(modeId: String?, strictLegacy: Boolean = true): MangaBubbleMergeMode {
            return when (modeId?.trim()?.lowercase(Locale.ROOT)) {
                "wide" -> WIDE
                "strict" -> STRICT
                "balanced" -> BALANCED
                else -> if (strictLegacy) BALANCED else WIDE
            }
        }
    }
}

enum class MangaTranslationStage(val labelEs: String) {
    IDLE("En espera"),
    ANALYZING_PAGE("Analizando página"),
    HANDLING_INCOMPATIBLE_IMAGE("Procesando imagen grande o compleja"),
    DETECTING_TEXT_REGIONS("Detectando regiones de texto"),
    SEPARATING_DIALOGUES("Separando diálogos"),
    SENDING_TEXTS("Enviando textos para traducción"),
    RECEIVING_TRANSLATIONS("Recibiendo traducciones"),
    RETRYING_TASK("Reintentando tarea"),
    APPLYING_TRANSLATIONS("Aplicando traducciones a la página")
}

enum class MangaProgressUiVisibility {
    EXPANDED_MODAL,
    COMPACT_TOP_BAR,
    HIDDEN_INDICATOR,
    CANCELLED_SUMMARY
}

data class MangaTranslationLanguageOption(
    val code: String,
    val labelEs: String,
    val scriptHint: MangaOcrScript,
    val isCommonMangaLanguage: Boolean = false
)

enum class PageTranslationStatus {
    PENDING,
    PROCESSING,
    DONE,
    ERROR,
    SKIPPED
}

data class TranslatedTextBlockOverlay(
    val id: String,
    val originalText: String,
    val translatedText: String,
    val detectedLanguageCode: String,
    val normLeft: Float,
    val normTop: Float,
    val normRight: Float,
    val normBottom: Float,
    val rotationDeg: Float = 0f,
    val isVerticalRegion: Boolean = false,
    val isDarkBackground: Boolean = false,
    val regionType: MangaTextRegionType = MangaTextRegionType.DIALOGUE_BUBBLE,
    val cleanLeft: Float = normLeft,
    val cleanTop: Float = normTop,
    val cleanRight: Float = normRight,
    val cleanBottom: Float = normBottom,
    val backgroundColorHex: String? = null,
    val isManuallyEdited: Boolean = false
)

data class PageTranslationResult(
    val pageNumber: Int,
    val status: PageTranslationStatus,
    val blocks: List<TranslatedTextBlockOverlay> = emptyList(),
    val detectedLanguageCode: String? = null,
    val errorMessage: String? = null,
    val fromCache: Boolean = false,
    val providerLabel: String = "gemini"
)

data class ChapterTranslationProgress(
    val chapterKey: String = "",
    val chapterTitle: String = "",
    val totalPages: Int = 0,
    val pendingPages: Int = 0,
    val processingPages: Int = 0,
    val completedPages: Int = 0,
    val errorPages: Int = 0,
    val skippedPages: Int = 0,
    val analyzedPages: Int = 0,
    val detectedBlocksCount: Int = 0,
    val translatedBlocksCount: Int = 0,
    val currentStage: MangaTranslationStage = MangaTranslationStage.IDLE,
    val isActivelyWorking: Boolean = false,
    val isCancelled: Boolean = false,
    val activeProviderId: String = FREE_BUILTIN_PROVIDER_ID,
    val activeProviderLabel: String = "Traductor gratuito Kuro",
    val activeConcurrency: Int = 1,
    val activePageNumbers: Set<Int> = emptySet(),
    val detectedChapterLanguage: String? = null,
    val missingModelCodes: List<String> = emptyList(),
    val lastError: String? = null
) {
    val processedCount: Int
        get() = (completedPages + errorPages + skippedPages).coerceIn(0, totalPages.coerceAtLeast(0))

    val progressFraction: Float
        get() = if (totalPages <= 0) 0f else ((completedPages + skippedPages).toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)

    val percentProgress: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

data class LanguageModelStatus(
    val code: String,
    val labelEs: String,
    val isDownloaded: Boolean = false,
    val isDownloading: Boolean = false,
    val error: String? = null
)

object MangaTranslationCatalog {

    val POPULAR_MANGA_LANGUAGES: List<MangaTranslationLanguageOption> = listOf(
        MangaTranslationLanguageOption("ja", "Japonés", MangaOcrScript.JAPANESE, true),
        MangaTranslationLanguageOption("ko", "Coreano", MangaOcrScript.KOREAN, true),
        MangaTranslationLanguageOption("zh", "Chino", MangaOcrScript.CHINESE, true),
        MangaTranslationLanguageOption("en", "Inglés", MangaOcrScript.LATIN, true),
        MangaTranslationLanguageOption("es", "Español", MangaOcrScript.LATIN, true),
        MangaTranslationLanguageOption("pt", "Portugués", MangaOcrScript.LATIN, true),
        MangaTranslationLanguageOption("fr", "Francés", MangaOcrScript.LATIN, true),
        MangaTranslationLanguageOption("de", "Alemán", MangaOcrScript.LATIN, true),
        MangaTranslationLanguageOption("it", "Italiano", MangaOcrScript.LATIN, true),
        MangaTranslationLanguageOption("id", "Indonesio", MangaOcrScript.LATIN, true)
    )

    private val SPANISH_DISPLAY_NAMES = mapOf(
        "af" to "Afrikáans",
        "ar" to "Árabe",
        "be" to "Bielorruso",
        "bg" to "Búlgaro",
        "bn" to "Bengalí",
        "ca" to "Catalán",
        "cs" to "Checo",
        "cy" to "Galés",
        "da" to "Danés",
        "de" to "Alemán",
        "el" to "Griego",
        "en" to "Inglés",
        "eo" to "Esperanto",
        "es" to "Español",
        "et" to "Estonio",
        "fa" to "Persa",
        "fi" to "Finés",
        "fr" to "Francés",
        "ga" to "Irlandés",
        "gl" to "Gallego",
        "gu" to "Guyaratí",
        "he" to "Hebreo",
        "hi" to "Hindi",
        "hr" to "Croata",
        "ht" to "Criollo haitiano",
        "hu" to "Húngaro",
        "id" to "Indonesio",
        "is" to "Islandés",
        "it" to "Italiano",
        "ja" to "Japonés",
        "ka" to "Georgiano",
        "kn" to "Canarés",
        "ko" to "Coreano",
        "lt" to "Lituano",
        "lv" to "Letón",
        "mk" to "Macedonio",
        "mr" to "Maratí",
        "ms" to "Malayo",
        "mt" to "Maltés",
        "nl" to "Neerlandés",
        "no" to "Noruego",
        "pl" to "Polaco",
        "pt" to "Portugués",
        "ro" to "Rumano",
        "ru" to "Ruso",
        "sk" to "Eslovaco",
        "sl" to "Esloveno",
        "sq" to "Albanés",
        "sv" to "Sueco",
        "sw" to "Suajili",
        "ta" to "Tamil",
        "te" to "Telugu",
        "th" to "Tailandés",
        "tl" to "Tagalo",
        "tr" to "Turco",
        "uk" to "Ucraniano",
        "ur" to "Urdu",
        "vi" to "Vietnamita",
        "zh" to "Chino"
    )

    fun getAllAvailableLanguages(): List<MangaTranslationLanguageOption> {
        val mlCodes = runCatching { TranslateLanguage.getAllLanguages() }
            .getOrElse { SPANISH_DISPLAY_NAMES.keys.toList() }
        val commonCodes = POPULAR_MANGA_LANGUAGES.map { it.code }.toSet()
        val extra = mlCodes
            .filter { it !in commonCodes }
            .map { code ->
                MangaTranslationLanguageOption(
                    code = code,
                    labelEs = labelForCode(code),
                    scriptHint = scriptForLanguageCode(code),
                    isCommonMangaLanguage = false
                )
            }
            .sortedBy { it.labelEs }
        return POPULAR_MANGA_LANGUAGES + extra
    }

    fun normalizeMlKitCode(rawCode: String?): String? {
        val clean = rawCode?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("auto", ignoreCase = true) || clean.equals("und", ignoreCase = true)) {
            return null
        }
        val mapped = when (clean.lowercase(Locale.ROOT)) {
            "zh-cn", "zh-sg", "zh-hans", "zh-tw", "zh-hk", "zh-hant" -> "zh"
            "jp" -> "ja"
            "kr" -> "ko"
            else -> clean.lowercase(Locale.ROOT)
        }
        return runCatching { TranslateLanguage.fromLanguageTag(mapped) }.getOrNull()
            ?: mapped.takeIf { it in SPANISH_DISPLAY_NAMES }
    }

    fun labelForCode(code: String?): String {
        if (code.isNullOrBlank() || code.equals("auto", ignoreCase = true)) return "Detectar idioma (Auto)"
        val norm = normalizeMlKitCode(code) ?: code.lowercase(Locale.ROOT)
        return SPANISH_DISPLAY_NAMES[norm]
            ?: runCatching {
                Locale(norm).getDisplayLanguage(Locale("es")).replaceFirstChar { it.titlecase(Locale("es")) }
            }.getOrDefault(norm.uppercase(Locale.ROOT))
    }

    fun scriptForLanguageCode(code: String?): MangaOcrScript {
        return when (normalizeMlKitCode(code)) {
            "ja" -> MangaOcrScript.JAPANESE
            "ko" -> MangaOcrScript.KOREAN
            "zh" -> MangaOcrScript.CHINESE
            else -> MangaOcrScript.LATIN
        }
    }
}

/**
 * Pure geometry box usable both in Android runtime and JVM unit tests without mocking android.graphics.Rect.
 */
data class MangaBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val area: Long get() = width.toLong() * height.toLong()

    fun intersects(other: MangaBox): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun intersectionArea(other: MangaBox): Long {
        val ix1 = max(left, other.left)
        val iy1 = max(top, other.top)
        val ix2 = min(right, other.right)
        val iy2 = min(bottom, other.bottom)
        if (ix2 <= ix1 || iy2 <= iy1) return 0L
        return (ix2 - ix1).toLong() * (iy2 - iy1).toLong()
    }
}

interface LuminanceSampler {
    val width: Int
    val height: Int
    fun luminanceAt(x: Int, y: Int): Int
    fun colorAt(x: Int, y: Int): Int = 0xFFFFFFFF.toInt()
}

class BitmapLuminanceSampler(private val bitmap: Bitmap) : LuminanceSampler {
    override val width: Int = bitmap.width
    override val height: Int = bitmap.height

    override fun luminanceAt(x: Int, y: Int): Int {
        if (bitmap.isRecycled || width <= 0 || height <= 0) return 255
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            return 255
        }
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)
        val px = runCatching { bitmap.getPixel(cx, cy) }.getOrNull() ?: return 255
        return (0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)).toInt()
    }

    override fun colorAt(x: Int, y: Int): Int {
        if (bitmap.isRecycled || width <= 0 || height <= 0) return 0xFFFFFFFF.toInt()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            return 0xFFFFFFFF.toInt()
        }
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)
        return runCatching { bitmap.getPixel(cx, cy) }.getOrDefault(0xFFFFFFFF.toInt())
    }
}

data class RawTextLineCandidate(
    val box: MangaBox,
    val text: String,
    val angleDeg: Float,
    val isCjk: Boolean,
    val isVerticalLine: Boolean,
    val isDarkBackground: Boolean,
    val regionType: MangaTextRegionType,
    val detectedLangCode: String? = null,
    val mlBlockId: Int = -1,
    val bubbleComponentId: Int = -1
)

data class BlockExtraction(
    val box: MangaBox,
    val cleanedText: String,
    val rotationDeg: Float,
    val isVertical: Boolean,
    val isDarkBackground: Boolean = false,
    val regionType: MangaTextRegionType = MangaTextRegionType.DIALOGUE_BUBBLE,
    val detectedLangCode: String? = null,
    val safeBubbleBox: MangaBox? = null,
    val backgroundColorHex: String? = null
) {
    fun toAndroidRect(): Rect = Rect(box.left, box.top, box.right, box.bottom)
}

object MangaVisualBubbleSegmenter {

    fun sampleIsDarkBackground(sampler: LuminanceSampler, box: MangaBox): Boolean {
        if (sampler.width <= 0 || sampler.height <= 0 || box.width <= 0 || box.height <= 0) return false
        val w = sampler.width
        val h = sampler.height
        // Sample a 12-point perimeter ring just OUTSIDE the tight OCR box so bold dark glyph ink
        // inside the box does not flip a white speech bubble line into "dark background".
        val margin = max(3, min(box.width, box.height) / 5).coerceAtMost(10)
        val lx = (box.left - margin).coerceIn(0, w - 1)
        val rx = (box.right + margin).coerceIn(0, w - 1)
        val ty = (box.top - margin).coerceIn(0, h - 1)
        val by = (box.bottom + margin).coerceIn(0, h - 1)
        val xThird1 = (box.left + box.width / 3).coerceIn(0, w - 1)
        val xThird2 = (box.left + (box.width * 2) / 3).coerceIn(0, w - 1)
        val yThird1 = (box.top + box.height / 3).coerceIn(0, h - 1)
        val yThird2 = (box.top + (box.height * 2) / 3).coerceIn(0, h - 1)

        val samples = intArrayOf(
            sampler.luminanceAt(lx, ty),
            sampler.luminanceAt(xThird1, ty),
            sampler.luminanceAt(xThird2, ty),
            sampler.luminanceAt(rx, ty),
            sampler.luminanceAt(lx, by),
            sampler.luminanceAt(xThird1, by),
            sampler.luminanceAt(xThird2, by),
            sampler.luminanceAt(rx, by),
            sampler.luminanceAt(lx, yThird1),
            sampler.luminanceAt(lx, yThird2),
            sampler.luminanceAt(rx, yThird1),
            sampler.luminanceAt(rx, yThird2)
        )
        samples.sort()
        val medianLum = (samples[5] + samples[6]) / 2
        return medianLum < 115
    }

    fun sampleBackgroundColorHex(sampler: LuminanceSampler, box: MangaBox, isDark: Boolean): String {
        if (sampler.width <= 0 || sampler.height <= 0 || box.width <= 0 || box.height <= 0) {
            return if (isDark) "#131318" else "#FFFFFF"
        }
        val insetX = (box.width * 0.12f).toInt().coerceAtLeast(2)
        val insetY = (box.height * 0.12f).toInt().coerceAtLeast(2)
        val x0 = (box.left + insetX).coerceIn(0, sampler.width - 1)
        val x1 = (box.right - insetX).coerceIn(0, sampler.width - 1)
        val y0 = (box.top + insetY).coerceIn(0, sampler.height - 1)
        val y1 = (box.bottom - insetY).coerceIn(0, sampler.height - 1)
        val cx = box.centerX.coerceIn(0, sampler.width - 1)
        val cy = box.centerY.coerceIn(0, sampler.height - 1)

        val points = listOf(
            x0 to y0, x1 to y0, x0 to y1, x1 to y1,
            cx to y0, cx to y1, x0 to cy, x1 to cy, cx to cy
        )
        val target = if (!isDark) {
            points.maxByOrNull { sampler.luminanceAt(it.first, it.second) } ?: (cx to cy)
        } else {
            points.minByOrNull { sampler.luminanceAt(it.first, it.second) } ?: (cx to cy)
        }
        val argb = sampler.colorAt(target.first, target.second)
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    fun classifyRegionType(
        sampler: LuminanceSampler?,
        box: MangaBox,
        text: String,
        angleDeg: Float,
        isCjk: Boolean,
        isDark: Boolean
    ): MangaTextRegionType {
        val w = sampler?.width?.coerceAtLeast(1) ?: 1000
        val h = sampler?.height?.coerceAtLeast(1) ?: 1400
        val areaFrac = box.area.toFloat() / (w.toFloat() * h.toFloat())

        // Detect stylized SFX when rotated
        if (abs(angleDeg) >= 15f && isLikelySfxText(text, isCjk)) {
            return MangaTextRegionType.SFX_ONOMATOPOEIA
        }

        if (isLikelySfxText(text, isCjk) && areaFrac < 0.045f) {
            return MangaTextRegionType.SFX_ONOMATOPOEIA
        }

        // Narration boxes typically have continuous straight dark/light frame edges around top+bottom or left+right
        if (sampler != null && hasRectangularFrameBorder(sampler, box, isDark)) {
            return MangaTextRegionType.NARRATION_BOX
        }

        if (isCjk && box.height > box.width * 1.45f) {
            return MangaTextRegionType.VERTICAL_TEXT
        }

        if (sampler != null && looksLikeTextOutsideBubble(sampler, box, isDark)) {
            return MangaTextRegionType.OUTSIDE_BUBBLE
        }

        if (box.width < w * 0.135f && box.height < h * 0.09f && text.length <= 28) {
            return MangaTextRegionType.SMALL_DIALOGUE
        }

        return MangaTextRegionType.DIALOGUE_BUBBLE
    }

    private fun isLikelySfxText(text: String, isCjk: Boolean): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        if (isCjk) {
            val katakana = clean.count { it.code in 0x30A0..0x30FF || it.code in 0xFF66..0xFF9F }
            val hiragana = clean.count { it.code in 0x3040..0x309F }
            val kanji = clean.count { it.code in 0x4E00..0x9FFF }
            if (clean.length <= 6 && katakana >= 2 && hiragana == 0 && kanji == 0) return true
            if (clean.length <= 4 && katakana + hiragana == clean.length && katakana > 0) return true
        } else {
            val letters = clean.filter { it.isLetter() }
            if (letters.length in 2..14 && letters.all { it.isUpperCase() } && !clean.contains(' ')) {
                // Short isolated all-caps expression like BAM, BOOM, CRASH, WHOOSH, THUD
                if (clean.any { it == '!' } || letters.length <= 7) return true
            }
        }
        return false
    }

    private fun hasRectangularFrameBorder(sampler: LuminanceSampler, box: MangaBox, isDark: Boolean): Boolean {
        if (box.width < 32 || box.height < 24) return false
        val pad = 4
        val topY = (box.top - pad).coerceIn(0, sampler.height - 1)
        val botY = (box.bottom + pad).coerceIn(0, sampler.height - 1)
        val leftX = (box.left - pad).coerceIn(0, sampler.width - 1)
        val rightX = (box.right + pad).coerceIn(0, sampler.width - 1)

        var horizontalHits = 0
        val steps = 8
        for (i in 1 until steps) {
            val x = (box.left + (box.width * i) / steps).coerceIn(0, sampler.width - 1)
            val lTop = sampler.luminanceAt(x, topY)
            val lBot = sampler.luminanceAt(x, botY)
            val topHit = if (isDark) lTop > 185 else lTop < 85
            val botHit = if (isDark) lBot > 185 else lBot < 85
            if (topHit && botHit) horizontalHits++
        }
        var verticalHits = 0
        for (i in 1 until 6) {
            val y = (box.top + (box.height * i) / 6).coerceIn(0, sampler.height - 1)
            val lLeft = sampler.luminanceAt(leftX, y)
            val lRight = sampler.luminanceAt(rightX, y)
            val leftHit = if (isDark) lLeft > 185 else lLeft < 85
            val rightHit = if (isDark) lRight > 185 else lRight < 85
            if (leftHit && rightHit) verticalHits++
        }
        return horizontalHits >= 5 && verticalHits >= 3
    }

    private fun looksLikeTextOutsideBubble(sampler: LuminanceSampler, box: MangaBox, isDark: Boolean): Boolean {
        if (isDark) return false // Dark bubbles & dark narration boxes are handled directly
        val margin = 5
        val samples = IntArray(8)
        val xs = intArrayOf(
            (box.left - margin).coerceIn(0, sampler.width - 1),
            box.centerX.coerceIn(0, sampler.width - 1),
            (box.right + margin).coerceIn(0, sampler.width - 1)
        )
        val ys = intArrayOf(
            (box.top - margin).coerceIn(0, sampler.height - 1),
            (box.bottom + margin).coerceIn(0, sampler.height - 1)
        )
        var k = 0
        for (y in ys) {
            for (x in xs) {
                if (k < samples.size) samples[k++] = sampler.luminanceAt(x, y)
            }
        }
        val midY = box.centerY.coerceIn(0, sampler.height - 1)
        samples[6] = sampler.luminanceAt(xs[0], midY)
        samples[7] = sampler.luminanceAt(xs[2], midY)
        val avg = samples.average()
        val whiteCount = samples.count { it >= 215 }
        // If surrounding background has substantial mid-tone artwork rather than clean white bubble fill
        return whiteCount <= 3 && avg < 200.0
    }

    /**
     * Scans pixels strictly in the middle corridor between two text lines (skipping edge
     * ascender/descender ink on box boundaries) so black bubble outlines stop merging
     * while normal letter strokes inside a single bubble never trigger false barriers.
     */
    fun hasVisualBarrierBetween(
        sampler: LuminanceSampler?,
        a: MangaBox,
        b: MangaBox,
        isDarkBackground: Boolean,
        requireStrong: Boolean = false
    ): Boolean {
        if (sampler == null || sampler.width <= 0 || sampler.height <= 0) return false

        val vGap = if (a.bottom <= b.top) b.top - a.bottom else if (b.bottom <= a.top) a.top - b.bottom else -1
        val hGap = if (a.right <= b.left) b.left - a.right else if (b.right <= a.left) a.left - b.right else -1
        val rays = 9

        // 1. Vertically separated: scan inside the vertical corridor and require a continuous stroke
        if (vGap >= 3) {
            val upper = if (a.bottom <= b.top) a else b
            val lower = if (a.bottom <= b.top) b else a
            val xStart = max(upper.left, lower.left).coerceIn(0, sampler.width - 1)
            val xEnd = min(upper.right, lower.right).coerceIn(0, sampler.width - 1)
            val spanStart = if (xEnd > xStart) xStart else min(upper.centerX, lower.centerX)
            val spanEnd = if (xEnd > xStart) xEnd else max(upper.centerX, lower.centerX)

            val inset = min(4, max(1, vGap / 4))
            val y0 = (upper.bottom + inset).coerceIn(0, sampler.height - 1)
            val y1 = (lower.top - inset).coerceIn(y0, sampler.height - 1)
            val depths = FloatArray(rays) { -1f }
            for (r in 0 until rays) {
                val x = (spanStart + ((spanEnd - spanStart) * r) / (rays - 1)).coerceIn(0, sampler.width - 1)
                depths[r] = rayBarrierDepth(sampler, x, y0, x, y1, isDarkBackground)
            }
            if (isContinuousBarrier(depths, requireStrong, isSeam = false)) return true
        }

        // 2. Horizontally separated: scan inside the horizontal corridor and require a continuous stroke
        if (hGap >= 3) {
            val leftBox = if (a.right <= b.left) a else b
            val rightBox = if (a.right <= b.left) b else a
            val yStart = max(leftBox.top, rightBox.top).coerceIn(0, sampler.height - 1)
            val yEnd = min(leftBox.bottom, rightBox.bottom).coerceIn(0, sampler.height - 1)
            val spanStart = if (yEnd > yStart) yStart else min(leftBox.centerY, rightBox.centerY)
            val spanEnd = if (yEnd > yStart) yEnd else max(leftBox.centerY, rightBox.centerY)

            val inset = min(4, max(1, hGap / 4))
            val x0 = (leftBox.right + inset).coerceIn(0, sampler.width - 1)
            val x1 = (rightBox.left - inset).coerceIn(x0, sampler.width - 1)
            val depths = FloatArray(rays) { -1f }
            for (r in 0 until rays) {
                val y = (spanStart + ((spanEnd - spanStart) * r) / (rays - 1)).coerceIn(0, sampler.height - 1)
                depths[r] = rayBarrierDepth(sampler, x0, y, x1, y, isDarkBackground)
            }
            if (isContinuousBarrier(depths, requireStrong, isSeam = false)) return true
        }

        // 3. Touching / very tight boxes: check for a continuous ink outline line right along the seam
        if (vGap in -4..2 || hGap in -4..2) {
            val dx = abs(a.centerX - b.centerX)
            val dy = abs(a.centerY - b.centerY)
            if (dx >= dy && dx > 12) {
                val xEdge = ((if (a.centerX <= b.centerX) (a.right + b.left) else (b.right + a.left)) / 2)
                    .coerceIn(0, sampler.width - 1)
                val bandX0 = (xEdge - 2).coerceIn(0, sampler.width - 1)
                val bandX1 = (xEdge + 2).coerceIn(0, sampler.width - 1)
                val yTop = min(a.top, b.top).coerceIn(0, sampler.height - 1)
                val yBot = max(a.bottom, b.bottom).coerceIn(yTop, sampler.height - 1)
                val depths = FloatArray(rays) { -1f }
                for (r in 0 until rays) {
                    val y = (yTop + ((yBot - yTop) * r) / (rays - 1)).coerceIn(0, sampler.height - 1)
                    depths[r] = rayBarrierDepth(sampler, bandX0, y, bandX1, y, isDarkBackground)
                }
                if (isContinuousBarrier(depths, requireStrong, isSeam = true)) return true
            } else if (dy > 12) {
                val yEdge = ((if (a.centerY <= b.centerY) (a.bottom + b.top) else (b.bottom + a.top)) / 2)
                    .coerceIn(0, sampler.height - 1)
                val bandY0 = (yEdge - 2).coerceIn(0, sampler.height - 1)
                val bandY1 = (yEdge + 2).coerceIn(0, sampler.height - 1)
                val xL = min(a.left, b.left).coerceIn(0, sampler.width - 1)
                val xR = max(a.right, b.right).coerceIn(xL, sampler.width - 1)
                val depths = FloatArray(rays) { -1f }
                for (r in 0 until rays) {
                    val x = (xL + ((xR - xL) * r) / (rays - 1)).coerceIn(0, sampler.width - 1)
                    depths[r] = rayBarrierDepth(sampler, x, bandY0, x, bandY1, isDarkBackground)
                }
                if (isContinuousBarrier(depths, requireStrong, isSeam = true)) return true
            }
        }

        return false
    }

    private fun isContinuousBarrier(
        depths: FloatArray,
        requireStrong: Boolean,
        isSeam: Boolean
    ): Boolean {
        val minTotal = when {
            isSeam && requireStrong -> 7
            isSeam -> 6
            requireStrong -> 6
            else -> 5
        }
        val minConsecutive = when {
            isSeam && requireStrong -> 5
            isSeam -> 4
            requireStrong -> 4
            else -> 3
        }
        val maxDeltaT = when {
            isSeam -> 0.45f
            requireStrong -> 0.25f
            else -> 0.35f
        }
        var total = 0
        var run = 0
        var maxRun = 0
        var prevT = -1f
        for (t in depths) {
            if (t >= 0f) {
                total++
                run = if (prevT >= 0f && abs(t - prevT) <= maxDeltaT) run + 1 else 1
                if (run > maxRun) maxRun = run
            } else {
                run = 0
            }
            prevT = t
        }
        return total >= minTotal && maxRun >= minConsecutive
    }

    private fun rayBarrierDepth(
        sampler: LuminanceSampler,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        isDarkBackground: Boolean
    ): Float {
        val steps = max(max(abs(x1 - x0), abs(y1 - y0)), 1).coerceAtMost(32)
        for (s in 0..steps) {
            val x = x0 + ((x1 - x0) * s) / steps
            val y = y0 + ((y1 - y0) * s) / steps
            val lum = sampler.luminanceAt(x, y)
            if (!isDarkBackground && lum < 82) return s.toFloat() / steps.toFloat()
            if (isDarkBackground && lum > 198) return s.toFloat() / steps.toFloat()
        }
        return -1f
    }

    /**
     * Merges lines belonging to the same speech bubble (via flood-fill bubble component ID,
     * ML Kit block coherence, or geometric layout alignment) while strictly respecting bubble
     * outlines and distinct enclosed components so separate bubbles never merge.
     */
    fun shouldMergeLinesOrBlocks(
        a: RawTextLineCandidate,
        b: RawTextLineCandidate,
        pageWidth: Int,
        pageHeight: Int,
        sampler: LuminanceSampler?,
        strictBubbleSplit: Boolean = true,
        mergeMode: MangaBubbleMergeMode = if (strictBubbleSplit) MangaBubbleMergeMode.BALANCED else MangaBubbleMergeMode.WIDE
    ): Boolean {
        // Two lines belonging to DIFFERENT closed speech bubbles MUST NEVER merge
        if (a.bubbleComponentId > 0 && b.bubbleComponentId > 0 && a.bubbleComponentId != b.bubbleComponentId) {
            return false
        }
        val sameClosedBubble = a.bubbleComponentId > 0 && a.bubbleComponentId == b.bubbleComponentId
        val bothVerticalCjk = a.isVerticalLine && b.isVerticalLine
        val maxAngleDiff = when (mergeMode) {
            MangaBubbleMergeMode.WIDE -> 24f
            MangaBubbleMergeMode.BALANCED -> 18f
            MangaBubbleMergeMode.STRICT -> 14f
        }
        if (!sameClosedBubble && !bothVerticalCjk && abs(a.angleDeg - b.angleDeg) > maxAngleDiff) return false

        val rA = a.box
        val rB = b.box

        // Reject if a continuous pixel barrier / bubble border outline crosses between them.
        // Inside the same verified closed bubble, require a stronger continuous stroke to split.
        if (hasVisualBarrierBetween(
                sampler = sampler,
                a = rA,
                b = rB,
                isDarkBackground = a.isDarkBackground && b.isDarkBackground,
                requireStrong = sameClosedBubble
            )
        ) {
            return false
        }

        if (sameClosedBubble) {
            return true
        }

        // Cap reference height so tall webtoon strips don't inflate vertical gap thresholds to hundreds of px
        val refPageH = min(pageHeight, (pageWidth * 1.8f).toInt().coerceAtLeast(pageWidth)).coerceAtLeast(1)

        // ML Kit detected as same block
        val sameMlBlock = a.mlBlockId >= 0 && a.mlBlockId == b.mlBlockId
        if (sameMlBlock) {
            val hDist = if (rA.right <= rB.left) rB.left - rA.right else if (rB.right <= rA.left) rA.left - rB.right else 0
            val vDist = if (rA.bottom <= rB.top) rB.top - rA.bottom else if (rB.bottom <= rA.top) rA.top - rB.bottom else 0
            val maxGap = max(max(rA.height, rB.height) * 2.2f, refPageH * 0.05f)
            if (hDist <= maxGap && vDist <= maxGap) {
                return true
            }
        }

        // Reject merging when font scales diverge dramatically (still allowing emphasized shout words)
        val charScaleA = if (a.isVerticalLine) rA.width else rA.height
        val charScaleB = if (b.isVerticalLine) rB.width else rB.height
        val minScale = min(charScaleA, charScaleB).coerceAtLeast(1)
        val maxScale = max(charScaleA, charScaleB)
        val maxScaleRatio = when (mergeMode) {
            MangaBubbleMergeMode.WIDE -> 3.4f
            MangaBubbleMergeMode.BALANCED -> 3.2f
            MangaBubbleMergeMode.STRICT -> 2.8f
        }
        if (maxScale.toFloat() / minScale.toFloat() > maxScaleRatio) return false

        // Only merge intersecting boxes if they overlap cleanly
        if (rA.intersects(rB)) {
            val inter = rA.intersectionArea(rB)
            val minArea = min(rA.area, rB.area).coerceAtLeast(1L)
            val overlapFrac = inter.toFloat() / minArea.toFloat()
            val minOverlap = when (mergeMode) {
                MangaBubbleMergeMode.WIDE -> 0.04f
                MangaBubbleMergeMode.BALANCED -> 0.08f
                MangaBubbleMergeMode.STRICT -> 0.12f
            }
            if (overlapFrac >= minOverlap) {
                return true
            }
        }

        val isCjkCandidate = a.isCjk || b.isCjk ||
            MangaTranslationTextUtils.hasCjkScript(a.text) ||
            MangaTranslationTextUtils.hasCjkScript(b.text)
        val isHangulOnly = isCjkCandidate &&
            MangaTranslationTextUtils.isHangulDominant(a.text + b.text) &&
            !a.isVerticalLine && !b.isVerticalLine
        val isVerticalCjkCandidate = isCjkCandidate && !isHangulOnly

        // 1. Vertical CJK columns stacked horizontally (side-by-side in manga reading order)
        val overlapTop = max(rA.top, rB.top)
        val overlapBottom = min(rA.bottom, rB.bottom)
        val vOverlap = max(0, overlapBottom - overlapTop)
        val minH = min(rA.height, rB.height).coerceAtLeast(1)
        val maxH = max(rA.height, rB.height).coerceAtLeast(1)
        val centerDiffY = abs(rA.centerY - rB.centerY)
        val vOverlapRatio = vOverlap.toFloat() / minH.toFloat()
        val alignedVertically = vOverlapRatio >= 0.20f || (centerDiffY.toFloat() <= maxH * 0.35f)
        val hGap = if (rA.right <= rB.left) rB.left - rA.right else if (rB.right <= rA.left) rA.left - rB.right else 0
        val avgColW = (rA.width + rB.width) / 2f
        val maxHGapCjk = when (mergeMode) {
            MangaBubbleMergeMode.WIDE -> max(avgColW * 2.5f, pageWidth * 0.055f)
            MangaBubbleMergeMode.BALANCED -> max(avgColW * 2.1f, pageWidth * 0.042f)
            MangaBubbleMergeMode.STRICT -> max(avgColW * 1.7f, pageWidth * 0.032f)
        }
        if (isVerticalCjkCandidate && alignedVertically && hGap <= maxHGapCjk) {
            return true
        }

        // 2. Same-row horizontal merge for non-vertical Latin & Hangul fragments (e.g. "WAIT A" + "SECOND!")
        val avgLineH = (rA.height + rB.height) / 2f
        val bothHorizontal = !a.isVerticalLine && !b.isVerticalLine && !isVerticalCjkCandidate
        if (bothHorizontal) {
            val sameRow = vOverlapRatio >= 0.35f || centerDiffY.toFloat() <= minH * 0.35f
            val rowHGapFactor = when (mergeMode) {
                MangaBubbleMergeMode.WIDE -> 2.2f
                MangaBubbleMergeMode.BALANCED -> 1.6f
                MangaBubbleMergeMode.STRICT -> 1.15f
            }
            val maxRowHGap = min(avgLineH * rowHGapFactor, pageWidth * 0.14f)
            if (sameRow && hGap <= maxRowHGap) {
                return true
            }
        }

        // 3. Horizontal-script multi-line stacking inside the same bubble / narration paragraph
        val overlapLeft = max(rA.left, rB.left)
        val overlapRight = min(rA.right, rB.right)
        val hOverlap = max(0, overlapRight - overlapLeft)
        val minW = min(rA.width, rB.width).coerceAtLeast(1)
        val maxW = max(rA.width, rB.width).coerceAtLeast(1)
        val centerDiffX = abs(rA.centerX - rB.centerX)
        val hOverlapRatio = hOverlap.toFloat() / minW.toFloat()
        val alignedHorizontally = hOverlapRatio >= 0.15f || (centerDiffX.toFloat() <= max(minW * 0.50f, maxW * 0.35f))
        val vGap = if (rA.bottom <= rB.top) rB.top - rA.bottom else if (rB.bottom <= rA.top) rA.top - rB.bottom else 0
        val maxVGap = when (mergeMode) {
            MangaBubbleMergeMode.WIDE -> max(avgLineH * 2.4f, refPageH * 0.055f)
            MangaBubbleMergeMode.BALANCED -> max(avgLineH * 1.95f, refPageH * 0.042f)
            MangaBubbleMergeMode.STRICT -> max(avgLineH * 1.55f, refPageH * 0.032f)
        }
        if (alignedHorizontally && vGap <= maxVGap) {
            return true
        }

        return false
    }

    fun segmentLineCandidates(
        candidates: List<RawTextLineCandidate>,
        pageWidth: Int,
        pageHeight: Int,
        sampler: LuminanceSampler?,
        strictBubbleSplit: Boolean = true,
        mergeMode: MangaBubbleMergeMode = if (strictBubbleSplit) MangaBubbleMergeMode.BALANCED else MangaBubbleMergeMode.WIDE,
        isRtlReading: Boolean = true
    ): List<BlockExtraction> {
        if (candidates.isEmpty()) return emptyList()

        val bubbleAnalysis = if (sampler != null && candidates.any { it.bubbleComponentId <= 0 }) {
            BubbleRegionAnalyzer.analyzeBubbles(candidates, sampler)
        } else {
            null
        }
        val enriched = if (bubbleAnalysis != null) {
            candidates.mapIndexed { idx, c ->
                val compId = bubbleAnalysis.candidateBubbleIds.getOrElse(idx) { -1 }
                if (c.bubbleComponentId > 0) c else c.copy(bubbleComponentId = compId)
            }
        } else {
            candidates
        }

        val n = enriched.size
        val parent = IntArray(n) { it }

        fun find(i: Int): Int {
            var root = i
            while (root != parent[root]) root = parent[root]
            var curr = i
            while (curr != root) {
                val next = parent[curr]
                parent[curr] = root
                curr = next
            }
            return root
        }

        fun union(i: Int, j: Int) {
            val ri = find(i)
            val rj = find(j)
            if (ri != rj) parent[ri] = rj
        }

        for (i in 0 until n) {
            for (j in i + 1 until n) {
                if (shouldMergeLinesOrBlocks(
                        a = enriched[i],
                        b = enriched[j],
                        pageWidth = pageWidth,
                        pageHeight = pageHeight,
                        sampler = sampler,
                        strictBubbleSplit = strictBubbleSplit,
                        mergeMode = mergeMode
                    )
                ) {
                    union(i, j)
                }
            }
        }

        val groups = LinkedHashMap<Int, MutableList<RawTextLineCandidate>>()
        for (i in 0 until n) {
            groups.getOrPut(find(i)) { ArrayList() }.add(enriched[i])
        }

        val out = ArrayList<BlockExtraction>(groups.size)
        for (group in groups.values) {
            val isGroupCjk = group.any {
                it.isCjk || MangaTranslationTextUtils.hasCjkScript(it.text)
            }
            val combinedRaw = group.joinToString("") { it.text }
            val isHangulGroup = isGroupCjk && MangaTranslationTextUtils.isHangulDominant(combinedRaw)
            val allStronglyVertical = group.all { it.isVerticalLine || it.box.height > it.box.width * 1.8f }
            val hasVerticalLine = group.any { it.isVerticalLine || (isGroupCjk && !isHangulGroup && it.box.height > it.box.width * 1.3f) }
            val hasSideBySideColumns = isGroupCjk && !isHangulGroup && group.size > 1 && group.any { a ->
                group.any { b ->
                    a != b && abs(a.box.centerY - b.box.centerY) < max(a.box.height, b.box.height) * 0.4f &&
                        abs(a.box.centerX - b.box.centerX) > min(a.box.width, b.box.width) * 0.8f
                }
            }
            val isVerticalGroup = if (isHangulGroup) {
                allStronglyVertical
            } else {
                isGroupCjk && (hasVerticalLine || hasSideBySideColumns)
            }

            val sorted = if (isVerticalGroup) {
                sortVerticalColumnsRtl(group)
            } else {
                sortHorizontalRows(group)
            }

            val omitSpacesBetweenCjk = isGroupCjk && !isHangulGroup
            val sb = StringBuilder()
            for (item in sorted) {
                val piece = item.text.trim()
                if (piece.isEmpty()) continue
                if (sb.isNotEmpty()) {
                    if (omitSpacesBetweenCjk) {
                        val lastCh = sb.last()
                        val firstCh = piece.first()
                        if (!MangaTranslationTextUtils.isCjkChar(lastCh) && !MangaTranslationTextUtils.isCjkChar(firstCh)) {
                            sb.append(' ')
                        }
                    } else if (sb.endsWith("-") && piece.firstOrNull()?.isLetter() == true) {
                        sb.deleteCharAt(sb.length - 1)
                    } else {
                        sb.append(' ')
                    }
                }
                sb.append(piece)
            }
            val combinedText = sb.toString().replace(Regex("\\s+"), " ").trim()
            if (!MangaTranslationTextUtils.containsMeaningfulTranslatableText(combinedText)) continue

            val unionBox = MangaBox(
                left = sorted.minOf { it.box.left },
                top = sorted.minOf { it.box.top },
                right = sorted.maxOf { it.box.right },
                bottom = sorted.maxOf { it.box.bottom }
            )
            val avgAngle = sorted.map { it.angleDeg }.average().toFloat()
            val finalIsVertical = if (isHangulGroup) {
                isVerticalGroup
            } else {
                isVerticalGroup || (isGroupCjk && unionBox.height > unionBox.width * 1.25f)
            }
            val isDarkGroup = sorted.count { it.isDarkBackground } > sorted.size / 2
            val bgHex = sampler?.let { MangaVisualBubbleSegmenter.sampleBackgroundColorHex(it, unionBox, isDarkGroup) }

            val finalRegionType = if (finalIsVertical) {
                MangaTextRegionType.VERTICAL_TEXT
            } else if (sorted.size == 1 && sorted.first().regionType != MangaTextRegionType.DIALOGUE_BUBBLE) {
                sorted.first().regionType
            } else {
                classifyRegionType(
                    sampler = sampler,
                    box = unionBox,
                    text = combinedText,
                    angleDeg = avgAngle,
                    isCjk = isGroupCjk && !isHangulGroup,
                    isDark = isDarkGroup
                )
            }

            val dominantBubbleId = sorted
                .mapNotNull { cand -> cand.bubbleComponentId.takeIf { it > 0 } }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
            val compSafeBox = dominantBubbleId?.let { bubbleAnalysis?.components?.get(it)?.inscribedSafeBox }
            val outerCompBox = dominantBubbleId?.let { bubbleAnalysis?.components?.get(it)?.outerBox }
            val resolvedSafeBox = if (compSafeBox != null && outerCompBox != null && compSafeBox.width >= unionBox.width * 0.7f && compSafeBox.height >= unionBox.height * 0.65f) {
                MangaBox(
                    left = min(compSafeBox.left, unionBox.left).coerceAtLeast(outerCompBox.left + 2),
                    top = min(compSafeBox.top, unionBox.top).coerceAtLeast(outerCompBox.top + 2),
                    right = max(compSafeBox.right, unionBox.right).coerceAtMost(outerCompBox.right - 2),
                    bottom = max(compSafeBox.bottom, unionBox.bottom).coerceAtMost(outerCompBox.bottom - 2)
                )
            } else {
                null
            }

            val finalRotation = if (finalRegionType == MangaTextRegionType.SFX_ONOMATOPOEIA && abs(avgAngle) >= 15f) {
                avgAngle.coerceIn(-45f, 45f)
            } else {
                0f
            }

            out += BlockExtraction(
                box = unionBox,
                cleanedText = combinedText,
                rotationDeg = finalRotation,
                isVertical = finalIsVertical,
                isDarkBackground = isDarkGroup,
                regionType = finalRegionType,
                detectedLangCode = sorted.firstNotNullOfOrNull { it.detectedLangCode },
                safeBubbleBox = resolvedSafeBox,
                backgroundColorHex = bgHex
            )
        }

        // Order blocks naturally in page reading order with a page-scaled vertical band
        val refH = min(pageHeight, (pageWidth * 1.6f).toInt().coerceAtLeast(pageWidth)).coerceAtLeast(1)
        val bandH = (refH * 0.055f).toInt().coerceIn(36, 110)
        return if (isRtlReading) {
            out.sortedWith(
                compareBy<BlockExtraction> { it.box.top / bandH }
                    .thenByDescending { it.box.centerX }
            )
        } else {
            out.sortedWith(
                compareBy<BlockExtraction> { it.box.top / bandH }
                    .thenBy { it.box.centerX }
            )
        }
    }

    private fun sortHorizontalRows(group: List<RawTextLineCandidate>): List<RawTextLineCandidate> {
        if (group.size <= 1) return group
        val byY = group.sortedWith(compareBy<RawTextLineCandidate> { it.box.centerY }.thenBy { it.box.left })
        val rows = ArrayList<MutableList<RawTextLineCandidate>>()
        for (item in byY) {
            val row = rows.lastOrNull()
            if (row == null) {
                rows.add(mutableListOf(item))
                continue
            }
            val rowAnchorY = row.map { it.box.centerY }.average()
            val rowAvgH = row.map { it.box.height }.average().coerceAtLeast(1.0)
            val minH = min(item.box.height.toDouble(), rowAvgH)
            val rowTop = row.minOf { it.box.top }
            val rowBot = row.maxOf { it.box.bottom }
            val vOverlap = max(0, min(item.box.bottom, rowBot) - max(item.box.top, rowTop))
            val sameRow = abs(item.box.centerY - rowAnchorY) <= minH * 0.55 || vOverlap >= minH * 0.40
            if (sameRow) row.add(item) else rows.add(mutableListOf(item))
        }
        val out = ArrayList<RawTextLineCandidate>(group.size)
        rows.sortedBy { r -> r.map { it.box.centerY }.average() }.forEach { r ->
            out.addAll(r.sortedBy { it.box.left })
        }
        return out
    }

    private fun sortVerticalColumnsRtl(group: List<RawTextLineCandidate>): List<RawTextLineCandidate> {
        if (group.size <= 1) return group
        val byX = group.sortedWith(compareByDescending<RawTextLineCandidate> { it.box.centerX }.thenBy { it.box.top })
        val cols = ArrayList<MutableList<RawTextLineCandidate>>()
        for (item in byX) {
            val col = cols.lastOrNull()
            if (col == null) {
                cols.add(mutableListOf(item))
                continue
            }
            val colAnchorX = col.map { it.box.centerX }.average()
            val colAvgW = col.map { it.box.width }.average().coerceAtLeast(1.0)
            val minW = min(item.box.width.toDouble(), colAvgW)
            val sameCol = abs(item.box.centerX - colAnchorX) <= minW * 0.55
            if (sameCol) col.add(item) else cols.add(mutableListOf(item))
        }
        val out = ArrayList<RawTextLineCandidate>(group.size)
        cols.sortedByDescending { c -> c.map { it.box.centerX }.average() }.forEach { c ->
            out.addAll(c.sortedBy { it.box.top })
        }
        return out
    }

    /**
     * Detects consecutive non-SFX blocks that are likely two halves of a split speech bubble or
     * connected double-balloon so the AI translates them coherently in one thought.
     * Returns `blockId -> (continuesFromId, bubbleGroup)`.
     */
    fun detectContinuationLinks(
        indexed: List<Pair<String, BlockExtraction>>,
        pageWidth: Int,
        pageHeight: Int
    ): Map<String, Pair<String, Int>> {
        if (indexed.size <= 1) return emptyMap()
        val refW = pageWidth.coerceAtLeast(100)
        val refH = min(pageHeight, (refW * 1.6f).toInt().coerceAtLeast(refW)).coerceAtLeast(100)
        val links = LinkedHashMap<String, Pair<String, Int>>()
        val groupById = HashMap<String, Int>()
        var nextGroup = 1

        val terminalChars = setOf('.', '!', '?', '。', '！', '？', '」', '』', '"', '\'')
        for (i in 1 until indexed.size) {
            val (prevId, prev) = indexed[i - 1]
            val (currId, curr) = indexed[i]
            if (prev.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA ||
                curr.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA
            ) {
                continue
            }
            val prevText = prev.cleanedText.trim()
            val currText = curr.cleanedText.trim()
            if (prevText.isEmpty() || currText.isEmpty()) continue

            val dx = when {
                prev.box.right <= curr.box.left -> curr.box.left - prev.box.right
                curr.box.right <= prev.box.left -> prev.box.left - curr.box.right
                else -> 0
            }
            val dy = when {
                prev.box.bottom <= curr.box.top -> curr.box.top - prev.box.bottom
                curr.box.bottom <= prev.box.top -> prev.box.top - curr.box.bottom
                else -> 0
            }

            val explicitPrevCont = prevText.endsWith("...") || prevText.endsWith("…") ||
                prevText.endsWith(",") || prevText.endsWith("、") ||
                prevText.endsWith("-") || prevText.endsWith("—")
            val explicitCurrCont = currText.first().isLowerCase() ||
                currText.startsWith("...") || currText.startsWith("…") ||
                currText.startsWith("—") || currText.startsWith("-")
            val prevEndsMid = explicitPrevCont || prevText.last() !in terminalChars

            val isExplicit = explicitPrevCont || explicitCurrCont
            val maxDx = if (isExplicit) refW * 0.24f else refW * 0.18f
            val maxDy = if (isExplicit) refH * 0.16f else refH * 0.12f

            if ((isExplicit || prevEndsMid) && dx <= maxDx && dy <= maxDy) {
                val grp = groupById.getOrPut(prevId) { nextGroup++ }
                groupById[currId] = grp
                links[currId] = prevId to grp
            }
        }
        return links
    }
}

object MangaTranslationTextUtils {

    fun computePagePriorityOrder(pages: IntRange, anchorPage: Int): List<Int> {
        if (pages.isEmpty()) return emptyList()
        val clampedAnchor = anchorPage.coerceIn(pages.first, pages.last)
        return pages.sortedWith(
            compareBy<Int> { abs(it - clampedAnchor) }
                .thenBy { if (it >= clampedAnchor) 0 else 1 }
                .thenBy { it }
        )
    }

    fun normalizeOcrBlockText(rawText: String, isCjk: Boolean): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ""
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ""
        if (isCjk) {
            return lines.joinToString("").replace(Regex("\\s+"), " ").trim()
        }
        val sb = StringBuilder()
        for (i in lines.indices) {
            val line = lines[i]
            if (sb.isNotEmpty()) {
                val prev = sb[sb.length - 1]
                if (prev == '-' && line.firstOrNull()?.isLetter() == true) {
                    sb.deleteCharAt(sb.length - 1)
                } else {
                    sb.append(' ')
                }
            }
            sb.append(line)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun containsMeaningfulTranslatableText(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val letterCount = clean.count { it.isLetter() }
        if (letterCount == 0) return false
        if (clean.length == 1 && !isCjkChar(clean[0])) return false
        return true
    }

    fun isCjkLanguage(code: String?): Boolean {
        val norm = code?.lowercase(Locale.ROOT).orEmpty()
        return norm == "ja" || norm == "ko" || norm == "zh" || norm.startsWith("zh-")
    }

    fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x3040..0x30FF) ||
            (code in 0x31F0..0x31FF) ||
            (code in 0x4E00..0x9FFF) ||
            (code in 0x3400..0x4DBF) ||
            (code in 0xAC00..0xD7AF) ||
            (code in 0x1100..0x11FF) ||
            (code in 0xFF66..0xFF9F)
    }

    /** Returns true only when text actually contains CJK/Hangul characters or resolves to a CJK script. */
    fun hasCjkScript(text: String): Boolean {
        if (text.isBlank()) return false
        for (ch in text) {
            if (isCjkChar(ch)) return true
        }
        return false
    }

    fun isHangulDominant(text: String): Boolean {
        if (text.isBlank()) return false
        var hangul = 0
        var otherCjk = 0
        for (ch in text) {
            val c = ch.code
            when {
                c in 0xAC00..0xD7AF || c in 0x1100..0x11FF || c in 0x3130..0x318F -> hangul++
                c in 0x3040..0x30FF || c in 0x31F0..0x31FF ||
                    c in 0x4E00..0x9FFF || c in 0x3400..0x4DBF || c in 0xFF66..0xFF9F -> otherCjk++
            }
        }
        return hangul > 0 && hangul >= otherCjk
    }

    fun planMangaBatches(
        items: List<MangaBlockTranslationInput>,
        maxBlocksPerBatch: Int,
        maxCharsPerBatch: Int = Int.MAX_VALUE
    ): List<List<MangaBlockTranslationInput>> {
        if (items.isEmpty()) return emptyList()
        val safeMax = maxBlocksPerBatch.coerceIn(1, 200)
        val safeChars = maxCharsPerBatch.coerceAtLeast(200)
        val out = ArrayList<List<MangaBlockTranslationInput>>()
        var current = ArrayList<MangaBlockTranslationInput>()
        var chars = 0L
        for (item in items) {
            val itemLen = item.text.length.toLong()
            val exceeds = current.isNotEmpty() && (current.size >= safeMax || chars + itemLen > safeChars.toLong())
            val isLinkedToPrev = current.isNotEmpty() &&
                item.continuesFromId != null &&
                item.continuesFromId == current.last().id
            val charOverflowLimit = if (safeChars == Int.MAX_VALUE) Long.MAX_VALUE else (safeChars * 1.25).toLong()
            if (exceeds && !(isLinkedToPrev && current.size < safeMax + 2 && chars + itemLen <= charOverflowLimit)) {
                out.add(current)
                current = ArrayList()
                chars = 0L
            }
            current.add(item)
            chars += itemLen
        }
        if (current.isNotEmpty()) out.add(current)
        return out
    }

    fun detectScriptFromText(text: String): MangaOcrScript? {
        if (text.isBlank()) return null
        var hiraganaKatakana = 0
        var hangul = 0
        var cjkIdeograph = 0
        var latinLetters = 0
        for (ch in text) {
            val c = ch.code
            when {
                c in 0x3040..0x30FF || c in 0x31F0..0x31FF || c in 0xFF66..0xFF9F -> hiraganaKatakana++
                c in 0xAC00..0xD7AF || c in 0x1100..0x11FF -> hangul++
                c in 0x4E00..0x9FFF || c in 0x3400..0x4DBF -> cjkIdeograph++
                ch in 'A'..'Z' || ch in 'a'..'z' || (ch.isLetter() && c in 0x00C0..0x024F) -> latinLetters++
            }
        }
        return when {
            hangul >= 2 && hangul >= hiraganaKatakana -> MangaOcrScript.KOREAN
            hiraganaKatakana >= 2 -> MangaOcrScript.JAPANESE
            cjkIdeograph >= 3 && hiraganaKatakana == 0 && hangul == 0 -> MangaOcrScript.CHINESE
            latinLetters >= 3 -> MangaOcrScript.LATIN
            cjkIdeograph > 0 -> MangaOcrScript.JAPANESE
            else -> null
        }
    }

    fun scoreOcrCandidate(text: String, recognizerScript: MangaOcrScript): Float {
        if (text.isBlank()) return 0f
        var matchChars = 0
        var totalLetters = 0
        for (ch in text) {
            if (!ch.isLetterOrDigit()) continue
            totalLetters++
            val c = ch.code
            val matches = when (recognizerScript) {
                MangaOcrScript.JAPANESE -> (c in 0x3040..0x30FF || c in 0x4E00..0x9FFF || c in 0xFF66..0xFF9F)
                MangaOcrScript.KOREAN -> (c in 0xAC00..0xD7AF || c in 0x1100..0x11FF)
                MangaOcrScript.CHINESE -> (c in 0x4E00..0x9FFF || c in 0x3400..0x4DBF)
                MangaOcrScript.LATIN -> (ch.isLetter() && c < 0x0370)
            }
            if (matches) matchChars++
        }
        if (totalLetters == 0) return 0f
        if (recognizerScript == MangaOcrScript.LATIN) {
            val tokens = text.split(Regex("\\s+"))
                .map { tok -> tok.filter { it.isLetter() } }
                .filter { it.isNotEmpty() }
            val multiLetterChars = tokens.filter { it.length >= 2 }.sumOf { it.length }
            val singleCharTokens = tokens.count { it.length == 1 }
            if (multiLetterChars < 3 && singleCharTokens >= 1) {
                val purity = matchChars.toFloat() / totalLetters.toFloat()
                return purity * 12f
            }
        }
        val purity = matchChars.toFloat() / totalLetters.toFloat()
        val lengthBonus = min(matchChars, 80) * 0.25f
        val kanaBoost = if (recognizerScript == MangaOcrScript.JAPANESE) {
            val kanaCount = text.count { it.code in 0x3040..0x30FF }
            if (kanaCount >= 2) 12f else 0f
        } else 0f
        return purity * 40f + lengthBonus + kanaBoost
    }

    fun cleanForOfflineMlKit(text: String, isCjkSource: Boolean): String {
        var out = text.trim()
        if (out.isEmpty()) return ""
        out = out.replace(Regex("(?<!\\.)\\.\\.(?!\\.)"), "...")
        if (isCjkSource) {
            // Strip vertical-line / furigana stroke artifacts (e.g., |, ｜, stray i/l) inside CJK text
            out = out.replace(
                Regex("(?<=[\\u3040-\\u30FF\\u4E00-\\u9FFF\\uAC00-\\uD7AF])[|｜lI]+(?=[\\u3040-\\u30FF\\u4E00-\\u9FFF\\uAC00-\\uD7AF])"),
                ""
            )
            out = out.replace(Regex("[|｜]+"), "")
            // Remove stray single spaces between adjacent CJK characters so ML Kit reads full compounds
            out = out.replace(
                Regex("(?<=[\\u3040-\\u30FF\\u4E00-\\u9FFF])[ \\t]+(?=[\\u3040-\\u30FF\\u4E00-\\u9FFF])"),
                ""
            )
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }

    fun sampleBlockIsDark(bitmap: Bitmap, box: Rect): Boolean {
        val sampler = BitmapLuminanceSampler(bitmap)
        return MangaVisualBubbleSegmenter.sampleIsDarkBackground(
            sampler,
            MangaBox(box.left, box.top, box.right, box.bottom)
        )
    }

    fun clusterMangaTextBlocks(
        blocks: List<BlockExtraction>,
        bitmapWidth: Int,
        bitmapHeight: Int,
        strictBubbleSplit: Boolean = true,
        sampler: LuminanceSampler? = null
    ): List<BlockExtraction> {
        val rawLines = blocks.map {
            RawTextLineCandidate(
                box = it.box,
                text = it.cleanedText,
                angleDeg = it.rotationDeg,
                isCjk = it.isVertical || hasCjkScript(it.cleanedText),
                isVerticalLine = it.isVertical,
                isDarkBackground = it.isDarkBackground,
                regionType = it.regionType,
                detectedLangCode = it.detectedLangCode
            )
        }
        return MangaVisualBubbleSegmenter.segmentLineCandidates(
            candidates = rawLines,
            pageWidth = bitmapWidth,
            pageHeight = bitmapHeight,
            sampler = sampler,
            strictBubbleSplit = strictBubbleSplit
        )
    }
}

class MangaChapterTranslationCoordinator(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val isLowRam = FileParserService.isLowRamDevice(context)
    private val workerSemaphore = Semaphore(if (isLowRam) 4 else 6)
    private val ocrSemaphore = Semaphore(if (isLowRam) 2 else 3)
    private val clientMutex = Mutex()
    private val unregisterMemoryTrim = com.example.data.system.KuroMemoryPressureRegistry.register {
        scope.launch { closeCachedMlKitClients() }
    }
    private val cacheMutex = Mutex()
    private val pageClaimLock = Any()
    private val diskCache = MangaTranslationCache(context)
    private val remoteModelManager by lazy { RemoteModelManager.getInstance() }
    private val languageIdentifier: LanguageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.32f)
                .build()
        )
    }

    private val textRecognizers = ConcurrentHashMap<MangaOcrScript, TextRecognizer>()
    private val translators = ConcurrentHashMap<String, Translator>()

    private val _pageResults = MutableStateFlow<Map<Int, PageTranslationResult>>(emptyMap())
    val pageResults: StateFlow<Map<Int, PageTranslationResult>> = _pageResults.asStateFlow()

    private val _progress = MutableStateFlow(ChapterTranslationProgress())
    val progress: StateFlow<ChapterTranslationProgress> = _progress.asStateFlow()

    private val _modelStatuses = MutableStateFlow<Map<String, LanguageModelStatus>>(emptyMap())
    val modelStatuses: StateFlow<Map<String, LanguageModelStatus>> = _modelStatuses.asStateFlow()

    private val _providerAvailability = MutableStateFlow(ProviderAvailabilityState.READY_FREE)
    val providerAvailability: StateFlow<ProviderAvailabilityState> = _providerAvailability.asStateFlow()

    private val _progressUiVisibility = MutableStateFlow(MangaProgressUiVisibility.EXPANDED_MODAL)
    val progressUiVisibility: StateFlow<MangaProgressUiVisibility> = _progressUiVisibility.asStateFlow()

    private val _cacheInventory = MutableStateFlow(MangaCacheInventorySummary(0L, 0, 0, emptyList()))
    val cacheInventory: StateFlow<MangaCacheInventorySummary> = _cacheInventory.asStateFlow()

    private var activeMangaId: String = ""
    private var activeMangaTitle: String = ""
    private var activeChapterKey: String = ""
    private var activeChapterTitle: String = ""
    private var activeChapterRange: IntRange = 1..1
    private var activeSourceLang: String = "auto"
    private var activeTargetLang: String = "es"
    private var activeProviderProfile: TranslationProviderProfile = DEFAULT_TRANSLATION_PROVIDERS.first()
    private var activeApiKey: String = ""
    private var activeModelOverride: String = ""
    private var activeStrictBubbleSplit: Boolean = true
    private var activeBubbleMergeMode: MangaBubbleMergeMode = MangaBubbleMergeMode.BALANCED
    private var activeBlocksPerBatch: Int = 32
    private var activeUsePageContext: Boolean = true
    private var activeIsRtlReading: Boolean? = null
    private var activeLocalModelId: String = ""
    private var activeTranslateSfx: Boolean = true
    private var activeFallbackOffline: Boolean = true
    private var activeOfflineCacheEnabled: Boolean = false
    private var activeExperimentalMode: Boolean = false
    private var activeEnabled: Boolean = false
    private var activeAutoTranslate: Boolean = true
    private var wasExplicitlyCancelled: Boolean = false
    private var currentAnchorPage: Int = 1
    private var detectedChapterScript: MangaOcrScript? = null
    private var detectedChapterLangCode: String? = null
    private var activeJob: Job? = null
    private var activeSessionRef: ReaderDocumentSession? = null
    private var concurrencyController = AdaptiveConcurrencyController(
        maxUpperBound = if (isLowRam) 2 else 4,
        initialWorkers = if (isLowRam) 2 else 4
    )

    private val currentStage = MutableStateFlow(MangaTranslationStage.IDLE)
    private val analyzedPagesCounter = AtomicInteger(0)
    private val detectedBlocksCounter = AtomicInteger(0)
    private val translatedBlocksCounter = AtomicInteger(0)
    private val manualOverridesByPage = ConcurrentHashMap<Int, List<CachedManualBlockOverride>>()
    private val phraseTranslationCache = ConcurrentHashMap<String, String>()

    init {
        LocalProseTranslationManager.init(context.applicationContext)
        scope.launch {
            refreshDownloadedModels()
            refreshCacheInventory()
        }
    }

    fun refreshCacheInventory() {
        scope.launch(Dispatchers.IO) {
            _cacheInventory.value = diskCache.getCacheInventory()
        }
    }

    fun deleteCachedChapter(mangaId: String, chapterKey: String, targetLang: String) {
        if (mangaId == activeMangaId && chapterKey == activeChapterKey && targetLang.equals(activeTargetLang, ignoreCase = true)) {
            manualOverridesByPage.clear()
        }
        scope.launch(Dispatchers.IO) {
            diskCache.deleteChapterCache(mangaId, chapterKey, targetLang)
            _cacheInventory.value = diskCache.getCacheInventory()
        }
    }

    fun deleteCachedManga(mangaId: String) {
        scope.launch(Dispatchers.IO) {
            diskCache.deleteMangaCache(mangaId)
            _cacheInventory.value = diskCache.getCacheInventory()
        }
    }

    fun clearAllTranslationCache() {
        scope.launch(Dispatchers.IO) {
            diskCache.clearAllCache()
            _cacheInventory.value = diskCache.getCacheInventory()
        }
    }

    fun refreshAvailability() {
        _providerAvailability.value = UnifiedTranslationClient.checkAvailability(
            context = context,
            profile = activeProviderProfile,
            apiKey = activeApiKey,
            modelOverride = activeModelOverride
        )
    }

    /** Hides ONLY the modal dialog while keeping active background translation running. */
    fun closeProgressModal() {
        if (_progress.value.isActivelyWorking || _progress.value.processedCount > 0) {
            _progressUiVisibility.value = MangaProgressUiVisibility.COMPACT_TOP_BAR
        }
    }

    /** Collapses the compact top bar into a discreet corner pill without stopping translation. */
    fun hideCompactTopBar() {
        _progressUiVisibility.value = MangaProgressUiVisibility.HIDDEN_INDICATOR
    }

    /** Brings back the modal window or compact bar without restarting translation work. */
    fun restoreProgressUi(toExpandedModal: Boolean = true) {
        _progressUiVisibility.value = if (toExpandedModal) {
            MangaProgressUiVisibility.EXPANDED_MODAL
        } else {
            MangaProgressUiVisibility.COMPACT_TOP_BAR
        }
    }

    /**
     * Cancels pending/in-flight translation jobs while KEEPING all already translated pages
     * visible and preserving any saved offline cache.
     */
    fun cancelTranslationPreservingCompleted() {
        wasExplicitlyCancelled = true
        activeJob?.cancel()
        activeJob = null
        _pageResults.update { cur ->
            cur.filterValues {
                it.status == PageTranslationStatus.DONE || it.status == PageTranslationStatus.SKIPPED
            }
        }
        currentStage.value = MangaTranslationStage.IDLE
        _progressUiVisibility.value = MangaProgressUiVisibility.CANCELLED_SUMMARY
        scope.launch { closeCachedMlKitClients() }
        recomputeProgress(lastError = null)
    }

    fun resumeAfterCancellation() {
        if (!activeEnabled || activeSessionRef == null) return
        wasExplicitlyCancelled = false
        _progressUiVisibility.value = MangaProgressUiVisibility.EXPANDED_MODAL
        startChapterWorker(onlyAnchorPage = !activeAutoTranslate)
    }

    fun skipFailedPage(pageNumber: Int) {
        _pageResults.update { cur ->
            val next = cur.toMutableMap()
            next[pageNumber] = PageTranslationResult(
                pageNumber = pageNumber,
                status = PageTranslationStatus.SKIPPED,
                providerLabel = activeProviderProfile.name
            )
            next
        }
        recomputeProgress(lastError = null)
    }

    suspend fun refreshDownloadedModels() {
        val allLangs = MangaTranslationCatalog.getAllAvailableLanguages()
        val downloadedCodes = runCatching {
            awaitTask(remoteModelManager.getDownloadedModels(TranslateRemoteModel::class.java))
                .mapNotNull { it.language }
                .toSet()
        }.getOrDefault(emptySet())

        val currentMap = _modelStatuses.value
        val updated = LinkedHashMap<String, LanguageModelStatus>(allLangs.size)
        for (lang in allLangs) {
            val prev = currentMap[lang.code]
            updated[lang.code] = LanguageModelStatus(
                code = lang.code,
                labelEs = lang.labelEs,
                isDownloaded = lang.code in downloadedCodes,
                isDownloading = prev?.isDownloading == true,
                error = prev?.error
            )
        }
        _modelStatuses.value = updated
    }

    fun downloadLanguageModel(code: String) {
        val norm = MangaTranslationCatalog.normalizeMlKitCode(code) ?: return
        scope.launch {
            ensureLanguageModelDownloaded(norm)
        }
    }

    fun deleteLanguageModel(code: String) {
        val norm = MangaTranslationCatalog.normalizeMlKitCode(code) ?: return
        scope.launch {
            runCatching {
                val model = TranslateRemoteModel.Builder(norm).build()
                awaitTask(remoteModelManager.deleteDownloadedModel(model))
            }
            refreshDownloadedModels()
        }
    }

    private suspend fun ensureLanguageModelDownloaded(mlCode: String): Boolean {
        val current = _modelStatuses.value[mlCode]
        if (current?.isDownloaded == true) return true
        val model = TranslateRemoteModel.Builder(mlCode).build()
        val alreadyOnDevice = runCatching {
            awaitTask(remoteModelManager.isModelDownloaded(model))
        }.getOrDefault(false)
        if (alreadyOnDevice) {
            updateModelStatus(mlCode, isDownloaded = true, isDownloading = false, error = null)
            return true
        }
        updateModelStatus(mlCode, isDownloaded = false, isDownloading = true, error = null)
        return try {
            val conditions = DownloadConditions.Builder().build()
            awaitTask(remoteModelManager.download(model, conditions))
            updateModelStatus(mlCode, isDownloaded = true, isDownloading = false, error = null)
            true
        } catch (err: Throwable) {
            updateModelStatus(
                mlCode,
                isDownloaded = false,
                isDownloading = false,
                error = err.message ?: "No se pudo descargar el modelo (${MangaTranslationCatalog.labelForCode(mlCode)})."
            )
            false
        }
    }

    private suspend fun isLanguageModelAlreadyDownloaded(mlCode: String): Boolean {
        if (_modelStatuses.value[mlCode]?.isDownloaded == true) return true
        val model = TranslateRemoteModel.Builder(mlCode).build()
        return runCatching { awaitTask(remoteModelManager.isModelDownloaded(model)) }.getOrDefault(false)
    }

    private fun updateModelStatus(code: String, isDownloaded: Boolean, isDownloading: Boolean, error: String?) {
        val label = MangaTranslationCatalog.labelForCode(code)
        _modelStatuses.update { cur ->
            val next = cur.toMutableMap()
            next[code] = LanguageModelStatus(
                code = code,
                labelEs = label,
                isDownloaded = isDownloaded,
                isDownloading = isDownloading,
                error = error
            )
            next
        }
    }

    fun syncState(
        session: ReaderDocumentSession?,
        mangaId: String,
        mangaTitle: String,
        chapterKey: String,
        chapterTitle: String,
        chapterPages: IntRange,
        currentPage: Int,
        sourceLang: String,
        targetLang: String,
        isEnabled: Boolean,
        autoTranslate: Boolean,
        providerProfile: TranslationProviderProfile,
        apiKey: String = "",
        modelOverride: String = "",
        strictBubbleSplit: Boolean = true,
        translateSfx: Boolean = true,
        fallbackOffline: Boolean = true,
        offlineCacheEnabled: Boolean = false,
        blocksPerBatch: Int = 32,
        usePageContext: Boolean = true,
        bubbleMergeMode: String? = null,
        isRtlReading: Boolean? = null,
        localProseModelId: String = "",
        experimentalMode: Boolean = false
    ) {
        val cleanSource = sourceLang.trim().ifBlank { "auto" }
        val cleanTarget = MangaTranslationCatalog.normalizeMlKitCode(targetLang) ?: "es"
        val cleanModelOverride = modelOverride.trim()
        val cleanKey = apiKey.trim()
        val resolvedMergeMode = MangaBubbleMergeMode.fromSetting(bubbleMergeMode, strictBubbleSplit)
        val cleanBlocksPerBatch = blocksPerBatch.coerceIn(8, 160)
        val cleanLocalModel = localProseModelId.trim()

        val chapterChanged = chapterKey != activeChapterKey || mangaId != activeMangaId
        val localModelChanged = providerProfile.format == TranslationApiFormat.MLKIT_OFFLINE &&
            cleanLocalModel != activeLocalModelId
        val experimentalModeChanged = experimentalMode != activeExperimentalMode
        val providerOrConfigChanged = providerProfile.id != activeProviderProfile.id ||
            providerProfile.format != activeProviderProfile.format ||
            providerProfile.modelId != activeProviderProfile.modelId ||
            providerProfile.baseUrl != activeProviderProfile.baseUrl ||
            cleanModelOverride != activeModelOverride ||
            cleanKey != activeApiKey ||
            localModelChanged
        val langsOrRulesChanged = cleanSource != activeSourceLang ||
            cleanTarget != activeTargetLang ||
            providerOrConfigChanged ||
            strictBubbleSplit != activeStrictBubbleSplit ||
            resolvedMergeMode != activeBubbleMergeMode ||
            translateSfx != activeTranslateSfx ||
            experimentalModeChanged

        activeSessionRef = session
        activeMangaId = mangaId
        activeMangaTitle = mangaTitle
        currentAnchorPage = currentPage.coerceIn(chapterPages.first, chapterPages.last)
        activeFallbackOffline = fallbackOffline
        activeOfflineCacheEnabled = offlineCacheEnabled
        activeBlocksPerBatch = cleanBlocksPerBatch
        activeUsePageContext = usePageContext
        activeIsRtlReading = isRtlReading
        activeLocalModelId = cleanLocalModel

        val maxConc = UnifiedTranslationClient.recommendedMangaWorkerConcurrency(
            profile = providerProfile,
            isLowRamDevice = isLowRam,
            modelOverride = cleanModelOverride
        )
        if (providerOrConfigChanged || chapterChanged) {
            concurrencyController = AdaptiveConcurrencyController(
                maxUpperBound = maxConc,
                initialWorkers = maxConc
            )
        }

        activeProviderProfile = providerProfile
        activeApiKey = cleanKey
        activeModelOverride = cleanModelOverride
        refreshAvailability()

        if (chapterChanged || langsOrRulesChanged) {
            activeJob?.cancel()
            activeJob = null
            wasExplicitlyCancelled = false
            detectedChapterScript = null
            detectedChapterLangCode = null
            val langPairChanged = cleanSource != activeSourceLang || cleanTarget != activeTargetLang
            if (langPairChanged || chapterChanged) {
                if (phraseTranslationCache.size > 2500) phraseTranslationCache.clear()
            }
            activeChapterKey = chapterKey
            activeChapterTitle = chapterTitle
            activeChapterRange = chapterPages
            activeSourceLang = cleanSource
            activeTargetLang = cleanTarget
            activeStrictBubbleSplit = strictBubbleSplit
            activeBubbleMergeMode = resolvedMergeMode
            activeTranslateSfx = translateSfx
            activeExperimentalMode = experimentalMode
            analyzedPagesCounter.set(0)
            detectedBlocksCounter.set(0)
            translatedBlocksCounter.set(0)
            currentStage.value = MangaTranslationStage.IDLE
            _pageResults.value = emptyMap()
            if (isEnabled) {
                _progressUiVisibility.value = MangaProgressUiVisibility.EXPANDED_MODAL
            }
            recomputeProgress(missingModels = emptyList(), lastError = null)
        } else {
            activeChapterTitle = chapterTitle
            activeChapterRange = chapterPages
        }

        val wasEnabled = activeEnabled
        val wasAuto = activeAutoTranslate
        activeEnabled = isEnabled
        activeAutoTranslate = autoTranslate

        if (!isEnabled || session == null) {
            stopAndClearSession()
            return
        }

        if (!wasEnabled && isEnabled) {
            wasExplicitlyCancelled = false
            _progressUiVisibility.value = MangaProgressUiVisibility.EXPANDED_MODAL
        }

        if (wasExplicitlyCancelled && !chapterChanged && !langsOrRulesChanged && wasEnabled) {
            return
        }

        // Pre-populate session results from persistent offline cache and/or saved manual edits
        if (_pageResults.value.isEmpty() || chapterChanged || langsOrRulesChanged || !wasEnabled) {
            scope.launch(Dispatchers.IO) {
                val overrides = diskCache.loadManualOverridesForChapter(mangaId, chapterKey, cleanTarget)
                val groupedOverrides = overrides.groupBy { it.pageNumber }
                if (chapterKey == activeChapterKey) {
                    manualOverridesByPage.clear()
                    manualOverridesByPage.putAll(groupedOverrides)
                }

                val cachedMap = if (offlineCacheEnabled) {
                    diskCache.loadAllCachedPagesForChapter(mangaId, chapterKey, cleanTarget)
                } else {
                    emptyMap()
                }
                val manualPagesMap = diskCache.loadManualEditedPagesForChapter(mangaId, chapterKey, cleanTarget)
                val combined = LinkedHashMap<Int, PageTranslationResult>(cachedMap.size + manualPagesMap.size)
                cachedMap.forEach { (p, r) -> combined[p] = r }
                manualPagesMap.forEach { (p, r) ->
                    val existing = combined[p]
                    if (existing == null || r.blocks.any { it.isManuallyEdited }) {
                        combined[p] = applyOverridesToPageResult(r, groupedOverrides[p].orEmpty())
                    }
                }
                if (groupedOverrides.isNotEmpty()) {
                    combined.keys.toList().forEach { p ->
                        val ov = groupedOverrides[p].orEmpty()
                        if (ov.isNotEmpty()) {
                            combined[p]?.let { combined[p] = applyOverridesToPageResult(it, ov) }
                        }
                    }
                }

                if (combined.isNotEmpty() && chapterKey == activeChapterKey && activeEnabled) {
                    var cachedBlocks = 0
                    var cachedPages = 0
                    combined.values.forEach { res ->
                        if (res.status == PageTranslationStatus.DONE && res.pageNumber in activeChapterRange) {
                            cachedPages++
                            cachedBlocks += res.blocks.size
                        }
                    }
                    _pageResults.update { cur ->
                        val merged = cur.toMutableMap()
                        combined.forEach { (p, r) ->
                            val curPage = merged[p]
                            if (curPage == null || r.blocks.any { it.isManuallyEdited }) {
                                merged[p] = r
                            }
                        }
                        merged
                    }
                    if (analyzedPagesCounter.get() == 0 && cachedPages > 0) {
                        analyzedPagesCounter.set(cachedPages)
                        detectedBlocksCounter.set(cachedBlocks)
                        translatedBlocksCounter.set(cachedBlocks)
                    }
                    recomputeProgress()
                }
                if (activeEnabled && activeAutoTranslate && activeJob?.isActive != true && !wasExplicitlyCancelled) {
                    startChapterWorker(onlyAnchorPage = false)
                } else if (activeEnabled && !activeAutoTranslate && _pageResults.value[currentAnchorPage]?.status != PageTranslationStatus.DONE && !wasExplicitlyCancelled) {
                    startChapterWorker(onlyAnchorPage = true)
                }
            }
            return
        }

        if (autoTranslate && (chapterChanged || langsOrRulesChanged || !wasEnabled || !wasAuto || activeJob?.isActive != true)) {
            startChapterWorker(onlyAnchorPage = false)
        } else if (!autoTranslate && (!wasEnabled || chapterChanged || langsOrRulesChanged)) {
            startChapterWorker(onlyAnchorPage = true)
        }
    }

    /**
     * Immediately stops active translation coroutines, dismisses progress indicators,
     * removes session overlays, and releases temporary resources cleanly (second tap on FAB).
     */
    fun stopAndClearSession() {
        activeEnabled = false
        wasExplicitlyCancelled = false
        activeJob?.cancel()
        activeJob = null
        currentStage.value = MangaTranslationStage.IDLE
        _progressUiVisibility.value = MangaProgressUiVisibility.EXPANDED_MODAL
        analyzedPagesCounter.set(0)
        detectedBlocksCounter.set(0)
        translatedBlocksCounter.set(0)
        _pageResults.value = emptyMap()
        LocalProseTranslationManager.unloadModelAsync()
        scope.launch { closeCachedMlKitClients() }
        recomputeProgress(lastError = null)
    }

    fun onVisiblePageChanged(pageNumber: Int) {
        val clamped = pageNumber.coerceIn(activeChapterRange.first, activeChapterRange.last)
        currentAnchorPage = clamped
        if (activeEnabled && activeSessionRef != null && !wasExplicitlyCancelled) {
            val currentStatus = _pageResults.value[clamped]?.status
            if (currentStatus == null || currentStatus == PageTranslationStatus.PENDING) {
                if (activeJob?.isActive != true) {
                    startChapterWorker(onlyAnchorPage = !activeAutoTranslate)
                }
            }
        }
    }

    fun hasManualEditsInChapter(): Boolean {
        if (manualOverridesByPage.values.any { it.isNotEmpty() }) return true
        return _pageResults.value.values.any { page -> page.blocks.any { it.isManuallyEdited } }
    }

    fun hasManualEditsInPage(pageNumber: Int): Boolean {
        if (!manualOverridesByPage[pageNumber].isNullOrEmpty()) return true
        return _pageResults.value[pageNumber]?.blocks?.any { it.isManuallyEdited } == true
    }

    /**
     * Immediately updates a single translated block's text in-place without re-running OCR or AI,
     * preserving geometry/style and persisting across sessions for this manga/chapter/page/language.
     */
    fun updateBlockTranslation(pageNumber: Int, blockId: String, newTranslatedText: String) {
        val currentPageResult = _pageResults.value[pageNumber] ?: return
        var editedBlock: TranslatedTextBlockOverlay? = null
        val updatedBlocks = currentPageResult.blocks.map { blk ->
            if (blk.id == blockId) {
                blk.copy(
                    translatedText = newTranslatedText,
                    isManuallyEdited = true
                ).also { editedBlock = it }
            } else {
                blk
            }
        }
        val targetBlock = editedBlock ?: return
        val updatedPageResult = currentPageResult.copy(blocks = updatedBlocks)

        _pageResults.update { cur ->
            val next = cur.toMutableMap()
            next[pageNumber] = updatedPageResult
            next
        }

        val now = System.currentTimeMillis()
        manualOverridesByPage.compute(pageNumber) { _, list ->
            val base = list.orEmpty().filterNot { it.blockId == targetBlock.id }
            base + CachedManualBlockOverride(
                pageNumber = pageNumber,
                blockId = targetBlock.id,
                originalText = targetBlock.originalText,
                editedText = targetBlock.translatedText,
                normLeft = targetBlock.normLeft,
                normTop = targetBlock.normTop,
                normRight = targetBlock.normRight,
                normBottom = targetBlock.normBottom,
                updatedAtMs = now
            )
        }

        val mId = activeMangaId
        val mTitle = activeMangaTitle
        val cKey = activeChapterKey
        val cTitle = activeChapterTitle
        val tLang = activeTargetLang
        val totalP = (activeChapterRange.last - activeChapterRange.first + 1).coerceAtLeast(1)
        val saveOffline = activeOfflineCacheEnabled
        scope.launch(Dispatchers.IO) {
            diskCache.saveManualEditedPageAndOverride(
                mangaId = mId,
                mangaTitle = mTitle,
                chapterKey = cKey,
                chapterTitle = cTitle,
                targetLang = tLang,
                totalPages = totalP,
                result = updatedPageResult,
                editedBlock = targetBlock,
                alsoSaveToOfflineCache = saveOffline
            )
            if (saveOffline) {
                _cacheInventory.value = diskCache.getCacheInventory()
            }
        }
    }

    fun translateCurrentPageNow(pageNumber: Int, overwriteManualEdits: Boolean = false) {
        val session = activeSessionRef ?: return
        currentAnchorPage = pageNumber.coerceIn(activeChapterRange.first, activeChapterRange.last)
        if (!activeEnabled) return
        wasExplicitlyCancelled = false
        scope.launch {
            if (overwriteManualEdits) {
                manualOverridesByPage.remove(currentAnchorPage)
            }
            cacheMutex.withLock {
                _pageResults.update { cur ->
                    val next = cur.toMutableMap()
                    next.remove(currentAnchorPage)
                    next
                }
            }
            processSinglePage(
                session = session,
                pageNumber = currentAnchorPage,
                bypassCacheRead = true,
                preserveManualEdits = !overwriteManualEdits
            )
        }
    }

    fun retryChapterOrErrors(onlyFailed: Boolean = false, overwriteManualEdits: Boolean = false) {
        if (!activeEnabled || activeSessionRef == null) return
        wasExplicitlyCancelled = false
        val mId = activeMangaId
        val cKey = activeChapterKey
        val tLang = activeTargetLang
        scope.launch {
            if (!onlyFailed && overwriteManualEdits) {
                manualOverridesByPage.clear()
                withContext(Dispatchers.IO) {
                    diskCache.clearManualEditsForChapter(mId, cKey, tLang)
                }
            }
            cacheMutex.withLock {
                _pageResults.update { cur ->
                    if (onlyFailed) {
                        cur.filterValues {
                            it.status == PageTranslationStatus.DONE || it.status == PageTranslationStatus.SKIPPED
                        }
                    } else {
                        analyzedPagesCounter.set(0)
                        detectedBlocksCounter.set(0)
                        translatedBlocksCounter.set(0)
                        emptyMap()
                    }
                }
            }
            recomputeProgress(lastError = null)
            startChapterWorker(onlyAnchorPage = !activeAutoTranslate)
        }
    }

    private fun startChapterWorker(onlyAnchorPage: Boolean) {
        val session = activeSessionRef ?: return
        val launchMangaId = activeMangaId
        val launchChapterKey = activeChapterKey
        val launchSource = activeSourceLang
        val launchTarget = activeTargetLang
        val launchProfile = activeProviderProfile
        val launchKey = activeApiKey
        val launchModelOverride = activeModelOverride
        val range = activeChapterRange

        activeJob?.cancel()
        activeJob = scope.launch {
            val avail = UnifiedTranslationClient.checkAvailability(
                context = context,
                profile = launchProfile,
                apiKey = launchKey,
                modelOverride = launchModelOverride
            )
            _providerAvailability.value = avail

            val isOnlineReady = avail == ProviderAvailabilityState.READY_FREE ||
                avail == ProviderAvailabilityState.READY_EXTERNAL
            val isOfflineSelected = launchProfile.format == TranslationApiFormat.MLKIT_OFFLINE
            val hasActiveLocalLlm = LocalProseTranslationManager.activeSpecOrNull(launchModelOverride) != null
            val hasAnyReadyLocalLlm = hasActiveLocalLlm ||
                (LocalProseTranslationManager.autoFallbackEnabled.value &&
                    LocalProseTranslationManager.readyModelIds().isNotEmpty())

            if (!isOfflineSelected && !isOnlineReady) {
                val canOfflineBackup = activeFallbackOffline &&
                    avail == ProviderAvailabilityState.NO_INTERNET &&
                    (hasAnyReadyLocalLlm || isLanguageModelAlreadyDownloaded(launchTarget))
                if (!canOfflineBackup) {
                    val msg = when (avail) {
                        ProviderAvailabilityState.MISSING_KEY ->
                            "Falta clave API para «${launchProfile.name}». Configúrala en Ajustes → Traductor o usa el servicio gratuito integrado."
                        ProviderAvailabilityState.MISSING_MODEL ->
                            "Falta escribir el identificador del modelo manual para «${launchProfile.name}»."
                        ProviderAvailabilityState.BAD_URL ->
                            "La URL del proveedor «${launchProfile.name}» no es válida."
                        ProviderAvailabilityState.NO_INTERNET ->
                            "Sin conexión a internet para «${launchProfile.name}»."
                        else -> avail.labelEs
                    }
                    recomputeProgress(lastError = msg)
                    return@launch
                }
            }

            if (isOfflineSelected && !hasAnyReadyLocalLlm) {
                val targetReady = ensureLanguageModelDownloaded(launchTarget)
                if (!targetReady) {
                    recomputeProgress(
                        missingModels = listOf(launchTarget),
                        lastError = "Descarga el paquete de ${MangaTranslationCatalog.labelForCode(launchTarget)} o un modelo IA local en Traductor → Modelos."
                    )
                    return@launch
                }
                val explicitSrc = MangaTranslationCatalog.normalizeMlKitCode(launchSource)
                if (explicitSrc != null && explicitSrc != launchTarget) {
                    val srcReady = ensureLanguageModelDownloaded(explicitSrc)
                    if (!srcReady) {
                        recomputeProgress(
                            missingModels = listOf(explicitSrc),
                            lastError = "Descarga el paquete de ${MangaTranslationCatalog.labelForCode(explicitSrc)} o un modelo IA local en Traductor → Modelos."
                        )
                        return@launch
                    }
                }
            }

            if (onlyAnchorPage) {
                val anchor = claimNextPendingPage(range, onlyAnchorPage = true, expectedChapterKey = launchChapterKey)
                if (anchor != null) {
                    processSinglePage(session, anchor, bypassCacheRead = false)
                }
            } else {
                val workerSlots = concurrencyController.maxUpperBoundLimit().coerceIn(1, 8)
                coroutineScope {
                    List(workerSlots) {
                        async {
                            while (isActive) {
                                ensureActive()
                                if (launchMangaId != activeMangaId ||
                                    launchChapterKey != activeChapterKey ||
                                    launchSource != activeSourceLang ||
                                    launchTarget != activeTargetLang ||
                                    launchProfile.id != activeProviderProfile.id ||
                                    !activeEnabled ||
                                    wasExplicitlyCancelled
                                ) {
                                    break
                                }
                                concurrencyController.awaitCooldownIfNeeded()
                                val nextPage = claimNextPendingPage(
                                    range = range,
                                    onlyAnchorPage = false,
                                    expectedChapterKey = launchChapterKey
                                ) ?: break
                                processSinglePage(session, nextPage, bypassCacheRead = false)
                            }
                        }
                    }.awaitAll()
                }
            }

            if (launchChapterKey == activeChapterKey && activeEnabled) {
                currentStage.value = MangaTranslationStage.IDLE
                recomputeProgress()
            }
            if (!onlyAnchorPage) {
                closeCachedMlKitClients()
            }
        }
    }

    private fun claimNextPendingPage(
        range: IntRange,
        onlyAnchorPage: Boolean,
        expectedChapterKey: String
    ): Int? = synchronized(pageClaimLock) {
        if (expectedChapterKey != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return@synchronized null
        val snapshot = _pageResults.value
        val ordered = if (onlyAnchorPage) {
            listOf(currentAnchorPage.coerceIn(range.first, range.last))
        } else {
            MangaTranslationTextUtils.computePagePriorityOrder(range, currentAnchorPage)
        }
        val candidate = ordered.firstOrNull { pageNum ->
            val st = snapshot[pageNum]?.status
            st == null || st == PageTranslationStatus.PENDING
        } ?: return@synchronized null

        _pageResults.update { cur ->
            val curSt = cur[candidate]?.status
            if (curSt != null && curSt != PageTranslationStatus.PENDING) return@update cur
            val next = cur.toMutableMap()
            next[candidate] = PageTranslationResult(
                pageNumber = candidate,
                status = PageTranslationStatus.PROCESSING,
                providerLabel = activeProviderProfile.name
            )
            next
        }
        candidate
    }

    private fun updateStage(stage: MangaTranslationStage) {
        currentStage.value = stage
        recomputeProgress()
    }

    private suspend fun processSinglePage(
        session: ReaderDocumentSession,
        pageNumber: Int,
        bypassCacheRead: Boolean,
        preserveManualEdits: Boolean = true
    ) {
        val mangaIdAtStart = activeMangaId
        val chapterKeyAtStart = activeChapterKey
        val sourceAtStart = activeSourceLang
        val targetAtStart = activeTargetLang
        val cacheEnabledAtStart = activeOfflineCacheEnabled
        val profileAtStart = activeProviderProfile
        val apiKeyAtStart = activeApiKey
        val modelOverrideAtStart = activeModelOverride
        val blocksPerBatchAtStart = activeBlocksPerBatch
        val usePageContextAtStart = activeUsePageContext
        val mergeModeAtStart = activeBubbleMergeMode
        val isRtlPrefAtStart = activeIsRtlReading
        val experimentalModeAtStart = activeExperimentalMode

        workerSemaphore.withPermit {
            if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return@withPermit

            val existing = _pageResults.value[pageNumber]
            if (!bypassCacheRead &&
                (existing?.status == PageTranslationStatus.DONE ||
                    existing?.status == PageTranslationStatus.SKIPPED)
            ) {
                return@withPermit
            }
            if (!bypassCacheRead && existing?.status == PageTranslationStatus.ERROR) {
                return@withPermit
            }

            _pageResults.update { cur ->
                val next = cur.toMutableMap()
                next[pageNumber] = PageTranslationResult(
                    pageNumber = pageNumber,
                    status = PageTranslationStatus.PROCESSING,
                    providerLabel = profileAtStart.name
                )
                next
            }
            updateStage(MangaTranslationStage.ANALYZING_PAGE)

            var prepared: PreparedMangaAnalysisBitmap? = null
            try {
                // Step 0: Check offline persistent cache when enabled (returns immediately offline!)
                if (!bypassCacheRead && cacheEnabledAtStart) {
                    val cached = withContext(Dispatchers.IO) {
                        diskCache.loadCachedPage(mangaIdAtStart, chapterKeyAtStart, targetAtStart, pageNumber)
                    }
                    if (cached != null) {
                        if (chapterKeyAtStart == activeChapterKey && activeEnabled && !wasExplicitlyCancelled) {
                            analyzedPagesCounter.incrementAndGet()
                            detectedBlocksCounter.addAndGet(cached.blocks.size)
                            translatedBlocksCounter.addAndGet(cached.blocks.size)
                            _pageResults.update { cur ->
                                val next = cur.toMutableMap()
                                next[pageNumber] = cached
                                next
                            }
                            updateStage(MangaTranslationStage.APPLYING_TRANSLATIONS)
                        }
                        return@withPermit
                    }
                }

                // Step 1: Decode and inspect dimensions/ratio without altering original image
                val rawBitmap = withTimeout(18_000L) {
                    session.loadPage(pageNumber)
                } ?: throw TranslationFailureException(
                    category = TranslationErrorCategory.IMAGE_INCOMPATIBLE,
                    userMessageEs = "No se pudo decodificar la página $pageNumber.",
                    retryable = true
                )
                if (rawBitmap.isRecycled || rawBitmap.width <= 0 || rawBitmap.height <= 0) {
                    throw TranslationFailureException(
                        category = TranslationErrorCategory.IMAGE_INCOMPATIBLE,
                        userMessageEs = "La imagen de la página $pageNumber no es válida.",
                        retryable = false
                    )
                }

                prepared = withContext(Dispatchers.Default) {
                    AdaptiveMangaImageProcessor.prepareAnalysisBitmap(rawBitmap)
                }
                val workingBitmap = prepared.bitmap
                val inspection = prepared.inspection

                if (inspection.needsTiling) {
                    updateStage(MangaTranslationStage.HANDLING_INCOMPATIBLE_IMAGE)
                }

                val sampler = withContext(Dispatchers.Default) {
                    FastPageLuminanceGrid.fromBitmap(workingBitmap)
                }

                // Step 2: Detect all text regions & lines using ML Kit OCR (adaptive tiled or single pass)
                updateStage(MangaTranslationStage.DETECTING_TEXT_REGIONS)

                val allRawCandidates = ArrayList<RawTextLineCandidate>()
                var primaryScript = MangaOcrScript.JAPANESE

                if (inspection.needsTiling) {
                    val scriptCharWeights = ConcurrentHashMap<MangaOcrScript, AtomicInteger>()
                    val tileResults = java.util.Collections.synchronizedList(ArrayList<RawTextLineCandidate>())

                    suspend fun processOneTile(tile: TileRegionSpec) {
                        if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return
                        ocrSemaphore.withPermit {
                            if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return@withPermit
                            var tileBmp: Bitmap? = null
                            try {
                                tileBmp = withContext(Dispatchers.Default) {
                                    AdaptiveMangaImageProcessor.createTileBitmap(workingBitmap, tile)
                                }
                                val inputImage = withContext(Dispatchers.Default) {
                                    InputImage.fromBitmap(tileBmp, 0)
                                }
                                val (visionText, ocrScript) = withTimeout(14_000L) {
                                    runOcrWithAutoSelection(inputImage, sourceAtStart)
                                }
                                val tileCandidates = extractCandidatesFromVisionText(
                                    visionText = visionText,
                                    ocrScript = ocrScript,
                                    sampler = sampler,
                                    tileSpec = tile,
                                    analysisWidth = workingBitmap.width,
                                    analysisHeight = workingBitmap.height
                                )
                                if (tileCandidates.isNotEmpty()) {
                                    val weight = tileCandidates.sumOf { it.text.length }.coerceAtLeast(1)
                                    scriptCharWeights.computeIfAbsent(ocrScript) { AtomicInteger(0) }.addAndGet(weight)
                                    tileResults.addAll(tileCandidates)
                                }
                            } finally {
                                if (tileBmp != null && !tileBmp.isRecycled) {
                                    tileBmp.recycle()
                                }
                            }
                        }
                    }

                    // Run tile #0 first if script is unknown so remaining tiles skip redundant 4-script probing
                    val firstTile = inspection.tiles.first()
                    if (sourceAtStart == "auto" && detectedChapterScript == null && inspection.tiles.size > 1) {
                        processOneTile(firstTile)
                        coroutineScope {
                            inspection.tiles.drop(1).map { tile ->
                                async { processOneTile(tile) }
                            }.awaitAll()
                        }
                    } else {
                        coroutineScope {
                            inspection.tiles.map { tile ->
                                async { processOneTile(tile) }
                            }.awaitAll()
                        }
                    }
                    allRawCandidates.addAll(tileResults)
                    primaryScript = scriptCharWeights.maxByOrNull { it.value.get() }?.key
                        ?: detectedChapterScript
                        ?: MangaOcrScript.JAPANESE
                } else {
                    val (visionText, ocrScript) = ocrSemaphore.withPermit {
                        val inputImage = withContext(Dispatchers.Default) {
                            InputImage.fromBitmap(workingBitmap, 0)
                        }
                        withTimeout(16_000L) {
                            runOcrWithAutoSelection(inputImage, sourceAtStart)
                        }
                    }
                    primaryScript = ocrScript
                    allRawCandidates.addAll(
                        extractCandidatesFromVisionText(
                            visionText = visionText,
                            ocrScript = ocrScript,
                            sampler = sampler,
                            tileSpec = null,
                            analysisWidth = workingBitmap.width,
                            analysisHeight = workingBitmap.height
                        )
                    )
                }

                if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) {
                    return@withPermit
                }

                // Experimental Mode: fast unclaimed bubble / dark-box / midtone-caption rescue pass
                val rescuedRawCandidates = if (experimentalModeAtStart) {
                    runExperimentalMissedRegionRescuePass(
                        workingBitmap = workingBitmap,
                        sampler = sampler,
                        existingCandidates = allRawCandidates,
                        primaryScript = primaryScript,
                        sourceSetting = sourceAtStart,
                        chapterKeyAtStart = chapterKeyAtStart
                    )
                } else {
                    emptyList()
                }
                val fusedRawCandidates = if (rescuedRawCandidates.isNotEmpty()) {
                    ExperimentalMangaVisionEngine.fuseMultiPassCandidates(allRawCandidates, rescuedRawCandidates)
                } else {
                    allRawCandidates
                }

                // Step 3: Deduplicate any overlapping candidates & segment bubbles with connected-component regions
                updateStage(MangaTranslationStage.SEPARATING_DIALOGUES)
                val deduplicatedCandidates = AdaptiveMangaImageProcessor.deduplicateTileCandidates(fusedRawCandidates)

                val effectiveIsRtl = when {
                    primaryScript == MangaOcrScript.KOREAN -> false
                    isRtlPrefAtStart != null -> isRtlPrefAtStart
                    else -> primaryScript == MangaOcrScript.JAPANESE || primaryScript == MangaOcrScript.CHINESE
                }
                val analysisWidth = workingBitmap.width.coerceAtLeast(1)
                val analysisHeight = workingBitmap.height.coerceAtLeast(1)

                val segmentedBlocks = MangaVisualBubbleSegmenter.segmentLineCandidates(
                    candidates = deduplicatedCandidates,
                    pageWidth = analysisWidth,
                    pageHeight = analysisHeight,
                    sampler = sampler,
                    strictBubbleSplit = mergeModeAtStart == MangaBubbleMergeMode.STRICT,
                    mergeMode = mergeModeAtStart,
                    isRtlReading = effectiveIsRtl
                ).let { list ->
                    if (activeTranslateSfx) list else list.filter { it.regionType != MangaTextRegionType.SFX_ONOMATOPOEIA }
                }

                // Release intermediate analysis bitmap immediately before network/LLM translation awaits
                prepared?.let { owned ->
                    if (owned.ownsBitmap && !owned.bitmap.isRecycled) {
                        owned.bitmap.recycle()
                    }
                }
                prepared = null

                analyzedPagesCounter.incrementAndGet()
                detectedBlocksCounter.addAndGet(segmentedBlocks.size)

                if (segmentedBlocks.isEmpty()) {
                    val emptyDone = PageTranslationResult(
                        pageNumber = pageNumber,
                        status = PageTranslationStatus.DONE,
                        blocks = emptyList(),
                        detectedLanguageCode = detectedChapterLangCode,
                        providerLabel = profileAtStart.name
                    )
                    if (chapterKeyAtStart == activeChapterKey && activeEnabled && !wasExplicitlyCancelled) {
                        _pageResults.update { cur ->
                            val next = cur.toMutableMap()
                            next[pageNumber] = emptyDone
                            next
                        }
                        if (cacheEnabledAtStart) {
                            withContext(Dispatchers.IO) {
                                diskCache.savePage(
                                    mangaId = mangaIdAtStart,
                                    mangaTitle = activeMangaTitle,
                                    chapterKey = chapterKeyAtStart,
                                    chapterTitle = activeChapterTitle,
                                    targetLang = targetAtStart,
                                    totalPages = (activeChapterRange.last - activeChapterRange.first + 1).coerceAtLeast(1),
                                    result = emptyDone
                                )
                                _cacheInventory.value = diskCache.getCacheInventory()
                            }
                        }
                        recomputeProgress()
                    }
                    return@withPermit
                }

                // Step 4: Detect original language when possible & assign unique block IDs
                val resolvedSourceCode = resolveSourceLanguageCode(
                    sourceSetting = sourceAtStart,
                    ocrScript = primaryScript,
                    sampleTexts = segmentedBlocks.map { it.cleanedText }
                )
                if (resolvedSourceCode != null && sourceAtStart == "auto") {
                    detectedChapterLangCode = resolvedSourceCode
                    detectedChapterScript = MangaTranslationCatalog.scriptForLanguageCode(resolvedSourceCode)
                }

                val effectiveSource = resolvedSourceCode ?: when (primaryScript) {
                    MangaOcrScript.JAPANESE -> "ja"
                    MangaOcrScript.KOREAN -> "ko"
                    MangaOcrScript.CHINESE -> "zh"
                    MangaOcrScript.LATIN -> "en"
                }

                val indexedInputs = segmentedBlocks.mapIndexed { idx, extraction ->
                    "p${pageNumber}_b$idx" to extraction
                }

                val blocksOut = ArrayList<TranslatedTextBlockOverlay>(segmentedBlocks.size)
                var usedProviderLabel = profileAtStart.name

                val continuationLinks = MangaVisualBubbleSegmenter.detectContinuationLinks(
                    indexed = indexedInputs,
                    pageWidth = analysisWidth,
                    pageHeight = analysisHeight
                )
                val pageContext = if (usePageContextAtStart) {
                    buildPreviousPageContext(pageNumber)
                } else {
                    null
                }
                val payloadInputs = indexedInputs.map { (id, item) ->
                    val link = continuationLinks[id]
                    MangaBlockTranslationInput(
                        id = id,
                        text = item.cleanedText,
                        regionType = item.regionType.name,
                        detectedSourceLang = effectiveSource,
                        continuesFromId = link?.first,
                        bubbleGroup = link?.second
                    )
                }
                val offlineProfile = DEFAULT_TRANSLATION_PROVIDERS.firstOrNull { it.id == MLKIT_OFFLINE_PROVIDER_ID }
                    ?: profileAtStart.copy(id = MLKIT_OFFLINE_PROVIDER_ID, format = TranslationApiFormat.MLKIT_OFFLINE)

                if (effectiveSource == targetAtStart) {
                    indexedInputs.forEach { (id, item) ->
                        blocksOut += buildOverlayBlock(
                            blockId = id,
                            extraction = item,
                            translatedText = item.cleanedText,
                            detectedLang = effectiveSource,
                            analysisWidth = analysisWidth,
                            analysisHeight = analysisHeight
                        )
                    }
                } else if (profileAtStart.format == TranslationApiFormat.MLKIT_OFFLINE) {
                    val activeLocalSpec = LocalProseTranslationManager.activeSpecOrNull(modelOverrideAtStart)
                    val allowLocalFallback = LocalProseTranslationManager.autoFallbackEnabled.value
                    if (activeLocalSpec != null) {
                        usedProviderLabel = "Local (${activeLocalSpec.shortName})"
                        updateStage(MangaTranslationStage.SENDING_TEXTS)
                        val (accumulated, localErr) = translateInputsWithBatchesAndRetry(
                            profile = profileAtStart,
                            apiKey = "",
                            modelOverride = modelOverrideAtStart,
                            sourceLang = effectiveSource,
                            targetLang = targetAtStart,
                            payloadInputs = payloadInputs,
                            initialContext = pageContext,
                            maxBlocksPerBatch = payloadInputs.size.coerceAtLeast(1),
                            recordConcurrency = false,
                            experimentalCoherence = experimentalModeAtStart
                        )
                        if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) {
                            return@withPermit
                        }
                        val missingInputs = indexedInputs.filterNot { (id, _) ->
                            !accumulated[id].isNullOrBlank()
                        }
                        if (missingInputs.isEmpty()) {
                            updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)
                            appendTranslatedBlocks(indexedInputs, accumulated, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                        } else if (allowLocalFallback &&
                            isLanguageModelAlreadyDownloaded(targetAtStart) &&
                            isLanguageModelAlreadyDownloaded(effectiveSource)
                        ) {
                            appendTranslatedBlocks(indexedInputs, accumulated, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                            val rescued = translateWithOfflineMlKit(
                                chapterKeyAtStart = chapterKeyAtStart,
                                effectiveSource = effectiveSource,
                                targetAtStart = targetAtStart,
                                indexedInputs = missingInputs,
                                analysisWidth = analysisWidth,
                                analysisHeight = analysisHeight,
                                pageNumber = pageNumber,
                                primaryError = localErr
                            ) ?: return@withPermit
                            blocksOut.addAll(rescued)
                            if (accumulated.isEmpty()) usedProviderLabel = "ML Kit (Respaldo)"
                        } else if (accumulated.isNotEmpty()) {
                            updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)
                            appendTranslatedBlocks(indexedInputs, accumulated, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                            emitPartialPageError(
                                pageNumber = pageNumber,
                                chapterKeyAtStart = chapterKeyAtStart,
                                effectiveSource = effectiveSource,
                                providerLabel = "$usedProviderLabel (Parcial)",
                                blocksOut = blocksOut,
                                error = localErr
                            )
                            return@withPermit
                        } else {
                            throw localErr ?: TranslationFailureException(
                                category = TranslationErrorCategory.LOCAL_ERROR,
                                userMessageEs = "No se pudo traducir con «${activeLocalSpec.shortName}».",
                                retryable = true
                            )
                        }
                    } else {
                        val fallbackSpec = if (allowLocalFallback) {
                            LocalProseModelCatalog.pickBestFallbackModel(
                                readyModelIds = LocalProseTranslationManager.readyModelIds(),
                                sourceLang = effectiveSource,
                                targetLang = targetAtStart
                            )
                        } else null
                        val mlKitPacksReady = if (isLanguageModelAlreadyDownloaded(effectiveSource) &&
                            isLanguageModelAlreadyDownloaded(targetAtStart)
                        ) {
                            true
                        } else if (fallbackSpec != null && !UnifiedTranslationClient.isInternetAvailable(context)) {
                            false
                        } else {
                            ensureLanguageModelDownloaded(effectiveSource) &&
                                ensureLanguageModelDownloaded(targetAtStart)
                        }
                        if (mlKitPacksReady) {
                            usedProviderLabel = "ML Kit (Sin conexión)"
                            val translatedOffline = translateWithOfflineMlKit(
                                chapterKeyAtStart = chapterKeyAtStart,
                                effectiveSource = effectiveSource,
                                targetAtStart = targetAtStart,
                                indexedInputs = indexedInputs,
                                analysisWidth = analysisWidth,
                                analysisHeight = analysisHeight,
                                pageNumber = pageNumber,
                                primaryError = null
                            )
                            if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) {
                                return@withPermit
                            }
                            if (translatedOffline != null) {
                                blocksOut.addAll(translatedOffline)
                            } else if (fallbackSpec != null) {
                                val fallbackTag = LocalProseModelCatalog.toModelTag(fallbackSpec.id)
                                usedProviderLabel = "Local (${fallbackSpec.shortName})"
                                val (accumulated, fbErr) = translateInputsWithBatchesAndRetry(
                                    profile = offlineProfile,
                                    apiKey = "",
                                    modelOverride = fallbackTag,
                                    sourceLang = effectiveSource,
                                    targetLang = targetAtStart,
                                    payloadInputs = payloadInputs,
                                    initialContext = pageContext,
                                    maxBlocksPerBatch = payloadInputs.size.coerceAtLeast(1),
                                    recordConcurrency = false
                                )
                                if (accumulated.isEmpty()) throw fbErr ?: TranslationFailureException(
                                    category = TranslationErrorCategory.LOCAL_ERROR,
                                    userMessageEs = "No se pudo traducir sin conexión.",
                                    retryable = true
                                )
                                appendTranslatedBlocks(indexedInputs, accumulated, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                            } else {
                                return@withPermit
                            }
                        } else if (fallbackSpec != null) {
                            val fallbackTag = LocalProseModelCatalog.toModelTag(fallbackSpec.id)
                            usedProviderLabel = "Local (${fallbackSpec.shortName})"
                            updateStage(MangaTranslationStage.SENDING_TEXTS)
                            val (accumulated, fbErr) = translateInputsWithBatchesAndRetry(
                                profile = offlineProfile,
                                apiKey = "",
                                modelOverride = fallbackTag,
                                sourceLang = effectiveSource,
                                targetLang = targetAtStart,
                                payloadInputs = payloadInputs,
                                initialContext = pageContext,
                                maxBlocksPerBatch = payloadInputs.size.coerceAtLeast(1),
                                recordConcurrency = false
                            )
                            if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) {
                                return@withPermit
                            }
                            if (accumulated.isEmpty()) {
                                throw fbErr ?: TranslationFailureException(
                                    category = TranslationErrorCategory.LOCAL_ERROR,
                                    userMessageEs = "No se pudo traducir con «${fallbackSpec.shortName}».",
                                    retryable = true
                                )
                            }
                            updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)
                            appendTranslatedBlocks(indexedInputs, accumulated, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                        } else {
                            // Emit clean missing-model error via existing helper
                            translateWithOfflineMlKit(
                                chapterKeyAtStart = chapterKeyAtStart,
                                effectiveSource = effectiveSource,
                                targetAtStart = targetAtStart,
                                indexedInputs = indexedInputs,
                                analysisWidth = analysisWidth,
                                analysisHeight = analysisHeight,
                                pageNumber = pageNumber,
                                primaryError = null
                            )
                            return@withPermit
                        }
                    }
                } else {
                    // Step 8: Send ID-tagged texts in context-aware batches (content only, NEVER coordinates)
                    // In Experimental mode, keep the entire page together in one ordered coherent scene block!
                    val coherentBatchSize = if (experimentalModeAtStart) {
                        max(blocksPerBatchAtStart, payloadInputs.size.coerceAtLeast(1))
                    } else {
                        blocksPerBatchAtStart
                    }
                    updateStage(MangaTranslationStage.SENDING_TEXTS)
                    val (accumulatedPartialMap, providerError) = translateInputsWithBatchesAndRetry(
                        profile = profileAtStart,
                        apiKey = apiKeyAtStart,
                        modelOverride = modelOverrideAtStart,
                        sourceLang = sourceAtStart,
                        targetLang = targetAtStart,
                        payloadInputs = payloadInputs,
                        initialContext = pageContext,
                        maxBlocksPerBatch = coherentBatchSize,
                        recordConcurrency = true,
                        experimentalCoherence = experimentalModeAtStart
                    )

                    if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) {
                        return@withPermit
                    }

                    val missingIndexed = indexedInputs.filterNot { (id, _) ->
                        !accumulatedPartialMap[id].isNullOrBlank()
                    }
                    val readyBackupLlm = if (activeFallbackOffline) {
                        LocalProseTranslationManager.activeSpecOrNull("")
                            ?: LocalProseModelCatalog.pickBestFallbackModel(
                                readyModelIds = LocalProseTranslationManager.readyModelIds(),
                                sourceLang = effectiveSource,
                                targetLang = targetAtStart
                            )
                    } else null

                    if (missingIndexed.isEmpty() && providerError == null) {
                        updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)
                        usedProviderLabel = profileAtStart.name
                        appendTranslatedBlocks(indexedInputs, accumulatedPartialMap, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                    } else if (activeFallbackOffline && readyBackupLlm != null && missingIndexed.isNotEmpty()) {
                        val missingPayloads = payloadInputs.filter { accumulatedPartialMap[it.id].isNullOrBlank() }
                        val backupCtx = buildSurroundingRetryContext(payloadInputs, accumulatedPartialMap, pageContext)
                        val backupTag = LocalProseModelCatalog.toModelTag(readyBackupLlm.id)
                        val (backupMap, _) = translateInputsWithBatchesAndRetry(
                            profile = offlineProfile,
                            apiKey = "",
                            modelOverride = backupTag,
                            sourceLang = effectiveSource,
                            targetLang = targetAtStart,
                            payloadInputs = missingPayloads,
                            initialContext = backupCtx,
                            maxBlocksPerBatch = missingPayloads.size.coerceAtLeast(1),
                            recordConcurrency = false
                        )
                        if (backupMap.isNotEmpty()) {
                            usedProviderLabel = "${readyBackupLlm.shortName} (Respaldo)"
                            val combinedMap = LinkedHashMap(accumulatedPartialMap).apply { putAll(backupMap) }
                            updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)
                            appendTranslatedBlocks(indexedInputs, combinedMap, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                        } else if (isLanguageModelAlreadyDownloaded(targetAtStart) && isLanguageModelAlreadyDownloaded(effectiveSource)) {
                            usedProviderLabel = "ML Kit (Respaldo)"
                            appendTranslatedBlocks(indexedInputs, accumulatedPartialMap, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                            val translatedOffline = translateWithOfflineMlKit(
                                chapterKeyAtStart = chapterKeyAtStart,
                                effectiveSource = effectiveSource,
                                targetAtStart = targetAtStart,
                                indexedInputs = missingIndexed,
                                analysisWidth = analysisWidth,
                                analysisHeight = analysisHeight,
                                pageNumber = pageNumber,
                                primaryError = providerError
                            ) ?: return@withPermit
                            blocksOut.addAll(translatedOffline)
                        } else if (accumulatedPartialMap.isNotEmpty()) {
                            appendTranslatedBlocks(indexedInputs, accumulatedPartialMap, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                            emitPartialPageError(pageNumber, chapterKeyAtStart, effectiveSource, "${profileAtStart.name} (Parcial)", blocksOut, providerError)
                            return@withPermit
                        } else {
                            throw providerError ?: TranslationFailureException(
                                category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                                userMessageEs = "No se pudo traducir con «${profileAtStart.name}».",
                                retryable = true
                            )
                        }
                    } else if (activeFallbackOffline && isLanguageModelAlreadyDownloaded(targetAtStart) && isLanguageModelAlreadyDownloaded(effectiveSource)) {
                        usedProviderLabel = "ML Kit (Respaldo)"
                        appendTranslatedBlocks(indexedInputs, accumulatedPartialMap, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                        if (missingIndexed.isNotEmpty()) {
                            val translatedOffline = translateWithOfflineMlKit(
                                chapterKeyAtStart = chapterKeyAtStart,
                                effectiveSource = effectiveSource,
                                targetAtStart = targetAtStart,
                                indexedInputs = missingIndexed,
                                analysisWidth = analysisWidth,
                                analysisHeight = analysisHeight,
                                pageNumber = pageNumber,
                                primaryError = providerError
                            ) ?: return@withPermit
                            blocksOut.addAll(translatedOffline)
                        }
                    } else if (accumulatedPartialMap.isNotEmpty()) {
                        updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)
                        appendTranslatedBlocks(indexedInputs, accumulatedPartialMap, effectiveSource, analysisWidth, analysisHeight, blocksOut)
                        emitPartialPageError(pageNumber, chapterKeyAtStart, effectiveSource, "${profileAtStart.name} (Parcial)", blocksOut, providerError)
                        return@withPermit
                    } else {
                        throw providerError ?: TranslationFailureException(
                            category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                            userMessageEs = "No se pudo traducir con «${profileAtStart.name}».",
                            retryable = true
                        )
                    }
                }

                // Apply preserved manual overrides cleanly without silently overwriting user edits
                val finalBlocks = if (preserveManualEdits) {
                    val pageOverrides = manualOverridesByPage[pageNumber].orEmpty()
                    if (pageOverrides.isEmpty()) {
                        blocksOut
                    } else {
                        blocksOut.map { blk ->
                            val matched = findMatchingManualOverride(blk, pageOverrides)
                            if (matched != null) {
                                blk.copy(
                                    translatedText = matched.editedText,
                                    isManuallyEdited = true
                                )
                            } else {
                                blk
                            }
                        }
                    }
                } else {
                    blocksOut
                }

                // Step 10: Apply translations to page & optionally persist to cache
                updateStage(MangaTranslationStage.APPLYING_TRANSLATIONS)
                translatedBlocksCounter.addAndGet(finalBlocks.size)

                val pageDone = PageTranslationResult(
                    pageNumber = pageNumber,
                    status = PageTranslationStatus.DONE,
                    blocks = finalBlocks,
                    detectedLanguageCode = effectiveSource,
                    fromCache = false,
                    providerLabel = usedProviderLabel
                )

                if (chapterKeyAtStart == activeChapterKey && activeEnabled && !wasExplicitlyCancelled) {
                    _pageResults.update { cur ->
                        val next = cur.toMutableMap()
                        next[pageNumber] = pageDone
                        next
                    }
                    if (cacheEnabledAtStart) {
                        withContext(Dispatchers.IO) {
                            diskCache.savePage(
                                mangaId = mangaIdAtStart,
                                mangaTitle = activeMangaTitle,
                                chapterKey = chapterKeyAtStart,
                                chapterTitle = activeChapterTitle,
                                targetLang = targetAtStart,
                                totalPages = (activeChapterRange.last - activeChapterRange.first + 1).coerceAtLeast(1),
                                result = pageDone
                            )
                            _cacheInventory.value = diskCache.getCacheInventory()
                        }
                    }
                    recomputeProgress(lastError = null)
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                val readable = when (t) {
                    is TranslationFailureException -> t.userMessageEs
                    is OutOfMemoryError -> "Imagen demasiado pesada en pág. $pageNumber (memoria insuficiente)."
                    else -> t.message ?: "Error al traducir página $pageNumber"
                }
                if (chapterKeyAtStart == activeChapterKey) {
                    _pageResults.update { cur ->
                        val next = cur.toMutableMap()
                        next[pageNumber] = PageTranslationResult(
                            pageNumber = pageNumber,
                            status = PageTranslationStatus.ERROR,
                            errorMessage = readable,
                            providerLabel = profileAtStart.name
                        )
                        next
                    }
                    recomputeProgress(lastError = readable)
                }
            } finally {
                val bmp = prepared?.bitmap
                if (prepared?.ownsBitmap == true && bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        }
    }

    private suspend fun translateInputsWithBatchesAndRetry(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        payloadInputs: List<MangaBlockTranslationInput>,
        initialContext: BookTranslationContext?,
        maxBlocksPerBatch: Int,
        recordConcurrency: Boolean,
        experimentalCoherence: Boolean = false
    ): Pair<LinkedHashMap<String, String>, Throwable?> {
        val accumulated = LinkedHashMap<String, String>(payloadInputs.size)
        val normSrcKey = sourceLang.trim().lowercase(Locale.ROOT)
        val normTgtKey = targetLang.trim().lowercase(Locale.ROOT)
        val dupGroups = LinkedHashMap<String, MutableList<MangaBlockTranslationInput>>()
        val uniqueInputs = ArrayList<MangaBlockTranslationInput>(payloadInputs.size)
        val safeCacheFlags = HashMap<String, Boolean>(payloadInputs.size)

        // 1. Safe cross-page phrase cache lookup (NEVER caches ambiguous pronouns or split-bubble halves!)
        for (item in payloadInputs) {
            val cleanText = item.text.trim()
            if (cleanText.isEmpty()) continue
            val isCacheSafe = CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(item)
            safeCacheFlags[item.id] = isCacheSafe
            val cacheKey = if (isCacheSafe) "$normSrcKey\u0000$normTgtKey\u0000$cleanText" else null
            val cached = cacheKey?.let { phraseTranslationCache[it] }
            if (!cached.isNullOrBlank()) {
                accumulated[item.id] = cached
                continue
            }
            val groupKey = if (isCacheSafe) {
                "${item.detectedSourceLang ?: normSrcKey}\u0000$cleanText"
            } else {
                // Keep context-sensitive/linked blocks distinct so each translates in context
                "${item.id}\u0000$cleanText"
            }
            val list = dupGroups.getOrPut(groupKey) { ArrayList(2) }
            if (list.isEmpty()) {
                uniqueInputs.add(item)
            }
            list.add(item)
        }
        if (uniqueInputs.isEmpty()) {
            return accumulated to null
        }

        // 2. Experimental block-chain joining for non-LLM machine translators (Google GTX):
        //    translates split/linked bubbles together as one natural sentence, then splits cleanly back!
        val chainByRepId = HashMap<String, CoherentMangaBlockEngine.CoherentDialogueChain>()
        val dispatchInputs = if (experimentalCoherence && profile.format == TranslationApiFormat.FREE_BUILTIN) {
            val chains = CoherentMangaBlockEngine.groupCoherentChains(uniqueInputs)
            chains.map { chain ->
                if (chain.isLinkedChain) {
                    val rep = chain.items.first()
                    val joinedId = "__chain_${rep.id}"
                    chainByRepId[joinedId] = chain
                    rep.copy(
                        id = joinedId,
                        text = CoherentMangaBlockEngine.buildJoinedChainPrompt(chain),
                        continuesFromId = null,
                        bubbleGroup = null
                    )
                } else {
                    chain.items.first()
                }
            }
        } else {
            uniqueInputs
        }

        val effectiveMaxBatch = if (experimentalCoherence) {
            max(maxBlocksPerBatch, dispatchInputs.size.coerceAtLeast(1))
        } else {
            maxBlocksPerBatch
        }
        val batches = MangaTranslationTextUtils.planMangaBatches(dispatchInputs, effectiveMaxBatch)
        val rollingTail = ArrayDeque<String>(6)
        var lastError: Throwable? = null

        fun storeTranslation(repId: String, value: String) {
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) return
            val chain = chainByRepId[repId]
            if (chain != null) {
                CoherentMangaBlockEngine.splitTranslatedChain(cleanVal, chain).forEach { (origId, partTx) ->
                    if (partTx.isNotBlank()) accumulated[origId] = partTx
                }
                return
            }
            accumulated[repId] = cleanVal
            val repItem = uniqueInputs.firstOrNull { it.id == repId } ?: return
            val cleanText = repItem.text.trim()
            val isCacheSafe = safeCacheFlags[repId] == true
            if (isCacheSafe) {
                if (phraseTranslationCache.size >= 3000) {
                    val iter = phraseTranslationCache.keys.iterator()
                    var removed = 0
                    while (iter.hasNext() && removed < 400) {
                        iter.next()
                        iter.remove()
                        removed++
                    }
                }
                phraseTranslationCache["$normSrcKey\u0000$normTgtKey\u0000$cleanText"] = cleanVal
                val groupKey = "${repItem.detectedSourceLang ?: normSrcKey}\u0000$cleanText"
                dupGroups[groupKey]?.forEach { dup ->
                    accumulated[dup.id] = cleanVal
                }
            }
        }

        for (batch in batches) {
            val batchContext = if (rollingTail.isNotEmpty()) {
                BookTranslationContext(
                    previousContextExcerpt = rollingTail.joinToString("\n").takeLast(520),
                    previousContextIsTranslated = true,
                    glossary = initialContext?.glossary.orEmpty()
                )
            } else {
                initialContext
            }

            var batchErr: Throwable? = null
            for (attempt in 0..1) {
                if (attempt > 0) {
                    updateStage(MangaTranslationStage.RETRYING_TASK)
                    if (recordConcurrency) concurrencyController.awaitCooldownIfNeeded()
                }
                val remaining = batch.filter { item ->
                    val chain = chainByRepId[item.id]
                    if (chain != null) {
                        chain.items.any { accumulated[it.id].isNullOrBlank() }
                    } else {
                        accumulated[item.id].isNullOrBlank()
                    }
                }
                if (remaining.isEmpty()) {
                    batchErr = null
                    break
                }
                val reqContext = if (attempt > 0) {
                    buildSurroundingRetryContext(payloadInputs, accumulated, batchContext)
                } else {
                    batchContext
                }
                val reqStart = System.currentTimeMillis()
                val res = UnifiedTranslationClient.translateMangaBlocks(
                    profile = profile,
                    apiKey = apiKey,
                    modelOverride = modelOverride,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    blocks = remaining,
                    contextWindow = reqContext
                )
                val latencyMs = (System.currentTimeMillis() - reqStart).coerceAtLeast(1L)
                if (res.isSuccess) {
                    if (recordConcurrency) concurrencyController.recordSuccess(latencyMs)
                    res.getOrNull().orEmpty().forEach { (k, v) ->
                        if (v.isNotBlank()) storeTranslation(k, v)
                    }
                    batchErr = null
                    break
                } else {
                    val err = res.exceptionOrNull()!!
                    (err as? PartialTranslationException)?.partialTranslations?.forEach { (k, v) ->
                        if (v.isNotBlank()) storeTranslation(k, v)
                    }
                    batchErr = err
                    if (recordConcurrency) concurrencyController.recordFailure(err)
                    val txErr = err as? TranslationFailureException
                    if (txErr == null || !txErr.retryable || attempt >= 1) {
                        break
                    }
                }
            }

            for (item in batch) {
                if (item.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA.name) continue
                val chain = chainByRepId[item.id]
                val tx = if (chain != null) {
                    chain.items.mapNotNull { accumulated[it.id]?.trim()?.takeIf(String::isNotEmpty) }
                        .joinToString(" ")
                        .trim()
                } else {
                    accumulated[item.id]?.trim().orEmpty()
                }
                if (tx.isNotEmpty()) {
                    if (rollingTail.size >= 5) rollingTail.removeFirst()
                    rollingTail.addLast(tx)
                }
            }
            if (batchErr != null) {
                lastError = batchErr
                val txErr = batchErr as? TranslationFailureException
                if (txErr != null && !txErr.retryable) break
            }
        }
        return accumulated to lastError
    }

    private fun buildPreviousPageContext(pageNumber: Int): BookTranslationContext? {
        val snapshot = _pageResults.value
        val prevPages = listOf(pageNumber - 1, pageNumber - 2, pageNumber - 3)
            .mapNotNull { p -> snapshot[p]?.takeIf { it.status == PageTranslationStatus.DONE && it.blocks.isNotEmpty() } }
        val candidate = prevPages.firstOrNull() ?: return null
        val lines = candidate.blocks
            .filter { it.regionType != MangaTextRegionType.SFX_ONOMATOPOEIA && it.translatedText.isNotBlank() }
            .takeLast(8)
            .mapIndexed { idx, b -> "${idx + 1}. ${b.translatedText.trim()}" }
        if (lines.isEmpty()) return null
        val glossary = if (activeExperimentalMode) {
            val pairs = prevPages.flatMap { pg ->
                pg.blocks
                    .filter { it.regionType != MangaTextRegionType.SFX_ONOMATOPOEIA }
                    .map { it.originalText to it.translatedText }
            }
            CoherentMangaBlockEngine.buildMiniConsistencyGlossary(pairs, maxEntries = 12)
        } else {
            emptyMap()
        }
        val excerpt = lines.joinToString("\n").takeLast(640)
        return if (excerpt.isNotBlank()) {
            BookTranslationContext(
                previousContextExcerpt = excerpt,
                previousContextIsTranslated = true,
                glossary = glossary
            )
        } else null
    }

    private fun buildSurroundingRetryContext(
        payloadInputs: List<MangaBlockTranslationInput>,
        translatedMap: Map<String, String>,
        fallback: BookTranslationContext?
    ): BookTranslationContext? {
        val lines = payloadInputs.mapNotNull { item ->
            if (item.regionType == MangaTextRegionType.SFX_ONOMATOPOEIA.name) return@mapNotNull null
            translatedMap[item.id]?.trim()?.takeIf { it.isNotEmpty() }
        }.take(8)
        if (lines.isEmpty()) return fallback
        return BookTranslationContext(
            previousContextExcerpt = lines.joinToString("\n").takeLast(620),
            previousContextIsTranslated = true
        )
    }

    private fun appendTranslatedBlocks(
        indexedInputs: List<Pair<String, BlockExtraction>>,
        translatedMap: Map<String, String>,
        effectiveSource: String,
        analysisWidth: Int,
        analysisHeight: Int,
        out: MutableList<TranslatedTextBlockOverlay>
    ) {
        indexedInputs.forEach { (id, item) ->
            val translated = translatedMap[id]?.trim()
            if (!translated.isNullOrBlank()) {
                out += buildOverlayBlock(
                    blockId = id,
                    extraction = item,
                    translatedText = translated,
                    detectedLang = effectiveSource,
                    analysisWidth = analysisWidth,
                    analysisHeight = analysisHeight
                )
            }
        }
    }

    private fun emitPartialPageError(
        pageNumber: Int,
        chapterKeyAtStart: String,
        effectiveSource: String,
        providerLabel: String,
        blocksOut: List<TranslatedTextBlockOverlay>,
        error: Throwable?
    ) {
        val partialResult = PageTranslationResult(
            pageNumber = pageNumber,
            status = PageTranslationStatus.ERROR,
            blocks = blocksOut,
            detectedLanguageCode = effectiveSource,
            fromCache = false,
            errorMessage = (error as? TranslationFailureException)?.userMessageEs
                ?: error?.message
                ?: "Traducción parcial en página $pageNumber",
            providerLabel = providerLabel
        )
        if (chapterKeyAtStart == activeChapterKey && activeEnabled && !wasExplicitlyCancelled) {
            translatedBlocksCounter.addAndGet(blocksOut.size)
            _pageResults.update { cur ->
                val next = cur.toMutableMap()
                next[pageNumber] = partialResult
                next
            }
            recomputeProgress(lastError = partialResult.errorMessage)
        }
    }

    /**
     * Experimental ultra-intelligent rescue pass:
     * Scans the already-computed luminance grid in ~2–5 ms for unclaimed light speech bubbles,
     * dark narration boxes, and framed mid-tone captions, then runs tiny targeted OCR crops
     * (with adaptive contrast boost / luminance inversion / secondary-script fallback)
     * in parallel so zero text boxes are missed without slowing down normal OCR.
     */
    private suspend fun runExperimentalMissedRegionRescuePass(
        workingBitmap: Bitmap,
        sampler: LuminanceSampler,
        existingCandidates: List<RawTextLineCandidate>,
        primaryScript: MangaOcrScript,
        sourceSetting: String,
        chapterKeyAtStart: String
    ): List<RawTextLineCandidate> {
        val missedRegions = withContext(Dispatchers.Default) {
            ExperimentalMangaVisionEngine.findMissedBubbleRegions(
                sampler = sampler,
                existingCandidates = existingCandidates,
                maxRegions = if (isLowRam) 8 else 14
            )
        }
        if (missedRegions.isEmpty()) return emptyList()

        val analysisW = workingBitmap.width.coerceAtLeast(1)
        val analysisH = workingBitmap.height.coerceAtLeast(1)
        val rescueResults = java.util.Collections.synchronizedList(ArrayList<RawTextLineCandidate>())
        val secondaryScript = when (primaryScript) {
            MangaOcrScript.LATIN -> MangaOcrScript.JAPANESE
            else -> MangaOcrScript.LATIN
        }

        coroutineScope {
            missedRegions.mapIndexed { rIdx, region ->
                async(Dispatchers.Default) {
                    if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return@async
                    ocrSemaphore.withPermit {
                        if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return@withPermit
                        var cropBmp: Bitmap? = null
                        try {
                            cropBmp = ExperimentalMangaVisionEngine.createEnhancedCropBitmap(
                                source = workingBitmap,
                                box = region.cropBox,
                                invertLuminance = region.isDarkInterior,
                                boostContrast = true
                            ) ?: return@withPermit
                            val inputImg = InputImage.fromBitmap(cropBmp, 0)
                            val primaryRec = getOrCreateRecognizer(primaryScript)
                            var usedScript = primaryScript
                            var visionText = runCatching {
                                withTimeout(6_000L) { awaitTask(primaryRec.process(inputImg)) }
                            }.getOrNull()

                            // Secondary-script rescue on confirmed text-bearing bubble when primary script reads nothing
                            if ((visionText == null || visionText.text.isBlank()) && sourceSetting == "auto") {
                                val secRec = getOrCreateRecognizer(secondaryScript)
                                val secText = runCatching {
                                    withTimeout(5_000L) { awaitTask(secRec.process(inputImg)) }
                                }.getOrNull()
                                if (secText != null && secText.text.isNotBlank()) {
                                    visionText = secText
                                    usedScript = secondaryScript
                                }
                            }

                            val finalText = visionText ?: return@withPermit
                            val cropW = cropBmp.width.coerceAtLeast(1)
                            val cropH = cropBmp.height.coerceAtLeast(1)
                            val mappedBlockOffset = 900_000 + rIdx * 100
                            finalText.textBlocks.forEachIndexed { bIdx, block ->
                                val lines = block.lines
                                val mlId = mappedBlockOffset + bIdx
                                val targets = if (lines.isEmpty()) {
                                    val r = block.boundingBox
                                    if (r != null) listOf(Triple(r, block.text, averageLineAngle(block))) else emptyList()
                                } else {
                                    lines.mapNotNull { ln ->
                                        ln.boundingBox?.let { Triple(it, ln.text, ln.angle) }
                                    }
                                }
                                for ((rect, rawTxt, rawAngle) in targets) {
                                    if (rect.width() <= 6 || rect.height() <= 6) continue
                                    val mBox = ExperimentalMangaVisionEngine.mapCropBoxToAnalysisSpace(
                                        boxInCrop = MangaBox(rect.left, rect.top, rect.right, rect.bottom),
                                        cropRegion = region.cropBox,
                                        cropBitmapWidth = cropW,
                                        cropBitmapHeight = cropH,
                                        analysisWidth = analysisW,
                                        analysisHeight = analysisH
                                    )
                                    val isCjkGuess = usedScript != MangaOcrScript.LATIN ||
                                        MangaTranslationTextUtils.hasCjkScript(rawTxt)
                                    val cleaned = MangaTranslationTextUtils.normalizeOcrBlockText(rawTxt, isCjkGuess)
                                    val isSingleLetter = cleaned.length == 1 && cleaned[0].isLetter()
                                    if (!isSingleLetter && !MangaTranslationTextUtils.containsMeaningfulTranslatableText(cleaned)) continue
                                    val isVerticalLine = isCjkGuess && mBox.height > mBox.width * 1.38f
                                    val lineAngle = if (isVerticalLine) 0f else normalizeOcrLineAngle(rawAngle)
                                    rescueResults.add(
                                        RawTextLineCandidate(
                                            box = mBox,
                                            text = cleaned,
                                            angleDeg = lineAngle,
                                            isCjk = isCjkGuess,
                                            isVerticalLine = isVerticalLine,
                                            isDarkBackground = region.isDarkInterior,
                                            regionType = if (region.isFramedBox) {
                                                MangaTextRegionType.NARRATION_BOX
                                            } else {
                                                MangaTextRegionType.DIALOGUE_BUBBLE
                                            },
                                            mlBlockId = mlId
                                        )
                                    )
                                }
                            }
                        } finally {
                            if (cropBmp != null && !cropBmp.isRecycled) {
                                cropBmp.recycle()
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        return rescueResults.toList()
    }

    private fun extractCandidatesFromVisionText(
        visionText: Text,
        ocrScript: MangaOcrScript,
        sampler: LuminanceSampler,
        tileSpec: TileRegionSpec?,
        analysisWidth: Int,
        analysisHeight: Int
    ): List<RawTextLineCandidate> {
        val out = ArrayList<RawTextLineCandidate>()
        val tileBlockOffset = (tileSpec?.index ?: 0) * 10_000
        visionText.textBlocks.forEachIndexed { blockIdx, block ->
            val lines = block.lines
            val mlBlockId = tileBlockOffset + blockIdx
            if (lines.isEmpty()) {
                val rect = block.boundingBox ?: return@forEachIndexed
                if (rect.width() <= 6 || rect.height() <= 6) return@forEachIndexed
                val rawBox = MangaBox(rect.left, rect.top, rect.right, rect.bottom)
                val mBox = if (tileSpec != null) {
                    AdaptiveMangaImageProcessor.mapTileBoxToAnalysisSpace(rawBox, tileSpec, analysisWidth, analysisHeight)
                } else {
                    rawBox
                }
                val isCjkGuess = ocrScript != MangaOcrScript.LATIN ||
                    MangaTranslationTextUtils.hasCjkScript(block.text)
                val cleaned = MangaTranslationTextUtils.normalizeOcrBlockText(block.text, isCjkGuess)
                val isSingleLetter = cleaned.length == 1 && cleaned[0].isLetter()
                if (!isSingleLetter && !MangaTranslationTextUtils.containsMeaningfulTranslatableText(cleaned)) return@forEachIndexed
                val isVerticalLine = isCjkGuess && mBox.height > mBox.width * 1.38f
                val lineAngle = if (isVerticalLine) 0f else normalizeOcrLineAngle(averageLineAngle(block))
                val isDark = MangaVisualBubbleSegmenter.sampleIsDarkBackground(sampler, mBox)
                out += RawTextLineCandidate(
                    box = mBox,
                    text = cleaned,
                    angleDeg = lineAngle,
                    isCjk = isCjkGuess,
                    isVerticalLine = isVerticalLine,
                    isDarkBackground = isDark,
                    regionType = MangaTextRegionType.DIALOGUE_BUBBLE,
                    mlBlockId = mlBlockId
                )
            } else {
                for (line in lines) {
                    val rect = line.boundingBox ?: continue
                    if (rect.width() <= 5 || rect.height() <= 5) continue
                    val rawBox = MangaBox(rect.left, rect.top, rect.right, rect.bottom)
                    val mBox = if (tileSpec != null) {
                        AdaptiveMangaImageProcessor.mapTileBoxToAnalysisSpace(rawBox, tileSpec, analysisWidth, analysisHeight)
                    } else {
                        rawBox
                    }
                    val isCjkGuess = ocrScript != MangaOcrScript.LATIN ||
                        MangaTranslationTextUtils.hasCjkScript(line.text)
                    val cleaned = MangaTranslationTextUtils.normalizeOcrBlockText(line.text, isCjkGuess)
                    val isSingleLetter = cleaned.length == 1 && cleaned[0].isLetter()
                    if (!isSingleLetter && !MangaTranslationTextUtils.containsMeaningfulTranslatableText(cleaned)) continue
                    val isVerticalLine = isCjkGuess && mBox.height > mBox.width * 1.38f
                    val angle = if (isVerticalLine) 0f else normalizeOcrLineAngle(line.angle)
                    val isDark = MangaVisualBubbleSegmenter.sampleIsDarkBackground(sampler, mBox)
                    out += RawTextLineCandidate(
                        box = mBox,
                        text = cleaned,
                        angleDeg = angle,
                        isCjk = isCjkGuess,
                        isVerticalLine = isVerticalLine,
                        isDarkBackground = isDark,
                        regionType = MangaTextRegionType.DIALOGUE_BUBBLE,
                        mlBlockId = mlBlockId
                    )
                }
            }
        }
        return out
    }

    private suspend fun translateWithOfflineMlKit(
        chapterKeyAtStart: String,
        effectiveSource: String,
        targetAtStart: String,
        indexedInputs: List<Pair<String, BlockExtraction>>,
        analysisWidth: Int,
        analysisHeight: Int,
        pageNumber: Int,
        primaryError: Throwable?
    ): List<TranslatedTextBlockOverlay>? {
        updateStage(MangaTranslationStage.SENDING_TEXTS)
        val ready = ensureLanguageModelDownloaded(effectiveSource) && ensureLanguageModelDownloaded(targetAtStart)
        if (!ready) {
            val missing = listOf(effectiveSource)
            val errMsg = (primaryError as? TranslationFailureException)?.userMessageEs
                ?: primaryError?.message
                ?: "Falta modelo sin conexión (${MangaTranslationCatalog.labelForCode(effectiveSource)})"
            _pageResults.update { cur ->
                val next = cur.toMutableMap()
                next[pageNumber] = PageTranslationResult(
                    pageNumber = pageNumber,
                    status = PageTranslationStatus.ERROR,
                    errorMessage = errMsg
                )
                next
            }
            recomputeProgress(missingModels = missing, lastError = errMsg)
            return null
        }

        val translator = getOrCreateTranslator(effectiveSource, targetAtStart)
        val conditions = DownloadConditions.Builder().build()
        awaitTask(translator.downloadModelIfNeeded(conditions))
        updateStage(MangaTranslationStage.RECEIVING_TRANSLATIONS)

        val isCjkSource = MangaTranslationTextUtils.isCjkLanguage(effectiveSource)
        val blocksOut = java.util.Collections.synchronizedList(ArrayList<TranslatedTextBlockOverlay>(indexedInputs.size))
        coroutineScope {
            indexedInputs.map { (id, item) ->
                async(Dispatchers.IO) {
                    if (chapterKeyAtStart != activeChapterKey || !activeEnabled || wasExplicitlyCancelled) return@async
                    val mlKitInput = MangaTranslationTextUtils.cleanForOfflineMlKit(item.cleanedText, isCjkSource)
                        .ifBlank { item.cleanedText }
                    val translated = runCatching {
                        awaitTask(translator.translate(mlKitInput)).trim()
                    }.getOrNull().orEmpty()
                    if (translated.isNotBlank()) {
                        val overlay = buildOverlayBlock(
                            blockId = id,
                            extraction = item,
                            translatedText = translated,
                            detectedLang = effectiveSource,
                            analysisWidth = analysisWidth,
                            analysisHeight = analysisHeight
                        )
                        blocksOut.add(overlay)
                    }
                }
            }.awaitAll()
        }
        return blocksOut.toList()
    }

    private suspend fun runOcrWithAutoSelection(
        inputImage: InputImage,
        sourceSetting: String
    ): Pair<Text, MangaOcrScript> {
        if (sourceSetting != "auto") {
            val script = MangaTranslationCatalog.scriptForLanguageCode(sourceSetting)
            val result = awaitTask(getOrCreateRecognizer(script).process(inputImage))
            return result to script
        }

        val hintScript = detectedChapterScript
        if (hintScript != null) {
            val hintedResult = runCatching {
                awaitTask(getOrCreateRecognizer(hintScript).process(inputImage))
            }.getOrNull()
            val minHintScore = if (hintScript == MangaOcrScript.LATIN) 28f else 16f
            if (hintedResult != null &&
                MangaTranslationTextUtils.scoreOcrCandidate(hintedResult.text, hintScript) >= minHintScore
            ) {
                return hintedResult to hintScript
            }
        }

        val probeOrder = listOf(
            MangaOcrScript.JAPANESE,
            MangaOcrScript.KOREAN,
            MangaOcrScript.LATIN,
            MangaOcrScript.CHINESE
        )
        var bestResult: Text? = null
        var bestScript = MangaOcrScript.JAPANESE
        var bestScore = -1f

        for (script in probeOrder) {
            val res = runCatching {
                awaitTask(getOrCreateRecognizer(script).process(inputImage))
            }.getOrNull() ?: continue
            val sc = MangaTranslationTextUtils.scoreOcrCandidate(res.text, script)
            if (sc > bestScore) {
                bestScore = sc
                bestResult = res
                bestScript = script
            }
            if (sc >= 38f) break
        }

        if (bestResult != null && bestScore >= 20f) {
            detectedChapterScript = bestScript
            return bestResult to bestScript
        }
        val fallback = bestResult ?: awaitTask(getOrCreateRecognizer(MangaOcrScript.LATIN).process(inputImage))
        return fallback to bestScript
    }

    private suspend fun resolveSourceLanguageCode(
        sourceSetting: String,
        ocrScript: MangaOcrScript,
        sampleTexts: List<String>
    ): String? {
        MangaTranslationCatalog.normalizeMlKitCode(sourceSetting)?.let { return it }

        val combined = sampleTexts
            .sortedByDescending { it.length }
            .take(5)
            .joinToString(" ")
            .trim()
        if (combined.isNotEmpty()) {
            val scriptGuess = MangaTranslationTextUtils.detectScriptFromText(combined)
            if (scriptGuess == MangaOcrScript.KOREAN) return "ko"
            if (scriptGuess == MangaOcrScript.JAPANESE) return "ja"

            val cachedLatinChapterLang = detectedChapterLangCode
            if (scriptGuess == MangaOcrScript.LATIN && cachedLatinChapterLang != null) {
                return cachedLatinChapterLang
            }

            val identified = runCatching {
                awaitTask(languageIdentifier.identifyLanguage(combined))
            }.getOrNull()
            val normalizedId = MangaTranslationCatalog.normalizeMlKitCode(identified)
            if (normalizedId != null) return normalizedId
        }

        return when (ocrScript) {
            MangaOcrScript.JAPANESE -> "ja"
            MangaOcrScript.KOREAN -> "ko"
            MangaOcrScript.CHINESE -> "zh"
            MangaOcrScript.LATIN -> detectedChapterLangCode ?: "en"
        }
    }

    private fun applyOverridesToPageResult(
        result: PageTranslationResult,
        overrides: List<CachedManualBlockOverride>
    ): PageTranslationResult {
        if (overrides.isEmpty() || result.blocks.isEmpty()) return result
        var changed = false
        val updated = result.blocks.map { blk ->
            val match = findMatchingManualOverride(blk, overrides)
            if (match != null && (blk.translatedText != match.editedText || !blk.isManuallyEdited)) {
                changed = true
                blk.copy(translatedText = match.editedText, isManuallyEdited = true)
            } else {
                blk
            }
        }
        return if (changed) result.copy(blocks = updated) else result
    }

    private fun findMatchingManualOverride(
        block: TranslatedTextBlockOverlay,
        overrides: List<CachedManualBlockOverride>
    ): CachedManualBlockOverride? {
        if (overrides.isEmpty()) return null
        overrides.firstOrNull { it.blockId == block.id }?.let { return it }
        val cx = (block.normLeft + block.normRight) * 0.5f
        val cy = (block.normTop + block.normBottom) * 0.5f
        val bArea = ((block.normRight - block.normLeft) * (block.normBottom - block.normTop)).coerceAtLeast(1e-6f)
        var best: CachedManualBlockOverride? = null
        var bestScore = 0f
        for (ov in overrides) {
            val interL = maxOf(block.normLeft, ov.normLeft)
            val interT = maxOf(block.normTop, ov.normTop)
            val interR = minOf(block.normRight, ov.normRight)
            val interB = minOf(block.normBottom, ov.normBottom)
            val interArea = if (interR > interL && interB > interT) (interR - interL) * (interB - interT) else 0f
            val ovArea = ((ov.normRight - ov.normLeft) * (ov.normBottom - ov.normTop)).coerceAtLeast(1e-6f)
            val union = (bArea + ovArea - interArea).coerceAtLeast(1e-6f)
            val iou = interArea / union
            val centerInside = cx in ov.normLeft..ov.normRight && cy in ov.normTop..ov.normBottom
            val sameOriginal = ov.originalText.isNotBlank() &&
                ov.originalText.trim().equals(block.originalText.trim(), ignoreCase = true)
            val score = when {
                sameOriginal && (centerInside || iou >= 0.25f) -> 1.0f + iou
                iou >= 0.45f -> iou
                else -> 0f
            }
            if (score > bestScore) {
                bestScore = score
                best = ov
            }
        }
        return best
    }

    private fun buildOverlayBlock(
        blockId: String,
        extraction: BlockExtraction,
        translatedText: String,
        detectedLang: String,
        analysisWidth: Int,
        analysisHeight: Int
    ): TranslatedTextBlockOverlay {
        val safeW = analysisWidth.coerceAtLeast(1)
        val safeH = analysisHeight.coerceAtLeast(1)
        val w = safeW.toFloat()
        val h = safeH.toFloat()

        // Tight cleanup mask covering the original ink area cleanly without eating into bubble outlines
        val rawRect = extraction.box
        val cleanPadX = (rawRect.width * 0.05f).coerceIn(2f, w * 0.014f).toInt()
        val cleanPadY = (rawRect.height * 0.05f).coerceIn(2f, h * 0.012f).toInt()
        val cL = ((rawRect.left - cleanPadX).coerceAtLeast(0) / w).coerceIn(0f, 0.98f)
        val cT = ((rawRect.top - cleanPadY).coerceAtLeast(0) / h).coerceIn(0f, 0.98f)
        val cR = ((rawRect.right + cleanPadX).coerceAtMost(safeW) / w).coerceIn(cL + 0.015f, 1f)
        val cB = ((rawRect.bottom + cleanPadY).coerceAtMost(safeH) / h).coerceIn(cT + 0.015f, 1f)

        // Typesetting safe area uses the bubble's inscribed oval interior when available (--manga2eng style)
        val layoutRect = extraction.safeBubbleBox ?: rawRect
        val padX = if (extraction.safeBubbleBox != null) 0 else (layoutRect.width * 0.07f).coerceIn(2f, w * 0.020f).toInt()
        val padY = if (extraction.safeBubbleBox != null) 0 else (layoutRect.height * 0.06f).coerceIn(2f, h * 0.016f).toInt()
        val left = (layoutRect.left - padX).coerceAtLeast(0)
        val top = (layoutRect.top - padY).coerceAtLeast(0)
        val right = (layoutRect.right + padX).coerceAtMost(safeW)
        val bottom = (layoutRect.bottom + padY).coerceAtMost(safeH)

        val nL = (left / w).coerceIn(0f, 0.98f)
        val nT = (top / h).coerceIn(0f, 0.98f)
        val nR = (right / w).coerceIn(nL + 0.02f, 1f)
        val nB = (bottom / h).coerceIn(nT + 0.02f, 1f)
        return TranslatedTextBlockOverlay(
            id = blockId,
            originalText = extraction.cleanedText,
            translatedText = translatedText,
            detectedLanguageCode = detectedLang,
            normLeft = nL,
            normTop = nT,
            normRight = nR,
            normBottom = nB,
            rotationDeg = extraction.rotationDeg,
            isVerticalRegion = extraction.isVertical,
            isDarkBackground = extraction.isDarkBackground,
            regionType = extraction.regionType,
            cleanLeft = cL,
            cleanTop = cT,
            cleanRight = cR,
            cleanBottom = cB,
            backgroundColorHex = extraction.backgroundColorHex
        )
    }

    private fun normalizeOcrLineAngle(rawAngle: Float): Float {
        if (!rawAngle.isFinite()) return 0f
        if (abs(rawAngle) >= 55f) return 0f
        return if (abs(rawAngle) < 5f) 0f else rawAngle.coerceIn(-45f, 45f)
    }

    private fun averageLineAngle(block: Text.TextBlock): Float {
        val angles = block.lines.mapNotNull { line ->
            val a = line.angle
            if (a.isFinite() && abs(a) < 55f) a else null
        }
        if (angles.isEmpty()) return 0f
        val avg = angles.average().toFloat()
        return if (abs(avg) < 5f) 0f else avg.coerceIn(-45f, 45f)
    }

    private fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        return bitmap
    }

    private suspend fun getOrCreateRecognizer(script: MangaOcrScript): TextRecognizer {
        textRecognizers[script]?.let { return it }
        return clientMutex.withLock {
            textRecognizers[script]?.let { return@withLock it }
            val created = when (script) {
                MangaOcrScript.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
                MangaOcrScript.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
                MangaOcrScript.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
                MangaOcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            }
            textRecognizers[script] = created
            created
        }
    }

    private suspend fun getOrCreateTranslator(sourceCode: String, targetCode: String): Translator {
        val key = "${sourceCode}_$targetCode"
        translators[key]?.let { return it }
        return clientMutex.withLock {
            translators[key]?.let { return@withLock it }
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceCode)
                .setTargetLanguage(targetCode)
                .build()
            val created = Translation.getClient(options)
            translators[key] = created
            created
        }
    }

    private fun recomputeProgress(
        missingModels: List<String> = _progress.value.missingModelCodes,
        lastError: String? = _progress.value.lastError
    ) {
        val range = activeChapterRange
        val total = (range.last - range.first + 1).coerceAtLeast(0)
        val snapshot = _pageResults.value
        var completed = 0
        var processing = 0
        var errors = 0
        var skipped = 0
        val activePages = LinkedHashSet<Int>()
        for (p in range) {
            when (snapshot[p]?.status) {
                PageTranslationStatus.DONE -> completed++
                PageTranslationStatus.PROCESSING -> {
                    processing++
                    activePages.add(p)
                }
                PageTranslationStatus.ERROR -> errors++
                PageTranslationStatus.SKIPPED -> skipped++
                else -> Unit
            }
        }
        val pending = (total - completed - processing - errors - skipped).coerceAtLeast(0)
        val working = activeEnabled && !wasExplicitlyCancelled &&
            (processing > 0 || activeJob?.isActive == true) &&
            (completed + skipped) < total
        val stage = if (!activeEnabled || wasExplicitlyCancelled) {
            MangaTranslationStage.IDLE
        } else if (working && currentStage.value == MangaTranslationStage.IDLE) {
            MangaTranslationStage.ANALYZING_PAGE
        } else {
            currentStage.value
        }
        _progress.value = ChapterTranslationProgress(
            chapterKey = activeChapterKey,
            chapterTitle = activeChapterTitle,
            totalPages = total,
            pendingPages = pending,
            processingPages = processing,
            completedPages = completed,
            errorPages = errors,
            skippedPages = skipped,
            analyzedPages = analyzedPagesCounter.get().coerceAtLeast(completed),
            detectedBlocksCount = detectedBlocksCounter.get(),
            translatedBlocksCount = translatedBlocksCounter.get(),
            currentStage = stage,
            isActivelyWorking = working,
            isCancelled = wasExplicitlyCancelled,
            activeProviderId = activeProviderProfile.id,
            activeProviderLabel = if (activeProviderProfile.format == TranslationApiFormat.MLKIT_OFFLINE) {
                "Local (${LocalProseTranslationManager.activeDisplayLabel(activeModelOverride)})"
            } else {
                activeProviderProfile.name
            },
            activeConcurrency = concurrencyController.currentConcurrency(),
            activePageNumbers = activePages,
            detectedChapterLanguage = detectedChapterLangCode,
            missingModelCodes = missingModels,
            lastError = lastError
        )
    }

    private suspend fun closeCachedMlKitClients() {
        clientMutex.withLock {
            textRecognizers.values.forEach { runCatching { it.close() } }
            textRecognizers.clear()
            translators.values.forEach { runCatching { it.close() } }
            translators.clear()
        }
    }

    fun release() {
        unregisterMemoryTrim()
        activeJob?.cancel()
        scope.cancel()
        textRecognizers.values.forEach { runCatching { it.close() } }
        textRecognizers.clear()
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
        runCatching { languageIdentifier.close() }
        LocalProseTranslationManager.unloadModelAsync()
        _pageResults.value = emptyMap()
    }

    private suspend fun <T> awaitTask(task: Task<T>): T = suspendCancellableCoroutine { cont ->
        task.addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }.addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }.addOnCanceledListener {
            cont.cancel()
        }
    }
}
