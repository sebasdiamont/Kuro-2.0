package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import com.example.data.local.KuroDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.model.AppSettings
import com.example.data.model.BackupCounts
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupFileEntry
import com.example.data.model.BackupManifest
import com.example.data.model.BackupPayload
import com.example.data.model.BackupScope
import com.example.data.model.Bookmark
import com.example.data.model.Collection
import com.example.data.model.DEFAULT_COLLECTIONS_LIST
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingProgressBackupItem
import com.example.data.model.ReadingStatus
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.backup.BackupExportManager
import com.example.data.model.BackupExportFormat
import com.example.data.model.DuplicateConflictResolution
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.StagedWebChapter
import com.example.data.model.WebCaptureBuildResult
import com.example.data.parser.FileParserService
import com.example.data.web.EpubBuilder
import com.example.data.web.MangaCompressionPreset
import com.example.data.web.MangaOptimizationResult
import com.example.data.web.MangaStorageOptimizer
import com.example.data.web.StorageCleanupReport
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskManagerRegistry
import com.example.data.web.WebMangaCreator
import com.example.data.web.WebNovelExtractor
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.example.data.model.VideoItem
import com.example.data.music.MusicLibraryIndex
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class DownloadedStorageCategory(val labelEs: String) {
    LIBRARY("Biblioteca"),
    VIDEO("Vídeo"),
    MUSIC("Música"),
    AI_MODEL("Modelo IA")
}

data class DownloadedStorageEntry(
    val id: String,
    val title: String,
    val category: DownloadedStorageCategory,
    val subtitle: String,
    val size: Long,
    val isInternal: Boolean = true
)

@Serializable
private data class VideoCatalogReadPayload(
    val videos: List<VideoItem> = emptyList()
)

data class StorageUsageStats(
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val internalBytes: Long = 0L,
    val referenceBytes: Long = 0L,
    val internalCount: Int = 0,
    val referenceCount: Int = 0,
    val mangaCount: Int = 0,
    val vaultBytes: Long = 0L,
    val vaultCount: Int = 0,
    val videosInternalBytes: Long = 0L,
    val videosInternalCount: Int = 0,
    val musicBytes: Long = 0L,
    val musicCount: Int = 0,
    val aiModelsBytes: Long = 0L,
    val aiModelsCount: Int = 0,
    val aiWorkspaceBytes: Long = 0L,
    val libraryMetaBytes: Long = 0L,
    val orphanResidualBytes: Long = 0L,
    val totalAppDiskBytes: Long = 0L,
    val largestFiles: List<LargestFileInfo> = emptyList(),
    val allDownloadedItems: List<DownloadedStorageEntry> = emptyList()
)

data class LargestFileInfo(
    val id: String,
    val title: String,
    val filename: String,
    val size: Long,
    val isInternal: Boolean
)

data class FileDiagnosticItem(
    val manga: MangaItem,
    val isAvailable: Boolean,
    val storageType: StorageType,
    val fileSize: Long,
    val reason: String? = null
)

data class FileDiagnosticsReport(
    val total: Int,
    val availableCount: Int,
    val unavailableCount: Int,
    val items: List<FileDiagnosticItem>
)

data class BackupInspection(
    val isZip: Boolean,
    val isKuroBackup: Boolean = false,
    val isPortableZip: Boolean = false,
    val manifest: BackupManifest,
    val payload: BackupPayload,
    val sourceUri: Uri,
    val duplicateTitles: List<String> = emptyList(),
    val portableItems: List<MangaItem> = emptyList()
)

data class RestoreSummary(
    val mangasRestored: Int,
    val seriesRestored: Int,
    val collectionsRestored: Int,
    val bookmarksRestored: Int,
    val filesRestored: Int,
    val duplicatesSkipped: Int = 0
)

