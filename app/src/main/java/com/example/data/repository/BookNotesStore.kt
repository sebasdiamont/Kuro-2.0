package com.example.data.repository

import android.content.Context
import com.example.data.model.BookBookmark
import com.example.data.model.BookNote
import com.example.data.model.ReadingTimeStats
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
private data class ReaderNotesPayload(
    val bookmarks: List<BookBookmark> = emptyList(),
    val notes: List<BookNote> = emptyList(),
    val readingStats: List<ReadingTimeStats> = emptyList()
)

class BookNotesStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val storageFile: File = File(
        File(context.applicationContext.filesDir, "kuro_meta").apply { mkdirs() },
        "reader_notes_v1.json"
    )
    private val lock = Any()

    private val initial = loadFromDisk()
    private val _bookmarks = MutableStateFlow(initial.bookmarks)
    val bookmarks: StateFlow<List<BookBookmark>> = _bookmarks.asStateFlow()

    private val _notes = MutableStateFlow(initial.notes)
    val notes: StateFlow<List<BookNote>> = _notes.asStateFlow()

    private val _stats = MutableStateFlow(initial.readingStats.associateBy { it.mangaId })
    val stats: StateFlow<Map<String, ReadingTimeStats>> = _stats.asStateFlow()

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

    private fun loadFromDisk(): ReaderNotesPayload {
        return runCatching {
            if (!storageFile.exists()) return ReaderNotesPayload()
            val raw = storageFile.readText()
            if (raw.isBlank()) return ReaderNotesPayload()
            json.decodeFromString<ReaderNotesPayload>(raw)
        }.getOrDefault(ReaderNotesPayload())
    }

    private fun saveLocked() {
        runCatching {
            val payload = ReaderNotesPayload(
                bookmarks = _bookmarks.value,
                notes = _notes.value,
                readingStats = _stats.value.values.toList()
            )
            AdaptiveResourceManager.writeAtomicText(storageFile, json.encodeToString(payload))
        }
    }
}
