package com.example.data.gen

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

@Serializable
data class PerchanceSavedImageEntry(
    val id: String,
    val fileName: String,
    val prompt: String = "",
    val providerId: String = "",
    val providerName: String = "",
    val pageUrl: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val savedAtMs: Long = 0L,
    val sizeBytes: Long = 0L
)

/**
 * Almacenamiento local persistente para las imágenes guardadas desde la interfaz web de Perchance
 * y proveedores web compatibles, sin depender de red ni borrar resultados entre sesiones.
 */
object PerchanceLocalGalleryStore {

    private const val DIR_NAME = "kuro_perchance_gallery"
    private const val INDEX_FILE = "gallery.json"
    private val ioLock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    fun rootDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun imageFileFor(context: Context, entry: PerchanceSavedImageEntry): File =
        File(rootDir(context), entry.fileName)

    fun loadAll(context: Context): List<PerchanceSavedImageEntry> = synchronized(ioLock) {
        loadAllLocked(context)
    }

    fun saveBitmap(
        context: Context,
        bitmap: Bitmap,
        prompt: String,
        providerId: String,
        providerName: String,
        pageUrl: String
    ): Result<PerchanceSavedImageEntry> = synchronized(ioLock) {
        runCatching {
            require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
                "La imagen ya no está disponible en memoria."
            }
            val id = "pg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val fileName = "$id.png"
            val dir = rootDir(context)
            val tmpFile = File(dir, "$fileName.tmp")
            val outFile = File(dir, fileName)
            FileOutputStream(tmpFile).use { fos ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                check(ok) { "No se pudo codificar la imagen en PNG." }
                fos.flush()
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }

            val entry = PerchanceSavedImageEntry(
                id = id,
                fileName = fileName,
                prompt = prompt.trim(),
                providerId = providerId,
                providerName = providerName.trim(),
                pageUrl = pageUrl.trim(),
                width = bitmap.width,
                height = bitmap.height,
                savedAtMs = System.currentTimeMillis(),
                sizeBytes = outFile.length()
            )
            val updated = listOf(entry) + loadAllLocked(context)
            writeIndexLocked(context, updated)
            entry
        }
    }

    fun deleteEntry(context: Context, entryId: String): List<PerchanceSavedImageEntry> = synchronized(ioLock) {
        val current = loadAllLocked(context)
        val target = current.firstOrNull { it.id == entryId }
        if (target != null) {
            runCatching { imageFileFor(context, target).delete() }
        }
        val remaining = current.filterNot { it.id == entryId }
        writeIndexLocked(context, remaining)
        remaining
    }

    fun decodeBitmapForImport(context: Context, entry: PerchanceSavedImageEntry): Bitmap? {
        val file = imageFileFor(context, entry)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val maxEdge = max(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (maxEdge / sample > 2048) sample *= 2
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        }.getOrNull()
    }

    fun exportBitmapToDevicePictures(context: Context, bitmap: Bitmap): Result<String> = runCatching {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            "La imagen ya no está disponible en memoria."
        }
        val stamp = System.currentTimeMillis()
        val exportName = "Kuro_Perchance_${stamp}_${bitmap.width}x${bitmap.height}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, exportName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kuro Perchance")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("No se pudo crear el archivo en Pictures.")
            resolver.openOutputStream(uri)?.use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                check(ok) { "No se pudo codificar la imagen en PNG." }
                out.flush()
            } ?: throw IllegalStateException("No se pudo escribir la imagen exportada.")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Pictures/Kuro Perchance/$exportName"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Kuro Perchance"
            ).apply { mkdirs() }
            val dst = File(dir, exportName)
            FileOutputStream(dst).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                check(ok) { "No se pudo codificar la imagen en PNG." }
                out.flush()
            }
            dst.absolutePath
        }
    }

    fun exportToDevicePictures(context: Context, entry: PerchanceSavedImageEntry): Result<String> = runCatching {
        val srcFile = imageFileFor(context, entry)
        require(srcFile.exists()) { "La imagen no existe en el almacenamiento local." }
        val exportName = "Kuro_Perchance_${entry.savedAtMs}_${entry.width}x${entry.height}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, exportName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kuro Perchance")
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
            "Pictures/Kuro Perchance/$exportName"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Kuro Perchance"
            ).apply { mkdirs() }
            val dst = File(dir, exportName)
            srcFile.copyTo(dst, overwrite = true)
            dst.absolutePath
        }
    }

    private fun loadAllLocked(context: Context): List<PerchanceSavedImageEntry> {
        val index = File(rootDir(context), INDEX_FILE)
        if (!index.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<PerchanceSavedImageEntry>>(index.readText())
                .filter { imageFileFor(context, it).exists() }
                .sortedByDescending { it.savedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexLocked(context: Context, entries: List<PerchanceSavedImageEntry>) {
        val dir = rootDir(context)
        val tmp = File(dir, "$INDEX_FILE.tmp")
        val target = File(dir, INDEX_FILE)
        tmp.writeText(json.encodeToString(entries))
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }
}
