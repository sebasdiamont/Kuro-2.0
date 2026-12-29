package com.example.data.repository

import android.content.Context
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
data class FailedOfflineItem(
    val index: Int,
    val title: String,
    val url: String = "",
    val reason: String = "",
    val isChapter: Boolean = true
)

@Serializable
data class OfflineCompletenessRecord(
    val mangaId: String,
    val isComplete: Boolean,
    val downloadedCount: Int,
    val expectedCount: Int,
    val originalResCount: Int = 0,
    val smallOnlyCount: Int = 0,
    val sourceUrl: String = "",
    val lastError: String = "",
    val referer: String = "",
    val userAgent: String = "",
    val cookies: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val failedItems: List<FailedOfflineItem> = emptyList()
)

class OfflineStatusStore(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val metaFile: File by lazy {
        File(
            File(appContext.filesDir, "kuro_meta").apply { mkdirs() },
            "offline_status.json"
        )
    }
    private val lock = Any()

    private val ioDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kuro-offline-store-io").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var warmUpCompleted = false
    @Volatile
    private var hasPendingLocalMutation = false
    private val savePending = AtomicBoolean(false)
    private val saveRunning = AtomicBoolean(false)

    private val _records = MutableStateFlow<Map<String, OfflineCompletenessRecord>>(emptyMap())
    val records: StateFlow<Map<String, OfflineCompletenessRecord>> = _records.asStateFlow()

    private val initialLoadJob = ioScope.launch { warmUpInternal() }

    suspend fun awaitWarmUp() {
        initialLoadJob.join()
    }

    private fun warmUpInternal() {
        if (warmUpCompleted) return
        val disk = loadFromDisk()
        synchronized(lock) {
            if (!warmUpCompleted) {
                if (!hasPendingLocalMutation) {
                    _records.value = disk
                } else {
                    val merged = disk.toMutableMap()
                    merged.putAll(_records.value)
                    _records.value = merged
                }
                warmUpCompleted = true
            }
        }
    }

    fun getRecord(mangaId: String): OfflineCompletenessRecord? = _records.value[mangaId]

    fun upsert(record: OfflineCompletenessRecord) {
        synchronized(lock) {
            val next = _records.value.toMutableMap()
            next[record.mangaId] = record
            _records.value = next
            saveToDiskLocked(next)
        }
    }

    fun recordComplete(
        mangaId: String,
        expectedUnits: Int,
        sourceUrl: String = "",
        originalResCount: Int = 0,
        smallOnlyCount: Int = 0
    ) {
        upsert(
            OfflineCompletenessRecord(
                mangaId = mangaId,
                isComplete = true,
                downloadedCount = expectedUnits,
                expectedCount = expectedUnits,
                originalResCount = originalResCount,
                smallOnlyCount = smallOnlyCount,
                sourceUrl = sourceUrl,
                lastError = "",
                failedItems = emptyList()
            )
        )
    }

    fun recordPartial(
        mangaId: String,
        savedUnits: Int,
        expectedUnits: Int,
        failedItems: List<FailedOfflineItem>,
        sourceUrl: String = "",
        originalResCount: Int = 0,
        smallOnlyCount: Int = 0,
        lastError: String = "",
        referer: String = "",
        userAgent: String = "",
        cookies: String = ""
    ) {
        upsert(
            OfflineCompletenessRecord(
                mangaId = mangaId,
                isComplete = failedItems.isEmpty() && savedUnits >= expectedUnits,
                downloadedCount = savedUnits,
                expectedCount = expectedUnits,
                originalResCount = originalResCount,
                smallOnlyCount = smallOnlyCount,
                sourceUrl = sourceUrl,
                lastError = lastError.ifBlank {
                    failedItems.firstOrNull()?.reason.orEmpty()
                },
                referer = referer,
                userAgent = userAgent,
                cookies = cookies,
                failedItems = failedItems
            )
        )
    }

    fun remove(mangaId: String) {
        synchronized(lock) {
            if (!_records.value.containsKey(mangaId)) return
            val next = _records.value.toMutableMap()
            next.remove(mangaId)
            _records.value = next
            saveToDiskLocked(next)
        }
    }

    private fun loadFromDisk(): Map<String, OfflineCompletenessRecord> {
        return runCatching {
            if (!metaFile.exists()) return emptyMap()
            val text = metaFile.readText()
            if (text.isBlank()) return emptyMap()
            val list = json.decodeFromString<List<OfflineCompletenessRecord>>(text)
            list.associateBy { it.mangaId }
        }.getOrDefault(emptyMap())
    }

    private fun saveToDiskLocked(@Suppress("UNUSED_PARAMETER") map: Map<String, OfflineCompletenessRecord>) {
        hasPendingLocalMutation = true
        savePending.set(true)
        scheduleSaveDrain()
    }

    private fun scheduleSaveDrain() {
        if (saveRunning.compareAndSet(false, true)) {
            ioScope.launch { drainSaves() }
        }
    }

    private suspend fun drainSaves() {
        try {
            while (savePending.getAndSet(false)) {
                val snapshot = synchronized(lock) { _records.value.values.toList() }
                runCatching {
                    AdaptiveResourceManager.writeAtomicText(metaFile, json.encodeToString(snapshot))
                }
            }
        } finally {
            saveRunning.set(false)
            if (savePending.get()) {
                scheduleSaveDrain()
            }
        }
    }
}
