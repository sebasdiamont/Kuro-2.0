package com.example.data.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class MangaOcrScript(val id: String, val labelEs: String) {
    JAPANESE("ja", "Japonés"),
    KOREAN("ko", "Coreano"),
    CHINESE("zh", "Chino"),
    LATIN("latin", "Latino (EN/ES/PT/FR/DE...)")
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
    ERROR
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
    val isDarkBackground: Boolean = false
)

data class PageTranslationResult(
    val pageNumber: Int,
    val status: PageTranslationStatus,
    val blocks: List<TranslatedTextBlockOverlay> = emptyList(),
    val detectedLanguageCode: String? = null,
    val errorMessage: String? = null
)

data class ChapterTranslationProgress(
    val chapterKey: String = "",
    val chapterTitle: String = "",
    val totalPages: Int = 0,
    val pendingPages: Int = 0,
    val processingPages: Int = 0,
    val completedPages: Int = 0,
    val errorPages: Int = 0,
    val activePageNumbers: Set<Int> = emptySet(),
    val detectedChapterLanguage: String? = null,
    val missingModelCodes: List<String> = emptyList(),
    val lastError: String? = null
) {
    val processedCount: Int
        get() = (completedPages + errorPages).coerceIn(0, totalPages.coerceAtLeast(0))

    val progressFraction: Float
        get() = if (totalPages <= 0) 0f else (completedPages.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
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

data class BlockExtraction(
    val rawBlock: Text.TextBlock?,
    val rect: Rect,
    val cleanedText: String,
    val rotationDeg: Float,
    val isVertical: Boolean,
    val isDarkBackground: Boolean = false
)

object MangaTranslationTextUtils {

    fun computePagePriorityOrder(pages: IntRange, anchorPage: Int): List<Int> {
        if (pages.isEmpty()) return emptyList()
        val clampedAnchor = anchorPage.coerceIn(pages.first, pages.last)
        return pages.sortedWith(
            compareBy<Int> { kotlin.math.abs(it - clampedAnchor) }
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
        // Skip isolated single-character page markers or noise symbols unless it's a single CJK ideograph
        if (clean.length == 1 && !isCjkChar(clean[0])) return false
        return true
    }

    fun isCjkLanguage(code: String?): Boolean {
        val norm = code?.lowercase(Locale.ROOT).orEmpty()
        return norm == "ja" || norm == "ko" || norm == "zh" || norm.startsWith("zh-")
    }

    fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x3040..0x30FF) || // Hiragana & Katakana
            (code in 0x31F0..0x31FF) ||
            (code in 0x4E00..0x9FFF) || // CJK Unified Ideographs
            (code in 0x3400..0x4DBF) ||
            (code in 0xAC00..0xD7AF) || // Hangul Syllables
            (code in 0x1100..0x11FF) || // Hangul Jamo
            (code in 0xFF66..0xFF9F)    // Halfwidth Katakana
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
        val purity = matchChars.toFloat() / totalLetters.toFloat()
        val lengthBonus = kotlin.math.min(matchChars, 80) * 0.25f
        val kanaBoost = if (recognizerScript == MangaOcrScript.JAPANESE) {
            val kanaCount = text.count { it.code in 0x3040..0x30FF }
            if (kanaCount >= 2) 12f else 0f
        } else 0f
        return purity * 40f + lengthBonus + kanaBoost
    }

    fun sampleBlockIsDark(bitmap: Bitmap, box: Rect): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            return false
        }
        val left = box.left.coerceIn(0, bitmap.width - 1)
        val right = box.right.coerceIn(left, bitmap.width - 1)
        val top = box.top.coerceIn(0, bitmap.height - 1)
        val bottom = box.bottom.coerceIn(top, bitmap.height - 1)
        val xs = intArrayOf(
            left,
            ((left + right) / 2),
            right
        )
        val ys = intArrayOf(
            top,
            ((top + bottom) / 2),
            bottom
        )
        var sumLum = 0.0
        var samples = 0
        for (y in ys) {
            for (x in xs) {
                val px = runCatching { bitmap.getPixel(x, y) }.getOrNull() ?: continue
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                sumLum += (0.299 * r + 0.587 * g + 0.114 * b)
                samples++
            }
        }
        if (samples == 0) return false
        return (sumLum / samples) < 118.0
    }

    fun shouldMergeMangaBlocks(
        a: BlockExtraction,
        b: BlockExtraction,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): Boolean {
        // Both blocks must share the same background tone (both white speech bubbles or both dark bubbles)
        if (a.isDarkBackground != b.isDarkBackground) return false

        // Blocks must have roughly similar rotation angles
        if (kotlin.math.abs(a.rotationDeg - b.rotationDeg) > 18f) return false

        val rA = a.rect
        val rB = b.rect

        // Overlapping or touching rectangles are merged
        if (Rect.intersects(rA, rB)) return true

        // Vertical stacking test (speech bubbles in horizontal text & English/Spanish dialogue)
        val overlapLeft = kotlin.math.max(rA.left, rB.left)
        val overlapRight = kotlin.math.min(rA.right, rB.right)
        val horizontalOverlap = kotlin.math.max(0, overlapRight - overlapLeft)
        val minW = kotlin.math.min(rA.width(), rB.width()).coerceAtLeast(1)
        val centerDiffX = kotlin.math.abs(rA.centerX() - rB.centerX())
        val maxW = kotlin.math.max(rA.width(), rB.width()).coerceAtLeast(1)

        val isHorizontallyAligned = (horizontalOverlap.toFloat() / minW.toFloat() >= 0.20f) ||
            (centerDiffX <= maxW * 0.72f)

        val verticalGap = if (rA.bottom < rB.top) {
            rB.top - rA.bottom
        } else if (rB.bottom < rA.top) {
            rA.top - rB.bottom
        } else {
            0
        }

        val avgH = (rA.height() + rB.height()) / 2f
        val maxVerticalGap = kotlin.math.max(avgH * 1.9f, bitmapHeight * 0.048f)

        if (isHorizontallyAligned && verticalGap <= maxVerticalGap) {
            return true
        }

        // Horizontal adjacency test (for vertical Japanese/CJK manga columns)
        val overlapTop = kotlin.math.max(rA.top, rB.top)
        val overlapBottom = kotlin.math.min(rA.bottom, rB.bottom)
        val verticalOverlap = kotlin.math.max(0, overlapBottom - overlapTop)
        val minH = kotlin.math.min(rA.height(), rB.height()).coerceAtLeast(1)
        val isVerticallyAligned = (verticalOverlap.toFloat() / minH.toFloat() >= 0.32f)

        val horizontalGap = if (rA.right < rB.left) {
            rB.left - rA.right
        } else if (rB.right < rA.left) {
            rA.left - rB.right
        } else {
            0
        }

        val avgW = (rA.width() + rB.width()) / 2f
        val maxHorizontalGap = kotlin.math.max(avgW * 2.2f, bitmapWidth * 0.048f)

        if (isVerticallyAligned && horizontalGap <= maxHorizontalGap) {
            return true
        }

        return false
    }

    fun clusterMangaTextBlocks(
        blocks: List<BlockExtraction>,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): List<BlockExtraction> {
        if (blocks.size <= 1) return blocks

        val n = blocks.size
        val parent = IntArray(n) { it }

        fun find(i: Int): Int {
            var root = i
            while (root != parent[root]) {
                root = parent[root]
            }
            var curr = i
            while (curr != root) {
                val next = parent[curr]
                parent[curr] = root
                curr = next
            }
            return root
        }

        fun union(i: Int, j: Int) {
            val rootI = find(i)
            val rootJ = find(j)
            if (rootI != rootJ) {
                parent[rootI] = rootJ
            }
        }

        for (i in 0 until n) {
            for (j in i + 1 until n) {
                if (shouldMergeMangaBlocks(blocks[i], blocks[j], bitmapWidth, bitmapHeight)) {
                    union(i, j)
                }
            }
        }

        val groups = LinkedHashMap<Int, MutableList<BlockExtraction>>()
        for (i in 0 until n) {
            val root = find(i)
            groups.getOrPut(root) { ArrayList() }.add(blocks[i])
        }

        val result = ArrayList<BlockExtraction>(groups.size)
        for (group in groups.values) {
            if (group.size == 1) {
                result.add(group[0])
                continue
            }

            val isAnyCjk = group.any {
                it.isVertical || detectScriptFromText(it.cleanedText) != MangaOcrScript.LATIN
            }

            val sorted = if (isAnyCjk && group.all { it.isVertical }) {
                group.sortedWith(
                    compareByDescending<BlockExtraction> { it.rect.centerX() }
                        .thenBy { it.rect.top }
                )
            } else {
                group.sortedWith(
                    compareBy<BlockExtraction> { it.rect.top }
                        .thenBy { it.rect.left }
                )
            }

            val sb = StringBuilder()
            for (item in sorted) {
                val text = item.cleanedText.trim()
                if (text.isEmpty()) continue
                if (sb.isNotEmpty()) {
                    if (isAnyCjk) {
                        val lastChar = sb.last()
                        val firstChar = text.first()
                        if (!isCjkChar(lastChar) && !isCjkChar(firstChar)) {
                            sb.append(" ")
                        }
                    } else {
                        if (sb.endsWith("-") && text.firstOrNull()?.isLetter() == true) {
                            sb.deleteCharAt(sb.length - 1)
                        } else {
                            sb.append(" ")
                        }
                    }
                }
                sb.append(text)
            }
            val combinedText = sb.toString().replace(Regex("\\s+"), " ").trim()

            val minL = sorted.minOf { it.rect.left }
            val minT = sorted.minOf { it.rect.top }
            val maxR = sorted.maxOf { it.rect.right }
            val maxB = sorted.maxOf { it.rect.bottom }
            val unionRect = Rect(minL, minT, maxR, maxB)

            val avgAngle = sorted.map { it.rotationDeg }.average().toFloat()
            val isVertical = isAnyCjk && unionRect.height() > unionRect.width() * 1.35f
            val isDark = sorted.first().isDarkBackground

            result.add(
                BlockExtraction(
                    rawBlock = sorted.first().rawBlock,
                    rect = unionRect,
                    cleanedText = combinedText,
                    rotationDeg = avgAngle,
                    isVertical = isVertical,
                    isDarkBackground = isDark
                )
            )
        }

        return result
    }
}

