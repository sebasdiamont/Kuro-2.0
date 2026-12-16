package com.example.data.ai

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.os.StatFs
import java.util.Locale
import kotlin.math.roundToInt

enum class AiDeviceCompatibilityGrade(
    val rank: Int,
    val labelEs: String
) {
    EXCELENTE(0, "Excelente"),
    BUENA(1, "Buena"),
    LIMITADA(2, "Limitada"),
    NO_RECOMENDADA(3, "No recomendada"),
    INCOMPATIBLE(4, "Incompatible")
}

data class AiDeviceHardwareInfo(
    val manufacturer: String,
    val model: String,
    val androidSdk: Int,
    val androidRelease: String,
    val supportedAbis: List<String>,
    val primaryAbi: String,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowRamDevice: Boolean,
    val freeStorageMb: Long,
    val gpuRenderer: String,
    val glVersion: String,
    val nnapiAvailable: Boolean,
    val activeRuntimes: List<String>,
    val missingRuntimes: List<String>
)

data class AiModelMeasuredBenchmark(
    val modelId: String,
    val msPerMegapixel: Double,
    val lastDurationMs: Long,
    val lastInputMegapixels: Double,
    val providerLabel: String,
    val sampleRuns: Int,
    val updatedAtMs: Long
)

data class AiModelCompatibilityAssessment(
    val grade: AiDeviceCompatibilityGrade,
    val reasonEs: String,
    val estimatedSpeedEs: String,
    val measuredBenchmark: AiModelMeasuredBenchmark?
)

object AiDeviceProfiler {

    private const val PREFS_NAME = "kuro_ai_benchmarks"
    private const val KEY_IDS = "measured_model_ids"

    @Volatile
    private var cachedGpuInfo: Pair<String, String>? = null

    fun inspectDeviceHardware(context: Context): AiDeviceHardwareInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMemInfo = runCatching {
            am?.getMemoryInfo(memInfo)
            true
        }.getOrDefault(false)

