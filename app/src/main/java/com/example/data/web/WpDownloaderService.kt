package com.example.data.web

import android.content.Context
import com.example.data.model.ExtractedNovelChapter
import com.example.data.repository.KuroRepository
import java.io.File

enum class NovelAcquisitionSource(val id: String, val label: String, val shortLabel: String) {
    KURO_UNIVERSAL("auto", "Motor Universal Kuro", "Kuro Universal"),
    KURO_HTTP_FAST("fast", "HTTP / API Directo", "HTTP Directo"),
    KURO_WEB_DEEP("deep", "Navegador Profundo (JS/CF)", "Web Profundo"),
    AO3_OFFICIAL("ao3", "AO3 EPUB Oficial", "AO3 Oficial");

    companion object {
        fun fromId(id: String?): NovelAcquisitionSource {
            return when (id?.trim()?.lowercase()) {
                "fast", "http" -> KURO_HTTP_FAST
                "deep", "webview" -> KURO_WEB_DEEP
                "ao3" -> AO3_OFFICIAL
                else -> KURO_UNIVERSAL
            }
        }
    }
}

data class NovelEpubAcquisitionResult(
    val sourceUsed: String,
    val epubFile: File,
    val title: String,
    val author: String,
    val summary: String,
    val coverBytes: ByteArray?,
    val chapters: List<ExtractedNovelChapter>,
    val expectedChapterCount: Int,
    val isComplete: Boolean,
    val warningMessage: String? = null
)

/**
 * Fachada de adquisición automática de libros y novelas que delega al motor propio
 * [KuroNovelEngine] (creado desde cero sin depender de conversores externos de terceros).
 */
object WpDownloaderService {

    const val WPD_TIMEOUT_MS = 90_000L
    const val WPD_MAX_ATTEMPTS = 3

    fun isEpubPackageAcceptable(
        chapters: List<ExtractedNovelChapter>,
        expectedHint: Int
    ): Boolean {
        if (chapters.isEmpty()) return false
        if (chapters.size == 1) {
            val only = chapters.first()
            val lower = only.plainPreview.lowercase(java.util.Locale.ROOT)
            val looksLikeStubError = only.wordCount < 45 && (
                lower.contains("error") ||
                    lower.contains("cloudflare") ||
                    lower.contains("not found") ||
                    lower.contains("captcha") ||
                    lower.contains("failed")
                )
            if (looksLikeStubError) return false
        }
        if (expectedHint >= 4) {
            val minRequired = kotlin.math.ceil(expectedHint * 0.4).toInt().coerceAtLeast(2)
            if (chapters.size < minRequired) return false
        }
        return true
    }

    fun detectPlatform(novelUrl: String): String =
        KuroNovelParsers.detectPlatform(novelUrl).displayName

    suspend fun acquireNovelAsValidatedEpub(
        context: Context,
        repository: KuroRepository,
        novelUrl: String,
        seriesId: String?,
        adGuardEnabled: Boolean,
        expectedChapterCountHint: Int = 0,
        preferredSource: NovelAcquisitionSource = NovelAcquisitionSource.KURO_UNIVERSAL,
        onStatus: (String) -> Unit,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): NovelEpubAcquisitionResult {
        return KuroNovelEngine.acquireNovelAsValidatedEpub(
            context = context,
            novelUrl = novelUrl,
            adGuardEnabled = adGuardEnabled,
            expectedChapterCountHint = expectedChapterCountHint,
            preferredSource = preferredSource,
            onStatus = onStatus,
            onProgress = onProgress
        )
    }
}
