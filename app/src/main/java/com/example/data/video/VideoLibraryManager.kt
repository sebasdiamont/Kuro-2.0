package com.example.data.video

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
private data class VideoCatalogPayload(
    val folders: List<VideoFolder> = emptyList(),
    val videos: List<VideoItem> = emptyList()
)

class VideoLibraryManager(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val baseDir by lazy { File(context.applicationContext.filesDir, "kuro_videos").apply { mkdirs() } }
    private val filesDir by lazy { File(baseDir, "files").apply { mkdirs() } }
    private val thumbsDir by lazy { File(baseDir, "thumbs").apply { mkdirs() } }
    private val catalogFile by lazy { File(baseDir, "catalog_v1.json") }
    private val lock = Any()

    private val ioDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kuro-video-store-io").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var warmUpCompleted = false
    @Volatile
    private var hasPendingLocalMutation = false
    private val savePending = AtomicBoolean(false)
    private val saveRunning = AtomicBoolean(false)

    private val _folders = MutableStateFlow<List<VideoFolder>>(emptyList())
    val folders: StateFlow<List<VideoFolder>> = _folders.asStateFlow()

    private val _videos = MutableStateFlow<List<VideoItem>>(emptyList())
    val videos: StateFlow<List<VideoItem>> = _videos.asStateFlow()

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
                    _folders.value = disk.folders
                    _videos.value = disk.videos
                } else {
                    val existingFolderIds = _folders.value.mapTo(HashSet()) { it.id }
                    val existingVideoIds = _videos.value.mapTo(HashSet()) { it.id }
                    _folders.value = _folders.value + disk.folders.filter { it.id !in existingFolderIds }
                    _videos.value = _videos.value + disk.videos.filter { it.id !in existingVideoIds }
                }
                warmUpCompleted = true
            }
        }
    }

    suspend fun importVideos(
        uris: List<Uri>,
        mode: VideoStorageMode,
        folderId: String? = null
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val added = mutableListOf<VideoItem>()
        for (uri in uris) {
            runCatching {
                if (mode == VideoStorageMode.REFERENCE) {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
                val (displayName, reportedSize) = queryNameAndSize(uri)
                val id = "vid_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "$id.mp4" }

                var internalPath: String? = null
                var finalSize = reportedSize
                if (mode == VideoStorageMode.INTERNAL) {
                    val dest = File(filesDir, "${id}_$safeName")
                    val buf = ByteArray(1024 * 1024)
                    AdaptiveResourceManager.writeFileAtomically(
                        targetFile = dest,
                        validateStaging = { f -> f.exists() && f.length() > 0L }
                    ) { tmp ->
                        context.contentResolver.openInputStream(uri)?.use { inp ->
                            FileOutputStream(tmp).buffered(1024 * 1024).use { out ->
                                var n = inp.read(buf)
                                while (n >= 0) {
                                    out.write(buf, 0, n)
                                    n = inp.read(buf)
                                }
                                out.flush()
                            }
                        } ?: error("No se pudo abrir el vídeo seleccionado.")
                    }
                    internalPath = dest.absolutePath
                    finalSize = dest.length()
                }

                val thumbFile = File(thumbsDir, "${id}.jpg")
                val meta = extractVideoMetadata(
                    uri = uri,
                    internalFile = internalPath?.let { File(it) },
                    thumbDest = thumbFile
                )

                val item = VideoItem(
                    id = id,
                    title = displayName.substringBeforeLast('.').ifBlank { "Vídeo" },
                    originalFilename = displayName,
                    folderId = folderId,
                    storageMode = mode,
                    fileUri = if (mode == VideoStorageMode.REFERENCE) uri.toString() else null,
                    internalPath = internalPath,
                    thumbnailPath = if (thumbFile.exists()) thumbFile.absolutePath else null,
                    durationMs = meta.durationMs,
                    width = meta.width,
                    height = meta.height,
                    fileSize = finalSize
                )
                added.add(item)
            }.onFailure { err ->
                KuroDiagnostics.recordError("video_import", "IMPORT_VIDEO", err)
            }
        }
        if (added.isNotEmpty()) {
            synchronized(lock) {
                _videos.value = added + _videos.value
                saveLocked()
            }
        }
        added
    }

    suspend fun importVideoFile(
        sourceFile: File,
        displayFilename: String,
        folderId: String? = null,
        moveIfPossible: Boolean = false
    ): Result<VideoItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.length() > 0L) {
                "El archivo de vídeo descargado está vacío."
            }
            val id = "vid_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val cleanName = displayFilename.ifBlank { sourceFile.name }
            val safeName = cleanName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "$id.mp4" }
            val dest = File(filesDir, "${id}_$safeName")
            val movedDirectly = if (moveIfPossible) runCatching { sourceFile.renameTo(dest) }.getOrDefault(false) else false
            if (!movedDirectly) {
                val buf = ByteArray(1024 * 1024)
                AdaptiveResourceManager.writeFileAtomically(
                    targetFile = dest,
                    validateStaging = { f -> f.exists() && f.length() > 0L }
                ) { tmp ->
                    sourceFile.inputStream().use { inp ->
                        FileOutputStream(tmp).buffered(1024 * 1024).use { out ->
                            var n = inp.read(buf)
                            while (n >= 0) {
                                out.write(buf, 0, n)
                                n = inp.read(buf)
                            }
                            out.flush()
                        }
                    }
                }
                if (moveIfPossible) {
                    runCatching { sourceFile.delete() }
                }
            }

            val thumbFile = File(thumbsDir, "${id}.jpg")
            val meta = extractVideoMetadata(
                uri = Uri.fromFile(dest),
                internalFile = dest,
                thumbDest = thumbFile
            )
            val item = VideoItem(
                id = id,
                title = cleanName.substringBeforeLast('.').ifBlank { "Vídeo descargado" },
                originalFilename = cleanName,
                folderId = folderId,
                storageMode = VideoStorageMode.INTERNAL,
                fileUri = null,
                internalPath = dest.absolutePath,
                thumbnailPath = if (thumbFile.exists() && thumbFile.length() > 0L) thumbFile.absolutePath else null,
                durationMs = meta.durationMs,
                width = meta.width,
                height = meta.height,
                fileSize = dest.length()
            )
            synchronized(lock) {
                _videos.value = listOf(item) + _videos.value
                saveLocked()
            }
            item
        }.onFailure { err ->
            KuroDiagnostics.recordError("video_import_file", "IMPORT_VIDEO_FILE", err)
        }
    }

    fun createFolder(name: String): VideoFolder {
        val clean = name.trim().ifBlank { "Carpeta de vídeos" }
        val folder = VideoFolder(id = "vfolder_${UUID.randomUUID().toString().take(8)}", name = clean)
        synchronized(lock) {
            _folders.value = _folders.value + folder
            saveLocked()
        }
        return folder
    }

    fun deleteFolder(folderId: String) {
        synchronized(lock) {
            _folders.value = _folders.value.filterNot { it.id == folderId }
            _videos.value = _videos.value.map { if (it.folderId == folderId) it.copy(folderId = null) else it }
            saveLocked()
        }
    }

    fun renameVideo(videoId: String, newTitle: String) {
        if (newTitle.isBlank()) return
        synchronized(lock) {
            _videos.value = _videos.value.map {
                if (it.id == videoId) it.copy(title = newTitle.trim()) else it
            }
            saveLocked()
        }
    }

    fun moveVideosToFolder(videoIds: Set<String>, folderId: String?) {
        synchronized(lock) {
            _videos.value = _videos.value.map {
                if (it.id in videoIds) it.copy(folderId = folderId) else it
            }
            saveLocked()
        }
    }

    fun updatePlaybackPosition(videoId: String, positionMs: Long, durationMs: Long = 0L) {
        synchronized(lock) {
            _videos.value = _videos.value.map {
                if (it.id == videoId) {
                    it.copy(
                        lastPositionMs = positionMs.coerceAtLeast(0L),
                        durationMs = if (durationMs > 0L) durationMs else it.durationMs,
                        lastPlayedAt = System.currentTimeMillis()
                    )
                } else it
            }
            saveLocked()
        }
    }

    fun attachExternalSubtitle(videoId: String, subtitleUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(subtitleUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        synchronized(lock) {
            _videos.value = _videos.value.map {
                if (it.id == videoId) it.copy(externalSubtitleUri = subtitleUri.toString()) else it
            }
            saveLocked()
        }
    }

    suspend fun deleteVideos(videoIds: Set<String>) = withContext(Dispatchers.IO) {
        val toDelete = _videos.value.filter { it.id in videoIds }
        toDelete.forEach { v ->
            v.internalPath?.let { runCatching { File(it).delete() } }
            v.thumbnailPath?.let { runCatching { File(it).delete() } }
        }
        synchronized(lock) {
            _videos.value = _videos.value.filterNot { it.id in videoIds }
            saveLocked()
        }
    }

    suspend fun replaceOptimizedVideoFile(
        videoId: String,
        optimizedTempFile: File,
        updatedMeta: VideoItem
    ): VideoItem? = withContext(Dispatchers.IO) {
        val existing = _videos.value.firstOrNull { it.id == videoId } ?: run {
            runCatching { optimizedTempFile.delete() }
            return@withContext null
        }
        val oldPath = existing.internalPath
        val baseTitle = existing.originalFilename.substringBeforeLast('.').ifBlank { existing.id }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(filesDir, "${existing.id}_${baseTitle}.mp4")

        val copiedOk = runCatching {
            val moved = optimizedTempFile.renameTo(destFile)
            if (!moved) {
                AdaptiveResourceManager.writeFileAtomically(
                    targetFile = destFile,
                    validateStaging = { f -> f.exists() && f.length() > 0L }
                ) { tmp ->
                    optimizedTempFile.inputStream().use { inp ->
                        FileOutputStream(tmp).buffered(1024 * 1024).use { out ->
                            inp.copyTo(out, 1024 * 1024)
                            out.flush()
                        }
                    }
                }
                runCatching { optimizedTempFile.delete() }
            }
            true
        }.getOrDefault(false)

        if (!copiedOk || !destFile.exists() || destFile.length() <= 0L) {
            runCatching { optimizedTempFile.delete() }
            return@withContext null
        }

        if (!oldPath.isNullOrBlank() && oldPath != destFile.absolutePath) {
            runCatching { File(oldPath).delete() }
        }

        val finalItem = existing.copy(
            originalFilename = "${existing.originalFilename.substringBeforeLast('.')}.mp4",
            internalPath = destFile.absolutePath,
            fileSize = destFile.length(),
            durationMs = if (updatedMeta.durationMs > 0L) updatedMeta.durationMs else existing.durationMs,
            width = if (updatedMeta.width > 0) updatedMeta.width else existing.width,
            height = if (updatedMeta.height > 0) updatedMeta.height else existing.height
        )
        synchronized(lock) {
            _videos.value = _videos.value.map { if (it.id == videoId) finalItem else it }
            saveLocked()
        }
        finalItem
    }

    suspend fun registerRestoredVideo(
        item: PrivateVaultItemMeta,
        targetFolderId: String?,
        decryptTo: suspend (destVideoFile: File, destThumbFile: File?) -> Result<PrivateVaultItemMeta>
    ): Result<VideoItem> = withContext(Dispatchers.IO) {
        runCatching {
            val id = "vid_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val ext = item.formatExt.ifBlank { "mp4" }
            val safeBase = item.originalFilename
                .ifBlank { "${item.title}.$ext" }
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "$id.$ext" }
            val destFile = File(filesDir, "${id}_$safeBase")
            val thumbFile = File(thumbsDir, "${id}.jpg")

            val res = decryptTo(destFile, thumbFile)
            if (res.isFailure) {
                runCatching { destFile.delete() }
                runCatching { thumbFile.delete() }
                throw res.exceptionOrNull() ?: IllegalStateException("No se pudo descifrar el vídeo.")
            }
            require(destFile.exists() && destFile.length() > 0L) {
                "El archivo de vídeo restaurado resultó vacío."
            }

            val meta = if (!thumbFile.exists() || thumbFile.length() == 0L) {
                extractVideoMetadata(uri = Uri.fromFile(destFile), internalFile = destFile, thumbDest = thumbFile)
            } else {
                extractVideoDimensionsOnly(destFile, item.durationMs)
            }

            val restored = VideoItem(
                id = id,
                title = item.title.ifBlank { safeBase.substringBeforeLast('.') },
                originalFilename = item.originalFilename.ifBlank { safeBase },
                folderId = targetFolderId,
                storageMode = VideoStorageMode.INTERNAL,
                fileUri = null,
                internalPath = destFile.absolutePath,
                thumbnailPath = if (thumbFile.exists() && thumbFile.length() > 0L) thumbFile.absolutePath else null,
                durationMs = if (item.durationMs > 0L) item.durationMs else meta.durationMs,
                lastPositionMs = item.lastPositionMs,
                width = meta.width,
                height = meta.height,
                fileSize = destFile.length()
            )
            synchronized(lock) {
                _videos.value = listOf(restored) + _videos.value
                saveLocked()
            }
            restored
        }.onFailure { err ->
            KuroDiagnostics.recordError("video_restore", "RESTORE_VIDEO", err)
        }
    }

    private fun extractVideoDimensionsOnly(internalFile: File, fallbackDur: Long): VideoMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(internalFile.absolutePath)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: fallbackDur
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            VideoMeta(dur, w, h)
        } catch (_: Throwable) {
            VideoMeta(fallbackDur, 0, 0)
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun totalInternalBytes(): Long {
        return _videos.value.filter { it.storageMode == VideoStorageMode.INTERNAL }.sumOf { it.fileSize }
    }

    private data class VideoMeta(val durationMs: Long, val width: Int, val height: Int)

    private fun extractVideoMetadata(uri: Uri, internalFile: File?, thumbDest: File): VideoMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            if (internalFile != null && internalFile.exists()) {
                retriever.setDataSource(internalFile.absolutePath)
            } else {
                retriever.setDataSource(context, uri)
            }
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val frameAtUs = if (dur > 3_000L) 1_500_000L else 0L
            val bmp = retriever.getFrameAtTime(frameAtUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
            if (bmp != null) {
                runCatching {
                    FileOutputStream(thumbDest).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    bmp.recycle()
                }
            }
            VideoMeta(dur, w, h)
        } catch (_: Throwable) {
            VideoMeta(0L, 0, 0)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idxName = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val idxSize = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idxName >= 0) name = c.getString(idxName) ?: name
                    if (idxSize >= 0) size = c.getLong(idxSize)
                }
            }
        }
        return name to size
    }

    private fun loadFromDisk(): VideoCatalogPayload {
        return runCatching {
            if (!catalogFile.exists()) return VideoCatalogPayload()
            val raw = catalogFile.readText()
            if (raw.isBlank()) return VideoCatalogPayload()
            json.decodeFromString<VideoCatalogPayload>(raw)
        }.getOrDefault(VideoCatalogPayload())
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
                    VideoCatalogPayload(folders = _folders.value, videos = _videos.value)
                }
                runCatching {
                    AdaptiveResourceManager.writeAtomicText(catalogFile, json.encodeToString(payload))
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
