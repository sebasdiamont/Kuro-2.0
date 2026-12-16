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

        if (lower.endsWith(".safetensors")) {
            val header = context.contentResolver.openInputStream(uri)?.use { stream ->
                inspectSafetensorsStream(stream)
            }
            val arch = header?.architecture ?: GenArchitecture.SAFETENSORS_RAW
            val prec = header?.precision ?: GenPrecision.MIXED_UNKNOWN
            val kindNote = if (header?.isLora == true) "Adaptador LoRA (.safetensors)" else "Checkpoint PyTorch (.safetensors)"
            return@withContext GenCustomInspectionResult(
                sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
                sourceInput = uri.toString(),
                detectedName = name,
                author = "Archivo local",
                versionOrDate = "${header?.tensorCount ?: 0} tensores",
                architecture = arch,
                formatLabel = kindNote,
                precision = prec,
                totalSizeBytes = sizeBytes,
                licenseName = "Local / Definida por el autor",
                estimatedRamMb = estimateRamForArch(arch, prec, sizeBytes),
                requiredEngine = "PyTorch / Diffusers en PC (requiere conversión a ONNX)",
                isCompatible = false,
                compatibilitySummary = "Incompatible directamente en Android: se detectó $kindNote (${arch.label}, ${prec.label}). " +
                    "Los archivos .safetensors no contienen grafo ejecutable para ONNX Runtime ni TFLite. " +
                    "Debes convertirlo en PC a una carpeta Diffusers ONNX (text_encoder, unet, vae_decoder, tokenizer) antes de importarlo."
            )
        }

        if (lower.endsWith(".ckpt") || lower.endsWith(".pt") || lower.endsWith(".pth") || lower.endsWith(".bin")) {
            return@withContext GenCustomInspectionResult(
                sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
                sourceInput = uri.toString(),
                detectedName = name,
                author = "Archivo local",
                versionOrDate = "Checkpoint PyTorch",
                architecture = GenArchitecture.SAFETENSORS_RAW,
                formatLabel = "Checkpoint PyTorch ($name)",
                precision = GenPrecision.MIXED_UNKNOWN,
                totalSizeBytes = sizeBytes,
                licenseName = "Local",
                estimatedRamMb = 3500,
                requiredEngine = "PyTorch (no ejecutable directamente en Android)",
                isCompatible = false,
                compatibilitySummary = "Incompatible directamente: archivo de pesos PyTorch sin grafo ONNX/TFLite ni tokenizador CLIP compilado."
            )
        }

        if (lower.endsWith(".tflite")) {
            return@withContext GenCustomInspectionResult(
                sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
                sourceInput = uri.toString(),
                detectedName = name,
                author = "Archivo local",
                versionOrDate = "FlatBuffer TFLite",
                architecture = GenArchitecture.UNKNOWN,
                formatLabel = "Modelo TFLite (.tflite)",
                precision = GenPrecision.MIXED_UNKNOWN,
                totalSizeBytes = sizeBytes,
                licenseName = "Local",
                estimatedRamMb = 1800,
                requiredEngine = "TFLite / LiteRT (no empaquetado para ahorrar tamaño APK)",
                isCompatible = false,
                compatibilitySummary = "Este APK utiliza ONNX Runtime 1.22.0 y no empaqueta LiteRT/TFLite para mantener reducido el tamaño de instalación; además, un solo .tflite requiere su pipeline completo (CLIP + difusión + VAE)."
            )
        }

        if (lower.endsWith(".onnx")) {
            return@withContext GenCustomInspectionResult(
                sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
                sourceInput = uri.toString(),
                detectedName = name,
                author = "Archivo local",
                versionOrDate = "ONNX individual",
                architecture = GenArchitecture.UNKNOWN,
                formatLabel = "Submodelo ONNX aislado",
                precision = GenPrecision.MIXED_UNKNOWN,
                totalSizeBytes = sizeBytes,
                licenseName = "Local",
                estimatedRamMb = 2500,
                requiredEngine = "ONNX Runtime 1.22.0 (requiere carpeta completa)",
                isCompatible = false,
                compatibilitySummary = "Un archivo .onnx suelto (como solo unet/model.onnx) no basta por sí solo. " +
                    "Usa «Seleccionar carpeta ONNX local» y elige la carpeta raíz que contenga text_encoder/, unet/, vae_decoder/ y tokenizer/."
            )
        }

        GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
            sourceInput = uri.toString(),
            detectedName = name,
            author = "Archivo local",
            versionOrDate = "Formato no reconocido",
            architecture = GenArchitecture.UNKNOWN,
            formatLabel = name.substringAfterLast('.', "desconocido"),
            precision = GenPrecision.MIXED_UNKNOWN,
            totalSizeBytes = sizeBytes,
            licenseName = "Desconocida",
            estimatedRamMb = 0,
            requiredEngine = "Ninguno compatible",
            isCompatible = false,
            compatibilitySummary = "Formato no compatible para generación local. Se requiere carpeta ONNX de difusión (SD 1.5 / Tiny-SD / Small-SD)."
        )
    }

    suspend fun inspectAndImportLocalFolder(
        context: Context,
        treeUri: Uri
    ): GenCustomInspectionResult = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("No se pudo acceder a la carpeta seleccionada.")

        val requiredPaths = listOf(
            "tokenizer" to "vocab.json",
            "tokenizer" to "merges.txt",
            "text_encoder" to "model.onnx",
            "unet" to "model.onnx",
            "vae_decoder" to "model.onnx"
        )
        val optionalFolders = listOf("vae_encoder", "scheduler", "text_encoder", "unet", "vae_decoder", "tokenizer")

        val missing = mutableListOf<String>()
        for ((sub, file) in requiredPaths) {
            val subDoc = rootDoc.findFile(sub)
            val fileDoc = subDoc?.findFile(file)
            if (fileDoc == null || !fileDoc.exists() || fileDoc.length() <= 0L) {
                missing.add("$sub/$file")
            }
        }

        val folderName = rootDoc.name ?: "Modelo ONNX local"
        if (missing.isNotEmpty()) {
            return@withContext GenCustomInspectionResult(
                sourceKind = GenCustomSourceKind.LOCAL_FILE_OR_DIR,
                sourceInput = treeUri.toString(),
                detectedName = folderName,
                author = "Carpeta del dispositivo",
                versionOrDate = "Incompleto",
                architecture = GenArchitecture.UNKNOWN,
                formatLabel = "Carpeta local",
                precision = GenPrecision.MIXED_UNKNOWN,
                totalSizeBytes = 0L,
                licenseName = "Local",
                estimatedRamMb = 0,
                requiredEngine = "ONNX Runtime 1.22.0",
                isCompatible = false,
                compatibilitySummary = "Faltan archivos obligatorios en la carpeta: ${missing.joinToString(", ")}"
            )
        }

        val unetBytes = (rootDoc.findFile("unet")?.findFile("model.onnx")?.length() ?: 0L) +
            (rootDoc.findFile("unet")?.findFile("model.onnx_data")?.length() ?: 0L)
        val teBytes = rootDoc.findFile("text_encoder")?.findFile("model.onnx")?.length() ?: 0L
        val precision = if (unetBytes in 1L..2_100_000_000L) GenPrecision.FP16 else GenPrecision.FP32
        val arch = when {
            teBytes > 550_000_000L -> GenArchitecture.SD_2_X
            unetBytes in 1L..800_000_000L -> GenArchitecture.TINY_SD
            unetBytes in 800_000_001L..1_350_000_000L -> GenArchitecture.SMALL_SD
            else -> GenArchitecture.SD_1_5
        }

        val modelId = "custom_local_${System.currentTimeMillis()}"
        val destDir = GenModelDownloadManager.modelDir(context, modelId).apply { mkdirs() }
        var copiedBytes = 0L

        try {
            rootDoc.findFile("model_index.json")?.let { f ->
                copiedBytes += copyDocFile(context, f, File(destDir, "model_index.json"))
            }
            for (subName in optionalFolders) {
                val subDoc = rootDoc.findFile(subName) ?: continue
                if (!subDoc.isDirectory) continue
                val subOut = File(destDir, subName).apply { mkdirs() }
                subDoc.listFiles().forEach { child ->
                    val cname = child.name ?: return@forEach
                    if (child.isFile && (cname.endsWith(".onnx") || cname.endsWith(".onnx_data") ||
                            cname.endsWith(".pb") || cname.endsWith(".json") || cname.endsWith(".txt"))
                    ) {
                        copiedBytes += copyDocFile(context, child, File(subOut, cname))
                    }
                }
            }
        } catch (t: Throwable) {
            destDir.deleteRecursively()
            throw t
        }

        val hasVaeEnc = File(destDir, "vae_encoder/model.onnx").exists()
        val spec = GenModelSpec(
            id = modelId,
            name = folderName,
            author = "Importado localmente",
            repoId = "local/$folderName",
            familyLabel = arch.label,
            architecture = arch,
            precision = precision,
            engineType = if (precision == GenPrecision.FP16) GenEngineType.ORT_ONNX_SD_FP16 else GenEngineType.ORT_ONNX_SD_FP32,
            primarySpecialty = GenSpecialty.GENERAL_LIGHT,
            specialties = listOf(GenSpecialty.GENERAL_LIGHT, GenSpecialty.ILLUSTRATION),
            licenseName = "Archivo local del usuario",
            licenseSummary = "Importado directamente desde almacenamiento del dispositivo (100% offline).",
            isCompatible = true,
            supportsImg2Img = hasVaeEnc,
            hasSafetyCheckerInRepo = false,
            safetyNote = "Modelo local importado manualmente por el usuario.",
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
            minRequiredRamMb = if (precision == GenPrecision.FP16) 4096L else 7600L,
            recommendedRamMb = if (precision == GenPrecision.FP16) 6000L else 10000L,
            updatedAt = "Local",
            sourceUrl = treeUri.toString(),
            description = "Paquete ONNX local verificado e importado al almacenamiento interno de Kuro.",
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
            formatLabel = "Paquete ONNX completo",
            precision = precision,
            totalSizeBytes = copiedBytes,
            licenseName = "Local",
            estimatedRamMb = spec.estimatedPeakRamMb,
            requiredEngine = spec.engineType.labelEs,
            isCompatible = true,
            compatibilitySummary = "Importado y listo para usar sin conexión (${spec.engineType.labelEs}).",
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
                (p.endsWith(".onnx") || p.endsWith(".onnx_data") || p.endsWith(".pb") || p.endsWith(".json"))) &&
                !p.contains("/.") &&
                !p.endsWith("tokenizer/model.onnx")
        }

        val hasTextEnc = coreOnnx.any { it.relativePath == "text_encoder/model.onnx" }
        val hasUnet = coreOnnx.any { it.relativePath == "unet/model.onnx" }
        val hasVaeDec = coreOnnx.any { it.relativePath == "vae_decoder/model.onnx" }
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

        val compatible = hasTextEnc && hasUnet && hasVaeDec && hasVocab && hasMerges &&
            arch in setOf(GenArchitecture.TINY_SD, GenArchitecture.SMALL_SD, GenArchitecture.SD_1_5, GenArchitecture.SD_2_X)

        val summary = when {
            arch == GenArchitecture.SDXL ->
                "Incompatible: repositorio SDXL (doble codificador + UNet de alto consumo) fuera del límite seguro de RAM móvil."
            arch == GenArchitecture.FLUX || arch == GenArchitecture.Z_IMAGE ->
                "Incompatible: arquitectura DiT (${arch.label}) distinta del pipeline UNet SD implementado en Android."
            hasSafetensorsOnly ->
                "Incompatible directamente: este repositorio solo publica pesos PyTorch (.safetensors) sin exportación ONNX lista para Android."
            !hasTextEnc || !hasUnet || !hasVaeDec || !hasVocab || !hasMerges ->
                "Paquete ONNX incompleto: faltan componentes necesarios (text_encoder, unet, vae_decoder o tokenizer CLIP)."
            else ->
                "Compatible con ONNX Runtime 1.22.0 (${arch.label}, ${precision.label}). Listo para importar y descargar."
        }

        val isLcm = "lcm" in lowerRepo || "hyper" in lowerRepo
        val spec = if (compatible) {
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
                licenseSummary = "Verificado vía API de Hugging Face.",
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
                totalSizeBytes = bundleBytes,
                estimatedPeakRamMb = estimateRamForArch(arch, precision, bundleBytes),
                minRequiredRamMb = if (precision == GenPrecision.FP16) 4400L else 7600L,
                recommendedRamMb = if (precision == GenPrecision.FP16) 7200L else 11000L,
                updatedAt = updatedAt,
                sourceUrl = "https://huggingface.co/$repoId",
                description = "Modelo ONNX personalizado detectado en Hugging Face ($repoId).",
                files = coreOnnx,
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
            formatLabel = if (hasUnet) "ONNX Diffusers" else if (hasSafetensorsOnly) "PyTorch (.safetensors)" else "Desconocido",
            precision = precision,
            totalSizeBytes = bundleBytes,
            licenseName = license,
            estimatedRamMb = estimateRamForArch(arch, precision, bundleBytes),
            requiredEngine = if (compatible) spec!!.engineType.labelEs else "No ejecutable en motor móvil",
            isCompatible = compatible,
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
            requiredEngine = "PyTorch / ComfyUI / WebUI (no ejecutable directamente en Android)",
            isCompatible = false,
            compatibilitySummary = "Inspección Civitai: este recurso distribuye pesos $format ($modelType · $baseModel). " +
                "Kuro no permite instalarlo directamente porque los archivos .safetensors/.ckpt sin conversión ONNX no pueden ejecutarse en ONNX Runtime móvil."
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
        val cleanName = url.substringBefore('?').substringAfterLast('/', "modelo")
        val lower = cleanName.lowercase()

        val arch = when {
            lower.endsWith(".safetensors") || lower.endsWith(".ckpt") -> GenArchitecture.SAFETENSORS_RAW
            else -> GenArchitecture.UNKNOWN
        }
        val summary = when {
            lower.endsWith(".safetensors") || lower.endsWith(".ckpt") ->
                "URL apunta a pesos PyTorch ($cleanName). Incompatible directamente sin conversión previa a paquete ONNX completo."
            lower.endsWith(".tflite") ->
                "URL apunta a un archivo .tflite aislado; este APK utiliza ONNX Runtime 1.22.0."
            lower.endsWith(".onnx") ->
                "Un enlace a un único archivo .onnx no incluye text_encoder, vae_decoder ni tokenizer. Para modelos remotos introduce la URL del repositorio completo de Hugging Face."
            else ->
                "Para importar e instalar modelos remotos en Android introduce la URL de un repositorio ONNX Diffusers de Hugging Face (https://huggingface.co/usuario/repositorio)."
        }

        return GenCustomInspectionResult(
            sourceKind = GenCustomSourceKind.DIRECT_URL,
            sourceInput = url,
            detectedName = cleanName,
            author = url.substringAfter("://").substringBefore('/'),
            versionOrDate = "URL directa",
            architecture = arch,
            formatLabel = cleanName.substringAfterLast('.', "desconocido"),
            precision = GenPrecision.MIXED_UNKNOWN,
            totalSizeBytes = size,
            licenseName = "Consultar origen",
            estimatedRamMb = estimateRamForArch(arch, GenPrecision.MIXED_UNKNOWN, size),
            requiredEngine = "Requiere paquete ONNX completo",
            isCompatible = false,
            compatibilitySummary = summary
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
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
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
