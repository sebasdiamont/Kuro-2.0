package com.example.data.reader

import android.content.Context
import com.example.data.model.TranslationProviderProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.Locale

@Serializable
enum class BookTranslationJobStatus {
    RUNNING,
    PAUSED,
    COMPLETED,
    PARTIAL,
    CANCELLED,
    FAILED
}

@Serializable
data class SavedChapterChunkProgress(
    val chunkIndex: Int,
    val status: String, // PENDING, DONE, FAILED
    val translatedMap: Map<String, String> = emptyMap(),
    val errorMessage: String? = null
)

@Serializable
data class SavedChapterTranslationCheckpoint(
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val totalChunks: Int = 0,
    val completedChunks: Int = 0,
    val totalSegments: Int = 0,
    val completedSegments: Int = 0,
    val chunks: List<SavedChapterChunkProgress> = emptyList(),
    val isCompleted: Boolean = false,
    val errorMessage: String? = null,
    val tailContextText: String = ""
)

@Serializable
data class BookTranslationJobState(
    val jobId: String,
    val bookId: String,
    val bookTitle: String,
    val sourceLang: String,
    val targetLang: String,
    val providerId: String,
    val providerFormatId: String,
    val engineLabel: String,
    val modelId: String,
    val chapterIndices: List<Int>,
    val completedChapterIndices: List<Int> = emptyList(),
    val failedChapters: Map<Int, String> = emptyMap(),
    val chapterCheckpoints: Map<Int, SavedChapterTranslationCheckpoint> = emptyMap(),
    val glossarySnapshot: Map<String, String> = emptyMap(),
    val lastContextExcerpt: String = "",
    val isMultiChapter: Boolean = false,
    val autoReplaceOriginal: Boolean = false,
    val totalBlocks: Int = 0,
    val completedBlocks: Int = 0,
    val cachedBlocks: Int = 0,
    val errorCount: Int = 0,
    val retryCount: Int = 0,
    val status: BookTranslationJobStatus = BookTranslationJobStatus.PAUSED,
    val summaryMessage: String? = null,
    val elapsedActiveMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val pendingChapterIndices: List<Int>
        get() {
            val doneSet = completedChapterIndices.toSet()
            return chapterIndices.filter { it !in doneSet }
        }

    val isResumable: Boolean
        get() = pendingChapterIndices.isNotEmpty() && status in setOf(
            BookTranslationJobStatus.PAUSED,
            BookTranslationJobStatus.PARTIAL,
            BookTranslationJobStatus.RUNNING, // Interrupted by process death/close
            BookTranslationJobStatus.CANCELLED,
            BookTranslationJobStatus.FAILED
        )

    val progressFraction: Float
        get() {
            if (totalBlocks > 0) {
                return (completedBlocks.toFloat() / totalBlocks.toFloat()).coerceIn(0f, 1f)
            }
            if (chapterIndices.isEmpty()) return 0f
            return (completedChapterIndices.size.toFloat() / chapterIndices.size.toFloat()).coerceIn(0f, 1f)
        }
}

@Serializable
private data class SegmentCacheShard(
    val entries: Map<String, String> = emptyMap()
)

data class BookCacheStats(
    val entryCount: Int,
    val totalBytes: Long,
    val resumableJobCount: Int
)

/**
 * Persistent, sharded disk cache for translated book segments plus atomic resumable job checkpoints.
 *
 * Uses kotlinx.serialization so it runs cleanly both on Android and in pure JVM unit tests.
 * Cache keys strictly include source language, target language, engine/provider/model identifier,
 * and SHA-256 of the normalized source text so switching engines or languages never mixes results.
 */
