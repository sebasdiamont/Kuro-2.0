package com.example.data.editor

import android.content.Context
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class VideoEditorProjectsIndex(
    val activeProjectId: String? = null,
    val projects: List<VideoEditorProject> = emptyList()
)

class VideoEditorProjectStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val baseDir = File(context.applicationContext.filesDir, "kuro_editor").apply { mkdirs() }
    private val storeFile = File(baseDir, "projects_v1.json")
    private val lock = Any()

    private val _projects = MutableStateFlow<List<VideoEditorProject>>(emptyList())
    val projects: StateFlow<List<VideoEditorProject>> = _projects.asStateFlow()

    suspend fun loadOrCreateInitial(): Pair<List<VideoEditorProject>, VideoEditorProject> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val loaded = runCatching {
                if (storeFile.exists()) {
                    json.decodeFromString<VideoEditorProjectsIndex>(storeFile.readText(Charsets.UTF_8))
                } else null
            }.getOrNull()

            val list = loaded?.projects?.takeIf { it.isNotEmpty() } ?: listOf(VideoEditorProject())
            val active = list.firstOrNull { it.id == loaded?.activeProjectId } ?: list.first()
            _projects.value = list
            saveLocked(active.id, list)
            list to active
        }
    }

    suspend fun saveProject(project: VideoEditorProject) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val stamped = project.copy(updatedAtMs = System.currentTimeMillis())
            val current = _projects.value.toMutableList()
            val idx = current.indexOfFirst { it.id == stamped.id }
            if (idx >= 0) {
                current[idx] = stamped
            } else {
                current.add(0, stamped)
            }
            _projects.value = current
            saveLocked(stamped.id, current)
        }
    }

    suspend fun deleteProject(projectId: String): VideoEditorProject = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val remaining = _projects.value.filterNot { it.id == projectId }.ifEmpty {
                listOf(VideoEditorProject())
            }
            val nextActive = remaining.first()
            _projects.value = remaining
            saveLocked(nextActive.id, remaining)
            nextActive
        }
    }

    fun getTempExportDir(): File = File(baseDir, "exports").apply { mkdirs() }

    private fun saveLocked(activeProjectId: String?, list: List<VideoEditorProject>) {
        runCatching {
            val payload = VideoEditorProjectsIndex(
                activeProjectId = activeProjectId,
                projects = list.take(25)
            )
            AdaptiveResourceManager.writeAtomicText(storeFile, json.encodeToString(payload))
        }
    }
}
