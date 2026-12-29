package com.example.data.reader

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

@Serializable
data class CachedTranslatedBlock(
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
    val regionType: String = "DIALOGUE_BUBBLE",
    val cleanLeft: Float? = null,
    val cleanTop: Float? = null,
    val cleanRight: Float? = null,
    val cleanBottom: Float? = null,
    val backgroundColorHex: String? = null,
    val isManuallyEdited: Boolean = false
)

@Serializable
data class CachedManualBlockOverride(
    val pageNumber: Int,
    val blockId: String,
    val originalText: String,
    val editedText: String,
    val normLeft: Float,
    val normTop: Float,
    val normRight: Float,
    val normBottom: Float,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class CachedChapterManualEdits(
    val mangaId: String,
    val chapterKey: String,
    val targetLang: String,
    val edits: List<CachedManualBlockOverride> = emptyList()
)

@Serializable
data class CachedPageTranslationEntry(
    val mangaId: String,
    val chapterKey: String,
    val targetLang: String,
    val pageNumber: Int,
    val detectedLanguageCode: String? = null,
    val providerUsed: String = "gemini",
    val updatedAtMs: Long = System.currentTimeMillis(),
    val blocks: List<CachedTranslatedBlock> = emptyList()
)

@Serializable
data class CachedChapterMeta(
    val mangaId: String,
    val mangaTitle: String,
    val chapterKey: String,
    val chapterTitle: String,
    val targetLang: String,
    val totalPages: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class CachedChapterInventory(
    val mangaId: String,
    val chapterKey: String,
    val chapterTitle: String,
    val targetLang: String,
    val cachedPageCount: Int,
    val sizeBytes: Long,
    val updatedAtMs: Long
)

data class CachedMangaInventory(
    val mangaId: String,
    val mangaTitle: String,
    val totalSizeBytes: Long,
    val chapters: List<CachedChapterInventory>
)

data class MangaCacheInventorySummary(
    val totalBytes: Long,
    val totalChapters: Int,
    val totalPages: Int,
    val mangas: List<CachedMangaInventory>
)

class MangaTranslationCache(
    private val cacheRootDir: File
) {
    constructor(context: Context) : this(File(context.filesDir, "kuro_manga_trans_cache"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun safeSegment(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return cleaned.take(48).ifBlank { "item" }
    }

    private fun hashKey(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun mangaDir(mangaId: String): File =
        File(cacheRootDir, safeSegment(mangaId))

    private fun chapterLangDir(mangaId: String, chapterKey: String, targetLang: String): File {
        val cleanLang = targetLang.trim().lowercase().ifBlank { "es" }
        val folderName = "${hashKey(chapterKey)}__${safeSegment(cleanLang)}"
        return File(mangaDir(mangaId), folderName)
    }

    fun loadCachedPage(
        mangaId: String,
        chapterKey: String,
        targetLang: String,
        pageNumber: Int
    ): PageTranslationResult? {
        if (mangaId.isBlank() || chapterKey.isBlank()) return null
        val pageFile = File(chapterLangDir(mangaId, chapterKey, targetLang), "page_$pageNumber.json")
        if (!pageFile.exists() || !pageFile.isFile) return null
        val entry = runCatching {
            json.decodeFromString<CachedPageTranslationEntry>(pageFile.readText(Charsets.UTF_8))
        }.getOrNull() ?: return null

        val blocks = entry.blocks.map { cb ->
            val region = runCatching { MangaTextRegionType.valueOf(cb.regionType) }
                .getOrDefault(MangaTextRegionType.DIALOGUE_BUBBLE)
            val safeRotation = if (region == MangaTextRegionType.SFX_ONOMATOPOEIA) cb.rotationDeg else 0f
            TranslatedTextBlockOverlay(
                id = cb.id,
                originalText = cb.originalText,
                translatedText = cb.translatedText,
                detectedLanguageCode = cb.detectedLanguageCode,
                normLeft = cb.normLeft,
                normTop = cb.normTop,
                normRight = cb.normRight,
                normBottom = cb.normBottom,
                rotationDeg = safeRotation,
                isVerticalRegion = cb.isVerticalRegion,
                isDarkBackground = cb.isDarkBackground,
                regionType = region,
                cleanLeft = cb.cleanLeft ?: cb.normLeft,
                cleanTop = cb.cleanTop ?: cb.normTop,
                cleanRight = cb.cleanRight ?: cb.normRight,
                cleanBottom = cb.cleanBottom ?: cb.normBottom,
                backgroundColorHex = cb.backgroundColorHex,
                isManuallyEdited = cb.isManuallyEdited
            )
        }
        return PageTranslationResult(
            pageNumber = entry.pageNumber,
            status = PageTranslationStatus.DONE,
            blocks = blocks,
            detectedLanguageCode = entry.detectedLanguageCode,
            fromCache = true,
            providerLabel = entry.providerUsed
        )
    }

    fun loadAllCachedPagesForChapter(
        mangaId: String,
        chapterKey: String,
        targetLang: String
    ): Map<Int, PageTranslationResult> {
        val dir = chapterLangDir(mangaId, chapterKey, targetLang)
        if (!dir.exists() || !dir.isDirectory) return emptyMap()
        val out = LinkedHashMap<Int, PageTranslationResult>()
        val pageFiles = dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.startsWith("page_") && it.name.endsWith(".json") }
        for (file in pageFiles) {
            val entry = runCatching {
                json.decodeFromString<CachedPageTranslationEntry>(file.readText(Charsets.UTF_8))
            }.getOrNull() ?: continue
            val blocks = entry.blocks.map { cb ->
                val region = runCatching { MangaTextRegionType.valueOf(cb.regionType) }
                    .getOrDefault(MangaTextRegionType.DIALOGUE_BUBBLE)
                TranslatedTextBlockOverlay(
                    id = cb.id,
                    originalText = cb.originalText,
                    translatedText = cb.translatedText,
                    detectedLanguageCode = cb.detectedLanguageCode,
                    normLeft = cb.normLeft,
                    normTop = cb.normTop,
                    normRight = cb.normRight,
                    normBottom = cb.normBottom,
                    rotationDeg = cb.rotationDeg,
                    isVerticalRegion = cb.isVerticalRegion,
                    isDarkBackground = cb.isDarkBackground,
                    regionType = region,
                    cleanLeft = cb.cleanLeft ?: cb.normLeft,
                    cleanTop = cb.cleanTop ?: cb.normTop,
                    cleanRight = cb.cleanRight ?: cb.normRight,
                    cleanBottom = cb.cleanBottom ?: cb.normBottom,
                    backgroundColorHex = cb.backgroundColorHex,
                    isManuallyEdited = cb.isManuallyEdited
                )
            }
            out[entry.pageNumber] = PageTranslationResult(
                pageNumber = entry.pageNumber,
                status = PageTranslationStatus.DONE,
                blocks = blocks,
                detectedLanguageCode = entry.detectedLanguageCode,
                fromCache = true,
                providerLabel = entry.providerUsed
            )
        }
        return out
    }

    fun loadManualEditedPagesForChapter(
        mangaId: String,
        chapterKey: String,
        targetLang: String
    ): Map<Int, PageTranslationResult> {
        val dir = chapterLangDir(mangaId, chapterKey, targetLang)
        if (!dir.exists() || !dir.isDirectory) return emptyMap()
        val out = LinkedHashMap<Int, PageTranslationResult>()
        val manualFiles = dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.startsWith("manual_page_") && it.name.endsWith(".json") }
        for (file in manualFiles) {
            val entry = runCatching {
                json.decodeFromString<CachedPageTranslationEntry>(file.readText(Charsets.UTF_8))
            }.getOrNull() ?: continue
            val blocks = entry.blocks.map { cb ->
                val region = runCatching { MangaTextRegionType.valueOf(cb.regionType) }
                    .getOrDefault(MangaTextRegionType.DIALOGUE_BUBBLE)
                TranslatedTextBlockOverlay(
                    id = cb.id,
                    originalText = cb.originalText,
                    translatedText = cb.translatedText,
                    detectedLanguageCode = cb.detectedLanguageCode,
                    normLeft = cb.normLeft,
                    normTop = cb.normTop,
                    normRight = cb.normRight,
                    normBottom = cb.normBottom,
                    rotationDeg = cb.rotationDeg,
                    isVerticalRegion = cb.isVerticalRegion,
                    isDarkBackground = cb.isDarkBackground,
                    regionType = region,
                    cleanLeft = cb.cleanLeft ?: cb.normLeft,
                    cleanTop = cb.cleanTop ?: cb.normTop,
                    cleanRight = cb.cleanRight ?: cb.normRight,
                    cleanBottom = cb.cleanBottom ?: cb.normBottom,
                    backgroundColorHex = cb.backgroundColorHex,
                    isManuallyEdited = cb.isManuallyEdited
                )
            }
            out[entry.pageNumber] = PageTranslationResult(
                pageNumber = entry.pageNumber,
                status = PageTranslationStatus.DONE,
                blocks = blocks,
                detectedLanguageCode = entry.detectedLanguageCode,
                fromCache = true,
                providerLabel = entry.providerUsed
            )
        }
        return out
    }

    fun loadManualOverridesForChapter(
        mangaId: String,
        chapterKey: String,
        targetLang: String
    ): List<CachedManualBlockOverride> {
        if (mangaId.isBlank() || chapterKey.isBlank()) return emptyList()
        val file = File(chapterLangDir(mangaId, chapterKey, targetLang), "manual_edits.json")
        if (!file.exists() || !file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<CachedChapterManualEdits>(file.readText(Charsets.UTF_8)).edits
        }.getOrDefault(emptyList())
    }

    fun saveManualEditedPageAndOverride(
        mangaId: String,
        mangaTitle: String,
        chapterKey: String,
        chapterTitle: String,
        targetLang: String,
        totalPages: Int,
        result: PageTranslationResult,
        editedBlock: TranslatedTextBlockOverlay,
        alsoSaveToOfflineCache: Boolean
    ) {
        if (mangaId.isBlank() || chapterKey.isBlank()) return
        val dir = chapterLangDir(mangaId, chapterKey, targetLang).apply { mkdirs() }
        val cleanLang = targetLang.trim().lowercase().ifBlank { "es" }
        val now = System.currentTimeMillis()

        val entry = CachedPageTranslationEntry(
            mangaId = mangaId,
            chapterKey = chapterKey,
            targetLang = cleanLang,
            pageNumber = result.pageNumber,
            detectedLanguageCode = result.detectedLanguageCode,
            providerUsed = result.providerLabel.ifBlank { "gemini" },
            updatedAtMs = now,
            blocks = result.blocks.map { blk ->
                CachedTranslatedBlock(
                    id = blk.id,
                    originalText = blk.originalText,
                    translatedText = blk.translatedText,
                    detectedLanguageCode = blk.detectedLanguageCode,
                    normLeft = blk.normLeft,
                    normTop = blk.normTop,
                    normRight = blk.normRight,
                    normBottom = blk.normBottom,
                    rotationDeg = blk.rotationDeg,
                    isVerticalRegion = blk.isVerticalRegion,
                    isDarkBackground = blk.isDarkBackground,
                    regionType = blk.regionType.name,
                    cleanLeft = blk.cleanLeft,
                    cleanTop = blk.cleanTop,
                    cleanRight = blk.cleanRight,
                    cleanBottom = blk.cleanBottom,
                    backgroundColorHex = blk.backgroundColorHex,
                    isManuallyEdited = blk.isManuallyEdited
                )
            }
        )

        runCatching {
            File(dir, "manual_page_${result.pageNumber}.json").writeText(json.encodeToString(entry), Charsets.UTF_8)
        }
        val offlinePageFile = File(dir, "page_${result.pageNumber}.json")
        if (alsoSaveToOfflineCache || offlinePageFile.exists()) {
            savePage(
                mangaId = mangaId,
                mangaTitle = mangaTitle,
                chapterKey = chapterKey,
                chapterTitle = chapterTitle,
                targetLang = cleanLang,
                totalPages = totalPages,
                result = result
            )
        }

        val overridesFile = File(dir, "manual_edits.json")
        val existingEdits = if (overridesFile.exists()) {
            runCatching {
                json.decodeFromString<CachedChapterManualEdits>(overridesFile.readText(Charsets.UTF_8)).edits
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val filtered = existingEdits.filterNot {
            it.pageNumber == result.pageNumber && it.blockId == editedBlock.id
        }
        val updated = CachedChapterManualEdits(
            mangaId = mangaId,
            chapterKey = chapterKey,
            targetLang = cleanLang,
            edits = filtered + CachedManualBlockOverride(
                pageNumber = result.pageNumber,
                blockId = editedBlock.id,
                originalText = editedBlock.originalText,
                editedText = editedBlock.translatedText,
                normLeft = editedBlock.normLeft,
                normTop = editedBlock.normTop,
                normRight = editedBlock.normRight,
                normBottom = editedBlock.normBottom,
                updatedAtMs = now
            )
        )
        runCatching {
            overridesFile.writeText(json.encodeToString(updated), Charsets.UTF_8)
        }
    }

    fun clearManualEditsForChapter(mangaId: String, chapterKey: String, targetLang: String) {
        val dir = chapterLangDir(mangaId, chapterKey, targetLang)
        if (!dir.exists()) return
        runCatching { File(dir, "manual_edits.json").delete() }
        dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.startsWith("manual_page_") && it.name.endsWith(".json") }
            .forEach { runCatching { it.delete() } }
    }

    fun savePage(
        mangaId: String,
        mangaTitle: String,
        chapterKey: String,
        chapterTitle: String,
        targetLang: String,
        totalPages: Int,
        result: PageTranslationResult
    ) {
        if (mangaId.isBlank() || chapterKey.isBlank() || result.status != PageTranslationStatus.DONE) return
        val dir = chapterLangDir(mangaId, chapterKey, targetLang).apply { mkdirs() }
        val now = System.currentTimeMillis()
        val meta = CachedChapterMeta(
            mangaId = mangaId,
            mangaTitle = mangaTitle.ifBlank { mangaId },
            chapterKey = chapterKey,
            chapterTitle = chapterTitle.ifBlank { "Capítulo" },
            targetLang = targetLang.trim().lowercase().ifBlank { "es" },
            totalPages = totalPages,
            updatedAtMs = now
        )
        runCatching {
            File(dir, "chapter_meta.json").writeText(json.encodeToString(meta), Charsets.UTF_8)
        }

        val entry = CachedPageTranslationEntry(
            mangaId = mangaId,
            chapterKey = chapterKey,
            targetLang = meta.targetLang,
            pageNumber = result.pageNumber,
            detectedLanguageCode = result.detectedLanguageCode,
            providerUsed = result.providerLabel.ifBlank { "gemini" },
            updatedAtMs = now,
            blocks = result.blocks.map { blk ->
                CachedTranslatedBlock(
                    id = blk.id,
                    originalText = blk.originalText,
                    translatedText = blk.translatedText,
                    detectedLanguageCode = blk.detectedLanguageCode,
                    normLeft = blk.normLeft,
                    normTop = blk.normTop,
                    normRight = blk.normRight,
                    normBottom = blk.normBottom,
                    rotationDeg = blk.rotationDeg,
                    isVerticalRegion = blk.isVerticalRegion,
                    isDarkBackground = blk.isDarkBackground,
                    regionType = blk.regionType.name,
                    cleanLeft = blk.cleanLeft,
                    cleanTop = blk.cleanTop,
                    cleanRight = blk.cleanRight,
                    cleanBottom = blk.cleanBottom,
                    backgroundColorHex = blk.backgroundColorHex,
                    isManuallyEdited = blk.isManuallyEdited
                )
            }
        )
        runCatching {
            File(dir, "page_${result.pageNumber}.json").writeText(json.encodeToString(entry), Charsets.UTF_8)
        }
    }

    fun getCacheInventory(): MangaCacheInventorySummary {
        if (!cacheRootDir.exists() || !cacheRootDir.isDirectory) {
            return MangaCacheInventorySummary(0L, 0, 0, emptyList())
        }
        val mangaDirs = cacheRootDir.listFiles().orEmpty().filter { it.isDirectory }
        val mangasOut = ArrayList<CachedMangaInventory>()
        var grandTotalBytes = 0L
        var grandTotalChapters = 0
        var grandTotalPages = 0

        for (mDir in mangaDirs) {
            val chDirs = mDir.listFiles().orEmpty().filter { it.isDirectory }
            val chaptersOut = ArrayList<CachedChapterInventory>()
            var resolvedMangaId = mDir.name
            var resolvedMangaTitle = mDir.name
            var mangaBytes = 0L

            for (cDir in chDirs) {
                val metaFile = File(cDir, "chapter_meta.json")
                val meta = if (metaFile.exists()) {
                    runCatching { json.decodeFromString<CachedChapterMeta>(metaFile.readText(Charsets.UTF_8)) }.getOrNull()
                } else null

                val pageFiles = cDir.listFiles().orEmpty()
                    .filter { it.isFile && it.name.startsWith("page_") && it.name.endsWith(".json") }
                if (pageFiles.isEmpty()) continue

                val dirSize = cDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                if (meta != null) {
                    resolvedMangaId = meta.mangaId
                    resolvedMangaTitle = meta.mangaTitle
                }
                mangaBytes += dirSize
                grandTotalPages += pageFiles.size
                chaptersOut += CachedChapterInventory(
                    mangaId = resolvedMangaId,
                    chapterKey = meta?.chapterKey ?: cDir.name,
                    chapterTitle = meta?.chapterTitle ?: cDir.name,
                    targetLang = meta?.targetLang ?: cDir.name.substringAfterLast("__", "es"),
                    cachedPageCount = pageFiles.size,
                    sizeBytes = dirSize,
                    updatedAtMs = meta?.updatedAtMs ?: cDir.lastModified()
                )
            }

            if (chaptersOut.isNotEmpty()) {
                grandTotalBytes += mangaBytes
                grandTotalChapters += chaptersOut.size
                mangasOut += CachedMangaInventory(
                    mangaId = resolvedMangaId,
                    mangaTitle = resolvedMangaTitle,
                    totalSizeBytes = mangaBytes,
                    chapters = chaptersOut.sortedByDescending { it.updatedAtMs }
                )
            }
        }

        return MangaCacheInventorySummary(
            totalBytes = grandTotalBytes,
            totalChapters = grandTotalChapters,
            totalPages = grandTotalPages,
            mangas = mangasOut.sortedByDescending { it.totalSizeBytes }
        )
    }

    fun deleteChapterCache(mangaId: String, chapterKey: String, targetLang: String) {
        val dir = chapterLangDir(mangaId, chapterKey, targetLang)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        val parent = mangaDir(mangaId)
        if (parent.exists() && parent.listFiles().isNullOrEmpty()) {
            parent.deleteRecursively()
        }
    }

    fun deleteMangaCache(mangaId: String) {
        val dir = mangaDir(mangaId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        // Also scan in case safeSegment differed
        cacheRootDir.listFiles().orEmpty().forEach { sub ->
            if (sub.isDirectory) {
                val hasMatchingMeta = sub.listFiles().orEmpty().any { chDir ->
                    val mf = File(chDir, "chapter_meta.json")
                    mf.exists() && runCatching {
                        json.decodeFromString<CachedChapterMeta>(mf.readText(Charsets.UTF_8)).mangaId == mangaId
                    }.getOrDefault(false)
                }
                if (hasMatchingMeta) sub.deleteRecursively()
            }
        }
    }

    fun clearAllCache() {
        if (cacheRootDir.exists()) {
            cacheRootDir.deleteRecursively()
        }
    }
}
