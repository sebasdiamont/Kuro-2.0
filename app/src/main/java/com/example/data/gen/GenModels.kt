package com.example.data.gen

import kotlinx.serialization.Serializable

enum class GenSpecialty(val labelEs: String) {
    ANIME_MANGA("Anime y manga"),
    ILLUSTRATION("Ilustración digital"),
    REALISTIC_PHOTO("Fotografía realista"),
    PORTRAITS("Retratos"),
    LANDSCAPES("Paisajes"),
    FANTASY("Fantasía"),
    CONCEPT_ART("Arte conceptual"),
    CHARACTERS("Personajes"),
    ARCHITECTURE("Arquitectura"),
    PAINTING("Pintura"),
    CINEMATIC("Cinematográfico"),
    GENERAL_LIGHT("Ligero / Uso general"),
    INCOMPATIBLE_REF("Referencia incompatible")
}

enum class GenArchitecture(val label: String) {
    TINY_SD("Tiny-SD (SD 1.5 destilado)"),
    SMALL_SD("Small-SD (SD 1.5 compacto)"),
    SD_1_5("Stable Diffusion 1.5"),
    SD_2_X("Stable Diffusion 2.x"),
    SDXL("Stable Diffusion XL (SDXL)"),
    FLUX("FLUX DiT"),
    Z_IMAGE("Z-Image DiT"),
    SAFETENSORS_RAW("Checkpoint PyTorch (.safetensors/.ckpt)"),
    UNKNOWN("Desconocida")
}

enum class GenPrecision(val label: String) {
    FP16("FP16"),
    FP32("FP32"),
    INT8("INT8"),
    MIXED_UNKNOWN("Mixta / Sin confirmar")
}

enum class GenEngineType(val labelEs: String, val isSupportedOnAndroid: Boolean) {
    ORT_ONNX_SD_FP16("ONNX Runtime 1.22 (SD FP16)", true),
    ORT_ONNX_SD_FP32("ONNX Runtime 1.22 (SD FP32)", true),
    ORT_ONNX_LCM_FP16("ONNX Runtime 1.22 (LCM FP16)", true),
    UNSUPPORTED_ON_ANDROID("No compatible con motor móvil", false)
}

enum class GenSchedulerType(
    val labelEs: String,
    val defaultSteps: Int,
    val defaultCfg: Float
) {
    LCM("LCM (Ultrarrápido 4-8 pasos)", 6, 1.5f),
    EULER("Euler (Equilibrado)", 16, 7.0f),
    EULER_ANCESTRAL("Euler Ancestral (Creativo)", 18, 7.0f),
    DDIM("DDIM (Estable / Img2Img)", 20, 7.5f)
}

enum class GenCompatibilityTier(
    val labelEs: String,
    val descriptionEs: String
) {
    EXCELENTE("Excelente", "Rendimiento esperado favorable en este dispositivo"),
    BUENO("Bueno", "Funcionamiento viable offline con tiempos moderados"),
    LIMITADO("Limitado", "Generación lenta o consumo elevado de memoria"),
    NO_RECOMENDADO("No recomendado", "Riesgo de incompatibilidad o falta de memoria")
}

enum class GenAspectRatio(val label: String, val ratio: Float) {
    SQUARE("1:1", 1f),
    PORTRAIT("2:3", 2f / 3f),
    LANDSCAPE("3:2", 3f / 2f),
    VERTICAL("9:16", 9f / 16f),
    WIDESCREEN("16:9", 16f / 9f)
}

data class GenResolutionPreset(
    val id: String,
    val label: String,
    val width: Int,
    val height: Int,
    val ratio: GenAspectRatio,
    val minRecommendedRamMb: Long
)

data class GenStylePreset(
    val id: String,
    val labelEs: String,
    val positiveSuffix: String,
    val negativeAddition: String
)

@Serializable
data class GenModelFileSpec(
    val relativePath: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String = ""
)