class MangaChapterTranslationCoordinator(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val isLowRam = FileParserService.isLowRamDevice(context)
    private val workerSemaphore = Semaphore(if (isLowRam) 1 else 2)
    private val clientMutex = Mutex()
    private val cacheMutex = Mutex()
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

    private var activeChapterKey: String = ""
    private var activeChapterTitle: String = ""
    private var activeChapterRange: IntRange = 1..1
    private var activeSourceLang: String = "auto"
    private var activeTargetLang: String = "es"
    private var activeEnabled: Boolean = false
    private var activeAutoTranslate: Boolean = true
    private var currentAnchorPage: Int = 1
    private var detectedChapterScript: MangaOcrScript? = null
    private var detectedChapterLangCode: String? = null
    private var activeJob: Job? = null
    private var activeSessionRef: ReaderDocumentSession? = null

    init {
        scope.launch {
            refreshDownloadedModels()
        }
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
        chapterKey: String,
        chapterTitle: String,
        chapterPages: IntRange,
        currentPage: Int,
        sourceLang: String,
        targetLang: String,
        isEnabled: Boolean,
        autoTranslate: Boolean
    ) {
        val cleanSource = sourceLang.trim().ifBlank { "auto" }
        val cleanTarget = MangaTranslationCatalog.normalizeMlKitCode(targetLang) ?: "es"
        val chapterChanged = chapterKey != activeChapterKey
        val langsChanged = cleanSource != activeSourceLang || cleanTarget != activeTargetLang

        activeSessionRef = session
        currentAnchorPage = currentPage.coerceIn(chapterPages.first, chapterPages.last)

        if (chapterChanged || langsChanged) {
            // Stop previous chapter/language jobs immediately and wipe stale cache to prevent chapter leaks & save RAM
            activeJob?.cancel()
            activeJob = null
            detectedChapterScript = null
            detectedChapterLangCode = null
            activeChapterKey = chapterKey
            activeChapterTitle = chapterTitle
            activeChapterRange = chapterPages
            activeSourceLang = cleanSource
            activeTargetLang = cleanTarget
            _pageResults.value = emptyMap()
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
            // Stop active work, keep current-chapter temporary cache so toggling off/on in the same chapter stays instant
            activeJob?.cancel()
            activeJob = null
            _pageResults.update { map ->
                map.mapValues { (_, res) ->
                    if (res.status == PageTranslationStatus.PROCESSING) {
                        res.copy(status = PageTranslationStatus.PENDING)
                    } else {
                        res
                    }
                }
            }
            recomputeProgress()
            return
        }

        if (autoTranslate && (chapterChanged || langsChanged || !wasEnabled || !wasAuto || activeJob?.isActive != true)) {
            startChapterWorker(onlyAnchorPage = false)
        }
    }

    fun onVisiblePageChanged(pageNumber: Int) {
        val clamped = pageNumber.coerceIn(activeChapterRange.first, activeChapterRange.last)
        currentAnchorPage = clamped
        // If automatic mode isn't finished yet and current page hasn't been processed, re-kick priority worker
        if (activeEnabled && activeAutoTranslate && activeSessionRef != null) {
            val currentStatus = _pageResults.value[clamped]?.status
            if (currentStatus == null || currentStatus == PageTranslationStatus.PENDING) {
                if (activeJob?.isActive != true) {
                    startChapterWorker(onlyAnchorPage = false)
                }
            }
        }
    }

    fun translateCurrentPageNow(pageNumber: Int) {
        val session = activeSessionRef ?: return
        currentAnchorPage = pageNumber.coerceIn(activeChapterRange.first, activeChapterRange.last)
        if (!activeEnabled) return
        scope.launch {
            cacheMutex.withLock {
                _pageResults.update { cur ->
                    val next = cur.toMutableMap()
                    next.remove(currentAnchorPage)
                    next
                }
            }
            processSinglePage(session, currentAnchorPage)
        }
    }

    fun retryChapterOrErrors(onlyFailed: Boolean = false) {
        if (!activeEnabled || activeSessionRef == null) return
        scope.launch {
            cacheMutex.withLock {
                _pageResults.update { cur ->
                    if (onlyFailed) {
                        cur.filterValues { it.status == PageTranslationStatus.DONE }
                    } else {
                        emptyMap()
                    }
                }
            }
            startChapterWorker(onlyAnchorPage = false)
        }
    }

    private fun startChapterWorker(onlyAnchorPage: Boolean) {
        val session = activeSessionRef ?: return
        val launchChapterKey = activeChapterKey
        val launchSource = activeSourceLang
        val launchTarget = activeTargetLang
        val range = activeChapterRange

        activeJob?.cancel()
        activeJob = scope.launch {
            // Ensure target model & explicit source model (when not auto) are downloaded up front
            val targetReady = ensureLanguageModelDownloaded(launchTarget)
            if (!targetReady) {
                recomputeProgress(
                    missingModels = listOf(launchTarget),
                    lastError = "Descarga el modelo de ${MangaTranslationCatalog.labelForCode(launchTarget)} para traducir."
                )
                return@launch
            }
            val explicitSrc = MangaTranslationCatalog.normalizeMlKitCode(launchSource)
            if (explicitSrc != null && explicitSrc != launchTarget) {
                val srcReady = ensureLanguageModelDownloaded(explicitSrc)
                if (!srcReady) {
                    recomputeProgress(
                        missingModels = listOf(explicitSrc),
                        lastError = "Descarga el modelo de ${MangaTranslationCatalog.labelForCode(explicitSrc)} para traducir."
                    )
                    return@launch
                }
            }

            while (isActive) {
                ensureActive()
                if (launchChapterKey != activeChapterKey ||
                    launchSource != activeSourceLang ||
                    launchTarget != activeTargetLang ||
                    !activeEnabled
                ) {
                    return@launch
                }

                val nextBatch = pickNextPendingPages(range, onlyAnchorPage)
                if (nextBatch.isEmpty()) break

                coroutineScope {
                    nextBatch.map { pageNum ->
                        async {
                            processSinglePage(session, pageNum)
                        }
                    }.awaitAll()
                }
                if (onlyAnchorPage) break
            }
        }
    }

    private fun pickNextPendingPages(range: IntRange, onlyAnchorPage: Boolean): List<Int> {
        val snapshot = _pageResults.value
        val ordered = if (onlyAnchorPage) {
            listOf(currentAnchorPage.coerceIn(range.first, range.last))
        } else {
            MangaTranslationTextUtils.computePagePriorityOrder(range, currentAnchorPage)
        }
        val batchLimit = if (isLowRam) 1 else 2
        return ordered.filter { pageNum ->
            val st = snapshot[pageNum]?.status
            st == null || st == PageTranslationStatus.PENDING
        }.take(batchLimit)
    }

    private suspend fun processSinglePage(session: ReaderDocumentSession, pageNumber: Int) {
        val chapterKeyAtStart = activeChapterKey
        val sourceAtStart = activeSourceLang
        val targetAtStart = activeTargetLang

        workerSemaphore.withPermit {
            if (chapterKeyAtStart != activeChapterKey || !activeEnabled) return@withPermit

            val existing = _pageResults.value[pageNumber]
            if (existing?.status == PageTranslationStatus.DONE || existing?.status == PageTranslationStatus.PROCESSING) {
                return@withPermit
            }

            _pageResults.update { cur ->
                val next = cur.toMutableMap()
                next[pageNumber] = PageTranslationResult(
                    pageNumber = pageNumber,
                    status = PageTranslationStatus.PROCESSING
                )
                next
            }
            recomputeProgress()

            try {
                val rawBitmap = session.loadPage(pageNumber)
                    ?: throw IllegalStateException("No se pudo decodificar la página $pageNumber.")
                if (rawBitmap.isRecycled || rawBitmap.width <= 0 || rawBitmap.height <= 0) {
                    throw IllegalStateException("Imagen de página inválida.")
                }

                val workingBitmap = ensureSoftwareBitmap(rawBitmap)
                val needsRecycleWorking = workingBitmap !== rawBitmap

                try {
                    val inputImage = withContext(Dispatchers.Default) {
                        InputImage.fromBitmap(workingBitmap, 0)
                    }

                    val (visionText, ocrScript) = runOcrWithAutoSelection(
                        inputImage = inputImage,
                        sourceSetting = sourceAtStart
                    )

                    if (chapterKeyAtStart != activeChapterKey || !activeEnabled) return@withPermit

                    val rawCandidateBlocks = visionText.textBlocks.mapNotNull { block ->
                        val rect = block.boundingBox ?: return@mapNotNull null
                        if (rect.width() <= 6 || rect.height() <= 6) return@mapNotNull null
                        val isCjkGuess = ocrScript != MangaOcrScript.LATIN ||
                            MangaTranslationTextUtils.detectScriptFromText(block.text) != MangaOcrScript.LATIN
                        val cleaned = MangaTranslationTextUtils.normalizeOcrBlockText(block.text, isCjkGuess)
                        if (!MangaTranslationTextUtils.containsMeaningfulTranslatableText(cleaned)) {
                            return@mapNotNull null
                        }
                        val lineAngle = averageLineAngle(block)
                        val isVertical = isCjkGuess && rect.height() > rect.width() * 1.42f
                        val isDark = MangaTranslationTextUtils.sampleBlockIsDark(workingBitmap, rect)
                        BlockExtraction(
                            rawBlock = block,
                            rect = rect,
                            cleanedText = cleaned,
                            rotationDeg = lineAngle,
                            isVertical = isVertical,
                            isDarkBackground = isDark
                        )
                    }

                    val candidateBlocks = MangaTranslationTextUtils.clusterMangaTextBlocks(
                        blocks = rawCandidateBlocks,
                        bitmapWidth = workingBitmap.width,
                        bitmapHeight = workingBitmap.height
                    )

                    if (candidateBlocks.isEmpty()) {
                        if (chapterKeyAtStart == activeChapterKey && activeEnabled) {
                            _pageResults.update { cur ->
                                val next = cur.toMutableMap()
                                next[pageNumber] = PageTranslationResult(
                                    pageNumber = pageNumber,
                                    status = PageTranslationStatus.DONE,
                                    blocks = emptyList(),
                                    detectedLanguageCode = detectedChapterLangCode
                                )
                                next
                            }
                            recomputeProgress()
                        }
                        return@withPermit
                    }

                    val resolvedSourceCode = resolveSourceLanguageCode(
                        sourceSetting = sourceAtStart,
                        ocrScript = ocrScript,
                        sampleTexts = candidateBlocks.map { it.cleanedText }
                    )

                    if (resolvedSourceCode != null && sourceAtStart == "auto") {
                        detectedChapterLangCode = resolvedSourceCode
                        detectedChapterScript = MangaTranslationCatalog.scriptForLanguageCode(resolvedSourceCode)
                    }

                    val effectiveSource = resolvedSourceCode ?: when (ocrScript) {
                        MangaOcrScript.JAPANESE -> "ja"
                        MangaOcrScript.KOREAN -> "ko"
                        MangaOcrScript.CHINESE -> "zh"
                        MangaOcrScript.LATIN -> "en"
                    }

                    val blocksOut = ArrayList<TranslatedTextBlockOverlay>(candidateBlocks.size)
                    if (effectiveSource == targetAtStart) {
                        candidateBlocks.forEachIndexed { idx, item ->
                            blocksOut += buildOverlayBlock(
                                pageNumber = pageNumber,
                                index = idx,
                                extraction = item,
                                translatedText = item.cleanedText,
                                detectedLang = effectiveSource,
                                bitmap = workingBitmap
                            )
                        }
                    } else {
                        val ready = ensureLanguageModelDownloaded(effectiveSource)
                        if (!ready) {
                            val missing = listOf(effectiveSource)
                            _pageResults.update { cur ->
                                val next = cur.toMutableMap()
                                next[pageNumber] = PageTranslationResult(
                                    pageNumber = pageNumber,
                                    status = PageTranslationStatus.ERROR,
                                    errorMessage = "Falta modelo ${MangaTranslationCatalog.labelForCode(effectiveSource)}"
                                )
                                next
                            }
                            recomputeProgress(missingModels = missing)
                            return@withPermit
                        }

                        val translator = getOrCreateTranslator(effectiveSource, targetAtStart)
                        val conditions = DownloadConditions.Builder().build()
                        awaitTask(translator.downloadModelIfNeeded(conditions))

                        for (idx in candidateBlocks.indices) {
                            if (chapterKeyAtStart != activeChapterKey || !activeEnabled) return@withPermit
                            val item = candidateBlocks[idx]
                            val translated = runCatching {
                                awaitTask(translator.translate(item.cleanedText)).trim()
                            }.getOrNull().orEmpty()
                            if (translated.isNotBlank()) {
                                blocksOut += buildOverlayBlock(
                                    pageNumber = pageNumber,
                                    index = idx,
                                    extraction = item,
                                    translatedText = translated,
                                    detectedLang = effectiveSource,
                                    bitmap = workingBitmap
                                )
                            }
                        }
                    }

                    if (chapterKeyAtStart == activeChapterKey && activeEnabled) {
                        _pageResults.update { cur ->
                            val next = cur.toMutableMap()
                            next[pageNumber] = PageTranslationResult(
                                pageNumber = pageNumber,
                                status = PageTranslationStatus.DONE,
                                blocks = blocksOut,
                                detectedLanguageCode = effectiveSource
                            )
                            next
                        }
                        recomputeProgress()
                    }
                } finally {
                    if (needsRecycleWorking && !workingBitmap.isRecycled) {
                        workingBitmap.recycle()
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                if (chapterKeyAtStart == activeChapterKey) {
                    _pageResults.update { cur ->
                        val next = cur.toMutableMap()
                        next[pageNumber] = PageTranslationResult(
                            pageNumber = pageNumber,
                            status = PageTranslationStatus.ERROR,
                            errorMessage = t.message ?: "Error al traducir página $pageNumber"
                        )
                        next
                    }
                    recomputeProgress(lastError = t.message)
                }
            }
        }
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
            if (hintedResult != null &&
                MangaTranslationTextUtils.scoreOcrCandidate(hintedResult.text, hintScript) >= 16f
            ) {
                return hintedResult to hintScript
            }
        }

        // Auto-probe across manga-relevant scripts (JA -> KO -> LATIN -> ZH) to find strongest real script match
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
            // Early exit when we found unmistakable script content (e.g. Japanese Kana or Korean Hangul or clear English)
            if (sc >= 38f) break
        }

        if (bestResult != null && bestScore > 4f) {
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

    private fun buildOverlayBlock(
        pageNumber: Int,
        index: Int,
        extraction: BlockExtraction,
        translatedText: String,
        detectedLang: String,
        bitmap: Bitmap
    ): TranslatedTextBlockOverlay {
        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()
        val rect = extraction.rect
        // Inpainting padding to cleanly encompass speech bubble dialogue without edge clipping
        val padX = (rect.width() * 0.14f).coerceIn(4f, w * 0.038f).toInt()
        val padY = (rect.height() * 0.12f).coerceIn(4f, h * 0.032f).toInt()
        val left = (rect.left - padX).coerceAtLeast(0)
        val top = (rect.top - padY).coerceAtLeast(0)
        val right = (rect.right + padX).coerceAtMost(bitmap.width)
        val bottom = (rect.bottom + padY).coerceAtMost(bitmap.height)

        val nL = (left / w).coerceIn(0f, 0.98f)
        val nT = (top / h).coerceIn(0f, 0.98f)
        val nR = (right / w).coerceIn(nL + 0.02f, 1f)
        val nB = (bottom / h).coerceIn(nT + 0.02f, 1f)
        val isDark = extraction.isDarkBackground
        return TranslatedTextBlockOverlay(
            id = "p${pageNumber}_b$index",
            originalText = extraction.cleanedText,
            translatedText = translatedText,
            detectedLanguageCode = detectedLang,
            normLeft = nL,
            normTop = nT,
            normRight = nR,
            normBottom = nB,
            rotationDeg = extraction.rotationDeg,
            isVerticalRegion = extraction.isVertical,
            isDarkBackground = isDark
        )
    }

    private fun averageLineAngle(block: Text.TextBlock): Float {
        val angles = block.lines.mapNotNull { line ->
            val a = line.angle
            if (a.isFinite()) a else null
        }
        if (angles.isEmpty()) return 0f
        val avg = angles.average().toFloat()
        return if (kotlin.math.abs(avg) < 5f) 0f else avg.coerceIn(-45f, 45f)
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
        val activePages = LinkedHashSet<Int>()
        for (p in range) {
            when (snapshot[p]?.status) {
                PageTranslationStatus.DONE -> completed++
                PageTranslationStatus.PROCESSING -> {
                    processing++
                    activePages.add(p)
                }
                PageTranslationStatus.ERROR -> errors++
                else -> Unit
            }
        }
        val pending = (total - completed - processing - errors).coerceAtLeast(0)
        _progress.value = ChapterTranslationProgress(
            chapterKey = activeChapterKey,
            chapterTitle = activeChapterTitle,
            totalPages = total,
            pendingPages = pending,
            processingPages = processing,
            completedPages = completed,
            errorPages = errors,
            activePageNumbers = activePages,
            detectedChapterLanguage = detectedChapterLangCode,
            missingModelCodes = missingModels,
            lastError = lastError
        )
    }

    fun release() {
        activeJob?.cancel()
        scope.cancel()
        textRecognizers.values.forEach { runCatching { it.close() } }
        textRecognizers.clear()
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
        runCatching { languageIdentifier.close() }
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
