package com.example.data.gen

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs

data class ChatImageCleanupTarget(
    val sourceRecordId: String = "",
    val positivePrompt: String = "",
    val providerId: String = "",
    val seed: Long? = null,
    val width: Int = 0,
    val height: Int = 0,
    val createdAtMs: Long = 0L
)

object GeneratedImageStore {

    private const val DIR_NAME = "kuro_generated"
    private const val INDEX_FILE = "history.json"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val storeLock = Any()

    private val _historyVersion = MutableStateFlow(0L)
    val historyVersion: StateFlow<Long> = _historyVersion.asStateFlow()

    fun rootDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun imageFileFor(context: Context, record: GeneratedImageRecord): File =
        File(rootDir(context), record.imageFileName)

    fun loadHistory(context: Context): List<GeneratedImageRecord> = synchronized(storeLock) {
        loadHistoryLocked(context)
    }

    private fun loadHistoryLocked(context: Context): List<GeneratedImageRecord> {
        val index = File(rootDir(context), INDEX_FILE)
        if (!index.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<GeneratedImageRecord>>(index.readText())
                .filter { imageFileFor(context, it).exists() }
        }.getOrDefault(emptyList())
    }

    private fun saveHistoryLocked(context: Context, records: List<GeneratedImageRecord>) {
        File(rootDir(context), INDEX_FILE).writeText(json.encodeToString(records))
        _historyVersion.update { it + 1L }
    }

    fun saveGeneration(
        context: Context,
        bitmap: Bitmap,
        request: GenGenerationRequest,
        modelName: String,
        durationMs: Long,
        usedReferenceImage: Boolean,
        providerId: String = IMAGE_PROVIDER_LOCAL_ONNX_ID,
        providerName: String = "Local (ONNX)"
    ): GeneratedImageRecord {
        val id = "gen_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val fileName = "$id.png"
        val outFile = File(rootDir(context), fileName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }

        val record = GeneratedImageRecord(
            id = id,
            imageFileName = fileName,
            modelId = request.modelId,
            modelName = modelName,
            providerId = providerId,
            providerName = providerName,
            positivePrompt = request.positivePrompt.trim(),
            negativePrompt = request.negativePrompt.trim(),
            styleId = request.styleId,
            width = bitmap.width.coerceAtLeast(request.width),
            height = bitmap.height.coerceAtLeast(request.height),
            steps = request.steps,
            guidanceScale = request.guidanceScale,
            seed = request.seed,
            schedulerName = request.scheduler.name,
            durationMs = durationMs,
            usedReferenceImage = usedReferenceImage,
            referenceStrength = request.referenceStrength,
            createdAtMs = System.currentTimeMillis()
        )

        synchronized(storeLock) {
            val updated = listOf(record) + loadHistoryLocked(context)
            saveHistoryLocked(context, updated)
        }
        return record
    }

    fun saveExternalGeneration(
        context: Context,
        bitmap: Bitmap,
        provider: ImageProviderProfile,
        modelName: String,
        positivePrompt: String,
        negativePrompt: String,
        styleId: String,
        steps: Int,
        guidanceScale: Float,
        seed: Long,
        durationMs: Long
    ): GeneratedImageRecord {
        val id = "gen_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val fileName = "$id.png"
        val outFile = File(rootDir(context), fileName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }

        val record = GeneratedImageRecord(
            id = id,
            imageFileName = fileName,
            modelId = modelName.ifBlank { provider.modelId },
            modelName = modelName.ifBlank { provider.name },
            providerId = provider.id,
            providerName = provider.name,
            positivePrompt = positivePrompt.trim(),
            negativePrompt = negativePrompt.trim(),
            styleId = styleId,
            width = bitmap.width.coerceAtLeast(1),
            height = bitmap.height.coerceAtLeast(1),
            steps = steps,
            guidanceScale = guidanceScale,
            seed = seed,
            schedulerName = provider.kind.shortLabelEs,
            durationMs = durationMs,
            usedReferenceImage = false,
            referenceStrength = 0f,
            createdAtMs = System.currentTimeMillis()
        )

        synchronized(storeLock) {
            val updated = listOf(record) + loadHistoryLocked(context)
            saveHistoryLocked(context, updated)
        }
        return record
    }

    fun deleteRecord(context: Context, recordId: String) {
        synchronized(storeLock) {
            val list = loadHistoryLocked(context)
            val target = list.firstOrNull { it.id == recordId } ?: return
            runCatching { imageFileFor(context, target).delete() }
            val remaining = list.filterNot { it.id == recordId }
            saveHistoryLocked(context, remaining)
        }
    }

    /**
     * Deletes records matching deleted AI Chat image messages (exact ID when available, or legacy
     * metadata match when the message was created before `sourceRecordId` was persisted).
     */
    fun deleteRecordsMatchingChatImages(context: Context, targets: List<ChatImageCleanupTarget>) {
        if (targets.isEmpty()) return
        synchronized(storeLock) {
            val list = loadHistoryLocked(context)
            if (list.isEmpty()) return
            val idsToDelete = mutableSetOf<String>()
            targets.forEach { target ->
                if (target.sourceRecordId.isNotBlank()) {
                    list.filter { it.id == target.sourceRecordId }.forEach { idsToDelete += it.id }
                } else {
                    val promptNorm = target.positivePrompt.trim()
                    list.filter { rec ->
                        val samePrompt = promptNorm.isBlank() || rec.positivePrompt.trim() == promptNorm
                        val sameProvider = target.providerId.isBlank() || rec.providerId == target.providerId
                        val sameDimensions = target.width <= 0 || target.height <= 0 ||
                            (rec.width == target.width && rec.height == target.height)
                        val sameSeedOrWindow = if (target.seed != null) {
                            rec.seed == target.seed
                        } else {
                            target.createdAtMs <= 0L || abs(target.createdAtMs - rec.createdAtMs) <= 1_800_000L
                        }
                        samePrompt && sameProvider && sameDimensions && sameSeedOrWindow
                    }.forEach { idsToDelete += it.id }
                }
            }
            if (idsToDelete.isEmpty()) return
            list.filter { it.id in idsToDelete }.forEach { rec ->
                runCatching { imageFileFor(context, rec).delete() }
            }
            val remaining = list.filterNot { it.id in idsToDelete }
            saveHistoryLocked(context, remaining)
        }
    }

    fun getShareUri(context: Context, record: GeneratedImageRecord): Uri {
        val file = imageFileFor(context, record)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun exportToDevicePictures(context: Context, record: GeneratedImageRecord): Result<String> = runCatching {
        val srcFile = imageFileFor(context, record)
        require(srcFile.exists()) { "La imagen no existe en almacenamiento." }
        val exportName = "Kuro_IA_${record.seed}_${record.width}x${record.height}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, exportName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kuro Generador IA")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("No se pudo crear el archivo en Pictures.")
            resolver.openOutputStream(uri)?.use { out ->
                srcFile.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("No se pudo escribir la imagen exportada.")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Pictures/Kuro Generador IA/$exportName"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Kuro Generador IA"
            ).apply { mkdirs() }
            val dst = File(dir, exportName)
            srcFile.copyTo(dst, overwrite = true)
            dst.absolutePath
        }
    }
}