@Serializable
data class GenModelSpec(
    val id: String,
    val name: String,
    val author: String,
    val repoId: String,
    val familyLabel: String,
    val architecture: GenArchitecture,
    val precision: GenPrecision,
    val engineType: GenEngineType,
    val primarySpecialty: GenSpecialty,
    val specialties: List<GenSpecialty>,
    val licenseName: String,
    val licenseSummary: String,
    val isCompatible: Boolean,
    val incompatibilityReason: String = "",
    val supportsImg2Img: Boolean,
    val hasSafetyCheckerInRepo: Boolean = false,
    val safetyNote: String,
    val defaultScheduler: GenSchedulerType,
    val recommendedSteps: Int,
    val minSteps: Int,
    val maxSteps: Int,
    val recommendedCfg: Float,
    val minCfg: Float,
    val maxCfg: Float,
    val recommendedMaxDim: Int,
    val totalSizeBytes: Long,
    val estimatedPeakRamMb: Int,
    val minRequiredRamMb: Long,
    val recommendedRamMb: Long,
    val updatedAt: String,
    val sourceUrl: String,
    val description: String,
    val files: List<GenModelFileSpec> = emptyList(),
    val isCustom: Boolean = false,
    val localRootPath: String? = null
)

data class GenDeviceCapabilities(
    val manufacturer: String,
    val modelName: String,
    val socOrHardware: String,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val gpuRenderer: String,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val freeDiskBytes: Long,
    val totalDiskBytes: Long,
    val thermalStatusLabel: String,
    val isThermalThrottled: Boolean,
    val batteryTempCelsius: Float?,
    val activeEngines: List<String>,
    val unavailableEngines: List<String>,
    val androidApiLevel: Int
)

data class GenPerformanceEstimate(
    val estimatedGenerationSecondsMin: Int,
    val estimatedGenerationSecondsMax: Int,
    val estimatedPeakRamMb: Int,
    val downloadSizeBytes: Long,
    val tempWorkspaceExtraBytes: Long,
    val recommendedResolutionLabel: String,
    val recommendedSteps: Int
)

data class GenModelDeviceRating(
    val tier: GenCompatibilityTier,
    val summaryReason: String,
    val estimate: GenPerformanceEstimate,
    val hasEnoughDiskForInstall: Boolean,
    val hasEnoughRamToRun: Boolean
)

@Serializable
data class GenMeasuredBenchmark(
    val modelId: String,
    val modelName: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val durationMs: Long,
    val peakJavaHeapMb: Long,
    val recordedAtMs: Long
)

enum class GenDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    VERIFYING,
    READY,
    ERROR
}

data class GenDownloadState(
    val modelId: String,
    val status: GenDownloadStatus = GenDownloadStatus.NOT_DOWNLOADED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val diskSizeBytes: Long = 0L,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class GenCustomSourceKind(val labelEs: String) {
    HUGGING_FACE("Hugging Face"),
    CIVITAI("Civitai"),
    DIRECT_URL("URL directa"),
    LOCAL_FILE_OR_DIR("Archivo / Carpeta local")
}

data class GenCustomInspectionResult(
    val sourceKind: GenCustomSourceKind,
    val sourceInput: String,
    val detectedName: String,
    val author: String,
    val versionOrDate: String,
    val architecture: GenArchitecture,
    val formatLabel: String,
    val precision: GenPrecision,
    val totalSizeBytes: Long,
    val licenseName: String,
    val estimatedRamMb: Int,
    val requiredEngine: String,
    val isCompatible: Boolean,
    val compatibilitySummary: String,
    val importableModelSpec: GenModelSpec? = null
)

data class GenGenerationRequest(
    val modelId: String,
    val positivePrompt: String,
    val negativePrompt: String,
    val styleId: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val guidanceScale: Float,
    val seed: Long,
    val scheduler: GenSchedulerType,
    val referenceImageUri: String? = null,
    val referenceStrength: Float = 0.65f
)

data class GenGenerationProgress(
    val stageLabel: String,
    val stepIndex: Int,
    val totalSteps: Int,
    val elapsedMs: Long,
    val estimatedRemainingMs: Long?,
    val thermalNote: String? = null
) {
    val fraction: Float
        get() = if (totalSteps > 0) (stepIndex.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f) else 0f
}

@Serializable
data class GeneratedImageRecord(
    val id: String,
    val imageFileName: String,
    val modelId: String,
    val modelName: String,
    val providerId: String = IMAGE_PROVIDER_LOCAL_ONNX_ID,
    val providerName: String = "Local (ONNX)",
    val positivePrompt: String,
    val negativePrompt: String,
    val styleId: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val guidanceScale: Float,
    val seed: Long,
    val schedulerName: String,
    val durationMs: Long,
    val usedReferenceImage: Boolean = false,
    val referenceStrength: Float = 0.65f,
    val createdAtMs: Long
)
