package com.example.data.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.PrivateContentType
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.PrivateVaultItemMeta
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKey

@Serializable
private data class PrivateVaultCatalog(
    val folders: List<PrivateVaultFolder> = emptyList(),
    val items: List<PrivateVaultItemMeta> = emptyList()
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
                val id = "pv_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                val encName = "${id}.enc"
                val destEncFile = File(dataDir, encName)

                var plainSize = 0L
                AdaptiveResourceManager.writeFileAtomically(destEncFile) { tmpEnc ->
                    plainSize = context.contentResolver.openInputStream(uri)?.use { inp ->
                        PrivateVaultCrypto.encryptStreamToFile(inp, tmpEnc, key)
                    } ?: error("No se pudo leer el archivo seleccionado.")
                }

                var encThumbName: String? = null
                var durationMs = 0L
                val thumbResult = runCatching {
                    when (contentType) {
                        PrivateContentType.VIDEO -> {
                            val (thumb, dur) = extractVideoThumbAndDuration(uri)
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
            ext in setOf("cbz", "cbr", "zip", "7z") -> PrivateContentType.MANGA
            ext == "epub" -> PrivateContentType.BOOK
            ext == "pdf" -> PrivateContentType.DOCUMENT
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp") -> PrivateContentType.IMAGE
            else -> PrivateContentType.DOCUMENT
        }
    }

    private fun extractVideoThumbAndDuration(uri: Uri): Pair<ByteArray?, Long> {
        val retriever = MediaMetadataRetriever()
        return try {
            val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (pfd != null) {
                pfd.use {
                    retriever.setDataSource(it.fileDescriptor)
                }
            } else {
                retriever.setDataSource(context, uri)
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
