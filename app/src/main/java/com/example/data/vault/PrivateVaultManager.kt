package com.example.data.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.MangaItem
import com.example.data.model.PrivateContentType
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.VideoItem
import com.example.data.parser.FileParserService
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKey

@Serializable
private data class PrivateVaultCatalog(
    val folders: List<PrivateVaultFolder> = emptyList(),
    val items: List<PrivateVaultItemMeta> = emptyList()
)

data class VaultDiskStats(
    val totalBytes: Long = 0L,
    val itemFileCount: Int = 0
)

class PrivateVaultManager(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val vaultDir = File(context.applicationContext.filesDir, "kuro_vault").apply {
        mkdirs()
        runCatching { File(this, ".nomedia").apply { if (!exists()) createNewFile() } }
    }
    private val dataDir = File(vaultDir, "data").apply { mkdirs() }
    private val thumbDir = File(vaultDir, "thumbs").apply { mkdirs() }
    private val tempOpenDir = File(context.applicationContext.cacheDir, "kuro_vault_open").apply { mkdirs() }
    private val headerFile = File(vaultDir, "vault_header.json")
    private val indexEncFile = File(vaultDir, "vault_index.enc")
    private val lock = Any()

    @Volatile
    private var activeKey: SecretKey? = null

    private val _isConfigured = MutableStateFlow(headerFile.exists())
    val isConfigured: StateFlow<Boolean> = _isConfigured.asStateFlow()

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _folders = MutableStateFlow<List<PrivateVaultFolder>>(emptyList())
    val folders: StateFlow<List<PrivateVaultFolder>> = _folders.asStateFlow()

    private val _items = MutableStateFlow<List<PrivateVaultItemMeta>>(emptyList())
    val items: StateFlow<List<PrivateVaultItemMeta>> = _items.asStateFlow()

    val isVaultUnlockedNow: Boolean get() = activeKey != null

    fun refreshConfiguredState() {
        _isConfigured.value = headerFile.exists()
    }

    /**
     * Computes exact disk bytes occupied by the encrypted Private Vault (`data/`, `thumbs/`, index & header)
     * and counts `.enc` encrypted item files without decrypting any titles or filenames.
     */
    suspend fun getEncryptedDiskStats(): VaultDiskStats = withContext(Dispatchers.IO) {
        if (!vaultDir.exists()) return@withContext VaultDiskStats()
        var total = 0L
        vaultDir.walkTopDown().forEach { f ->
            if (f.isFile) {
                total += f.length()
            }
        }
        val itemFiles = dataDir.listFiles { file ->
            file.isFile && file.name.endsWith(".enc", ignoreCase = true)
        }?.size ?: 0
        VaultDiskStats(totalBytes = total, itemFileCount = itemFiles)
    }

    suspend fun verifyPassword(password: CharArray): Boolean = withContext(Dispatchers.IO) {
        if (!headerFile.exists()) return@withContext false
        runCatching {
            val header = PrivateVaultCrypto.decodeHeaderJson(headerFile.readText())
            PrivateVaultCrypto.unlockDek(password, header)
            true
        }.getOrDefault(false)
    }

    suspend fun wipeEntireVault(): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            activeKey = null
            _isUnlocked.value = false
            _folders.value = emptyList()
            _items.value = emptyList()
            runCatching { vaultDir.deleteRecursively() }
            vaultDir.mkdirs()
            dataDir.mkdirs()
            thumbDir.mkdirs()
            runCatching { File(vaultDir, ".nomedia").apply { if (!exists()) createNewFile() } }
            _isConfigured.value = headerFile.exists()
        }
        cleanupTempOpenFiles()
        KuroDiagnostics.record("private_vault", "WIPED", "Contenido completo de la bóveda privada eliminado.")
        true
    }

    suspend fun initializePassword(password: CharArray, confirmPassword: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(!headerFile.exists()) { "La biblioteca privada ya tiene una contraseña configurada." }
            require(password.size >= 4) { "La contraseña debe tener al menos 4 caracteres o dígitos." }
            require(password.contentEquals(confirmPassword)) { "Las contraseñas no coinciden." }

            val (header, dek) = PrivateVaultCrypto.createVaultHeader(password)
            AdaptiveResourceManager.writeAtomicText(headerFile, PrivateVaultCrypto.encodeHeaderJson(header))
            synchronized(lock) {
                activeKey = dek
                _isConfigured.value = true
                _isUnlocked.value = true
                _folders.value = emptyList()
                _items.value = emptyList()
                saveCatalogEncryptedLocked(dek)
            }
            KuroDiagnostics.record("private_vault", "INIT", "Biblioteca privada cifrada configurada.")
        }
    }

    suspend fun unlock(password: CharArray): Boolean = withContext(Dispatchers.IO) {
        if (!headerFile.exists()) return@withContext false
        runCatching {
            val header = PrivateVaultCrypto.decodeHeaderJson(headerFile.readText())
            val dek = PrivateVaultCrypto.unlockDek(password, header)
            val catalog = if (indexEncFile.exists()) {
                val plainBytes = PrivateVaultCrypto.decryptBytes(indexEncFile.readBytes(), dek)
                json.decodeFromString<PrivateVaultCatalog>(plainBytes.toString(Charsets.UTF_8))
            } else {
                PrivateVaultCatalog()
            }
            synchronized(lock) {
                activeKey = dek
                _folders.value = catalog.folders
                _items.value = catalog.items
                _isUnlocked.value = true
            }
            true
        }.getOrElse { err ->
            KuroDiagnostics.recordError("private_vault", "UNLOCK_FAILED", err)
            false
        }
    }

    fun lockVault() {
        synchronized(lock) {
            activeKey = null
            _isUnlocked.value = false
            _folders.value = emptyList()
            _items.value = emptyList()
        }
        cleanupTempOpenFiles()
    }

    fun cleanupTempOpenFiles() {
        runCatching {
            tempOpenDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    suspend fun changePassword(currentPassword: CharArray, newPassword: CharArray, confirmNew: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(headerFile.exists()) { "La biblioteca privada aún no está configurada." }
            require(newPassword.size >= 4) { "La nueva contraseña debe tener al menos 4 caracteres." }
            require(newPassword.contentEquals(confirmNew)) { "La nueva contraseña y su confirmación no coinciden." }

            val curHeader = PrivateVaultCrypto.decodeHeaderJson(headerFile.readText())
            val nextHeader = PrivateVaultCrypto.rewrapWithNewPassword(currentPassword, newPassword, curHeader)
            AdaptiveResourceManager.writeAtomicText(headerFile, PrivateVaultCrypto.encodeHeaderJson(nextHeader))
            KuroDiagnostics.record("private_vault", "PASSWORD_CHANGED", "Contraseña del baúl privado actualizada.")
        }
    }

    suspend fun importUrisToVault(
        uris: List<Uri>,
        folderId: String? = null
    ): List<PrivateVaultItemMeta> = withContext(Dispatchers.IO) {
        val key = activeKey ?: error("El baúl privado está bloqueado.")
        val imported = mutableListOf<PrivateVaultItemMeta>()
        for (uri in uris) {
            runCatching {
                val (displayName, reportedSize) = queryNameAndSize(uri)
                val mime = context.contentResolver.getType(uri).orEmpty()
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val contentType = detectContentType(ext, mime)
                if (reportedSize > 0L) {
                    val space = AdaptiveResourceManager.ensureFreeSpace(context, reportedSize + 1024L * 1024L)
                    if (!space.hasEnoughSpace) {
                        error("Espacio insuficiente para cifrar $displayName.")
                    }
                }
                val id = "pv_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                val encName = "${id}.enc"
                val destEncFile = File(dataDir, encName)

                var plainSize = 0L
                AdaptiveResourceManager.writeFileAtomically(
                    targetFile = destEncFile,
                    validateStaging = ::isValidEncryptedVaultFile
                ) { tmpEnc ->
                    plainSize = context.contentResolver.openInputStream(uri)?.use { inp ->
                        PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                    } ?: error("No se pudo leer el archivo seleccionado.")
                }

                var encThumbName: String? = null
                var durationMs = 0L
                val thumbResult = runCatching {
                    when (contentType) {
                        PrivateContentType.VIDEO -> {
                            val (thumb, dur) = extractVideoThumbAndDurationSafe(localFile = null, uri = uri)
                            durationMs = dur
                            thumb
                        }
                        PrivateContentType.IMAGE -> extractImageThumbBytes(uri)
                        else -> null
                    }
                }.getOrNull()
                if (thumbResult != null && thumbResult.isNotEmpty()) {
                    val tName = "${id}.tenc"
                    val encThumb = PrivateVaultCrypto.encryptBytes(thumbResult, key)
                    AdaptiveResourceManager.writeFileAtomically(File(thumbDir, tName)) { tmpThumb ->
                        FileOutputStream(tmpThumb).use { it.write(encThumb) }
                    }
                    encThumbName = tName
                }

                imported.add(
                    PrivateVaultItemMeta(
                        id = id,
                        title = displayName.substringBeforeLast('.').ifBlank { "Archivo privado" },
                        originalFilename = displayName,
                        mimeType = mime.ifBlank { "application/octet-stream" },
                        contentType = contentType,
                        formatExt = ext.ifBlank { if (contentType == PrivateContentType.VIDEO) "mp4" else "bin" },
                        folderId = folderId,
                        encryptedFileName = encName,
                        encryptedThumbName = encThumbName,
                        originalSizeBytes = if (plainSize > 0L) plainSize else reportedSize.coerceAtLeast(0L),
                        durationMs = durationMs
                    )
                )
            }.onFailure { err ->
                KuroDiagnostics.recordError("private_vault", "IMPORT_ERROR", err)
            }
        }
        if (imported.isNotEmpty()) {
            synchronized(lock) {
                _items.value = imported + _items.value
                saveCatalogEncryptedLocked(key)
            }
        }
        imported
    }

    suspend fun transferVideoItemToVault(
        video: VideoItem,
        folderId: String? = null
    ): Result<PrivateVaultItemMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val key = activeKey ?: error("El baúl privado está bloqueado.")
            val localFile = video.internalPath?.let { File(it) }?.takeIf { it.exists() && it.isFile && it.length() > 0L }
            val sourceUri = video.fileUri?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
            if (localFile == null && sourceUri == null) {
                error("No se encontró el archivo físico ni un URI accesible para \"${video.title}\".")
            }

            val expectedBytes = localFile?.length() ?: video.fileSize.coerceAtLeast(1024L * 1024L)
            val spaceCheck = AdaptiveResourceManager.ensureFreeSpace(context, expectedBytes + 2L * 1024L * 1024L)
            if (!spaceCheck.hasEnoughSpace) {
                error("Espacio insuficiente para mover \"${video.title}\" al baúl privado.")
            }

            val ext = video.originalFilename.substringAfterLast('.', "").lowercase(Locale.ROOT).ifBlank { "mp4" }
            val mime = guessVideoMimeFromExt(ext)
            val id = "pv_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val encName = "${id}.enc"
            val destEncFile = File(dataDir, encName)

            var plainSize = 0L
            AdaptiveResourceManager.writeFileAtomically(
                targetFile = destEncFile,
                validateStaging = ::isValidEncryptedVaultFile
            ) { tmpEnc ->
                if (localFile != null) {
                    FileInputStream(localFile).use { inp ->
                        plainSize = PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                    }
                } else {
                    context.contentResolver.openInputStream(sourceUri!!)?.use { inp ->
                        plainSize = PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                    } ?: error("El sistema ya no permite leer el vídeo seleccionado.")
                }
            }

            // Reuse existing JPEG thumbnail first to avoid risky SAF codec calls; otherwise extract safely on local file.
            var durationMs = video.durationMs
            val existingThumbBytes = video.thumbnailPath
                ?.takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?.takeIf { it.exists() && it.length() > 0L }
                ?.let { f -> runCatching { f.readBytes() }.getOrNull() }

            val thumbBytes = if (existingThumbBytes != null && existingThumbBytes.isNotEmpty()) {
                existingThumbBytes
            } else {
                val (extractedThumb, dur) = extractVideoThumbAndDurationSafe(localFile = localFile, uri = sourceUri)
                if (durationMs <= 0L && dur > 0L) durationMs = dur
                extractedThumb
            }

            var encThumbName: String? = null
            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                val tName = "${id}.tenc"
                val encThumb = PrivateVaultCrypto.encryptBytes(thumbBytes, key)
                AdaptiveResourceManager.writeFileAtomically(File(thumbDir, tName)) { tmpThumb ->
                    FileOutputStream(tmpThumb).use { it.write(encThumb) }
                }
                encThumbName = tName
            }

            val meta = PrivateVaultItemMeta(
                id = id,
                title = video.title.ifBlank { video.originalFilename.substringBeforeLast('.').ifBlank { "Vídeo privado" } },
                originalFilename = video.originalFilename.ifBlank { "${video.title}.$ext" },
                mimeType = mime,
                contentType = PrivateContentType.VIDEO,
                formatExt = ext,
                folderId = folderId,
                encryptedFileName = encName,
                encryptedThumbName = encThumbName,
                originalSizeBytes = if (plainSize > 0L) plainSize else expectedBytes,
                durationMs = durationMs,
                lastPositionMs = video.lastPositionMs
            )

            synchronized(lock) {
                _items.value = listOf(meta) + _items.value
                saveCatalogEncryptedLocked(key)
            }
            KuroDiagnostics.record("private_vault", "VIDEO_MOVED_IN", "Vídeo '${meta.title}' cifrado y movido al baúl.")
            meta
        }.onFailure { err ->
            KuroDiagnostics.recordError("private_vault", "VIDEO_MOVE_IN_ERROR", err)
        }
    }

    suspend fun transferMangaItemToVault(
        manga: MangaItem,
        folderId: String? = null
    ): Result<PrivateVaultItemMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val key = activeKey ?: error("El baúl privado está bloqueado.")
            val id = "pv_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val encName = "${id}.enc"
            val destEncFile = File(dataDir, encName)

            val safeBaseTitle = manga.title
                .ifBlank { manga.originalFilename.substringBeforeLast('.') }
                .ifBlank { "Obra privada" }

            var plainSize = 0L
            var fallbackThumbBytes: ByteArray? = null
            val contentType: PrivateContentType
            val formatExt: String
            val mimeType: String
            val originalFilename: String

            if (manga.format == SupportedFormat.FOLDER) {
                val rootPath = manga.internalFilePath?.takeIf { it.isNotBlank() }
                    ?: error("No se encontró la carpeta local de \"${manga.title}\".")
                val rootDir = File(rootPath)
                if (!rootDir.exists() || !rootDir.isDirectory) {
                    error("La carpeta de \"${manga.title}\" ya no existe en el almacenamiento interno.")
                }
                val orderedImages = FileParserService.collectOrderedFolderImages(rootDir)
                if (orderedImages.isEmpty()) {
                    error("La carpeta de \"${manga.title}\" no contiene páginas de imagen válidas.")
                }
                val estimatedBytes = orderedImages.sumOf { it.length() }.coerceAtLeast(512L * 1024L)
                val spaceCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes * 2L + 2L * 1024L * 1024L)
                if (!spaceCheck.hasEnoughSpace) {
                    error("Espacio insuficiente para empaquetar y cifrar \"${manga.title}\".")
                }

                val stageZip = File(tempOpenDir, "stage_${id}.cbz").apply { parentFile?.mkdirs() }
                try {
                    packageDirectoryToCbz(rootDir, orderedImages, stageZip)
                    AdaptiveResourceManager.writeFileAtomically(
                        targetFile = destEncFile,
                        validateStaging = ::isValidEncryptedVaultFile
                    ) { tmpEnc ->
                        FileInputStream(stageZip).use { inp ->
                            plainSize = PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                        }
                    }
                    fallbackThumbBytes = extractImageThumbFromFile(orderedImages.first())
                } finally {
                    runCatching { stageZip.delete() }
                }
                contentType = PrivateContentType.MANGA
                formatExt = "cbz"
                mimeType = "application/vnd.comicbook+zip"
                originalFilename = "${sanitizeFilenameSegment(safeBaseTitle)}.cbz"
            } else {
                val localFile = manga.internalFilePath
                    ?.takeIf { it.isNotBlank() }
                    ?.let { File(it) }
                    ?.takeIf { it.exists() && it.isFile && it.length() > 0L }
                val sourceUri = manga.fileUri
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                if (localFile == null && sourceUri == null) {
                    error("No se encontró el archivo físico ni un URI accesible para \"${manga.title}\".")
                }

                val expectedBytes = localFile?.length() ?: manga.fileSize.coerceAtLeast(512L * 1024L)
                val spaceCheck = AdaptiveResourceManager.ensureFreeSpace(context, expectedBytes + 2L * 1024L * 1024L)
                if (!spaceCheck.hasEnoughSpace) {
                    error("Espacio insuficiente para mover \"${manga.title}\" al baúl privado.")
                }

                AdaptiveResourceManager.writeFileAtomically(
                    targetFile = destEncFile,
                    validateStaging = ::isValidEncryptedVaultFile
                ) { tmpEnc ->
                    if (localFile != null) {
                        FileInputStream(localFile).use { inp ->
                            plainSize = PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                        }
                    } else {
                        context.contentResolver.openInputStream(sourceUri!!)?.use { inp ->
                            plainSize = PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                        } ?: error("El sistema ya no permite leer el archivo seleccionado.")
                    }
                }

                val rawExt = manga.originalFilename.substringAfterLast('.', "").lowercase(Locale.ROOT)
                when {
                    manga.format == SupportedFormat.EPUB -> {
                        contentType = PrivateContentType.BOOK
                        formatExt = "epub"
                        mimeType = "application/epub+zip"
                    }
                    manga.format.isBookFormat -> {
                        contentType = PrivateContentType.BOOK
                        formatExt = rawExt.ifBlank { manga.format.ext.lowercase(Locale.ROOT) }
                        mimeType = manga.format.mimeType
                    }
                    manga.format == SupportedFormat.PDF -> {
                        contentType = PrivateContentType.BOOK
                        formatExt = "pdf"
                        mimeType = "application/pdf"
                    }
                    manga.format.isMangaArchive -> {
                        contentType = PrivateContentType.MANGA
                        formatExt = rawExt.ifBlank { manga.format.ext.lowercase(Locale.ROOT) }
                        mimeType = manga.format.mimeType
                    }
                    manga.format == SupportedFormat.IMAGE -> {
                        contentType = PrivateContentType.IMAGE
                        formatExt = rawExt.ifBlank { "jpg" }
                        mimeType = "image/*"
                        fallbackThumbBytes = if (localFile != null) {
                            extractImageThumbFromFile(localFile)
                        } else if (sourceUri != null) {
                            extractImageThumbBytes(sourceUri)
                        } else null
                    }
                    else -> {
                        contentType = PrivateContentType.MANGA
                        formatExt = rawExt.ifBlank { "cbz" }
                        mimeType = "application/octet-stream"
                    }
                }
                originalFilename = manga.originalFilename.ifBlank { "${sanitizeFilenameSegment(safeBaseTitle)}.$formatExt" }
            }

            val existingCoverBytes = manga.coverPath
                .takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?.takeIf { it.exists() && it.length() > 0L }
                ?.let { f -> runCatching { f.readBytes() }.getOrNull() }
            val thumbBytes = existingCoverBytes?.takeIf { it.isNotEmpty() } ?: fallbackThumbBytes

            var encThumbName: String? = null
            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                val tName = "${id}.tenc"
                val encThumb = PrivateVaultCrypto.encryptBytes(thumbBytes, key)
                AdaptiveResourceManager.writeFileAtomically(File(thumbDir, tName)) { tmpThumb ->
                    FileOutputStream(tmpThumb).use { it.write(encThumb) }
                }
                encThumbName = tName
            }

            val meta = PrivateVaultItemMeta(
                id = id,
                title = safeBaseTitle,
                originalFilename = originalFilename,
                mimeType = mimeType,
                contentType = contentType,
                formatExt = formatExt,
                folderId = folderId,
                encryptedFileName = encName,
                encryptedThumbName = encThumbName,
                originalSizeBytes = plainSize.coerceAtLeast(manga.fileSize),
                pageCount = manga.pageCount.coerceAtLeast(1),
                currentPage = manga.currentPage.coerceAtLeast(1)
            )

            synchronized(lock) {
                _items.value = listOf(meta) + _items.value
                saveCatalogEncryptedLocked(key)
            }
            KuroDiagnostics.record("private_vault", "LIBRARY_ITEM_MOVED_IN", "Obra '${meta.title}' (${formatExt.uppercase()}) cifrada en el baúl.")
            meta
        }.onFailure { err ->
            KuroDiagnostics.recordError("private_vault", "LIBRARY_MOVE_IN_ERROR", err)
        }
    }

    internal fun packageDirectoryToCbz(rootDir: File, orderedFiles: List<File>, destZip: File) {
        val precompressedExts = hashSetOf("jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "heif", "jxl")
        val buf = ByteArray(256 * 1024)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip), 2 * 1024 * 1024)).use { zos ->
            zos.setLevel(Deflater.BEST_SPEED)
            val usedEntries = HashSet<String>(orderedFiles.size * 2)
            orderedFiles.forEachIndexed { idx, imgFile ->
                val rel = runCatching {
                    imgFile.relativeTo(rootDir).path.replace('\\', '/').trimStart('/')
                }.getOrDefault("")
                var entryName = rel.ifBlank {
                    String.format(Locale.US, "%04d_%s", idx + 1, imgFile.name)
                }
                if (!usedEntries.add(entryName)) {
                    entryName = String.format(Locale.US, "%04d_%s", idx + 1, imgFile.name)
                    usedEntries.add(entryName)
                }
                val ext = imgFile.extension.lowercase(Locale.ROOT)
                val fileSize = imgFile.length()
                val entry = ZipEntry(entryName)
                if (ext in precompressedExts && fileSize > 0L) {
                    if (fileSize <= 2L * 1024L * 1024L) {
                        val bytes = FileInputStream(imgFile).use { it.readBytes() }
                        val crc = CRC32().apply { update(bytes) }.value
                        entry.method = ZipEntry.STORED
                        entry.size = bytes.size.toLong()
                        entry.compressedSize = bytes.size.toLong()
                        entry.crc = crc
                        zos.putNextEntry(entry)
                        zos.write(bytes)
                        zos.closeEntry()
                        return@forEachIndexed
                    }
                    val crc = CRC32()
                    FileInputStream(imgFile).use { fis ->
                        var n = fis.read(buf)
                        while (n >= 0) {
                            if (n > 0) crc.update(buf, 0, n)
                            n = fis.read(buf)
                        }
                    }
                    entry.method = ZipEntry.STORED
                    entry.size = fileSize
                    entry.compressedSize = fileSize
                    entry.crc = crc.value
                } else {
                    entry.method = ZipEntry.DEFLATED
                }
                zos.putNextEntry(entry)
                FileInputStream(imgFile).use { fis ->
                    var n = fis.read(buf)
                    while (n >= 0) {
                        if (n > 0) zos.write(buf, 0, n)
                        n = fis.read(buf)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    private fun extractImageThumbFromFile(file: File): ByteArray? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val maxSide = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
        val sample = (maxSide / 320).coerceAtLeast(1)
        val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
        bmp.recycle()
        out.toByteArray()
    }.getOrNull()

    private fun sanitizeFilenameSegment(raw: String): String =
        raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(64)
            .ifBlank { "Obra_privada" }

    suspend fun exportItemOutToPermanentFile(
        itemId: String,
        destFile: File,
        destThumbFile: File? = null
    ): Result<PrivateVaultItemMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val key = activeKey ?: error("Debes desbloquear el baúl privado.")
            val item = _items.value.firstOrNull { it.id == itemId }
                ?: error("Elemento privado no encontrado.")
            val encFile = File(dataDir, item.encryptedFileName)
            require(encFile.exists() && encFile.length() > 8L) { "Archivo cifrado faltante en el baúl." }

            val requiredBytes = item.originalSizeBytes.coerceAtLeast(encFile.length()) + 1024L * 1024L
            val space = AdaptiveResourceManager.ensureFreeSpace(context, requiredBytes)
            if (!space.hasEnoughSpace) {
                error("Espacio insuficiente en almacenamiento interno para restaurar \"${item.title}\".")
            }

            destFile.parentFile?.mkdirs()
            AdaptiveResourceManager.writeFileAtomically(
                targetFile = destFile,
                validateStaging = { staged -> staged.exists() && staged.length() > 0L }
            ) { tmpOut ->
                FileOutputStream(tmpOut).use { out ->
                    PrivateVaultCrypto.decryptFileToStream(encFile, out, key)
                }
            }

            if (destThumbFile != null && !item.encryptedThumbName.isNullOrBlank()) {
                val encThumb = File(thumbDir, item.encryptedThumbName)
                if (encThumb.exists()) {
                    runCatching {
                        val plainThumb = PrivateVaultCrypto.decryptBytes(encThumb.readBytes(), key)
                        if (plainThumb.isNotEmpty()) {
                            destThumbFile.parentFile?.mkdirs()
                            AdaptiveResourceManager.writeFileAtomically(destThumbFile) { tmpThumb ->
                                FileOutputStream(tmpThumb).use { it.write(plainThumb) }
                            }
                        }
                    }
                }
            }
            item
        }.onFailure { err ->
            KuroDiagnostics.recordError("private_vault", "MOVE_OUT_ERROR", err)
        }
    }

    suspend fun decryptItemThumbBytes(item: PrivateVaultItemMeta): ByteArray? = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext null
        val tName = item.encryptedThumbName ?: return@withContext null
        val file = File(thumbDir, tName)
        if (!file.exists()) return@withContext null
        runCatching { PrivateVaultCrypto.decryptBytes(file.readBytes(), key) }.getOrNull()
    }

    suspend fun decryptItemToTempFile(item: PrivateVaultItemMeta): File = withContext(Dispatchers.IO) {
        val key = activeKey ?: error("El baúl privado está bloqueado.")
        val encFile = File(dataDir, item.encryptedFileName)
        if (!encFile.exists()) error("Archivo cifrado no encontrado en el baúl.")
        tempOpenDir.mkdirs()
        val extSuffix = if (item.formatExt.isNotBlank()) ".${item.formatExt}" else ""
        val tempFile = File(tempOpenDir, "open_${item.id}_${System.currentTimeMillis()}$extSuffix")
        FileOutputStream(tempFile).use { out ->
            PrivateVaultCrypto.decryptFileToStream(encFile, out, key)
        }
        tempFile
    }

    suspend fun exportItemsDecryptedToTreeUri(
        treeUri: Uri,
        itemIds: Set<String>
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val key = activeKey ?: error("Debes desbloquear el baúl privado para exportar.")
        val targetTree = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("No se pudo abrir la carpeta de destino.")
        var okCount = 0
        var failCount = 0
        val targets = _items.value.filter { it.id in itemIds }

        for (item in targets) {
            runCatching {
                val encFile = File(dataDir, item.encryptedFileName)
                require(encFile.exists()) { "Archivo cifrado faltante" }
                val safeOutName = item.originalFilename.ifBlank { "${item.title}.${item.formatExt}" }
                val doc = targetTree.createFile(item.mimeType, safeOutName)
                    ?: error("No se pudo crear archivo de salida en destino")
                context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                    PrivateVaultCrypto.decryptFileToStream(encFile, out, key)
                } ?: error("No se pudo escribir archivo de destino")
                okCount++
            }.onFailure { err ->
                failCount++
                KuroDiagnostics.recordError("private_vault", "EXPORT_DECRYPTED", err)
            }
        }
        okCount to failCount
    }

    fun createFolder(name: String) {
        val key = activeKey ?: return
        val folder = PrivateVaultFolder(
            id = "pvf_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifBlank { "Carpeta privada" }
        )
        synchronized(lock) {
            _folders.value = _folders.value + folder
            saveCatalogEncryptedLocked(key)
        }
    }

    fun deleteFolder(folderId: String) {
        val key = activeKey ?: return
        synchronized(lock) {
            _folders.value = _folders.value.filterNot { it.id == folderId }
            _items.value = _items.value.map { if (it.folderId == folderId) it.copy(folderId = null) else it }
            saveCatalogEncryptedLocked(key)
        }
    }

    fun renameItem(itemId: String, newTitle: String) {
        val key = activeKey ?: return
        if (newTitle.isBlank()) return
        synchronized(lock) {
            _items.value = _items.value.map { if (it.id == itemId) it.copy(title = newTitle.trim()) else it }
            saveCatalogEncryptedLocked(key)
        }
    }

    fun moveItemsToFolder(itemIds: Set<String>, folderId: String?) {
        val key = activeKey ?: return
        synchronized(lock) {
            _items.value = _items.value.map { if (it.id in itemIds) it.copy(folderId = folderId) else it }
            saveCatalogEncryptedLocked(key)
        }
    }

    fun updateItemProgress(itemId: String, lastPosMs: Long = 0L, currentPage: Int = 1) {
        val key = activeKey ?: return
        synchronized(lock) {
            _items.value = _items.value.map {
                if (it.id == itemId) {
                    it.copy(
                        lastPositionMs = if (lastPosMs > 0L) lastPosMs else it.lastPositionMs,
                        currentPage = if (currentPage > 0) currentPage else it.currentPage
                    )
                } else it
            }
            saveCatalogEncryptedLocked(key)
        }
    }

    suspend fun deleteItems(itemIds: Set<String>) = withContext(Dispatchers.IO) {
        val key = activeKey ?: return@withContext
        val targets = _items.value.filter { it.id in itemIds }
        targets.forEach { item ->
            runCatching { File(dataDir, item.encryptedFileName).delete() }
            item.encryptedThumbName?.let { runCatching { File(thumbDir, it).delete() } }
        }
        synchronized(lock) {
            _items.value = _items.value.filterNot { it.id in itemIds }
            saveCatalogEncryptedLocked(key)
        }
    }

    private fun saveCatalogEncryptedLocked(key: SecretKey) {
        val payload = PrivateVaultCatalog(folders = _folders.value, items = _items.value)
        val raw = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val enc = PrivateVaultCrypto.encryptBytes(raw, key)
        raw.fill(0)
        AdaptiveResourceManager.writeFileAtomically(indexEncFile) { tmp ->
            FileOutputStream(tmp).use { it.write(enc) }
        }
    }

    private fun detectContentType(ext: String, mime: String): PrivateContentType {
        return when {
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v") -> PrivateContentType.VIDEO
            ext in setOf("cbz", "cbr", "cb7", "zip", "rar", "7z") -> PrivateContentType.MANGA
            ext in setOf("epub", "docx", "docm", "doc", "odt", "fb2", "html", "htm", "xhtml", "txt", "md", "markdown", "rtf") -> PrivateContentType.BOOK
            ext == "pdf" -> PrivateContentType.DOCUMENT
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic", "heif", "tif", "tiff") -> PrivateContentType.IMAGE
            else -> PrivateContentType.DOCUMENT
        }
    }

    private fun isValidEncryptedVaultFile(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 8L) return@runCatching false
        DataInputStream(FileInputStream(file)).use { dis ->
            dis.readInt() == 0x4B564C31 // "KVL1"
        }
    }.getOrDefault(false)

    private fun guessVideoMimeFromExt(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "m4v" -> "video/x-m4v"
        else -> "video/mp4"
    }

    private fun extractVideoThumbAndDurationSafe(localFile: File?, uri: Uri?): Pair<ByteArray?, Long> {
        val retriever = MediaMetadataRetriever()
        return try {
            if (localFile != null && localFile.exists()) {
                retriever.setDataSource(localFile.absolutePath)
            } else if (uri != null) {
                val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
                if (pfd != null) {
                    pfd.use {
                        retriever.setDataSource(it.fileDescriptor)
                    }
                } else {
                    retriever.setDataSource(context, uri)
                }
            } else {
                return null to 0L
            }
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val timeUs = if (dur > 2_000L) 1_000_000L else 0L
            val rawBmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480)
                    ?: retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
            }
            val bmp = rawBmp?.let { src ->
                if (maxOf(src.width, src.height) > 520) {
                    val scale = 480f / maxOf(src.width, src.height).toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        src,
                        (src.width * scale).toInt().coerceAtLeast(1),
                        (src.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled != src) src.recycle()
                    scaled
                } else src
            }
            val bytes = bmp?.let {
                val out = ByteArrayOutputStream()
                it.compress(Bitmap.CompressFormat.JPEG, 76, out)
                it.recycle()
                out.toByteArray()
            }
            bytes to dur
        } catch (_: Throwable) {
            null to 0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractImageThumbBytes(uri: Uri): ByteArray? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val maxSide = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
            val sample = (maxSide / 320).coerceAtLeast(1)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                ?: return@runCatching null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
            bmp.recycle()
            out.toByteArray()
        }.getOrNull()
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idxName = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val idxSize = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idxName >= 0) name = c.getString(idxName) ?: name
                    if (idxSize >= 0 && !c.isNull(idxSize)) size = c.getLong(idxSize).coerceAtLeast(0L)
                }
            }
        }
        return name to size
    }
}
