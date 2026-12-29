package com.example.data.parser

import android.content.Context
import android.net.Uri
import com.example.data.audio.AudiobookTextExtractor
import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

object BookLanguageDetector {

    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val SCRIPT_STYLE_REGEX = Regex("""<(script|style)\b[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
    private val WORD_REGEX = Regex("""[\p{L}']+""")
    private val TITLE_TAG_LANG_REGEX = Regex("""(?:\(|\[)\s*(es|esp|spa|en|eng|pt|por|fr|fra|fre|it|ita|de|deu|ger|ja|jp|jpn|ko|kor|zh|zho|chi|cn|ru|rus|ar|ara|pl|pol|nl|nld|tr|tur|id|ind|vi|vie|uk|ukr|español|spanish|english|inglés|ingles|portugués|portugues|français|francais|italiano|deutsch|japanese|korean|chinese)\s*(?:\)|\])""", RegexOption.IGNORE_CASE)
    private val DESC_TRANSLATED_LANG_REGEX = Regex("""Traducido\s*\(\s*([A-Za-z-]{2,10})\s*\)""", RegexOption.IGNORE_CASE)
    private val DC_LANGUAGE_REGEX = Regex("""<(?:\w+:)?language\b[^>]*>\s*([^<\s][^<]*)\s*</(?:\w+:)?language>""", RegexOption.IGNORE_CASE)

    fun normalizeLanguageTag(raw: String?): String {
        val cleaned = raw.orEmpty().trim()
            .replace('_', '-')
            .lowercase(Locale.ROOT)
        if (cleaned.isBlank() || cleaned == "auto" || cleaned == "und" || cleaned == "unknown" || cleaned == "none") {
            return ""
        }
        val base = cleaned.substringBefore('-').trim()
        return when (base) {
            "es", "esp", "spa", "spanish", "español", "espanol", "castellano" -> "ESP"
            "en", "eng", "english", "inglés", "ingles" -> "ENG"
            "pt", "por", "portuguese", "portugués", "portugues" -> "POR"
            "fr", "fra", "fre", "french", "français", "francais", "francés", "frances" -> "FRA"
            "it", "ita", "italian", "italiano" -> "ITA"
            "de", "deu", "ger", "german", "deutsch", "alemán", "aleman" -> "DEU"
            "ja", "jp", "jpn", "japanese", "japonés", "japones" -> "JPN"
            "ko", "kor", "kr", "korean", "coreano" -> "KOR"
            "zh", "zho", "chi", "cn", "chinese", "chino" -> "CHN"
            "ru", "rus", "russian", "ruso" -> "RUS"
            "ar", "ara", "arabic", "árabe", "arabe" -> "ARA"
            "pl", "pol", "polish", "polaco" -> "POL"
            "nl", "nld", "dut", "dutch", "neerlandés", "holandés" -> "NLD"
            "tr", "tur", "turkish", "turco" -> "TUR"
            "id", "ind", "indonesian", "indonesio" -> "IND"
            "vi", "vie", "vietnamese", "vietnamita" -> "VIE"
            "uk", "ukr", "ukrainian", "ucraniano" -> "UKR"
            else -> base.filter { it.isLetter() }.take(3).uppercase(Locale.ROOT)
                .takeIf { it.length >= 2 } ?: ""
        }
    }

    fun resolveBadgeCode(manga: MangaItem): String {
        if (!manga.format.isTextOrPdfBook) return ""
        val stored = normalizeLanguageTag(manga.language)
        if (stored.isNotBlank()) return stored
        return detectFromMetadata(
            title = manga.title,
            description = manga.description,
            tags = manga.tags
        )
    }

    fun detectFromMetadata(
        title: String,
        description: String = "",
        tags: List<String> = emptyList(),
        epubLangTag: String? = null
    ): String {
        DESC_TRANSLATED_LANG_REGEX.find(description)?.groupValues?.getOrNull(1)?.let { code ->
            val normalized = normalizeLanguageTag(code)
            if (normalized.isNotBlank()) return normalized
        }

        TITLE_TAG_LANG_REGEX.findAll(title).lastOrNull()?.groupValues?.getOrNull(1)?.let { code ->
            val normalized = normalizeLanguageTag(code)
            if (normalized.isNotBlank()) return normalized
        }

        for (tag in tags) {
            val trimmed = tag.trim()
            if (trimmed.length in 2..12) {
                val lower = trimmed.lowercase(Locale.ROOT)
                if (lower in EXPLICIT_LANGUAGE_TAG_NAMES) {
                    val normalized = normalizeLanguageTag(lower)
                    if (normalized.isNotBlank()) return normalized
                }
            }
        }

        return normalizeLanguageTag(epubLangTag)
    }

    fun detectFromTextSample(sample: String): String {
        if (sample.isBlank()) return ""
        val trimmed = sample.take(6000)

        var kanaCount = 0
        var hangulCount = 0
        var cjkCount = 0
        var cyrillicCount = 0
        var arabicCount = 0
        var spanishChars = 0
        var portugueseChars = 0
        var frenchChars = 0
        var germanChars = 0
        var latinLetters = 0

        for (ch in trimmed) {
            when {
                ch in '\u3040'..'\u30FF' -> kanaCount++
                ch in '\uAC00'..'\uD7AF' || ch in '\u1100'..'\u11FF' -> hangulCount++
                ch in '\u4E00'..'\u9FFF' -> cjkCount++
                ch in '\u0400'..'\u04FF' -> cyrillicCount++
                ch in '\u0600'..'\u06FF' -> arabicCount++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latinLetters++
            }
            when (ch) {
                'ñ', 'Ñ', '¿', '¡' -> spanishChars += 3
                'á', 'é', 'í', 'ó', 'ú' -> {
                    spanishChars++
                    portugueseChars++
                }
                'ã', 'õ', 'Ã', 'Õ', 'ê', 'â' -> portugueseChars += 2
                'ç', 'Ç' -> {
                    portugueseChars++
                    frenchChars++
                }
                'è', 'à', 'ù', 'î', 'ï', 'œ' -> frenchChars += 2
                'ß', 'ä', 'ö', 'ü', 'Ä', 'Ö', 'Ü' -> {
                    if (ch == 'ß' || ch == 'ä' || ch == 'ö' || ch == 'Ä' || ch == 'Ö') germanChars += 3
                }
            }
        }

        if (kanaCount >= 8 && kanaCount + cjkCount > latinLetters) return "JPN"
        if (hangulCount >= 8 && hangulCount > latinLetters) return "KOR"
        if (cjkCount >= 12 && kanaCount < 4 && hangulCount < 4 && cjkCount > latinLetters) return "CHN"
        if (cyrillicCount >= 16 && cyrillicCount > latinLetters) return "RUS"
        if (arabicCount >= 16 && arabicCount > latinLetters) return "ARA"

        val words = WORD_REGEX.findAll(trimmed.lowercase(Locale.ROOT))
            .map { it.value }
            .take(500)
            .toList()
        if (words.size < 6) return ""

        var espScore = spanishChars
        var engScore = 0
        var porScore = portugueseChars
        var fraScore = frenchChars
        var itaScore = 0
        var deuScore = germanChars

        for (w in words) {
            if (w in ESP_STOPWORDS) espScore += 2
            if (w in ENG_STOPWORDS) engScore += 2
            if (w in POR_STOPWORDS) porScore += 2
            if (w in FRA_STOPWORDS) fraScore += 2
            if (w in ITA_STOPWORDS) itaScore += 2
            if (w in DEU_STOPWORDS) deuScore += 2
        }

        val candidates = listOf(
            "ESP" to espScore,
            "ENG" to engScore,
            "POR" to porScore,
            "FRA" to fraScore,
            "ITA" to itaScore,
            "DEU" to deuScore
        ).sortedByDescending { it.second }

        val top = candidates[0]
        val second = candidates[1]
        return if (top.second >= 4 && top.second > second.second) top.first else ""
    }

    fun detectFromFile(
        file: File,
        format: SupportedFormat,
        title: String = "",
        description: String = "",
        tags: List<String> = emptyList(),
        epubLangHint: String? = null
    ): String {
        if (!format.isTextOrPdfBook || !file.exists() || file.length() <= 0L) {
            return detectFromMetadata(title, description, tags, epubLangHint)
        }

        var discoveredEpubLang = epubLangHint
        val textSample = runCatching {
            when {
                format == SupportedFormat.EPUB -> {
                    val (sample, dcLang) = extractSampleAndLangFromEpub(file)
                    if (discoveredEpubLang.isNullOrBlank()) discoveredEpubLang = dcLang
                    sample
                }
                format == SupportedFormat.PDF -> {
                    if (file.length() <= 14L * 1024L * 1024L) {
                        val result = AudiobookTextExtractor.extractFromPdfBytes(file.readBytes(), title)
                        result.chapters.asSequence()
                            .flatMap { it.paragraphs.asSequence() }
                            .take(25)
                            .joinToString(" ")
                            .take(4000)
                    } else ""
                }
                format.isBookFormat -> {
                    val doc = UniversalFormatHelper.extractBookDocument(file, file.name, format)
                    doc.chapters.asSequence()
                        .take(2)
                        .joinToString(" ") { stripHtml(it.htmlBody) }
                        .take(4000)
                }
                else -> ""
            }
        }.getOrDefault("")

        val detectedFromContent = detectFromTextSample(textSample)
        if (detectedFromContent.isNotBlank()) return detectedFromContent

        return detectFromMetadata(title, description, tags, discoveredEpubLang)
    }

    fun detectForMangaItem(context: Context, manga: MangaItem): String {
        if (!manga.format.isTextOrPdfBook) return ""
        val stored = normalizeLanguageTag(manga.language)
        if (stored.isNotBlank()) return stored

        val internalFile = manga.internalFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        if (internalFile != null) {
            val detected = detectFromFile(
                file = internalFile,
                format = manga.format,
                title = manga.title,
                description = manga.description,
                tags = manga.tags
            )
            if (detected.isNotBlank()) return detected
        }

        val uriStr = manga.fileUri?.takeIf { it.isNotBlank() }
        if (uriStr != null) {
            var tempCopy: File? = null
            val detected = runCatching {
                val uri = Uri.parse(uriStr)
                val ext = manga.format.ext.ifBlank { "tmp" }
                val cacheTmp = File(context.cacheDir, "lang_probe_${manga.id}.$ext")
                tempCopy = cacheTmp
                context.contentResolver.openInputStream(uri)?.use { input ->
                    cacheTmp.outputStream().use { out -> input.copyTo(out) }
                }
                if (cacheTmp.exists() && cacheTmp.length() > 0L) {
                    detectFromFile(
                        file = cacheTmp,
                        format = manga.format,
                        title = manga.title,
                        description = manga.description,
                        tags = manga.tags
                    )
                } else ""
            }.getOrDefault("")
            runCatching { tempCopy?.delete() }
            if (detected.isNotBlank()) return detected
        }

        return detectFromMetadata(manga.title, manga.description, manga.tags)
    }

    private fun extractSampleAndLangFromEpub(file: File): Pair<String, String?> {
        ZipFile(file).use { zf ->
            var dcLanguage: String? = null
            val entries = zf.entries().asSequence().filter { !it.isDirectory }.toList()
            val opfEntry = entries.firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }
            if (opfEntry != null) {
                val opfText = runCatching {
                    zf.getInputStream(opfEntry).bufferedReader().use { it.readText().take(24_000) }
                }.getOrNull()
                if (!opfText.isNullOrBlank()) {
                    dcLanguage = DC_LANGUAGE_REGEX.find(opfText)?.groupValues?.getOrNull(1)?.trim()
                }
            }

            val htmlEntries = entries
                .filter { entry ->
                    val lower = entry.name.lowercase(Locale.ROOT)
                    (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) &&
                        !lower.contains("nav.") &&
                        !lower.contains("toc.") &&
                        !lower.contains("cover.")
                }
                .sortedBy { it.name }

            val sb = StringBuilder()
            for (entry in htmlEntries.take(4)) {
                val raw = runCatching {
                    zf.getInputStream(entry).bufferedReader().use { it.readText().take(16_000) }
                }.getOrNull().orEmpty()
                val clean = stripHtml(raw)
                if (clean.length >= 60) {
                    sb.append(clean).append(' ')
                }
                if (sb.length >= 3500) break
            }
            return sb.toString().take(4000) to dcLanguage
        }
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        val noScripts = SCRIPT_STYLE_REGEX.replace(raw, " ")
        return HTML_TAG_REGEX.replace(noScripts, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private val EXPLICIT_LANGUAGE_TAG_NAMES = setOf(
        "es", "esp", "spa", "español", "spanish",
        "en", "eng", "english", "inglés", "ingles",
        "pt", "por", "portuguese", "portugués",
        "fr", "fra", "french", "francés",
        "it", "ita", "italian", "italiano",
        "de", "deu", "german", "alemán",
        "ja", "jp", "jpn", "japanese", "japonés",
        "ko", "kor", "korean", "coreano",
        "zh", "chn", "chinese", "chino",
        "ru", "rus", "russian", "ruso",
        "ar", "ara", "arabic", "árabe"
    )

    private val ESP_STOPWORDS = setOf(
        "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "al",
        "que", "y", "o", "pero", "porque", "como", "cuando", "donde", "quien",
        "para", "por", "con", "sin", "sobre", "entre", "hacia", "desde", "hasta",
        "es", "era", "fue", "son", "está", "estaba", "están", "había", "habia",
        "muy", "más", "mas", "también", "tambien", "todo", "toda", "todos",
        "sus", "su", "mi", "tu", "nuestro", "este", "esta", "eso", "esto", "ya",
        "dijo", "entonces", "mientras", "aunque", "solo", "sólo", "después", "ahora"
    )

    private val ENG_STOPWORDS = setOf(
        "the", "and", "that", "have", "for", "not", "with", "you", "this", "but",
        "his", "her", "from", "they", "she", "which", "would", "there", "their",
        "what", "about", "were", "when", "your", "can", "said", "each", "will",
        "been", "into", "could", "than", "them", "these", "some", "him", "was",
        "are", "had", "has", "did", "who", "then", "now", "only", "very", "just"
    )

    private val POR_STOPWORDS = setOf(
        "não", "nao", "uma", "um", "uns", "umas", "dos", "das", "pelo", "pela",
        "para", "com", "sem", "sobre", "entre", "até", "ate", "desde", "isso",
        "isto", "você", "voce", "eles", "elas", "também", "tambem", "muito",
        "mais", "mas", "porque", "quando", "onde", "então", "entao", "disse",
        "estava", "estão", "estao", "foi", "são", "sao", "seu", "sua", "seus"
    )

    private val FRA_STOPWORDS = setOf(
        "le", "la", "les", "des", "une", "dans", "pour", "avec", "pas", "sur",
        "est", "sont", "était", "etait", "être", "etre", "avoir", "mais", "qui",
        "que", "quoi", "dont", "où", "elle", "ils", "elles", "nous", "vous",
        "tout", "tous", "cette", "ces", "son", "ses", "leur", "leurs", "dit", "plus"
    )

    private val ITA_STOPWORDS = setOf(
        "il", "lo", "gli", "che", "non", "per", "con", "una", "uno", "sono",
        "era", "stato", "della", "dello", "degli", "delle", "nel", "nella",
        "anche", "come", "quando", "dove", "perché", "perche", "questo", "questa",
        "tutto", "tutti", "suo", "sua", "loro", "aveva", "disse", "molto", "più"
    )

    private val DEU_STOPWORDS = setOf(
        "der", "die", "das", "und", "ist", "nicht", "ein", "eine", "einen",
        "mit", "auf", "für", "von", "zu", "den", "dem", "des", "ich", "sie",
        "er", "es", "wir", "ihr", "war", "sind", "aber", "oder", "auch", "noch",
        "wie", "wenn", "als", "nach", "über", "sehr", "nur", "sagte", "doch"
    )
}
