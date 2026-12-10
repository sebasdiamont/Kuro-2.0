package com.example.data.repository

import android.content.Context
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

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
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val metaFile: File = File(
        File(context.applicationContext.filesDir, "kuro_meta").apply { mkdirs() },
        "offline_status.json"
    )
    private val lock = Any()

    private val _records = MutableStateFlow<Map<String, OfflineCompletenessRecord>>(loadFromDisk())
    val records: StateFlow<Map<String, OfflineCompletenessRecord>> = _records.asStateFlow()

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

    private fun saveToDiskLocked(map: Map<String, OfflineCompletenessRecord>) {
        runCatching {
            AdaptiveResourceManager.writeAtomicText(metaFile, json.encodeToString(map.values.toList()))
        }
    }
}
