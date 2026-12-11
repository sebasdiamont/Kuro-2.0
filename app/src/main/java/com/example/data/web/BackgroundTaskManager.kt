package com.example.data.web

import android.content.Context
import android.os.SystemClock
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.local.KuroDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.StagedWebChapter
import com.example.data.parser.FileParserService
import com.example.data.repository.FailedOfflineItem
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineStatusStore
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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
data class TaskCheckpointPayload(
    val taskId: String,
    val extractedNovelChapters: List<SerializedNovelChapterCheckpoint> = emptyList(),
    val translatedNovelChapters: List<SerializedNovelChapterCheckpoint> = emptyList(),
    val nextDownloadIndex: Int = 0,
    val failedChapterUrls: List<String> = emptyList(),
    val failedChapterReasons: Map<String, String> = emptyMap(),
    val lockedUrls: List<String> = emptyList(),
    val builtMangaId: String? = null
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
    val readingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val seriesId: String? = null,
    val sourceLang: String = "auto",
    val translateTargetLang: String? = null,
    val useAo3OfficialEpub: Boolean = false,
    val existingMangaId: String? = null,
    val backupFilePath: String? = null,
    val createdMangaId: String? = null,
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
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val ioMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausingTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val taskListeners = ConcurrentHashMap<String, (BackgroundBookTask) -> Unit>()
    private val speedTrackers = ConcurrentHashMap<String, Pair<Long, Long>>() // lastMonoMs to lastBytes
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
        persistTasks()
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

        // Duplicate-request guard: prevent spawning identical concurrent downloads
        val duplicate = _tasks.value.firstOrNull { t ->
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
        _tasks.update { listOf(initialTask) + it }
        scope.launch { persistTasks() }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "ENCOLADA",
            message = "Nueva tarea \"${initialTask.title}\" (${serializedLinks.size} cap., trad=${cleanLang ?: "no"}, src=${resolvedSource.id})"
        )
        launchTaskExecution(taskId, adGuardEnabled, existingManga)
        return initialTask
    }

    // Overload preserving exact parameter order with existing callers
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

    fun resumeOrRetryTask(taskId: String, adGuardEnabled: Boolean, existingMangaLookup: (String) -> MangaItem?) {
        val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (current.status == BackgroundTaskStatus.RUNNING) return
        pausingTaskIds.remove(taskId)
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
                    )
                } else it
            }
        }
        scope.launch { persistTasks() }
        KuroDiagnostics.record(
            operation = "background_tasks",
            stage = "REANUDAR",
            message = "Reanudando tarea \"${current.title}\" desde ${current.resumeFromStage.labelEs}"
        )
        launchTaskExecution(taskId, adGuardEnabled, existingManga)
    }

    fun pauseTask(taskId: String) {
        pausingTaskIds.add(taskId)
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch {
            updateTask(taskId) { task ->
                if (task.status == BackgroundTaskStatus.COMPLETED || task.status == BackgroundTaskStatus.CANCELLED) {
                    task
                } else {
                    task.copy(
                        status = BackgroundTaskStatus.PAUSED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Pausada · Reanudará desde ${task.resumeFromStage.labelEs}",
                        elapsedMs = (System.currentTimeMillis() - task.startedAtMs).coerceAtLeast(task.elapsedMs)
                    )
                }
            }
        }
    }

    fun switchTaskSource(taskId: String, sourceId: String) {
        val resolved = NovelAcquisitionSource.fromId(sourceId)
        scope.launch {
            updateTask(taskId) { task ->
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
        pausingTaskIds.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch {
            updateTask(taskId) { task ->
                task.copy(
                    status = BackgroundTaskStatus.CANCELLED,
                    currentSpeedBytesPerSec = 0L,
                    statusDetail = "Cancelada por el usuario",
                    elapsedMs = (System.currentTimeMillis() - task.startedAtMs).coerceAtLeast(0L)
                )
            }
            KuroDiagnostics.record(
                operation = "background_tasks",
                stage = "CANCELADA",
                message = "Tarea cancelada por el usuario: $taskId"
            )
        }
    }

    fun removeTask(taskId: String) {
        pausingTaskIds.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("kuro_dl_$taskId") }
        scope.launch {
            _tasks.update { it.filterNot { t -> t.id == taskId } }
            runCatching { File(tasksDir, taskId).deleteRecursively() }
            persistTasks()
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
            persistTasks()
        }
    }

    suspend fun onWorkerCancelled(taskId: String) {
        if (pausingTaskIds.remove(taskId)) {
            updateTask(taskId) {
                it.copy(
                    status = BackgroundTaskStatus.PAUSED,
                    currentSpeedBytesPerSec = 0L,
                    statusDetail = "Pausada · Reanudará desde ${it.resumeFromStage.labelEs}",
                    elapsedMs = (System.currentTimeMillis() - it.startedAtMs).coerceAtLeast(it.elapsedMs)
                )
            }
        } else {
            val cur = _tasks.value.firstOrNull { it.id == taskId }
            if (cur != null && cur.status != BackgroundTaskStatus.PAUSED && cur.status != BackgroundTaskStatus.COMPLETED) {
                updateTask(taskId) {
                    it.copy(
                        status = BackgroundTaskStatus.CANCELLED,
                        currentSpeedBytesPerSec = 0L,
                        statusDetail = "Cancelada"
                    )
                }
            }
        }
    }

    suspend fun executeTaskBlockingForWorker(
        taskId: String,
        adGuardEnabled: Boolean,
        onTaskUpdated: (BackgroundBookTask) -> Unit = {}
    ): BackgroundTaskStatus {
        ensureTasksLoaded()
        taskListeners[taskId] = onTaskUpdated
        speedTrackers.remove(taskId)
        return try {
            val task = _tasks.value.firstOrNull { it.id == taskId }
                ?: return BackgroundTaskStatus.FAILED
            val existingManga = task.existingMangaId?.let { eid ->
                repository.mangasFlow.firstOrNull()?.firstOrNull { it.id == eid }
            }
            executeTaskPipeline(taskId, adGuardEnabled, existingManga)
            _tasks.value.firstOrNull { it.id == taskId }?.status ?: BackgroundTaskStatus.COMPLETED
        } catch (_: CancellationException) {
            onWorkerCancelled(taskId)
            _tasks.value.firstOrNull { it.id == taskId }?.status ?: BackgroundTaskStatus.CANCELLED
        } catch (err: Throwable) {
            val curTask = _tasks.value.firstOrNull { it.id == taskId }
            val categorized = KuroDiagnostics.recordError(
                operation = "background_task",
                stage = curTask?.stage?.labelEs ?: "PIPELINE",
                throwable = err,
                contextNote = curTask?.title.orEmpty()
            )
            updateTask(taskId) {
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

        // In-process fallback only when WorkManager is uninitialized (e.g., isolated JVM unit test)
        activeJobs[taskId]?.cancel()
        val job = scope.launch {
            try {
                executeTaskPipeline(taskId, adGuardEnabled, existingManga)
            } catch (_: CancellationException) {
                onWorkerCancelled(taskId)
            } catch (err: Throwable) {
                val curTask = _tasks.value.firstOrNull { it.id == taskId }
                val categorized = KuroDiagnostics.recordError(
                    operation = "background_task",
                    stage = curTask?.stage?.labelEs ?: "PIPELINE",
                    throwable = err,
                    contextNote = curTask?.title.orEmpty()
                )
                updateTask(taskId) {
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

    private suspend fun executeTaskPipeline(
        taskId: String,
        adGuardEnabled: Boolean,
        existingManga: MangaItem?
    ) {
        val pipelineStartMono = SystemClock.elapsedRealtime()
        var task = _tasks.value.firstOrNull { it.id == taskId } ?: return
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

        // Stage 1: ANALYZING_SOURCE
        if (resumeStage.stepIndex <= BackgroundTaskStage.ANALYZING_SOURCE.stepIndex) {
            val s1Start = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.ANALYZING_SOURCE,
                detail = if (task.useAo3OfficialEpub) {
                    "Obra AO3 sin traducción: descarga EPUB oficial directa"
                } else {
                    "Analizando ${task.links.size} capítulo(s) en ${task.siteName} (concurrencia ${resourceProfile.novelExtractConcurrency}x)"
                },
                completed = 0,
                total = task.links.size.coerceAtLeast(1),
                stageDurations = stageTimers
            )
            stageTimers[BackgroundTaskStage.ANALYZING_SOURCE.name] = SystemClock.elapsedRealtime() - s1Start
        }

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
                stageDurations = stageTimers
            )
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
                stageDurations = stageTimers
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
            updateTask(taskId) {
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
            // Stages 2..4: Bounded-concurrent HTTP-first Extraction & Cleaning with chunk checkpoints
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
                remainingIndices.chunked(chunkBatchSize).forEach { idxBatch ->
                    val batchStart = SystemClock.elapsedRealtime()
                    updateStage(
                        taskId = taskId,
                        stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                        detail = "Descarga rápida (${concurrency}x) · bloques hasta ${idxBatch.last() + 1}/${task.links.size}",
                        completed = doneCounter.get(),
                        total = task.links.size,
                        failed = failedUrls.size,
                        stageDurations = stageTimers
                    )

                    val batchOutcomes = coroutineScope {
                        idxBatch.map { idx ->
                            async {
                                val link = task.links[idx]
                                if (link.isLocked) {
                                    Triple(idx, link, WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:" + link.lockReason.ifBlank { "Capítulo bloqueado/VIP" }))
                                } else {
                                    sem.withPermit {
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
                                        val chBytes = res.chapter?.htmlBody?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
                                        val done = doneCounter.incrementAndGet()
                                        if (done % concurrency == 0 || done == task.links.size || chBytes > 0L) {
                                            updateStage(
                                                taskId = taskId,
                                                stage = BackgroundTaskStage.EXTRACTING_CLEANING,
                                                detail = "Extrayendo y limpiando $done/${task.links.size}...",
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
                    stageDurations = stageTimers
                )
                stageTimers[BackgroundTaskStage.VERIFYING_DOWNLOAD.name] = SystemClock.elapsedRealtime() - verStart

                if (extracted.isEmpty()) {
                    throw IllegalStateException("No se pudo extraer ningún capítulo legible (${failedUrls.size} fallidos, ${lockedUrls.size} bloqueados).")
                }
            }

            // Stage 5: BACKING_UP_ORIGINAL
            if (existingManga != null && resumeStage.stepIndex <= BackgroundTaskStage.BACKING_UP_ORIGINAL.stepIndex) {
                val bakStart = SystemClock.elapsedRealtime()
                updateStage(
                    taskId = taskId,
                    stage = BackgroundTaskStage.BACKING_UP_ORIGINAL,
                    detail = "Creando copia de respaldo antes de actualizar...",
                    completed = 0,
                    total = 1,
                    stageDurations = stageTimers
                )
                backupOriginalBookIfPresent(taskId, existingManga)
                stageTimers[BackgroundTaskStage.BACKING_UP_ORIGINAL.name] = SystemClock.elapsedRealtime() - bakStart
            }

            // Stage 6: TRANSLATING (Unified Grouped Document Translation with batch checkpointing)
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
                        stageDurations = stageTimers
                    )
                    WebTranslatorService.translateChaptersAsGroupedDocument(
                        chapters = remaining,
                        sourceLang = task.sourceLang,
                        targetLang = targetLang,
                        batchCharLimit = freshProfile.translationBatchChars,
                        maxConcurrency = freshProfile.translationConcurrency,
                        onProgress = { p ->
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
                        },
                        onBatchComplete = { batchReport ->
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
                                stageDurations = stageTimers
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

            // Stage 7: BUILDING_EPUB_CBZ
            val buildStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                detail = "Generando EPUB offline atómico (${finalChapters.size} capítulos)...",
                completed = 0,
                total = finalChapters.size,
                stageDurations = stageTimers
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

            // Stage 8: VALIDATING_FINAL
            val valStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.VALIDATING_FINAL,
                detail = "Verificando EPUB offline sin conexión...",
                completed = finalChapters.size,
                total = finalChapters.size,
                stageDurations = stageTimers
            )
            val session = FileParserService.openEpubSession(context, created)
            if (session == null || session.chapters.isEmpty()) {
                restoreBackupIfNeeded(taskId)
                throw IllegalStateException("La validación offline del EPUB falló. Se conservó la versión original.")
            }
            stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

            // Stage 9: SAVING_OFFLINE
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
            updateTask(taskId) {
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
            // MANGA background pipeline: HTTP-first fast extraction with adaptive concurrency (4x-10x), WebView fallback capped at 2x
            val scanStart = SystemClock.elapsedRealtime()
            val scanConc = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context, activeHeavyOperations = 1)
            val sem = Semaphore(scanConc)
            val doneCounter = AtomicInteger(0)

            val outcomes = coroutineScope {
                task.links.mapIndexed { idx, link ->
                    async {
                        if (link.isLocked) {
                            Triple(
                                idx,
                                link,
                                WebSeriesCrawler.CrawledChapterMangaResult(null, link.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
                            )
                        } else {
                            sem.withPermit {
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
                                val done = doneCounter.incrementAndGet()
                                updateStage(
                                    taskId = taskId,
                                    stage = BackgroundTaskStage.DOWNLOADING_CONTENT,
                                    detail = "Escaneando imágenes (${scanConc}x) $done/${task.links.size}: ${link.title}",
                                    completed = done,
                                    total = task.links.size,
                                    stageDurations = stageTimers
                                )
                                Triple(idx, link, res)
                            }
                        }
                    }
                }.awaitAll()
            }.sortedBy { it.first }

            val staged = mutableListOf<StagedWebChapter>()
            val failedItems = mutableListOf<FailedOfflineItem>()
            outcomes.forEach { (idx, link, res) ->
                if (res.stagedChapter != null) {
                    staged.add(res.stagedChapter.copy(chapterNumber = staged.size + 1))
                } else {
                    failedItems.add(
                        FailedOfflineItem(
                            index = link.index.takeIf { it > 0 } ?: (idx + 1),
                            title = link.title,
                            url = link.url,
                            reason = res.skippedReason ?: "Sin imágenes",
                            isChapter = true
                        )
                    )
                }
            }
            stageTimers[BackgroundTaskStage.DOWNLOADING_CONTENT.name] = SystemClock.elapsedRealtime() - scanStart
            if (staged.isEmpty()) {
                throw IllegalStateException("No se encontraron imágenes descargables en ningún capítulo.")
            }

            if (existingManga != null) {
                backupOriginalBookIfPresent(taskId, existingManga)
            }

            val buildStart = SystemClock.elapsedRealtime()
            val totalImgs = staged.sumOf { it.images.size }.coerceAtLeast(1)
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                detail = "Descargando $totalImgs páginas (${resourceProfile.mangaImageConcurrency}x) y creando CBZ...",
                completed = 0,
                total = totalImgs,
                failed = failedItems.size,
                stageDurations = stageTimers
            )
            val downloadedBytesCounter = AtomicLong(0L)
            val buildResult = repository.createMultiChapterMangaFromWebWithReport(
                title = task.title,
                author = task.author,
                readingDirection = task.readingDirection,
                seriesId = task.seriesId,
                chapters = staged,
                onProgress = { done, tot ->
                    if (done % 3 == 0 || done == tot) {
                        scope.launch {
                            updateStage(
                                taskId = taskId,
                                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                                detail = "Descargando páginas $done/$tot...",
                                completed = done,
                                total = tot.coerceAtLeast(1),
                                failed = failedItems.size,
                                stageDurations = stageTimers
                            )
                        }
                    }
                },
                onBytesProgress = { delta ->
                    val totalB = downloadedBytesCounter.addAndGet(delta)
                    val lastMono = speedTrackers[taskId]?.first ?: 0L
                    val nowMono = SystemClock.elapsedRealtime()
                    if (nowMono - lastMono >= 450L) {
                        scope.launch {
                            updateStage(
                                taskId = taskId,
                                stage = BackgroundTaskStage.BUILDING_EPUB_CBZ,
                                detail = _tasks.value.firstOrNull { it.id == taskId }?.statusDetail
                                    ?: "Descargando páginas...",
                                completed = _tasks.value.firstOrNull { it.id == taskId }?.completedUnits ?: 0,
                                total = totalImgs,
                                failed = failedItems.size,
                                stageDurations = stageTimers,
                                absoluteBytes = totalB
                            )
                        }
                    }
                }
            )
            val created = buildResult.manga
                ?: throw IllegalStateException("Falló la descarga de todas las imágenes (${buildResult.failedImages.size}).")
            stageTimers[BackgroundTaskStage.BUILDING_EPUB_CBZ.name] = SystemClock.elapsedRealtime() - buildStart

            val valStart = SystemClock.elapsedRealtime()
            updateStage(
                taskId = taskId,
                stage = BackgroundTaskStage.VALIDATING_FINAL,
                detail = "Verificando archivo CBZ offline...",
                completed = buildResult.savedCount,
                total = buildResult.requestedCount.coerceAtLeast(1),
                stageDurations = stageTimers
            )
            val session = runCatching { FileParserService.openReaderSession(context, created) }.getOrNull()
            val validPages = session?.totalPageCount ?: 0
            runCatching { session?.close() }
            if (session == null || validPages <= 0) {
                restoreBackupIfNeeded(taskId)
                throw IllegalStateException("El archivo CBZ generado falló la validación de lectura offline.")
            }
            stageTimers[BackgroundTaskStage.VALIDATING_FINAL.name] = SystemClock.elapsedRealtime() - valStart

            val firstCh = staged.first()
            val allFailed = failedItems + buildResult.failedImages.mapIndexed { idx, img ->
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
                    referer = firstCh.pageUrl,
                    userAgent = firstCh.userAgent,
                    cookies = firstCh.cookies
                )
            }
            onRefreshStats()
            stageTimers["TOTAL"] = SystemClock.elapsedRealtime() - pipelineStartMono
            updateTask(taskId) {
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
            updateTask(taskId) { it.copy(backupFilePath = backupFile.absolutePath) }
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
        absoluteBytes: Long? = null
    ) {
        updateTask(taskId) { current ->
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

    private suspend fun updateTask(taskId: String, transform: (BackgroundBookTask) -> BackgroundBookTask) {
        var updatedSnapshot: BackgroundBookTask? = null
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) {
                    transform(it).also { next -> updatedSnapshot = next }
                } else it
            }
        }
        updatedSnapshot?.let { snap -> taskListeners[taskId]?.invoke(snap) }
        persistTasks()
    }

    private suspend fun persistTasks() {
        val snapshot = _tasks.value
        ioMutex.withLock {
            runCatching {
                AdaptiveResourceManager.writeAtomicText(tasksStateFile, json.encodeToString(snapshot))
            }
        }
    }

    private suspend fun loadCheckpoint(taskId: String): TaskCheckpointPayload {
        val file = File(File(tasksDir, taskId), "checkpoint.json")
        return ioMutex.withLock {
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
        ioMutex.withLock {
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
        // Keep singleton scope alive for active WorkManager background downloads; only detach ViewModel hooks.
        detachUi()
    }
}