class BookTranslationCache(
    private val rootDir: File,
    private val maxMemoryEntries: Int = DEFAULT_MAX_MEMORY_ENTRIES,
    private val maxShardEntries: Int = DEFAULT_MAX_SHARD_ENTRIES
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "kuro_book_tx_cache"))

    private val segmentsDir: File = File(rootDir, "segments")
    private val jobsDir: File = File(rootDir, "jobs")
    private val lock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val memoryLru = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > maxMemoryEntries
    }

    private fun shardFile(scopeKey: String, bucket: String): File {
        val safeScope = sha256Hex(scopeKey).take(16)
        return File(File(segmentsDir, safeScope), "$bucket.json")
    }

    private fun jobFile(jobId: String): File {
        val safe = jobId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(96).ifBlank { "job" }
        return File(jobsDir, "$safe.json")
    }

    fun getSegment(
        sourceLang: String,
        targetLang: String,
        engineKey: String,
        sourceText: String
    ): String? {
        if (sourceText.isBlank()) return null
        val scope = buildScopeKey(sourceLang, targetLang, engineKey)
        val textHash = sha256Hex(normalizeForHash(sourceText))
        val fullKey = "$scope|$textHash"

        synchronized(lock) {
            memoryLru[fullKey]?.let { return it }
        }

        val bucket = textHash.take(2)
        val file = shardFile(scope, bucket)
        val loaded = readShard(file).entries[textHash] ?: return null
        synchronized(lock) {
            memoryLru[fullKey] = loaded
        }
        return loaded
    }

    fun getSegmentsBatch(
        sourceLang: String,
        targetLang: String,
        engineKey: String,
        textsById: Map<String, String>
    ): Map<String, String> {
        if (textsById.isEmpty()) return emptyMap()
        val scope = buildScopeKey(sourceLang, targetLang, engineKey)
        val result = LinkedHashMap<String, String>(textsById.size)
        val missesByBucket = LinkedHashMap<String, MutableList<Pair<String, String>>>()

        synchronized(lock) {
            for ((id, text) in textsById) {
                if (text.isBlank()) continue
                val textHash = sha256Hex(normalizeForHash(text))
                val fullKey = "$scope|$textHash"
                val memHit = memoryLru[fullKey]
                if (memHit != null) {
                    result[id] = memHit
                } else {
                    val bucket = textHash.take(2)
                    missesByBucket.getOrPut(bucket) { ArrayList() }.add(id to textHash)
                }
            }
        }

        if (missesByBucket.isEmpty()) return result

        val diskHits = ArrayList<Pair<String, String>>()
        for ((bucket, pairs) in missesByBucket) {
            val file = shardFile(scope, bucket)
            if (!file.exists()) continue
            val shard = readShard(file)
            if (shard.entries.isEmpty()) continue
            for ((id, textHash) in pairs) {
                val hit = shard.entries[textHash]
                if (!hit.isNullOrBlank()) {
                    result[id] = hit
                    diskHits.add("$scope|$textHash" to hit)
                }
            }
        }

        if (diskHits.isNotEmpty()) {
            synchronized(lock) {
                for ((fullKey, value) in diskHits) {
                    memoryLru[fullKey] = value
                }
            }
        }
        return result
    }

    fun putSegmentsBatch(
        sourceLang: String,
        targetLang: String,
        engineKey: String,
        sourceToTranslated: Map<String, String>
    ) {
        if (sourceToTranslated.isEmpty()) return
        val scope = buildScopeKey(sourceLang, targetLang, engineKey)
        val updatesByBucket = LinkedHashMap<String, MutableMap<String, String>>()

        synchronized(lock) {
            for ((sourceText, translated) in sourceToTranslated) {
                if (sourceText.isBlank() || translated.isBlank()) continue
                val textHash = sha256Hex(normalizeForHash(sourceText))
                val bucket = textHash.take(2)
                updatesByBucket.getOrPut(bucket) { LinkedHashMap() }[textHash] = translated
                memoryLru["$scope|$textHash"] = translated
            }
        }

        if (updatesByBucket.isEmpty()) return

        synchronized(lock) {
            for ((bucket, incoming) in updatesByBucket) {
                val file = shardFile(scope, bucket)
                val existing = LinkedHashMap(readShard(file).entries)
                existing.putAll(incoming)
                while (existing.size > maxShardEntries) {
                    val eldestKey = existing.entries.firstOrNull()?.key ?: break
                    existing.remove(eldestKey)
                }
                val encoded = json.encodeToString(SegmentCacheShard(entries = existing))
                writeTextAtomic(file, encoded)
            }
        }
    }

    fun saveJobState(state: BookTranslationJobState) {
        val updated = state.copy(updatedAtMs = System.currentTimeMillis())
        synchronized(lock) {
            val encoded = json.encodeToString(updated)
            writeTextAtomic(jobFile(updated.jobId), encoded)
        }
    }

    fun loadJobState(jobId: String): BookTranslationJobState? {
        synchronized(lock) {
            val file = jobFile(jobId)
            if (!file.exists()) return null
            return runCatching {
                json.decodeFromString(BookTranslationJobState.serializer(), file.readText(Charsets.UTF_8))
            }.getOrNull()
        }
    }

    fun loadLatestResumableJobForBook(bookId: String): BookTranslationJobState? {
        return listJobs()
            .filter { it.bookId == bookId && it.isResumable }
            .maxByOrNull { it.updatedAtMs }
    }

    fun listJobs(): List<BookTranslationJobState> {
        synchronized(lock) {
            if (!jobsDir.exists() || !jobsDir.isDirectory) return emptyList()
            return jobsDir.listFiles()
                .orEmpty()
                .filter { it.isFile && it.name.endsWith(".json") }
                .mapNotNull { f ->
                    runCatching {
                        json.decodeFromString(BookTranslationJobState.serializer(), f.readText(Charsets.UTF_8))
                    }.getOrNull()
                }
                .sortedByDescending { it.updatedAtMs }
        }
    }

    fun deleteJob(jobId: String) {
        synchronized(lock) {
            runCatching { jobFile(jobId).delete() }
            runCatching { File(jobsDir, "${jobFile(jobId).name}.tmp").delete() }
        }
    }

    fun deleteJobsForBook(bookId: String) {
        val matching = listJobs().filter { it.bookId == bookId }
        matching.forEach { deleteJob(it.jobId) }
    }

    fun getStats(): BookCacheStats {
        synchronized(lock) {
            var bytes = 0L
            var entries = 0
            if (segmentsDir.exists()) {
                segmentsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".json") }.forEach { f ->
                    bytes += f.length()
                    entries += readShard(f).entries.size
                }
            }
            val resumable = listJobs().count { it.isResumable }
            return BookCacheStats(entryCount = entries, totalBytes = bytes, resumableJobCount = resumable)
        }
    }

    fun clearSegmentCache() {
        synchronized(lock) {
            memoryLru.clear()
            runCatching { segmentsDir.deleteRecursively() }
        }
    }

    fun clearMemoryCache() {
        synchronized(lock) {
            memoryLru.clear()
        }
    }

    private fun readShard(file: File): SegmentCacheShard {
        if (!file.exists() || file.length() == 0L) return SegmentCacheShard()
        return runCatching {
            json.decodeFromString(SegmentCacheShard.serializer(), file.readText(Charsets.UTF_8))
        }.getOrElse { SegmentCacheShard() }
    }

    companion object {
        private const val DEFAULT_MAX_MEMORY_ENTRIES = 1200
        private const val DEFAULT_MAX_SHARD_ENTRIES = 350

        fun buildEngineKey(profile: TranslationProviderProfile, effectiveModel: String): String {
            val cleanModel = effectiveModel.trim().lowercase(Locale.ROOT)
            return "${profile.format.id}|${profile.id.trim()}|$cleanModel"
        }

        internal fun buildScopeKey(sourceLang: String, targetLang: String, engineKey: String): String {
            val src = sourceLang.trim().lowercase(Locale.ROOT).ifBlank { "auto" }
            val dst = targetLang.trim().lowercase(Locale.ROOT)
            return "v1|$src|$dst|${engineKey.trim()}"
        }

        internal fun normalizeForHash(text: String): String =
            text.trim().replace(Regex("[ \\t\\r\\n]+"), " ")

        internal fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        private val HEX_CHARS = "0123456789abcdef".toCharArray()

        internal fun writeTextAtomic(dest: File, content: String) {
            dest.parentFile?.mkdirs()
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (dest.exists() && !dest.delete()) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
                return
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }
    }
}
