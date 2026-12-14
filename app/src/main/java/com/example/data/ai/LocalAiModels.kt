package com.example.data.ai

import android.content.Context
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class AiOutputScale(
    val factor: Int,
    val labelEs: String,
    val detailEs: String
) {
    X2_FROM_4X(
        factor = 2,
        labelEs = "2× IA",
        detailEs = "Inferencia neural 4× + supermuestreo 2× (más rápido y ligero)"
    ),
    X4_NATIVE(
        factor = 4,
        labelEs = "4× IA",
        detailEs = "Superresolución neural nativa 4× (máxima ampliación)"
    )
}

enum class AiTileQualityMode(
    val tileSize: Int,
    val overlap: Int,
    val labelEs: String,
    val detailEs: String
) {
    CONSERVATIVE(
        tileSize = 128,
        overlap = 12,
        labelEs = "Bajo consumo",
        detailEs = "Bloques compactos (0.75× del límite de RAM) para priorizar estabilidad"
    ),
    BALANCED(
        tileSize = 192,
        overlap = 16,
        labelEs = "Equilibrado (Rápido)",
        detailEs = "Adapta el tamaño de bloque automáticamente a la RAM permitida"
    ),
    HIGH(
        tileSize = 256,
        overlap = 16,
        labelEs = "Bloques grandes",
        detailEs = "Máximo tamaño de bloque permitido por tu RAM (mínimas pasadas ONNX)"
    )
}

data class LocalAiModelSpec(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val architecture: String,
    val recommendedFor: String,
    val downloadUrl: String,
    val fileName: String,
    val expectedBytes: Long,
    val sha256: String,
    val opsetVersion: Int,
    val nativeScaleFactor: Int,
    val minRecommendedRamMb: Int,
    val description: String
) {
    val approximateSizeMb: String
        get() = String.format(java.util.Locale.US, "%.1f MB", expectedBytes / (1024.0 * 1024.0))
}

enum class LocalAiModelInstallStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    READY,
    ERROR
}

data class LocalAiModelState(
    val spec: LocalAiModelSpec,
    val status: LocalAiModelInstallStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = spec.expectedBytes,
    val sha256Verified: Boolean = false,
    val activeProvider: String = "",
    val errorMessage: String? = null
)

object AiModelCatalog {

