package com.example.data.web

import android.content.Context
import com.example.data.model.SavedBatchChapterEntry
import com.example.data.model.SavedCrawlBatch
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.UUID

/**
 * Persistent multi-batch chapter selection manager.
 * Survives modal closes, tab switches, restarts, and reboots with atomic disk writes.
 */
class CrawlBatchStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val storageFile: File = File(
        File(context.applicationContext.filesDir, "kuro_batches").apply { mkdirs() },
        "batches_v1.json"
    )
    private val lock = Any()

    private val _batches = MutableStateFlow(loadFromDisk())
    val batches: StateFlow<List<SavedCrawlBatch>> = _batches.asStateFlow()

    fun batchesForSeriesUrl(sourceUrl: String): List<SavedCrawlBatch> {
        val norm = normalizeSourceKey(sourceUrl)
        return _batches.value.filter { normalizeSourceKey(it.sourceUrl) == norm }
    }

    fun saveBatch(
        sourceUrl: String,
        seriesTitle: String,
        batchName: String,
        targetType: String,
        chapters: List<SavedBatchChapterEntry>,
        deduplicateByCanonical: Boolean = true,
        existingBatchId: String? = null
    ): SavedCrawlBatch {
        synchronized(lock) {
            val cleanedChapters = if (deduplicateByCanonical) {
                val seen = LinkedHashSet<String>()
                chapters.filter { ch ->
                    val key = canonicalUrl(ch.canonicalUrl.ifBlank { ch.url })
                    seen.add(key)
                }
            } else {
                chapters
            }
            val now = System.currentTimeMillis()
            val prev = existingBatchId?.let { id -> _batches.value.firstOrNull { it.id == id } }
            val nextBatch = SavedCrawlBatch(
                id = prev?.id ?: UUID.randomUUID().toString(),
                sourceUrl = sourceUrl,
                seriesTitle = seriesTitle.ifBlank { "Obra web" },
                name = batchName.ifBlank { "Lote ${(_batches.value.size + 1)}" },
                targetType = targetType,
                chapters = cleanedChapters,
                createdAt = prev?.createdAt ?: now,
                updatedAt = now
            )
            val list = _batches.value.toMutableList()
            val idx = list.indexOfFirst { it.id == nextBatch.id }
            if (idx >= 0) list[idx] = nextBatch else list.add(0, nextBatch)
            _batches.value = list
            saveLocked(list)
            return nextBatch
        }
    }

    fun renameBatch(batchId: String, newName: String) {
        if (newName.isBlank()) return
        synchronized(lock) {
            val list = _batches.value.map {
                if (it.id == batchId) it.copy(name = newName.trim(), updatedAt = System.currentTimeMillis()) else it
            }
            _batches.value = list
            saveLocked(list)
        }
    }

    fun deleteBatch(batchId: String) {
        synchronized(lock) {
            val list = _batches.value.filterNot { it.id == batchId }
            _batches.value = list
            saveLocked(list)
        }
    }

    private fun loadFromDisk(): List<SavedCrawlBatch> {
        return runCatching {
            if (!storageFile.exists()) return emptyList()
            val raw = storageFile.readText()
            if (raw.isBlank()) return emptyList()
            json.decodeFromString<List<SavedCrawlBatch>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun saveLocked(list: List<SavedCrawlBatch>) {
        runCatching {
            AdaptiveResourceManager.writeAtomicText(storageFile, json.encodeToString(list))
        }
    }

    companion object {
        fun canonicalUrl(raw: String): String {
            return runCatching {
                val u = URI(raw.trim())
                val host = (u.host ?: "").lowercase(Locale.ROOT)
                val path = (u.rawPath ?: "").trimEnd('/')
                val query = u.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" } ?: ""
                "$host$path$query"
            }.getOrElse { raw.trim().lowercase(Locale.ROOT).substringBefore('#').trimEnd('/') }
        }

        fun normalizeSourceKey(raw: String): String {
            return canonicalUrl(raw).substringBefore('?')
        }
    }
}
