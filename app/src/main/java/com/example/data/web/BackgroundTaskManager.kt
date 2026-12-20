package com.example.data.web

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.documentfile.provider.DocumentFile
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.audio.AudiobookChapterText
import com.example.data.audio.AudiobookTextExtractor
import com.example.data.local.KuroDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.ChapterDownloadStatus
import com.example.data.model.ChapterImageDownloadDetail
import com.example.data.model.ChapterTaskState
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.DocumentTranslationStage
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StagedWebChapter
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.repository.FailedOfflineItem
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineStatusStore
import com.example.data.video.VideoDownloadForegroundService
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@Serializable
enum class BackgroundTaskStage(val stepIndex: Int, val labelEs: String, val labelEn: String) {
    ANALYZING_SOURCE(1, "Analizando fuente", "Analyzing source"),
    DOWNLOADING_CONTENT(2, "Descargando capítulos", "Downloading chapters"),
    VERIFYING_DOWNLOAD(3, "Verificando descarga", "Verifying download"),
    EXTRACTING_CLEANING(4, "Extrayendo y limpiando contenido", "Extracting & cleaning content"),
    BACKING_UP_ORIGINAL(5, "Respaldando versión original", "Backing up original"),
    TRANSLATING(6, "Traduciendo por documento agrupado", "Translating grouped document"),
    BUILDING_EPUB_CBZ(7, "Empaquetando archivo offline", "Building offline package"),
    VALIDATING_FINAL(8, "Validando integridad final", "Validating final file"),
    SAVING_OFFLINE(9, "Guardando en biblioteca offline", "Saving to offline library")
}

@Serializable
enum class BackgroundTaskStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

@Serializable
enum class BackgroundTaskKind {
    BOOK_CRAWL,
    MANUAL_MANGA,
    DOCUMENT_TRANSLATION
}

@Serializable
data class SerializedChapterLink(
    val canonicalUrl: String,
    val url: String,
    val title: String,
    val index: Int,
    val discoveryOrder: Int,
    val isLocked: Boolean = false,
    val lockReason: String = ""
)

@Serializable
data class SerializedNovelChapterCheckpoint(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val htmlBody: String,
    val plainPreview: String,
    val wordCount: Int
)

@Serializable
data class SerializedWebImage(
    val id: String,
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val alt: String = "",
    val isCanvasDataUri: Boolean = false,
    val selected: Boolean = true,
    val highResUrl: String? = null,
    val viewerPageUrl: String? = null,
    val lastError: String? = null,
    val candidateUrls: List<String> = emptyList()
) {
    fun toDomain() = ExtractedWebImage(
        id = id,
        url = url,
        width = width,
        height = height,
        alt = alt,
        isCanvasDataUri = isCanvasDataUri,
        selected = selected,
        highResUrl = highResUrl,
        viewerPageUrl = viewerPageUrl,
        lastError = lastError,
        candidateUrls = candidateUrls
    )

    companion object {
        fun fromDomain(img: ExtractedWebImage) = SerializedWebImage(
            id = img.id,
            url = img.url,
            width = img.width,
            height = img.height,
            alt = img.alt,
            isCanvasDataUri = img.isCanvasDataUri,
            selected = img.selected,
            highResUrl = img.highResUrl,
            viewerPageUrl = img.viewerPageUrl,
            lastError = img.lastError,
            candidateUrls = img.candidateUrls
        )
    }
}

@Serializable
data class SerializedStagedMangaChapter(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val pageUrl: String,
    val userAgent: String = "",
    val cookies: String = "",
    val images: List<SerializedWebImage> = emptyList()
) {
    fun toDomain() = StagedWebChapter(
        id = id,
        chapterNumber = chapterNumber,
        title = title,
        pageUrl = pageUrl,
        userAgent = userAgent,
        cookies = cookies,
        images = images.map { it.toDomain() }
    )

    companion object {
        fun fromDomain(ch: StagedWebChapter) = SerializedStagedMangaChapter(
            id = ch.id,
            chapterNumber = ch.chapterNumber,
            title = ch.title,
            pageUrl = ch.pageUrl,
            userAgent = ch.userAgent,
            cookies = ch.cookies,
            images = ch.images.map { SerializedWebImage.fromDomain(it) }
        )
    }
}

@Serializable
data class SerializedDownloadedMangaPage(
    val chapterIdx: Int,
    val imageIdx: Int,
    val imageId: String,
    val filePath: String,
    val ext: String,
    val urlUsed: String,
    val width: Int,
    val height: Int,
    val byteSize: Long,
    val isThumbnailWarning: Boolean,
    val candidatesTested: Int
)

@Serializable
data class SerializedFailedMangaImage(
    val id: String,
    val url: String,
    val highResUrl: String? = null,
    val alt: String = "",
    val lastError: String = ""
)

@Serializable
data class SerializedDocSection(
    val chapterIndex: Int,
    val title: String,
    val paragraphs: List<String> = emptyList()
)

@Serializable
data class TaskCheckpointPayload(
    val taskId: String,
    val extractedNovelChapters: List<SerializedNovelChapterCheckpoint> = emptyList(),
    val translatedNovelChapters: List<SerializedNovelChapterCheckpoint> = emptyList(),
    val nextDownloadIndex: Int = 0,
    val failedChapterUrls: List<String> = emptyList(),
    val failedChapterReasons: Map<String, String> = emptyMap(),
    val lockedUrls: List<String> = emptyList(),
    val builtMangaId: String? = null,
    val scannedMangaChapters: Map<Int, SerializedStagedMangaChapter> = emptyMap(),
    val failedMangaChapterIndices: Map<Int, String> = emptyMap(),
    val downloadedMangaPages: Map<String, SerializedDownloadedMangaPage> = emptyMap(),
    val failedMangaImages: List<SerializedFailedMangaImage> = emptyList(),
    val translatedDocumentSections: List<SerializedDocSection> = emptyList()
)

@Serializable
data class BackgroundBookTask(
    val id: String,
    val title: String,
    val author: String = "",
    val summary: String = "",
    val sourceUrl: String = "",
    val coverUrl: String = "",
    val siteName: String = "Web",
    val ao3WorkId: String? = null,
    val targetType: CrawlTargetType = CrawlTargetType.NOVEL,
    val taskKind: BackgroundTaskKind = BackgroundTaskKind.BOOK_CRAWL,
    val readingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val seriesId: String? = null,
    val sourceLang: String = "auto",
    val translateTargetLang: String? = null,
    val useAo3OfficialEpub: Boolean = false,
    val existingMangaId: String? = null,
    val backupFilePath: String? = null,
    val createdMangaId: String? = null,
    val docInputPath: String? = null,
    val docOutputName: String? = null,
    val docFormat: String? = null,
    val keepOriginal: Boolean = true,
    val manualChaptersFilePath: String? = null,
    val links: List<SerializedChapterLink> = emptyList(),
    val stage: BackgroundTaskStage = BackgroundTaskStage.ANALYZING_SOURCE,
    val resumeFromStage: BackgroundTaskStage = BackgroundTaskStage.ANALYZING_SOURCE,
    val status: BackgroundTaskStatus = BackgroundTaskStatus.QUEUED,
    val statusDetail: String = "En cola...",
    val completedUnits: Int = 0,
    val totalUnits: Int = 0,
    val failedUnits: Int = 0,
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val completedAtMs: Long? = null,
    val elapsedMs: Long = 0L,
    val bytesDownloaded: Long = 0L,
    val currentSpeedBytesPerSec: Long = 0L,
    val preferredSource: String = "auto",
    val activeSourceLabel: String = "",
    val stageDurationsMs: Map<String, Long> = emptyMap(),
    val errorMessage: String? = null,
    val chapterStates: List<ChapterTaskState> = emptyList(),
    val mangaOutputRootPath: String? = null,
    val translationProviderId: String = "google_docs",
    val translationStage: DocumentTranslationStage? = null,
    val translationOutputPath: String? = null,
    val translationExportTreeUri: String? = null,
    val translationAutoImport: Boolean = true,
    val translationErrorStage: String? = null,
    val translationCanRetryDeliveryOnly: Boolean = false
) {
    val progressFraction: Float
        get() {
            if (targetType == CrawlTargetType.MANGA && chapterStates.isNotEmpty()) {
                if (status == BackgroundTaskStatus.COMPLETED) return 1f
                val active = chapterStates.filter { it.status != ChapterDownloadStatus.CANCELLED }
                if (active.isEmpty()) return 0f
                val totalFrac = active.sumOf { ch ->
                    when {
                        ch.status == ChapterDownloadStatus.COMPLETED -> 1.0
                        ch.detectedCount > 0 && ch.downloadedCount > 0 ->
                            (ch.downloadedCount.toDouble() / ch.detectedCount.toDouble()).coerceIn(0.05, 0.99)
                        ch.status == ChapterDownloadStatus.DOWNLOADING -> 0.05
                        ch.status == ChapterDownloadStatus.DETECTING_IMAGES -> 0.03
                        else -> 0.0
                    }
                }
                return (totalFrac / active.size.toDouble()).toFloat().coerceIn(0.02f, 0.99f)
            }
            val totalStages = BackgroundTaskStage.entries.size.toFloat()
            val stageBase = (stage.stepIndex - 1) / totalStages
            val unitFrac = if (totalUnits > 0) (completedUnits.toFloat() / totalUnits).coerceIn(0f, 1f) else 0f
            return when (status) {
                BackgroundTaskStatus.COMPLETED -> 1f
                else -> (stageBase + (unitFrac / totalStages)).coerceIn(0.02f, 0.99f)
            }
        }

    fun observedEtaMs(): Long? {
        if (status != BackgroundTaskStatus.RUNNING) return null
        if (completedUnits < 2 || totalUnits <= completedUnits || elapsedMs < 1200L) return null
        val msPerUnit = elapsedMs.toDouble() / completedUnits.toDouble()
        val remaining = (totalUnits - completedUnits).coerceAtLeast(0)
        return (msPerUnit * remaining).toLong().coerceAtLeast(800L)
    }
}

object BackgroundTaskManagerRegistry {
    private val lock = Any()

    @Volatile
    private var instance: BackgroundTaskManager? = null

    fun getOrCreate(
        context: Context,
        repository: KuroRepository? = null,
        offlineStatusStore: OfflineStatusStore? = null,
        onRefreshStats: (suspend () -> Unit)? = null,
        onNotifyMessage: ((String) -> Unit)? = null
    ): BackgroundTaskManager {
        val appCtx = context.applicationContext
        synchronized(lock) {
            val existing = instance
            if (existing != null) {
                existing.attachUiHooks(onRefreshStats, onNotifyMessage)
                return existing
            }
            val repo = repository ?: run {
                val db = KuroDatabase.getInstance(appCtx)
                KuroRepository(appCtx, db, SettingsDataStore(appCtx))
            }
            val offlineStore = offlineStatusStore ?: OfflineStatusStore(appCtx)
            val created = BackgroundTaskManager(
                context = appCtx,
                repository = repo,
                offlineStatusStore = offlineStore,
                initialRefreshStats = onRefreshStats ?: {},
                initialNotifyMessage = onNotifyMessage ?: {}
            )
            instance = created
            return created
        }
    }
}