    val MODELS: List<LocalAiModelSpec> = listOf(
        LocalAiModelSpec(
            id = "realesr_animevideo_v3_x4",
            displayName = "RealESR AnimeVideo v3 (4×)",
            shortBadge = "Ligero · Rápido",
            architecture = "SRVGGNetCompact · ONNX float32 (Opset 16)",
            recommendedFor = "Manga, lineart y páginas escaneadas",
            downloadUrl = "https://huggingface.co/tidus2102/Real-ESRGAN/resolve/main/RealESR-AnimeVideo-v3_x4.onnx",
            fileName = "RealESR-AnimeVideo-v3_x4.onnx",
            expectedBytes = 2_495_473L,
            sha256 = "00ece3ac21c43ee31459216b5174b2cea0c5325044c5142aeb840f4890e175ff",
            opsetVersion = 16,
            nativeScaleFactor = 4,
            minRecommendedRamMb = 2048,
            description = "Red neuronal compacta de superresolución local (~2.4 MB). Limpia ruido JPEG, reconstruye trazos de tinta y duplica o cuadruplica resolución con bajo consumo de RAM."
        ),
        LocalAiModelSpec(
            id = "upscayl_lite_4x",
            displayName = "Upscayl Lite 4× (Art & Webtoon)",
            shortBadge = "Color y Fotos",
            architecture = "Compact ESRGAN · ONNX float32 (Opset 17)",
            recommendedFor = "Webtoons a color, portadas y fotografías",
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/upscayl-lite-4x.onnx",
            fileName = "upscayl-lite-4x.onnx",
            expectedBytes = 4_868_758L,
            sha256 = "b5c3a495c002ed4828d96fbe2f31ab7542d3738298a2f2aac6dd181d514cd30f",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            minRecommendedRamMb = 3072,
            description = "Modelo neuronal ligero (~4.6 MB) entrenado para ilustración digital a color, webtoons y fotografía con reconstrucción equilibrada de texturas."
        ),
        LocalAiModelSpec(
            id = "realesrgan_anime_4b",
            displayName = "RealESRGAN Anime 4B (4×)",
            shortBadge = "Equilibrado",
            architecture = "RRDBNet 4-Block · ONNX float32 (Opset 13)",
            recommendedFor = "Manga B/N e ilustración de alto detalle",
            downloadUrl = "https://huggingface.co/deepghs/imgutils-models/resolve/main/real_esrgan/RealESRGAN_x4plus_anime_4B32F.onnx",
            fileName = "RealESRGAN_x4plus_anime_4B32F.onnx",
            expectedBytes = 5_156_099L,
            sha256 = "2208c7ae8db793330abf1248fbce15585ad317e921c456265572836b92926c9a",
            opsetVersion = 13,
            nativeScaleFactor = 4,
            minRecommendedRamMb = 3072,
            description = "Red residual RRDB de 4 bloques (~4.9 MB) orientada a recuperación de tramas, bordes finos y eliminación de artefactos de compresión."
        ),
        LocalAiModelSpec(
            id = "realesrgan_anime_6b",
            displayName = "RealESRGAN x4plus Anime 6B",
            shortBadge = "Máximo detalle",
            architecture = "RRDBNet 6-Block · ONNX float32 (Opset 13)",
            recommendedFor = "Reconstrucción profunda (gama media/alta)",
            downloadUrl = "https://huggingface.co/deepghs/imgutils-models/resolve/main/real_esrgan/RealESRGAN_x4plus_anime_6B.onnx",
            fileName = "RealESRGAN_x4plus_anime_6B.onnx",
            expectedBytes = 17_906_556L,
            sha256 = "2648cab4c4343541c1aa291c6754e9e8edbe7a813fffc2a677423dd12cb6b7f7",
            opsetVersion = 13,
            nativeScaleFactor = 4,
            minRecommendedRamMb = 4096,
            description = "Arquitectura RRDB completa de 6 bloques (~17.1 MB) para máxima fidelidad en manga y arte lineal. Requiere mayor tiempo de cómputo por bloque."
        )
    )

    val DEFAULT_MODEL: LocalAiModelSpec = MODELS.first()

    fun findById(id: String?): LocalAiModelSpec =
        MODELS.firstOrNull { it.id == id } ?: DEFAULT_MODEL
}

object LocalAiModelManager {

    private const val MODELS_DIR_NAME = "kuro_ai_models"

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    fun getModelsDir(context: Context): File =
        File(context.filesDir, MODELS_DIR_NAME).apply { mkdirs() }

    fun getModelFile(context: Context, spec: LocalAiModelSpec): File =
        File(getModelsDir(context), spec.fileName)

    private fun getVerifiedMarkerFile(context: Context, spec: LocalAiModelSpec): File =
        File(getModelsDir(context), "${spec.fileName}.sha256")

    fun inspectAllModels(context: Context): List<LocalAiModelState> {
        return AiModelCatalog.MODELS.map { spec ->
            inspectModel(context, spec)
        }
    }

    fun inspectModel(context: Context, spec: LocalAiModelSpec): LocalAiModelState {
        val file = getModelFile(context, spec)
        if (!file.exists() || file.length() <= 0L) {
            return LocalAiModelState(
                spec = spec,
                status = LocalAiModelInstallStatus.NOT_DOWNLOADED,
                downloadedBytes = 0L,
                totalBytes = spec.expectedBytes,
                sha256Verified = false
            )
        }
        val actualLen = file.length()
        if (actualLen != spec.expectedBytes) {
            return LocalAiModelState(
                spec = spec,
                status = LocalAiModelInstallStatus.ERROR,
                downloadedBytes = actualLen,
                totalBytes = spec.expectedBytes,
                sha256Verified = false,
                errorMessage = "Archivo incompleto o corrupto ($actualLen / ${spec.expectedBytes} bytes). Vuelve a descargarlo."
            )
        }
        val marker = getVerifiedMarkerFile(context, spec)
        val markerMatches = marker.exists() && runCatching { marker.readText().trim().equals(spec.sha256, ignoreCase = true) }.getOrDefault(false)
        return LocalAiModelState(
            spec = spec,
            status = LocalAiModelInstallStatus.READY,
            downloadedBytes = actualLen,
            totalBytes = spec.expectedBytes,
            sha256Verified = markerMatches,
            activeProvider = OnnxSuperResEngine.cachedProviderFor(spec.id).orEmpty()
        )
    }

