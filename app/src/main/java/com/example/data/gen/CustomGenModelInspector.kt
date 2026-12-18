package com.example.data.gen

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

data class SafetensorsHeaderInspection(
    val architecture: GenArchitecture,
    val precision: GenPrecision,
    val tensorCount: Int,
    val isLora: Boolean
)

/**
 * Inspects custom models from Hugging Face, Civitai, direct URLs, and local Android files/folders.
 * Never assumes raw .safetensors / .ckpt / SDXL / FLUX / Z-Image weights can run directly on Android.
 */
object CustomGenModelInspector {

    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun inspectRemoteSource(input: String): GenCustomInspectionResult = withContext(Dispatchers.IO) {
        val trimmed = input.trim()
        require(trimmed.isNotBlank()) { "Introduce un enlace o repositorio válido." }

        val hfRepo = parseHuggingFaceRepoId(trimmed)
        if (hfRepo != null) {
            return@withContext inspectHuggingFaceRepo(hfRepo)
        }

        val civitaiId = parseCivitaiModelId(trimmed)
        if (civitaiId != null) {
            return@withContext inspectCivitaiModel(civitaiId, trimmed)
        }

        inspectDirectUrl(trimmed)
    }

    suspend fun inspectLocalFileUri(context: Context, uri: Uri): GenCustomInspectionResult = withContext(Dispatchers.IO) {
        val name = queryDisplayName(context, uri)
        val lower = name.lowercase()
        val sizeBytes = queryFileSize(context, uri)
        val ext = name.substringAfterLast('.', "bin").uppercase()

        val isSafetensors = lower.endsWith(".safetensors")
        val header = if (isSafetensors) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    inspectSafetensorsStream(stream)
                }
            }.getOrNull()
        } else null

        val arch = header?.architecture ?: GenArchitecture.UNKNOWN
        val prec = header?.precision ?: GenPrecision.MIXED_UNKNOWN

        val spec = GenModelSpec(
            id = "custom_file_${System.currentTimeMillis()}",
            name = name.substringBeforeLast('.').ifBlank { name },
            author = "Archivo local",
            repoId = "local/$name",
            familyLabel = "Archivo local .$ext",
            architecture = arch,
            precision = prec,
            engineType = GenEngineType.ORT_ONNX_SD_FP16,
            primarySpecialty = GenSpecialty.GENERAL_LIGHT,
            specialties = listOf(GenSpecialty.GENERAL_LIGHT, GenSpecialty.ILLUSTRATION),
            licenseName = "Local",
            licenseSummary = "Archivo importado del dispositivo.",
            isCompatible = true,
            supportsImg2Img = true,
            hasSafetyCheckerInRepo = false,
            safetyNote = "Modelo local importado (.$ext).",
            defaultScheduler = GenSchedulerType.EULER,
            recommendedSteps = 16,
            minSteps = 4,
            maxSteps = 32,
            recommendedCfg = 7.0f,
            minCfg = 1.0f,
            maxCfg = 12.0f,
            recommendedMaxDim = 512,
            totalSizeBytes = sizeBytes,
            estimatedPeakRamMb = estimateRamForArch(arch, prec, sizeBytes),
            minRequiredRamMb = 2000L,
            recommendedRamMb = 4000L,
            updatedAt = "Local",
            sourceUrl = uri.toString(),
            description = "Modelo local importado ($name).",
            isCustom = true,
            localRootPath = null
        )

        GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
            sourceInput = uri.toString(),
            detectedName = name,
            author = "Archivo local",
            versionOrDate = "Archivo local ($ext)",
            architecture = arch,
            formatLabel = "Archivo .$ext",
            precision = prec,
            totalSizeBytes = sizeBytes,
            licenseName = "Local",
            estimatedRamMb = spec.estimatedPeakRamMb,
            requiredEngine = "Archivo local listo",
            isCompatible = true,
            compatibilitySummary = "Archivo .$ext detectado. Ya lo tienes en tu dispositivo: pulsa «Añadir modelo» para importarlo sin descargar nada.",
            importableModelSpec = spec
        )
    }

    suspend fun inspectAndImportLocalFolder(
        context: Context,
        treeUri: Uri
    ): GenCustomInspectionResult = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("No se pudo acceder a la carpeta seleccionada.")

        val folderName = rootDoc.name ?: "Modelo local"
        val unetDoc = rootDoc.findFile("unet")
        val unetBytes = (unetDoc?.findFile("model.onnx")?.length() ?: unetDoc?.findFile("model.gguf")?.length() ?: 0L) +
            (unetDoc?.findFile("model.onnx_data")?.length() ?: 0L)
        val teDoc = rootDoc.findFile("text_encoder")
        val teBytes = teDoc?.findFile("model.onnx")?.length() ?: teDoc?.findFile("model.gguf")?.length() ?: 0L

        val modelId = "custom_local_${System.currentTimeMillis()}"
        val destDir = GenModelDownloadManager.modelDir(context, modelId).apply { mkdirs() }
        var copiedBytes = 0L
        var copiedFiles = 0

        fun copyTreeRecursive(dirDoc: DocumentFile, outDir: File) {
            dirDoc.listFiles().forEach { child ->
                val cname = child.name?.takeIf { it.isNotBlank() && !it.startsWith(".") } ?: return@forEach
                if (child.isDirectory) {
                    val subOut = File(outDir, cname).apply { mkdirs() }
                    copyTreeRecursive(child, subOut)
                } else if (child.isFile) {
                    copiedBytes += copyDocFile(context, child, File(outDir, cname))
                    copiedFiles++
                }
            }
        }

        try {
            copyTreeRecursive(rootDoc, destDir)
        } catch (t: Throwable) {
            destDir.deleteRecursively()
            throw t
        }

        if (copiedFiles == 0) {
            destDir.deleteRecursively()
            return@withContext GenCustomInspectionResult(
                sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
                sourceInput = treeUri.toString(),
                detectedName = folderName,
                author = "Carpeta del dispositivo",
                versionOrDate = "Vacía",
                architecture = GenArchitecture.UNKNOWN,
                formatLabel = "Carpeta local",
                precision = GenPrecision.MIXED_UNKNOWN,
                totalSizeBytes = 0L,
                licenseName = "Local",
                estimatedRamMb = 0,
                requiredEngine = "Local",
                isCompatible = false,
                compatibilitySummary = "La carpeta seleccionada no contiene archivos."
            )
        }

        val hasOnnxGraph = File(destDir, "unet/model.onnx").exists() &&
            File(destDir, "text_encoder/model.onnx").exists() &&
            File(destDir, "vae_decoder/model.onnx").exists()
        val precision = when {
            unetBytes in 1L..2_100_000_000L -> GenPrecision.FP16
            unetBytes > 2_100_000_000L -> GenPrecision.FP32
            else -> GenPrecision.MIXED_UNKNOWN
        }
        val arch = when {
            !hasOnnxGraph -> GenArchitecture.UNKNOWN
            teBytes > 550_000_000L -> GenArchitecture.SD_2_X
            unetBytes in 1L..800_000_000L -> GenArchitecture.TINY_SD
            unetBytes in 800_000_001L..1_350_000_000L -> GenArchitecture.SMALL_SD
            else -> GenArchitecture.SD_1_5
        }
        val hasVaeEnc = File(destDir, "vae_encoder/model.onnx").exists() || File(destDir, "vae_encoder/model.gguf").exists()
        val spec = GenModelSpec(
            id = modelId,
            name = folderName,
            author = "Importado localmente",
            repoId = "local/$folderName",
            familyLabel = if (hasOnnxGraph) arch.label else "Carpeta local ($copiedFiles archivos)",
            architecture = arch,
            precision = precision,
            engineType = if (precision == GenPrecision.FP32) GenEngineType.ORT_ONNX_SD_FP32 else GenEngineType.ORT_ONNX_SD_FP16,
            primarySpecialty = GenSpecialty.GENERAL_LIGHT,
            specialties = listOf(GenSpecialty.GENERAL_LIGHT, GenSpecialty.ILLUSTRATION),
            licenseName = "Archivo local del usuario",
            licenseSummary = "Importado directamente desde almacenamiento del dispositivo (100% offline).",
            isCompatible = true,
            supportsImg2Img = hasVaeEnc,
            hasSafetyCheckerInRepo = false,
            safetyNote = "Carpeta local importada manualmente por el usuario.",
            defaultScheduler = GenSchedulerType.EULER,
            recommendedSteps = if (arch == GenArchitecture.TINY_SD) 14 else 18,
            minSteps = 4,
            maxSteps = 32,
            recommendedCfg = 7.0f,
            minCfg = 1.0f,
            maxCfg = 12.0f,
            recommendedMaxDim = 512,
            totalSizeBytes = copiedBytes,
            estimatedPeakRamMb = estimateRamForArch(arch, precision, copiedBytes),
            minRequiredRamMb = 2000L,
            recommendedRamMb = 4000L,
            updatedAt = "Local",
            sourceUrl = treeUri.toString(),
            description = "Carpeta local importada ($copiedFiles archivo(s)) sin descargar nada.",
            isCustom = true,
            localRootPath = destDir.absolutePath
        )

        GenModelDownloadManager.saveCustomModel(context, spec)

        GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
            sourceInput = treeUri.toString(),
            detectedName = folderName,
            author = "Importado del dispositivo",
            versionOrDate = "Offline listo",
            architecture = arch,
            formatLabel = "Carpeta local ($copiedFiles archivos)",
            precision = precision,
            totalSizeBytes = copiedBytes,
            licenseName = "Local",
            estimatedRamMb = spec.estimatedPeakRamMb,
            requiredEngine = if (hasOnnxGraph) spec.engineType.labelEs else "Almacenamiento local listo",
            isCompatible = true,
            compatibilitySummary = "Carpeta importada localmente ($copiedFiles archivo(s)) sin descargar nada.",
            importableModelSpec = spec
        )
    }

    private fun inspectHuggingFaceRepo(repoId: String): GenCustomInspectionResult {
        val metaReq = Request.Builder()
            .url("https://huggingface.co/api/models/$repoId")
            .header("User-Agent", "KuroLibrary-Android/2.5")
            .build()
        val metaObj = http.newCall(metaReq).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("No se encontró el repositorio '$repoId' en Hugging Face (HTTP ${r.code}).")
            json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
        }

        val treeReq = Request.Builder()
            .url("https://huggingface.co/api/models/$repoId/tree/main?recursive=true")
            .header("User-Agent", "KuroLibrary-Android/2.5")
            .build()
        val treeArr = http.newCall(treeReq).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("No se pudo leer la lista de archivos de '$repoId'.")
            json.parseToJsonElement(r.body?.string().orEmpty()).jsonArray
        }

        val allFiles = treeArr.mapNotNull { el ->
            val o = el.jsonObject
            if (o["type"]?.jsonPrimitive?.content != "file") return@mapNotNull null
            val path = o["path"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val size = o["size"]?.jsonPrimitive?.longOrNull ?: 0L
            val sha = (o["lfs"] as? JsonObject)?.get("oid")?.jsonPrimitive?.content.orEmpty()
            GenModelFileSpec(
                relativePath = path,
                downloadUrl = "https://huggingface.co/$repoId/resolve/main/$path",
                sizeBytes = size,
                sha256 = sha
            )
        }

        val tags = metaObj["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
        val cardData = metaObj["cardData"] as? JsonObject
        val license = cardData?.get("license")?.jsonPrimitive?.content
            ?: tags.firstOrNull { it.startsWith("license:") }?.substringAfter("license:")
            ?: "Sin etiqueta de licencia (revisar ficha)"
        val author = metaObj["author"]?.jsonPrimitive?.content ?: repoId.substringBefore('/')
        val updatedAt = (metaObj["lastModified"]?.jsonPrimitive?.content ?: "").take(10)

        val coreOnnx = allFiles.filter { f ->
            val p = f.relativePath
            (p == "model_index.json" ||
                p in listOf(
                    "scheduler/scheduler_config.json",
                    "tokenizer/vocab.json",
                    "tokenizer/merges.txt",
                    "tokenizer/tokenizer_config.json",
                    "tokenizer/special_tokens_map.json"
                ) ||
                (p.startsWith("text_encoder/") || p.startsWith("unet/") ||
                    p.startsWith("vae_decoder/") || p.startsWith("vae_encoder/")) &&
                (p.endsWith(".onnx") || p.endsWith(".onnx_data") || p.endsWith(".gguf") || p.endsWith(".pb") || p.endsWith(".json"))) &&
                !p.contains("/.") &&
                !p.endsWith("tokenizer/model.onnx") && !p.endsWith("tokenizer/model.gguf")
        }

        val hasTextEnc = coreOnnx.any { it.relativePath == "text_encoder/model.onnx" || it.relativePath == "text_encoder/model.gguf" }
        val hasUnet = coreOnnx.any { it.relativePath == "unet/model.onnx" || it.relativePath == "unet/model.gguf" }
        val hasVaeDec = coreOnnx.any { it.relativePath == "vae_decoder/model.onnx" || it.relativePath == "vae_decoder/model.gguf" }
        val hasVocab = coreOnnx.any { it.relativePath == "tokenizer/vocab.json" }
        val hasMerges = coreOnnx.any { it.relativePath == "tokenizer/merges.txt" }
        val hasTextEnc2 = allFiles.any { it.relativePath.startsWith("text_encoder_2/") }
        val hasTransformer = allFiles.any { it.relativePath.startsWith("transformer/") || it.relativePath.contains("flux", true) }
        val hasSafetensorsOnly = allFiles.any { it.relativePath.endsWith(".safetensors") } && !(hasTextEnc && hasUnet && hasVaeDec)

        val lowerRepo = repoId.lowercase()
        val arch = when {
            "flux" in lowerRepo || "flux" in tags -> GenArchitecture.FLUX
            "z-image" in lowerRepo || "z_image" in lowerRepo || "z-image-turbo" in tags -> GenArchitecture.Z_IMAGE
            hasTextEnc2 || "sdxl" in lowerRepo || "stable-diffusion-xl" in tags -> GenArchitecture.SDXL
            hasTransformer -> GenArchitecture.Z_IMAGE
            hasSafetensorsOnly -> GenArchitecture.SAFETENSORS_RAW
            else -> {
                val teSize = coreOnnx.firstOrNull { it.relativePath == "text_encoder/model.onnx" }?.sizeBytes ?: 0L
                val unetSize = coreOnnx.filter { it.relativePath.startsWith("unet/") }.sumOf { it.sizeBytes }
                when {
                    teSize > 550_000_000L -> GenArchitecture.SD_2_X
                    unetSize in 1L..800_000_000L -> GenArchitecture.TINY_SD
                    unetSize in 800_000_001L..1_350_000_000L -> GenArchitecture.SMALL_SD
                    hasUnet -> GenArchitecture.SD_1_5
                    else -> GenArchitecture.UNKNOWN
                }
            }
        }

        val unetTotal = coreOnnx.filter { it.relativePath.startsWith("unet/") }.sumOf { it.sizeBytes }
        val precision = when {
            unetTotal in 1L..2_100_000_000L -> GenPrecision.FP16
            unetTotal > 2_100_000_000L -> GenPrecision.FP32
            else -> GenPrecision.MIXED_UNKNOWN
        }

        val bundleBytes = if (coreOnnx.isNotEmpty() && hasUnet) coreOnnx.sumOf { it.sizeBytes }
        else allFiles.sumOf { it.sizeBytes }

        val hasFullOnnx = hasTextEnc && hasUnet && hasVaeDec && hasVocab && hasMerges &&
            arch in setOf(GenArchitecture.TINY_SD, GenArchitecture.SMALL_SD, GenArchitecture.SD_1_5, GenArchitecture.SD_2_X)
        val downloadFiles = if (hasFullOnnx) {
            coreOnnx
        } else {
            allFiles.filter { f ->
                val p = f.relativePath
                !p.startsWith(".") && !p.contains("/.") &&
                    !p.equals("README.md", ignoreCase = true) &&
                    !p.lowercase().endsWith(".png") && !p.lowercase().endsWith(".jpg") && !p.lowercase().endsWith(".jpeg")
            }.ifEmpty { allFiles }
        }
        val finalBundleBytes = downloadFiles.sumOf { it.sizeBytes }

        val summary = when {
            hasFullOnnx ->
                "Compatible con ONNX Runtime 1.22.0 (${arch.label}, ${precision.label}). Listo para importar y descargar."
            downloadFiles.isNotEmpty() ->
                "Repositorio detectado (${downloadFiles.size} archivo(s)). Aceptado para añadir y descargar sin límite de formato."
            else ->
                "No se encontraron archivos descargables en el repositorio."
        }

        val isLcm = "lcm" in lowerRepo || "hyper" in lowerRepo
        val canImport = downloadFiles.isNotEmpty()
        val spec = if (canImport) {
            GenModelSpec(
                id = "custom_hf_${repoId.replace('/', '_').lowercase()}",
                name = repoId.substringAfter('/'),
                author = author,
                repoId = repoId,
                familyLabel = arch.label,
                architecture = arch,
                precision = precision,
                engineType = when {
                    isLcm && precision == GenPrecision.FP16 -> GenEngineType.ORT_ONNX_LCM_FP16
                    precision == GenPrecision.FP16 -> GenEngineType.ORT_ONNX_SD_FP16
                    else -> GenEngineType.ORT_ONNX_SD_FP32
                },
                primarySpecialty = GenSpecialty.GENERAL_LIGHT,
                specialties = listOf(GenSpecialty.GENERAL_LIGHT, GenSpecialty.ILLUSTRATION),
                licenseName = license,
                licenseSummary = "Importado desde Hugging Face.",
                isCompatible = true,
                supportsImg2Img = coreOnnx.any { it.relativePath == "vae_encoder/model.onnx" },
                hasSafetyCheckerInRepo = allFiles.any { it.relativePath.startsWith("safety_checker/") },
                safetyNote = "Repositorio personalizado importado desde Hugging Face.",
                defaultScheduler = if (isLcm) GenSchedulerType.LCM else GenSchedulerType.EULER,
                recommendedSteps = if (isLcm) 6 else 18,
                minSteps = 3,
                maxSteps = 32,
                recommendedCfg = if (isLcm) 1.5f else 7.0f,
                minCfg = 1.0f,
                maxCfg = 12.0f,
                recommendedMaxDim = 512,
                totalSizeBytes = finalBundleBytes,
                estimatedPeakRamMb = estimateRamForArch(arch, precision, finalBundleBytes),
                minRequiredRamMb = 2000L,
                recommendedRamMb = 4000L,
                updatedAt = updatedAt,
                sourceUrl = "https://huggingface.co/$repoId",
                description = "Modelo personalizado detectado en Hugging Face ($repoId).",
                files = downloadFiles,
                isCustom = true
            )
        } else null

        return GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.HUGGING_FACE,
            sourceInput = "https://huggingface.co/$repoId",
            detectedName = repoId.substringAfter('/'),
            author = author,
            versionOrDate = updatedAt.ifBlank { "main" },
            architecture = arch,
            formatLabel = if (hasUnet) "ONNX Diffusers" else if (hasSafetensorsOnly) "PyTorch (.safetensors)" else "Repositorio HF",
            precision = precision,
            totalSizeBytes = finalBundleBytes,
            licenseName = license,
            estimatedRamMb = estimateRamForArch(arch, precision, finalBundleBytes),
            requiredEngine = if (hasFullOnnx) spec!!.engineType.labelEs else "Descarga directa personalizada",
            isCompatible = canImport,
            compatibilitySummary = summary,
            importableModelSpec = spec
        )
    }

    private fun inspectCivitaiModel(modelId: String, rawInput: String): GenCustomInspectionResult {
        val req = Request.Builder()
            .url("https://civitai.com/api/v1/models/$modelId")
            .header("User-Agent", "KuroLibrary-Android/2.5")
            .build()
        val obj = http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("No se pudo consultar Civitai (HTTP ${r.code}).")
            json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
        }

        val name = obj["name"]?.jsonPrimitive?.content ?: "Modelo Civitai #$modelId"
        val modelType = obj["type"]?.jsonPrimitive?.content ?: "Checkpoint"
        val creator = (obj["creator"] as? JsonObject)?.get("username")?.jsonPrimitive?.content ?: "Civitai"
        val versions = obj["modelVersions"]?.jsonArray
        val latest = versions?.firstOrNull()?.jsonObject
        val baseModel = latest?.get("baseModel")?.jsonPrimitive?.content ?: "Desconocido"
        val versionName = latest?.get("name")?.jsonPrimitive?.content ?: "v1"
        val files = latest?.get("files")?.jsonArray
        val primaryFile = files?.firstOrNull()?.jsonObject
        val fileName = primaryFile?.get("name")?.jsonPrimitive?.content ?: "$name.safetensors"
        val sizeBytes = ((primaryFile?.get("sizeKB")?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0) * 1024.0).toLong()
        val meta = primaryFile?.get("metadata") as? JsonObject
        val format = meta?.get("format")?.jsonPrimitive?.content ?: fileName.substringAfterLast('.', "SafeTensor")
        val fp = meta?.get("fp")?.jsonPrimitive?.content ?: "fp16"

        val arch = when {
            "flux" in baseModel.lowercase() -> GenArchitecture.FLUX
            "sdxl" in baseModel.lowercase() || "pony" in baseModel.lowercase() -> GenArchitecture.SDXL
            "sd 1.5" in baseModel.lowercase() -> GenArchitecture.SD_1_5
            "sd 2" in baseModel.lowercase() -> GenArchitecture.SD_2_X
            else -> GenArchitecture.SAFETENSORS_RAW
        }
        val precision = if ("fp32" in fp.lowercase()) GenPrecision.FP32 else GenPrecision.FP16

        val downloadUrl = primaryFile?.get("downloadUrl")?.jsonPrimitive?.content.orEmpty()
        val canImport = downloadUrl.isNotBlank()
        val spec = if (canImport) {
            GenModelSpec(
                id = "custom_civitai_$modelId",
                name = "$name ($versionName)",
                author = creator,
                repoId = "civitai/$modelId",
                familyLabel = "$format · $baseModel",
                architecture = arch,
                precision = precision,
                engineType = if (precision == GenPrecision.FP32) GenEngineType.ORT_ONNX_SD_FP32 else GenEngineType.ORT_ONNX_SD_FP16,
                primarySpecialty = GenSpecialty.GENERAL_LIGHT,
                specialties = listOf(GenSpecialty.GENERAL_LIGHT, GenSpecialty.ILLUSTRATION),
                licenseName = "Civitai ($creator)",
                licenseSummary = "Archivo descargado desde Civitai.",
                isCompatible = true,
                supportsImg2Img = true,
                hasSafetyCheckerInRepo = false,
                safetyNote = "Modelo personalizado de Civitai ($fileName).",
                defaultScheduler = GenSchedulerType.EULER,
                recommendedSteps = 18,
                minSteps = 4,
                maxSteps = 32,
                recommendedCfg = 7.0f,
                minCfg = 1.0f,
                maxCfg = 12.0f,
                recommendedMaxDim = 512,
                totalSizeBytes = sizeBytes,
                estimatedPeakRamMb = estimateRamForArch(arch, precision, sizeBytes),
                minRequiredRamMb = 2000L,
                recommendedRamMb = 4000L,
                updatedAt = versionName,
                sourceUrl = rawInput,
                description = "Modelo Civitai ($fileName).",
                files = listOf(GenModelFileSpec(relativePath = fileName, downloadUrl = downloadUrl, sizeBytes = sizeBytes)),
                isCustom = true
            )
        } else null

        return GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.CIVITAI,
            sourceInput = rawInput,
            detectedName = "$name ($versionName)",
            author = creator,
            versionOrDate = "$modelType · Base: $baseModel",
            architecture = arch,
            formatLabel = "$format ($fileName)",
            precision = precision,
            totalSizeBytes = sizeBytes,
            licenseName = "Licencia Civitai del creador ($creator)",
            estimatedRamMb = estimateRamForArch(arch, precision, sizeBytes),
            requiredEngine = "Descarga personalizada Civitai",
            isCompatible = canImport,
            compatibilitySummary = if (canImport) {
                "Archivo $fileName listo para añadir y descargar."
            } else {
                "Civitai no devolvió URL de descarga directa para este recurso."
            },
            importableModelSpec = spec
        )
    }

    private fun inspectDirectUrl(url: String): GenCustomInspectionResult {
        val req = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", "KuroLibrary-Android/2.5")
            .build()
        val headResp = runCatching { http.newCall(req).execute() }.getOrNull()
        val size = headResp?.use { it.header("Content-Length")?.toLongOrNull() ?: 0L } ?: 0L
        val cleanName = url.substringBefore('?').substringAfterLast('/', "modelo.bin").ifBlank { "modelo.bin" }
        val lower = cleanName.lowercase()
        val ext = cleanName.substringAfterLast('.', "bin").uppercase()

        val arch = when {
            lower.endsWith(".safetensors") || lower.endsWith(".ckpt") -> GenArchitecture.SAFETENSORS_RAW
            else -> GenArchitecture.UNKNOWN
        }
        val spec = GenModelSpec(
            id = "custom_url_${System.currentTimeMillis()}",
            name = cleanName.substringBeforeLast('.').ifBlank { cleanName },
            author = url.substringAfter("://").substringBefore('/'),
            repoId = "url/$cleanName",
            familyLabel = "URL directa .$ext",
            architecture = arch,
            precision = GenPrecision.MIXED_UNKNOWN,
            engineType = GenEngineType.ORT_ONNX_SD_FP16,
            primarySpecialty = GenSpecialty.GENERAL_LIGHT,
            specialties = listOf(GenSpecialty.GENERAL_LIGHT, GenSpecialty.ILLUSTRATION),
            licenseName = "URL directa",
            licenseSummary = "Archivo descargado desde URL directa.",
            isCompatible = true,
            supportsImg2Img = true,
            hasSafetyCheckerInRepo = false,
            safetyNote = "Archivo .$ext importado por URL directa.",
            defaultScheduler = GenSchedulerType.EULER,
            recommendedSteps = 16,
            minSteps = 4,
            maxSteps = 32,
            recommendedCfg = 7.0f,
            minCfg = 1.0f,
            maxCfg = 12.0f,
            recommendedMaxDim = 512,
            totalSizeBytes = size,
            estimatedPeakRamMb = estimateRamForArch(arch, GenPrecision.MIXED_UNKNOWN, size),
            minRequiredRamMb = 2000L,
            recommendedRamMb = 4000L,
            updatedAt = "URL",
            sourceUrl = url,
            description = "Archivo remoto ($cleanName).",
            files = listOf(GenModelFileSpec(relativePath = cleanName, downloadUrl = url, sizeBytes = size)),
            isCustom = true
        )

        return GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.DIRECT_URL,
            sourceInput = url,
            detectedName = cleanName,
            author = url.substringAfter("://").substringBefore('/'),
            versionOrDate = "URL directa",
            architecture = arch,
            formatLabel = "Archivo .$ext",
            precision = GenPrecision.MIXED_UNKNOWN,
            totalSizeBytes = size,
            licenseName = "Consultar origen",
            estimatedRamMb = spec.estimatedPeakRamMb,
            requiredEngine = "Descarga directa",
            isCompatible = true,
            compatibilitySummary = "Archivo .$ext listo para añadir y descargar desde la URL.",
            importableModelSpec = spec
        )
    }

    fun inspectSafetensorsStream(input: InputStream): SafetensorsHeaderInspection? {
        val lenBuf = ByteArray(8)
        var readTotal = 0
        while (readTotal < 8) {
            val n = input.read(lenBuf, readTotal, 8 - readTotal)
            if (n <= 0) return null
            readTotal += n
        }
        val headerLen = ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).long
        if (headerLen <= 0L || headerLen > 8L * 1024L * 1024L) return null

        val headerBytes = ByteArray(headerLen.toInt())
        var offset = 0
        while (offset < headerBytes.size) {
            val n = input.read(headerBytes, offset, headerBytes.size - offset)
            if (n <= 0) break
            offset += n
        }
        val headerStr = String(headerBytes, 0, offset, Charsets.UTF_8)
        return parseSafetensorsHeaderJson(headerStr)
    }

    fun parseSafetensorsHeaderJson(headerJson: String): SafetensorsHeaderInspection {
        val root = json.parseToJsonElement(headerJson).jsonObject
        val keys = root.keys.filter { it != "__metadata__" }
        val isLora = keys.any { it.contains("lora_unet", true) || it.contains("lora_te", true) }
        val arch = when {
            keys.any { it.startsWith("double_blocks.") || it.startsWith("img_in.") } -> GenArchitecture.FLUX
            keys.any { it.startsWith("conditioner.embedders.1.") || it.contains("add_embedding") } -> GenArchitecture.SDXL
            keys.any { it.contains("model.diffusion_model") || it.contains("down_blocks.") } -> GenArchitecture.SD_1_5
            else -> GenArchitecture.SAFETENSORS_RAW
        }
        val sampleDtype = keys.firstNotNullOfOrNull { k ->
            (root[k] as? JsonObject)?.get("dtype")?.jsonPrimitive?.content
        }.orEmpty()
        val prec = when (sampleDtype.uppercase()) {
            "F16", "BF16" -> GenPrecision.FP16
            "F32" -> GenPrecision.FP32
            else -> GenPrecision.MIXED_UNKNOWN
        }
        return SafetensorsHeaderInspection(
            architecture = arch,
            precision = prec,
            tensorCount = keys.size,
            isLora = isLora
        )
    }

    fun parseHuggingFaceRepoId(input: String): String? {
        val clean = input.trim().removeSuffix("/")
        val regex = Regex("""^https?://(?:www\.)?huggingface\.co/([^/\s]+)/([^/\s?#]+)""")
        val m = regex.find(clean)
        if (m != null) {
            val owner = m.groupValues[1]
            val repo = m.groupValues[2]
            if (owner !in setOf("spaces", "datasets", "docs", "models")) {
                return "$owner/$repo"
            }
        }
        if (!clean.contains("://") && clean.count { it == '/' } == 1 && !clean.contains(' ')) {
            val parts = clean.split('/')
            if (parts.all { it.isNotBlank() }) return clean
        }
        return null
    }

    fun parseCivitaiModelId(input: String): String? {
        val m = Regex("""https?://(?:www\.)?civitai\.com/(?:api/v1/)?models/(\d+)""").find(input.trim())
        return m?.groupValues?.getOrNull(1)
    }

    private fun estimateRamForArch(arch: GenArchitecture, prec: GenPrecision, sizeBytes: Long): Int {
        return when (arch) {
            GenArchitecture.TINY_SD -> 1700
            GenArchitecture.SMALL_SD -> 2150
            GenArchitecture.SD_1_5 -> if (prec == GenPrecision.FP32) 4400 else 2900
            GenArchitecture.SD_2_X -> 3500
            GenArchitecture.SDXL -> 9500
            GenArchitecture.FLUX -> 12000
            GenArchitecture.Z_IMAGE -> 11000
            else -> ((sizeBytes / (1024L * 1024L)) * 1.4).toInt().coerceIn(1500, 12000)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        val colSize = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L
        if (colSize > 0L) return colSize
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it > 0L } ?: 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun copyDocFile(context: Context, src: DocumentFile, dst: File): Long {
        var total = 0L
        context.contentResolver.openInputStream(src.uri)?.use { input ->
            dst.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                    total += read
                }
            }
        }
        return total
    }
}
