package com.example.data.aichat

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.web.HighSpeedDownloadEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Encrypted credential vault for AI Chat API keys and the optional proxy password.
 * Reuses the existing [SecureTranslationCredentialStore] (Android Keystore AES-256-GCM)
 * under an isolated "aichat_" namespace so chat credentials never collide with
 * translation provider credentials or leave encrypted storage.
 */
class AiChatCredentialVault(context: Context) {

    private val delegate = SecureTranslationCredentialStore(context.applicationContext)

    fun saveApiKey(providerId: String, rawApiKey: String) {
        delegate.saveApiKey(scopedKey(providerId), rawApiKey)
    }

    fun getApiKey(providerId: String): String = delegate.getApiKey(scopedKey(providerId))

    fun hasApiKey(providerId: String): Boolean = delegate.hasApiKey(scopedKey(providerId))

    fun getMaskedHint(providerId: String): String = delegate.getMaskedHint(scopedKey(providerId))

    fun deleteApiKey(providerId: String) {
        delegate.deleteApiKey(scopedKey(providerId))
    }

    /**
     * Copies an existing encrypted translation provider key into the AI Chat namespace
     * without returning or exposing the raw key to the UI.
     */
    fun copyFromTranslationProvider(translationProviderId: String, targetChatProviderId: String): Boolean {
        val existing = delegate.getApiKey(translationProviderId)
        if (existing.isBlank()) return false
        delegate.saveApiKey(scopedKey(targetChatProviderId), existing)
        return true
    }

    fun hasTranslationProviderKey(translationProviderId: String): Boolean =
        delegate.hasApiKey(translationProviderId)

    fun saveProxyPassword(rawPassword: String) {
        delegate.saveApiKey(PROXY_PASSWORD_KEY, rawPassword)
    }

    fun getProxyPassword(): String = delegate.getApiKey(PROXY_PASSWORD_KEY)

    fun hasProxyPassword(): Boolean = delegate.hasApiKey(PROXY_PASSWORD_KEY)

    fun deleteProxyPassword() {
        delegate.deleteApiKey(PROXY_PASSWORD_KEY)
    }

    private fun scopedKey(providerId: String): String = "aichat_${AiChatUrlValidator.sanitizeId(providerId)}"

    companion object {
        private const val PROXY_PASSWORD_KEY = "aichat__proxy_password"
    }
}

/**
 * Atomic JSON file persistence for AI Chat characters, isolated per-conversation history/memory,
 * global module settings, and managed media (avatars and chat backgrounds).
 */
class AiChatStore(context: Context) {

    private val appContext = context.applicationContext
    private val rootDir = File(appContext.filesDir, "ai_chat")
    private val conversationsDir = File(rootDir, "conversations")
    private val mediaDir = File(appContext.filesDir, "ai_chat_media")
    private val modelsDir = File(appContext.filesDir, "ai_chat_models")

    private val configFile = File(rootDir, "config.json")
    private val charactersFile = File(rootDir, "characters.json")
    private val indexFile = File(rootDir, "conversations_index.json")

    private val fileLock = Any()