class KuroRepository(
    private val context: Context,
    private val db: KuroDatabase,
    private val settingsStore: SettingsDataStore
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    val mangasFlow: Flow<List<MangaItem>> = db.mangaDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
    val seriesFlow: Flow<List<Series>> = db.seriesDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
    val collectionsFlow: Flow<List<Collection>> = db.collectionDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    fun observeBookmarks(mangaId: String): Flow<List<Bookmark>> =
        db.bookmarkDao().observeForManga(mangaId)
            .map { list -> list.map { it.toDomain() } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    suspend fun initializeIfFresh() = withContext(Dispatchers.IO) {
        val existingCols = db.collectionDao().getAll()
        if (existingCols.isEmpty()) {
            db.collectionDao().upsertAll(DEFAULT_COLLECTIONS_LIST.map { it.toEntity() })
        }
        // Purge any legacy test/demo tomes or sample series if present
        val existingMangas = db.mangaDao().getAll().map { it.toDomain() }
        existingMangas.filter { it.id.startsWith("sample-") }.forEach { sample ->
            deleteManga(sample.id, internalOnly = false)
        }
        val existingSeries = db.seriesDao().getAll().map { it.toDomain() }
        existingSeries.filter { it.id == "series-kuro-no-ha" }.forEach { s ->
            db.seriesDao().deleteById(s.id)
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings =
        settingsStore.updateSettings(transform)

    suspend fun saveManga(manga: MangaItem) = withContext(Dispatchers.IO) {
        db.mangaDao().upsert(manga.toEntity())
    }

    suspend fun updateMangaProgress(mangaId: String, currentPage: Int, scrollPosition: Int = 0) = withContext(Dispatchers.IO) {
        val meta = db.mangaDao().getProgressMeta(mangaId) ?: return@withContext
        val clamped = currentPage.coerceIn(1, meta.pageCount.coerceAtLeast(1))
        val currentStatus = ReadingStatus.entries.firstOrNull { it.name == meta.statusName } ?: ReadingStatus.READING
        val nextStatus = when {
            meta.pageCount > 0 && clamped >= meta.pageCount -> ReadingStatus.COMPLETED
            currentStatus == ReadingStatus.PLAN_TO_READ -> ReadingStatus.READING
            else -> currentStatus
        }
        db.mangaDao().updateProgressFields(
            id = mangaId,
            currentPage = clamped,
            scrollPosition = scrollPosition,
            lastReadDate = System.currentTimeMillis(),
            statusName = nextStatus.name
        )
    }

    suspend fun toggleFavorite(manga: MangaItem) = withContext(Dispatchers.IO) {
        db.mangaDao().updateFavorite(manga.id, !manga.isFavorite)
    }

    suspend fun toggleReadStatus(manga: MangaItem) {
        val isCompleted = manga.isFinished
        val nextStatus = if (isCompleted) ReadingStatus.READING else ReadingStatus.COMPLETED
        val nextPage = if (isCompleted) 1 else manga.pageCount
        saveManga(
            manga.copy(
                status = nextStatus,
                currentPage = nextPage,
                lastReadDate = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteManga(mangaId: String, internalOnly: Boolean) = withContext(Dispatchers.IO) {
        val manga = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withContext
        if (internalOnly) {
            manga.internalFilePath?.let { path ->
                val f = File(path)
                if (f.exists()) f.deleteRecursively()
            }
            saveManga(
                manga.copy(
                    storageType = StorageType.REFERENCE,
                    internalFilePath = null,
                    isAvailable = manga.fileUri != null
                )
            )
        } else {
            if (manga.seriesId != null) {
                removeTomeFromSeries(mangaId)
            }
            manga.internalFilePath?.let { path ->
                val f = File(path)
                if (f.exists()) f.deleteRecursively()
            }
            if (manga.coverPath.isNotBlank()) {
                val cf = File(manga.coverPath)
                if (cf.exists() && cf.parentFile?.name == "kuro_covers") cf.delete()
            }
            com.example.data.web.WebTextStorage.deleteEditablePayload(context, mangaId)
            FileParserService.invalidateEpubCache(context, mangaId)
            runCatching { File(context.cacheDir, "kuro_archive_$mangaId").deleteRecursively() }
            runCatching { com.example.data.reader.MangaTranslationCache(context).deleteMangaCache(mangaId) }
            db.bookmarkDao().deleteForManga(mangaId)
            db.mangaDao().deleteById(mangaId)
        }
    }

    suspend fun importFromUri(
        uri: Uri,
        strategy: StorageType,
        targetSeriesId: String? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val parsed = FileParserService.importDocumentFromUri(
            context = context,
            uri = uri,
            strategy = strategy,
            defaultDirection = settings.defaultReadingDirection
        )

        val allExisting = db.mangaDao().getAll().map { it.toDomain() }
        val baseTitle = parsed.originalFilename.substringBeforeLast('.')
        val duplicate = allExisting.firstOrNull {
            it.originalFilename.equals(parsed.originalFilename, ignoreCase = true) ||
                it.title.equals(baseTitle, ignoreCase = true)
        }

        val finalManga = if (duplicate != null) {
            // Preserve existing progress, bookmarks, series linkage, and collections
            parsed.copy(
                id = duplicate.id,
                currentPage = duplicate.currentPage.coerceIn(1, parsed.pageCount.coerceAtLeast(1)),
                lastReadDate = duplicate.lastReadDate,
                addedDate = duplicate.addedDate,
                status = duplicate.status,
                collections = duplicate.collections,
                tags = duplicate.tags.ifEmpty { parsed.tags },
                isFavorite = duplicate.isFavorite,
                seriesId = duplicate.seriesId ?: targetSeriesId,
                volumeNumber = duplicate.volumeNumber,
                volumeLabel = duplicate.volumeLabel,
                orderIndex = duplicate.orderIndex,
                coverPath = parsed.coverPath.ifBlank { duplicate.coverPath }
            )
        } else {
            parsed
        }

        db.mangaDao().upsert(finalManga.toEntity())
        val optimizedFinal = if (strategy == StorageType.INTERNAL &&
            settings.autoOptimizeMangaStorage &&
            finalManga.format.isMangaFormat &&
            finalManga.format != SupportedFormat.PDF
        ) {
            val preset = MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
            runCatching {
                MangaStorageOptimizer.optimizeManga(context, finalManga, preset).updatedManga.also {
                    db.mangaDao().upsert(it.toEntity())
                }
            }.getOrDefault(finalManga)
        } else {
            finalManga
        }
        if (targetSeriesId != null && optimizedFinal.seriesId != targetSeriesId) {
            addTomeToSeries(targetSeriesId, optimizedFinal.id)
        }
        optimizedFinal
    }

    suspend fun importFromFile(
        file: File,
        displayFilename: String? = null,
        strategy: StorageType = StorageType.INTERNAL,
        targetSeriesId: String? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val parsed = FileParserService.importDocumentFromFile(
            context = context,
            file = file,
            displayFilename = displayFilename,
            strategy = strategy,
            defaultDirection = settings.defaultReadingDirection
        )

        val allExisting = db.mangaDao().getAll().map { it.toDomain() }
        val baseTitle = parsed.originalFilename.substringBeforeLast('.')
        val duplicate = allExisting.firstOrNull {
            it.originalFilename.equals(parsed.originalFilename, ignoreCase = true) ||
                it.title.equals(baseTitle, ignoreCase = true)
        }

        val finalManga = if (duplicate != null) {
            parsed.copy(
                id = duplicate.id,
                currentPage = duplicate.currentPage.coerceIn(1, parsed.pageCount.coerceAtLeast(1)),
                lastReadDate = duplicate.lastReadDate,
                addedDate = duplicate.addedDate,
                status = duplicate.status,
                collections = duplicate.collections,
                tags = duplicate.tags.ifEmpty { parsed.tags },
                isFavorite = duplicate.isFavorite,
                seriesId = duplicate.seriesId ?: targetSeriesId,
                volumeNumber = duplicate.volumeNumber,
                volumeLabel = duplicate.volumeLabel,
                orderIndex = duplicate.orderIndex,
                coverPath = parsed.coverPath.ifBlank { duplicate.coverPath }
            )
        } else {
            parsed
        }

        db.mangaDao().upsert(finalManga.toEntity())
        val optimizedFinal = if (strategy == StorageType.INTERNAL &&
            settings.autoOptimizeMangaStorage &&
            finalManga.format.isMangaFormat &&
            finalManga.format != SupportedFormat.PDF
        ) {
            val preset = MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
            runCatching {
                MangaStorageOptimizer.optimizeManga(context, finalManga, preset).updatedManga.also {
                    db.mangaDao().upsert(it.toEntity())
                }
            }.getOrDefault(finalManga)
        } else {
            finalManga
        }
        if (targetSeriesId != null && optimizedFinal.seriesId != targetSeriesId) {
            addTomeToSeries(targetSeriesId, optimizedFinal.id)
        }
        optimizedFinal
    }

    suspend fun importFolderFromUri(
        treeUri: Uri,
        strategy: StorageType,
        targetSeriesId: String? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val rawItem = FileParserService.importImageFolderFromTreeUri(context, treeUri, strategy)
        db.mangaDao().upsert(rawItem.toEntity())
        val finalItem = if (strategy == StorageType.INTERNAL && settings.autoOptimizeMangaStorage) {
            val preset = MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
            runCatching {
                MangaStorageOptimizer.optimizeManga(context, rawItem, preset).updatedManga.also {
                    db.mangaDao().upsert(it.toEntity())
                }
            }.getOrDefault(rawItem)
        } else {
            rawItem
        }
        if (targetSeriesId != null) {
            addTomeToSeries(targetSeriesId, finalItem.id)
        }
        finalItem
    }

    suspend fun createMangaFromWebCapture(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        pageUrl: String,
        userAgent: String,
        cookies: String,
        images: List<ExtractedWebImage>,
        onProgress: (Int, Int) -> Unit
    ): MangaItem = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val optimizePreset = if (settings.autoOptimizeMangaStorage) {
            MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
        } else null
        val created = WebMangaCreator.createMangaFromWebImages(
            context = context,
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            pageUrl = pageUrl,
            userAgent = userAgent,
            cookies = cookies,
            images = images,
            onProgress = onProgress,
            optimizePreset = optimizePreset
        )
        db.mangaDao().upsert(created.toEntity())
        if (seriesId != null) {
            addTomeToSeries(seriesId, created.id)
        }
        created
    }

    suspend fun createMultiChapterMangaFromWebWithReport(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<StagedWebChapter>,
        onProgress: (Int, Int) -> Unit,
        onBytesProgress: (Long) -> Unit = {},
        resumeKey: String? = null
    ): WebCaptureBuildResult = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val optimizePreset = if (settings.autoOptimizeMangaStorage) {
            MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
        } else null
        val result = WebMangaCreator.createMultiChapterMangaWithReport(
            context = context,
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            chapters = chapters,
            onProgress = onProgress,
            onBytesProgress = onBytesProgress,
            resumeKey = resumeKey,
            optimizePreset = optimizePreset
        )
        result.manga?.let { created ->
            db.mangaDao().upsert(created.toEntity())
            if (seriesId != null) {
                addTomeToSeries(seriesId, created.id)
            }
        }
        result
    }

    suspend fun appendRecoveredImagesToManga(
        existingManga: MangaItem,
        imagesToRetry: List<ExtractedWebImage>,
        referer: String,
        userAgent: String,
        cookies: String,
        onProgress: (Int, Int) -> Unit
    ): WebCaptureBuildResult = withContext(Dispatchers.IO) {
        val result = WebMangaCreator.appendRecoveredImagesToCbz(
            context = context,
            existingManga = existingManga,
            imagesToRetry = imagesToRetry,
            referer = referer,
            userAgent = userAgent,
            cookies = cookies,
            onProgress = onProgress
        )
        result.manga?.let { updated ->
            db.mangaDao().upsert(updated.toEntity())
        }
        result
    }

    suspend fun createMultiChapterMangaFromWeb(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<StagedWebChapter>,
        onProgress: (Int, Int) -> Unit
    ): MangaItem = withContext(Dispatchers.IO) {
        val result = createMultiChapterMangaFromWebWithReport(
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            chapters = chapters,
            onProgress = onProgress
        )
        result.manga
            ?: throw IllegalStateException("No se pudo descargar ninguna de las imágenes seleccionadas.")
    }

    suspend fun createNovelEpubFromWeb(
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>,
        coverUrl: String? = null,
        coverBytesOverride: ByteArray? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val created = EpubBuilder.createNovelEpubMangaItem(
            context = context,
            title = title,
            author = author,
            summary = summary,
            sourceUrl = sourceUrl,
            seriesId = seriesId,
            chapters = chapters,
            coverUrl = coverUrl,
            coverBytesOverride = coverBytesOverride
        )
        val editable = com.example.data.model.EditableWebBookPayload(
            mangaId = created.id,
            title = created.title,
            author = created.author,
            summary = summary,
            sourceUrl = sourceUrl,
            seriesId = seriesId,
            chapters = com.example.data.web.WebTextStorage.fromExtractedChapters(
                chapters.filter { it.selected && it.htmlBody.isNotBlank() }
            )
        )
        com.example.data.web.WebTextStorage.saveEditablePayload(context, editable)
        db.mangaDao().upsert(created.toEntity())
        if (seriesId != null) {
            addTomeToSeries(seriesId, created.id)
        }
        created
    }

    suspend fun importValidatedEpubFromWeb(
        sourceEpubFile: File,
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        seriesId: String?,
        coverBytesOverride: ByteArray? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val imported = FileParserService.importDocumentFromFile(
            context = context,
            file = sourceEpubFile,
            displayFilename = sourceEpubFile.name.takeIf { it.endsWith(".epub", true) } ?: "web_novel.epub",
            strategy = StorageType.INTERNAL,
            defaultDirection = ReadingDirection.LTR
        )
        val finalTitle = title.trim().ifBlank { imported.title.ifBlank { "Novela Web" } }
        val finalAuthor = author.trim().ifBlank { imported.author.ifBlank { "Autor desconocido" } }
        if (coverBytesOverride != null && coverBytesOverride.isNotEmpty() && imported.coverPath.isNotBlank()) {
            runCatching {
                coverBytesOverride.inputStream().use { inp ->
                    FileParserService.saveBitmapStreamAsJpeg(inp, File(imported.coverPath))
                }
            }
        }
        val safeBase = finalTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_novel" }
        val finalItem = imported.copy(
            title = finalTitle,
            originalFilename = "${safeBase}.epub",
            author = finalAuthor,
            description = summary.ifBlank { imported.description },
            seriesId = seriesId,
            genre = "Novela",
            tags = (imported.tags + listOf("EPUB", "Novela", "Web")).distinct()
        )
        val pkg = runCatching { com.example.data.web.DocxConverter.extractPackageFromEpubFile(sourceEpubFile) }.getOrNull()
        if (pkg != null && pkg.chapters.isNotEmpty()) {
            val editable = com.example.data.model.EditableWebBookPayload(
                mangaId = finalItem.id,
                title = finalItem.title,
                author = finalItem.author,
                summary = summary,
                sourceUrl = sourceUrl,
                seriesId = seriesId,
                chapters = com.example.data.web.WebTextStorage.fromExtractedChapters(pkg.chapters)
            )
            com.example.data.web.WebTextStorage.saveEditablePayload(context, editable)
        }
        db.mangaDao().upsert(finalItem.toEntity())
        if (seriesId != null) {
            addTomeToSeries(seriesId, finalItem.id)
        }
        finalItem
    }

    suspend fun loadEditableBookPayload(manga: MangaItem): com.example.data.model.EditableWebBookPayload? {
        return com.example.data.web.WebTextStorage.loadEditableBookForManga(context, manga)
    }

    suspend fun saveEditedWebTextBook(
        existingManga: MangaItem?,
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        seriesId: String?,
        editableChapters: List<com.example.data.model.EditableTextChapter>
    ): MangaItem = withContext(Dispatchers.IO) {
        val extracted = com.example.data.web.WebTextStorage.toExtractedChapters(editableChapters)
        if (extracted.isEmpty()) {
            throw IllegalArgumentException("Debe existir al menos un capítulo con texto.")
        }
        val savedManga = if (existingManga != null) {
            val updated = EpubBuilder.updateNovelEpubMangaItem(
                context = context,
                existing = existingManga.copy(seriesId = seriesId),
                title = title,
                author = author,
                summary = summary,
                chapters = extracted
            )
            db.mangaDao().upsert(updated.toEntity())
            updated
        } else {
            val created = EpubBuilder.createNovelEpubMangaItem(
                context = context,
                title = title,
                author = author,
                summary = summary,
                sourceUrl = sourceUrl,
                seriesId = seriesId,
                chapters = extracted
            )
            db.mangaDao().upsert(created.toEntity())
            if (seriesId != null) {
                addTomeToSeries(seriesId, created.id)
            }
            created
        }

        com.example.data.web.WebTextStorage.saveEditablePayload(
            context = context,
            payload = com.example.data.model.EditableWebBookPayload(
                mangaId = savedManga.id,
                title = savedManga.title,
                author = savedManga.author,
                summary = summary,
                sourceUrl = sourceUrl,
                seriesId = seriesId,
                chapters = editableChapters.mapIndexed { i, c -> c.copy(chapterNumber = i + 1) }
            )
        )
        savedManga
    }

    suspend fun createLocalMangaFromChapters(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<com.example.data.model.LocalMangaChapterDraft>,
        onProgress: (Int, Int) -> Unit
    ): MangaItem = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val optimizePreset = if (settings.autoOptimizeMangaStorage) {
            MangaCompressionPreset.fromId(settings.mangaOptimizationPreset)
        } else {
            null
        }
        val created = WebMangaCreator.createLocalMangaFromChapters(
            context = context,
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            chapters = chapters,
            onProgress = onProgress,
            optimizePreset = optimizePreset
        )
        db.mangaDao().upsert(created.toEntity())
        if (seriesId != null) {
            addTomeToSeries(seriesId, created.id)
        }
        created
    }

    suspend fun createLocalEpubFromChapters(
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<com.example.data.model.LocalBookChapterDraft>
    ): MangaItem = withContext(Dispatchers.IO) {
        val editable = chapters.mapIndexed { idx, ch ->
            com.example.data.model.EditableTextChapter(
                id = ch.id,
                chapterNumber = idx + 1,
                title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                bodyText = ch.bodyText
            )
        }
        saveEditedWebTextBook(
            existingManga = null,
            title = title.ifBlank { "Libro Kuro" },
            author = author.ifBlank { "Autor desconocido" },
            summary = summary,
            sourceUrl = "Creación local",
            seriesId = seriesId,
            editableChapters = editable
        )
    }

    suspend fun downloadAo3OfficialEpub(
        workId: String,
        fallbackTitle: String,
        seriesId: String?,
        userAgent: String,
        cookies: String
    ): MangaItem = withContext(Dispatchers.IO) {
        val created = WebNovelExtractor.downloadAo3OfficialEpub(
            context = context,
            workId = workId,
            fallbackTitle = fallbackTitle,
            seriesId = seriesId,
            userAgent = userAgent,
            cookies = cookies
        )
        db.mangaDao().upsert(created.toEntity())
        if (seriesId != null) {
            addTomeToSeries(seriesId, created.id)
        }
        created
    }

    suspend fun convertReferenceToInternal(mangaId: String, uri: Uri): MangaItem = withContext(Dispatchers.IO) {
        val existing = db.mangaDao().getById(mangaId)?.toDomain()
            ?: throw IllegalArgumentException("No se encontró el título en la biblioteca.")
        val (filename, _) = FileParserService.queryUriDisplayNameAndSize(context, uri)
        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(filesDir, "${mangaId}_$safeName")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")
        if (!dest.exists() || dest.length() == 0L) {
            throw IllegalStateException("El archivo seleccionado está vacío.")
        }
        val updated = existing.copy(
            storageType = StorageType.INTERNAL,
            internalFilePath = dest.absolutePath,
            fileUri = null,
            fileSize = dest.length(),
            isAvailable = true
        )
        db.mangaDao().upsert(updated.toEntity())
        updated
    }

    suspend fun relinkReferenceFile(mangaId: String, uri: Uri): MangaItem = withContext(Dispatchers.IO) {
        val existing = db.mangaDao().getById(mangaId)?.toDomain()
            ?: throw IllegalArgumentException("Manga no encontrado.")
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val (filename, size) = FileParserService.queryUriDisplayNameAndSize(context, uri)
        val updated = existing.copy(
            originalFilename = filename,
            fileSize = if (size > 0) size else existing.fileSize,
            fileUri = uri.toString(),
            isAvailable = true
        )
        db.mangaDao().upsert(updated.toEntity())
        updated
    }

    suspend fun checkFileAvailability(mangaId: String): Boolean = withContext(Dispatchers.IO) {
        val manga = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withContext false
        val available = checkSingleAvailability(manga)
        if (manga.isAvailable != available) {
            db.mangaDao().upsert(manga.copy(isAvailable = available).toEntity())
        }
        available
    }

    private fun checkSingleAvailability(manga: MangaItem): Boolean {
        return if (manga.storageType == StorageType.INTERNAL) {
            val path = manga.internalFilePath ?: return false
            val f = File(path)
            f.exists() && (f.isDirectory || f.length() > 0L)
        } else {
            val uriStr = manga.fileUri ?: return false
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(uriStr), "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
    }

    suspend fun diagnoseAllFiles(): FileDiagnosticsReport = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        val items = mutableListOf<FileDiagnosticItem>()
        var availableCount = 0
        var unavailableCount = 0

        for (m in mangas) {
            val ok = checkSingleAvailability(m)
            val reason = if (!ok) {
                if (m.storageType == StorageType.INTERNAL) {
                    "Archivo físico interno no encontrado en la base de datos local."
                } else {
                    "El archivo original fue movido o no está accesible en el almacenamiento del teléfono."
                }
            } else null

            if (m.isAvailable != ok) {
                db.mangaDao().upsert(m.copy(isAvailable = ok).toEntity())
            }
            if (ok) availableCount++ else unavailableCount++

            items.add(
                FileDiagnosticItem(
                    manga = m.copy(isAvailable = ok),
                    isAvailable = ok,
                    storageType = m.storageType,
                    fileSize = m.fileSize,
                    reason = reason
                )
            )
        }

        FileDiagnosticsReport(
            total = mangas.size,
            availableCount = availableCount,
            unavailableCount = unavailableCount,
            items = items
        )
    }

    suspend fun freeInternalCopies(mangaIds: Set<String>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var count = 0
        var freedBytes = 0L
        for (id in mangaIds) {
            val m = db.mangaDao().getById(id)?.toDomain() ?: continue
            if (m.storageType != StorageType.INTERNAL) continue
            val bytes = m.internalFilePath?.let { FileParserService.directoryByteSize(File(it)) }?.takeIf { it > 0L } ?: m.fileSize
            deleteManga(id, internalOnly = true)
            count++
            freedBytes += bytes
        }
        count to freedBytes
    }

    suspend fun getStorageUsage(protectedMangaIds: Set<String> = emptySet()): StorageUsageStats = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        val activeSeries = db.seriesDao().getAll().map { it.toDomain() }
        var internalBytes = 0L
        var referenceBytes = 0L
        var internalCount = 0
        var referenceCount = 0
        val largest = mutableListOf<LargestFileInfo>()
        val allDownloaded = mutableListOf<DownloadedStorageEntry>()

        for (m in mangas) {
            val isInt = m.storageType == StorageType.INTERNAL
            val effectiveSize = if (isInt && m.format == SupportedFormat.FOLDER && !m.internalFilePath.isNullOrBlank()) {
                FileParserService.directoryByteSize(File(m.internalFilePath)).takeIf { it > 0L } ?: m.fileSize
            } else if (isInt && !m.internalFilePath.isNullOrBlank()) {
                File(m.internalFilePath).takeIf { it.exists() }?.length() ?: m.fileSize
            } else {
                m.fileSize
            }
            if (isInt) {
                internalBytes += effectiveSize
                internalCount++
                allDownloaded.add(
                    DownloadedStorageEntry(
                        id = "lib_${m.id}",
                        title = m.title,
                        category = DownloadedStorageCategory.LIBRARY,
                        subtitle = "${m.format.ext.uppercase()} · ${m.originalFilename}",
                        size = effectiveSize,
                        isInternal = true
                    )
                )
            } else {
                referenceBytes += effectiveSize
                referenceCount++
            }
            largest.add(LargestFileInfo(m.id, m.title, m.originalFilename, effectiveSize, isInt))
        }
        largest.sortByDescending { it.size }

        val stat = StatFs(Environment.getDataDirectory().path)
        val avail = stat.availableBlocksLong * stat.blockSizeLong
        val total = stat.blockCountLong * stat.blockSizeLong

        val vaultDir = File(context.filesDir, "kuro_vault")
        val vaultBytes = if (vaultDir.exists()) FileParserService.directoryByteSize(vaultDir) else 0L
        val vaultDataDir = File(vaultDir, "data")
        val vaultCount = vaultDataDir.listFiles { f ->
            f.isFile && f.name.endsWith(".enc", ignoreCase = true)
        }?.size ?: 0

        val videosDir = File(context.filesDir, "kuro_videos")
        val videosBytes = if (videosDir.exists()) FileParserService.directoryByteSize(videosDir) else 0L
        val videosFilesDir = File(videosDir, "files")
        val videoCatalogFile = File(videosDir, "catalog_v1.json")
        val parsedVideos = if (videoCatalogFile.exists()) {
            runCatching { json.decodeFromString<VideoCatalogReadPayload>(videoCatalogFile.readText()).videos }
                .getOrDefault(emptyList())
        } else emptyList()
        val seenVideoPaths = HashSet<String>()
        var videosCount = 0
        parsedVideos.forEach { vid ->
            val p = vid.internalPath?.takeIf { it.isNotBlank() } ?: return@forEach
            val f = File(p)
            if (f.exists() && f.isFile) {
                runCatching { f.canonicalPath }.getOrNull()?.let { seenVideoPaths.add(it) }
                val len = f.length().takeIf { it > 0L } ?: vid.fileSize
                videosCount++
                allDownloaded.add(
                    DownloadedStorageEntry(
                        id = "vid_${vid.id}",
                        title = vid.title,
                        category = DownloadedStorageCategory.VIDEO,
                        subtitle = vid.originalFilename.ifBlank { f.name },
                        size = len,
                        isInternal = true
                    )
                )
            }
        }
        videosFilesDir.listFiles { f -> f.isFile }?.forEach { f ->
            val cp = runCatching { f.canonicalPath }.getOrNull() ?: f.absolutePath
            if (cp !in seenVideoPaths) {
                videosCount++
                allDownloaded.add(
                    DownloadedStorageEntry(
                        id = "vid_file_${f.name}",
                        title = f.nameWithoutExtension,
                        category = DownloadedStorageCategory.VIDEO,
                        subtitle = f.name,
                        size = f.length(),
                        isInternal = true
                    )
                )
            }
        }

        // Music library + audio + lyrics + stream player caches
        val musicRoot = File(context.filesDir, "kuro_music")
        val musicAudioDir = File(musicRoot, "audio")
        val musicLyricsDir = File(context.filesDir, "kuro_music_lyrics")
        val innertubePlayersDir = File(context.filesDir, "innertubex_players")
        val musicBytes = (if (musicRoot.exists()) FileParserService.directoryByteSize(musicRoot) else 0L) +
            (if (musicLyricsDir.exists()) FileParserService.directoryByteSize(musicLyricsDir) else 0L) +
            (if (innertubePlayersDir.exists()) FileParserService.directoryByteSize(innertubePlayersDir) else 0L)
        val musicIndexFile = File(musicRoot, "music_library.json")
        val parsedTracks = if (musicIndexFile.exists()) {
            runCatching { json.decodeFromString<MusicLibraryIndex>(musicIndexFile.readText()).tracks }
                .getOrDefault(emptyList())
        } else emptyList()
        val seenMusicPaths = HashSet<String>()
        var musicCount = 0
        parsedTracks.forEach { track ->
            val p = track.filePath.takeIf { it.isNotBlank() } ?: return@forEach
            val f = File(p)
            if (!track.isStreamOnly && f.exists() && f.isFile) {
                runCatching { f.canonicalPath }.getOrNull()?.let { seenMusicPaths.add(it) }
                val len = f.length().takeIf { it > 0L } ?: track.fileSize
                musicCount++
                allDownloaded.add(
                    DownloadedStorageEntry(
                        id = "mus_${track.id}",
                        title = track.title,
                        category = DownloadedStorageCategory.MUSIC,
                        subtitle = "${track.artist} · ${track.album}",
                        size = len,
                        isInternal = true
                    )
                )
            }
        }
        musicAudioDir.listFiles { f -> f.isFile }?.forEach { f ->
            val cp = runCatching { f.canonicalPath }.getOrNull() ?: f.absolutePath
            if (cp !in seenMusicPaths) {
                musicCount++
                allDownloaded.add(
                    DownloadedStorageEntry(
                        id = "mus_file_${f.name}",
                        title = f.nameWithoutExtension,
                        category = DownloadedStorageCategory.MUSIC,
                        subtitle = "Audio descargado · ${f.name}",
                        size = f.length(),
                        isInternal = true
                    )
                )
            }
        }

        // Offline AI & translation models (Chat LLM, Book LLM, Manga HD Enhancer, Gen)
        val modelDirs = listOf(
            "ai_chat_models" to "Modelo Chat IA (LiteRT)",
            "kuro_book_llm_models" to "Modelo Traductor Libros IA",
            "kuro_ai_models" to "Modelo Mejora HD",
            "kuro_gen_models" to "Modelo Generación IA"
        )
        var aiModelsBytes = 0L
        var aiModelsCount = 0
        modelDirs.forEach { (dirName, label) ->
            val dir = File(context.filesDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { entry ->
                    val entryBytes = FileParserService.directoryByteSize(entry)
                    if (entryBytes > 0L) {
                        aiModelsBytes += entryBytes
                        aiModelsCount++
                        allDownloaded.add(
                            DownloadedStorageEntry(
                                id = "mdl_${dirName}_${entry.name}",
                                title = entry.nameWithoutExtension.ifBlank { entry.name },
                                category = DownloadedStorageCategory.AI_MODEL,
                                subtitle = "$label · ${entry.name}",
                                size = entryBytes,
                                isInternal = true
                            )
                        )
                    }
                }
            }
        }

        // AI chats, media & editor workspace
        val aiWorkspaceBytes = listOf(
            "ai_chat",
            "ai_chat_media",
            "generated_ai_images",
            "kuro_editor"
        ).sumOf { name ->
            File(context.filesDir, name).let { if (it.exists()) FileParserService.directoryByteSize(it) else 0L }
        }

        // Library metadata, covers, book/manga translation caches, custom fonts & backups
        val libraryMetaBytes = listOf(
            "kuro_covers",
            "kuro_manga_trans_cache",
            "kuro_book_tx_cache",
            "kuro_translations",
            "kuro_book_backups",
            "kuro_fonts",
            "kuro_meta",
            "kuro_batches",
            "kuro_tasks",
            "kuro_diagnostics",
            "kuro_offline_status"
        ).sumOf { name ->
            File(context.filesDir, name).let { if (it.exists()) FileParserService.directoryByteSize(it) else 0L }
        }

        val activeTasks: List<BackgroundBookTask> = runCatching {
            BackgroundTaskManagerRegistry.getOrCreate(context).tasks.value
        }.getOrDefault(emptyList())
        val residualBytes = MangaStorageOptimizer.estimateResidualStorageBytes(
            context = context,
            activeMangas = mangas,
            activeTasks = activeTasks,
            activeSeries = activeSeries,
            protectedMangaIds = protectedMangaIds
        )

        val dataRoot = context.filesDir.parentFile
        val totalAppDiskBytes = dataRoot?.listFiles()?.sumOf { child ->
            FileParserService.directoryByteSize(child)
        } ?: (FileParserService.directoryByteSize(context.filesDir) + FileParserService.directoryByteSize(context.cacheDir))

        allDownloaded.sortByDescending { it.size }

        StorageUsageStats(
            usedBytes = total - avail,
            availableBytes = avail,
            internalBytes = internalBytes,
            referenceBytes = referenceBytes,
            internalCount = internalCount,
            referenceCount = referenceCount,
            mangaCount = mangas.size,
            vaultBytes = vaultBytes,
            vaultCount = vaultCount,
            videosInternalBytes = videosBytes,
            videosInternalCount = videosCount,
            musicBytes = musicBytes,
            musicCount = musicCount,
            aiModelsBytes = aiModelsBytes,
            aiModelsCount = aiModelsCount,
            aiWorkspaceBytes = aiWorkspaceBytes,
            libraryMetaBytes = libraryMetaBytes,
            orphanResidualBytes = residualBytes,
            totalAppDiskBytes = totalAppDiskBytes,
            largestFiles = largest.take(10),
            allDownloadedItems = allDownloaded
        )
    }

    suspend fun optimizeMangaStorage(
        mangaId: String,
        preset: MangaCompressionPreset,
        onProgress: (processedPages: Int, totalPages: Int, detail: String) -> Unit = { _, _, _ -> }
    ): MangaOptimizationResult = withContext(Dispatchers.IO) {
        val manga = db.mangaDao().getById(mangaId)?.toDomain()
            ?: throw IllegalArgumentException("No se encontró el título en la biblioteca.")
        val result = MangaStorageOptimizer.optimizeManga(
            context = context,
            manga = manga,
            preset = preset,
            onProgress = onProgress
        )
        db.mangaDao().upsert(result.updatedManga.toEntity())
        result
    }

    suspend fun cleanResidualStorage(
        activeTasks: List<BackgroundBookTask>,
        protectedMangaIds: Set<String> = emptySet()
    ): StorageCleanupReport = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        val activeSeries = db.seriesDao().getAll().map { it.toDomain() }
        MangaStorageOptimizer.cleanOrphanTempAndStagingStorage(
            context = context,
            activeMangas = mangas,
            activeTasks = activeTasks,
            activeSeries = activeSeries,
            protectedMangaIds = protectedMangaIds
        )
    }

    // --- Series ---
    suspend fun saveSeries(series: Series) = withContext(Dispatchers.IO) {
        db.seriesDao().upsert(series.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun deleteSeries(seriesId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val mangas = db.mangaDao().getAll().map { it.toDomain() }.filter { it.seriesId == seriesId }
            for (m in mangas) {
                db.mangaDao().upsert(m.copy(seriesId = null, volumeNumber = null, volumeLabel = null, orderIndex = null).toEntity())
            }
            db.seriesDao().deleteById(seriesId)
        }
    }

    suspend fun addTomeToSeries(
        seriesId: String,
        mangaId: String,
        volumeNumber: Int? = null,
        volumeLabel: String? = null
    ) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val series = db.seriesDao().getById(seriesId)?.toDomain() ?: return@withTransaction
            val manga = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withTransaction

            if (manga.seriesId != null && manga.seriesId != seriesId) {
                removeTomeFromSeries(mangaId)
            }

            val currentTomes = series.tomeIds.toMutableList()
            if (!currentTomes.contains(mangaId)) currentTomes.add(mangaId)

            val nextNum = volumeNumber ?: manga.volumeNumber ?: currentTomes.size
            val updatedManga = manga.copy(
                seriesId = seriesId,
                volumeNumber = nextNum,
                volumeLabel = volumeLabel ?: "Tomo $nextNum",
                orderIndex = currentTomes.indexOf(mangaId)
            )
            val updatedSeries = series.copy(
                tomeIds = currentTomes,
                coverPath = series.coverPath ?: manga.coverPath.takeIf { it.isNotBlank() },
                updatedAt = System.currentTimeMillis()
            )
            db.seriesDao().upsert(updatedSeries.toEntity())
            db.mangaDao().upsert(updatedManga.toEntity())
        }
    }

    suspend fun removeTomeFromSeries(mangaId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val manga = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withTransaction
            val sid = manga.seriesId ?: return@withTransaction
            db.seriesDao().getById(sid)?.toDomain()?.let { s ->
                db.seriesDao().upsert(s.copy(tomeIds = s.tomeIds.filter { it != mangaId }, updatedAt = System.currentTimeMillis()).toEntity())
            }
            db.mangaDao().upsert(manga.copy(seriesId = null, volumeNumber = null, volumeLabel = null, orderIndex = null).toEntity())
        }
    }

    suspend fun reorderSeriesTomes(seriesId: String, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val series = db.seriesDao().getById(seriesId)?.toDomain() ?: return@withTransaction
            db.seriesDao().upsert(series.copy(tomeIds = orderedIds, sortBy = "manual", updatedAt = System.currentTimeMillis()).toEntity())
            orderedIds.forEachIndexed { idx, id ->
                db.mangaDao().getById(id)?.toDomain()?.let { m ->
                    db.mangaDao().upsert(m.copy(orderIndex = idx).toEntity())
                }
            }
        }
    }

    // --- Collections ---
    suspend fun saveCollection(col: Collection) = withContext(Dispatchers.IO) {
        db.collectionDao().upsert(col.toEntity())
    }

    suspend fun deleteCollection(id: String) = withContext(Dispatchers.IO) {
        db.collectionDao().deleteById(id)
    }

    // --- Bookmarks ---
    suspend fun saveBookmark(bookmark: Bookmark) = withContext(Dispatchers.IO) {
        db.bookmarkDao().upsert(bookmark.toEntity())
    }

    suspend fun deleteBookmark(id: String) = withContext(Dispatchers.IO) {
        db.bookmarkDao().deleteById(id)
    }

    suspend fun clearAllData() = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        mangas.forEach { m ->
            m.internalFilePath?.let { File(it).deleteRecursively() }
            FileParserService.invalidateEpubCache(context, m.id)
            runCatching { File(context.cacheDir, "kuro_archive_${m.id}").deleteRecursively() }
        }
        File(context.filesDir, "kuro_files").deleteRecursively()
        File(context.filesDir, "kuro_folders").deleteRecursively()
        File(context.filesDir, "kuro_covers").deleteRecursively()
        runCatching { com.example.data.reader.MangaTranslationCache(context).clearAllCache() }
        db.withTransaction {
            db.mangaDao().clearAll()
            db.seriesDao().clearAll()
            db.bookmarkDao().clearAll()
            db.collectionDao().clearAll()
            db.collectionDao().upsertAll(DEFAULT_COLLECTIONS_LIST.map { it.toEntity() })
        }
    }

    // --- Backup & Restore ---
    private fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())

    suspend fun exportBackupJsonToUri(
        uri: Uri,
        scope: BackupScope,
        custom: BackupCustomOptions = BackupCustomOptions()
    ) = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        val series = db.seriesDao().getAll().map { it.toDomain() }
        val collections = db.collectionDao().getAll().map { it.toDomain() }
        val bookmarks = db.bookmarkDao().getAll().map { it.toDomain() }
        val settings = settingsStore.getSettings()

        val payload = when (scope) {
            BackupScope.CONFIG_PROGRESS -> BackupPayload(
                manifest = BackupManifest(
                    exportedAt = nowIso(),
                    scope = scope,
                    counts = BackupCounts(mangas = mangas.size, bookmarks = bookmarks.size)
                ),
                settings = settings,
                bookmarks = bookmarks,
                readingProgress = mangas.map {
                    ReadingProgressBackupItem(
                        id = it.id,
                        title = it.title,
                        originalFilename = it.originalFilename,
                        currentPage = it.currentPage,
                        scrollPosition = it.scrollPosition,
                        status = it.status,
                        lastReadDate = it.lastReadDate,
                        isFavorite = it.isFavorite
                    )
                }
            )

            BackupScope.LIBRARY_ORG -> BackupPayload(
                manifest = BackupManifest(
                    exportedAt = nowIso(),
                    scope = scope,
                    counts = BackupCounts(
                        mangas = mangas.size,
                        series = series.size,
                        collections = collections.size,
                        bookmarks = bookmarks.size
                    )
                ),
                settings = settings,
                series = series,
                collections = collections,
                bookmarks = bookmarks,
                mangas = mangas
            )

            BackupScope.CUSTOM -> BackupPayload(
                manifest = BackupManifest(
                    exportedAt = nowIso(),
                    scope = scope,
                    counts = BackupCounts(
                        mangas = if (custom.includeMangaMetadata) mangas.size else 0,
                        series = if (custom.includeSeries) series.size else 0,
                        collections = if (custom.includeCollections) collections.size else 0,
                        bookmarks = if (custom.includeBookmarks) bookmarks.size else 0
                    )
                ),
                settings = if (custom.includeSettings) settings else null,
                series = if (custom.includeSeries) series else null,
                collections = if (custom.includeCollections) collections else null,
                bookmarks = if (custom.includeBookmarks) bookmarks else null,
                mangas = if (custom.includeMangaMetadata) mangas else null
            )

            BackupScope.FULL_WITH_FILES -> BackupPayload(
                manifest = BackupManifest(exportedAt = nowIso(), scope = scope),
                settings = settings,
                series = series,
                collections = collections,
                bookmarks = bookmarks,
                mangas = mangas
            )
        }

        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("No se pudo escribir el archivo de respaldo.")
    }

    suspend fun exportFullZipToUri(
        uri: Uri,
        onProgress: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        val series = db.seriesDao().getAll().map { it.toDomain() }
        val collections = db.collectionDao().getAll().map { it.toDomain() }
        val bookmarks = db.bookmarkDao().getAll().map { it.toDomain() }
        val settings = settingsStore.getSettings()

        val internalMangas = mangas.filter { it.storageType == StorageType.INTERNAL && !it.internalFilePath.isNullOrBlank() }
        val fileEntries = mutableListOf<BackupFileEntry>()

        context.contentResolver.openOutputStream(uri)?.use { rawOut ->
            ZipOutputStream(java.io.BufferedOutputStream(rawOut, 2 * 1024 * 1024)).use { zos ->
                zos.setLevel(java.util.zip.Deflater.BEST_SPEED)
                val copyBuf = ByteArray(256 * 1024)
                internalMangas.forEachIndexed { idx, m ->
                    val file = File(m.internalFilePath!!)
                    if (file.exists() && file.isFile) {
                        onProgress("Empaquetando tomo ${idx + 1}/${internalMangas.size}: ${m.title}")
                        val safeName = "${m.id}_${m.originalFilename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                        zos.putNextEntry(ZipEntry("manga_files/$safeName"))
                        file.inputStream().use { inp ->
                            var n = inp.read(copyBuf)
                            while (n >= 0) {
                                if (n > 0) zos.write(copyBuf, 0, n)
                                n = inp.read(copyBuf)
                            }
                        }
                        zos.closeEntry()
                        fileEntries.add(BackupFileEntry(m.id, safeName, file.length()))
                    }
                }

                val payload = BackupPayload(
                    manifest = BackupManifest(
                        exportedAt = nowIso(),
                        scope = BackupScope.FULL_WITH_FILES,
                        counts = BackupCounts(
                            mangas = mangas.size,
                            series = series.size,
                            collections = collections.size,
                            bookmarks = bookmarks.size,
                            filesIncluded = fileEntries.size
                        ),
                        fileList = fileEntries
                    ),
                    settings = settings,
                    series = series,
                    collections = collections,
                    bookmarks = bookmarks,
                    mangas = mangas
                )

                onProgress("Guardando manifiesto...")
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        } ?: throw IllegalStateException("No se pudo crear el paquete ZIP de respaldo.")
    }

    suspend fun exportSelectiveToUri(
        destUri: Uri,
        selectedMangaIds: Set<String>,
        format: BackupExportFormat,
        onProgress: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val allMangas = db.mangaDao().getAll().map { it.toDomain() }
        val selected = allMangas.filter { it.id in selectedMangaIds }
        if (selected.isEmpty()) throw IllegalArgumentException("Selecciona al menos un título para exportar.")

        when (format) {
            BackupExportFormat.KUROBACKUP -> {
                BackupExportManager.exportKuroBackupToUri(
                    context = context,
                    destUri = destUri,
                    selectedMangas = selected,
                    allSeries = db.seriesDao().getAll().map { it.toDomain() },
                    allCollections = db.collectionDao().getAll().map { it.toDomain() },
                    allBookmarks = db.bookmarkDao().getAll().map { it.toDomain() },
                    settings = settingsStore.getSettings(),
                    onProgress = onProgress
                )
            }
            BackupExportFormat.ZIP -> {
                BackupExportManager.exportPortableZipToUri(context, destUri, selected, onProgress)
            }
            BackupExportFormat.PDF -> {
                BackupExportManager.exportSinglePdfToUri(context, destUri, selected.first(), onProgress)
            }
            BackupExportFormat.EPUB -> {
                BackupExportManager.exportSingleEpubToUri(context, destUri, selected.first(), onProgress)
            }
        }
    }

    suspend fun exportSelectiveMultipleToTreeUri(
        treeUri: Uri,
        selectedMangaIds: Set<String>,
        format: BackupExportFormat,
        onProgress: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val allMangas = db.mangaDao().getAll().map { it.toDomain() }
        val selected = allMangas.filter { it.id in selectedMangaIds }
        if (selected.isEmpty()) throw IllegalArgumentException("Selecciona al menos un título para exportar.")
        BackupExportManager.exportMultipleToTreeUri(context, treeUri, selected, format, onProgress)
    }

    suspend fun inspectBackupUri(uri: Uri): BackupInspection = withContext(Dispatchers.IO) {
        val (name, _) = FileParserService.queryUriDisplayNameAndSize(context, uri)
        val lowerName = name.lowercase()
        val isKuroBackup = lowerName.endsWith(".kurobackup")
        val isZipArchive = isKuroBackup || lowerName.endsWith(".zip")
        val existingMangas = db.mangaDao().getAll().map { it.toDomain() }

        if (isZipArchive) {
            var manifestText: String? = null
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "manifest.json" || entry.name == "kuro_manifest_v3.json") {
                            manifestText = zis.readBytes().toString(Charsets.UTF_8)
                            break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            if (manifestText != null) {
                val payload = json.decodeFromString<BackupPayload>(manifestText!!)
                val duplicates = findDuplicates(existingMangas, payload.mangas.orEmpty())
                return@withContext BackupInspection(
                    isZip = true,
                    isKuroBackup = isKuroBackup,
                    isPortableZip = false,
                    manifest = payload.manifest,
                    payload = payload,
                    sourceUri = uri,
                    duplicateTitles = duplicates
                )
            }

            // Fallback: try importing compatible portable chapter-folder ZIP
            val portableItems = BackupExportManager.inspectPortableZipStructure(context, uri, name)
            val duplicates = findDuplicates(existingMangas, portableItems)
            val syntheticManifest = BackupManifest(
                version = 3,
                schemaVersion = "zip-portable",
                exportedAt = nowIso(),
                scope = BackupScope.FULL_WITH_FILES,
                counts = BackupCounts(mangas = portableItems.size, filesIncluded = portableItems.size)
            )
            return@withContext BackupInspection(
                isZip = true,
                isKuroBackup = false,
                isPortableZip = true,
                manifest = syntheticManifest,
                payload = BackupPayload(manifest = syntheticManifest, mangas = portableItems),
                sourceUri = uri,
                duplicateTitles = duplicates,
                portableItems = portableItems
            )
        } else {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalArgumentException("No se pudo leer el archivo de respaldo.")
            val payload = json.decodeFromString<BackupPayload>(text)
            val duplicates = findDuplicates(existingMangas, payload.mangas.orEmpty())
            BackupInspection(
                isZip = false,
                isKuroBackup = false,
                manifest = payload.manifest,
                payload = payload,
                sourceUri = uri,
                duplicateTitles = duplicates
            )
        }
    }

    private fun findDuplicates(existing: List<MangaItem>, incoming: List<MangaItem>): List<String> {
        return incoming.filter { inc ->
            findMatchingExistingManga(existing, inc) != null
        }.map { it.title }
    }

    private fun findMatchingExistingManga(existing: List<MangaItem>, incoming: MangaItem): MangaItem? {
        return existing.firstOrNull { cur ->
            cur.id == incoming.id ||
                (cur.title.trim().equals(incoming.title.trim(), ignoreCase = true) &&
                    cur.author.trim().equals(incoming.author.trim(), ignoreCase = true)) ||
                (cur.originalFilename.isNotBlank() && cur.originalFilename.equals(incoming.originalFilename, ignoreCase = true))
        }
    }

    suspend fun applyRestore(
        inspection: BackupInspection,
        overwrite: Boolean,
        onProgress: (String) -> Unit
    ): RestoreSummary {
        return applyRestoreWithResolution(
            inspection = inspection,
            resolution = if (overwrite) DuplicateConflictResolution.OVERWRITE_EXISTING else DuplicateConflictResolution.SKIP_DUPLICATES,
            clearLibraryFirst = overwrite,
            onProgress = onProgress
        )
    }

    suspend fun applyRestoreWithResolution(
        inspection: BackupInspection,
        resolution: DuplicateConflictResolution,
        clearLibraryFirst: Boolean = false,
        onProgress: (String) -> Unit
    ): RestoreSummary = withContext(Dispatchers.IO) {
        if (clearLibraryFirst) {
            onProgress("Limpiando biblioteca existente...")
            clearAllData()
        }

        if (inspection.isPortableZip) {
            val existing = db.mangaDao().getAll().map { it.toDomain() }
            var restored = 0
            var skipped = 0
            inspection.portableItems.forEach { item ->
                val match = findMatchingExistingManga(existing, item)
                if (match != null) {
                    when (resolution) {
                        DuplicateConflictResolution.SKIP_DUPLICATES -> {
                            item.internalFilePath?.let { runCatching { File(it).delete() } }
                            item.coverPath.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
                            skipped++
                        }
                        DuplicateConflictResolution.KEEP_AS_COPY -> {
                            db.mangaDao().upsert(item.copy(title = "${item.title} (Copia)").toEntity())
                            restored++
                        }
                        DuplicateConflictResolution.OVERWRITE_EXISTING -> {
                            match.internalFilePath?.let { runCatching { File(it).delete() } }
                            FileParserService.invalidateEpubCache(context, match.id)
                            db.mangaDao().upsert(item.copy(id = match.id).toEntity())
                            restored++
                        }
                    }
                } else {
                    db.mangaDao().upsert(item.toEntity())
                    restored++
                }
            }
            return@withContext RestoreSummary(
                mangasRestored = restored,
                seriesRestored = 0,
                collectionsRestored = 0,
                bookmarksRestored = 0,
                filesRestored = restored,
                duplicatesSkipped = skipped
            )
        }

        val payload = inspection.payload
        val existingMangas = db.mangaDao().getAll().map { it.toDomain() }
        val idRemap = mutableMapOf<String, String>()
        val skippedIds = mutableSetOf<String>()

        payload.mangas?.forEach { m ->
            val match = findMatchingExistingManga(existingMangas, m)
            if (match != null) {
                when (resolution) {
                    DuplicateConflictResolution.SKIP_DUPLICATES -> skippedIds.add(m.id)
                    DuplicateConflictResolution.KEEP_AS_COPY -> {
                        val freshId = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                        idRemap[m.id] = freshId
                    }
                    DuplicateConflictResolution.OVERWRITE_EXISTING -> {
                        idRemap[m.id] = match.id
                    }
                }
            }
        }

        val restoredPaths = mutableMapOf<String, String>()
        val restoredCovers = mutableMapOf<String, String>()
        var filesRestored = 0

        if (inspection.isZip) {
            val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
            val foldersDir = File(context.filesDir, "kuro_folders").apply { mkdirs() }
            val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
            val byName = payload.manifest.fileList.associateBy { "manga_files/${it.filename}" }

            context.contentResolver.openInputStream(inspection.sourceUri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        when {
                            byName.containsKey(name) -> {
                                val fileMeta = byName.getValue(name)
                                if (fileMeta.mangaId !in skippedIds) {
                                    val targetId = idRemap[fileMeta.mangaId] ?: fileMeta.mangaId
                                    val outName = if (targetId == fileMeta.mangaId) fileMeta.filename else "${targetId}_${fileMeta.filename.substringAfter('_')}"
                                    onProgress("Restaurando archivo: $outName")
                                    val outFile = File(filesDir, outName)
                                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                                    restoredPaths[fileMeta.mangaId] = outFile.absolutePath
                                    filesRestored++
                                }
                            }
                            name.startsWith("manga_folders/") && !entry.isDirectory -> {
                                val rest = name.removePrefix("manga_folders/")
                                val origId = rest.substringBefore('/')
                                val relPath = rest.substringAfter('/', "")
                                if (origId !in skippedIds && relPath.isNotBlank()) {
                                    val targetId = idRemap[origId] ?: origId
                                    val destFolder = File(foldersDir, targetId).apply { mkdirs() }
                                    val outFile = File(destFolder, relPath)
                                    val safeDest = outFile.canonicalPath.startsWith(destFolder.canonicalPath)
                                    if (safeDest) {
                                        outFile.parentFile?.mkdirs()
                                        FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                                        restoredPaths[origId] = destFolder.absolutePath
                                        filesRestored++
                                    }
                                }
                            }
                            name.startsWith("covers/") && !entry.isDirectory -> {
                                val origId = name.removePrefix("covers/").substringBefore("_cover.")
                                if (origId !in skippedIds && origId.isNotBlank()) {
                                    val targetId = idRemap[origId] ?: origId
                                    val outCover = File(coversDir, "${targetId}_cover.jpg")
                                    FileOutputStream(outCover).use { fos -> zis.copyTo(fos) }
                                    restoredCovers[origId] = outCover.absolutePath
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }

        onProgress("Restaurando ajustes y organización...")
        if (clearLibraryFirst || existingMangas.isEmpty()) {
            payload.settings?.let { settingsStore.setSettings(it) }
        }

        var seriesRestored = 0
        payload.series?.forEach {
            if (clearLibraryFirst || db.seriesDao().getById(it.id) == null) {
                db.seriesDao().upsert(it.toEntity())
                seriesRestored++
            }
        }

        val existingColIds = db.collectionDao().getAll().map { it.id }.toSet()
        var colsRestored = 0
        payload.collections?.forEach {
            if (clearLibraryFirst || it.id !in existingColIds) {
                db.collectionDao().upsert(it.toEntity())
                colsRestored++
            }
        }

        var bmRestored = 0
        payload.bookmarks?.forEach { bm ->
            if (bm.mangaId !in skippedIds) {
                val targetMangaId = idRemap[bm.mangaId] ?: bm.mangaId
                val finalBm = if (targetMangaId == bm.mangaId) bm else bm.copy(id = "bm_${System.currentTimeMillis()}_${bmRestored}", mangaId = targetMangaId)
                db.bookmarkDao().upsert(finalBm.toEntity())
                bmRestored++
            }
        }

        var mangasRestored = 0
        if (payload.mangas != null) {
            payload.mangas.forEach { m ->
                if (m.id !in skippedIds) {
                    val targetId = idRemap[m.id] ?: m.id
                    val isCopy = resolution == DuplicateConflictResolution.KEEP_AS_COPY && idRemap.containsKey(m.id)
                    val restoredFile = restoredPaths[m.id]
                    val restoredCover = restoredCovers[m.id] ?: m.coverPath
                    val remappedChapters = if (targetId == m.id) m.chapters else m.chapters.map { ch ->
                        ch.copy(id = "${targetId}_ch${ch.chapterNumber}", mangaId = targetId)
                    }
                    val finalManga = m.copy(
                        id = targetId,
                        title = if (isCopy) "${m.title} (Copia)" else m.title,
                        coverPath = restoredCover,
                        chapters = remappedChapters,
                        storageType = if (restoredFile != null) StorageType.INTERNAL else m.storageType,
                        internalFilePath = restoredFile ?: m.internalFilePath,
                        isAvailable = if (restoredFile != null) true else m.isAvailable
                    )
                    db.mangaDao().upsert(finalManga.toEntity())
                    mangasRestored++
                }
            }
        } else if (payload.readingProgress != null) {
            payload.readingProgress.forEach { p ->
                db.mangaDao().getById(p.id)?.toDomain()?.let { existing ->
                    db.mangaDao().upsert(
                        existing.copy(
                            currentPage = p.currentPage,
                            scrollPosition = p.scrollPosition,
                            status = p.status,
                            lastReadDate = p.lastReadDate,
                            isFavorite = p.isFavorite
                        ).toEntity()
                    )
                    mangasRestored++
                }
            }
        }

        RestoreSummary(
            mangasRestored = mangasRestored,
            seriesRestored = seriesRestored,
            collectionsRestored = colsRestored,
            bookmarksRestored = bmRestored,
            filesRestored = filesRestored,
            duplicatesSkipped = skippedIds.size
        )
    }
}