    suspend fun downloadAndVerifyModel(
        context: Context,
        spec: LocalAiModelSpec,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): LocalAiModelState = withContext(Dispatchers.IO) {
        val dir = getModelsDir(context)
        val diskCheck = AdaptiveResourceManager.ensureFreeSpace(
            context = context,
            estimatedBytes = spec.expectedBytes + 12L * 1024L * 1024L
        )
        if (!diskCheck.hasEnoughSpace) {
            throw IOException(
                "Espacio insuficiente en el dispositivo para descargar ${spec.displayName} " +
                    "(${diskCheck.availableBytes / (1024 * 1024)} MB libres)."
            )
        }

        val finalFile = getModelFile(context, spec)
        val markerFile = getVerifiedMarkerFile(context, spec)
        val tempFile = File(dir, "${spec.fileName}.${System.nanoTime()}.tmp")

        try {
            val req = Request.Builder()
                .url(spec.downloadUrl)
                .header("Accept", "application/octet-stream,*/*")
                .header("User-Agent", "KuroLibrary-Android/2.5")
                .get()
                .build()

            val call = downloadClient.newCall(req)
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("El servidor devolvió HTTP ${resp.code} al descargar ${spec.displayName}.")
                }
                val body = resp.body ?: throw IOException("Respuesta vacía al descargar ${spec.displayName}.")
                val contentLen = body.contentLength().takeIf { it > 0L } ?: spec.expectedBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var totalRead = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).buffered(64 * 1024).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                totalRead += read
                                onProgress(totalRead, contentLen)
                            }
                        }
                        output.flush()
                    }
                }

                currentCoroutineContext().ensureActive()
                if (tempFile.length() != spec.expectedBytes) {
                    throw IOException(
                        "Tamaño verificado inválido (${tempFile.length()} bytes vs esperados ${spec.expectedBytes} bytes)."
                    )
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
                    throw IOException("La firma SHA-256 del modelo descargado no coincide con el catálogo verificado.")
                }
            }

            currentCoroutineContext().ensureActive()
            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            // Verify actual ONNX Runtime tensor compatibility right on device
            val compat = OnnxSuperResEngine.verifyModelCompatibility(context, spec, finalFile)
            markerFile.writeText(spec.sha256)

            LocalAiModelState(
                spec = spec,
                status = LocalAiModelInstallStatus.READY,
                downloadedBytes = finalFile.length(),
                totalBytes = spec.expectedBytes,
                sha256Verified = true,
                activeProvider = compat.providerLabel
            )
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    suspend fun deleteModel(context: Context, spec: LocalAiModelSpec): LocalAiModelState = withContext(Dispatchers.IO) {
        OnnxSuperResEngine.releaseModelSessionIfLoaded(spec.id)
        val file = getModelFile(context, spec)
        val marker = getVerifiedMarkerFile(context, spec)
        runCatching { file.delete() }
        runCatching { marker.delete() }
        getModelsDir(context)
            .listFiles { f -> f.name.startsWith(spec.fileName) && f.name.endsWith(".tmp") }
            ?.forEach { runCatching { it.delete() } }
        inspectModel(context, spec)
    }

    fun verifyFileSha256(file: File, expectedSha256: String): Boolean {
        if (!file.exists() || !file.isFile) return false
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).buffered(64 * 1024).use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    if (r > 0) digest.update(buf, 0, r)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            hex.equals(expectedSha256, ignoreCase = true)
        }.getOrDefault(false)
    }
}