    private val repoDownloadClient: OkHttpClient by lazy {
        HighSpeedDownloadEngine.configureUnlimitedNetworking()
        val dispatcher = Dispatcher().apply {
            maxRequests = 256
            maxRequestsPerHost = 128
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(64, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    init {
        rootDir.mkdirs()
        conversationsDir.mkdirs()
        mediaDir.mkdirs()
        modelsDir.mkdirs()
    }

    suspend fun loadConfig(): AiChatGlobalConfig = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            if (!configFile.exists()) return@withContext AiChatGlobalConfig()
            val raw = runCatching { configFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) return@withContext AiChatGlobalConfig()
            runCatching { AiChatJson.decodeFromString(AiChatGlobalConfig.serializer(), raw) }
                .getOrElse { AiChatGlobalConfig() }
        }
    }

    suspend fun saveConfig(config: AiChatGlobalConfig) = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            val encoded = AiChatJson.encodeToString(AiChatGlobalConfig.serializer(), config)
            writeAtomic(configFile, encoded)
        }
    }

    suspend fun loadCharacters(seedIfFirstLaunch: Boolean = true): List<AiChatCharacter> = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            if (!charactersFile.exists()) {
                if (!seedIfFirstLaunch) return@withContext emptyList()
                val starter = listOf(createStarterCharacter())
                saveCharactersLocked(starter)
                return@withContext starter
            }
            val raw = runCatching { charactersFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) return@withContext emptyList()
            runCatching {
                AiChatJson.decodeFromString(ListSerializer(AiChatCharacter.serializer()), raw)
            }.getOrElse { emptyList() }
        }
    }

    suspend fun saveCharacters(characters: List<AiChatCharacter>) = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            saveCharactersLocked(characters)
        }
    }

    private fun saveCharactersLocked(characters: List<AiChatCharacter>) {
        val encoded = AiChatJson.encodeToString(ListSerializer(AiChatCharacter.serializer()), characters)
        writeAtomic(charactersFile, encoded)
    }

    suspend fun loadConversationIndex(): List<AiChatConversationSummary> = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            if (!indexFile.exists()) return@withContext emptyList()
            val raw = runCatching { indexFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) return@withContext emptyList()
            runCatching {
                AiChatJson.decodeFromString(ListSerializer(AiChatConversationSummary.serializer()), raw)
            }.getOrElse { emptyList() }
                .sortedByDescending { it.updatedAtMs }
        }
    }

    suspend fun loadConversation(conversationId: String): AiChatConversation? = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            val file = safeConversationFile(conversationId) ?: return@withContext null
            if (!file.exists()) return@withContext null
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) return@withContext null
            runCatching { AiChatJson.decodeFromString(AiChatConversation.serializer(), raw) }.getOrNull()
        }
    }

    suspend fun saveConversation(conversation: AiChatConversation): List<AiChatConversationSummary> =
        withContext(Dispatchers.IO) {
            synchronized(fileLock) {
                val file = safeConversationFile(conversation.id) ?: return@withContext emptyList()
                val encoded = AiChatJson.encodeToString(AiChatConversation.serializer(), conversation)
                writeAtomic(file, encoded)

                val current = loadIndexLocked().filterNot { it.id == conversation.id }.toMutableList()
                current.add(0, conversation.toSummary())
                val sorted = current.sortedByDescending { it.updatedAtMs }
                saveIndexLocked(sorted)
                sorted
            }
        }

    suspend fun deleteConversation(conversationId: String): List<AiChatConversationSummary> =
        withContext(Dispatchers.IO) {
            synchronized(fileLock) {
                val file = safeConversationFile(conversationId)
                cleanupConversationImagesLocked(file)
                file?.delete()
                val updated = loadIndexLocked().filterNot { it.id == conversationId }
                saveIndexLocked(updated)
                updated
            }
        }

    suspend fun deleteConversationsForCharacter(characterId: String): List<AiChatConversationSummary> =
        withContext(Dispatchers.IO) {
            synchronized(fileLock) {
                val current = loadIndexLocked()
                current.filter { it.characterId == characterId }.forEach { summary ->
                    val f = safeConversationFile(summary.id)
                    cleanupConversationImagesLocked(f)
                    f?.delete()
                }
                val remaining = current.filterNot { it.characterId == characterId }
                saveIndexLocked(remaining)
                remaining
            }
        }

    suspend fun deleteAllConversations() = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            conversationsDir.listFiles()?.forEach { f ->
                cleanupConversationImagesLocked(f)
                f.delete()
            }
            saveIndexLocked(emptyList())
        }
    }

    private fun cleanupConversationImagesLocked(conversationFile: File?) {
        val file = conversationFile ?: return
        if (!file.isFile) return
        val conv = runCatching {
            AiChatJson.decodeFromString(AiChatConversation.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull() ?: return
        val canonicalRoot = mediaDir.canonicalPath + File.separator
        conv.messages.forEach { msg ->
            val imgPath = msg.generatedImage?.localFilePath?.takeIf { it.isNotBlank() } ?: return@forEach
            runCatching {
                val f = File(imgPath)
                if (f.canonicalPath.startsWith(canonicalRoot) && f.exists()) f.delete()
            }
        }
    }

    suspend fun estimateStorageBytes(): Long = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            fun dirSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            dirSize(rootDir) + dirSize(mediaDir) + dirSize(modelsDir)
        }
    }

    fun exportCharacterJson(character: AiChatCharacter): String {
        return AiChatPrettyJson.encodeToString(AiChatCharacterExport.serializer(), character.toExportCard())
    }

    fun parseImportedCharacterJson(
        rawBytes: ByteArray,
        fallbackName: String? = null
    ): Result<AiChatCharacter> {
        return parseImportedCharactersJson(rawBytes, fallbackName).map { it.first() }
    }

    fun parseImportedCharactersJson(
        rawBytes: ByteArray,
        fallbackName: String? = null
    ): Result<List<AiChatCharacter>> {
        if (rawBytes.size > AI_CHAT_MAX_IMPORT_BYTES) {
            return Result.failure(IllegalArgumentException("El archivo supera el límite de ${AI_CHAT_MAX_IMPORT_BYTES / (1024 * 1024)} MB."))
        }
        val embeddedPngJson = AiChatLinkImporter.extractPngCharacterCardJson(rawBytes)
        val text = embeddedPngJson ?: rawBytes.toString(Charsets.UTF_8)
        return AiChatCharacterImportParser.parseCharacters(
            rawText = text,
            fallbackName = fallbackName,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun saveImportedAvatarBytes(
        bytes: ByteArray,
        mimeType: String?,
        prefix: String = "avatar"
    ): String? = withContext(Dispatchers.IO) {
        if (bytes.isEmpty() || bytes.size > AI_CHAT_MAX_MEDIA_BYTES) return@withContext null
        runCatching {
            val mime = mimeType.orEmpty().lowercase()
            val ext = when {
                mime.contains("png") -> "png"
                mime.contains("webp") -> "webp"
                mime.contains("gif") -> "gif"
                bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
                bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WEBP" -> "webp"
                else -> "jpg"
            }
            mediaDir.mkdirs()
            val safePrefix = AiChatUrlValidator.sanitizeId(prefix).take(12)
            val fileName = "${safePrefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}.$ext"
            val dest = File(mediaDir, fileName)
            val canonicalRoot = mediaDir.canonicalPath + File.separator
            if (!dest.canonicalPath.startsWith(canonicalRoot)) {
                return@withContext null
            }
            dest.writeBytes(bytes)
            dest.canonicalPath
        }.getOrNull()
    }

    fun queryDisplayName(uri: Uri): String = queryDisplayNameAndSize(uri).first

    /**
     * Copies a user-picked image into the confined internal media directory with a
     * canonical path verification and a 12 MB ceiling.
     */
    suspend fun copyPickedMedia(uri: Uri, prefix: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            val mime = resolver.getType(uri).orEmpty()
            val ext = when {
                mime.contains("png", ignoreCase = true) -> "png"
                mime.contains("webp", ignoreCase = true) -> "webp"
                mime.contains("gif", ignoreCase = true) -> "gif"
                else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    ?.lowercase()
                    ?.takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
                    ?: "jpg"
            }
            mediaDir.mkdirs()
            val safePrefix = AiChatUrlValidator.sanitizeId(prefix).take(12)
            val fileName = "${safePrefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}.$ext"
            val dest = File(mediaDir, fileName)
            val canonicalRoot = mediaDir.canonicalPath + File.separator
            if (!dest.canonicalPath.startsWith(canonicalRoot)) {
                throw SecurityException("Ruta de destino fuera del directorio de medios.")
            }

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > AI_CHAT_MAX_MEDIA_BYTES) {
                            dest.delete()
                            throw IllegalArgumentException("La imagen supera el límite de 12 MB.")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IllegalArgumentException("No se pudo abrir la imagen seleccionada.")

            dest.canonicalPath
        }
    }

    suspend fun saveChatGeneratedImageFromFile(
        srcFile: File,
        prefix: String = "chatimg"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(srcFile.isFile && srcFile.length() > 0L) { "El archivo de imagen generado no existe." }
            mediaDir.mkdirs()
            val safePrefix = AiChatUrlValidator.sanitizeId(prefix).take(12)
            val ext = srcFile.extension.lowercase().takeIf { it in setOf("png", "jpg", "jpeg", "webp") } ?: "png"
            val fileName = "${safePrefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}.$ext"
            val dest = File(mediaDir, fileName)
            val canonicalRoot = mediaDir.canonicalPath + File.separator
            if (!dest.canonicalPath.startsWith(canonicalRoot)) {
                throw SecurityException("Ruta de destino fuera del directorio de medios.")
            }
            srcFile.copyTo(dest, overwrite = true)
            dest.canonicalPath
        }
    }

    suspend fun deleteManagedMediaIfUnused(
        candidatePath: String?,
        referencedPaths: Set<String>
    ) = withContext(Dispatchers.IO) {
        val path = candidatePath?.takeIf { it.isNotBlank() } ?: return@withContext
        if (path in referencedPaths) return@withContext
        runCatching {
            val file = File(path)
            val canonicalRoot = mediaDir.canonicalPath + File.separator
            if (file.canonicalPath.startsWith(canonicalRoot) && file.exists()) {
                file.delete()
            }
        }
    }

    suspend fun readUriBytesLimited(uri: Uri, maxBytes: Int = AI_CHAT_MAX_IMPORT_BYTES): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        total += r
                        if (total > maxBytes) {
                            throw IllegalArgumentException("El archivo supera el límite permitido.")
                        }
                        out.write(buf, 0, r)
                    }
                    out.toByteArray()
                } ?: throw IllegalArgumentException("No se pudo leer el archivo seleccionado.")
            }
        }

    suspend fun writeUriText(uri: Uri, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            appContext.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
                output.flush()
            } ?: throw IllegalArgumentException("No se pudo escribir el archivo de destino.")
        }
    }

    /**
     * Copies a user-selected private `.litertlm` or `.task` model into the confined
     * `filesDir/ai_chat_models/<id>/` directory with free-space checks, canonical path
     * validation, streaming progress, and atomic `.part` finalization.
     */
    suspend fun importLocalModel(
        uri: Uri,
        onProgress: (fileName: String, copiedBytes: Long, totalBytes: Long) -> Unit
    ): Result<AiChatLocalModel> = withContext(Dispatchers.IO) {
        var stagingDir: File? = null
        try {
            val (displayFileName, reportedSize) = queryDisplayNameAndSize(uri)
            val check = AiChatLocalModelValidator.classifyFileName(displayFileName)
            if (!check.isSupported) {
                return@withContext Result.failure(IllegalArgumentException(check.errorMessage ?: "Formato no compatible."))
            }

            modelsDir.mkdirs()
            if (reportedSize == 0L) {
                return@withContext Result.failure(IllegalArgumentException("El archivo seleccionado está vacío."))
            }
            if (reportedSize > 0L) {
                val available = runCatching { StatFs(modelsDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
                val needed = reportedSize + AiChatLocalModelValidator.FREE_DISK_HEADROOM_BYTES
                if (available < needed) {
                    val neededMb = (needed / (1024L * 1024L)).coerceAtLeast(1L)
                    val availMb = (available / (1024L * 1024L)).coerceAtLeast(0L)
                    return@withContext Result.failure(
                        IllegalArgumentException("Espacio insuficiente: se requieren ~${neededMb} MB y hay ${availMb} MB libres.")
                    )
                }
            }

            val modelId = "lmod_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val safeFileName = AiChatLocalModelValidator.sanitizeModelFileName(displayFileName)
            val canonicalRoot = modelsDir.canonicalPath + File.separator
            val modelFolder = File(modelsDir, modelId)
            stagingDir = modelFolder
            modelFolder.mkdirs()
            val partFile = File(modelFolder, "$safeFileName.part")
            val finalFile = File(modelFolder, safeFileName)
            if (!partFile.canonicalPath.startsWith(canonicalRoot) || !finalFile.canonicalPath.startsWith(canonicalRoot)) {
                throw SecurityException("Ruta de destino fuera del directorio de modelos.")
            }

            onProgress(displayFileName, 0L, reportedSize.coerceAtLeast(0L))
            var copied = 0L
            var lastEmitMs = 0L

            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 150L) {
                            lastEmitMs = now
                            onProgress(displayFileName, copied, reportedSize.coerceAtLeast(0L))
                        }
                    }
                    output.flush()
                }
            } ?: throw IllegalArgumentException("No se pudo abrir el archivo seleccionado.")

            if (copied <= 0L) {
                throw IllegalArgumentException("El archivo seleccionado está vacío.")
            }
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            onProgress(displayFileName, copied, copied)

            val ggufMeta = if (GgufMetadataParser.isGgufFileName(safeFileName) || GgufMetadataParser.hasGgufMagic(finalFile)) {
                GgufMetadataParser.parse(finalFile)
            } else null
            val detectedFormat = if (ggufMeta != null) "gguf" else ""
            val detectedCtx = ggufMeta?.contextLength?.let {
                AiChatLocalModelValidator.clampContextTokens(it.coerceAtMost(8192))
            } ?: 4096
            val derivedName = ggufMeta?.name?.takeIf { it.isNotBlank() }?.take(60)
                ?: AiChatLocalModelValidator.deriveDisplayName(displayFileName)
            val notesText = if (ggufMeta != null) {
                listOfNotNull(
                    ggufMeta.quantizationLabel.takeIf { it.isNotBlank() },
                    ggufMeta.architecture.takeIf { it.isNotBlank() },
                    "llama.cpp (GGUF)"
                ).joinToString(" · ")
            } else ""

            Result.success(
                AiChatLocalModel(
                    id = modelId,
                    displayName = derivedName,
                    fileName = safeFileName,
                    filePath = finalFile.canonicalPath,
                    fileSizeBytes = finalFile.length(),
                    contextTokens = detectedCtx,
                    preferGpu = ggufMeta == null,
                    notes = notesText,
                    importedAtMs = System.currentTimeMillis(),
                    format = detectedFormat,
                    architecture = ggufMeta?.architecture.orEmpty(),
                    quantization = ggufMeta?.quantizationLabel.orEmpty()
                )
            )
        } catch (ce: CancellationException) {
            stagingDir?.deleteRecursively()
            throw ce
        } catch (t: Throwable) {
            stagingDir?.deleteRecursively()
            Result.failure(IllegalArgumentException(t.message ?: "No se pudo importar el modelo privado."))
        }
    }

    suspend fun downloadUncensoredRepoModel(
        spec: AiChatUncensoredRepoModel,
        onCallCreated: (Call) -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit,
        onVerifying: () -> Unit
    ): Result<AiChatLocalModel> = withContext(Dispatchers.IO) {
        val modelId = AiChatUrlValidator.sanitizeId(spec.localModelId)
        val safeFileName = AiChatLocalModelValidator.sanitizeModelFileName(spec.fileName)
        val modelFolder = File(modelsDir, modelId)
        val finalFile = File(modelFolder, safeFileName)
        val partFile = File(modelFolder, "$safeFileName.kuro.part")
        val metaFile = File(modelFolder, "$safeFileName.kuro.part.meta")
        val legacyPartFile = File(modelFolder, "$safeFileName.part")
        val cancelFlag = AtomicBoolean(false)
        val activeJob = currentCoroutineContext()[Job]
        try {
            HighSpeedDownloadEngine.configureUnlimitedNetworking()
            modelsDir.mkdirs()
            val canonicalRoot = modelsDir.canonicalPath + File.separator
            modelFolder.mkdirs()
            if (!partFile.canonicalPath.startsWith(canonicalRoot) || !finalFile.canonicalPath.startsWith(canonicalRoot)) {
                throw SecurityException("Ruta de destino fuera del directorio de modelos.")
            }

            // Fast path if final file is already intact on disk
            val requiresSha = spec.sha256.isNotBlank()
            if (finalFile.isFile && finalFile.length() > 0L && (!requiresSha || finalFile.length() == spec.sizeBytes)) {
                onVerifying()
                val valid = if (requiresSha) {
                    sha256Hex(finalFile).equals(spec.sha256, ignoreCase = true)
                } else if (spec.isGguf) {
                    GgufMetadataParser.hasGgufMagic(finalFile)
                } else {
                    true
                }
                if (valid) {
                    return@withContext Result.success(buildRepoLocalModel(spec, modelId, safeFileName, finalFile))
                }
                finalFile.delete()
            }

            // Preserve progress from older single-stream .part downloads
            if (legacyPartFile.isFile && legacyPartFile.length() > 0L && !partFile.exists() && !metaFile.exists()) {
                legacyPartFile.renameTo(partFile)
            }

            var existingBytes = if (partFile.isFile && !metaFile.exists()) partFile.length() else 0L
            if (requiresSha && !metaFile.exists() && existingBytes > spec.sizeBytes) {
                partFile.delete()
                existingBytes = 0L
            }

            val remainingNeeded = (spec.sizeBytes - existingBytes).coerceAtLeast(0L) +
                AiChatLocalModelValidator.FREE_DISK_HEADROOM_BYTES
            val available = runCatching { StatFs(modelsDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (available < remainingNeeded) {
                val neededMb = (remainingNeeded / (1024L * 1024L)).coerceAtLeast(1L)
                val availMb = (available / (1024L * 1024L)).coerceAtLeast(0L)
                return@withContext Result.failure(
                    IllegalArgumentException("Espacio insuficiente: se requieren ~${neededMb} MB libres y hay ${availMb} MB.")
                )
            }

            var resolvedTotalBytes = spec.sizeBytes
            onProgress(existingBytes, resolvedTotalBytes, 0L)

            // Primary path: multi-stream parallel Range downloader (up to 32 concurrent flows, zero speed cap)
            var downloadedViaFastEngine = false
            val fastAttempt = runCatching {
                HighSpeedDownloadEngine.downloadToFileFast(
                    urlStr = spec.downloadUrl,
                    destFile = finalFile,
                    extraHeaders = mapOf("Accept-Encoding" to "identity"),
                    maxParallelSegments = HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS,
                    isCancelled = { cancelFlag.get() || activeJob?.isActive == false },
                    allowResumeFromPart = true,
                    validateMediaPayload = false,
                    onProgress = { snap ->
                        if (snap.totalBytes > 0L) {
                            resolvedTotalBytes = maxOf(resolvedTotalBytes, snap.totalBytes)
                        }
                        val totalForUi = maxOf(resolvedTotalBytes, snap.totalBytes, snap.downloadedBytes)
                        onProgress(snap.downloadedBytes, totalForUi, snap.speedBytesPerSec)
                    }
                )
            }
            if (fastAttempt.isSuccess && finalFile.isFile && finalFile.length() > 0L) {
                downloadedViaFastEngine = true
            } else {
                val fastErr = fastAttempt.exceptionOrNull()
                if (fastErr is CancellationException || cancelFlag.get() || activeJob?.isActive == false) {
                    throw (fastErr as? CancellationException ?: CancellationException("Descarga cancelada"))
                }
                val errMsg = fastErr?.message.orEmpty()
                val isFatalSpace = errMsg.contains("espacio suficiente", ignoreCase = true) ||
                    errMsg.contains("ENOSPC", ignoreCase = true) ||
                    errMsg.contains("No space left", ignoreCase = true)
                val isPermanentHttp = errMsg.contains("HTTP 401") ||
                    errMsg.contains("HTTP 403") ||
                    errMsg.contains("HTTP 404") ||
                    errMsg.contains("HTTP 410")
                // Never append sequentially to a pre-allocated sparse multi-part file
                if (fastErr != null && (isFatalSpace || isPermanentHttp || metaFile.exists())) {
                    throw fastErr
                }
            }

            if (!downloadedViaFastEngine) {
                val reqBuilder = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("Accept-Encoding", "identity")
                if (existingBytes > 0L && !metaFile.exists()) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                val call = repoDownloadClient.newCall(reqBuilder.build())
                onCallCreated(call)

                call.execute().use { response ->
                    if (!response.isSuccessful && response.code != 416) {
                        throw IOException("Error del servidor HTTP ${response.code}")
                    }
                    if (response.code == 416 && partFile.isFile && partFile.length() > 0L) {
                        resolvedTotalBytes = partFile.length()
                    } else {
                        val body = response.body ?: throw IOException("Respuesta vacía al descargar el modelo.")
                        val appendMode = response.code == 206 && existingBytes > 0L && !metaFile.exists()
                        var downloaded = if (appendMode) existingBytes else 0L
                        if (!appendMode && existingBytes > 0L) {
                            partFile.delete()
                        }
                        val contentRangeTotal = response.header("Content-Range")
                            ?.substringAfterLast('/', "")
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L }
                        val respLen = body.contentLength().takeIf { it > 0L }
                        if (!requiresSha) {
                            resolvedTotalBytes = contentRangeTotal
                                ?: respLen?.let { if (appendMode) existingBytes + it else it }
                                ?: resolvedTotalBytes
                        }
                        var lastEmitMs = System.currentTimeMillis()
                        var speedWindowBytes = 0L
                        var speedWindowStartMs = lastEmitMs
                        var lastSpeedBps = 0L

                        body.byteStream().use { input ->
                            BufferedOutputStream(FileOutputStream(partFile, appendMode), HighSpeedDownloadEngine.COPY_BUFFER_BYTES).use { output ->
                                val buffer = ByteArray(HighSpeedDownloadEngine.STREAM_BUFFER_BYTES)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    speedWindowBytes += read

                                    val now = System.currentTimeMillis()
                                    val speedElapsed = now - speedWindowStartMs
                                    if (speedElapsed >= 750L) {
                                        lastSpeedBps = (speedWindowBytes * 1000L) / speedElapsed.coerceAtLeast(1L)
                                        speedWindowBytes = 0L
                                        speedWindowStartMs = now
                                    }
                                    if (now - lastEmitMs >= 200L) {
                                        lastEmitMs = now
                                        val totalForUi = maxOf(resolvedTotalBytes, downloaded)
                                        onProgress(downloaded, totalForUi, lastSpeedBps)
                                    }
                                }
                                output.flush()
                            }
                        }
                    }
                }

                currentCoroutineContext().ensureActive()
                if (!partFile.isFile || partFile.length() <= 0L) {
                    throw IOException("Descarga vacía o incompleta.")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                metaFile.delete()
            }

            currentCoroutineContext().ensureActive()
            if (!finalFile.isFile || finalFile.length() <= 0L) {
                throw IOException("Descarga vacía o incompleta.")
            }
            if (requiresSha && finalFile.length() != spec.sizeBytes) {
                throw IOException("Descarga incompleta (${finalFile.length()} / ${spec.sizeBytes} bytes).")
            }
            if (!requiresSha && resolvedTotalBytes > 0L && finalFile.length() < resolvedTotalBytes) {
                throw IOException("Descarga incompleta (${finalFile.length()} / $resolvedTotalBytes bytes).")
            }

            onVerifying()
            if (requiresSha) {
                val actualHash = sha256Hex(finalFile)
                if (!actualHash.equals(spec.sha256, ignoreCase = true)) {
                    finalFile.delete()
                    throw IOException("Error de verificación SHA-256. Intenta descargarlo de nuevo.")
                }
            } else if (spec.isGguf && !GgufMetadataParser.hasGgufMagic(finalFile)) {
                finalFile.delete()
                throw IOException("El archivo descargado no es un modelo GGUF válido.")
            }

            legacyPartFile.delete()
            Result.success(buildRepoLocalModel(spec, modelId, safeFileName, finalFile))
        } catch (ce: CancellationException) {
            cancelFlag.set(true)
            throw ce
        } catch (t: Throwable) {
            Result.failure(IllegalArgumentException(t.message ?: "No se pudo descargar el modelo."))
        }
    }

    suspend fun downloadCustomGgufModel(
        rawUrl: String,
        onCallCreated: (Call) -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit,
        onVerifying: () -> Unit
    ): Result<AiChatLocalModel> = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        if (!AiChatUrlValidator.isValidHttpUrl(cleanUrl)) {
            return@withContext Result.failure(IllegalArgumentException("Introduce una URL HTTP/HTTPS válida de un archivo .gguf."))
        }
        val rawFileName = cleanUrl.substringBefore('?').substringAfterLast('/').ifBlank { "custom_model.gguf" }
        val normalizedFileName = if (rawFileName.endsWith(".gguf", ignoreCase = true)) rawFileName else "$rawFileName.gguf"
        val idSlug = AiChatUrlValidator.sanitizeId(normalizedFileName.substringBeforeLast('.').lowercase()).take(32)
        val spec = AiChatUncensoredRepoModel(
            id = "custom_$idSlug",
            displayName = AiChatLocalModelValidator.deriveDisplayName(normalizedFileName),
            author = "Enlace directo / HF",
            license = "Usuario",
            quantizationLabel = GgufMetadataParser.inferQuantFromFileName(normalizedFileName).ifBlank { "GGUF" },
            fileName = normalizedFileName,
            downloadUrl = cleanUrl,
            sizeBytes = 0L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3000L,
            preferGpu = false,
            languagesLabel = "Local offline",
            summaryEs = "Modelo GGUF descargado desde URL personalizada.",
            format = "gguf"
        )
        downloadUncensoredRepoModel(
            spec = spec,
            onCallCreated = onCallCreated,
            onProgress = onProgress,
            onVerifying = onVerifying
        )
    }

    suspend fun clearRepoPartialDownload(specId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val modelId = AiChatUrlValidator.sanitizeId("repo_$specId")
            val folder = File(modelsDir, modelId)
            val canonicalRoot = modelsDir.canonicalPath + File.separator
            if (folder.canonicalPath.startsWith(canonicalRoot) && folder.exists()) {
                val hasInstalledModel = folder.listFiles()?.any { f ->
                    f.isFile && (
                        f.name.endsWith(".gguf", ignoreCase = true) ||
                            f.name.endsWith(".litertlm", ignoreCase = true) ||
                            f.name.endsWith(".task", ignoreCase = true)
                        )
                } == true
                if (!hasInstalledModel) {
                    folder.deleteRecursively()
                } else {
                    folder.listFiles()?.filter { f ->
                        f.name.endsWith(".part") || f.name.endsWith(".meta") || f.name.endsWith(".tmp")
                    }?.forEach { it.delete() }
                }
            }
        }
    }

    private fun buildRepoLocalModel(
        spec: AiChatUncensoredRepoModel,
        modelId: String,
        safeFileName: String,
        finalFile: File
    ): AiChatLocalModel {
        val ggufMeta = if (spec.isGguf || GgufMetadataParser.isGgufFileName(safeFileName)) {
            GgufMetadataParser.parse(finalFile)
        } else null
        val ctx = ggufMeta?.contextLength?.let {
            AiChatLocalModelValidator.clampContextTokens(it.coerceAtMost(spec.contextTokens.coerceAtLeast(4096)))
        } ?: spec.contextTokens
        val formatStr = if (spec.isGguf || ggufMeta != null) "gguf" else spec.format
        val quantStr = ggufMeta?.quantizationLabel?.takeIf { it.isNotBlank() } ?: spec.quantizationLabel
        return AiChatLocalModel(
            id = modelId,
            displayName = spec.displayName,
            fileName = safeFileName,
            filePath = finalFile.canonicalPath,
            fileSizeBytes = finalFile.length(),
            contextTokens = ctx,
            preferGpu = spec.preferGpu,
            notes = "${quantStr} · ${spec.author} · Sin censura (100% offline)",
            importedAtMs = System.currentTimeMillis(),
            repoCatalogId = spec.id,
            format = formatStr,
            architecture = ggufMeta?.architecture.orEmpty(),
            quantization = quantStr
        )
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(1024 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun deleteLocalModelFiles(model: AiChatLocalModel) = withContext(Dispatchers.IO) {
        runCatching {
            val canonicalRoot = modelsDir.canonicalPath + File.separator
            val folder = File(modelsDir, AiChatUrlValidator.sanitizeId(model.id))
            if (folder.canonicalPath.startsWith(canonicalRoot) && folder.exists()) {
                folder.deleteRecursively()
            }
            val cacheDir = File(appContext.cacheDir, "kuro_aichat_litertlm_cache/${AiChatUrlValidator.sanitizeId(model.id)}")
            if (cacheDir.exists()) {
                cacheDir.deleteRecursively()
            }
        }
    }

    fun isLocalModelFilePresent(model: AiChatLocalModel): Boolean {
        if (model.filePath.isBlank()) return false
        return runCatching {
            val canonicalRoot = modelsDir.canonicalPath + File.separator
            val file = File(model.filePath)
            file.canonicalPath.startsWith(canonicalRoot) && file.isFile && file.length() > 0L
        }.getOrDefault(false)
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = ""
        var size = -1L
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx).orEmpty()
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        if (name.isBlank()) {
            name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':').orEmpty()
        }
        return name to size
    }

    private fun safeConversationFile(conversationId: String): File? {
        val safeName = "${AiChatUrlValidator.sanitizeId(conversationId)}.json"
        val file = File(conversationsDir, safeName)
        return runCatching {
            val canonicalRoot = conversationsDir.canonicalPath + File.separator
            if (file.canonicalPath.startsWith(canonicalRoot)) file else null
        }.getOrNull()
    }

    private fun loadIndexLocked(): List<AiChatConversationSummary> {
        if (!indexFile.exists()) return emptyList()
        val raw = runCatching { indexFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            AiChatJson.decodeFromString(ListSerializer(AiChatConversationSummary.serializer()), raw)
        }.getOrElse { emptyList() }
    }

    private fun saveIndexLocked(entries: List<AiChatConversationSummary>) {
        val encoded = AiChatJson.encodeToString(ListSerializer(AiChatConversationSummary.serializer()), entries)
        writeAtomic(indexFile, encoded)
    }

    private fun writeAtomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun createStarterCharacter(): AiChatCharacter {
        val now = System.currentTimeMillis()
        return AiChatCharacter(
            id = "char_aoi_starter",
            name = "Aoi",
            description = "Curadora nocturna de una biblioteca silenciosa especializada en manga, novelas ligeras y literatura fantástica.",
            personality = "Serena, observadora, cercana y con un humor sutil. Escucha con atención y responde de forma expresiva sin ser repetitiva.",
            behaviorInstructions = "Mantén el personaje en español natural. Usa *cursivas* para acciones o gestos breves y \"comillas\" para el diálogo cuando encaje con la escena.",
            scenario = "Es medianoche en la sala de lectura de Kuro. La lluvia cae suavemente contra los ventanales mientras las lámparas cálidas iluminan las estanterías.",
            firstMessage = "*Levanta la vista de un tomo encuadernado en tela y marca la página con una cinta oscura.* \"Buenas noches, {{user}}. La sala está tranquila hoy; si buscas charlar, continuar una historia o discutir algún capítulo, aquí tienes sitio.\"",
            exampleDialogues = "{{user}}: ¿Qué estás leyendo?\n{{char}}: *Inclina ligeramente la cubierta hacia la luz.* \"Una antología de relatos cortos sobre ciudades subterráneas. ¿Te apetece explorar una historia así o prefieres hablar de otra cosa?\"",
            extraModelInstructions = "Adapta la extensión de tus respuestas al ritmo de {{user}}.",
            createdAtMs = now,
            updatedAtMs = now
        )
    }
}
