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
import com.example.data.parser.FileParserService
import com.example.data.web.WebMangaCreator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class StorageUsageStats(
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val internalBytes: Long = 0L,
    val referenceBytes: Long = 0L,
    val internalCount: Int = 0,
    val referenceCount: Int = 0,
    val mangaCount: Int = 0,
    val largestFiles: List<LargestFileInfo> = emptyList()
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
    val manifest: BackupManifest,
    val payload: BackupPayload,
    val sourceUri: Uri
)

data class RestoreSummary(
    val mangasRestored: Int,
    val seriesRestored: Int,
    val collectionsRestored: Int,
    val bookmarksRestored: Int,
    val filesRestored: Int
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

    val mangasFlow: Flow<List<MangaItem>> = db.mangaDao().observeAll().map { list -> list.map { it.toDomain() } }
    val seriesFlow: Flow<List<Series>> = db.seriesDao().observeAll().map { list -> list.map { it.toDomain() } }
    val collectionsFlow: Flow<List<Collection>> = db.collectionDao().observeAll().map { list -> list.map { it.toDomain() } }
    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    fun observeBookmarks(mangaId: String): Flow<List<Bookmark>> =
        db.bookmarkDao().observeForManga(mangaId).map { list -> list.map { it.toDomain() } }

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
        val existing = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withContext
        val clamped = currentPage.coerceIn(1, existing.pageCount.coerceAtLeast(1))
        val nextStatus = when {
            existing.pageCount > 0 && clamped >= existing.pageCount -> ReadingStatus.COMPLETED
            existing.status == ReadingStatus.PLAN_TO_READ -> ReadingStatus.READING
            else -> existing.status
        }
        db.mangaDao().upsert(
            existing.copy(
                currentPage = clamped,
                scrollPosition = scrollPosition,
                lastReadDate = System.currentTimeMillis(),
                status = nextStatus
            ).toEntity()
        )
    }

    suspend fun toggleFavorite(manga: MangaItem) {
        saveManga(manga.copy(isFavorite = !manga.isFavorite))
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
        if (targetSeriesId != null && finalManga.seriesId != targetSeriesId) {
            addTomeToSeries(targetSeriesId, finalManga.id)
        }
        finalManga
    }

    suspend fun importFolderFromUri(
        treeUri: Uri,
        strategy: StorageType,
        targetSeriesId: String? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val item = FileParserService.importImageFolderFromTreeUri(context, treeUri, strategy)
        db.mangaDao().upsert(item.toEntity())
        if (targetSeriesId != null) {
            addTomeToSeries(targetSeriesId, item.id)
        }
        item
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
            onProgress = onProgress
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
            val bytes = m.internalFilePath?.let { File(it) }?.takeIf { it.exists() }?.length() ?: m.fileSize
            deleteManga(id, internalOnly = true)
            count++
            freedBytes += bytes
        }
        count to freedBytes
    }

    suspend fun getStorageUsage(): StorageUsageStats = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }
        var internalBytes = 0L
        var referenceBytes = 0L
        var internalCount = 0
        var referenceCount = 0
        val largest = mutableListOf<LargestFileInfo>()

        for (m in mangas) {
            val isInt = m.storageType == StorageType.INTERNAL
            if (isInt) {
                internalBytes += m.fileSize
                internalCount++
            } else {
                referenceBytes += m.fileSize
                referenceCount++
            }
            largest.add(LargestFileInfo(m.id, m.title, m.originalFilename, m.fileSize, isInt))
        }
        largest.sortByDescending { it.size }

        val stat = StatFs(Environment.getDataDirectory().path)
        val avail = stat.availableBlocksLong * stat.blockSizeLong
        val total = stat.blockCountLong * stat.blockSizeLong

        StorageUsageStats(
            usedBytes = total - avail,
            availableBytes = avail,
            internalBytes = internalBytes,
            referenceBytes = referenceBytes,
            internalCount = internalCount,
            referenceCount = referenceCount,
            mangaCount = mangas.size,
            largestFiles = largest.take(10)
        )
    }

    // --- Series ---
    suspend fun saveSeries(series: Series) = withContext(Dispatchers.IO) {
        db.seriesDao().upsert(series.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun deleteSeries(seriesId: String) = withContext(Dispatchers.IO) {
        val mangas = db.mangaDao().getAll().map { it.toDomain() }.filter { it.seriesId == seriesId }
        for (m in mangas) {
            db.mangaDao().upsert(m.copy(seriesId = null, volumeNumber = null, volumeLabel = null, orderIndex = null).toEntity())
        }
        db.seriesDao().deleteById(seriesId)
    }

    suspend fun addTomeToSeries(
        seriesId: String,
        mangaId: String,
        volumeNumber: Int? = null,
        volumeLabel: String? = null
    ) = withContext(Dispatchers.IO) {
        val series = db.seriesDao().getById(seriesId)?.toDomain() ?: return@withContext
        val manga = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withContext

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

    suspend fun removeTomeFromSeries(mangaId: String) = withContext(Dispatchers.IO) {
        val manga = db.mangaDao().getById(mangaId)?.toDomain() ?: return@withContext
        val sid = manga.seriesId ?: return@withContext
        db.seriesDao().getById(sid)?.toDomain()?.let { s ->
            db.seriesDao().upsert(s.copy(tomeIds = s.tomeIds.filter { it != mangaId }, updatedAt = System.currentTimeMillis()).toEntity())
        }
        db.mangaDao().upsert(manga.copy(seriesId = null, volumeNumber = null, volumeLabel = null, orderIndex = null).toEntity())
    }

    suspend fun reorderSeriesTomes(seriesId: String, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        val series = db.seriesDao().getById(seriesId)?.toDomain() ?: return@withContext
        db.seriesDao().upsert(series.copy(tomeIds = orderedIds, sortBy = "manual", updatedAt = System.currentTimeMillis()).toEntity())
        orderedIds.forEachIndexed { idx, id ->
            db.mangaDao().getById(id)?.toDomain()?.let { m ->
                db.mangaDao().upsert(m.copy(orderIndex = idx).toEntity())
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
        }
        File(context.filesDir, "kuro_files").deleteRecursively()
        File(context.filesDir, "kuro_folders").deleteRecursively()
        File(context.filesDir, "kuro_covers").deleteRecursively()
        db.mangaDao().clearAll()
        db.seriesDao().clearAll()
        db.bookmarkDao().clearAll()
        db.collectionDao().clearAll()
        db.collectionDao().upsertAll(DEFAULT_COLLECTIONS_LIST.map { it.toEntity() })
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
            ZipOutputStream(rawOut).use { zos ->
                internalMangas.forEachIndexed { idx, m ->
                    val file = File(m.internalFilePath!!)
                    if (file.exists() && file.isFile) {
                        onProgress("Empaquetando tomo ${idx + 1}/${internalMangas.size}: ${m.title}")
                        val safeName = "${m.id}_${m.originalFilename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                        zos.putNextEntry(ZipEntry("manga_files/$safeName"))
                        file.inputStream().use { it.copyTo(zos) }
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

    suspend fun inspectBackupUri(uri: Uri): BackupInspection = withContext(Dispatchers.IO) {
        val (name, _) = FileParserService.queryUriDisplayNameAndSize(context, uri)
        val isZip = name.lowercase().endsWith(".zip")
        if (isZip) {
            var manifestText: String? = null
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "manifest.json") {
                            manifestText = zis.readBytes().toString(Charsets.UTF_8)
                            break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            val text = manifestText
                ?: throw IllegalArgumentException("El archivo ZIP no contiene un manifiesto válido de Kuro Library (manifest.json).")
            val payload = json.decodeFromString<BackupPayload>(text)
            BackupInspection(isZip = true, manifest = payload.manifest, payload = payload, sourceUri = uri)
        } else {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalArgumentException("No se pudo leer el archivo JSON.")
            val payload = json.decodeFromString<BackupPayload>(text)
            BackupInspection(isZip = false, manifest = payload.manifest, payload = payload, sourceUri = uri)
        }
    }

    suspend fun applyRestore(
        inspection: BackupInspection,
        overwrite: Boolean,
        onProgress: (String) -> Unit
    ): RestoreSummary = withContext(Dispatchers.IO) {
        if (overwrite) {
            onProgress("Limpiando base de datos existente...")
            clearAllData()
        }

        val payload = inspection.payload
        val restoredPaths = mutableMapOf<String, String>()
        var filesRestored = 0

        if (inspection.isZip && payload.manifest.fileList.isNotEmpty()) {
            val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
            val byName = payload.manifest.fileList.associateBy { "manga_files/${it.filename}" }
            context.contentResolver.openInputStream(inspection.sourceUri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val fileMeta = byName[entry.name]
                        if (fileMeta != null) {
                            onProgress("Restaurando documento: ${fileMeta.filename}")
                            val outFile = File(filesDir, fileMeta.filename)
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                            restoredPaths[fileMeta.mangaId] = outFile.absolutePath
                            filesRestored++
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }

        onProgress("Restaurando ajustes y organización...")
        payload.settings?.let { settingsStore.setSettings(it) }

        var seriesRestored = 0
        payload.series?.forEach {
            db.seriesDao().upsert(it.toEntity())
            seriesRestored++
        }

        var colsRestored = 0
        payload.collections?.forEach {
            db.collectionDao().upsert(it.toEntity())
            colsRestored++
        }

        var bmRestored = 0
        payload.bookmarks?.forEach {
            db.bookmarkDao().upsert(it.toEntity())
            bmRestored++
        }

        var mangasRestored = 0
        if (payload.mangas != null) {
            payload.mangas.forEach { m ->
                val restoredFile = restoredPaths[m.id]
                val finalManga = if (restoredFile != null) {
                    m.copy(storageType = StorageType.INTERNAL, internalFilePath = restoredFile, isAvailable = true)
                } else {
                    m
                }
                db.mangaDao().upsert(finalManga.toEntity())
                mangasRestored++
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
            filesRestored = filesRestored
        )
    }
}