        val totalRamMb = if (hasMemInfo && memInfo.totalMem > 0L) {
            (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
        } else {
            (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(512L)
        }
        val availRamMb = if (hasMemInfo && memInfo.availMem > 0L) {
            (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(128L)
        } else {
            totalRamMb / 2L
        }
        val isLowRam = am?.isLowRamDevice == true || totalRamMb <= 2600L

        val freeStorageMb = runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes / (1024L * 1024L)
        }.getOrDefault(0L)

        val abis = Build.SUPPORTED_ABIS?.toList()?.filter { it.isNotBlank() }.orEmpty()
        val primaryAbi = abis.firstOrNull().orEmpty().ifBlank { "desconocida" }
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val nnapiAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

        val (gpuRenderer, glVersion) = cachedGpuInfo ?: probeGlRendererSafe().also {
            cachedGpuInfo = it
        }

        val activeRuntimes = buildList {
            add("ONNX Runtime (CPU XNNPACK · Float32)")
            if (nnapiAvailable) {
                add("Android NNAPI disponible (API ${Build.VERSION.SDK_INT})")
            }
        }
        val missingRuntimes = listOf(
            "PyTorch Mobile (.pth / .pt)",
            "TensorFlow Lite / LiteRT (.tflite)"
        )

        return AiDeviceHardwareInfo(
            manufacturer = Build.MANUFACTURER.orEmpty().trim().replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
            }.ifBlank { "Android" },
            model = Build.MODEL.orEmpty().trim().ifBlank { "Dispositivo" },
            androidSdk = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "${Build.VERSION.SDK_INT}" },
            supportedAbis = abis,
            primaryAbi = primaryAbi,
            cpuCores = cpuCores,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowRamDevice = isLowRam,
            freeStorageMb = freeStorageMb,
            gpuRenderer = gpuRenderer,
            glVersion = glVersion,
            nnapiAvailable = nnapiAvailable,
            activeRuntimes = activeRuntimes,
            missingRuntimes = missingRuntimes
        )
    }

    private fun probeGlRendererSafe(): Pair<String, String> {
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) {
                return "GPU no consultable" to "OpenGL ES no disponible"
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return "GPU no consultable" to "EGL sin inicializar"
            }
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfig, 0) ||
                numConfig[0] <= 0 || configs[0] == null
            ) {
                return "GPU Android" to "OpenGL ES 2.0+"
            }
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) {
                return "GPU Android" to "OpenGL ES 2.0+"
            }
            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfAttribs, 0)
            if (surface == EGL14.EGL_NO_SURFACE) {
                return "GPU Android" to "OpenGL ES 2.0+"
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, eglContext)) {
                return "GPU Android" to "OpenGL ES 2.0+"
            }
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER)?.trim().orEmpty().ifBlank { "GPU Android" }
            val glVer = GLES20.glGetString(GLES20.GL_VERSION)?.trim().orEmpty().ifBlank { "OpenGL ES" }
            renderer to glVer
        } catch (_: Throwable) {
            "No disponible en este entorno" to "OpenGL ES sin consultar"
        } finally {
            runCatching {
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
                    EGL14.eglTerminate(display)
                }
            }
        }
    }

    fun evaluateModelCompatibility(
        spec: LocalAiModelSpec,
        hardware: AiDeviceHardwareInfo,
        effectiveRamBudgetMb: Int,
        measuredBenchmark: AiModelMeasuredBenchmark? = null
    ): AiModelCompatibilityAssessment {
        if (!spec.isCompatible) {
            return AiModelCompatibilityAssessment(
                grade = AiDeviceCompatibilityGrade.INCOMPATIBLE,
                reasonEs = spec.incompatibilityReason.ifBlank {
                    "Formato o firma de tensores incompatible con el motor ONNX FLOAT32 de Kuro."
                },
                estimatedSpeedEs = "No ejecutable localmente",
                measuredBenchmark = null
            )
        }

        val estimatedSpeedEs = estimateSpeedText(spec, hardware)
        val modelSizeMb = (spec.expectedBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val has32BitOnly = hardware.supportedAbis.isNotEmpty() &&
            hardware.supportedAbis.none { it.contains("64") }

        // Check device storage headroom (only warn if clearly insufficient for undownloaded files)
        if (hardware.freeStorageMb in 1L until (modelSizeMb + 24L)) {
            return AiModelCompatibilityAssessment(
                grade = AiDeviceCompatibilityGrade.LIMITADA,
                reasonEs = "Espacio libre ajustado (${hardware.freeStorageMb} MB) para descargar ${spec.approximateSizeMb}.",
                estimatedSpeedEs = estimatedSpeedEs,
                measuredBenchmark = measuredBenchmark
            )
        }

        val requiredRam = spec.estimatedRamMb.coerceAtLeast(384)
        val totalRam = hardware.totalRamMb
        val minSpecRam = spec.minRecommendedRamMb

        return when {
            has32BitOnly && spec.estimatedRamMb >= 1400 -> {
                AiModelCompatibilityAssessment(
                    grade = AiDeviceCompatibilityGrade.NO_RECOMENDADA,
                    reasonEs = "ABI de 32 bits (${hardware.primaryAbi}): modelo pesado (~${spec.estimatedRamMb} MB RAM) con riesgo de límite de memoria.",
                    estimatedSpeedEs = estimatedSpeedEs,
                    measuredBenchmark = measuredBenchmark
                )
            }
            totalRam < (minSpecRam * 0.68).roundToInt() || hardware.availableRamMb < (requiredRam * 0.45).roundToInt() -> {
                AiModelCompatibilityAssessment(
                    grade = AiDeviceCompatibilityGrade.NO_RECOMENDADA,
                    reasonEs = "RAM escasa (${hardware.totalRamMb} MB totales / ${hardware.availableRamMb} MB libres) frente a ~${requiredRam} MB recomendados.",
                    estimatedSpeedEs = estimatedSpeedEs,
                    measuredBenchmark = measuredBenchmark
                )
            }
            effectiveRamBudgetMb < requiredRam || totalRam < minSpecRam || spec.speedTier == AiSpeedTier.PESADO && totalRam < 6144L -> {
                AiModelCompatibilityAssessment(
                    grade = AiDeviceCompatibilityGrade.LIMITADA,
                    reasonEs = "Ejecutable con bloques reducidos (${spec.speedTier.labelEs}); requiere ~${requiredRam} MB de RAM de trabajo.",
                    estimatedSpeedEs = estimatedSpeedEs,
                    measuredBenchmark = measuredBenchmark
                )
            }
            spec.speedTier in setOf(AiSpeedTier.MUY_RAPIDO, AiSpeedTier.RAPIDO) &&
                totalRam >= minSpecRam &&
                hardware.cpuCores >= 6 -> {
                AiModelCompatibilityAssessment(
                    grade = AiDeviceCompatibilityGrade.EXCELENTE,
                    reasonEs = "Óptimo para ${hardware.cpuCores} núcleos y ${hardware.totalRamMb} MB RAM (ejecución fluida por mosaicos).",
                    estimatedSpeedEs = estimatedSpeedEs,
                    measuredBenchmark = measuredBenchmark
                )
            }
            totalRam >= minSpecRam + 1024 && hardware.cpuCores >= 8 && spec.speedTier == AiSpeedTier.EQUILIBRADO -> {
                AiModelCompatibilityAssessment(
                    grade = AiDeviceCompatibilityGrade.EXCELENTE,
                    reasonEs = "Hardware sobrado (${hardware.totalRamMb} MB RAM, ${hardware.cpuCores} núcleos) para este modelo.",
                    estimatedSpeedEs = estimatedSpeedEs,
                    measuredBenchmark = measuredBenchmark
                )
            }
            else -> {
                AiModelCompatibilityAssessment(
                    grade = AiDeviceCompatibilityGrade.BUENA,
                    reasonEs = "Compatible y estable dentro del presupuesto activo (${effectiveRamBudgetMb} MB RAM).",
                    estimatedSpeedEs = estimatedSpeedEs,
                    measuredBenchmark = measuredBenchmark
                )
            }
        }
    }

    private fun estimateSpeedText(spec: LocalAiModelSpec, hardware: AiDeviceHardwareInfo): String {
        val coreFactor = when {
            hardware.cpuCores >= 8 -> 0.85
            hardware.cpuCores >= 6 -> 1.0
            else -> 1.4
        }
        val baseSecPerMp = when (spec.speedTier) {
            AiSpeedTier.MUY_RAPIDO -> 1.2
            AiSpeedTier.RAPIDO -> 2.8
            AiSpeedTier.EQUILIBRADO -> 7.5
            AiSpeedTier.PESADO -> 22.0
        }
        val estSec = (baseSecPerMp * coreFactor).coerceAtLeast(0.5)
        val rangeLow = (estSec * 0.7).coerceAtLeast(0.4)
        val rangeHigh = estSec * 1.45
        return String.format(
            Locale.US,
            "Estimado: ~%.1f–%.1f s / MP (según resolución y bloques)",
            rangeLow,
            rangeHigh
        )
    }

    fun recordMeasuredBenchmark(
        context: Context,
        modelId: String,
        inputWidth: Int,
        inputHeight: Int,
        durationMs: Long,
        providerLabel: String
    ): AiModelMeasuredBenchmark? {
        val mp = (inputWidth.toLong() * inputHeight.toLong()) / 1_000_000.0
        if (mp <= 0.01 || durationMs <= 0L) return null
        val curMsPerMp = durationMs.toDouble() / mp
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = readBenchmark(prefs, modelId)
        val runs = (existing?.sampleRuns ?: 0) + 1
        val smoothedMsPerMp = if (existing != null && existing.sampleRuns > 0) {
            existing.msPerMegapixel * 0.4 + curMsPerMp * 0.6
        } else {
            curMsPerMp
        }
        val now = System.currentTimeMillis()
        val updatedIds = (prefs.getStringSet(KEY_IDS, emptySet()) ?: emptySet()) + modelId
        prefs.edit()
            .putStringSet(KEY_IDS, updatedIds)
            .putFloat("mpmp_$modelId", smoothedMsPerMp.toFloat())
            .putLong("dur_$modelId", durationMs)
            .putFloat("mp_$modelId", mp.toFloat())
            .putString("prov_$modelId", providerLabel)
            .putInt("runs_$modelId", runs)
            .putLong("ts_$modelId", now)
            .apply()

        return AiModelMeasuredBenchmark(
            modelId = modelId,
            msPerMegapixel = smoothedMsPerMp,
            lastDurationMs = durationMs,
            lastInputMegapixels = mp,
            providerLabel = providerLabel,
            sampleRuns = runs,
            updatedAtMs = now
        )
    }

    fun loadAllMeasuredBenchmarks(context: Context): Map<String, AiModelMeasuredBenchmark> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet(KEY_IDS, emptySet()) ?: return emptyMap()
        val out = LinkedHashMap<String, AiModelMeasuredBenchmark>(ids.size)
        for (id in ids) {
            readBenchmark(prefs, id)?.let { out[id] = it }
        }
        return out
    }

    private fun readBenchmark(
        prefs: android.content.SharedPreferences,
        modelId: String
    ): AiModelMeasuredBenchmark? {
        if (!prefs.contains("mpmp_$modelId")) return null
        return AiModelMeasuredBenchmark(
            modelId = modelId,
            msPerMegapixel = prefs.getFloat("mpmp_$modelId", 0f).toDouble(),
            lastDurationMs = prefs.getLong("dur_$modelId", 0L),
            lastInputMegapixels = prefs.getFloat("mp_$modelId", 0f).toDouble(),
            providerLabel = prefs.getString("prov_$modelId", "").orEmpty(),
            sampleRuns = prefs.getInt("runs_$modelId", 1),
            updatedAtMs = prefs.getLong("ts_$modelId", 0L)
        )
    }
}
