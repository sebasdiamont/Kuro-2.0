package com.example.data.gen

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object GenModelDownloadManager {

    private const val MODELS_ROOT = "kuro_gen_models"
    private const val CUSTOM_MODELS_FILE = "kuro_gen_custom_models.json"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS) // allow multi-GB streaming
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val activeDownloads = ConcurrentHashMap<String, Boolean>()
    private val _states = MutableStateFlow<Map<String, GenDownloadState>>(emptyMap())
    val states: StateFlow<Map<String, GenDownloadState>> = _states.asStateFlow()

    fun modelsRootDir(context: Context): File = File(context.filesDir, MODELS_ROOT).apply { mkdirs() }

    fun modelDir(context: Context, modelId: String): File = File(modelsRootDir(context), modelId)

    fun refreshStates(context: Context, models: List<GenModelSpec>) {
        val currentMap = _states.value.toMutableMap()
        for (model in models) {
            if (activeDownloads[model.id] == true) continue
            val dir = resolveExistingModelDir(context, model)
            if (dir != null && isBundleReady(dir, model)) {
                val diskBytes = dirSizeBytes(dir)
                currentMap[model.id] = GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.READY,
                    downloadedBytes = diskBytes,
                    totalBytes = if (model.totalSizeBytes > 0L) model.totalSizeBytes else diskBytes,
                    diskSizeBytes = diskBytes,
                    totalFiles = model.files.size
                )
            } else {
                val existing = currentMap[model.id]
                if (existing == null || existing.status != GenDownloadStatus.ERROR) {
                    currentMap[model.id] = GenDownloadState(
                        modelId = model.id,
                        status = GenDownloadStatus.NOT_DOWNLOADED,
                        totalBytes = model.totalSizeBytes,
                        totalFiles = model.files.size
                    )
                }
            }
        }
        _states.value = currentMap
    }

    fun resolveExistingModelDir(context: Context, model: GenModelSpec): File? {
        val localOverride = model.localRootPath
            ?.takeIf { it.isNotBlank() && !it.startsWith("content://") && !it.startsWith("file://") }
            ?.let(::File)
        if (localOverride != null && localOverride.exists()) return localOverride
        val managed = modelDir(context, model.id)
        return if (managed.exists()) managed else null
    }

    fun isBundleReady(dir: File, model: GenModelSpec): Boolean {
        if (model.isCustom) {
            if (!dir.exists()) return false
            if (model.files.isNotEmpty()) {
                return model.files.all { spec ->
                    val f = File(dir, spec.relativePath)
                    f.exists() && f.length() > 0L && (spec.sizeBytes <= 0L || f.length() == spec.sizeBytes)
                }
            }
            if (dir.isFile) return dir.length() > 0L
            return dir.walkTopDown().any { it.isFile && it.length() > 0L && !it.name.endsWith(".part") }
        }
        val required = listOf(
            "tokenizer/vocab.json",
            "tokenizer/merges.txt",
            "text_encoder/model.onnx",
            "unet/model.onnx",
            "vae_decoder/model.onnx"
        )
        if (!required.all { File(dir, it).let { f -> f.exists() && f.length() > 0L } }) {
            return false
        }
        if (model.files.isNotEmpty()) {
            return model.files.all { spec ->
                val f = File(dir, spec.relativePath)
                f.exists() && (spec.sizeBytes <= 0L || f.length() == spec.sizeBytes)
            }
        }
        return true
    }

    suspend fun importLocalFile(
        context: Context,
        model: GenModelSpec
    ): Result<GenModelSpec> = withContext(Dispatchers.IO) {
        if (activeDownloads.putIfAbsent(model.id, true) != null) {
            return@withContext Result.failure(
                IllegalStateException("La importación de ${model.name} ya está en curso.")
            )
        }
        val targetDir = modelDir(context, model.id)
        val tmpDir = File(modelsRootDir(context), ".tmp_${model.id}")
        try {
            val uri = Uri.parse(model.sourceUrl)
            val rawName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: model.repoId.substringAfterLast('/').ifBlank { "${model.name}.bin" }
            val safeFileName = rawName.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .ifBlank { "${model.id}.bin" }
            val expectedSize = model.totalSizeBytes.coerceAtLeast(0L)

            if (expectedSize > 0L) {
                val stat = StatFs(context.filesDir.absolutePath)
                val freeBytes = stat.availableBytes
                val neededBytes = expectedSize + 64L * 1024L * 1024L
                if (freeBytes < neededBytes) {
                    val neededGb = String.format("%.2f GB", neededBytes / (1024.0 * 1024.0 * 1024.0))
                    val availGb = String.format("%.2f GB", freeBytes / (1024.0 * 1024.0 * 1024.0))
                    throw IllegalStateException(
                        "Espacio insuficiente: se requieren $neededGb y solo hay $availGb libres."
                    )
                }
            }

            tmpDir.deleteRecursively()
            tmpDir.mkdirs()
            val partFile = File(tmpDir, "$safeFileName.part")
            var copied = 0L
            var lastEmit = 0L

            updateState(
                GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.DOWNLOADING,
                    downloadedBytes = 0L,
                    totalBytes = expectedSize,
                    currentFileName = "Copiando $safeFileName...",
                    currentFileIndex = 1,
                    totalFiles = 1
                )
            )

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 150L) {
                            lastEmit = now
                            updateState(
                                GenDownloadState(
                                    modelId = model.id,
                                    status = GenDownloadStatus.DOWNLOADING,
                                    downloadedBytes = copied,
                                    totalBytes = expectedSize.coerceAtLeast(copied),
                                    currentFileName = "Copiando $safeFileName...",
                                    currentFileIndex = 1,
                                    totalFiles = 1
                                )
                            )
                        }
                    }
                    output.flush()
                }
            } ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado.")

            if (copied <= 0L) {
                throw IllegalStateException("El archivo seleccionado está vacío.")
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.mkdirs()
            val finalFile = File(targetDir, safeFileName)
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            tmpDir.deleteRecursively()

            val updatedSpec = model.copy(
                totalSizeBytes = finalFile.length(),
                localRootPath = targetDir.absolutePath,
                isCustom = true
            )
            saveCustomModel(context, updatedSpec)

            val finalBytes = dirSizeBytes(targetDir)
            updateState(
                GenDownloadState(
                    modelId = updatedSpec.id,
                    status = GenDownloadStatus.READY,
                    downloadedBytes = finalBytes,
                    totalBytes = finalBytes,
                    diskSizeBytes = finalBytes,
                    totalFiles = 1
                )
            )
            Result.success(updatedSpec)
        } catch (ce: CancellationException) {
            runCatching { tmpDir.deleteRecursively() }
            updateState(
                GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.NOT_DOWNLOADED,
                    totalBytes = model.totalSizeBytes,
                    totalFiles = 1
                )
            )
            throw ce
        } catch (t: Throwable) {
            runCatching { tmpDir.deleteRecursively() }
            updateState(
                GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.ERROR,
                    totalBytes = model.totalSizeBytes,
                    totalFiles = 1,
                    errorMessage = t.message ?: "No se pudo importar el archivo local."
                )
            )
            Result.failure(t)
        } finally {
            activeDownloads.remove(model.id)
        }
    }

    suspend fun downloadModel(
        context: Context,
        model: GenModelSpec
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!model.isCompatible) {
            return@withContext Result.failure(
                IllegalStateException(model.incompatibilityReason.ifBlank { "Modelo no compatible en este dispositivo." })
            )
        }
        if (model.files.isEmpty()) {
            val localDir = resolveExistingModelDir(context, model)
            if (localDir != null && isBundleReady(localDir, model)) {
                val diskBytes = dirSizeBytes(localDir)
                updateState(
                    GenDownloadState(
                        modelId = model.id,
                        status = GenDownloadStatus.READY,
                        downloadedBytes = diskBytes,
                        totalBytes = diskBytes,
                        diskSizeBytes = diskBytes,
                        totalFiles = 1
                    )
                )
                return@withContext Result.success(localDir)
            }
            if (model.sourceUrl.startsWith("content://") || model.sourceUrl.startsWith("file://")) {
                return@withContext importLocalFile(context, model).map { File(it.localRootPath ?: modelDir(context, it.id).absolutePath) }
            }
            return@withContext Result.failure(
                IllegalStateException("Este modelo no tiene archivos descargables configurados.")
            )
        }
        if (activeDownloads.putIfAbsent(model.id, true) != null) {
            return@withContext Result.failure(
                IllegalStateException("La descarga de ${model.name} ya está en curso.")
            )
        }

        val targetDir = modelDir(context, model.id)
        val tmpDir = File(modelsRootDir(context), ".tmp_${model.id}")
        try {
            if (isBundleReady(targetDir, model)) {
                val diskBytes = dirSizeBytes(targetDir)
                updateState(
                    GenDownloadState(
                        modelId = model.id,
                        status = GenDownloadStatus.READY,
                        downloadedBytes = diskBytes,
                        totalBytes = model.totalSizeBytes,
                        diskSizeBytes = diskBytes,
                        totalFiles = model.files.size
                    )
                )
                return@withContext Result.success(targetDir)
            }

            // Free space check including temporary margin
            val stat = StatFs(context.filesDir.absolutePath)
            val freeBytes = stat.availableBytes
            val marginBytes = 128L * 1024L * 1024L
            val neededBytes = model.totalSizeBytes + marginBytes
            if (freeBytes < neededBytes) {
                val neededGb = String.format("%.2f GB", neededBytes / (1024.0 * 1024.0 * 1024.0))
                val availGb = String.format("%.2f GB", freeBytes / (1024.0 * 1024.0 * 1024.0))
                throw IllegalStateException(
                    "Espacio insuficiente: se requieren $neededGb (con margen temporal) y solo hay $availGb libres."
                )
            }

            tmpDir.mkdirs()
            val totalExpected = model.totalSizeBytes.coerceAtLeast(model.files.sumOf { it.sizeBytes })
            var completedPreviousBytes = 0L

            model.files.forEachIndexed { idx, fileSpec ->
                currentCoroutineContext().ensureActive()
                val stagedFile = File(tmpDir, fileSpec.relativePath)
                stagedFile.parentFile?.mkdirs()

                val alreadyStagedValid = stagedFile.exists() &&
                    fileSpec.sizeBytes > 0L &&
                    stagedFile.length() == fileSpec.sizeBytes &&
                    (fileSpec.sha256.isBlank() || verifySha256(stagedFile, fileSpec.sha256))

                if (alreadyStagedValid) {
                    completedPreviousBytes += stagedFile.length()
                    updateState(
                        GenDownloadState(
                            modelId = model.id,
                            status = GenDownloadStatus.DOWNLOADING,
                            downloadedBytes = completedPreviousBytes,
                            totalBytes = totalExpected,
                            currentFileName = fileSpec.relativePath,
                            currentFileIndex = idx + 1,
                            totalFiles = model.files.size
                        )
                    )
                } else {
                    val partFile = File(stagedFile.parentFile, "${stagedFile.name}.part")
                    if (partFile.exists()) partFile.delete()
                    streamDownloadFile(
                        url = fileSpec.downloadUrl,
                        destPart = partFile,
                        expectedBytes = fileSpec.sizeBytes,
                        onBytes = { fileDownloaded ->
                            updateState(
                                GenDownloadState(
                                    modelId = model.id,
                                    status = GenDownloadStatus.DOWNLOADING,
                                    downloadedBytes = (completedPreviousBytes + fileDownloaded).coerceAtMost(totalExpected),
                                    totalBytes = totalExpected,
                                    currentFileName = fileSpec.relativePath,
                                    currentFileIndex = idx + 1,
                                    totalFiles = model.files.size
                                )
                            )
                        }
                    )
                    currentCoroutineContext().ensureActive()

                    if (fileSpec.sha256.isNotBlank()) {
                        updateState(
                            GenDownloadState(
                                modelId = model.id,
                                status = GenDownloadStatus.VERIFYING,
                                downloadedBytes = completedPreviousBytes + partFile.length(),
                                totalBytes = totalExpected,
                                currentFileName = "Verificando SHA-256: ${fileSpec.relativePath}",
                                currentFileIndex = idx + 1,
                                totalFiles = model.files.size
                            )
                        )
                        if (!verifySha256(partFile, fileSpec.sha256)) {
                            partFile.delete()
                            throw IllegalStateException(
                                "La verificación SHA-256 falló para ${fileSpec.relativePath}."
                            )
                        }
                    }

                    if (stagedFile.exists()) stagedFile.delete()
                    if (!partFile.renameTo(stagedFile)) {
                        partFile.copyTo(stagedFile, overwrite = true)
                        partFile.delete()
                    }
                    completedPreviousBytes += stagedFile.length()
                }
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            if (!tmpDir.renameTo(targetDir)) {
                tmpDir.copyRecursively(targetDir, overwrite = true)
                tmpDir.deleteRecursively()
            }

            val finalBytes = dirSizeBytes(targetDir)
            updateState(
                GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.READY,
                    downloadedBytes = finalBytes,
                    totalBytes = finalBytes,
                    diskSizeBytes = finalBytes,
                    totalFiles = model.files.size
                )
            )
            Result.success(targetDir)
        } catch (ce: CancellationException) {
            runCatching { tmpDir.deleteRecursively() }
            updateState(
                GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.NOT_DOWNLOADED,
                    totalBytes = model.totalSizeBytes,
                    totalFiles = model.files.size
                )
            )
            throw ce
        } catch (t: Throwable) {
            updateState(
                GenDownloadState(
                    modelId = model.id,
                    status = GenDownloadStatus.ERROR,
                    totalBytes = model.totalSizeBytes,
                    totalFiles = model.files.size,
                    errorMessage = t.message ?: "Error de descarga"
                )
            )
            Result.failure(t)
        } finally {
            activeDownloads.remove(model.id)
        }
    }

    fun deleteModel(context: Context, model: GenModelSpec): Long {
        val dir = modelDir(context, model.id)
        val tmpDir = File(modelsRootDir(context), ".tmp_${model.id}")
        var freed = 0L
        if (dir.exists()) {
            freed += dirSizeBytes(dir)
            dir.deleteRecursively()
        }
        if (tmpDir.exists()) {
            freed += dirSizeBytes(tmpDir)
            tmpDir.deleteRecursively()
        }
        updateState(
            GenDownloadState(
                modelId = model.id,
                status = GenDownloadStatus.NOT_DOWNLOADED,
                totalBytes = model.totalSizeBytes,
                totalFiles = model.files.size
            )
        )
        return freed
    }

    fun cleanupOrphanTempDirs(context: Context): Long {
        val root = modelsRootDir(context)
        var freed = 0L
        root.listFiles()?.forEach { child ->
            if (child.name.startsWith(".tmp_") && activeDownloads[child.name.removePrefix(".tmp_")] != true) {
                freed += dirSizeBytes(child)
                child.deleteRecursively()
            }
        }
        return freed
    }

    fun totalManagedStorageBytes(context: Context): Long = dirSizeBytes(modelsRootDir(context))

    fun loadCustomModels(context: Context): List<GenModelSpec> {
        val f = File(context.filesDir, CUSTOM_MODELS_FILE)
        if (!f.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<GenModelSpec>>(f.readText()) }.getOrDefault(emptyList())
    }

    fun saveCustomModel(context: Context, spec: GenModelSpec) {
        val list = loadCustomModels(context).filterNot { it.id == spec.id }.toMutableList()
        list.add(0, spec)
        runCatching {
            File(context.filesDir, CUSTOM_MODELS_FILE).writeText(json.encodeToString(list))
        }
    }

    fun removeCustomModel(context: Context, model: GenModelSpec): Long {
        val freed = deleteModel(context, model)
        val remaining = loadCustomModels(context).filterNot { it.id == model.id }
        runCatching {
            File(context.filesDir, CUSTOM_MODELS_FILE).writeText(json.encodeToString(remaining))
        }
        return freed
    }

    private suspend fun streamDownloadFile(
        url: String,
        destPart: File,
        expectedBytes: Long,
        onBytes: (Long) -> Unit
    ) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "KuroLibrary-Android/2.5")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} al descargar $url")
            }
            val body = resp.body ?: throw IllegalStateException("Respuesta vacía en $url")
            body.byteStream().use { input ->
                FileOutputStream(destPart).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    var lastReport = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        total += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 160L) {
                            lastReport = now
                            onBytes(total)
                        }
                    }
                    output.flush()
                    if (expectedBytes > 0L && total != expectedBytes) {
                        throw IllegalStateException(
                            "Tamaño inesperado en ${destPart.name}: recibidos $total bytes, esperados $expectedBytes bytes."
                        )
                    }
                    onBytes(total)
                }
            }
        }
    }

    private fun verifySha256(file: File, expectedHex: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
        return actualHex.equals(expectedHex.trim(), ignoreCase = true)
    }

    fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var sum = 0L
        file.listFiles()?.forEach { sum += dirSizeBytes(it) }
        return sum
    }

    private fun updateState(state: GenDownloadState) {
        _states.update { prev -> prev + (state.modelId to state) }
    }
}
