package com.example.data.web

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import com.example.data.parser.UniversalFormatHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class ExternalDownloadDestination(val id: String, val label: String) {
    APP_ONLY("app_only", "Solo en la app"),
    DEVICE_ONLY("device_only", "Solo en el dispositivo"),
    APP_AND_DEVICE("app_and_device", "App y dispositivo")
}

data class StreamedDownloadResult(
    val file: File,
    val filename: String,
    val mimeType: String?,
    val byteCount: Long
)

data class DeviceExportResult(
    val uri: Uri?,
    val displayLocation: String,
    val finalFilename: String
)

/**
 * Reassembles chunked Base64 transfers sent from WebView JS hooks directly into a temp file
 * so large blob downloads (EPUB, PDF, CBZ, DOCX, videos) never exceed Binder/String limits.
 */
class WebBlobChunkAssembler(private val cacheDir: File) {
    private data class ActiveTransfer(
        val file: File,
        val output: FileOutputStream,
        val filename: String,
        val mimeType: String
    )

    private val transfers = ConcurrentHashMap<String, ActiveTransfer>()

    fun start(transferId: String, fileName: String, mimeType: String) {
        runCatching {
            val dir = File(cacheDir, "kuro_web_chunks").apply { mkdirs() }
            val safeId = transferId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val tmp = File(dir, "blob_${safeId}_${System.currentTimeMillis()}.tmp")
            transfers.put(transferId, ActiveTransfer(tmp, FileOutputStream(tmp), fileName, mimeType))?.let { prev ->
                runCatching { prev.output.close() }
                runCatching { prev.file.delete() }
            }
        }
    }

    fun appendChunk(transferId: String, base64Chunk: String) {
        val active = transfers[transferId] ?: return
        runCatching {
            val clean = base64Chunk.substringAfter("base64,", base64Chunk).trim()
            if (clean.isNotEmpty()) {
                val bytes = Base64.decode(clean, Base64.DEFAULT)
                if (bytes.isNotEmpty()) active.output.write(bytes)
            }
        }
    }

    fun finish(transferId: String): Triple<File, String, String>? {
        val active = transfers.remove(transferId) ?: return null
        return runCatching {
            active.output.flush()
            active.output.close()
            if (active.file.exists() && active.file.length() > 0L) {
                Triple(active.file, active.filename, active.mimeType)
            } else {
                active.file.delete()
                null
            }
        }.getOrElse {
            runCatching { active.output.close() }
            runCatching { active.file.delete() }
            null
        }
    }

    fun cleanupAll() {
        transfers.values.forEach { t ->
            runCatching { t.output.close() }
            runCatching { t.file.delete() }
        }
        transfers.clear()
    }
}

