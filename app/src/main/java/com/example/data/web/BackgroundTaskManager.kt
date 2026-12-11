package com.example.data.web

import android.content.Context
import android.os.SystemClock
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
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.StagedWebChapter
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.repository.FailedOfflineItem
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineStatusStore
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
    val lastError: String? = null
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
        lastError = lastError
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
            lastError = img.lastError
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
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() {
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Compact JSON keeps persistTasks() fast on large chapter lists and prevents UI lag
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    private val ioMutex = Mutex()
    private val checkpointMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val taskRunTokens = ConcurrentHashMap<String, AtomicBoolean>()
    private val pausingTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val taskListeners = ConcurrentHashMap<String, (BackgroundBookTask) -> Unit>()
    private val speedTrackers = ConcurrentHashMap<String, Pair<Long, Long>>() // lastMonoMs to lastBytes
    private val lastPersistMonoMs = AtomicLong(0L)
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

    private suspend fun ensureTasksLoaded() {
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
                        errorMessage = null
                    )
                }
            } else {
                task
            }
        }
        _tasks.value = normalized
        hasRestoredFromDisk = true
        persistTasks(force = true)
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
        preferredSource: String = "auto"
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
            resolvedSource != NovelAcquisitionSource.KURO_NATIVE &&
            resolvedSource != NovelAcquisitionSource.WPD_ONLY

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
        val initialTask = BackgroundBookTask(
            id = taskId,
            title = title.ifBlank { "Libro Kuro" },
            author = author,
            summary = summary,
            sourceUrl = sourceUrl,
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
            startedAtMs = System.currentTimeMillis()
        )
        pausingTaskIds.remove(taskId)
        activateToken(taskId)
        _tasks.update { listOf(initialTask) + it }
        scope.launch { persistTasks(force = true) }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "ENCOLADA",
            message = "Nueva tarea \"${initialTask.title}\" (${serializedLinks.size} cap., trad=${cleanLang ?: "no"}, src=${resolvedSource.id})"
        )
        launchTaskExecution(taskId, adGuardEnabled, existingManga)
        return initialTask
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

        val totalImages = valid.sumOf { it.images.size }.coerceAtLeast(1)
        val firstUrl = valid.first().pageUrl
        val initialTask = BackgroundBookTask(
            id = taskId,
            title = title.trim().ifBlank { "Manga Web" },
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
            startedAtMs = System.currentTimeMillis()
        )
        pausingTaskIds.remove(taskId)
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
        adGuardEnabled: Boolean = true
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
            activeSourceLabel = "Kuro Auto (${formatExt.uppercase(Locale.ROOT)})",
            stage = BackgroundTaskStage.ANALYZING_SOURCE,
            resumeFromStage = BackgroundTaskStage.ANALYZING_SOURCE,
            status = BackgroundTaskStatus.QUEUED,
            statusDetail = "Preparando traducción ${formatExt.uppercase(Locale.ROOT)} (${sourceLang.uppercase()}→${targetLang.uppercase()})...",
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
            message = "Traducción ${formatExt.uppercase()} encolada: \"$cleanTitle\" ($sourceLang->$targetLang)"
        )
        launchTaskExecution(taskId, adGuardEnabled, sourceManga)
        return initialTask
    }

    fun resumeOrRetryTask(taskId: String, adGuardEnabled: Boolean, existingMangaLookup: (String) -> MangaItem?) {
        val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (current.status == BackgroundTaskStatus.RUNNING || current.status == BackgroundTaskStatus.QUEUED) return
        pausingTaskIds.remove(taskId)
        activateToken(taskId)
        val existingManga = current.existingMangaId?.let(existingMangaLookup)
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) {
                    it.copy(
                        status = BackgroundTaskStatus.QUEUED,
                        errorMessage = null,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Reanudando desde: ${it.resumeFromStage.labelEs}...",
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
                    task.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada · Reanudará desde ${task.resumeFromStage.labelEs}",
                        updatedAtMs = now,
                        elapsedMs = (now - task.startedAtMs).coerceAtLeast(task.elapsedMs)
                    ).also { updatedSnapshot = it }
                } else task
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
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
                    task.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada · Reanudará desde ${task.resumeFromStage.labelEs}",
                        updatedAtMs = now,
                        elapsedMs = (now - task.startedAtMs).coerceAtLeast(task.elapsedMs)
                    ).also { next -> taskListeners[task.id]?.invoke(next) }
                } else task
            }
        }
        activeIds.forEach { id ->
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
        }
        val now = System.currentTimeMillis()
        _tasks.update { list ->
            list.map { task ->
                if (task.id in idSet) {
                    task.copy(
                        status = BackgroundTaskStatus.QUEUED,
                        errorMessage = null,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "En cola · Reanudando desde ${task.resumeFromStage.labelEs}...",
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
                        elapsedMs = (now - task.startedAtMs).coerceAtLeast(task.elapsedMs)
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

    fun removeTask(taskId: String) {
        deactivateToken(taskId)
        pausingTaskIds.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch {
            _tasks.update { it.filterNot { t -> t.id == taskId } }
            runCatching { File(tasksDir, taskId).deleteRecursively() }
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
            persistTasks(force = true)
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
            taskListeners.remove(taskId)
            speedTrackers.remove(taskId)
        }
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

        if (workEnqueued) return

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
            }
        }
        activeJobs[taskId] = job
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

                val concurrency = resourceProfile.novelExtractConcurrency
                val chunkBatchSize = (concurrency * 2).coerceAtLeast(4)
                val sem = Semaphore(concurrency)
                val doneCounter = AtomicInteger(startIdx)

                val remainingIndices = (startIdx until task.links.size).toList()
                for (idxBatch in remainingIndices.chunked(chunkBatchSize)) {
                    ensureTaskRunningOrThrow(taskId)
                    val batchStart = SystemClock.elapsedRealtime()
                    updateStage(
                        taskId = taskId,
                        stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                        detail = "Descargando (${concurrency}x) · bloques hasta ${idxBatch.last() + 1}/${task.links.size}",
                        completed = doneCounter.get(),
                        total = task.links.size,
                        failed = failedUrls.size,
                        stageDurations = stageTimers
                    )

                    val batchOutcomes = coroutineScope {
                        idxBatch.map { idx ->
                            async {
                                ensureTaskRunningOrThrow(taskId)
                                val link = task.links[idx]
                                if (link.isLocked) {
                                    Triple(idx, link, WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:" + link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }))
                                } else {
                                    sem.withPermit {
                                        ensureTaskRunningOrThrow(taskId)
                                        val domainLink = DiscoveredChapterLink(
                                            id = link.canonicalUrl,
                                            index = link.index,
                                            title = link.title,
                                            url = link.url,
                                            canonicalUrl = link.canonicalUrl,
                                            discoveryOrder = link.discoveryOrder,
                                            isLocked = false
                                        )
                                        val res = WebSeriesCrawler.extractSingleNovelChapterFast(context, domainLink, adGuardEnabled)
                                        ensureTaskRunningOrThrow(taskId)
                                        val chBytes = res.chapter?.htmlBody?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
                                        val done = doneCounter.incrementAndGet()
                                        if (done % concurrency == 0 || done == task.links.size || chBytes > 0L) {
                                            updateStage(
                                                taskId = taskId,
                                                stage = BackgroundTaskStage.EXTRACTING_CLEANING,
                                                detail = "Extrayendo $done/${task.links.size}...",
                                                completed = done,
                                                total = task.links.size,
                                                failed = failedUrls.size,
                                                stageDurations = stageTimers,
                                                addBytes = chBytes
                                            )
                                        }
                                        Triple(idx, link, res)
                                    }
                                }
                            }
                        }.awaitAll()
                    }.sortedBy { it.first }

                    batchOutcomes.forEach { (_, link, res) ->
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
                        nextDownloadIndex = idxBatch.last() + 1,
                        failedChapterUrls = failedUrls,
                        failedChapterReasons = failedReasons,
                        lockedUrls = lockedUrls
                    )
                    saveCheckpoint(checkpoint)
                    KuroDiagnostics.record(
                        operation = "novel_extract_batch",
                        stage = "LOTE_EXTRACCION",
                        message = "${task.title}: bloque ${idxBatch.first() + 1}-${idxBatch.last() + 1}/${task.links.size} OK (${extracted.size} válidos)",
                        durationMs = SystemClock.elapsedRealtime() - batchStart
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
                    chapters = finalChapters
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
        val failedImagesList = java.util.Collections.synchronizedList(mutableListOf<ExtractedWebImage>())

        val taskPagesDir = File(File(tasksDir, taskId), "pages").apply { mkdirs() }
        val inFlightByUrl = ConcurrentHashMap<String, CompletableDeferred<WebMangaCreator.DiskStagedImageResult>>()

        val scanConc = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context, activeCount).coerceIn(2, 6)
        val dlConc = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context, activeCount).coerceIn(2, 12)

        val totalChapters = preSuppliedChapters?.size ?: task.links.size.coerceAtLeast(1)
        val totalEstimatedPages = AtomicInteger(
            preSuppliedChapters?.sumOf { it.images.size }
                ?: scannedMap.values.sumOf { ch -> ch.images.count { it.selected } }.coerceAtLeast(totalChapters)
        )
        val scannedCount = AtomicInteger(scannedMap.size)
        val downloadedCount = AtomicInteger(
            downloadedPagesMap.values.count { File(it.filePath).exists() && File(it.filePath).length() > 0L }
        )
        val downloadedBytes = AtomicLong(task.bytesDownloaded)
        val lastProgressUiMs = AtomicLong(0L)

        suspend fun flushCheckpointNow() {
            checkpointMutex.withLock {
                checkpoint = checkpoint.copy(
                    scannedMangaChapters = scannedMap.toMap(),
                    failedMangaChapterIndices = failedChaptersMap.toMap(),
                    downloadedMangaPages = downloadedPagesMap.toMap()
                )
                saveCheckpoint(checkpoint)
            }
        }

        val dlStartMono = SystemClock.elapsedRealtime()
        val pageChannel = Channel<QueuedPageTask>(capacity = 96)

        updateStage(
            taskId = taskId,
            stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
            detail = "Streaming paralelo (${scanConc}x cap · ${dlConc}x págs) · $totalChapters cap.",
            completed = downloadedCount.get(),
            total = totalEstimatedPages.get().coerceAtLeast(1),
            stageDurations = stageTimers,
            forcePersist = true
        )

        coroutineScope {
            // Producer coroutine(s): discover chapter image lists (or read preSuppliedChapters) and stream immediately
            val producerJob = launch {
                try {
                    if (preSuppliedChapters != null) {
                        preSuppliedChapters.forEachIndexed { chIdx, stagedCh ->
                            ensureTaskRunningOrThrow(taskId)
                            val serialized = SerializedStagedMangaChapter.fromDomain(stagedCh)
                            scannedMap[chIdx] = serialized
                            val selImgs = stagedCh.images.filter { it.selected }
                            selImgs.forEachIndexed { imgIdx, img ->
                                ensureTaskRunningOrThrow(taskId)
                                pageChannel.send(
                                    QueuedPageTask(
                                        chapterIdx = chIdx,
                                        imageIdx = imgIdx,
                                        totalChapterImages = selImgs.size,
                                        referer = stagedCh.pageUrl,
                                        userAgent = stagedCh.userAgent,
                                        cookies = stagedCh.cookies,
                                        image = img
                                    )
                                )
                            }
                        }
                    } else {
                        val scanSem = Semaphore(scanConc)
                        task.links.mapIndexed { idx, link ->
                            async {
                                ensureTaskRunningOrThrow(taskId)
                                val cached = scannedMap[idx]
                                if (cached != null) {
                                    val sel = cached.images.filter { it.selected }.map { it.toDomain() }
                                    sel.forEachIndexed { imgIdx, img ->
                                        ensureTaskRunningOrThrow(taskId)
                                        pageChannel.send(
                                            QueuedPageTask(
                                                chapterIdx = idx,
                                                imageIdx = imgIdx,
                                                totalChapterImages = sel.size,
                                                referer = cached.pageUrl,
                                                userAgent = cached.userAgent,
                                                cookies = cached.cookies,
                                                image = img
                                            )
                                        )
                                    }
                                    return@async
                                }
                                if (link.isLocked) {
                                    failedChaptersMap[idx] = link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }
                                    return@async
                                }
                                scanSem.withPermit {
                                    ensureTaskRunningOrThrow(taskId)
                                    val domainLink = DiscoveredChapterLink(
                                        id = link.canonicalUrl,
                                        index = link.index,
                                        title = link.title,
                                        url = link.url,
                                        canonicalUrl = link.canonicalUrl,
                                        discoveryOrder = link.discoveryOrder,
                                        isLocked = false
                                    )
                                    val res = WebSeriesCrawler.extractSingleMangaChapterFast(context, domainLink, adGuardEnabled)
                                    ensureTaskRunningOrThrow(taskId)
                                    val staged = res.stagedChapter
                                    if (staged != null && staged.images.isNotEmpty()) {
                                        val ser = SerializedStagedMangaChapter.fromDomain(staged.copy(chapterNumber = idx + 1))
                                        scannedMap[idx] = ser
                                        val deltaPages = staged.images.size
                                        totalEstimatedPages.updateAndGet { cur -> maxOf(cur, scannedMap.values.sumOf { c -> c.images.size }) }
                                        scannedCount.incrementAndGet()
                                        flushCheckpointNow()
                                        staged.images.forEachIndexed { imgIdx, img ->
                                            ensureTaskRunningOrThrow(taskId)
                                            pageChannel.send(
                                                QueuedPageTask(
                                                    chapterIdx = idx,
                                                    imageIdx = imgIdx,
                                                    totalChapterImages = deltaPages,
                                                    referer = staged.pageUrl,
                                                    userAgent = staged.userAgent,
                                                    cookies = staged.cookies,
                                                    image = img
                                                )
                                            )
                                        }
                                    } else {
                                        failedChaptersMap[idx] = res.skippedReason ?: "Sin imágenes descargables"
                                        scannedCount.incrementAndGet()
                                        flushCheckpointNow()
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                } finally {
                    pageChannel.close()
                }
            }

            // Consumer worker pool: adaptive parallel disk streaming + URL deduplication
            val consumerJobs = (0 until dlConc).map {
                launch {
                    for (item in pageChannel) {
                        ensureTaskRunningOrThrow(taskId)
                        val pageKey = "${item.chapterIdx}_${item.imageIdx}"
                        val existing = downloadedPagesMap[pageKey]
                        if (existing != null && File(existing.filePath).let { it.exists() && it.length() > 0L }) {
                            continue
                        }

                        val pageBaseFile = File(
                            taskPagesDir,
                            String.format(Locale.US, "ch_%04d_p_%04d", item.chapterIdx, item.imageIdx)
                        )
                        val dedupeUrl = (item.image.highResUrl ?: item.image.url).trim()
                        val outcome: WebMangaCreator.DiskStagedImageResult = if (dedupeUrl.isNotBlank() && !item.image.isCanvasDataUri) {
                            val newDeferred = CompletableDeferred<WebMangaCreator.DiskStagedImageResult>()
                            val prev = inFlightByUrl.putIfAbsent(dedupeUrl, newDeferred)
                            if (prev != null) {
                                val firstRes = prev.await()
                                val firstFile = firstRes.file
                                if (firstFile != null && firstFile.exists() && firstFile.length() > 0L) {
                                    val copyDest = File(taskPagesDir, "${pageBaseFile.name}.${firstRes.ext}")
                                    firstFile.copyTo(copyDest, overwrite = true)
                                    firstRes.copy(file = copyDest)
                                } else {
                                    WebMangaCreator.downloadImageToDiskStaged(
                                        image = item.image,
                                        baseFileWithoutExt = pageBaseFile,
                                        referer = item.referer,
                                        userAgent = item.userAgent,
                                        cookies = item.cookies,
                                        isCancelledOrPaused = { !isTokenActive(taskId) }
                                    )
                                }
                            } else {
                                try {
                                    val dl = WebMangaCreator.downloadImageToDiskStaged(
                                        image = item.image,
                                        baseFileWithoutExt = pageBaseFile,
                                        referer = item.referer,
                                        userAgent = item.userAgent,
                                        cookies = item.cookies,
                                        isCancelledOrPaused = { !isTokenActive(taskId) }
                                    )
                                    newDeferred.complete(dl)
                                    dl
                                } catch (t: Throwable) {
                                    newDeferred.completeExceptionally(t)
                                    throw t
                                }
                            }
                        } else {
                            WebMangaCreator.downloadImageToDiskStaged(
                                image = item.image,
                                baseFileWithoutExt = pageBaseFile,
                                referer = item.referer,
                                userAgent = item.userAgent,
                                cookies = item.cookies,
                                isCancelledOrPaused = { !isTokenActive(taskId) }
                            )
                        }

                        ensureTaskRunningOrThrow(taskId)

                        val savedFile = outcome.file
                        if (savedFile != null && savedFile.exists() && savedFile.length() > 0L) {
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
                            val totalBytes = downloadedBytes.addAndGet(outcome.byteSize)
                            val doneNow = downloadedCount.incrementAndGet()
                            val estTot = totalEstimatedPages.get().coerceAtLeast(doneNow)

                            if (doneNow % 12 == 0) {
                                flushCheckpointNow()
                            }
                            val nowMono = SystemClock.elapsedRealtime()
                            val lastUi = lastProgressUiMs.get()
                            if (nowMono - lastUi >= 350L && lastProgressUiMs.compareAndSet(lastUi, nowMono)) {
                                updateStage(
                                    taskId = taskId,
                                    stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                                    detail = "Cap. ${scannedCount.get()}/$totalChapters · $doneNow/$estTot págs. (${dlConc}x)",
                                    completed = doneNow,
                                    total = estTot,
                                    failed = failedImagesList.size + failedChaptersMap.size,
                                    stageDurations = stageTimers,
                                    absoluteBytes = totalBytes
                                )
                            }
                        } else {
                            failedImagesList.add(item.image.copy(lastError = outcome.error ?: "Error al descargar"))
                        }
                    }
                }
            }

            producerJob.join()
            consumerJobs.forEach { it.join() }
        }

        ensureTaskRunningOrThrow(taskId)
        flushCheckpointNow()
        stageTimers[BackgroundTaskStage.DOWNLOADING_CONTENT.name] = SystemClock.elapsedRealtime() - dlStartMono

        if (scannedMap.isEmpty() && preSuppliedChapters == null) {
            throw IllegalStateException("No se encontraron imágenes descargables en ningún capítulo.")
        }

        // Assemble ordered chapters cleanly from disk-staged files
        val orderedChapterIndices = scannedMap.keys.sorted()
        val chapterSpecs = orderedChapterIndices.mapNotNull { chIdx ->
            val ch = scannedMap[chIdx] ?: return@mapNotNull null
            val pagesForChapter = downloadedPagesMap.values
                .filter { it.chapterIdx == chIdx && File(it.filePath).let { f -> f.exists() && f.length() > 0L } }
                .sortedBy { it.imageIdx }
                .map { p ->
                    WebMangaCreator.DiskCbzPageSpec(
                        id = p.imageId,
                        imageFile = File(p.filePath),
                        ext = p.ext,
                        urlUsed = p.urlUsed,
                        width = p.width,
                        height = p.height,
                        byteSize = p.byteSize,
                        isThumbnailWarning = p.isThumbnailWarning,
                        candidatesTested = p.candidatesTested
                    )
                }
            if (pagesForChapter.isEmpty()) null else WebMangaCreator.DiskCbzChapterSpec(
                chapterNumber = chIdx + 1,
                title = ch.title,
                pages = pagesForChapter
            )
        }

        val failedChapterItems = failedChaptersMap.entries.sortedBy { it.key }.map { (idx, reason) ->
            val link = task.links.getOrNull(idx)
            FailedOfflineItem(
                index = link?.index?.takeIf { it > 0 } ?: (idx + 1),
                title = link?.title ?: "Capítulo ${idx + 1}",
                url = link?.url ?: task.sourceUrl,
                reason = reason,
                isChapter = true
            )
        }

        if (existingManga != null) {
            backupOriginalBookIfPresent(taskId, existingManga)
        }

        val requestedTotal = scannedMap.values.sumOf { ch -> ch.images.count { it.selected } }.coerceAtLeast(chapterSpecs.sumOf { it.pages.size })
        val buildStart = SystemClock.elapsedRealtime()
        updateStage(
            taskId = taskId,
            stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
            detail = "Empaquetando CBZ desde disco (${chapterSpecs.sumOf { it.pages.size }} págs.)...",
            completed = 0,
            total = chapterSpecs.sumOf { it.pages.size }.coerceAtLeast(1),
            failed = failedChapterItems.size + failedImagesList.size,
            stageDurations = stageTimers,
            forcePersist = true
        )

        val buildResult = WebMangaCreator.packageDiskImagesToCbzAtomically(
            context = context,
            title = task.title,
            author = task.author,
            readingDirection = task.readingDirection,
            seriesId = task.seriesId,
            sourceUrl = task.sourceUrl,
            chapterSpecs = chapterSpecs,
            failedImages = failedImagesList.toList(),
            requestedCount = requestedTotal,
            onProgress = { packed, total ->
                if (isTokenActive(taskId) && (packed % 6 == 0 || packed == total)) {
                    scope.launch {
                        updateStage(
                            taskId = taskId,
                            stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                            detail = "Empaquetando CBZ atómico $packed/$total...",
                            completed = packed,
                            total = total.coerceAtLeast(1),
                            failed = failedChapterItems.size + failedImagesList.size,
                            stageDurations = stageTimers
                        )
                    }
                }
            },
            isCancelledOrPaused = { !isTokenActive(taskId) }
        )

        ensureTaskRunningOrThrow(taskId)
        val created = buildResult.manga
            ?: throw IllegalStateException("No se pudo descargar ninguna imagen (${buildResult.failedImages.size} fallidas).")
        stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

        val valStart = SystemClock.elapsedRealtime()
        updateStage(
            taskId = taskId,
            stage = BackgroundTaskStage.VALIDATING_FINAL,
            detail = "Verificando archivo CBZ offline...",
            completed = buildResult.savedCount,
            total = buildResult.requestedCount.coerceAtLeast(1),
            stageDurations = stageTimers,
            forcePersist = true
        )
        val session = runCatching { FileParserService.openReaderSession(context, created) }.getOrNull()
        val validPages = session?.totalPageCount ?: 0
        runCatching { session?.close() }
        if (session == null || validPages <= 0) {
            restoreBackupIfNeeded(taskId)
            throw IllegalStateException("El archivo CBZ generado falló la validación de lectura offline.")
        }
        stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

        repository.saveManga(created)
        task.seriesId?.let { sid -> repository.addTomeToSeries(sid, created.id) }

        val firstScanned = scannedMap.entries.minByOrNull { it.key }?.value
        val allFailed = failedChapterItems + buildResult.failedImages.mapIndexed { idx, img ->
            FailedOfflineItem(
                index = idx + 1,
                title = img.alt.ifBlank { "Página fallida ${idx + 1}" },
                url = img.highResUrl ?: img.url,
                reason = img.lastError ?: "No descargada",
                isChapter = false
            )
        }
        if (allFailed.isEmpty()) {
            offlineStatusStore.recordComplete(
                mangaId = created.id,
                expectedUnits = created.pageCount,
                sourceUrl = task.sourceUrl,
                originalResCount = buildResult.originalResCount,
                smallOnlyCount = buildResult.smallOnlyCount
            )
        } else {
            offlineStatusStore.recordPartial(
                mangaId = created.id,
                savedUnits = buildResult.savedCount,
                expectedUnits = buildResult.requestedCount,
                failedItems = allFailed,
                sourceUrl = task.sourceUrl,
                originalResCount = buildResult.originalResCount,
                smallOnlyCount = buildResult.smallOnlyCount,
                referer = firstScanned?.pageUrl.orEmpty(),
                userAgent = firstScanned?.userAgent.orEmpty(),
                cookies = firstScanned?.cookies.orEmpty()
            )
        }

        // Remove disk page staging directory only after final DB + CBZ verification
        runCatching { taskPagesDir.deleteRecursively() }
        onRefreshStats()
        stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono
        updateTask(taskId, forcePersist = true) {
            it.copy(
                stage = BackgroundTaskStage.SAVING_OFFLINE,
                resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                status = BackgroundTaskStatus.COMPLETED,
                statusDetail = if (allFailed.isEmpty()) {
                    "Manga completo offline (${created.pageCount} págs.)"
                } else {
                    "Manga parcial: ${buildResult.savedCount}/${buildResult.requestedCount} págs."
                },
                completedUnits = buildResult.savedCount,
                totalUnits = buildResult.requestedCount.coerceAtLeast(1),
                failedUnits = allFailed.size,
                createdMangaId = created.id,
                completedAtMs = System.currentTimeMillis(),
                elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                stageDurationsMs = stageTimers.toMap()
            )
        }
        KuroDiagnostics.record(
            operation = "manga_pipeline_complete",
            stage = "GUARDADO",
            message = "\"${created.title}\" listo (${created.pageCount} págs.)",
            durationMs = stageTimers["TOTAL"]
        )
        onNotifyMessage("Manga guardado offline: \"${created.title}\" (${created.pageCount} págs.)")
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
        val freshProfile = AdaptiveResourceManager.recommendProfile(context, activeCount)

        if (isPdf) {
            val s1Start = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.ANALYZING_SOURCE,
                detail = "Extrayendo texto estructurado del PDF...",
                completed = 0,
                total = 1,
                stageDurations = stageTimers,
                forcePersist = true
            )
            ensureTaskRunningOrThrow(taskId)
            val extraction = AudiobookTextExtractor.extractFromLocalFile(
                file = inputFile,
                format = SupportedFormat.PDF,
                fallbackTitle = outTitle
            )
            if (extraction.chapters.isEmpty()) {
                throw IllegalStateException(
                    extraction.warningMessage
                        ?: "Este PDF parece escaneado (solo imágenes). Usa el respaldo manual con Google Docs OCR."
                )
            }
            stageTimers[BackgroundTaskStage.ANALYZING_SOURCE.name] = SystemClock.elapsedRealtime() - s1Start

            val asNovelBlocks = extraction.chapters.mapIndexed { idx, ch ->
                val bodyPlain = ch.paragraphs.joinToString("\n\n")
                ExtractedNovelChapter(
                    id = "pdf_sec_${idx + 1}",
                    chapterNumber = idx + 1,
                    title = ch.title,
                    htmlBody = WebTextStorage.plainTextToHtmlBody(bodyPlain),
                    plainPreview = bodyPlain.take(220),
                    wordCount = bodyPlain.split(Regex("\\s+")).count { it.isNotBlank() },
                    selected = true
                )
            }

            val transStart = SystemClock.elapsedRealtime()
            val translatedSections = checkpoint.translatedDocumentSections.toMutableList()
            val alreadyDone = translatedSections.size.coerceAtMost(asNovelBlocks.size)
            val pending = asNovelBlocks.drop(alreadyDone)

            if (pending.isNotEmpty()) {
                updateStage(
                    taskId = taskId,
                    stage = BackgroundTaskStage.TRANSLATING,
                    detail = "Traduciendo PDF (${pending.size} secciones pendientes -> ${targetLang.uppercase()})...",
                    completed = alreadyDone,
                    total = asNovelBlocks.size,
                    stageDurations = stageTimers,
                    forcePersist = true
                )
                WebTranslatorService.translateChaptersAsGroupedDocument(
                    chapters = pending,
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
                                    detail = "Traduciendo sección ${alreadyDone + p.currentChapter}/${asNovelBlocks.size}...",
                                    completed = (alreadyDone + p.currentChapter - 1).coerceAtLeast(0),
                                    total = asNovelBlocks.size,
                                    stageDurations = stageTimers
                                )
                            }
                        }
                    },
                    onBatchComplete = { report ->
                        ensureTaskRunningOrThrow(taskId)
                        report.batchChapters.forEach { ch ->
                            val paras = AudiobookTextExtractor.htmlToCleanParagraphs(ch.htmlBody)
                            translatedSections.add(
                                SerializedDocSection(
                                    chapterIndex = translatedSections.size,
                                    title = ch.title,
                                    paragraphs = paras
                                )
                            )
                        }
                        checkpoint = checkpoint.copy(translatedDocumentSections = translatedSections.toList())
                        saveCheckpoint(checkpoint)
                        updateStage(
                            taskId = taskId,
                            stage = BackgroundTaskStage.TRANSLATING,
                            detail = "Sección ${translatedSections.size}/${asNovelBlocks.size} traducida",
                            completed = translatedSections.size,
                            total = asNovelBlocks.size,
                            stageDurations = stageTimers,
                            forcePersist = true
                        )
                    }
                )
            }
            stageTimers[BackgroundTaskStage.TRANSLATING.name] = SystemClock.elapsedRealtime() - transStart

            ensureTaskRunningOrThrow(taskId)
            val buildStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                detail = "Generando PDF traducido UTF-8 (${translatedSections.size} secciones)...",
                completed = 0,
                total = translatedSections.size.coerceAtLeast(1),
                stageDurations = stageTimers,
                forcePersist = true
            )
            val domainSections = translatedSections.mapIndexed { idx, s ->
                AudiobookChapterText(
                    chapterIndex = idx,
                    title = s.title,
                    paragraphs = s.paragraphs
                )
            }
            val sourceMeta = task.existingMangaId?.let { eid ->
                repository.mangasFlow.firstOrNull()?.firstOrNull { it.id == eid }
            }
            val created = PdfDocumentBuilder.createTranslatedPdfMangaItem(
                context = context,
                outputBaseName = outTitle,
                displayTitle = outTitle,
                author = task.author,
                description = "${task.summary.ifBlank { "Documento traducido" }} · Traducido (${targetLang.uppercase()}) conservando el original.",
                coverPath = sourceMeta?.coverPath.orEmpty(),
                seriesId = task.seriesId,
                targetLang = targetLang,
                sections = domainSections,
                isCancelledOrPaused = { !isTokenActive(taskId) }
            )
            stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

            val valStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.VALIDATING_FINAL,
                detail = "Validando PDF generado...",
                completed = 1,
                total = 1,
                stageDurations = stageTimers,
                forcePersist = true
            )
            val pdfFile = created.internalFilePath?.let { File(it) }
            val validPages = pdfFile?.let { PdfDocumentBuilder.validateAndCountPdfPages(it) } ?: 0
            if (validPages <= 0) {
                throw IllegalStateException("El PDF traducido no superó la validación de integridad.")
            }
            stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

            // Always saves as NEW book item (keeps original 100% untouched)
            repository.saveManga(created)
            task.seriesId?.let { sid -> repository.addTomeToSeries(sid, created.id) }
            offlineStatusStore.recordComplete(created.id, created.pageCount, "")
            onRefreshStats()
            stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono

            updateTask(taskId, forcePersist = true) {
                it.copy(
                    stage = BackgroundTaskStage.SAVING_OFFLINE,
                    resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                    status = BackgroundTaskStatus.COMPLETED,
                    statusDetail = "PDF traducido listo (${created.pageCount} págs.) · Original conservado",
                    completedUnits = created.pageCount,
                    totalUnits = created.pageCount,
                    createdMangaId = created.id,
                    completedAtMs = System.currentTimeMillis(),
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                    stageDurationsMs = stageTimers.toMap()
                )
            }
            onNotifyMessage("PDF traducido guardado: \"${created.title}\" (${created.pageCount} págs.)")
        } else {
            // EPUB automated internal translation with checkpointing
            val s1Start = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.ANALYZING_SOURCE,
                detail = "Analizando capítulos del EPUB...",
                completed = 0,
                total = 1,
                stageDurations = stageTimers,
                forcePersist = true
            )
            ensureTaskRunningOrThrow(taskId)
            val pkg = DocxConverter.extractPackageFromEpubFile(inputFile)
            stageTimers[BackgroundTaskStage.ANALYZING_SOURCE.name] = SystemClock.elapsedRealtime() - s1Start

            val transStart = SystemClock.elapsedRealtime()
            val translatedSoFar = checkpoint.translatedNovelChapters.toMutableList()
            val alreadyDone = translatedSoFar.size.coerceAtMost(pkg.chapters.size)
            val remaining = pkg.chapters.drop(alreadyDone)

            if (remaining.isNotEmpty()) {
                updateStage(
                    taskId = taskId,
                    stage = BackgroundTaskStage.TRANSLATING,
                    detail = "Traduciendo EPUB (${remaining.size} cap. pendientes -> ${targetLang.uppercase()})...",
                    completed = alreadyDone,
                    total = pkg.chapters.size,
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
                                    detail = "Traduciendo ${alreadyDone + p.currentChapter}/${pkg.chapters.size} · ${p.chapterTitle}",
                                    completed = (alreadyDone + p.currentChapter - 1).coerceAtLeast(0),
                                    total = pkg.chapters.size,
                                    stageDurations = stageTimers
                                )
                            }
                        }
                    },
                    onBatchComplete = { batchReport ->
                        ensureTaskRunningOrThrow(taskId)
                        batchReport.batchChapters.forEach { ch ->
                            translatedSoFar.add(
                                SerializedNovelChapterCheckpoint(
                                    id = ch.id,
                                    chapterNumber = translatedSoFar.size + 1,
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
                            detail = "Lote ${batchReport.batchIndex}/${batchReport.totalBatches} guardado (${translatedSoFar.size}/${pkg.chapters.size} cap.)",
                            completed = translatedSoFar.size,
                            total = pkg.chapters.size,
                            stageDurations = stageTimers,
                            forcePersist = true
                        )
                    }
                )
            }
            stageTimers[BackgroundTaskStage.TRANSLATING.name] = SystemClock.elapsedRealtime() - transStart

            ensureTaskRunningOrThrow(taskId)
            val buildStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                detail = "Empaquetando EPUB traducido (${translatedSoFar.size} cap.)...",
                completed = 0,
                total = translatedSoFar.size.coerceAtLeast(1),
                stageDurations = stageTimers,
                forcePersist = true
            )
            val domainTranslated = translatedSoFar.mapIndexed { idx, c ->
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
            val created = repository.createNovelEpubFromWeb(
                title = outTitle,
                author = pkg.author.ifBlank { task.author },
                summary = pkg.summary.ifBlank { task.summary },
                sourceUrl = "",
                seriesId = task.seriesId,
                chapters = domainTranslated
            )
            pkg.coverBytes?.takeIf { it.isNotEmpty() }?.let { coverBytes ->
                if (created.coverPath.isNotBlank()) {
                    runCatching { File(created.coverPath).writeBytes(coverBytes) }
                }
            }
            stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

            val valStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.VALIDATING_FINAL,
                detail = "Validando EPUB traducido...",
                completed = domainTranslated.size,
                total = domainTranslated.size,
                stageDurations = stageTimers,
                forcePersist = true
            )
            val epubSession = FileParserService.openEpubSession(context, created)
            if (epubSession == null || epubSession.chapters.isEmpty()) {
                throw IllegalStateException("El EPUB traducido no superó la validación offline.")
            }
            stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

            offlineStatusStore.recordComplete(created.id, created.pageCount, "")
            onRefreshStats()
            stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono

            updateTask(taskId, forcePersist = true) {
                it.copy(
                    stage = BackgroundTaskStage.SAVING_OFFLINE,
                    resumeFromStage = BackgroundTaskStage.SAVING_OFFLINE,
                    status = BackgroundTaskStatus.COMPLETED,
                    statusDetail = "EPUB traducido listo (${created.pageCount} cap.) · Original conservado",
                    completedUnits = created.pageCount,
                    totalUnits = created.pageCount,
                    createdMangaId = created.id,
                    completedAtMs = System.currentTimeMillis(),
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(0L),
                    stageDurationsMs = stageTimers.toMap()
                )
            }
            onNotifyMessage("EPUB traducido guardado: \"${created.title}\" (${created.pageCount} cap.)")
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
        updateTask(taskId, forcePersist = forcePersist) { current ->
            if (!isTokenActive(taskId) ||
                current.status == BackgroundTaskStatus.PAUSED ||
                current.status == BackgroundTaskStatus.CANCELLED ||
                current.status == BackgroundTaskStatus.COMPLETED
            ) {
                return@updateTask current
            }
            val nextBytes = when {
                absoluteBytes != null -> maxOf(current.bytesDownloaded, absoluteBytes)
                addBytes > 0L -> current.bytesDownloaded + addBytes
                else -> current.bytesDownloaded
            }
            val nowMono = SystemClock.elapsedRealtime()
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
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
        persistTasks(force = forcePersist)
    }

    private suspend fun persistTasks(force: Boolean = false) {
        val nowMono = SystemClock.elapsedRealtime()
        if (!force && (nowMono - lastPersistMonoMs.get() < 1000L)) return
        val snapshot = _tasks.value
        ioMutex.withLock {
            runCatching {
                AdaptiveResourceManager.writeAtomicText(tasksStateFile, json.encodeToString(snapshot))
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

    private suspend fun saveCheckpoint(payload: TaskCheckpointPayload) {
        val dir = File(tasksDir, payload.taskId).apply { mkdirs() }
        val file = File(dir, "checkpoint.json")
        checkpointMutex.withLock {
            runCatching {
                AdaptiveResourceManager.writeAtomicText(file, json.encodeToString(payload))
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