class BackgroundTaskManager(
    private val context: Context,
    private val repository: KuroRepository,
    private val offlineStatusStore: OfflineStatusStore,
    initialRefreshStats: suspend () -> Unit = {},
    initialNotifyMessage: (String) -> Unit = {}
) {
    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            KuroDiagnostics.record(
                operation = "background_tasks",
                stage = "SCOPE_ERROR",
                message = throwable.message ?: "Error inesperado en tarea de fondo",
                severity = DiagnosticSeverity.WARN
            )
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    // Compact JSON keeps persistTasks() fast on large chapter lists and prevents UI lag
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    private val ioMutex = Mutex()
    private val checkpointMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val taskRunTokens = ConcurrentHashMap<String, AtomicBoolean>()
    private val activePipelineClaims = ConcurrentHashMap<String, AtomicBoolean>()
    private val pausingTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val chapterControlOverrides = ConcurrentHashMap<String, ConcurrentHashMap<Int, ChapterDownloadStatus>>()
    private val activeChapterResumes = ConcurrentHashMap<String, Channel<Int>>()
    private val livePilotFeeds = ConcurrentHashMap<String, ConcurrentHashMap<Int, CompletableDeferred<StagedWebChapter?>>>()
    private val livePilotSkippedReasons = ConcurrentHashMap<String, ConcurrentHashMap<Int, String>>()
    private val finalizingTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val pendingChapterRestarts = ConcurrentHashMap<String, Pair<Boolean, (String) -> MangaItem?>>()
    private val taskListeners = ConcurrentHashMap<String, (BackgroundBookTask) -> Unit>()
    private val speedTrackers = ConcurrentHashMap<String, Pair<Long, Long>>() // lastMonoMs to lastBytes
    private val lastStageEmitMonoMs = ConcurrentHashMap<String, Long>()
    private val lastEmittedStageByTask = ConcurrentHashMap<String, BackgroundTaskStage>()
    private val pendingAddBytesByTask = ConcurrentHashMap<String, AtomicLong>()
    private val pendingAbsBytesByTask = ConcurrentHashMap<String, AtomicLong>()
    private val lastStatusDetailEmitMonoMs = ConcurrentHashMap<String, Long>()
    private val lastPersistMonoMs = AtomicLong(0L)
    private val lastFgServiceUpdateMonoMs = AtomicLong(0L)
    private val isBackgroundPersistActive = AtomicBoolean(false)
    private val loadedInitialTasks = Mutex()

    @Volatile
    private var hasRestoredFromDisk = false

    @Volatile
    private var onRefreshStats: suspend () -> Unit = initialRefreshStats

    @Volatile
    private var onNotifyMessage: (String) -> Unit = initialNotifyMessage

    private val tasksDir = File(context.filesDir, "kuro_tasks").apply { mkdirs() }
    private val tasksStateFile = File(tasksDir, "tasks_state.json")

    private val _tasks = MutableStateFlow<List<BackgroundBookTask>>(emptyList())
    val tasks: StateFlow<List<BackgroundBookTask>> = _tasks.asStateFlow()

    init {
        scope.launch {
            restoreSavedTasksOnStartup()
        }
    }

    fun attachUiHooks(
        refreshStats: (suspend () -> Unit)?,
        notifyMessage: ((String) -> Unit)?
    ) {
        if (refreshStats != null) onRefreshStats = refreshStats
        if (notifyMessage != null) onNotifyMessage = notifyMessage
    }

    private fun isTokenActive(taskId: String): Boolean = taskRunTokens[taskId]?.get() == true

    private fun activateToken(taskId: String) {
        taskRunTokens.computeIfAbsent(taskId) { AtomicBoolean(true) }.set(true)
    }

    private fun deactivateToken(taskId: String) {
        taskRunTokens.computeIfAbsent(taskId) { AtomicBoolean(false) }.set(false)
    }

    suspend fun ensureTasksLoaded() {
        if (hasRestoredFromDisk) return
        restoreSavedTasksOnStartup()
    }

    private suspend fun restoreSavedTasksOnStartup() = loadedInitialTasks.withLock {
        if (hasRestoredFromDisk) return@withLock
        val loaded = ioMutex.withLock {
            runCatching {
                if (tasksStateFile.exists()) {
                    json.decodeFromString<List<BackgroundBookTask>>(tasksStateFile.readText(Charsets.UTF_8))
                } else emptyList()
            }.getOrDefault(emptyList())
        }
        val normalized = loaded.map { task ->
            if (task.status == BackgroundTaskStatus.RUNNING || task.status == BackgroundTaskStatus.QUEUED) {
                val workerActive = runCatching {
                    WorkManager.getInstance(context)
                        .getWorkInfosForUniqueWork("kuro_dl_${task.id}")
                        .get()
                        .any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                }.getOrDefault(false)
                if (workerActive) {
                    activateToken(task.id)
                    task
                } else {
                    task.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada al salir · Lista para reanudar desde ${task.resumeFromStage.labelEs}.",
                        errorMessage = null,
                        chapterStates = task.chapterStates.map { ch ->
                            if (ch.status == ChapterDownloadStatus.DETECTING_IMAGES || ch.status == ChapterDownloadStatus.DOWNLOADING) {
                                ch.copy(status = ChapterDownloadStatus.QUEUED, speedBytesPerSec = 0L)
                            } else ch
                        },
                        translationStage = if (task.taskKind == BackgroundTaskKind.DOCUMENT_TRANSLATION) {
                            DocumentTranslationStage.PAUSED
                        } else task.translationStage
                    )
                }
            } else {
                task
            }
        }
        val loadedIds = normalized.mapTo(HashSet()) { it.id }
        val inMemoryAdditions = _tasks.value.filter { it.id !in loadedIds }
        _tasks.value = inMemoryAdditions + normalized
        hasRestoredFromDisk = true
        scope.launch(Dispatchers.IO) {
            runCatching { File(context.filesDir, ".kuro_trash").deleteRecursively() }
        }
        persistTasks(force = true)
    }

    private fun deleteDirectoryAsyncBestEffort(dir: File) {
        if (!dir.exists()) return
        val trashRoot = File(context.filesDir, ".kuro_trash").apply { mkdirs() }
        val trashDir = File(trashRoot, "${dir.name}_${System.nanoTime()}")
        if (runCatching { dir.renameTo(trashDir) }.getOrDefault(false)) {
            scope.launch(Dispatchers.IO) {
                runCatching { trashDir.deleteRecursively() }
            }
            return
        }
        scope.launch(Dispatchers.IO) {
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun hasAnyImageFileInDir(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val entries = cur.listFiles() ?: continue
            for (f in entries) {
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isFile && f.length() > 0L) {
                    val lower = name.lowercase()
                    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                        lower.endsWith(".png") || lower.endsWith(".webp") ||
                        lower.endsWith(".avif") || lower.endsWith(".gif") ||
                        lower.endsWith(".bmp") || lower.endsWith(".heic")
                    ) {
                        return true
                    }
                } else if (f.isDirectory) {
                    stack.addLast(f)
                }
            }
        }
        return false
    }

    private fun sanitizeFolderSegment(raw: String, fallback: String): String {
        val cleaned = raw.trim()
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.')
            .take(64)
            .trim()
        return cleaned.ifBlank { fallback }
    }

    private fun resolveMangaOutputRootDir(title: String, existingPath: String? = null): File {
        existingPath?.takeIf { it.isNotBlank() }?.let { path ->
            val existing = File(path)
            if (existing.parentFile?.name == "Manga") {
                existing.mkdirs()
                return existing
            }
        }
        val base = File(context.filesDir, "Manga").apply { mkdirs() }
        val cleanName = sanitizeFolderSegment(title, "Manga Web")
        var candidate = File(base, cleanName)
        if (candidate.exists() && candidate.listFiles()?.isNotEmpty() == true) {
            var idx = 2
            while (File(base, "$cleanName ($idx)").exists()) {
                idx++
            }
            candidate = File(base, "$cleanName ($idx)")
        }
        candidate.mkdirs()
        return candidate
    }

    fun enqueueBookCrawlTask(
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        siteName: String,
        ao3WorkId: String?,
        targetType: CrawlTargetType,
        readingDirection: ReadingDirection,
        seriesId: String?,
        translateTargetLang: String?,
        adGuardEnabled: Boolean,
        links: List<DiscoveredChapterLink>,
        existingManga: MangaItem? = null,
        sourceLang: String = "auto",
        preferredSource: String = "auto",
        coverUrl: String = "",
        useLiveBrowserPilot: Boolean = false
    ): BackgroundBookTask {
        val cleanLang = translateTargetLang?.takeIf { it.isNotBlank() }
        val normalizedSource = WebSeriesCrawler.normalizeChapterUrl(sourceUrl).ifBlank { sourceUrl.trim() }

        val duplicate = _tasks.value.firstOrNull { t ->
            t.taskKind == BackgroundTaskKind.BOOK_CRAWL &&
                (t.status == BackgroundTaskStatus.RUNNING || t.status == BackgroundTaskStatus.QUEUED) &&
                (WebSeriesCrawler.normalizeChapterUrl(t.sourceUrl).ifBlank { t.sourceUrl.trim() }) == normalizedSource &&
                t.targetType == targetType &&
                (t.translateTargetLang ?: "") == (cleanLang ?: "") &&
                t.links.size == links.size
        }
        if (duplicate != null) {
            KuroDiagnostics.record(
                operation = "background_tasks",
                stage = "BLOQUEO_DUPLICADO",
                message = "Tarea duplicada evitada: ${KuroDiagnostics.sanitizeUrl(sourceUrl)}",
                severity = DiagnosticSeverity.WARN
            )
            onNotifyMessage("Ya hay un proceso activo para \"${duplicate.title}\".")
            return duplicate
        }

        val resolvedSource = NovelAcquisitionSource.fromId(preferredSource)
        val useAo3Official = targetType == CrawlTargetType.NOVEL &&
            !ao3WorkId.isNullOrBlank() &&
            cleanLang == null &&
            links.size > 1 &&
            resolvedSource != NovelAcquisitionSource.KURO_HTTP_FAST &&
            resolvedSource != NovelAcquisitionSource.KURO_WEB_DEEP

        val taskId = "task_${UUID.randomUUID().toString().take(8)}"
        val serializedLinks = links.mapIndexed { idx, l ->
            SerializedChapterLink(
                canonicalUrl = l.canonicalUrl.ifBlank { l.url },
                url = l.url,
                title = l.title,
                index = idx + 1,
                discoveryOrder = l.discoveryOrder,
                isLocked = l.isLocked,
                lockReason = l.lockReason
            )
        }
        val cleanTitle = title.ifBlank { "Libro Kuro" }
        val initialChapterStates = if (targetType == CrawlTargetType.MANGA) {
            serializedLinks.mapIndexed { idx, link ->
                ChapterTaskState(
                    chapterIndex = idx,
                    chapterNumber = link.index,
                    title = link.title.ifBlank { "Capítulo ${link.index}" },
                    chapterUrl = link.url,
                    status = if (link.isLocked) ChapterDownloadStatus.FAILED else ChapterDownloadStatus.QUEUED,
                    errorMessage = if (link.isLocked) link.lockReason.ifBlank { "Capítulo bloqueado/VIP" } else null
                )
            }
        } else emptyList()
        val mangaRootPath = if (targetType == CrawlTargetType.MANGA) {
            existingManga?.internalFilePath?.takeIf { File(it).isDirectory }
                ?: resolveMangaOutputRootDir(cleanTitle).absolutePath
        } else null

        val initialTask = BackgroundBookTask(
            id = taskId,
            title = cleanTitle,
            author = author,
            summary = summary,
            sourceUrl = sourceUrl,
            coverUrl = coverUrl,
            siteName = siteName.ifBlank { "Web" },
            ao3WorkId = ao3WorkId,
            targetType = targetType,
            taskKind = BackgroundTaskKind.BOOK_CRAWL,
            readingDirection = readingDirection,
            seriesId = seriesId,
            sourceLang = sourceLang.ifBlank { "auto" },
            translateTargetLang = cleanLang,
            useAo3OfficialEpub = useAo3Official,
            preferredSource = resolvedSource.id,
            activeSourceLabel = if (useAo3Official) NovelAcquisitionSource.AO3_OFFICIAL.shortLabel else resolvedSource.shortLabel,
            existingMangaId = existingManga?.id,
            links = serializedLinks,
            stage = BackgroundTaskStage.ANALYZING_SOURCE,
            resumeFromStage = BackgroundTaskStage.ANALYZING_SOURCE,
            status = BackgroundTaskStatus.QUEUED,
            statusDetail = "Preparando ${serializedLinks.size} capítulo(s)...",
            completedUnits = 0,
            totalUnits = serializedLinks.size.coerceAtLeast(1),
            startedAtMs = System.currentTimeMillis(),
            chapterStates = initialChapterStates,
            mangaOutputRootPath = mangaRootPath
        )
        pausingTaskIds.remove(taskId)
        chapterControlOverrides.remove(taskId)
        activateToken(taskId)
        if (useLiveBrowserPilot && targetType == CrawlTargetType.MANGA && serializedLinks.isNotEmpty()) {
            val map = ConcurrentHashMap<Int, CompletableDeferred<StagedWebChapter?>>()
            for (idx in serializedLinks.indices) {
                map[idx] = CompletableDeferred()
            }
            livePilotFeeds[taskId] = map
            livePilotSkippedReasons.remove(taskId)
        }
        _tasks.update { listOf(initialTask) + it }
        scope.launch { persistTasks(force = true) }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "ENCOLADA",
            message = "Nueva tarea \"${initialTask.title}\" (${serializedLinks.size} cap., trad=${cleanLang ?: "no"}, src=${resolvedSource.id}, live=$useLiveBrowserPilot)"
        )
        launchTaskExecution(taskId, adGuardEnabled, existingManga)
        return initialTask
    }

    fun submitLivePilotChapter(taskId: String, chapterIndex: Int, chapter: StagedWebChapter) {
        val map = livePilotFeeds[taskId] ?: return
        val deferred = map[chapterIndex] ?: return
        deferred.complete(chapter)
    }

    fun skipLivePilotChapter(taskId: String, chapterIndex: Int, reason: String) {
        livePilotSkippedReasons
            .computeIfAbsent(taskId) { ConcurrentHashMap() }[chapterIndex] = reason.ifBlank { "Omitido" }
        livePilotFeeds[taskId]?.get(chapterIndex)?.complete(null)
    }

    fun handoffLivePilotToBackground(taskId: String) {
        val map = livePilotFeeds.remove(taskId)
        map?.values?.forEach { def ->
            if (!def.isCompleted) def.complete(null)
        }
        livePilotSkippedReasons.remove(taskId)
    }

    fun enqueueBookCrawlTask(
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        siteName: String,
        ao3WorkId: String?,
        targetType: CrawlTargetType,
        readingDirection: ReadingDirection,
        seriesId: String?,
        translateTargetLang: String?,
        links: List<DiscoveredChapterLink>,
        adGuardEnabled: Boolean,
        existingManga: MangaItem? = null
    ): BackgroundBookTask = enqueueBookCrawlTask(
        title = title,
        author = author,
        summary = summary,
        sourceUrl = sourceUrl,
        siteName = siteName,
        ao3WorkId = ao3WorkId,
        targetType = targetType,
        readingDirection = readingDirection,
        seriesId = seriesId,
        translateTargetLang = translateTargetLang,
        adGuardEnabled = adGuardEnabled,
        links = links,
        existingManga = existingManga,
        sourceLang = "auto"
    )

    fun enqueueManualMangaTask(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<StagedWebChapter>,
        adGuardEnabled: Boolean
    ): BackgroundBookTask {
        val valid = chapters.mapIndexedNotNull { idx, ch ->
            val sel = ch.images.filter { it.selected }
            if (sel.isEmpty()) null else ch.copy(chapterNumber = idx + 1, images = sel)
        }
        require(valid.isNotEmpty()) { "No hay páginas seleccionadas para empaquetar." }

        val taskId = "task_${UUID.randomUUID().toString().take(8)}"
        val taskDir = File(tasksDir, taskId).apply { mkdirs() }
        val chaptersFile = File(taskDir, "manual_chapters.json")
        val serializedChapters = valid.map { SerializedStagedMangaChapter.fromDomain(it) }
        AdaptiveResourceManager.writeAtomicText(chaptersFile, json.encodeToString(serializedChapters))

        val cleanTitle = title.trim().ifBlank { "Manga Web" }
        val mangaRootPath = resolveMangaOutputRootDir(cleanTitle).absolutePath
        val initialChapterStates = valid.mapIndexed { idx, ch ->
            ChapterTaskState(
                chapterIndex = idx,
                chapterNumber = idx + 1,
                title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                chapterUrl = ch.pageUrl,
                status = ChapterDownloadStatus.QUEUED,
                detectedCount = ch.images.size,
                images = ch.images.mapIndexed { iIdx, img ->
                    ChapterImageDownloadDetail(
                        imageIndex = iIdx,
                        fileName = String.format(Locale.US, "Imagen %03d", iIdx + 1),
                        sourceUrl = img.highResUrl ?: img.url
                    )
                }
            )
        }

        val totalImages = valid.sumOf { it.images.size }.coerceAtLeast(1)
        val firstUrl = valid.first().pageUrl
        val initialTask = BackgroundBookTask(
            id = taskId,
            title = cleanTitle,
            author = author.trim().ifBlank { "Web" },
            sourceUrl = firstUrl,
            siteName = "Captura Manual",
            targetType = CrawlTargetType.MANGA,
            taskKind = BackgroundTaskKind.MANUAL_MANGA,
            readingDirection = readingDirection,
            seriesId = seriesId,
            manualChaptersFilePath = chaptersFile.absolutePath,
            stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
            resumeFromStage = BackgroundTaskStage.DOWNLOADING_CONTENT,
            status = BackgroundTaskStatus.QUEUED,
            statusDetail = "En cola · ${valid.size} capítulo(s), $totalImages páginas",
            completedUnits = 0,
            totalUnits = totalImages,
            activeSourceLabel = "Manual",
            startedAtMs = System.currentTimeMillis(),
            chapterStates = initialChapterStates,
            mangaOutputRootPath = mangaRootPath
        )
        pausingTaskIds.remove(taskId)
        chapterControlOverrides.remove(taskId)
        activateToken(taskId)
        _tasks.update { listOf(initialTask) + it }
        scope.launch { persistTasks(force = true) }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "MANUAL_ENCOLADA",
            message = "Captura manual \"${initialTask.title}\" (${valid.size} cap., $totalImages págs.)"
        )
        launchTaskExecution(taskId, adGuardEnabled, null)
        return initialTask
    }

    fun enqueueDocumentTranslationTask(
        sourceManga: MangaItem,
        inputFileCopy: File,
        outputDisplayName: String,
        author: String,
        description: String,
        sourceLang: String,
        targetLang: String,
        seriesId: String?,
        keepOriginal: Boolean = true,
        adGuardEnabled: Boolean = true,
        provider: DocumentTranslationProvider = DocumentTranslationProvider.GOOGLE_DOCS,
        exportTreeUri: String? = null,
        autoImportToLibrary: Boolean = true
    ): BackgroundBookTask {
        val taskId = "task_${UUID.randomUUID().toString().take(8)}"
        val taskDir = File(tasksDir, taskId).apply { mkdirs() }
        val formatExt = if (sourceManga.format == SupportedFormat.PDF) "pdf" else "epub"
        val copiedInput = File(taskDir, "source_doc.$formatExt")
        if (inputFileCopy.absolutePath != copiedInput.absolutePath) {
            inputFileCopy.copyTo(copiedInput, overwrite = true)
        }

        val cleanTitle = outputDisplayName.trim().ifBlank {
            "${sourceManga.title} (${targetLang.uppercase(Locale.ROOT)})"
        }
        val initialTask = BackgroundBookTask(
            id = taskId,
            title = cleanTitle,
            author = author.ifBlank { sourceManga.author },
            summary = description.ifBlank { sourceManga.description },
            sourceUrl = "",
            siteName = if (formatExt == "pdf") "Traducción PDF" else "Traducción EPUB",
            targetType = CrawlTargetType.NOVEL,
            taskKind = BackgroundTaskKind.DOCUMENT_TRANSLATION,
            readingDirection = ReadingDirection.LTR,
            seriesId = seriesId,
            sourceLang = sourceLang.ifBlank { "auto" },
            translateTargetLang = targetLang,
            existingMangaId = sourceManga.id,
            docInputPath = copiedInput.absolutePath,
            docOutputName = cleanTitle,
            docFormat = formatExt,
            keepOriginal = keepOriginal,
            activeSourceLabel = "${provider.labelEs} (${formatExt.uppercase(Locale.ROOT)})",
            translationProviderId = provider.id,
            translationStage = DocumentTranslationStage.PREPARING,
            translationExportTreeUri = exportTreeUri,
            translationAutoImport = autoImportToLibrary,
            stage = BackgroundTaskStage.ANALYZING_SOURCE,
            resumeFromStage = BackgroundTaskStage.ANALYZING_SOURCE,
            status = BackgroundTaskStatus.QUEUED,
            statusDetail = "Preparando documento ${formatExt.uppercase(Locale.ROOT)} (${sourceLang.uppercase()}→${targetLang.uppercase()})...",
            completedUnits = 0,
            totalUnits = 1,
            startedAtMs = System.currentTimeMillis()
        )
        pausingTaskIds.remove(taskId)
        activateToken(taskId)
        _tasks.update { listOf(initialTask) + it }
        scope.launch { persistTasks(force = true) }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "DOC_TRAD_ENCOLADA",
            message = "Traducción ${formatExt.uppercase()} (${provider.labelEs}) encolada: \"$cleanTitle\" ($sourceLang->$targetLang)"
        )
        launchTaskExecution(taskId, adGuardEnabled, sourceManga)
        return initialTask
    }

    fun resumeOrRetryTask(
        taskId: String,
        adGuardEnabled: Boolean,
        unpauseAllPausedChapters: Boolean = true,
        existingMangaLookup: (String) -> MangaItem?
    ) {
        val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (current.status == BackgroundTaskStatus.RUNNING || current.status == BackgroundTaskStatus.QUEUED) return
        pausingTaskIds.remove(taskId)
        activateToken(taskId)
        if (unpauseAllPausedChapters) {
            val map = chapterControlOverrides[taskId]
            if (map != null) {
                map.entries.forEach { entry ->
                    if (entry.value == ChapterDownloadStatus.PAUSED) {
                        entry.setValue(ChapterDownloadStatus.QUEUED)
                    }
                }
            }
        }
        val existingManga = current.existingMangaId?.let(existingMangaLookup)
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) {
                    val nextChapters = if (unpauseAllPausedChapters && it.chapterStates.isNotEmpty()) {
                        it.chapterStates.map { ch ->
                            if (ch.status == ChapterDownloadStatus.PAUSED || ch.status == ChapterDownloadStatus.FAILED) {
                                ch.copy(status = ChapterDownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
                            } else ch
                        }
                    } else it.chapterStates
                    it.copy(
                        status = BackgroundTaskStatus.QUEUED,
                        errorMessage = null,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Reanudando desde: ${it.resumeFromStage.labelEs}...",
                        chapterStates = nextChapters,
                        startedAtMs = System.currentTimeMillis() - it.elapsedMs
                    ).also { next -> taskListeners[taskId]?.invoke(next) }
                } else it
            }
        }
        scope.launch { persistTasks(force = true) }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "REANUDAR",
            message = "Reanudando tarea \"${current.title}\" desde ${current.resumeFromStage.labelEs}"
        )
        launchTaskExecution(taskId, adGuardEnabled, existingManga)
    }

    fun pauseTask(taskId: String) {
        deactivateToken(taskId)
        pausingTaskIds.add(taskId)
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId &&
                    task.status != BackgroundTaskStatus.COMPLETED &&
                    task.status != BackgroundTaskStatus.CANCELLED
                ) {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.status == ChapterDownloadStatus.DETECTING_IMAGES ||
                            ch.status == ChapterDownloadStatus.DOWNLOADING ||
                            ch.status == ChapterDownloadStatus.QUEUED
                        ) {
                            val elapsed = ch.startedAtMs?.let { (now - it).coerceAtLeast(ch.elapsedMs) } ?: ch.elapsedMs
                            ch.copy(status = ChapterDownloadStatus.PAUSED, speedBytesPerSec = 0L, elapsedMs = elapsed)
                        } else ch
                    }
                    task.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada · Reanudará desde ${task.resumeFromStage.labelEs}",
                        chapterStates = nextChapters,
                        updatedAtMs = now,
                        elapsedMs = (now - task.startedAtMs).coerceAtLeast(task.elapsedMs)
                    ).also { updatedSnapshot = it }
                } else task
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
        livePilotFeeds.remove(taskId)?.values?.forEach { if (!it.isCompleted) it.complete(null) }
        livePilotSkippedReasons.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch { persistTasks(force = true) }
    }

    fun pauseAllTasks(): Int {
        val activeIds = _tasks.value.filter {
            it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED
        }.map { it.id }
        if (activeIds.isEmpty()) return 0

        val idSet = activeIds.toSet()
        activeIds.forEach { id ->
            deactivateToken(id)
            pausingTaskIds.add(id)
        }
        val now = System.currentTimeMillis()
        _tasks.update { list ->
            list.map { task ->
                if (task.id in idSet) {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.status == ChapterDownloadStatus.DETECTING_IMAGES ||
                            ch.status == ChapterDownloadStatus.DOWNLOADING ||
                            ch.status == ChapterDownloadStatus.QUEUED
                        ) {
                            val elapsed = ch.startedAtMs?.let { (now - it).coerceAtLeast(ch.elapsedMs) } ?: ch.elapsedMs
                            ch.copy(status = ChapterDownloadStatus.PAUSED, speedBytesPerSec = 0L, elapsedMs = elapsed)
                        } else ch
                    }
                    task.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada · Reanudará desde ${task.resumeFromStage.labelEs}",
                        chapterStates = nextChapters,
                        updatedAtMs = now,
                        elapsedMs = (now - task.startedAtMs).coerceAtLeast(task.elapsedMs)
                    ).also { next -> taskListeners[task.id]?.invoke(next) }
                } else task
            }
        }
        activeIds.forEach { id ->
            livePilotFeeds.remove(id)?.values?.forEach { if (!it.isCompleted) it.complete(null) }
            livePilotSkippedReasons.remove(id)
            activeJobs.remove(id)?.cancel()
            runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$id") }
        }
        scope.launch { persistTasks(force = true) }
        return activeIds.size
    }

    fun resumeAllTasks(adGuardEnabled: Boolean, existingMangaLookup: (String) -> MangaItem?): Int {
        val candidates = _tasks.value.filter {
            it.status == BackgroundTaskStatus.PAUSED || it.status == BackgroundTaskStatus.FAILED
        }
        if (candidates.isEmpty()) return 0
        val idSet = candidates.map { it.id }.toSet()
        candidates.forEach { task ->
            pausingTaskIds.remove(task.id)
            activateToken(task.id)
            chapterControlOverrides[task.id]?.entries?.forEach { entry ->
                if (entry.value == ChapterDownloadStatus.PAUSED) {
                    entry.setValue(ChapterDownloadStatus.QUEUED)
                }
            }
        }
        val now = System.currentTimeMillis()
        _tasks.update { list ->
            list.map { task ->
                if (task.id in idSet) {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.status == ChapterDownloadStatus.PAUSED || ch.status == ChapterDownloadStatus.FAILED) {
                            ch.copy(status = ChapterDownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
                        } else ch
                    }
                    task.copy(
                        status = BackgroundTaskStatus.QUEUED,
                        errorMessage = null,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "En cola · Reanudando desde ${task.resumeFromStage.labelEs}...",
                        chapterStates = nextChapters,
                        startedAtMs = now - task.elapsedMs
                    ).also { next -> taskListeners[task.id]?.invoke(next) }
                } else task
            }
        }
        scope.launch { persistTasks(force = true) }
        candidates.forEach { task ->
            val existing = task.existingMangaId?.let(existingMangaLookup)
            launchTaskExecution(task.id, adGuardEnabled, existing)
        }
        return candidates.size
    }

    fun switchTaskSource(taskId: String, sourceId: String) {
        val resolved = NovelAcquisitionSource.fromId(sourceId)
        scope.launch {
            updateTask(taskId, forcePersist = true) { task ->
                val useAo3 = task.targetType == CrawlTargetType.NOVEL &&
                    !task.ao3WorkId.isNullOrBlank() &&
                    task.translateTargetLang.isNullOrBlank() &&
                    task.links.size > 1 &&
                    resolved == NovelAcquisitionSource.AO3_OFFICIAL
                task.copy(
                    preferredSource = resolved.id,
                    activeSourceLabel = resolved.shortLabel,
                    useAo3OfficialEpub = useAo3,
                    statusDetail = "Fuente cambiada a: ${resolved.label}"
                )
            }
        }
    }

    fun cancelTask(taskId: String) {
        deactivateToken(taskId)
        pausingTaskIds.remove(taskId)
        chapterControlOverrides.remove(taskId)
        livePilotFeeds.remove(taskId)?.values?.forEach { if (!it.isCompleted) it.complete(null) }
        livePilotSkippedReasons.remove(taskId)
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && task.status != BackgroundTaskStatus.COMPLETED) {
                    task.copy(
                        status = BackgroundTaskStatus.CANCELLED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Cancelada por el usuario",
                        updatedAtMs = now,
                        elapsedMs = (now - task.startedAtMs).coerceAtLeast(task.elapsedMs),
                        chapterStates = task.chapterStates.map { ch ->
                            if (ch.status != ChapterDownloadStatus.COMPLETED) {
                                ch.copy(status = ChapterDownloadStatus.CANCELLED, speedBytesPerSec = 0L)
                            } else ch
                        }
                    ).also { updatedSnapshot = it }
                } else task
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch {
            persistTasks(force = true)
            KuroDiagnostics.record(
                operation = "background_tasks",
                stage = "CANCELADA",
                message = "Tarea cancelada por el usuario: $taskId"
            )
        }
    }

    fun pauseChapter(taskId: String, chapterIndex: Int) {
        chapterControlOverrides.computeIfAbsent(taskId) { ConcurrentHashMap() }[chapterIndex] = ChapterDownloadStatus.PAUSED
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map { task ->
                if (task.id != taskId) task else {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.chapterIndex == chapterIndex &&
                            ch.status != ChapterDownloadStatus.COMPLETED &&
                            ch.status != ChapterDownloadStatus.CANCELLED
                        ) {
                            val elapsed = ch.startedAtMs?.let { (now - it).coerceAtLeast(ch.elapsedMs) } ?: ch.elapsedMs
                            ch.copy(
                                status = ChapterDownloadStatus.PAUSED,
                                speedBytesPerSec = 0L,
                                elapsedMs = elapsed
                            )
                        } else ch
                    }
                    task.copy(chapterStates = nextChapters, updatedAtMs = now).also { updatedSnapshot = it }
                }
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
        scope.launch { persistTasks(force = true) }
    }

    fun cancelChapter(taskId: String, chapterIndex: Int) {
        chapterControlOverrides.computeIfAbsent(taskId) { ConcurrentHashMap() }[chapterIndex] = ChapterDownloadStatus.CANCELLED
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map { task ->
                if (task.id != taskId) task else {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.chapterIndex == chapterIndex && ch.status != ChapterDownloadStatus.COMPLETED) {
                            ch.copy(
                                status = ChapterDownloadStatus.CANCELLED,
                                speedBytesPerSec = 0L,
                                errorMessage = "Cancelado por el usuario"
                            )
                        } else ch
                    }
                    task.copy(chapterStates = nextChapters, updatedAtMs = now).also { updatedSnapshot = it }
                }
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
        scope.launch { persistTasks(force = true) }
    }

    fun resumeChapter(
        taskId: String,
        chapterIndex: Int,
        adGuardEnabled: Boolean,
        existingMangaLookup: (String) -> MangaItem?
    ) {
        chapterControlOverrides.computeIfAbsent(taskId) { ConcurrentHashMap() }[chapterIndex] = ChapterDownloadStatus.QUEUED
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map { task ->
                if (task.id != taskId) task else {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.chapterIndex == chapterIndex &&
                            (ch.status == ChapterDownloadStatus.PAUSED ||
                                ch.status == ChapterDownloadStatus.FAILED ||
                                ch.status == ChapterDownloadStatus.CANCELLED)
                        ) {
                            ch.copy(status = ChapterDownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
                        } else ch
                    }
                    task.copy(chapterStates = nextChapters, updatedAtMs = now).also { updatedSnapshot = it }
                }
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }

        val sentToActive = if (!finalizingTaskIds.contains(taskId)) {
            activeChapterResumes[taskId]?.trySend(chapterIndex)?.isSuccess == true
        } else false

        if (!sentToActive) {
            if (finalizingTaskIds.contains(taskId)) {
                pendingChapterRestarts[taskId] = adGuardEnabled to existingMangaLookup
            } else {
                val snap = _tasks.value.firstOrNull { it.id == taskId }
                if (snap != null && snap.status != BackgroundTaskStatus.RUNNING && snap.status != BackgroundTaskStatus.QUEUED) {
                    resumeOrRetryTask(taskId, adGuardEnabled, unpauseAllPausedChapters = false, existingMangaLookup = existingMangaLookup)
                } else if (snap != null) {
                    pendingChapterRestarts[taskId] = adGuardEnabled to existingMangaLookup
                }
            }
        }
        scope.launch { persistTasks(force = true) }
    }

    fun retryChapter(
        taskId: String,
        chapterIndex: Int,
        adGuardEnabled: Boolean,
        existingMangaLookup: (String) -> MangaItem?
    ) {
        chapterControlOverrides.computeIfAbsent(taskId) { ConcurrentHashMap() }[chapterIndex] = ChapterDownloadStatus.QUEUED
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map { task ->
                if (task.id != taskId) task else {
                    val nextChapters = task.chapterStates.map { ch ->
                        if (ch.chapterIndex == chapterIndex && ch.status != ChapterDownloadStatus.COMPLETED) {
                            ch.copy(
                                status = ChapterDownloadStatus.QUEUED,
                                errorMessage = null,
                                failedCount = 0,
                                speedBytesPerSec = 0L,
                                images = ch.images.map { img ->
                                    if (img.completed) img else img.copy(error = null)
                                }
                            )
                        } else ch
                    }
                    task.copy(chapterStates = nextChapters, updatedAtMs = now).also { updatedSnapshot = it }
                }
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }

        scope.launch {
            checkpointMutex.withLock {
                val file = File(File(tasksDir, taskId), "checkpoint.json")
                if (file.exists()) {
                    val cp = runCatching {
                        json.decodeFromString<TaskCheckpointPayload>(file.readText(Charsets.UTF_8))
                    }.getOrNull()
                    if (cp != null && cp.failedMangaChapterIndices.containsKey(chapterIndex)) {
                        val cleaned = cp.copy(
                            failedMangaChapterIndices = cp.failedMangaChapterIndices - chapterIndex
                        )
                        AdaptiveResourceManager.writeAtomicText(file, json.encodeToString(cleaned))
                    }
                }
            }
            persistTasks(force = true)
            val sentToActive = if (!finalizingTaskIds.contains(taskId)) {
                activeChapterResumes[taskId]?.trySend(chapterIndex)?.isSuccess == true
            } else false
            if (!sentToActive) {
                if (finalizingTaskIds.contains(taskId)) {
                    pendingChapterRestarts[taskId] = adGuardEnabled to existingMangaLookup
                } else {
                    val snap = _tasks.value.firstOrNull { it.id == taskId }
                    if (snap != null && snap.status != BackgroundTaskStatus.RUNNING && snap.status != BackgroundTaskStatus.QUEUED) {
                        resumeOrRetryTask(taskId, adGuardEnabled, unpauseAllPausedChapters = false, existingMangaLookup = existingMangaLookup)
                    } else if (snap != null) {
                        pendingChapterRestarts[taskId] = adGuardEnabled to existingMangaLookup
                    }
                }
            }
        }
    }

    fun retryDocumentTranslationDelivery(
        taskId: String,
        adGuardEnabled: Boolean,
        existingMangaLookup: (String) -> MangaItem?
    ) {
        val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (current.taskKind != BackgroundTaskKind.DOCUMENT_TRANSLATION) return
        resumeOrRetryTask(taskId, adGuardEnabled, true, existingMangaLookup)
    }

    fun removeTask(taskId: String) {
        deactivateToken(taskId)
        pausingTaskIds.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch {
            val removed = _tasks.value.firstOrNull { it.id == taskId }
            _tasks.update { it.filterNot { t -> t.id == taskId } }
            runCatching { File(tasksDir, taskId).deleteRecursively() }
            cleanupUnreferencedTaskStaging(listOfNotNull(removed))
            persistTasks(force = true)
        }
    }

    fun clearFinishedTasks() {
        scope.launch {
            val toDelete = _tasks.value.filter {
                it.status == BackgroundTaskStatus.COMPLETED || it.status == BackgroundTaskStatus.CANCELLED
            }
            _tasks.update { list ->
                list.filterNot {
                    it.status == BackgroundTaskStatus.COMPLETED || it.status == BackgroundTaskStatus.CANCELLED
                }
            }
            toDelete.forEach { t -> runCatching { File(tasksDir, t.id).deleteRecursively() } }
            cleanupUnreferencedTaskStaging(toDelete)
            persistTasks(force = true)
        }
    }

    private suspend fun cleanupUnreferencedTaskStaging(removedTasks: List<BackgroundBookTask>) {
        if (removedTasks.isEmpty()) return
        runCatching {
            val referencedPaths = KuroDatabase.getInstance(context).mangaDao().getAll()
                .mapNotNull { it.internalFilePath?.takeIf { p -> p.isNotBlank() }?.let { p -> runCatching { File(p).canonicalPath }.getOrNull() } }
                .toSet()
            removedTasks.forEach { t ->
                val raw = t.mangaOutputRootPath?.takeIf { it.isNotBlank() } ?: return@forEach
                val dir = File(raw)
                val cp = runCatching { dir.canonicalPath }.getOrNull() ?: return@forEach
                if (dir.exists() && cp !in referencedPaths) {
                    dir.deleteRecursively()
                }
            }
        }
    }

    suspend fun onWorkerCancelled(taskId: String) {
        val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
        val wasPausing = pausingTaskIds.remove(taskId) || current.status == BackgroundTaskStatus.PAUSED
        if (wasPausing) {
            if (current.status != BackgroundTaskStatus.PAUSED) {
                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada · Reanudará desde ${it.resumeFromStage.labelEs}",
                        elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(it.elapsedMs)
                    )
                }
            } else {
                persistTasks(force = true)
            }
        } else if (current.status != BackgroundTaskStatus.COMPLETED && current.status != BackgroundTaskStatus.CANCELLED) {
            updateTask(taskId, forcePersist = true) {
                it.copy(
                    status = BackgroundTaskStatus.PAUSED,
                    currentSpeedBytesPerSec = 0L,
                    statusDetail = "Pausada por el sistema · Lista para reanudar desde ${it.resumeFromStage.labelEs}"
                )
            }
        }
    }

    suspend fun executeTaskBlockingForWorker(
        taskId: String,
        adGuardEnabled: Boolean,
        onTaskUpdated: (BackgroundBookTask) -> Unit = {}
    ): BackgroundTaskStatus {
        ensureTasksLoaded()
        val initial = _tasks.value.firstOrNull { it.id == taskId } ?: return BackgroundTaskStatus.FAILED
        if (initial.status == BackgroundTaskStatus.PAUSED ||
            initial.status == BackgroundTaskStatus.CANCELLED ||
            initial.status == BackgroundTaskStatus.COMPLETED
        ) {
            return initial.status
        }
        val claim = activePipelineClaims.computeIfAbsent(taskId) { AtomicBoolean(false) }
        if (!claim.compareAndSet(false, true)) {
            return initial.status
        }
        activateToken(taskId)
        taskListeners[taskId] = onTaskUpdated
        speedTrackers.remove(taskId)
        return try {
            val existingManga = initial.existingMangaId?.let { eid ->
                repository.mangasFlow.firstOrNull()?.firstOrNull { it.id == eid }
            }
            executeTaskPipeline(taskId, adGuardEnabled, existingManga)
            _tasks.value.firstOrNull { it.id == taskId }?.status ?: BackgroundTaskStatus.COMPLETED
        } catch (_: CancellationException) {
            onWorkerCancelled(taskId)
            _tasks.value.firstOrNull { it.id == taskId }?.status ?: BackgroundTaskStatus.PAUSED
        } catch (err: Throwable) {
            if (!isTokenActive(taskId) ||
                _tasks.value.firstOrNull { it.id == taskId }?.status == BackgroundTaskStatus.PAUSED ||
                _tasks.value.firstOrNull { it.id == taskId }?.status == BackgroundTaskStatus.CANCELLED
            ) {
                onWorkerCancelled(taskId)
                return _tasks.value.firstOrNull { it.id == taskId }?.status ?: BackgroundTaskStatus.PAUSED
            }
            val curTask = _tasks.value.firstOrNull { it.id == taskId }
            val categorized = KuroDiagnostics.recordError(
                operation = "background_task",
                stage = curTask?.stage?.labelEs ?: "PIPELINE",
                throwable = err,
                contextNote = curTask?.title.orEmpty()
            )
            updateTask(taskId, forcePersist = true) {
                it.copy(
                    status = BackgroundTaskStatus.FAILED,
                    currentSpeedBytesPerSec = 0L,
                    statusDetail = "Falló en etapa ${it.stage.stepIndex}/9 (${categorized.category.labelEs})",
                    errorMessage = categorized.userMessage,
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L)
                )
            }
            onNotifyMessage("Error (${categorized.category.labelEs}) en \"${curTask?.title.orEmpty()}\": ${categorized.userMessage}")
            BackgroundTaskStatus.FAILED
        } finally {
            claim.set(false)
            taskListeners.remove(taskId)
            speedTrackers.remove(taskId)
        }
    }

    private fun startDirectPipelineInScope(
        taskId: String,
        adGuardEnabled: Boolean,
        existingManga: MangaItem?
    ) {
        val claim = activePipelineClaims.computeIfAbsent(taskId) { AtomicBoolean(false) }
        if (!claim.compareAndSet(false, true)) return

        activeJobs[taskId]?.cancel()
        val job = scope.launch {
            try {
                executeTaskPipeline(taskId, adGuardEnabled, existingManga)
            } catch (_: CancellationException) {
                onWorkerCancelled(taskId)
            } catch (err: Throwable) {
                if (!isTokenActive(taskId)) {
                    onWorkerCancelled(taskId)
                    return@launch
                }
                val curTask = _tasks.value.firstOrNull { it.id == taskId }
                val categorized = KuroDiagnostics.recordError(
                    operation = "background_task",
                    stage = curTask?.stage?.labelEs ?: "PIPELINE",
                    throwable = err,
                    contextNote = curTask?.title.orEmpty()
                )
                val isAntiBot = err.message?.contains("anti-bot", ignoreCase = true) == true ||
                    err.message?.contains("Cloudflare", ignoreCase = true) == true
                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        status = BackgroundTaskStatus.FAILED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = if (isAntiBot) {
                            "Protección anti-bot (Cloudflare) detectada"
                        } else {
                            "Falló en etapa ${it.stage.stepIndex}/9 (${categorized.category.labelEs})"
                        },
                        errorMessage = categorized.userMessage,
                        elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L)
                    )
                }
                onNotifyMessage("Error (${categorized.category.labelEs}) en \"${curTask?.title.orEmpty()}\": ${categorized.userMessage}")
            } finally {
                claim.set(false)
            }
        }
        activeJobs[taskId] = job
    }

    private fun launchTaskExecution(
        taskId: String,
        adGuardEnabled: Boolean,
        existingManga: MangaItem?
    ) {
        val workEnqueued = runCatching {
            val request = OneTimeWorkRequestBuilder<KuroDownloadWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(
                    workDataOf(
                        KuroDownloadWorker.KEY_TASK_ID to taskId,
                        KuroDownloadWorker.KEY_AD_GUARD to adGuardEnabled
                    )
                )
                .addTag("kuro_downloads")
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("kuro_dl_$taskId", ExistingWorkPolicy.REPLACE, request)
            true
        }.getOrDefault(false)

        if (!workEnqueued) {
            startDirectPipelineInScope(taskId, adGuardEnabled, existingManga)
            return
        }

        // Watchdog: si WorkManager queda retenido por cuota o Doze, arranca directo en Scope sin bloquear al usuario.
        scope.launch {
            kotlinx.coroutines.delay(2_200L)
            val claim = activePipelineClaims[taskId]
            val cur = _tasks.value.firstOrNull { it.id == taskId }
            if (isTokenActive(taskId) &&
                cur != null &&
                cur.status == BackgroundTaskStatus.QUEUED &&
                (claim == null || !claim.get())
            ) {
                runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
                startDirectPipelineInScope(taskId, adGuardEnabled, existingManga)
            }
        }
    }

    private fun ensureTaskRunningOrThrow(taskId: String) {
        val t = _tasks.value.firstOrNull { it.id == taskId }
        if (!isTokenActive(taskId) ||
            t == null ||
            t.status == BackgroundTaskStatus.PAUSED ||
            t.status == BackgroundTaskStatus.CANCELLED
        ) {
            throw CancellationException("Tarea pausada o cancelada")
        }
    }

    private suspend fun executeTaskPipeline(
        taskId: String,
        adGuardEnabled: Boolean,
        existingManga: MangaItem?
    ) {
        val pipelineStartMono = SystemClock.elapsedRealtime()
        var task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        ensureTaskRunningOrThrow(taskId)

        val stageTimers = task.stageDurationsMs.toMutableMap()
        var checkpoint = loadCheckpoint(taskId)
        val resumeStage = task.resumeFromStage

        val activeCount = _tasks.value.count {
            it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED
        }.coerceAtLeast(1)
        val resourceProfile = AdaptiveResourceManager.recommendProfile(context, activeCount)

        val diskPreflight = AdaptiveResourceManager.ensureFreeSpace(context, 24L * 1024L * 1024L)
        if (!diskPreflight.hasEnoughSpace) {
            throw IOException("Espacio libre insuficiente (${diskPreflight.availableBytes / (1024 * 1024)} MB disponibles).")
        }

        // Branch 1: Automated internal EPUB/PDF Document Translation
        if (task.taskKind == BackgroundTaskKind.DOCUMENT_TRANSLATION) {
            executeDocumentTranslationPipeline(taskId, task, checkpoint, stageTimers, activeCount, pipelineStartMono)
            return
        }

        // Branch 2: Manual multi-chapter Web Manga capture packaged persistently on disk
        if (task.taskKind == BackgroundTaskKind.MANUAL_MANGA) {
            val chaptersFile = task.manualChaptersFilePath?.let { File(it) }
                ?: throw IllegalStateException("Falta el registro temporal de capítulos capturados.")
            val stagedChapters = ioMutex.withLock {
                if (!chaptersFile.exists()) throw IllegalStateException("Los capítulos capturados ya no están disponibles.")
                json.decodeFromString<List<SerializedStagedMangaChapter>>(chaptersFile.readText(Charsets.UTF_8))
                    .mapIndexed { idx, sc -> sc.copy(chapterNumber = idx + 1).toDomain() }
            }
            if (stagedChapters.isEmpty()) throw IllegalStateException("No hay capítulos seleccionados.")

            executeStreamingMangaDownloadAndPackage(
                taskId = taskId,
                task = task,
                adGuardEnabled = adGuardEnabled,
                existingManga = existingManga,
                preSuppliedChapters = stagedChapters,
                initialCheckpoint = checkpoint,
                stageTimers = stageTimers,
                activeCount = activeCount,
                pipelineStartMono = pipelineStartMono
            )
            return
        }

        // Branch 3: BOOK_CRAWL — Stage 1: ANALYZING_SOURCE
        if (resumeStage.stepIndex <= BackgroundTaskStage.ANALYZING_SOURCE.stepIndex) {
            val s1Start = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.ANALYZING_SOURCE,
                detail = if (task.useAo3OfficialEpub) {
                    "Obra AO3 sin traducción: descarga EPUB oficial directa"
                } else {
                    "Analizando ${task.links.size} capítulo(s) en ${task.siteName} (${resourceProfile.novelExtractConcurrency}x)"
                },
                completed = 0,
                total = task.links.size.coerceAtLeast(1),
                stageDurations = stageTimers,
                forcePersist = true
            )
            stageTimers[BackgroundTaskStage.ANALYZING_SOURCE.name] = SystemClock.elapsedRealtime() - s1Start
        }

        ensureTaskRunningOrThrow(taskId)
        task = _tasks.value.firstOrNull { it.id == taskId } ?: return

        if (task.useAo3OfficialEpub && !task.ao3WorkId.isNullOrBlank()) {
            if (existingManga != null && resumeStage.stepIndex <= BackgroundTaskStage.BACKING_UP_ORIGINAL.stepIndex) {
                backupOriginalBookIfPresent(taskId, existingManga)
            }
            val dlStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                detail = "Descargando EPUB oficial de AO3...",
                completed = 0,
                total = 1,
                stageDurations = stageTimers,
                forcePersist = true
            )
            ensureTaskRunningOrThrow(taskId)
            val created = repository.downloadAo3OfficialEpub(
                workId = task.ao3WorkId!!,
                fallbackTitle = task.title,
                seriesId = task.seriesId,
                userAgent = "",
                cookies = ""
            )
            stageTimers[BackgroundTaskStage.DOWNLOADING_CONTENT.name] = SystemClock.elapsedRealtime() - dlStart

            val valStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.VALIDATING_FINAL,
                detail = "Validando EPUB offline...",
                completed = 1,
                total = 1,
                stageDurations = stageTimers,
                forcePersist = true
            )
            val validSession = FileParserService.openEpubSession(context, created)
            val valid = validSession != null && validSession.chapters.isNotEmpty()
            if (!valid) {
                restoreBackupIfNeeded(taskId)
                throw IllegalStateException("El EPUB descargado de AO3 falló la validación offline.")
            }
            stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart
            stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono

            offlineStatusStore.recordComplete(created.id, created.pageCount, task.sourceUrl)
            onRefreshStats()
            updateTask(taskId, forcePersist = true) {
                it.copy(
                    stage = BackgroundTaskStage.SAVING_OFFLINE,
                    resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                    status = BackgroundTaskStatus.COMPLETED,
                    statusDetail = "Completado offline (${created.pageCount} capítulos)",
                    completedUnits = 1,
                    totalUnits = 1,
                    createdMangaId = created.id,
                    completedAtMs = System.currentTimeMillis(),
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                    stageDurationsMs = stageTimers.toMap()
                )
            }
            KuroDiagnostics.record(
                operation = "ao3_epub_task",
                stage = "COMPLETADA",
                message = "EPUB AO3 \"${created.title}\" listo (${created.pageCount} cap.)",
                durationMs = stageTimers["TOTAL"]
            )
            onNotifyMessage("\"${created.title}\" listo offline (${created.pageCount} cap.)")
            return
        }

        if (task.targetType == CrawlTargetType.NOVEL) {
            if (resumeStage.stepIndex <= BackgroundTaskStage.EXTRACTING_CLEANING.stepIndex ||
                checkpoint.extractedNovelChapters.isEmpty()
            ) {
                val extractStart = SystemClock.elapsedRealtime()
                val extracted = checkpoint.extractedNovelChapters.toMutableList()
                val failedUrls = checkpoint.failedChapterUrls.toMutableList()
                val failedReasons = checkpoint.failedChapterReasons.toMutableMap()
                val lockedUrls = checkpoint.lockedUrls.toMutableList()
                val startIdx = checkpoint.nextDownloadIndex.coerceIn(0, task.links.size)

                val concurrency = maxOf(
                    resourceProfile.novelExtractConcurrency,
                    AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context)
                ).coerceIn(4, 16)
                val remainingIndices = (startIdx until task.links.size).toList()
                val workerCount = concurrency.coerceAtMost(remainingIndices.size.coerceAtLeast(1))
                val doneCounter = AtomicInteger(startIdx)
                val lastUiUpdateMs = AtomicLong(0L)
                val pendingBytes = AtomicLong(0L)
                val checkpointMutex = Mutex()
                val resultsByIndex = ConcurrentHashMap<Int, WebSeriesCrawler.CrawledChapterNovelResult>()

                if (remainingIndices.isNotEmpty()) {
                    ensureTaskRunningOrThrow(taskId)
                    updateStage(
                        taskId = taskId,
                        stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                        detail = "Extrayendo en paralelo (${workerCount}x) · $startIdx/${task.links.size}",
                        completed = startIdx,
                        total = task.links.size,
                        failed = failedUrls.size,
                        stageDurations = stageTimers
                    )

                    val workChannel = Channel<Int>(remainingIndices.size)
                    remainingIndices.forEach { workChannel.trySend(it) }
                    workChannel.close()

                    coroutineScope {
                        repeat(workerCount) {
                            launch(Dispatchers.IO) {
                                for (idx in workChannel) {
                                    ensureTaskRunningOrThrow(taskId)
                                    val link = task.links[idx]
                                    val res = if (link.isLocked) {
                                        WebSeriesCrawler.CrawledChapterNovelResult(
                                            null,
                                            "LOCKED:" + link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }
                                        )
                                    } else {
                                        val domainLink = DiscoveredChapterLink(
                                            id = link.canonicalUrl,
                                            index = link.index,
                                            title = link.title,
                                            url = link.url,
                                            canonicalUrl = link.canonicalUrl,
                                            discoveryOrder = link.discoveryOrder,
                                            isLocked = false
                                        )
                                        WebSeriesCrawler.extractSingleNovelChapterFast(
                                            context = context,
                                            chapterLink = domainLink,
                                            adGuardEnabled = adGuardEnabled,
                                            onStatus = { detail ->
                                                if (isTokenActive(taskId)) {
                                                    val nowMono = SystemClock.elapsedRealtime()
                                                    val prevMono = lastStatusDetailEmitMonoMs[taskId] ?: 0L
                                                    if (nowMono - prevMono >= 260L) {
                                                        lastStatusDetailEmitMonoMs[taskId] = nowMono
                                                        scope.launch {
                                                            updateTask(taskId, forcePersist = false) { cur ->
                                                                if (cur.status == BackgroundTaskStatus.RUNNING) {
                                                                    cur.copy(statusDetail = "${link.title}: $detail")
                                                                } else cur
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    ensureTaskRunningOrThrow(taskId)
                                    resultsByIndex[idx] = res

                                    val chBytes = res.chapter?.htmlBody?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
                                    if (chBytes > 0L) pendingBytes.addAndGet(chBytes)
                                    val done = doneCounter.incrementAndGet()
                                    val nowMs = SystemClock.elapsedRealtime()
                                    val prevUiMs = lastUiUpdateMs.get()
                                    if (done == task.links.size || (nowMs - prevUiMs >= 240L && lastUiUpdateMs.compareAndSet(prevUiMs, nowMs))) {
                                        val flushBytes = pendingBytes.getAndSet(0L)
                                        updateStage(
                                            taskId = taskId,
                                            stage = BackgroundTaskStage.EXTRACTING_CLEANING,
                                            detail = "Descargando (${workerCount}x) · $done/${task.links.size}",
                                            completed = done,
                                            total = task.links.size,
                                            failed = failedUrls.size,
                                            stageDurations = stageTimers,
                                            addBytes = flushBytes
                                        )
                                    }

                                    // Incremental checkpoint every 10 chapters so long novels survive restarts
                                    if (done % 10 == 0) {
                                        checkpointMutex.withLock {
                                            val snapExtracted = extracted.toMutableList()
                                            val snapFailed = failedUrls.toMutableList()
                                            val snapReasons = failedReasons.toMutableMap()
                                            val snapLocked = lockedUrls.toMutableList()
                                            var contiguousDone = startIdx
                                            while (contiguousDone < task.links.size) {
                                                val r = resultsByIndex[contiguousDone] ?: break
                                                val l = task.links[contiguousDone]
                                                if (l.isLocked || r.skippedReason?.startsWith("LOCKED:") == true) {
                                                    if (l.canonicalUrl !in snapLocked) snapLocked.add(l.canonicalUrl)
                                                } else if (r.chapter != null) {
                                                    snapExtracted.add(
                                                        SerializedNovelChapterCheckpoint(
                                                            id = "chk_${snapExtracted.size + 1}_${l.canonicalUrl.hashCode()}",
                                                            chapterNumber = snapExtracted.size + 1,
                                                            title = r.chapter.title,
                                                            htmlBody = r.chapter.htmlBody,
                                                            plainPreview = r.chapter.plainPreview,
                                                            wordCount = r.chapter.wordCount
                                                        )
                                                    )
                                                } else {
                                                    if (l.canonicalUrl !in snapFailed) snapFailed.add(l.canonicalUrl)
                                                    snapReasons[l.canonicalUrl] = r.skippedReason ?: "Sin contenido textual legible"
                                                }
                                                contiguousDone++
                                            }
                                            saveCheckpoint(
                                                checkpoint.copy(
                                                    extractedNovelChapters = snapExtracted,
                                                    nextDownloadIndex = contiguousDone,
                                                    failedChapterUrls = snapFailed,
                                                    failedChapterReasons = snapReasons,
                                                    lockedUrls = snapLocked
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    for (idx in remainingIndices) {
                        val link = task.links[idx]
                        val res = resultsByIndex[idx] ?: WebSeriesCrawler.CrawledChapterNovelResult(null, "Sin respuesta del extractor")
                        if (link.isLocked || res.skippedReason?.startsWith("LOCKED:") == true) {
                            if (link.canonicalUrl !in lockedUrls) lockedUrls.add(link.canonicalUrl)
                        } else {
                            val ch = res.chapter
                            if (ch != null) {
                                extracted.add(
                                    SerializedNovelChapterCheckpoint(
                                        id = "chk_${extracted.size + 1}_${link.canonicalUrl.hashCode()}",
                                        chapterNumber = extracted.size + 1,
                                        title = ch.title,
                                        htmlBody = ch.htmlBody,
                                        plainPreview = ch.plainPreview,
                                        wordCount = ch.wordCount
                                    )
                                )
                            } else {
                                if (link.canonicalUrl !in failedUrls) failedUrls.add(link.canonicalUrl)
                                failedReasons[link.canonicalUrl] = res.skippedReason ?: "Sin contenido textual legible"
                            }
                        }
                    }

                    checkpoint = checkpoint.copy(
                        extractedNovelChapters = extracted,
                        nextDownloadIndex = task.links.size,
                        failedChapterUrls = failedUrls,
                        failedChapterReasons = failedReasons,
                        lockedUrls = lockedUrls
                    )
                    saveCheckpoint(checkpoint)
                    KuroDiagnostics.record(
                        operation = "novel_extract_stream",
                        stage = "POOL_EXTRACCION",
                        message = "${task.title}: extracción paralela (${workerCount}x) de ${remainingIndices.size} cap. (${extracted.size} válidos)",
                        durationMs = SystemClock.elapsedRealtime() - extractStart
                    )
                }

                stageTimers[BackgroundTaskStage.EXTRACTING_CLEANING.name] = SystemClock.elapsedRealtime() - extractStart

                val verStart = SystemClock.elapsedRealtime()
                updateStage(
                    taskId = taskId,
                    stage = BackgroundTaskStage.VERIFYING_DOWNLOAD,
                    detail = "Verificados ${extracted.size} capítulo(s) válidos (${failedUrls.size} fallidos)",
                    completed = extracted.size,
                    total = task.links.size,
                    failed = failedUrls.size,
                    stageDurations = stageTimers,
                    forcePersist = true
                )
                stageTimers[BackgroundTaskStage.VERIFYING_DOWNLOAD.name] = SystemClock.elapsedRealtime() - verStart

                if (extracted.isEmpty()) {
                    throw IllegalStateException("No se pudo extraer ningún capítulo legible (${failedUrls.size} fallidos, ${lockedUrls.size} bloqueados).")
                }
            }

            if (existingManga != null && resumeStage.stepIndex <= BackgroundTaskStage.BACKING_UP_ORIGINAL.stepIndex) {
                val bakStart = SystemClock.elapsedRealtime()
                updateStage(
                    taskId = taskId,
                    stage = BackgroundTaskStage.BACKING_UP_ORIGINAL,
                    detail = "Creando copia de respaldo antes de actualizar...",
                    completed = 0,
                    total = 1,
                    stageDurations = stageTimers,
                    forcePersist = true
                )
                backupOriginalBookIfPresent(taskId, existingManga)
                stageTimers[BackgroundTaskStage.BACKING_UP_ORIGINAL.name] = SystemClock.elapsedRealtime() - bakStart
            }

            val domainExtracted = checkpoint.extractedNovelChapters.mapIndexed { idx, c ->
                ExtractedNovelChapter(
                    id = c.id,
                    chapterNumber = idx + 1,
                    title = c.title,
                    htmlBody = c.htmlBody,
                    plainPreview = c.plainPreview,
                    wordCount = c.wordCount,
                    selected = true
                )
            }
            val finalChapters: List<ExtractedNovelChapter> = if (!task.translateTargetLang.isNullOrBlank()) {
                val transStart = SystemClock.elapsedRealtime()
                val translatedSoFar = checkpoint.translatedNovelChapters.toMutableList()
                val alreadyCount = translatedSoFar.size.coerceAtMost(domainExtracted.size)
                val remaining = domainExtracted.drop(alreadyCount)
                val targetLang = task.translateTargetLang!!

                if (remaining.isNotEmpty()) {
                    val freshProfile = AdaptiveResourceManager.recommendProfile(context, activeCount)
                    updateStage(
                        taskId = taskId,
                        stage = BackgroundTaskStage.TRANSLATING,
                        detail = "Traduciendo documento agrupado (${remaining.size} cap. pendientes) -> $targetLang",
                        completed = alreadyCount,
                        total = domainExtracted.size,
                        failed = checkpoint.failedChapterUrls.size,
                        stageDurations = stageTimers,
                        forcePersist = true
                    )
                    WebTranslatorService.translateChaptersAsGroupedDocument(
                        chapters = remaining,
                        sourceLang = task.sourceLang,
                        targetLang = targetLang,
                        batchCharLimit = freshProfile.translationBatchChars,
                        maxConcurrency = freshProfile.translationConcurrency,
                        onProgress = { p ->
                            if (isTokenActive(taskId)) {
                                scope.launch {
                                    updateStage(
                                        taskId = taskId,
                                        stage = BackgroundTaskStage.TRANSLATING,
                                        detail = "Traducción agrupada ${alreadyCount + p.currentChapter}/${domainExtracted.size} · ${p.chapterTitle}",
                                        completed = (alreadyCount + p.currentChapter - 1).coerceAtLeast(0),
                                        total = domainExtracted.size,
                                        failed = checkpoint.failedChapterUrls.size,
                                        stageDurations = stageTimers
                                    )
                                }
                            }
                        },
                        onBatchComplete = { batchReport ->
                            ensureTaskRunningOrThrow(taskId)
                            batchReport.batchChapters.forEach { ch ->
                                val nextNum = translatedSoFar.size + 1
                                translatedSoFar.add(
                                    SerializedNovelChapterCheckpoint(
                                        id = ch.id,
                                        chapterNumber = nextNum,
                                        title = ch.title,
                                        htmlBody = ch.htmlBody,
                                        plainPreview = ch.plainPreview,
                                        wordCount = ch.wordCount
                                    )
                                )
                            }
                            checkpoint = checkpoint.copy(translatedNovelChapters = translatedSoFar.toList())
                            saveCheckpoint(checkpoint)
                            updateStage(
                                taskId = taskId,
                                stage = BackgroundTaskStage.TRANSLATING,
                                detail = "Lote ${batchReport.batchIndex}/${batchReport.totalBatches} guardado (${translatedSoFar.size}/${domainExtracted.size} cap.)",
                                completed = translatedSoFar.size,
                                total = domainExtracted.size,
                                failed = checkpoint.failedChapterUrls.size,
                                stageDurations = stageTimers,
                                forcePersist = true
                            )
                        }
                    )
                }

                stageTimers[BackgroundTaskStage.TRANSLATING.name] = SystemClock.elapsedRealtime() - transStart
                translatedSoFar.mapIndexed { idx, c ->
                    ExtractedNovelChapter(
                        id = c.id,
                        chapterNumber = idx + 1,
                        title = c.title,
                        htmlBody = c.htmlBody,
                        plainPreview = c.plainPreview,
                        wordCount = c.wordCount,
                        selected = true
                    )
                }
            } else {
                domainExtracted
            }

            ensureTaskRunningOrThrow(taskId)
            val buildStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                detail = "Generando EPUB offline atómico (${finalChapters.size} capítulos)...",
                completed = 0,
                total = finalChapters.size,
                stageDurations = stageTimers,
                forcePersist = true
            )
            val created = if (existingManga != null) {
                val editable = WebTextStorage.fromExtractedChapters(finalChapters)
                repository.saveEditedWebTextBook(
                    existingManga = existingManga,
                    title = task.title,
                    author = task.author,
                    summary = task.summary,
                    sourceUrl = task.sourceUrl,
                    seriesId = task.seriesId,
                    editableChapters = editable
                )
            } else {
                repository.createNovelEpubFromWeb(
                    title = task.title,
                    author = task.author,
                    summary = task.summary,
                    sourceUrl = task.sourceUrl,
                    seriesId = task.seriesId,
                    chapters = finalChapters,
                    coverUrl = task.coverUrl.takeIf { it.isNotBlank() }
                )
            }
            stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

            val valStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.VALIDATING_FINAL,
                detail = "Verificando EPUB offline sin conexión...",
                completed = finalChapters.size,
                total = finalChapters.size,
                stageDurations = stageTimers,
                forcePersist = true
            )
            val session = FileParserService.openEpubSession(context, created)
            if (session == null || session.chapters.isEmpty()) {
                restoreBackupIfNeeded(taskId)
                throw IllegalStateException("La validación offline del EPUB falló. Se conservó la versión original.")
            }
            stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

            val failedItems = checkpoint.failedChapterUrls.mapIndexedNotNull { idx, url ->
                val link = task.links.firstOrNull { it.canonicalUrl == url } ?: return@mapIndexedNotNull null
                FailedOfflineItem(
                    index = link.index.takeIf { it > 0 } ?: (idx + 1),
                    title = link.title,
                    url = link.url,
                    reason = checkpoint.failedChapterReasons[url] ?: "No descargado",
                    isChapter = true
                )
            }
            if (failedItems.isEmpty() && checkpoint.lockedUrls.isEmpty()) {
                offlineStatusStore.recordComplete(created.id, created.pageCount, task.sourceUrl)
            } else {
                offlineStatusStore.recordPartial(
                    mangaId = created.id,
                    savedUnits = finalChapters.size,
                    expectedUnits = task.links.size,
                    failedItems = failedItems,
                    sourceUrl = task.sourceUrl
                )
            }
            onRefreshStats()
            stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono
            updateTask(taskId, forcePersist = true) {
                it.copy(
                    stage = BackgroundTaskStage.SAVING_OFFLINE,
                    resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                    status = BackgroundTaskStatus.COMPLETED,
                    statusDetail = if (failedItems.isEmpty()) {
                        "Completa offline (${created.pageCount} cap.)"
                    } else {
                        "Parcial offline: ${finalChapters.size}/${task.links.size} cap. (${failedItems.size} pendientes)"
                    },
                    completedUnits = task.links.size,
                    totalUnits = task.links.size,
                    failedUnits = failedItems.size,
                    createdMangaId = created.id,
                    completedAtMs = System.currentTimeMillis(),
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                    stageDurationsMs = stageTimers.toMap()
                )
            }
            KuroDiagnostics.record(
                operation = "novel_pipeline_complete",
                stage = "GUARDADO",
                message = "\"${created.title}\" listo (${finalChapters.size}/${task.links.size} cap.)",
                durationMs = stageTimers["TOTAL"]
            )
            onNotifyMessage("EPUB guardado: \"${created.title}\" (${finalChapters.size}/${task.links.size} cap.)")
        } else {
            // Streaming Producer-Consumer Channel Manga pipeline with checkpoints & disk staging
            executeStreamingMangaDownloadAndPackage(
                taskId = taskId,
                task = task,
                adGuardEnabled = adGuardEnabled,
                existingManga = existingManga,
                preSuppliedChapters = null,
                initialCheckpoint = checkpoint,
                stageTimers = stageTimers,
                activeCount = activeCount,
                pipelineStartMono = pipelineStartMono
            )
        }
    }

    private suspend fun executeStreamingMangaDownloadAndPackage(
        taskId: String,
        task: BackgroundBookTask,
        adGuardEnabled: Boolean,
        existingManga: MangaItem?,
        preSuppliedChapters: List<StagedWebChapter>?,
        initialCheckpoint: TaskCheckpointPayload,
        stageTimers: MutableMap<String, Long>,
        activeCount: Int,
        pipelineStartMono: Long
    ) {
        data class QueuedPageTask(
            val chapterIdx: Int,
            val imageIdx: Int,
            val generation: Long,
            val totalChapterImages: Int,
            val referer: String,
            val userAgent: String,
            val cookies: String,
            val image: ExtractedWebImage
        )

        var checkpoint = initialCheckpoint
        val scannedMap = ConcurrentHashMap<Int, SerializedStagedMangaChapter>(checkpoint.scannedMangaChapters)
        val failedChaptersMap = ConcurrentHashMap<Int, String>(checkpoint.failedMangaChapterIndices)
        val downloadedPagesMap = ConcurrentHashMap<String, SerializedDownloadedMangaPage>(checkpoint.downloadedMangaPages)
        val failedImagesByChapter = ConcurrentHashMap<Int, ConcurrentHashMap<Int, ExtractedWebImage>>()

        val mangaRootDir = resolveMangaOutputRootDir(task.title, task.mangaOutputRootPath)
        val appSettings = runCatching { SettingsDataStore(context).getSettings() }.getOrNull()
        val autoOptimizePreset = if (appSettings?.autoOptimizeMangaStorage != false) {
            MangaCompressionPreset.fromId(appSettings?.mangaOptimizationPreset)
        } else {
            null
        }
        val targetMangaId = existingManga?.id
            ?: task.createdMangaId
            ?: checkpoint.builtMangaId
            ?: "manga_folder_${UUID.randomUUID().toString().take(8)}"

        checkpoint = checkpoint.copy(builtMangaId = targetMangaId)

        // Navegación automática secuencial 1x1 siguiendo exactamente el orden elegido por el usuario,
        // entrando a cada capítulo -> ejecutando "Extraer imágenes" -> guardando -> continuando al siguiente.


        val totalChapters = preSuppliedChapters?.size ?: task.links.size.coerceAtLeast(1)
        val resourceProfile = AdaptiveResourceManager.recommendProfile(context, activeCount)
        val scanConc = when {
            preSuppliedChapters != null && totalChapters > 1 -> totalChapters.coerceAtMost(12)
            totalChapters > 1 -> AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context, activeCount)
                .coerceIn(10, 16)
                .coerceAtMost(totalChapters)
            else -> 1
        }
        val maxDlConc = when {
            resourceProfile.isLowRamDevice -> 24
            totalChapters >= 30 -> 56
            else -> 64
        }
        val dlConc = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context, activeCount).coerceIn(16, maxDlConc)
        val webViewFallbackSem = Semaphore(4)
        val liveStepDetail = AtomicReference<String?>(null)
        val chapterStatesMap = ConcurrentHashMap<Int, ChapterTaskState>()
        val chapterSpeedTrackers = ConcurrentHashMap<Int, Pair<Long, Long>>()
        val chapterBytesDownloaded = ConcurrentHashMap<Int, AtomicLong>()
        val inFlightChapters = ConcurrentHashMap.newKeySet<Int>()
        val pendingResumeSet = ConcurrentHashMap.newKeySet<Int>()
        val chapterGenerations = ConcurrentHashMap<Int, AtomicLong>()
        val remainingPagesByChapter = ConcurrentHashMap<Int, Pair<Long, AtomicInteger>>()
        val inFlightByUrl = ConcurrentHashMap<String, CompletableDeferred<WebMangaCreator.DiskStagedImageResult>>()
        val fileCrc32Map = ConcurrentHashMap<String, Long>()
        val preIndexedChapterFiles = ConcurrentHashMap<Int, Map<Int, File>>()

        val overrides = chapterControlOverrides.computeIfAbsent(taskId) { ConcurrentHashMap() }
        val resumeChannel = Channel<Int>(Channel.UNLIMITED)
        activeChapterResumes[taskId] = resumeChannel

        fun chapterFolderFor(chIdx: Int, existingPath: String? = null): File {
            val saved = existingPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            if (saved != null && saved.parentFile?.absolutePath == mangaRootDir.absolutePath) {
                saved.mkdirs()
                return saved
            }
            val dirName = String.format(Locale.US, "Capítulo %03d", chIdx + 1)
            return File(mangaRootDir, dirName).apply { mkdirs() }
        }

        fun indexExistingChapterImages(chapterDir: File): Map<Int, File> {
            val entries = chapterDir.listFiles() ?: return emptyMap()
            val map = HashMap<Int, File>(entries.size)
            for (f in entries) {
                if (!f.isFile || f.length() <= 0L) continue
                val name = f.name
                if (name.endsWith(".part") || !name.startsWith("Imagen ")) continue
                val dot = name.indexOf('.', 7)
                if (dot <= 7) continue
                val num = name.substring(7, dot).toIntOrNull() ?: continue
                if (num > 0) map[num - 1] = f
            }
            return map
        }

        fun findExistingChapterImageFile(chapterDir: File, imageIdx: Int): File? {
            val prefix = String.format(Locale.US, "Imagen %03d.", imageIdx + 1)
            return chapterDir.listFiles()?.firstOrNull {
                it.isFile && it.length() > 0L && it.name.startsWith(prefix) && !it.name.endsWith(".part")
            }
        }

        // Seed initial per-chapter states preserving completed/paused/cancelled states
        val baseStates = if (task.chapterStates.size == totalChapters) {
            task.chapterStates
        } else {
            (0 until totalChapters).map { idx ->
                val link = task.links.getOrNull(idx)
                val staged = preSuppliedChapters?.getOrNull(idx) ?: scannedMap[idx]?.toDomain()
                ChapterTaskState(
                    chapterIndex = idx,
                    chapterNumber = idx + 1,
                    title = staged?.title?.ifBlank { null }
                        ?: link?.title?.ifBlank { null }
                        ?: "Capítulo ${idx + 1}",
                    chapterUrl = staged?.pageUrl ?: link?.url ?: task.sourceUrl,
                    status = if (link?.isLocked == true) ChapterDownloadStatus.FAILED else ChapterDownloadStatus.QUEUED,
                    detectedCount = staged?.images?.count { it.selected } ?: 0,
                    folderPath = chapterFolderFor(idx).absolutePath,
                    errorMessage = if (link?.isLocked == true) link.lockReason.ifBlank { "Capítulo bloqueado/VIP" } else null
                )
            }
        }
        baseStates.forEach { state ->
            val chDir = chapterFolderFor(state.chapterIndex, state.folderPath)
            val normalizedStatus = when (overrides[state.chapterIndex]) {
                ChapterDownloadStatus.PAUSED -> ChapterDownloadStatus.PAUSED
                ChapterDownloadStatus.CANCELLED -> ChapterDownloadStatus.CANCELLED
                ChapterDownloadStatus.QUEUED -> if (state.status == ChapterDownloadStatus.COMPLETED) ChapterDownloadStatus.COMPLETED else ChapterDownloadStatus.QUEUED
                else -> when (state.status) {
                    ChapterDownloadStatus.DETECTING_IMAGES,
                    ChapterDownloadStatus.DOWNLOADING -> ChapterDownloadStatus.QUEUED
                    else -> state.status
                }
            }
            chapterBytesDownloaded[state.chapterIndex] = AtomicLong(state.bytesDownloaded)
            chapterStatesMap[state.chapterIndex] = state.copy(
                status = normalizedStatus,
                folderPath = chDir.absolutePath,
                speedBytesPerSec = 0L
            )
        }

        val downloadedBytes = AtomicLong(task.bytesDownloaded)
        val lastProgressUiMs = AtomicLong(0L)
        val librarySyncMutex = Mutex()
        val closeLock = Any()

        fun isChapterPausedOrCancelled(chIdx: Int): Boolean {
            val ov = overrides[chIdx]
            if (ov == ChapterDownloadStatus.PAUSED || ov == ChapterDownloadStatus.CANCELLED) return true
            val st = chapterStatesMap[chIdx]?.status
            return st == ChapterDownloadStatus.PAUSED || st == ChapterDownloadStatus.CANCELLED
        }

        fun applyOverrideToState(state: ChapterTaskState): ChapterTaskState {
            val ov = overrides[state.chapterIndex]
            return when {
                state.status == ChapterDownloadStatus.COMPLETED -> state
                ov == ChapterDownloadStatus.CANCELLED -> state.copy(
                    status = ChapterDownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    errorMessage = "Cancelado por el usuario"
                )
                ov == ChapterDownloadStatus.PAUSED -> state.copy(
                    status = ChapterDownloadStatus.PAUSED,
                    speedBytesPerSec = 0L
                )
                else -> state
            }
        }

        fun snapshotOrderedChapterStates(): List<ChapterTaskState> {
            return if (chapterStatesMap.size == totalChapters) {
                (0 until totalChapters).mapNotNull { chapterStatesMap[it]?.let(::applyOverrideToState) }
            } else {
                chapterStatesMap.keys.sorted().mapNotNull { chapterStatesMap[it]?.let(::applyOverrideToState) }
            }
        }

        suspend fun flushTaskChapterProgress(forcePersist: Boolean = false) {
            val ordered = snapshotOrderedChapterStates()
            val totalImgs = ordered.sumOf { it.detectedCount }.coerceAtLeast(ordered.size)
            val doneImgs = ordered.sumOf { it.downloadedCount }
            val completedCaps = ordered.count { it.status == ChapterDownloadStatus.COMPLETED }
            val activeCapErrors = ordered.count { it.status == ChapterDownloadStatus.FAILED }
            val totalSpeed = ordered.sumOf { it.speedBytesPerSec }
            val totalBytes = ordered.sumOf { it.bytesDownloaded }.coerceAtLeast(downloadedBytes.get())
            updateTask(taskId, forcePersist = forcePersist) { current ->
                if (!isTokenActive(taskId) ||
                    current.status == BackgroundTaskStatus.PAUSED ||
                    current.status == BackgroundTaskStatus.CANCELLED ||
                    current.status == BackgroundTaskStatus.COMPLETED
                ) {
                    return@updateTask current
                }
                val liveHint = liveStepDetail.get()?.takeIf { it.isNotBlank() }
                current.copy(
                    stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                    resumeFromStage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                    status = BackgroundTaskStatus.RUNNING,
                    statusDetail = if (liveHint != null) {
                        "$liveHint · $completedCaps/$totalChapters cap. · $doneImgs/$totalImgs págs."
                    } else {
                        "Capítulos: $completedCaps/$totalChapters completos · $doneImgs/$totalImgs págs."
                    },
                    completedUnits = doneImgs,
                    totalUnits = totalImgs,
                    failedUnits = activeCapErrors,
                    bytesDownloaded = totalBytes,
                    currentSpeedBytesPerSec = totalSpeed,
                    mangaOutputRootPath = mangaRootDir.absolutePath,
                    createdMangaId = targetMangaId,
                    chapterStates = ordered,
                    updatedAtMs = System.currentTimeMillis(),
                    elapsedMs = (System.currentTimeMillis() - current.startedAtMs).coerceAtLeast(0L)
                )
            }
        }

        fun recordOfflineStatusFromChapterStates(
            mangaId: String,
            savedUnits: Int,
            orderedChapters: List<ChapterTaskState>
        ) {
            val originalCount = orderedChapters.sumOf { ch -> ch.images.count { it.completed && !it.isThumbnailWarning } }
            val warnCount = orderedChapters.sumOf { ch -> ch.images.count { it.completed && it.isThumbnailWarning } }
            val failedChapters = orderedChapters.filter { it.status == ChapterDownloadStatus.FAILED }
            val failedImgItems = orderedChapters.flatMap { ch ->
                ch.images.filter { !it.completed && !it.error.isNullOrBlank() }.map { img ->
                    FailedOfflineItem(
                        index = img.imageIndex + 1,
                        title = "${ch.title} · ${img.fileName}",
                        url = img.sourceUrl,
                        reason = img.error ?: "Error de descarga",
                        isChapter = false
                    )
                }
            }
            val failedChItems = failedChapters.filter { ch -> ch.images.none { !it.completed && !it.error.isNullOrBlank() } }.map { ch ->
                FailedOfflineItem(
                    index = ch.chapterNumber,
                    title = ch.title,
                    url = ch.chapterUrl,
                    reason = ch.errorMessage ?: "Capítulo incompleto",
                    isChapter = true
                )
            }
            val totalRequested = orderedChapters.sumOf { it.detectedCount }.coerceAtLeast(savedUnits)
            val allOfflineFails = failedChItems + failedImgItems
            if (allOfflineFails.isEmpty() && orderedChapters.none { it.status != ChapterDownloadStatus.COMPLETED && it.status != ChapterDownloadStatus.CANCELLED }) {
                offlineStatusStore.recordComplete(
                    mangaId = mangaId,
                    expectedUnits = savedUnits,
                    sourceUrl = task.sourceUrl,
                    originalResCount = originalCount,
                    smallOnlyCount = warnCount
                )
            } else {
                offlineStatusStore.recordPartial(
                    mangaId = mangaId,
                    savedUnits = savedUnits,
                    expectedUnits = totalRequested,
                    failedItems = allOfflineFails,
                    sourceUrl = task.sourceUrl,
                    originalResCount = originalCount,
                    smallOnlyCount = warnCount
                )
            }
        }

        suspend fun syncProgressiveMangaToLibrary(): MangaItem? = librarySyncMutex.withLock {
            val orderedChapters = snapshotOrderedChapterStates()
            var pageCursor = 0
            var firstCoverSourceFile: File? = null
            val mangaChapters = mutableListOf<MangaChapter>()
            orderedChapters.forEach { chState ->
                val chDir = chapterFolderFor(chState.chapterIndex, chState.folderPath)
                val chImages = FileParserService.collectOrderedFolderImages(chDir)
                if (chImages.isNotEmpty()) {
                    if (firstCoverSourceFile == null) firstCoverSourceFile = chImages.first()
                    mangaChapters.add(
                        MangaChapter(
                            id = "${targetMangaId}_ch_${chState.chapterNumber}",
                            mangaId = targetMangaId,
                            title = chState.title,
                            chapterNumber = chState.chapterNumber,
                            pageCount = chImages.size,
                            startPage = pageCursor + 1,
                            endPage = pageCursor + chImages.size,
                            folderPath = chDir.absolutePath
                        )
                    )
                    pageCursor += chImages.size
                }
            }
            if (pageCursor <= 0) return@withLock null

            val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
            val coverFile = File(coversDir, "${targetMangaId}_cover.jpg")
            if ((!coverFile.exists() || coverFile.length() == 0L) && firstCoverSourceFile != null) {
                val srcFile = firstCoverSourceFile!!
                runCatching {
                    srcFile.inputStream().buffered().use { stream ->
                        FileParserService.saveBitmapStreamAsJpeg(stream, coverFile)
                    }
                }.onFailure {
                    runCatching { srcFile.copyTo(coverFile, overwrite = true) }
                }
            }

            val existing = existingManga ?: repository.mangasFlow.firstOrNull()?.firstOrNull { it.id == targetMangaId }

            val item = (existing ?: MangaItem(
                id = targetMangaId,
                title = task.title,
                originalFilename = sanitizeFolderSegment(task.title, "manga"),
                author = task.author.ifBlank { "Web" },
                description = task.summary,
                format = SupportedFormat.FOLDER,
                storageType = StorageType.INTERNAL,
                internalFilePath = mangaRootDir.absolutePath,
                readingDirection = task.readingDirection,
                status = ReadingStatus.READING,
                seriesId = task.seriesId,
                tags = listOf("Manga Web")
            )).copy(
                title = task.title,
                author = task.author.ifBlank { existing?.author ?: "Web" },
                format = SupportedFormat.FOLDER,
                storageType = StorageType.INTERNAL,
                internalFilePath = mangaRootDir.absolutePath,
                coverPath = if (coverFile.exists() && coverFile.length() > 0L) coverFile.absolutePath else (existing?.coverPath ?: ""),
                pageCount = pageCursor,
                chapters = mangaChapters,
                lastReadDate = existing?.lastReadDate ?: System.currentTimeMillis()
            )
            repository.saveManga(item)
            task.seriesId?.let { sid -> repository.addTomeToSeries(sid, item.id) }
            recordOfflineStatusFromChapterStates(item.id, pageCursor, orderedChapters)
            onRefreshStats()
            item
        }

        suspend fun flushCheckpointNow(syncToDisk: Boolean = true) {
            checkpointMutex.withLock {
                checkpoint = checkpoint.copy(
                    builtMangaId = targetMangaId,
                    scannedMangaChapters = scannedMap.toMap(),
                    failedMangaChapterIndices = failedChaptersMap.toMap(),
                    downloadedMangaPages = downloadedPagesMap.toMap()
                )
                saveCheckpoint(checkpoint, syncToDisk = syncToDisk)
            }
        }


        fun updateChapterImageEntry(
            base: ChapterTaskState,
            targetImageIdx: Int,
            transform: (ChapterImageDownloadDetail) -> ChapterImageDownloadDetail
        ): Triple<List<ChapterImageDownloadDetail>, Int, Int> {
            val imgs = base.images
            val pos = if (targetImageIdx in imgs.indices && imgs[targetImageIdx].imageIndex == targetImageIdx) {
                targetImageIdx
            } else {
                imgs.indexOfFirst { it.imageIndex == targetImageIdx }
            }
            if (pos < 0) return Triple(imgs, base.downloadedCount, base.failedCount)
            val oldDet = imgs[pos]
            val newDet = transform(oldDet)
            val updatedImgs = ArrayList<ChapterImageDownloadDetail>(imgs).apply { set(pos, newDet) }
            val wasDone = oldDet.completed
            val wasFailed = !oldDet.completed && !oldDet.error.isNullOrBlank()
            val isDone = newDet.completed
            val isFailed = !newDet.completed && !newDet.error.isNullOrBlank()
            val newDone = (base.downloadedCount + (if (isDone) 1 else 0) - (if (wasDone) 1 else 0))
                .coerceIn(0, updatedImgs.size)
            val newFailed = (base.failedCount + (if (isFailed) 1 else 0) - (if (wasFailed) 1 else 0))
                .coerceIn(0, updatedImgs.size)
            return Triple(updatedImgs, newDone, newFailed)
        }

        val chaptersDoneSinceCheckpoint = AtomicInteger(0)
        val lastCheckpointFlushMono = AtomicLong(SystemClock.elapsedRealtime())
        val isCheckpointFlushRunning = AtomicBoolean(false)
        val lastLibrarySyncMono = AtomicLong(0L)
        val hasSyncedLibraryOnce = AtomicBoolean(false)
        val isLibrarySyncRunning = AtomicBoolean(false)

        fun maybeFlushCheckpointAsync() {
            val nowMono = SystemClock.elapsedRealtime()
            val prevMono = lastCheckpointFlushMono.get()
            if (chaptersDoneSinceCheckpoint.incrementAndGet() >= 12 || nowMono - prevMono >= 15_000L) {
                if (isCheckpointFlushRunning.compareAndSet(false, true)) {
                    chaptersDoneSinceCheckpoint.set(0)
                    lastCheckpointFlushMono.set(nowMono)
                    scope.launch(Dispatchers.IO) {
                        try {
                            flushCheckpointNow(syncToDisk = false)
                        } finally {
                            isCheckpointFlushRunning.set(false)
                        }
                    }
                }
            }
        }

        suspend fun finalizeSingleChapter(chIdx: Int) {
            val prev = chapterStatesMap[chIdx] ?: return
            val chDir = chapterFolderFor(chIdx, prev.folderPath)
            val nowMs = System.currentTimeMillis()
            val elapsed = prev.startedAtMs?.let { (nowMs - it).coerceAtLeast(prev.elapsedMs) } ?: prev.elapsedMs
            val doneCount = prev.images.count { it.completed }
            val failCount = prev.images.count { !it.completed && !it.error.isNullOrBlank() }
            val ov = overrides[chIdx]
            val finalStatus = when {
                ov == ChapterDownloadStatus.CANCELLED || prev.status == ChapterDownloadStatus.CANCELLED -> ChapterDownloadStatus.CANCELLED
                ov == ChapterDownloadStatus.PAUSED || prev.status == ChapterDownloadStatus.PAUSED -> ChapterDownloadStatus.PAUSED
                doneCount > 0 && failCount == 0 && doneCount >= prev.detectedCount && prev.detectedCount > 0 -> ChapterDownloadStatus.COMPLETED
                failCount > 0 || (prev.detectedCount > 0 && doneCount < prev.detectedCount) -> ChapterDownloadStatus.FAILED
                doneCount > 0 -> ChapterDownloadStatus.COMPLETED
                else -> ChapterDownloadStatus.FAILED
            }
            val errMsg = when (finalStatus) {
                ChapterDownloadStatus.FAILED -> when {
                    failCount > 0 -> "$failCount imagen(es) con error"
                    !prev.errorMessage.isNullOrBlank() -> prev.errorMessage
                    else -> "Capítulo incompleto ($doneCount/${prev.detectedCount})"
                }
                ChapterDownloadStatus.CANCELLED -> "Cancelado por el usuario"
                else -> null
            }
            chapterStatesMap[chIdx] = prev.copy(
                status = finalStatus,
                downloadedCount = doneCount,
                failedCount = failCount,
                speedBytesPerSec = 0L,
                elapsedMs = elapsed,
                completedAtMs = if (finalStatus == ChapterDownloadStatus.COMPLETED) nowMs else prev.completedAtMs,
                errorMessage = errMsg,
                folderPath = chDir.absolutePath
            )
            val nowMono = SystemClock.elapsedRealtime()
            val isTerminalInterrupt = finalStatus == ChapterDownloadStatus.PAUSED ||
                finalStatus == ChapterDownloadStatus.CANCELLED
            if (isTerminalInterrupt) {
                chaptersDoneSinceCheckpoint.set(0)
                lastCheckpointFlushMono.set(nowMono)
                flushCheckpointNow(syncToDisk = true)
            } else {
                maybeFlushCheckpointAsync()
            }
            if (doneCount > 0) {
                val minSyncIntervalMs = if (totalChapters >= 50) 60_000L else 25_000L
                val prevSync = lastLibrarySyncMono.get()
                val shouldSyncLibrary = hasSyncedLibraryOnce.compareAndSet(false, true) ||
                    (nowMono - prevSync >= minSyncIntervalMs && lastLibrarySyncMono.compareAndSet(prevSync, nowMono))
                if (shouldSyncLibrary && isLibrarySyncRunning.compareAndSet(false, true)) {
                    lastLibrarySyncMono.set(nowMono)
                    scope.launch(Dispatchers.IO) {
                        try {
                            syncProgressiveMangaToLibrary()
                        } finally {
                            isLibrarySyncRunning.set(false)
                        }
                    }
                }
            }
            flushTaskChapterProgress(forcePersist = isTerminalInterrupt)
        }

        val scanChannel = Channel<Int>(Channel.UNLIMITED)
        val pageChannel = Channel<QueuedPageTask>(capacity = 4096)
        val dlStartMono = SystemClock.elapsedRealtime()

        fun maybeCloseChannels(watcher: Job? = null) {
            synchronized(closeLock) {
                if (inFlightChapters.isEmpty()) {
                    scanChannel.close()
                    pageChannel.close()
                    watcher?.cancel()
                }
            }
        }

        fun finishChapterInFlight(chIdx: Int, watcher: Job?) {
            synchronized(closeLock) {
                if (pendingResumeSet.remove(chIdx)) {
                    scanChannel.trySend(chIdx)
                } else {
                    inFlightChapters.remove(chIdx)
                    if (inFlightChapters.isEmpty()) {
                        scanChannel.close()
                        pageChannel.close()
                        watcher?.cancel()
                    }
                }
            }
        }

        suspend fun markChapterWorkUnitDone(chIdx: Int, expectedGen: Long, watcher: Job?) {
            val tracker = remainingPagesByChapter[chIdx] ?: return
            if (tracker.first != expectedGen) return
            if (chapterGenerations[chIdx]?.get() != expectedGen) return
            if (tracker.second.decrementAndGet() == 0) {
                remainingPagesByChapter.remove(chIdx, tracker)
                finalizeSingleChapter(chIdx)
                finishChapterInFlight(chIdx, watcher)
            }
        }

        try {
            // Queue chapters that aren't completed, cancelled, or paused
            val initialToProcess = chapterStatesMap.keys.sorted().filter { idx ->
                val st = chapterStatesMap[idx]?.status
                st != ChapterDownloadStatus.COMPLETED &&
                    st != ChapterDownloadStatus.CANCELLED &&
                    st != ChapterDownloadStatus.PAUSED
            }

            updateTask(taskId, forcePersist = true) {
                it.copy(
                    stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                    resumeFromStage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                    status = BackgroundTaskStatus.RUNNING,
                    statusDetail = "Iniciando ${initialToProcess.size} capítulo(s) (${scanConc}x detección · ${dlConc}x descarga)...",
                    mangaOutputRootPath = mangaRootDir.absolutePath,
                    createdMangaId = targetMangaId,
                    chapterStates = snapshotOrderedChapterStates()
                )
            }

            if (initialToProcess.isNotEmpty()) {
                coroutineScope {
                    var resumeWatcherJob: Job? = null
                    resumeWatcherJob = launch {
                        for (resumedIdx in resumeChannel) {
                            if (!isTokenActive(taskId)) break
                            val cur = chapterStatesMap[resumedIdx] ?: continue
                            if (cur.status == ChapterDownloadStatus.COMPLETED) continue
                            overrides[resumedIdx] = ChapterDownloadStatus.QUEUED
                            failedChaptersMap.remove(resumedIdx)
                            failedImagesByChapter.remove(resumedIdx)
                            chapterStatesMap[resumedIdx] = cur.copy(
                                status = ChapterDownloadStatus.QUEUED,
                                errorMessage = null,
                                failedCount = 0,
                                speedBytesPerSec = 0L,
                                images = cur.images.map { img -> if (img.completed) img else img.copy(error = null) }
                            )
                            synchronized(closeLock) {
                                if (inFlightChapters.add(resumedIdx)) {
                                    scanChannel.trySend(resumedIdx)
                                } else {
                                    pendingResumeSet.add(resumedIdx)
                                }
                            }
                        }
                    }

                    synchronized(closeLock) {
                        initialToProcess.forEach { idx ->
                            if (inFlightChapters.add(idx)) {
                                scanChannel.trySend(idx)
                            }
                        }
                    }
                    maybeCloseChannels(resumeWatcherJob)

                    val scanWorkers = (0 until scanConc).map {
                        launch(Dispatchers.IO) {
                            for (idx in scanChannel) {
                                ensureTaskRunningOrThrow(taskId)
                                if (isChapterPausedOrCancelled(idx)) {
                                    chapterStatesMap[idx]?.let { prev ->
                                        chapterStatesMap[idx] = applyOverrideToState(prev)
                                    }
                                    flushTaskChapterProgress(forcePersist = false)
                                    finishChapterInFlight(idx, resumeWatcherJob)
                                    continue
                                }

                                val chDir = chapterFolderFor(idx, chapterStatesMap[idx]?.folderPath)
                                val nowMs = System.currentTimeMillis()
                                val prevState = chapterStatesMap[idx] ?: ChapterTaskState(
                                    chapterIndex = idx,
                                    chapterNumber = idx + 1,
                                    title = "Capítulo ${idx + 1}",
                                    chapterUrl = task.links.getOrNull(idx)?.url ?: task.sourceUrl,
                                    folderPath = chDir.absolutePath
                                )

                                chapterStatesMap[idx] = prevState.copy(
                                    status = ChapterDownloadStatus.DETECTING_IMAGES,
                                    startedAtMs = prevState.startedAtMs ?: nowMs,
                                    errorMessage = null,
                                    folderPath = chDir.absolutePath
                                )

                                val preStaged = preSuppliedChapters?.getOrNull(idx)
                                val link = task.links.getOrNull(idx)

                                var stagedChapter: StagedWebChapter? = null
                                var failReason: String? = null

                                try {
                                    when {
                                        preStaged != null -> {
                                            stagedChapter = preStaged
                                        }
                                        scannedMap[idx] != null -> {
                                            stagedChapter = scannedMap[idx]!!.toDomain()
                                        }
                                        link?.isLocked == true -> {
                                            failReason = link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }
                                        }
                                        else -> {
                                            val pilotDeferred = livePilotFeeds[taskId]?.get(idx)
                                            var pilotChapter: StagedWebChapter? = null
                                            var pilotWasExplicitSkip = false
                                            if (pilotDeferred != null) {
                                                liveStepDetail.set("Piloto en vivo: abriendo Cap. ${idx + 1}/$totalChapters…")
                                                pilotChapter = pilotDeferred.await()
                                                ensureTaskRunningOrThrow(taskId)
                                                val skipReason = livePilotSkippedReasons[taskId]?.remove(idx)
                                                if (pilotChapter == null && !skipReason.isNullOrBlank()) {
                                                    pilotWasExplicitSkip = true
                                                    failReason = skipReason
                                                    failedChaptersMap[idx] = skipReason
                                                    maybeFlushCheckpointAsync()
                                                }
                                            }
                                            if (pilotChapter != null) {
                                                stagedChapter = pilotChapter.copy(chapterNumber = idx + 1)
                                                scannedMap[idx] = SerializedStagedMangaChapter.fromDomain(stagedChapter)
                                                maybeFlushCheckpointAsync()
                                            } else if (!pilotWasExplicitSkip) {
                                                val domainLink = DiscoveredChapterLink(
                                                    id = link?.canonicalUrl ?: "${task.sourceUrl}#$idx",
                                                    index = link?.index ?: (idx + 1),
                                                    title = prevState.title,
                                                    url = prevState.chapterUrl,
                                                    canonicalUrl = link?.canonicalUrl ?: prevState.chapterUrl,
                                                    discoveryOrder = link?.discoveryOrder ?: idx,
                                                    isLocked = false
                                                )
                                                liveStepDetail.set("Cap. ${idx + 1}/$totalChapters: Reconociendo imágenes (${prevState.title})…")
                                                val res = WebSeriesCrawler.extractSingleMangaChapterFast(
                                                    context = context,
                                                    chapterLink = domainLink,
                                                    adGuardEnabled = adGuardEnabled,
                                                    onStatus = { detail ->
                                                        liveStepDetail.set(detail)
                                                    }
                                                )
                                                ensureTaskRunningOrThrow(taskId)
                                                stagedChapter = res.stagedChapter?.copy(chapterNumber = idx + 1)
                                                if (stagedChapter != null && stagedChapter.images.isNotEmpty()) {
                                                    scannedMap[idx] = SerializedStagedMangaChapter.fromDomain(stagedChapter)
                                                    maybeFlushCheckpointAsync()
                                                } else {
                                                    failReason = res.skippedReason ?: "Sin imágenes descargables"
                                                    failedChaptersMap[idx] = failReason
                                                    maybeFlushCheckpointAsync()
                                                }
                                            }
                                        }
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    failReason = t.message?.takeIf { it.isNotBlank() } ?: "Error inesperado al detectar imágenes"
                                    failedChaptersMap[idx] = failReason
                                }

                                if (isChapterPausedOrCancelled(idx)) {
                                    chapterStatesMap[idx]?.let { prev ->
                                        chapterStatesMap[idx] = applyOverrideToState(prev)
                                    }
                                    flushTaskChapterProgress(forcePersist = false)
                                    finishChapterInFlight(idx, resumeWatcherJob)
                                    continue
                                }

                                val selectedImages = stagedChapter?.images?.filter { it.selected }.orEmpty()
                                if (stagedChapter == null || selectedImages.isEmpty()) {
                                    chapterStatesMap[idx] = (chapterStatesMap[idx] ?: prevState).copy(
                                        status = ChapterDownloadStatus.FAILED,
                                        errorMessage = failReason ?: "Sin imágenes detectadas",
                                        speedBytesPerSec = 0L,
                                        elapsedMs = (System.currentTimeMillis() - (prevState.startedAtMs ?: nowMs)).coerceAtLeast(0L)
                                    )
                                    flushTaskChapterProgress(forcePersist = false)
                                    finishChapterInFlight(idx, resumeWatcherJob)
                                    continue
                                }

                                // Reconcile images against already-saved files on disk (Imagen 001.<ext> etc.)
                                val existingByIdx = indexExistingChapterImages(chDir)
                                preIndexedChapterFiles[idx] = existingByIdx
                                val imageDetails = selectedImages.mapIndexed { imgIdx, img ->
                                    val diskFile = existingByIdx[imgIdx]
                                    if (diskFile != null) {
                                        val measuredBounds = runCatching {
                                            val headerBuf = ByteArray(minOf(diskFile.length(), 32_768L).toInt())
                                            diskFile.inputStream().use { inp ->
                                                var off = 0
                                                while (off < headerBuf.size) {
                                                    val r = inp.read(headerBuf, off, headerBuf.size - off)
                                                    if (r <= 0) break
                                                    off += r
                                                }
                                                WebMangaCreator.parseRasterHeaderDimensions(if (off == headerBuf.size) headerBuf else headerBuf.copyOf(off))
                                            }
                                        }.getOrNull() ?: runCatching {
                                            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                            android.graphics.BitmapFactory.decodeFile(diskFile.absolutePath, opts)
                                            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                                        }.getOrNull()
                                        val finalW = measuredBounds?.first ?: img.width
                                        val finalH = measuredBounds?.second ?: img.height
                                        val isWideStrip = finalW >= 440 && finalH >= 72
                                        val finalThumbWarn = finalW > 0 && finalH > 0 && !isWideStrip && (maxOf(finalW, finalH) < 480 || minOf(finalW, finalH) < 260)
                                        ChapterImageDownloadDetail(
                                            imageIndex = imgIdx,
                                            fileName = diskFile.name,
                                            localPath = diskFile.absolutePath,
                                            sourceUrl = img.highResUrl ?: img.url,
                                            byteSize = diskFile.length(),
                                            width = finalW,
                                            height = finalH,
                                            completed = true,
                                            isThumbnailWarning = finalThumbWarn
                                        )
                                    } else {
                                        ChapterImageDownloadDetail(
                                            imageIndex = imgIdx,
                                            fileName = String.format(Locale.US, "Imagen %03d", imgIdx + 1),
                                            sourceUrl = img.highResUrl ?: img.url
                                        )
                                    }
                                }

                                val pendingIndices = imageDetails.filter { !it.completed }.map { it.imageIndex }
                                val initialDone = imageDetails.count { it.completed }
                                val existingBytes = imageDetails.sumOf { it.byteSize }
                                chapterBytesDownloaded[idx]?.set(existingBytes)

                                chapterStatesMap[idx] = (chapterStatesMap[idx] ?: prevState).copy(
                                    title = stagedChapter.title.ifBlank { prevState.title },
                                    status = if (pendingIndices.isEmpty()) ChapterDownloadStatus.COMPLETED else ChapterDownloadStatus.DOWNLOADING,
                                    detectedCount = selectedImages.size,
                                    downloadedCount = initialDone,
                                    failedCount = 0,
                                    bytesDownloaded = existingBytes,
                                    images = imageDetails,
                                    folderPath = chDir.absolutePath,
                                    errorMessage = null
                                )

                                if (pendingIndices.isEmpty()) {
                                    finalizeSingleChapter(idx)
                                    finishChapterInFlight(idx, resumeWatcherJob)
                                } else {
                                    val gen = chapterGenerations.computeIfAbsent(idx) { AtomicLong(0L) }.incrementAndGet()
                                    // +1 producer guard ensures chapter cannot finalize mid-enqueue even if fast consumers finish earlier items
                                    remainingPagesByChapter[idx] = gen to AtomicInteger(pendingIndices.size + 1)
                                    flushTaskChapterProgress(forcePersist = false)
                                    try {
                                        for (imgIdx in pendingIndices) {
                                            ensureTaskRunningOrThrow(taskId)
                                            if (isChapterPausedOrCancelled(idx)) {
                                                markChapterWorkUnitDone(idx, gen, resumeWatcherJob)
                                                continue
                                            }
                                            pageChannel.send(
                                                QueuedPageTask(
                                                    chapterIdx = idx,
                                                    imageIdx = imgIdx,
                                                    generation = gen,
                                                    totalChapterImages = selectedImages.size,
                                                    referer = stagedChapter.pageUrl,
                                                    userAgent = stagedChapter.userAgent,
                                                    cookies = stagedChapter.cookies,
                                                    image = selectedImages[imgIdx]
                                                )
                                            )
                                        }
                                    } finally {
                                        if (isTokenActive(taskId)) {
                                            markChapterWorkUnitDone(idx, gen, resumeWatcherJob)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val consumerJobs = (0 until dlConc).map {
                        launch(Dispatchers.IO) {
                            for (item in pageChannel) {
                                try {
                                    ensureTaskRunningOrThrow(taskId)
                                    if (chapterGenerations[item.chapterIdx]?.get() != item.generation) {
                                        continue
                                    }
                                    if (isChapterPausedOrCancelled(item.chapterIdx)) {
                                        continue
                                    }

                                    val pageKey = "${item.chapterIdx}_${item.imageIdx}"
                                    val chState = chapterStatesMap[item.chapterIdx]
                                    val chDir = chapterFolderFor(item.chapterIdx, chState?.folderPath)
                                    val existingFile = downloadedPagesMap[pageKey]?.filePath?.let { File(it) }
                                        ?.takeIf { it.exists() && it.length() > 0L }
                                        ?: preIndexedChapterFiles[item.chapterIdx]?.get(item.imageIdx)?.takeIf { it.exists() && it.length() > 0L }
                                        ?: if (preIndexedChapterFiles[item.chapterIdx] == null) findExistingChapterImageFile(chDir, item.imageIdx) else null

                                    if (existingFile != null) {
                                        chapterStatesMap.compute(item.chapterIdx) { _, old ->
                                            val base = old ?: return@compute null
                                            val (updatedImgs, doneNow, failedNow) = updateChapterImageEntry(base, item.imageIdx) { det ->
                                                if (!det.completed) {
                                                    det.copy(
                                                        fileName = existingFile.name,
                                                        localPath = existingFile.absolutePath,
                                                        byteSize = existingFile.length(),
                                                        completed = true,
                                                        error = null
                                                    )
                                                } else det
                                            }
                                            base.copy(
                                                downloadedCount = doneNow,
                                                failedCount = failedNow,
                                                images = updatedImgs
                                            )
                                        }
                                        continue
                                    }

                                    val pageBaseFile = File(
                                        chDir,
                                        String.format(Locale.US, "Imagen %03d", item.imageIdx + 1)
                                    )
                                    val dedupeUrl = (item.image.highResUrl ?: item.image.url).trim()

                                    suspend fun safeDownloadImage(): WebMangaCreator.DiskStagedImageResult {
                                        val httpRes = runCatching {
                                            WebMangaCreator.downloadImageToDiskStaged(
                                                image = item.image,
                                                baseFileWithoutExt = pageBaseFile,
                                                referer = item.referer,
                                                userAgent = item.userAgent,
                                                cookies = item.cookies,
                                                isCancelledOrPaused = { !isTokenActive(taskId) || isChapterPausedOrCancelled(item.chapterIdx) },
                                                context = context,
                                                optimizePreset = autoOptimizePreset
                                            )
                                        }.getOrElse { err ->
                                            if (err is CancellationException) throw err
                                            WebMangaCreator.DiskStagedImageResult(
                                                error = err.message?.takeIf { it.isNotBlank() } ?: "Error de escritura o red"
                                            )
                                        }
                                        val hasExistingFile = httpRes.file != null && httpRes.file.exists() && httpRes.file.length() > 0L
                                        if (hasExistingFile && (!httpRes.isThumbnailWarning || item.image.viewerPageUrl.isNullOrBlank())) {
                                            return httpRes
                                        }

                                        if (!item.image.viewerPageUrl.isNullOrBlank() &&
                                            !item.image.isCanvasDataUri &&
                                            !isChapterPausedOrCancelled(item.chapterIdx) &&
                                            isTokenActive(taskId)
                                        ) {
                                            val viewerUrl = item.image.viewerPageUrl.trim()
                                            val resolvedViewer = webViewFallbackSem.withPermit {
                                                if (isChapterPausedOrCancelled(item.chapterIdx) || !isTokenActive(taskId)) {
                                                    null
                                                } else {
                                                    runCatching {
                                                        WebSeriesCrawler.resolveViewerPageViaHiddenWebViewCoalesced(
                                                            context = context,
                                                            viewerUrl = viewerUrl,
                                                            pageReferer = item.referer,
                                                            adGuardEnabled = adGuardEnabled,
                                                            timeoutMs = 22_000L
                                                        )
                                                    }.getOrNull()
                                                }
                                            }
                                            if (resolvedViewer != null && resolvedViewer.imageUrl.isNotBlank()) {
                                                val upgradedImg = item.image.copy(
                                                    url = resolvedViewer.imageUrl,
                                                    highResUrl = resolvedViewer.imageUrl,
                                                    candidateUrls = (listOf(resolvedViewer.imageUrl) + resolvedViewer.candidates + item.image.candidateUrls).distinct(),
                                                    viewerPageUrl = null
                                                )
                                                val upgradeBaseFile = if (hasExistingFile) {
                                                    File(pageBaseFile.parentFile, "${pageBaseFile.name}_wvorig")
                                                } else {
                                                    pageBaseFile
                                                }
                                                var upgradedRes = runCatching {
                                                    WebMangaCreator.downloadImageToDiskStaged(
                                                        image = upgradedImg,
                                                        baseFileWithoutExt = upgradeBaseFile,
                                                        referer = viewerUrl,
                                                        userAgent = item.userAgent,
                                                        cookies = resolvedViewer.cookies.ifBlank { item.cookies },
                                                        isCancelledOrPaused = { !isTokenActive(taskId) || isChapterPausedOrCancelled(item.chapterIdx) },
                                                        context = context,
                                                        optimizePreset = autoOptimizePreset
                                                    )
                                                }.getOrElse { err ->
                                                    if (err is CancellationException) throw err
                                                    WebMangaCreator.DiskStagedImageResult(error = err.message)
                                                }
                                                if (upgradedRes.file == null && !isChapterPausedOrCancelled(item.chapterIdx) && isTokenActive(taskId)) {
                                                    val viewerCands = (listOf(resolvedViewer.imageUrl) + resolvedViewer.candidates)
                                                        .distinct()
                                                        .filter { !it.startsWith("data:", ignoreCase = true) }
                                                        .take(3)
                                                    val fetched = if (viewerCands.isNotEmpty()) {
                                                        webViewFallbackSem.withPermit {
                                                            if (isChapterPausedOrCancelled(item.chapterIdx) || !isTokenActive(taskId)) {
                                                                null
                                                            } else {
                                                                runCatching {
                                                                    WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                                                                        context = context,
                                                                        candidateUrls = viewerCands,
                                                                        pageReferer = item.referer.trim().ifBlank { viewerUrl },
                                                                        adGuardEnabled = adGuardEnabled
                                                                    )
                                                                }.getOrNull()
                                                            }
                                                        }
                                                    } else null
                                                    if (fetched != null) {
                                                        val saved = runCatching {
                                                            WebMangaCreator.saveRawImageBytesToDiskStaged(
                                                                bytes = fetched.bytes,
                                                                contentType = fetched.mimeType,
                                                                urlUsed = viewerCands.first(),
                                                                baseFileWithoutExt = upgradeBaseFile,
                                                                isCancelledOrPaused = { !isTokenActive(taskId) || isChapterPausedOrCancelled(item.chapterIdx) },
                                                                optimizePreset = autoOptimizePreset
                                                            )
                                                        }.getOrNull()
                                                        if (saved?.file != null && saved.file.exists() && saved.file.length() > 0L) {
                                                            upgradedRes = saved
                                                        }
                                                    }
                                                }
                                                val upFile = upgradedRes.file
                                                if (upFile != null && upFile.exists() && upFile.length() > 0L) {
                                                    val oldArea = if (hasExistingFile) httpRes.width.toLong() * httpRes.height.toLong() else -1L
                                                    val newArea = upgradedRes.width.toLong() * upgradedRes.height.toLong()
                                                    if (!hasExistingFile || newArea > oldArea) {
                                                        val finalTarget = if (hasExistingFile) {
                                                            File(pageBaseFile.parentFile, "${pageBaseFile.name}.${upgradedRes.ext}")
                                                        } else {
                                                            upFile
                                                        }
                                                        if (hasExistingFile) {
                                                            httpRes.file?.let { oldF ->
                                                                if (oldF.absolutePath != finalTarget.absolutePath) {
                                                                    runCatching { oldF.delete() }
                                                                }
                                                            }
                                                            if (upFile.absolutePath != finalTarget.absolutePath) {
                                                                runCatching {
                                                                    if (finalTarget.exists()) finalTarget.delete()
                                                                    if (!upFile.renameTo(finalTarget)) {
                                                                        upFile.copyTo(finalTarget, overwrite = true)
                                                                        upFile.delete()
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        return upgradedRes.copy(file = finalTarget)
                                                    } else {
                                                        runCatching { upFile.delete() }
                                                    }
                                                }
                                            }
                                        }

                                        if (hasExistingFile) {
                                            return httpRes
                                        }

                                        val errLower = httpRes.error?.lowercase().orEmpty()
                                        val shouldTryWebViewFallback = !item.image.isCanvasDataUri && (
                                            errLower.contains("403") ||
                                                errLower.contains("401") ||
                                                errLower.contains("429") ||
                                                errLower.contains("503") ||
                                                errLower.contains("html") ||
                                                errLower.contains("blob") ||
                                                errLower.contains("sin respuesta") ||
                                                errLower.contains("denegado") ||
                                                errLower.contains("cloudflare")
                                            )
                                        if (shouldTryWebViewFallback && !isChapterPausedOrCancelled(item.chapterIdx) && isTokenActive(taskId)) {
                                            val fallbackCandidates = (listOfNotNull(
                                                item.image.highResUrl?.trim()?.takeIf { it.isNotBlank() },
                                                item.image.url.trim().takeIf { it.isNotBlank() }
                                            ) + item.image.candidateUrls.map { it.trim() }.filter { it.isNotBlank() })
                                                .distinct()
                                                .filter { !it.startsWith("data:", ignoreCase = true) }
                                                .take(3)
                                            val webViewReferer = item.referer.trim().ifBlank {
                                                item.image.viewerPageUrl?.trim().orEmpty()
                                            }
                                            val fetched = if (fallbackCandidates.isNotEmpty()) {
                                                webViewFallbackSem.withPermit {
                                                    if (isChapterPausedOrCancelled(item.chapterIdx) || !isTokenActive(taskId)) {
                                                        null
                                                    } else {
                                                        runCatching {
                                                            WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                                                                context = context,
                                                                candidateUrls = fallbackCandidates,
                                                                pageReferer = webViewReferer,
                                                                adGuardEnabled = adGuardEnabled
                                                            )
                                                        }.getOrNull()
                                                    }
                                                }
                                            } else null
                                            if (fetched != null) {
                                                val saved = runCatching {
                                                    WebMangaCreator.saveRawImageBytesToDiskStaged(
                                                        bytes = fetched.bytes,
                                                        contentType = fetched.mimeType,
                                                        urlUsed = fallbackCandidates.first(),
                                                        baseFileWithoutExt = pageBaseFile,
                                                        isCancelledOrPaused = { !isTokenActive(taskId) || isChapterPausedOrCancelled(item.chapterIdx) },
                                                        optimizePreset = autoOptimizePreset
                                                    )
                                                }.getOrNull()
                                                if (saved?.file != null && saved.file.exists() && saved.file.length() > 0L) {
                                                    return saved
                                                }
                                            }
                                        }
                                        return httpRes
                                    }

                                    val outcome: WebMangaCreator.DiskStagedImageResult = if (dedupeUrl.isNotBlank() && !item.image.isCanvasDataUri) {
                                        val newDeferred = CompletableDeferred<WebMangaCreator.DiskStagedImageResult>()
                                        val prev = inFlightByUrl.putIfAbsent(dedupeUrl, newDeferred)
                                        if (prev != null) {
                                            val firstRes = runCatching { prev.await() }.getOrNull()
                                            val firstFile = firstRes?.file
                                            val copied = if (firstFile != null && firstFile.exists() && firstFile.length() > 0L) {
                                                val copyDest = File(chDir, "${pageBaseFile.name}.${firstRes.ext}")
                                                runCatching {
                                                    firstFile.copyTo(copyDest, overwrite = true)
                                                    firstRes.copy(file = copyDest)
                                                }.getOrNull()
                                            } else null
                                            copied ?: safeDownloadImage()
                                        } else {
                                            try {
                                                val dl = safeDownloadImage()
                                                newDeferred.complete(dl)
                                                dl
                                            } catch (t: Throwable) {
                                                val errResult = WebMangaCreator.DiskStagedImageResult(
                                                    error = t.message ?: "Error al descargar imagen"
                                                )
                                                newDeferred.complete(errResult)
                                                if (t is CancellationException) throw t
                                                errResult
                                            } finally {
                                                inFlightByUrl.remove(dedupeUrl, newDeferred)
                                            }
                                        }
                                    } else {
                                        safeDownloadImage()
                                    }

                                    ensureTaskRunningOrThrow(taskId)

                                    val savedFile = outcome.file
                                    if (savedFile != null && savedFile.exists() && savedFile.length() > 0L) {
                                        if (outcome.crc32 >= 0L) {
                                            fileCrc32Map[savedFile.absolutePath] = outcome.crc32
                                        }
                                        downloadedPagesMap[pageKey] = SerializedDownloadedMangaPage(
                                            chapterIdx = item.chapterIdx,
                                            imageIdx = item.imageIdx,
                                            imageId = item.image.id,
                                            filePath = savedFile.absolutePath,
                                            ext = outcome.ext,
                                            urlUsed = outcome.urlUsed,
                                            width = outcome.width,
                                            height = outcome.height,
                                            byteSize = outcome.byteSize,
                                            isThumbnailWarning = outcome.isThumbnailWarning,
                                            candidatesTested = outcome.candidatesTested
                                        )
                                        downloadedBytes.addAndGet(outcome.byteSize)
                                        val chTotalBytes = chapterBytesDownloaded
                                            .computeIfAbsent(item.chapterIdx) { AtomicLong(0L) }
                                            .addAndGet(outcome.byteSize)
                                        val nowMono = SystemClock.elapsedRealtime()
                                        val prevTracker = chapterSpeedTrackers[item.chapterIdx]
                                        val chSpeed = if (prevTracker == null) {
                                            chapterSpeedTrackers[item.chapterIdx] = nowMono to chTotalBytes
                                            0L
                                        } else {
                                            val dt = (nowMono - prevTracker.first).coerceAtLeast(1L)
                                            val db = (chTotalBytes - prevTracker.second).coerceAtLeast(0L)
                                            if (dt >= 350L) {
                                                chapterSpeedTrackers[item.chapterIdx] = nowMono to chTotalBytes
                                                ((db * 1000L) / dt).coerceAtLeast(0L)
                                            } else {
                                                chapterStatesMap[item.chapterIdx]?.speedBytesPerSec ?: 0L
                                            }
                                        }

                                        chapterStatesMap.compute(item.chapterIdx) { _, old ->
                                            val base = old ?: return@compute null
                                            val (updatedImgs, doneNow, failedNow) = updateChapterImageEntry(base, item.imageIdx) { det ->
                                                det.copy(
                                                    fileName = savedFile.name,
                                                    localPath = savedFile.absolutePath,
                                                    byteSize = outcome.byteSize,
                                                    width = outcome.width,
                                                    height = outcome.height,
                                                    completed = true,
                                                    error = null,
                                                    isThumbnailWarning = outcome.isThumbnailWarning
                                                )
                                            }
                                            val now = System.currentTimeMillis()
                                            val curBase = applyOverrideToState(base)
                                            liveStepDetail.set("Descargando página $doneNow/${base.detectedCount} (Cap. ${item.chapterIdx + 1})…")
                                            curBase.copy(
                                                status = if (isChapterPausedOrCancelled(item.chapterIdx)) curBase.status else ChapterDownloadStatus.DOWNLOADING,
                                                downloadedCount = doneNow,
                                                failedCount = failedNow,
                                                bytesDownloaded = chTotalBytes,
                                                speedBytesPerSec = if (isChapterPausedOrCancelled(item.chapterIdx)) 0L else chSpeed,
                                                elapsedMs = base.startedAtMs?.let { (now - it).coerceAtLeast(base.elapsedMs) } ?: base.elapsedMs,
                                                images = updatedImgs
                                            )
                                        }
                                    } else if (!isChapterPausedOrCancelled(item.chapterIdx)) {
                                        val errReason = outcome.error ?: "Error al descargar imagen"
                                        failedImagesByChapter
                                            .computeIfAbsent(item.chapterIdx) { ConcurrentHashMap() }[item.imageIdx] =
                                            item.image.copy(lastError = errReason)

                                        chapterStatesMap.compute(item.chapterIdx) { _, old ->
                                            val base = old ?: return@compute null
                                            val (updatedImgs, doneNow, failedNow) = updateChapterImageEntry(base, item.imageIdx) { det ->
                                                det.copy(completed = false, error = errReason)
                                            }
                                            base.copy(
                                                downloadedCount = doneNow,
                                                failedCount = failedNow,
                                                images = updatedImgs
                                            )
                                        }
                                    }

                                    val nowMono = SystemClock.elapsedRealtime()
                                    val lastUi = lastProgressUiMs.get()
                                    if (nowMono - lastUi >= 650L && lastProgressUiMs.compareAndSet(lastUi, nowMono)) {
                                        flushTaskChapterProgress(forcePersist = false)
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    if (!isChapterPausedOrCancelled(item.chapterIdx)) {
                                        val errReason = t.message?.takeIf { it.isNotBlank() } ?: "Error al procesar imagen"
                                        chapterStatesMap.compute(item.chapterIdx) { _, old ->
                                            val base = old ?: return@compute null
                                            val (updatedImgs, doneNow, failedNow) = updateChapterImageEntry(base, item.imageIdx) { det ->
                                                det.copy(completed = false, error = errReason)
                                            }
                                            base.copy(
                                                downloadedCount = doneNow,
                                                failedCount = failedNow,
                                                images = updatedImgs
                                            )
                                        }
                                    }
                                } finally {
                                    if (isTokenActive(taskId)) {
                                        markChapterWorkUnitDone(item.chapterIdx, item.generation, resumeWatcherJob)
                                    }
                                }
                            }
                        }
                    }

                    scanWorkers.forEach { it.join() }
                    consumerJobs.forEach { it.join() }
                    resumeWatcherJob?.cancel()
                }
            }

            ensureTaskRunningOrThrow(taskId)
            finalizingTaskIds.add(taskId)
            stageTimers[BackgroundTaskStage.DOWNLOADING_CONTENT.name] = SystemClock.elapsedRealtime() - dlStartMono

            val finalStates = snapshotOrderedChapterStates()
            val pausedCount = finalStates.count { it.status == ChapterDownloadStatus.PAUSED }
            val completedCount = finalStates.count { it.status == ChapterDownloadStatus.COMPLETED }
            val failedCount = finalStates.count { it.status == ChapterDownloadStatus.FAILED }
            if (pausedCount > 0 || failedCount > 0) {
                flushCheckpointNow()
            }
            val anySavedImages = finalStates.any { it.downloadedCount > 0 } || hasAnyImageFileInDir(mangaRootDir)

            if (!anySavedImages && pausedCount == 0) {
                val firstErr = finalStates.firstNotNullOfOrNull { it.errorMessage }
                    ?: "No se pudo descargar ninguna imagen en los capítulos seleccionados."
                throw IllegalStateException(firstErr)
            }

            val savedItem = if (anySavedImages) {
                val valStart = SystemClock.elapsedRealtime()
                if (pausedCount == 0 && completedCount > 0) {
                    val buildStart = SystemClock.elapsedRealtime()
                    val chapterSpecs = finalStates.mapNotNull { chState ->
                        val chDir = chapterFolderFor(chState.chapterIndex, chState.folderPath)
                        val diskFiles = FileParserService.collectOrderedFolderImages(chDir)
                        if (diskFiles.isEmpty()) return@mapNotNull null
                        val recordedByPath = if (chState.images.isNotEmpty()) {
                            chState.images.associateBy { it.localPath }
                        } else emptyMap()
                        val pageSpecs = diskFiles.mapIndexed { pageIdx, imgFile ->
                            val absPath = imgFile.absolutePath
                            val recorded = recordedByPath[absPath] ?: chState.images.getOrNull(pageIdx)
                            val fileLen = recorded?.byteSize?.takeIf { it > 0L } ?: imgFile.length()
                            WebMangaCreator.DiskCbzPageSpec(
                                id = "${targetMangaId}_c${chState.chapterNumber}_p$pageIdx",
                                imageFile = imgFile,
                                ext = imgFile.extension.ifBlank { "jpg" },
                                urlUsed = recorded?.sourceUrl ?: chState.chapterUrl,
                                width = recorded?.width ?: 0,
                                height = recorded?.height ?: 0,
                                byteSize = fileLen,
                                isThumbnailWarning = recorded?.isThumbnailWarning ?: false,
                                candidatesTested = 1,
                                precomputedCrc32 = fileCrc32Map[absPath] ?: -1L
                            )
                        }
                        WebMangaCreator.DiskCbzChapterSpec(
                            chapterNumber = chState.chapterNumber,
                            title = chState.title,
                            pages = pageSpecs
                        )
                    }

                    if (chapterSpecs.isNotEmpty()) {
                        val totalExpectedImgs = finalStates.sumOf { it.detectedCount }.coerceAtLeast(chapterSpecs.sumOf { it.pages.size })
                        updateStage(
                            taskId = taskId,
                            stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                            detail = "Unificando ${chapterSpecs.size} capítulo(s) en un solo archivo .CBZ...",
                            completed = finalStates.sumOf { it.downloadedCount },
                            total = totalExpectedImgs.coerceAtLeast(1),
                            stageDurations = stageTimers,
                            forcePersist = true
                        )
                        val failedList = failedImagesByChapter.values.flatMap { it.values }
                        val cbzResult = WebMangaCreator.packageDiskImagesToCbzAtomically(
                            context = context,
                            title = task.title,
                            author = task.author,
                            readingDirection = task.readingDirection,
                            seriesId = task.seriesId,
                            sourceUrl = task.sourceUrl,
                            chapterSpecs = chapterSpecs,
                            failedImages = failedList,
                            requestedCount = totalExpectedImgs,
                            onProgress = { packed, totalPacked ->
                                scope.launch(Dispatchers.IO) {
                                    updateStage(
                                        taskId = taskId,
                                        stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                                        detail = "Empaquetando .CBZ: $packed/$totalPacked págs...",
                                        completed = packed,
                                        total = totalPacked.coerceAtLeast(1),
                                        stageDurations = stageTimers,
                                        forcePersist = false
                                    )
                                }
                            },
                            isCancelledOrPaused = { !isTokenActive(taskId) }
                        )
                        stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

                        val builtCbz = cbzResult.manga
                        if (builtCbz != null) {
                            updateStage(
                                taskId = taskId,
                                stage = BackgroundTaskStage.VALIDATING_FINAL,
                                detail = "Validando archivo completo (${builtCbz.chapters.size} cap., ${builtCbz.pageCount} págs.)...",
                                completed = builtCbz.pageCount,
                                total = builtCbz.pageCount,
                                stageDurations = stageTimers,
                                forcePersist = false
                            )
                            val baseExisting = existingManga ?: repository.mangasFlow.firstOrNull()?.firstOrNull { it.id == targetMangaId }
                            val unifiedItem = (baseExisting ?: builtCbz).copy(
                                id = targetMangaId,
                                title = task.title,
                                originalFilename = builtCbz.originalFilename,
                                author = builtCbz.author,
                                description = builtCbz.description,
                                format = SupportedFormat.CBZ,
                                storageType = StorageType.INTERNAL,
                                internalFilePath = builtCbz.internalFilePath,
                                coverPath = builtCbz.coverPath.ifBlank { baseExisting?.coverPath.orEmpty() },
                                pageCount = builtCbz.pageCount,
                                fileSize = builtCbz.fileSize,
                                readingDirection = task.readingDirection,
                                seriesId = task.seriesId ?: baseExisting?.seriesId,
                                chapters = builtCbz.chapters.map { ch -> ch.copy(mangaId = targetMangaId) },
                                lastReadDate = baseExisting?.lastReadDate ?: System.currentTimeMillis()
                            )
                            val builtFile = unifiedItem.internalFilePath?.let(::File)
                            val validPages = if (builtFile != null && builtFile.exists() && builtFile.length() > 0L && unifiedItem.pageCount > 0) {
                                unifiedItem.pageCount
                            } else 0
                            if (validPages > 0) {
                                repository.saveManga(unifiedItem)
                                task.seriesId?.let { sid -> repository.addTomeToSeries(sid, unifiedItem.id) }
                                recordOfflineStatusFromChapterStates(unifiedItem.id, unifiedItem.pageCount, finalStates)
                                if (failedCount == 0) {
                                    deleteDirectoryAsyncBestEffort(mangaRootDir)
                                } else {
                                    // Completed chapters are already safely packed inside unifiedItem (.cbz);
                                    // remove their staging folders immediately so disk usage doesn't double.
                                    finalStates.filter { it.status == ChapterDownloadStatus.COMPLETED }.forEach { doneCh ->
                                        runCatching {
                                            val doneDir = chapterFolderFor(doneCh.chapterIndex, doneCh.folderPath)
                                            if (doneDir.exists() && doneDir.parentFile?.absolutePath == mangaRootDir.absolutePath) {
                                                deleteDirectoryAsyncBestEffort(doneDir)
                                            }
                                        }
                                    }
                                }
                                onRefreshStats()
                                stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart
                                unifiedItem
                            } else {
                                syncProgressiveMangaToLibrary()
                            }
                        } else {
                            syncProgressiveMangaToLibrary()
                        }
                    } else {
                        syncProgressiveMangaToLibrary()
                    }
                } else {
                    val syncedFolderItem = syncProgressiveMangaToLibrary()
                    updateStage(
                        taskId = taskId,
                        stage = BackgroundTaskStage.VALIDATING_FINAL,
                        detail = "Validando capítulos en ${mangaRootDir.name}...",
                        completed = finalStates.sumOf { it.downloadedCount },
                        total = finalStates.sumOf { it.detectedCount }.coerceAtLeast(1),
                        stageDurations = stageTimers,
                        forcePersist = false
                    )
                    if (syncedFolderItem != null && syncedFolderItem.pageCount <= 0) {
                        val session = runCatching { FileParserService.openReaderSession(context, syncedFolderItem) }.getOrNull()
                        runCatching { session?.close() }
                    }
                    stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart
                    syncedFolderItem
                }
            } else null

            stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono
            val totalImgs = finalStates.sumOf { it.detectedCount }.coerceAtLeast(finalStates.size)
            val doneImgs = finalStates.sumOf { it.downloadedCount }

            val finalTaskStatus = when {
                pausedCount > 0 -> BackgroundTaskStatus.PAUSED
                failedCount > 0 && completedCount == 0 -> BackgroundTaskStatus.FAILED
                else -> BackgroundTaskStatus.COMPLETED
            }
            val finalDetail = when {
                pausedCount > 0 -> "$completedCount/$totalChapters cap. completos · $pausedCount pausado(s)"
                failedCount > 0 && completedCount == 0 -> "Fallaron $failedCount/$totalChapters capítulos"
                failedCount > 0 -> "Parcial: $completedCount/$totalChapters cap. ($failedCount con error)"
                else -> "Archivo completo listo ($completedCount/$totalChapters cap., ${savedItem?.pageCount ?: doneImgs} págs.)"
            }

            val persistedStates = if (finalTaskStatus == BackgroundTaskStatus.COMPLETED && failedCount == 0 && savedItem != null) {
                finalStates.map { it.copy(images = emptyList()) }
            } else {
                finalStates
            }

            updateTask(taskId, forcePersist = true) {
                it.copy(
                    stage = if (finalTaskStatus == BackgroundTaskStatus.COMPLETED) BackgroundTaskStage.SAVING_OFFLINE else BackgroundTaskStage.DOWNLOADING_CONTENT,
                    resumeFromStage = if (finalTaskStatus == BackgroundTaskStatus.COMPLETED) BackgroundTaskStage.SAVING_OFFLINE else BackgroundTaskStage.DOWNLOADING_CONTENT,
                    status = finalTaskStatus,
                    statusDetail = finalDetail,
                    completedUnits = doneImgs,
                    totalUnits = totalImgs,
                    failedUnits = failedCount,
                    currentSpeedBytesPerSec = 0L,
                    createdMangaId = savedItem?.id ?: it.createdMangaId,
                    mangaOutputRootPath = mangaRootDir.absolutePath,
                    chapterStates = persistedStates,
                    completedAtMs = if (finalTaskStatus == BackgroundTaskStatus.COMPLETED) System.currentTimeMillis() else null,
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                    stageDurationsMs = stageTimers.toMap()
                )
            }
            if (finalTaskStatus == BackgroundTaskStatus.COMPLETED && failedCount == 0 && savedItem != null) {
                deleteCheckpoint(taskId)
            }

            if (finalTaskStatus == BackgroundTaskStatus.COMPLETED) {
                KuroDiagnostics.record(
                    operation = "manga_pipeline_complete",
                    stage = "GUARDADO",
                    message = "\"${task.title}\" listo en archivo único ($completedCount/$totalChapters cap., $doneImgs págs.)",
                    durationMs = stageTimers["TOTAL"]
                )
                onNotifyMessage("Manga completo guardado ($completedCount cap., $doneImgs págs.): \"${task.title}\"")
            } else if (pausedCount > 0) {
                onNotifyMessage("Manga en pausa parcial: \"$completedCount/$totalChapters\" cap. completados.")
            } else {
                onNotifyMessage("Descarga con errores en \"${task.title}\": $failedCount cap. fallidos.")
            }
        } finally {
            livePilotFeeds.remove(taskId)?.values?.forEach { if (!it.isCompleted) it.complete(null) }
            livePilotSkippedReasons.remove(taskId)
            finalizingTaskIds.remove(taskId)
            activeChapterResumes.remove(taskId)
            resumeChannel.close()
            pendingChapterRestarts.remove(taskId)?.let { (adGuard, lookup) ->
                val latest = _tasks.value.firstOrNull { it.id == taskId }
                if (latest != null &&
                    latest.status != BackgroundTaskStatus.RUNNING &&
                    latest.status != BackgroundTaskStatus.QUEUED &&
                    latest.chapterStates.any { it.status == ChapterDownloadStatus.QUEUED }
                ) {
                    resumeOrRetryTask(taskId, adGuard, unpauseAllPausedChapters = false, existingMangaLookup = lookup)
                }
            }
        }
    }

    private suspend fun executeDocumentTranslationPipeline(
        taskId: String,
        task: BackgroundBookTask,
        initialCheckpoint: TaskCheckpointPayload,
        stageTimers: MutableMap<String, Long>,
        activeCount: Int,
        pipelineStartMono: Long
    ) {
        var checkpoint = initialCheckpoint
        val inputPath = task.docInputPath
            ?: throw IllegalStateException("No se encontró el documento de origen para traducir.")
        val inputFile = File(inputPath)
        if (!inputFile.exists() || inputFile.length() == 0L) {
            throw IllegalStateException("El archivo de origen ya no existe o está vacío.")
        }
        val isPdf = task.docFormat.equals("pdf", ignoreCase = true) || inputFile.extension.equals("pdf", ignoreCase = true)
        val targetLang = task.translateTargetLang?.takeIf { it.isNotBlank() } ?: "es"
        val outTitle = task.docOutputName?.takeIf { it.isNotBlank() } ?: task.title
        val provider = DocumentTranslationProvider.fromId(task.translationProviderId)
        val appSettings = runCatching { SettingsDataStore(context).settingsFlow.firstOrNull() }.getOrNull()
        val adGuardEnabled = appSettings?.adGuardDnsEnabled ?: true

        val translationsDir = File(context.filesDir, "kuro_translations").apply { mkdirs() }
        val cleanOutputName = sanitizeFolderSegment(outTitle, "Documento_traducido")
        val cleanExt = if (isPdf) "pdf" else "epub"
        val cleanOutFile = File(translationsDir, "$cleanOutputName.$cleanExt")

        suspend fun updateDocStage(
            docStage: DocumentTranslationStage,
            bgStage: BackgroundTaskStage,
            detail: String,
            completed: Int,
            total: Int,
            forcePersist: Boolean = false
        ) {
            if (!isTokenActive(taskId)) return
            updateTask(taskId, forcePersist = forcePersist) { current ->
                if (!isTokenActive(taskId) ||
                    current.status == BackgroundTaskStatus.PAUSED ||
                    current.status == BackgroundTaskStatus.CANCELLED ||
                    current.status == BackgroundTaskStatus.COMPLETED
                ) {
                    return@updateTask current
                }
                current.copy(
                    stage = bgStage,
                    resumeFromStage = if (bgStage.stepIndex > current.resumeFromStage.stepIndex) bgStage else current.resumeFromStage,
                    translationStage = docStage,
                    status = BackgroundTaskStatus.RUNNING,
                    statusDetail = detail,
                    completedUnits = completed,
                    totalUnits = total.coerceAtLeast(1),
                    translationErrorStage = null,
                    updatedAtMs = System.currentTimeMillis(),
                    elapsedMs = (System.currentTimeMillis() - current.startedAtMs).coerceAtLeast(0L),
                    stageDurationsMs = stageTimers.toMap()
                )
            }
        }

        fun copyFileToSafTreeIfConfigured(src: File, treeUriStr: String?, mimeType: String): Boolean {
            if (treeUriStr.isNullOrBlank()) return false
            val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: return false
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return false
            val existingDoc = rootDoc.findFile(src.name)
            val targetDoc = existingDoc ?: rootDoc.createFile(mimeType, src.name) ?: return false
            context.contentResolver.openOutputStream(targetDoc.uri, "wt")?.use { out ->
                src.inputStream().use { inp -> inp.copyTo(out) }
            } ?: return false
            return true
        }

        try {
            val sourceMeta = task.existingMangaId?.let { eid ->
                repository.mangasFlow.firstOrNull()?.firstOrNull { it.id == eid }
            }
            val canReuseExistingOutput = task.translationCanRetryDeliveryOnly &&
                cleanOutFile.exists() && cleanOutFile.length() > 128L

            if (isPdf) {
                var pageCount: Int
                var engineLabel = provider.labelEs

                if (!canReuseExistingOutput) {
                    val s1Start = SystemClock.elapsedRealtime()
                    updateDocStage(
                        docStage = DocumentTranslationStage.PREPARING,
                        bgStage = BackgroundTaskStage.ANALYZING_SOURCE,
                        detail = "Preparando PDF para ${provider.labelEs}...",
                        completed = 0,
                        total = 1,
                        forcePersist = true
                    )
                    ensureTaskRunningOrThrow(taskId)
                    stageTimers[BackgroundTaskStage.ANALYZING_SOURCE.name] = SystemClock.elapsedRealtime() - s1Start

                    val transStart = SystemClock.elapsedRealtime()
                    updateDocStage(
                        docStage = DocumentTranslationStage.SENDING,
                        bgStage = BackgroundTaskStage.TRANSLATING,
                        detail = "Conectando invisiblemente con ${provider.labelEs} (${targetLang.uppercase(Locale.ROOT)})...",
                        completed = 0,
                        total = 1,
                        forcePersist = true
                    )
                    val pdfResult = DocumentWebTranslatorEngine.translatePdfInvisible(
                        context = context,
                        sourcePdf = inputFile,
                        outputTitle = outTitle,
                        author = task.author,
                        sourceLang = task.sourceLang,
                        targetLang = targetLang,
                        provider = provider,
                        adGuardEnabled = adGuardEnabled,
                        isCancelledOrPaused = { !isTokenActive(taskId) },
                        onStatus = { msg, done, tot ->
                            if (isTokenActive(taskId)) {
                                scope.launch {
                                    updateDocStage(
                                        docStage = DocumentTranslationStage.TRANSLATING,
                                        bgStage = BackgroundTaskStage.TRANSLATING,
                                        detail = msg,
                                        completed = done,
                                        total = tot.coerceAtLeast(1)
                                    )
                                }
                            }
                        }
                    )
                    ensureTaskRunningOrThrow(taskId)
                    stageTimers[BackgroundTaskStage.TRANSLATING.name] = SystemClock.elapsedRealtime() - transStart

                    val recvStart = SystemClock.elapsedRealtime()
                    updateDocStage(
                        docStage = DocumentTranslationStage.RECEIVING,
                        bgStage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                        detail = "Descargando PDF traducido en Kuro...",
                        completed = pdfResult.pageCount,
                        total = pdfResult.pageCount,
                        forcePersist = true
                    )
                    if (pdfResult.pdfFile.absolutePath != cleanOutFile.absolutePath) {
                        pdfResult.pdfFile.copyTo(cleanOutFile, overwrite = true)
                    }
                    pageCount = pdfResult.pageCount
                    engineLabel = pdfResult.engineUsedLabel
                    stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - recvStart
                } else {
                    pageCount = PdfDocumentBuilder.validateAndCountPdfPages(cleanOutFile)
                }

                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        translationOutputPath = cleanOutFile.absolutePath,
                        translationCanRetryDeliveryOnly = true
                    )
                }

                val valStart = SystemClock.elapsedRealtime()
                updateDocStage(
                    docStage = DocumentTranslationStage.VALIDATING,
                    bgStage = BackgroundTaskStage.VALIDATING_FINAL,
                    detail = "Validando PDF descargado...",
                    completed = pageCount.coerceAtLeast(1),
                    total = pageCount.coerceAtLeast(1),
                    forcePersist = true
                )
                val validPages = PdfDocumentBuilder.validateAndCountPdfPages(cleanOutFile)
                if (validPages <= 0) {
                    throw IllegalStateException("El PDF descargado no superó la validación de integridad.")
                }
                pageCount = validPages
                stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

                copyFileToSafTreeIfConfigured(cleanOutFile, task.translationExportTreeUri, "application/pdf")

                var importedId: String? = null
                if (task.translationAutoImport) {
                    updateDocStage(
                        docStage = DocumentTranslationStage.IMPORTING,
                        bgStage = BackgroundTaskStage.SAVING_OFFLINE,
                        detail = "Importando PDF traducido a Biblioteca Kuro...",
                        completed = pageCount,
                        total = pageCount,
                        forcePersist = true
                    )
                    val newId = "manga_tr_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                    val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
                    val kuroPdf = File(filesDir, "${newId}_${cleanOutputName}.pdf")
                    cleanOutFile.copyTo(kuroPdf, overwrite = true)

                    val extractedToc = runCatching {
                        AudiobookTextExtractor.extractFromLocalFile(kuroPdf, SupportedFormat.PDF, outTitle)
                    }.getOrNull()
                    val pdfChapters = if (extractedToc != null && extractedToc.chapters.size > 1) {
                        extractedToc.chapters.mapIndexed { idx, ch ->
                            MangaChapter(
                                id = "${newId}_ch${idx + 1}",
                                mangaId = newId,
                                title = ch.title.ifBlank { "Sección ${idx + 1}" },
                                chapterNumber = idx + 1,
                                pageCount = 1,
                                currentPage = 1
                            )
                        }
                    } else emptyList()

                    val created = MangaItem(
                        id = newId,
                        title = outTitle,
                        originalFilename = "${cleanOutputName}.pdf",
                        author = task.author.ifBlank { sourceMeta?.author ?: "Autor desconocido" },
                        description = "${task.summary.ifBlank { "Documento traducido" }} · Traducido (${targetLang.uppercase(Locale.ROOT)}) vía $engineLabel.",
                        format = SupportedFormat.PDF,
                        coverPath = sourceMeta?.coverPath.orEmpty(),
                        pageCount = pageCount,
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.PLAN_TO_READ,
                        collections = listOf("manga"),
                        tags = listOf("PDF", "Traducido", engineLabel),
                        readingDirection = ReadingDirection.LTR,
                        fileSize = kuroPdf.length(),
                        chapters = pdfChapters,
                        seriesId = task.seriesId,
                        storageType = StorageType.INTERNAL,
                        isAvailable = true,
                        fileUri = null,
                        internalFilePath = kuroPdf.absolutePath
                    )
                    repository.saveManga(created)
                    task.seriesId?.let { sid -> repository.addTomeToSeries(sid, created.id) }
                    offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                    importedId = created.id

                    if (!task.keepOriginal && sourceMeta != null && sourceMeta.id != created.id) {
                        runCatching { repository.deleteManga(sourceMeta.id, internalOnly = false) }
                    }
                }
                onRefreshStats()
                stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono

                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        stage = BackgroundTaskStage.SAVING_OFFLINE,
                        resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                        translationStage = DocumentTranslationStage.COMPLETED,
                        status = BackgroundTaskStatus.COMPLETED,
                        statusDetail = "PDF traducido con $engineLabel ($pageCount págs.) · ${cleanOutFile.name}",
                        completedUnits = pageCount,
                        totalUnits = pageCount,
                        createdMangaId = importedId,
                        translationOutputPath = cleanOutFile.absolutePath,
                        translationCanRetryDeliveryOnly = true,
                        completedAtMs = System.currentTimeMillis(),
                        elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                        stageDurationsMs = stageTimers.toMap()
                    )
                }
                onNotifyMessage("PDF traducido guardado en Kuro: \"${cleanOutFile.name}\" ($pageCount págs.)")
            } else {
                var epubChapters: List<ExtractedNovelChapter>
                var pkgSummary = task.summary
                var pkgAuthor = task.author
                var coverBytesSaved: ByteArray? = null
                var engineLabel = provider.labelEs

                if (!canReuseExistingOutput) {
                    val s1Start = SystemClock.elapsedRealtime()
                    updateDocStage(
                        docStage = DocumentTranslationStage.PREPARING,
                        bgStage = BackgroundTaskStage.ANALYZING_SOURCE,
                        detail = "Preparando EPUB para ${provider.labelEs}...",
                        completed = 0,
                        total = 1,
                        forcePersist = true
                    )
                    ensureTaskRunningOrThrow(taskId)
                    stageTimers[BackgroundTaskStage.ANALYZING_SOURCE.name] = SystemClock.elapsedRealtime() - s1Start

                    val transStart = SystemClock.elapsedRealtime()
                    updateDocStage(
                        docStage = DocumentTranslationStage.SENDING,
                        bgStage = BackgroundTaskStage.TRANSLATING,
                        detail = "Conectando invisiblemente con ${provider.labelEs} (${targetLang.uppercase(Locale.ROOT)})...",
                        completed = 0,
                        total = 1,
                        forcePersist = true
                    )
                    val epubResult = DocumentWebTranslatorEngine.translateEpubInvisible(
                        context = context,
                        sourceEpub = inputFile,
                        outputTitle = outTitle,
                        author = task.author,
                        summary = task.summary,
                        sourceLang = task.sourceLang,
                        targetLang = targetLang,
                        provider = provider,
                        adGuardEnabled = adGuardEnabled,
                        isCancelledOrPaused = { !isTokenActive(taskId) },
                        onStatus = { msg, done, tot ->
                            if (isTokenActive(taskId)) {
                                scope.launch {
                                    updateDocStage(
                                        docStage = DocumentTranslationStage.TRANSLATING,
                                        bgStage = BackgroundTaskStage.TRANSLATING,
                                        detail = msg,
                                        completed = done,
                                        total = tot.coerceAtLeast(1)
                                    )
                                }
                            }
                        }
                    )
                    ensureTaskRunningOrThrow(taskId)
                    stageTimers[BackgroundTaskStage.TRANSLATING.name] = SystemClock.elapsedRealtime() - transStart

                    epubChapters = epubResult.chapters
                    pkgSummary = epubResult.summary.ifBlank { task.summary }
                    pkgAuthor = epubResult.author.ifBlank { task.author }
                    coverBytesSaved = epubResult.coverBytes
                    engineLabel = epubResult.engineUsedLabel

                    if (epubResult.epubFile.absolutePath != cleanOutFile.absolutePath) {
                        epubResult.epubFile.copyTo(cleanOutFile, overwrite = true)
                    }
                } else {
                    val reusedPkg = DocxConverter.extractPackageFromEpubFile(cleanOutFile)
                    epubChapters = reusedPkg.chapters
                    pkgSummary = reusedPkg.summary.ifBlank { task.summary }
                    pkgAuthor = reusedPkg.author.ifBlank { task.author }
                    coverBytesSaved = reusedPkg.coverBytes
                }

                ensureTaskRunningOrThrow(taskId)
                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        translationOutputPath = cleanOutFile.absolutePath,
                        translationCanRetryDeliveryOnly = true
                    )
                }

                val buildStart = SystemClock.elapsedRealtime()
                updateDocStage(
                    docStage = DocumentTranslationStage.RECEIVING,
                    bgStage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                    detail = "Guardando EPUB traducido (${epubChapters.size} cap.)...",
                    completed = epubChapters.size,
                    total = epubChapters.size.coerceAtLeast(1),
                    forcePersist = true
                )

                val created = if (task.translationAutoImport) {
                    repository.createNovelEpubFromWeb(
                        title = outTitle,
                        author = pkgAuthor,
                        summary = pkgSummary,
                        sourceUrl = "",
                        seriesId = task.seriesId,
                        chapters = epubChapters,
                        coverBytesOverride = coverBytesSaved
                    ).also { item ->
                        item.internalFilePath?.let { File(it).copyTo(cleanOutFile, overwrite = true) }
                    }
                } else {
                    null
                }
                stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

                val valStart = SystemClock.elapsedRealtime()
                updateDocStage(
                    docStage = DocumentTranslationStage.VALIDATING,
                    bgStage = BackgroundTaskStage.VALIDATING_FINAL,
                    detail = "Validando EPUB traducido...",
                    completed = epubChapters.size,
                    total = epubChapters.size.coerceAtLeast(1),
                    forcePersist = true
                )
                val checkManga = created ?: MangaItem(
                    id = "verify_${taskId}",
                    title = outTitle,
                    originalFilename = cleanOutFile.name,
                    format = SupportedFormat.EPUB,
                    storageType = StorageType.INTERNAL,
                    internalFilePath = cleanOutFile.absolutePath
                )
                val epubSession = FileParserService.openEpubSession(context, checkManga)
                if (epubSession == null || epubSession.chapters.isEmpty()) {
                    throw IllegalStateException("El EPUB traducido no superó la validación de integridad.")
                }
                stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

                copyFileToSafTreeIfConfigured(cleanOutFile, task.translationExportTreeUri, "application/epub+zip")

                if (created != null && task.translationAutoImport) {
                    updateDocStage(
                        docStage = DocumentTranslationStage.IMPORTING,
                        bgStage = BackgroundTaskStage.SAVING_OFFLINE,
                        detail = "Importando EPUB traducido a Biblioteca Kuro...",
                        completed = created.pageCount,
                        total = created.pageCount,
                        forcePersist = true
                    )
                    offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                    if (!task.keepOriginal && sourceMeta != null && sourceMeta.id != created.id) {
                        runCatching { repository.deleteManga(sourceMeta.id, internalOnly = false) }
                    }
                }
                onRefreshStats()
                stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono

                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        stage = BackgroundTaskStage.SAVING_OFFLINE,
                        resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                        translationStage = DocumentTranslationStage.COMPLETED,
                        status = BackgroundTaskStatus.COMPLETED,
                        statusDetail = "EPUB traducido con $engineLabel (${epubChapters.size} cap.) · ${cleanOutFile.name}",
                        completedUnits = epubChapters.size,
                        totalUnits = epubChapters.size.coerceAtLeast(1),
                        createdMangaId = created?.id,
                        translationOutputPath = cleanOutFile.absolutePath,
                        translationCanRetryDeliveryOnly = true,
                        completedAtMs = System.currentTimeMillis(),
                        elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                        stageDurationsMs = stageTimers.toMap()
                    )
                }
                onNotifyMessage("EPUB traducido guardado en Kuro: \"${cleanOutFile.name}\" (${epubChapters.size} cap.)")
            }
        } catch (ce: CancellationException) {
            scope.launch {
                updateTask(taskId, forcePersist = true) {
                    it.copy(translationStage = DocumentTranslationStage.PAUSED)
                }
            }
            throw ce
        } catch (t: Throwable) {
            val failedStageName = _tasks.value.firstOrNull { it.id == taskId }?.translationStage?.labelEs ?: "Traducción"
            scope.launch {
                updateTask(taskId, forcePersist = true) {
                    it.copy(
                        translationStage = DocumentTranslationStage.ERROR,
                        translationErrorStage = failedStageName
                    )
                }
            }
            throw t
        }
    }

    private suspend fun backupOriginalBookIfPresent(taskId: String, existing: MangaItem) {
        val srcPath = existing.internalFilePath ?: return
        val srcFile = File(srcPath)
        if (!srcFile.exists() || !srcFile.isFile) return
        val taskFolder = File(tasksDir, taskId).apply { mkdirs() }
        val ext = srcFile.extension.ifBlank { existing.format.ext }
        val backupFile = File(taskFolder, "original_backup.$ext")
        runCatching {
            srcFile.copyTo(backupFile, overwrite = true)
            updateTask(taskId, forcePersist = true) { it.copy(backupFilePath = backupFile.absolutePath) }
        }
    }

    private suspend fun restoreBackupIfNeeded(taskId: String) {
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        val backupPath = task.backupFilePath ?: return
        val existingId = task.existingMangaId ?: return
        val backupFile = File(backupPath)
        if (!backupFile.exists()) return
        val targetPath = repository.mangasFlow.firstOrNull()
            ?.firstOrNull { it.id == existingId }
            ?.internalFilePath ?: return
        runCatching { backupFile.copyTo(File(targetPath), overwrite = true) }
    }

    private suspend fun updateStage(
        taskId: String,
        stage: BackgroundTaskStage,
        detail: String,
        completed: Int,
        total: Int,
        failed: Int = 0,
        stageDurations: Map<String, Long> = emptyMap(),
        addBytes: Long = 0L,
        absoluteBytes: Long? = null,
        forcePersist: Boolean = false
    ) {
        if (!isTokenActive(taskId)) return
        val nowMono = SystemClock.elapsedRealtime()
        val prevStage = lastEmittedStageByTask[taskId]
        val lastEmit = lastStageEmitMonoMs[taskId] ?: 0L
        if (!forcePersist && prevStage == stage && (nowMono - lastEmit) < 180L) {
            if (addBytes > 0L) {
                pendingAddBytesByTask.computeIfAbsent(taskId) { AtomicLong(0L) }.addAndGet(addBytes)
            }
            if (absoluteBytes != null) {
                pendingAbsBytesByTask.computeIfAbsent(taskId) { AtomicLong(0L) }
                    .accumulateAndGet(absoluteBytes, ::maxOf)
            }
            return
        }
        lastStageEmitMonoMs[taskId] = nowMono
        lastEmittedStageByTask[taskId] = stage
        val flushedAddBytes = addBytes + (pendingAddBytesByTask[taskId]?.getAndSet(0L) ?: 0L)
        val pendingAbs = pendingAbsBytesByTask[taskId]?.getAndSet(0L) ?: 0L
        val resolvedAbsBytes = when {
            absoluteBytes != null && pendingAbs > 0L -> maxOf(absoluteBytes, pendingAbs)
            absoluteBytes != null -> absoluteBytes
            pendingAbs > 0L -> pendingAbs
            else -> null
        }
        updateTask(taskId, forcePersist = forcePersist) { current ->
            if (!isTokenActive(taskId) ||
                current.status == BackgroundTaskStatus.PAUSED ||
                current.status == BackgroundTaskStatus.CANCELLED ||
                current.status == BackgroundTaskStatus.COMPLETED
            ) {
                return@updateTask current
            }
            val nextBytes = when {
                resolvedAbsBytes != null -> maxOf(current.bytesDownloaded, resolvedAbsBytes) + flushedAddBytes
                flushedAddBytes > 0L -> current.bytesDownloaded + flushedAddBytes
                else -> current.bytesDownloaded
            }
            val tracker = speedTrackers[taskId]
            val speedBps = if (tracker == null) {
                speedTrackers[taskId] = nowMono to nextBytes
                current.currentSpeedBytesPerSec
            } else {
                val dt = nowMono - tracker.first
                val db = (nextBytes - tracker.second).coerceAtLeast(0L)
                if (dt >= 400L) {
                    speedTrackers[taskId] = nowMono to nextBytes
                    ((db * 1000L) / dt).coerceAtLeast(0L)
                } else {
                    current.currentSpeedBytesPerSec
                }
            }
            current.copy(
                stage = stage,
                resumeFromStage = if (stage.stepIndex > current.resumeFromStage.stepIndex) stage else current.resumeFromStage,
                status = BackgroundTaskStatus.RUNNING,
                statusDetail = detail,
                completedUnits = completed,
                totalUnits = total.coerceAtLeast(1),
                failedUnits = failed,
                bytesDownloaded = nextBytes,
                currentSpeedBytesPerSec = speedBps,
                updatedAtMs = System.currentTimeMillis(),
                elapsedMs = (System.currentTimeMillis() - current.startedAtMs).coerceAtLeast(0L),
                stageDurationsMs = if (stageDurations.isNotEmpty()) stageDurations.toMap() else current.stageDurationsMs
            )
        }
    }

    private suspend fun updateTask(
        taskId: String,
        forcePersist: Boolean = false,
        transform: (BackgroundBookTask) -> BackgroundBookTask
    ) {
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) {
                    transform(it).also { next -> updatedSnapshot = next }
                } else it
            }
        }
        updatedSnapshot?.let { snap ->
            taskListeners[taskId]?.invoke(snap)
            if (snap.targetType == CrawlTargetType.MANGA) {
                when (snap.status) {
                    BackgroundTaskStatus.RUNNING -> {
                        val nowFg = SystemClock.elapsedRealtime()
                        val prevFg = lastFgServiceUpdateMonoMs.get()
                        if (nowFg - prevFg >= 900L && lastFgServiceUpdateMonoMs.compareAndSet(prevFg, nowFg)) {
                            VideoDownloadForegroundService.startOrUpdate(
                                context = context,
                                title = snap.title,
                                status = snap.statusDetail,
                                downloadedBytes = snap.bytesDownloaded,
                                totalBytes = (snap.totalUnits.toLong() * 500L * 1024L).coerceAtLeast(1L),
                                speedBps = snap.currentSpeedBytesPerSec,
                                connections = 16
                            )
                        }
                    }
                    BackgroundTaskStatus.COMPLETED,
                    BackgroundTaskStatus.FAILED,
                    BackgroundTaskStatus.PAUSED,
                    BackgroundTaskStatus.CANCELLED -> {
                        VideoDownloadForegroundService.stop(context)
                    }
                    else -> {}
                }
            }
        }
        if (forcePersist) {
            persistTasks(force = true)
        } else {
            val nowMono = SystemClock.elapsedRealtime()
            val minIntervalMs = if (_tasks.value.any { (it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED) && it.totalUnits >= 1000 }) {
                5_000L
            } else {
                1_500L
            }
            if (nowMono - lastPersistMonoMs.get() >= minIntervalMs && isBackgroundPersistActive.compareAndSet(false, true)) {
                scope.launch(Dispatchers.IO) {
                    try {
                        persistTasks(force = false, syncToDisk = false)
                    } finally {
                        isBackgroundPersistActive.set(false)
                    }
                }
            }
        }
    }

    private suspend fun persistTasks(force: Boolean = false, syncToDisk: Boolean = true) {
        val nowMono = SystemClock.elapsedRealtime()
        val minIntervalMs = if (_tasks.value.any { (it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED) && it.totalUnits >= 1000 }) {
            6_000L
        } else {
            2_000L
        }
        if (!force && (nowMono - lastPersistMonoMs.get() < minIntervalMs)) return
        val snapshot = _tasks.value
        ioMutex.withLock {
            runCatching {
                AdaptiveResourceManager.writeAtomicText(
                    targetFile = tasksStateFile,
                    content = json.encodeToString(snapshot),
                    syncToDisk = syncToDisk
                )
                lastPersistMonoMs.set(SystemClock.elapsedRealtime())
            }
        }
    }

    private suspend fun loadCheckpoint(taskId: String): TaskCheckpointPayload {
        val file = File(File(tasksDir, taskId), "checkpoint.json")
        return checkpointMutex.withLock {
            runCatching {
                if (file.exists()) {
                    json.decodeFromString<TaskCheckpointPayload>(file.readText(Charsets.UTF_8))
                } else TaskCheckpointPayload(taskId)
            }.getOrDefault(TaskCheckpointPayload(taskId))
        }
    }

    private suspend fun saveCheckpoint(payload: TaskCheckpointPayload, syncToDisk: Boolean = true) {
        val dir = File(tasksDir, payload.taskId).apply { mkdirs() }
        val file = File(dir, "checkpoint.json")
        checkpointMutex.withLock {
            runCatching {
                AdaptiveResourceManager.writeAtomicText(
                    targetFile = file,
                    content = json.encodeToString(payload),
                    syncToDisk = syncToDisk
                )
            }
        }
    }

    private suspend fun deleteCheckpoint(taskId: String) {
        checkpointMutex.withLock {
            runCatching {
                File(File(tasksDir, taskId), "checkpoint.json").delete()
            }
        }
    }

    fun detachUi() {
        onRefreshStats = {}
        onNotifyMessage = {}
    }

    fun shutdown() {
        detachUi()
    }
}