object DeviceDownloadExporter {

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    fun sanitizeFilename(raw: String, fallback: String = "descarga_kuro"): String {
        val trimmed = raw.trim()
        val pathPart = if (trimmed.contains("://")) {
            trimmed.substringBefore('?').substringBefore('#')
        } else {
            trimmed.substringBefore('#')
        }
        val cleaned = pathPart
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), "_")
            .trim('.', ' ')
        return cleaned.take(120).ifBlank { fallback }
    }

    fun extractFilenameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val starMatch = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')?([^;\r\n]+)""", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
        if (!starMatch.isNullOrBlank()) {
            return runCatching { Uri.decode(starMatch) }.getOrDefault(starMatch)
        }
        val plainMatch = Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
        return plainMatch?.takeIf { it.isNotBlank() }
    }

    fun guessMimeType(filename: String, fallbackMime: String? = null): String {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "rtf" -> "application/rtf"
            "fb2" -> "application/x-fictionbook+xml"
            "cbz" -> "application/vnd.comicbook+zip"
            "cbr" -> "application/vnd.comicbook-rar"
            "cb7" -> "application/x-cb7"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            "html", "htm" -> "text/html"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "ts" -> "video/mp2t"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> fallbackMime?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: "application/octet-stream"
        }
    }

    fun inferExtensionFromMime(mimeType: String?): String? {
        val m = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            m.contains("epub") -> "epub"
            m == "application/pdf" -> "pdf"
            m.contains("wordprocessingml") -> "docx"
            m == "application/msword" -> "doc"
            m.contains("opendocument.text") -> "odt"
            m.contains("comicbook-rar") -> "cbr"
            m.contains("comicbook") -> "cbz"
            m == "application/zip" || m == "application/x-zip-compressed" -> "zip"
            m.contains("rar") -> "rar"
            m.contains("7z") -> "7z"
            m == "text/html" || m == "application/xhtml+xml" -> "html"
            m == "text/markdown" -> "md"
            m.startsWith("text/") -> "txt"
            m == "video/mp4" -> "mp4"
            m == "video/webm" -> "webm"
            m == "video/mp2t" -> "ts"
            m == "audio/mp4" || m == "audio/x-m4a" -> "m4a"
            m == "audio/aac" -> "aac"
            m == "audio/mpeg" -> "mp3"
            m == "audio/flac" || m == "audio/x-flac" -> "flac"
            m == "audio/ogg" -> "ogg"
            m == "audio/opus" -> "opus"
            m == "audio/wav" || m == "audio/x-wav" -> "wav"
            m == "audio/webm" -> "webm"
            m == "image/jpeg" -> "jpg"
            m == "image/png" -> "png"
            m == "image/webp" -> "webp"
            else -> null
        }
    }

    fun resolveFilenameWithExtension(
        rawName: String,
        mimeType: String?,
        downloadedFile: File? = null
    ): String {
        val clean = sanitizeFilename(rawName)
        val hasKnownExt = clean.contains('.') && clean.substringAfterLast('.').length in 2..5
        if (hasKnownExt) return clean

        val fromContent = downloadedFile?.let { f ->
            val fmt = UniversalFormatHelper.detectFormatByFileContent(f)
            if (fmt != com.example.data.model.SupportedFormat.OTHER) fmt.ext else null
        }
        val ext = fromContent ?: inferExtensionFromMime(mimeType)
        return if (!ext.isNullOrBlank()) "$clean.$ext" else clean
    }

    /**
     * Streams any HTTP/HTTPS URL directly to [destFile] with multi-hop redirect handling,
     * per-hop CookieManager lookup, Set-Cookie propagation, and unlimited size support.
     */
    suspend fun streamHttpDownloadToFile(
        urlStr: String,
        destFile: File,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        onProgressBytes: (Long, Long) -> Unit = { _, _ -> }
    ): StreamedDownloadResult = withContext(Dispatchers.IO) {
        val res = HighSpeedDownloadEngine.downloadToFileFast(
            urlStr = urlStr,
            destFile = destFile,
            initialCookies = initialCookies,
            userAgent = userAgent,
            referer = referer,
            onProgress = { snap -> onProgressBytes(snap.downloadedBytes, snap.totalBytes) }
        )
        return@withContext StreamedDownloadResult(
            file = res.file,
            filename = res.filename,
            mimeType = res.mimeType,
            byteCount = res.byteCount
        )
    }

    @Suppress("unused")
    private suspend fun legacyStreamHttpDownloadToFile(
        urlStr: String,
        destFile: File,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        onProgressBytes: (Long, Long) -> Unit = { _, _ -> }
    ): StreamedDownloadResult = withContext(Dispatchers.IO) {
        var currentUrl = urlStr.trim()
        var currentReferer = referer
        val mergedCookies = LinkedHashMap<String, String>()

        fun absorbCookieHeader(header: String?) {
            header?.split(';')?.forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim()
                    val v = part.substring(eq + 1).trim()
                    if (k.isNotEmpty()) mergedCookies[k] = v
                }
            }
        }
        absorbCookieHeader(initialCookies)

        val ua = userAgent.ifBlank { DEFAULT_UA }
        var hop = 0
        while (hop < 10) {
            hop++
            val parsedUrl = URL(currentUrl)
            val webViewCookies = runCatching { CookieManager.getInstance().getCookie(currentUrl).orEmpty() }.getOrDefault("")
            absorbCookieHeader(webViewCookies)
            val cookieHeader = mergedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30_000
                readTimeout = 120_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Accept", "*/*")
                if (cookieHeader.isNotBlank()) setRequestProperty("Cookie", cookieHeader)
                if (currentReferer.isNotBlank()) setRequestProperty("Referer", currentReferer)
            }

            try {
                val code = conn.responseCode
                conn.headerFields?.forEach { (k, vals) ->
                    if (k.equals("Set-Cookie", ignoreCase = true)) {
                        vals.forEach { sc -> absorbCookieHeader(sc.substringBefore(';')) }
                    }
                }
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IOException("Redirección sin destino (HTTP $code)")
                    currentReferer = currentUrl
                    currentUrl = URL(parsedUrl, loc).toString()
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("El servidor respondió HTTP $code al descargar.")
                }

                val contentDisposition = conn.getHeaderField("Content-Disposition")
                val mime = conn.contentType?.substringBefore(';')?.trim()
                val totalLen = conn.contentLengthLong

                destFile.parentFile?.mkdirs()
                val tmp = File(destFile.parentFile, "${destFile.name}.part")
                var bytesWritten = 0L
                conn.inputStream.use { inp ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            bytesWritten += n
                            onProgressBytes(bytesWritten, totalLen)
                        }
                        out.flush()
                    }
                }
                if (!tmp.exists() || tmp.length() <= 0L) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado está vacío (0 bytes).")
                }
                if (destFile.exists()) destFile.delete()
                if (!tmp.renameTo(destFile)) {
                    tmp.copyTo(destFile, overwrite = true)
                    tmp.delete()
                }

                val urlPathName = runCatching {
                    Uri.decode(parsedUrl.path.substringAfterLast('/')).substringBefore('?')
                }.getOrDefault("")
                val rawName = extractFilenameFromDisposition(contentDisposition)
                    ?: urlPathName.takeIf { it.isNotBlank() }
                    ?: "descarga_kuro"
                val finalName = resolveFilenameWithExtension(rawName, mime, destFile)

                return@withContext StreamedDownloadResult(
                    file = destFile,
                    filename = finalName,
                    mimeType = mime,
                    byteCount = destFile.length()
                )
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Demasiadas redirecciones al descargar el archivo.")
    }

    /**
     * Saves [sourceFile] to public `Downloads/Kuro/` on Android 10+ (zero permissions required via MediaStore),
     * or app-external Downloads folder on Android 8–9.
     */
    suspend fun saveFileToDeviceDownloads(
        context: Context,
        sourceFile: File,
        desiredFilename: String,
        mimeType: String? = null
    ): DeviceExportResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("No hay archivo válido para guardar en el dispositivo.")
        }
        val finalName = resolveFilenameWithExtension(desiredFilename, mimeType, sourceFile)
        val resolvedMime = guessMimeType(finalName, mimeType)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Kuro")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Android no permitió crear el archivo en Descargas/Kuro.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { inp -> inp.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES) }
                    out.flush()
                } ?: throw IOException("No se pudo escribir en el destino de Descargas.")
                val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, doneValues, null, null)
                DeviceExportResult(
                    uri = uri,
                    displayLocation = "Descargas/Kuro/$finalName",
                    finalFilename = finalName
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "Kuro"
            ).apply { mkdirs() }
            var dest = File(dir, finalName)
            if (dest.exists()) {
                val base = finalName.substringBeforeLast('.')
                val ext = finalName.substringAfterLast('.', "")
                dest = if (ext.isNotEmpty()) File(dir, "${base}_${System.currentTimeMillis()}.$ext")
                else File(dir, "${finalName}_${System.currentTimeMillis()}")
            }
            sourceFile.copyTo(dest, overwrite = true)
            DeviceExportResult(
                uri = Uri.fromFile(dest),
                displayLocation = "Downloads/Kuro/${dest.name}",
                finalFilename = dest.name
            )
        }
    }

    /**
     * Saves an audio file directly into the public `Music/Kuro[/<subfolder>]/` library
     * via MediaStore on Android 10+ (zero storage permissions required), so external tracks
     * and playlists are accessible to every music player on the device.
     */
    suspend fun saveAudioToDeviceMusic(
        context: Context,
        sourceFile: File,
        desiredFilename: String,
        mimeType: String? = null,
        subfolder: String = ""
    ): DeviceExportResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("No hay archivo de audio válido para guardar en el dispositivo.")
        }
        val finalName = resolveFilenameWithExtension(desiredFilename, mimeType, sourceFile)
        val resolvedMime = guessMimeType(finalName, mimeType)
        val cleanSub = sanitizeFilename(subfolder, fallback = "").trim('_', ' ', '.')
        val relPath = if (cleanSub.isNotBlank()) {
            "${Environment.DIRECTORY_MUSIC}/Kuro/$cleanSub"
        } else {
            "${Environment.DIRECTORY_MUSIC}/Kuro"
        }
        val displayPrefix = if (cleanSub.isNotBlank()) "Música/Kuro/$cleanSub" else "Música/Kuro"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, finalName)
                put(MediaStore.Audio.Media.MIME_TYPE, resolvedMime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Android no permitió crear el audio en $displayPrefix.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { inp ->
                        inp.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES)
                    }
                    out.flush()
                } ?: throw IOException("No se pudo escribir el archivo en $displayPrefix.")
                val doneValues = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                resolver.update(uri, doneValues, null, null)
                DeviceExportResult(
                    uri = uri,
                    displayLocation = "$displayPrefix/$finalName",
                    finalFilename = finalName
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            val dir = if (cleanSub.isNotBlank()) File(File(baseDir, "Kuro"), cleanSub) else File(baseDir, "Kuro")
            dir.mkdirs()
            var dest = File(dir, finalName)
            if (dest.exists()) {
                val base = finalName.substringBeforeLast('.')
                val ext = finalName.substringAfterLast('.', "")
                dest = if (ext.isNotEmpty()) File(dir, "${base}_${System.currentTimeMillis()}.$ext")
                else File(dir, "${finalName}_${System.currentTimeMillis()}")
            }
            sourceFile.copyTo(dest, overwrite = true)
            DeviceExportResult(
                uri = Uri.fromFile(dest),
                displayLocation = "$displayPrefix/${dest.name}",
                finalFilename = dest.name
            )
        }
    }

    /**
     * Copies [sourceFile] to a user-selected SAF Uri (e.g. from `ActivityResultContracts.CreateDocument`).
     */
    suspend fun saveFileToSafUri(
        context: Context,
        sourceFile: File,
        destUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("El archivo de origen no existe o está vacío.")
        }
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            FileInputStream(sourceFile).use { inp -> inp.copyTo(out, bufferSize = HighSpeedDownloadEngine.COPY_BUFFER_BYTES) }
            out.flush()
        } ?: throw IOException("No se pudo escribir en la ubicación seleccionada.")
    }

    suspend fun saveBytesToDeviceDownloads(
        context: Context,
        bytes: ByteArray,
        desiredFilename: String,
        mimeType: String? = null
    ): DeviceExportResult = saveStreamToDeviceDownloads(
        context = context,
        desiredFilename = desiredFilename,
        mimeType = mimeType
    ) { out ->
        if (bytes.isEmpty()) throw IOException("No hay datos válidos para guardar.")
        out.write(bytes)
    }

    suspend fun saveStreamToDeviceDownloads(
        context: Context,
        desiredFilename: String,
        mimeType: String? = null,
        writer: (java.io.OutputStream) -> Unit
    ): DeviceExportResult = withContext(Dispatchers.IO) {
        val finalName = sanitizeFilename(desiredFilename)
        val resolvedMime = guessMimeType(finalName, mimeType)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Kuro")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Android no permitió crear el archivo en Descargas/Kuro.")
            try {
                resolver.openOutputStream(uri)?.use { rawOut ->
                    val buffered = rawOut.buffered(256 * 1024)
                    writer(buffered)
                    buffered.flush()
                } ?: throw IOException("No se pudo escribir en el destino de Descargas.")
                val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, doneValues, null, null)
                DeviceExportResult(
                    uri = uri,
                    displayLocation = "Descargas/Kuro/$finalName",
                    finalFilename = finalName
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "Kuro"
            ).apply { mkdirs() }
            var dest = File(dir, finalName)
            if (dest.exists()) {
                val base = finalName.substringBeforeLast('.')
                val ext = finalName.substringAfterLast('.', "")
                dest = if (ext.isNotEmpty()) File(dir, "${base}_${System.currentTimeMillis()}.$ext")
                else File(dir, "${finalName}_${System.currentTimeMillis()}")
            }
            FileOutputStream(dest).buffered(256 * 1024).use { buffered ->
                writer(buffered)
                buffered.flush()
            }
            DeviceExportResult(
                uri = Uri.fromFile(dest),
                displayLocation = "Downloads/Kuro/${dest.name}",
                finalFilename = dest.name
            )
        }
    }
}
