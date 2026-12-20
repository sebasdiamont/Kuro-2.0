package com.example.data.repository

import android.content.Context
import com.example.data.model.BookBookmark
import com.example.data.model.BookNote
import com.example.data.model.ReadingTimeStats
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
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
private data class ReaderNotesPayload(
    val bookmarks: List<BookBookmark> = emptyList(),
    val notes: List<BookNote> = emptyList(),
    val readingStats: List<ReadingTimeStats> = emptyList()
)

class BookNotesStore(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val storageFile: File by lazy {
        File(
            File(appContext.filesDir, "kuro_meta").apply { mkdirs() },
            "reader_notes_v1.json"
        )
    }
    private val lock = Any()

    private val ioDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kuro-notes-store-io").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var warmUpCompleted = false
    @Volatile
    private var hasPendingLocalMutation = false
    private val savePending = AtomicBoolean(false)
    private val saveRunning = AtomicBoolean(false)

    private val _bookmarks = MutableStateFlow<List<BookBookmark>>(emptyList())
    val bookmarks: StateFlow<List<BookBookmark>> = _bookmarks.asStateFlow()

    private val _notes = MutableStateFlow<List<BookNote>>(emptyList())
    val notes: StateFlow<List<BookNote>> = _notes.asStateFlow()

    private val _stats = MutableStateFlow<Map<String, ReadingTimeStats>>(emptyMap())
    val stats: StateFlow<Map<String, ReadingTimeStats>> = _stats.asStateFlow()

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
                    _bookmarks.value = disk.bookmarks
                    _notes.value = disk.notes
                    _stats.value = disk.readingStats.associateBy { it.mangaId }
                } else {
                    val bIds = _bookmarks.value.mapTo(HashSet()) { it.id }
                    val nIds = _notes.value.mapTo(HashSet()) { it.id }
                    _bookmarks.value = _bookmarks.value + disk.bookmarks.filter { it.id !in bIds }
                    _notes.value = _notes.value + disk.notes.filter { it.id !in nIds }
                    val mergedStats = disk.readingStats.associateBy { it.mangaId }.toMutableMap()
                    _stats.value.forEach { (k, v) ->
                        val prev = mergedStats[k]
                        mergedStats[k] = if (prev != null) {
                            v.copy(totalReadingSeconds = prev.totalReadingSeconds + v.totalReadingSeconds)
                        } else v
                    }
                    _stats.value = mergedStats
                }
                warmUpCompleted = true
            }
        }
    }

    fun addBookmark(
        mangaId: String,
        chapterIndex: Int,
        chapterTitle: String,
        scrollRatio: Float = 0f,
        label: String = ""
    ) {
        synchronized(lock) {
            val item = BookBookmark(
                id = UUID.randomUUID().toString(),
                mangaId = mangaId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                scrollRatio = scrollRatio.coerceIn(0f, 1f),
                label = label.ifBlank { "Cap. ${chapterIndex + 1}" }
            )
            _bookmarks.value = listOf(item) + _bookmarks.value
            saveLocked()
        }
    }

    fun removeBookmark(id: String) {
        synchronized(lock) {
            _bookmarks.value = _bookmarks.value.filterNot { it.id == id }
            saveLocked()
        }
    }

    fun addNote(
        mangaId: String,
        chapterIndex: Int,
        chapterTitle: String,
        excerpt: String,
        noteText: String
    ) {
        if (noteText.isBlank() && excerpt.isBlank()) return
        synchronized(lock) {
            val item = BookNote(
                id = UUID.randomUUID().toString(),
                mangaId = mangaId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                excerpt = excerpt.take(400),
                note = noteText.trim()
            )
            _notes.value = listOf(item) + _notes.value
            saveLocked()
        }
    }

    fun deleteNote(id: String) {
        synchronized(lock) {
            _notes.value = _notes.value.filterNot { it.id == id }
            saveLocked()
        }
    }

    fun recordReadingSeconds(mangaId: String, deltaSeconds: Long) {
        if (deltaSeconds <= 0L) return
        synchronized(lock) {
            val cur = _stats.value[mangaId] ?: ReadingTimeStats(mangaId = mangaId)
            val next = cur.copy(
                totalReadingSeconds = cur.totalReadingSeconds + deltaSeconds,
                lastSessionSeconds = deltaSeconds,
                updatedAt = System.currentTimeMillis()
            )
            val map = _stats.value.toMutableMap()
            map[mangaId] = next
            _stats.value = map
            saveLocked()
        }
    }

    fun deleteForManga(mangaId: String) {
        synchronized(lock) {
            _bookmarks.value = _bookmarks.value.filterNot { it.mangaId == mangaId }
            _notes.value = _notes.value.filterNot { it.mangaId == mangaId }
            if (_stats.value.containsKey(mangaId)) {
                val map = _stats.value.toMutableMap()
                map.remove(mangaId)
                _stats.value = map
            }
            saveLocked()
        }
    }

    fun getAllNotes(): List<BookNote> = synchronized(lock) { _notes.value }

    fun getAllBookmarks(): List<BookBookmark> = synchronized(lock) { _bookmarks.value }

    fun mergeNotes(incoming: List<BookNote>) {
        if (incoming.isEmpty()) return
        synchronized(lock) {
            val existingIds = _notes.value.mapTo(HashSet()) { it.id }
            val additions = incoming.filter { it.id !in existingIds }
            if (additions.isNotEmpty()) {
                _notes.value = _notes.value + additions
                saveLocked()
            }
        }
    }

    fun mergeBookmarks(incoming: List<BookBookmark>) {
        if (incoming.isEmpty()) return
        synchronized(lock) {
            val existingIds = _bookmarks.value.mapTo(HashSet()) { it.id }
            val additions = incoming.filter { it.id !in existingIds }
            if (additions.isNotEmpty()) {
                _bookmarks.value = _bookmarks.value + additions
                saveLocked()
            }
        }
    }

    private fun loadFromDisk(): ReaderNotesPayload {
        return runCatching {
            if (!storageFile.exists()) return ReaderNotesPayload()
            val raw = storageFile.readText()
            if (raw.isBlank()) return ReaderNotesPayload()
            json.decodeFromString<ReaderNotesPayload>(raw)
        }.getOrDefault(ReaderNotesPayload())
    }

    private fun saveLocked() {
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
                val payload = synchronized(lock) {
                    ReaderNotesPayload(
                        bookmarks = _bookmarks.value,
                        notes = _notes.value,
                        readingStats = _stats.value.values.toList()
                    )
                }
                runCatching {
                    AdaptiveResourceManager.writeAtomicText(storageFile, json.encodeToString(payload))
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
