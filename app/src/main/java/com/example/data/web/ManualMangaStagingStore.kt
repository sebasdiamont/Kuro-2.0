package com.example.data.web

import android.content.Context
import com.example.data.model.ExtractedWebImage
import com.example.data.model.ReadingDirection
import com.example.data.model.StagedWebChapter
import com.example.data.system.AdaptiveResourceManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.Base64

@Serializable
data class SerializedStagedWebImage(
    val id: String,
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val alt: String = "",
    val isCanvasDataUri: Boolean = false,
    val selected: Boolean = true,
    val highResUrl: String? = null,
    val viewerPageUrl: String? = null,
    val lastError: String? = null,
    val isLowQuality: Boolean = false,
    val qualityReason: String = "",
    val candidateUrls: List<String> = emptyList()
)

@Serializable
data class SerializedStagedWebChapter(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val pageUrl: String,
    val userAgent: String = "",
    val cookies: String = "",
    val images: List<SerializedStagedWebImage> = emptyList()
)

@Serializable
data class ManualMangaStagedSession(
    val title: String = "",
    val author: String = "",
    val directionName: String? = null,
    val seriesId: String? = null,
    val chapters: List<SerializedStagedWebChapter> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class RestoredManualMangaSession(
    val title: String,
    val author: String,
    val direction: ReadingDirection?,
    val seriesId: String?,
    val chapters: List<StagedWebChapter>
)

/**
 * Persists manual chapter-by-chapter manga captures in app filesDir so closing or killing the app
 * never loses confirmed chapters. Large `data:image/` payloads are materialized to disk as `file://`
 * URIs inside `kuro_manual_staging/images`.
 */
class ManualMangaStagingStore internal constructor(
    rootDirectory: File
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, "kuro_manual_staging")
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val rootDir: File = rootDirectory.apply { mkdirs() }
    private val imagesDir: File = File(rootDir, "images").apply { mkdirs() }
    private val sessionFile: File = File(rootDir, "staged_session.json")
    private val lock = Any()

    fun save(
        title: String,
        author: String,
        direction: ReadingDirection?,
        seriesId: String?,
        chapters: List<StagedWebChapter>
    ) {
        synchronized(lock) {
            if (chapters.isEmpty()) {
                clearLocked()
                return
            }
            if (!rootDir.exists()) rootDir.mkdirs()
            if (!imagesDir.exists()) imagesDir.mkdirs()

            val activeFileNames = HashSet<String>()
            val serializedChapters = chapters.mapIndexed { chIdx, ch ->
                val safeChId = ch.id.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "ch_$chIdx" }
                val serializedImages = ch.images.mapIndexed { imgIdx, img ->
                    val storedUrl = materializeDataUriIfNeeded(
                        rawUrl = img.url,
                        fileBaseName = "${safeChId}_${imgIdx}_main",
                        activeFileNames = activeFileNames
                    )
                    val storedHiRes = img.highResUrl?.let {
                        materializeDataUriIfNeeded(
                            rawUrl = it,
                            fileBaseName = "${safeChId}_${imgIdx}_hi",
                            activeFileNames = activeFileNames
                        )
                    }
                    SerializedStagedWebImage(
                        id = img.id,
                        url = storedUrl,
                        width = img.width,
                        height = img.height,
                        alt = img.alt,
                        isCanvasDataUri = img.isCanvasDataUri,
                        selected = img.selected,
                        highResUrl = storedHiRes,
                        viewerPageUrl = img.viewerPageUrl,
                        lastError = img.lastError,
                        isLowQuality = img.isLowQuality,
                        qualityReason = img.qualityReason,
                        candidateUrls = img.candidateUrls
                    )
                }
                SerializedStagedWebChapter(
                    id = ch.id,
                    chapterNumber = chIdx + 1,
                    title = ch.title,
                    pageUrl = ch.pageUrl,
                    userAgent = ch.userAgent,
                    cookies = ch.cookies,
                    images = serializedImages
                )
            }

            // Prune orphaned staged image files not referenced by any remaining chapter
            imagesDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in activeFileNames) {
                    runCatching { file.delete() }
                }
            }

            val payload = ManualMangaStagedSession(
                title = title,
                author = author,
                directionName = direction?.name,
                seriesId = seriesId,
                chapters = serializedChapters,
                updatedAt = System.currentTimeMillis()
            )
            runCatching {
                AdaptiveResourceManager.writeAtomicText(sessionFile, json.encodeToString(payload))
            }
        }
    }

    fun load(): RestoredManualMangaSession? {
        synchronized(lock) {
            return runCatching {
                if (!sessionFile.exists()) return null
                val raw = sessionFile.readText()
                if (raw.isBlank()) return null
                val session = json.decodeFromString<ManualMangaStagedSession>(raw)
                val chapters = session.chapters.mapIndexedNotNull { idx, ch ->
                    val imgs = ch.images.mapNotNull { img ->
                        if (img.url.startsWith("file:", ignoreCase = true)) {
                            val local = resolveLocalFile(img.url)
                            if (local == null || !local.exists()) return@mapNotNull null
                        }
                        ExtractedWebImage(
                            id = img.id,
                            url = img.url,
                            width = img.width,
                            height = img.height,
                            alt = img.alt,
                            isCanvasDataUri = img.isCanvasDataUri,
                            selected = img.selected,
                            highResUrl = img.highResUrl,
                            viewerPageUrl = img.viewerPageUrl,
                            lastError = img.lastError,
                            isLowQuality = img.isLowQuality,
                            qualityReason = img.qualityReason,
                            candidateUrls = img.candidateUrls
                        )
                    }
                    if (imgs.isEmpty()) return@mapIndexedNotNull null
                    StagedWebChapter(
                        id = ch.id,
                        chapterNumber = idx + 1,
                        title = ch.title,
                        pageUrl = ch.pageUrl,
                        userAgent = ch.userAgent,
                        cookies = ch.cookies,
                        images = imgs
                    )
                }
                if (chapters.isEmpty()) return null
                val dir = session.directionName?.let { name ->
                    ReadingDirection.entries.firstOrNull { it.name == name }
                }
                RestoredManualMangaSession(
                    title = session.title,
                    author = session.author,
                    direction = dir,
                    seriesId = session.seriesId,
                    chapters = chapters
                )
            }.getOrNull()
        }
    }

    fun clear() {
        synchronized(lock) {
            clearLocked()
        }
    }

    private fun clearLocked() {
        runCatching {
            if (sessionFile.exists()) sessionFile.delete()
            File(rootDir, "${sessionFile.name}.bak").takeIf { it.exists() }?.delete()
            imagesDir.listFiles()?.forEach { f -> runCatching { f.delete() } }
        }
    }

    private fun resolveLocalFile(uriString: String): File? {
        return runCatching { File(URI(uriString)) }.getOrNull()
            ?: uriString.removePrefix("file://").removePrefix("file:").takeIf { it.isNotBlank() }?.let(::File)
    }

    private fun materializeDataUriIfNeeded(
        rawUrl: String,
        fileBaseName: String,
        activeFileNames: MutableSet<String>
    ): String {
        if (rawUrl.startsWith("file:", ignoreCase = true)) {
            val localFile = resolveLocalFile(rawUrl)
            if (localFile != null && localFile.exists() && localFile.isFile) {
                if (localFile.parentFile?.absolutePath == imagesDir.absolutePath) {
                    activeFileNames.add(localFile.name)
                    return rawUrl
                }
                val ext = localFile.extension.lowercase().ifBlank { "jpg" }
                val destFile = File(imagesDir, "${fileBaseName}.${ext}")
                val copied = runCatching {
                    localFile.inputStream().use { inp ->
                        FileOutputStream(destFile).use { fos ->
                            inp.copyTo(fos)
                            fos.fd.sync()
                        }
                    }
                    activeFileNames.add(destFile.name)
                    val path = destFile.absolutePath.let { if (it.startsWith("/")) it else "/$it" }
                    "file://$path"
                }.getOrNull()
                if (copied != null) return copied
                activeFileNames.add(localFile.name)
            }
            return rawUrl
        }
        if (!rawUrl.startsWith("data:image/", ignoreCase = true)) {
            return rawUrl
        }
        val commaIdx = rawUrl.indexOf(',')
        if (commaIdx <= 0) return rawUrl
        val header = rawUrl.substring(0, commaIdx).lowercase()
        val payload = rawUrl.substring(commaIdx + 1)
        val ext = when {
            header.contains("png") -> "png"
            header.contains("webp") -> "webp"
            header.contains("avif") -> "avif"
            header.contains("gif") -> "gif"
            else -> "jpg"
        }
        val outFile = File(imagesDir, "${fileBaseName}.${ext}")
        return runCatching {
            val bytes = if (header.contains(";base64")) {
                Base64.getMimeDecoder().decode(payload)
            } else {
                java.net.URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
            }
            if (bytes.isEmpty()) return rawUrl
            FileOutputStream(outFile).use { fos ->
                fos.write(bytes)
                fos.fd.sync()
            }
            activeFileNames.add(outFile.name)
            val path = outFile.absolutePath.let { if (it.startsWith("/")) it else "/$it" }
            "file://$path"
        }.getOrElse { rawUrl }
    }
}
