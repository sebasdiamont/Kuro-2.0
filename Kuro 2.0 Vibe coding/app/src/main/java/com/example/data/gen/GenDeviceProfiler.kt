package com.example.data.gen

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

object GenDeviceProfiler {

    private const val BENCHMARK_FILE = "kuro_gen_benchmarks.json"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    @Volatile
    private var cachedGpuRenderer: String? = null

    fun inspectDevice(context: Context): GenDeviceCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMem = runCatching {
            am?.getMemoryInfo(memInfo)
            am != null
        }.getOrDefault(false)
        val totalRamMb = if (hasMem) (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L) else 4096L
        val availRamMb = if (hasMem) (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(256L) else 1536L

        val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val freeDisk = stat?.availableBytes ?: 0L
        val totalDisk = stat?.totalBytes ?: 0L

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MODEL }.getOrNull()?.takeIf { it.isNotBlank() && it != "unknown" }
        } else null
        val socOrHw = listOfNotNull(socModel, Build.HARDWARE.takeIf { it.isNotBlank() })
            .distinct()
            .joinToString(" · ")
            .ifBlank { Build.BOARD }

        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "arm64-v8a"
        val gpuRenderer = queryGpuRendererSafe()

        val (thermalLabel, throttled) = readThermalStatus(context)
        val batteryTemp = readBatteryTempCelsius(context)

        val activeEngines = buildList {
            add("ONNX Runtime 1.22.0 (CPU / FP16 + FP32)")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add("Android NNAPI (disponible en sistema, CPU por defecto para estabilidad)")
            }
        }
        val unavailableEngines = listOf(
            "TFLite / LiteRT (omitido para mantener APK compacto)",
            "NPU Qualcomm QNN / Vulkan Compute dedicado (sin SDK externo)",
            "PyTorch nativo (.safetensors/.ckpt sin conversión ONNX)"
        )

        return GenDeviceCapabilities(
            manufacturer = Build.MANUFACTURER.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            },
            modelName = Build.MODEL,
            socOrHardware = socOrHw,
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            gpuRenderer = gpuRenderer,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2),
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            freeDiskBytes = freeDisk,
            totalDiskBytes = totalDisk,
            thermalStatusLabel = thermalLabel,
            isThermalThrottled = throttled,
            batteryTempCelsius = batteryTemp,
            activeEngines = activeEngines,
            unavailableEngines = unavailableEngines,
            androidApiLevel = Build.VERSION.SDK_INT
        )
    }

    fun evaluateModel(
        model: GenModelSpec,
        device: GenDeviceCapabilities
    ): GenModelDeviceRating {
        val tempExtraBytes = when {
            model.files.isEmpty() -> (model.totalSizeBytes * 0.10).toLong().coerceAtLeast(64L * 1024L * 1024L)
            else -> ((model.files.maxOfOrNull { it.sizeBytes } ?: 0L) / 2L).coerceIn(32L * 1024L * 1024L, 512L * 1024L * 1024L)
        }
        val requiredDisk = model.totalSizeBytes + tempExtraBytes
        val hasDisk = device.freeDiskBytes >= requiredDisk

        if (!model.isCompatible) {
            return GenModelDeviceRating(
                tier = GenCompatibilityTier.NO_RECOMENDADO,
                summaryReason = model.incompatibilityReason.ifBlank { "No compatible con el motor móvil actual." },
                estimate = GenPerformanceEstimate(
                    estimatedGenerationSecondsMin = 0,
                    estimatedGenerationSecondsMax = 0,
                    estimatedPeakRamMb = model.estimatedPeakRamMb,
                    downloadSizeBytes = model.totalSizeBytes,
                    tempWorkspaceExtraBytes = tempExtraBytes,
                    recommendedResolutionLabel = "Incompatible",
                    recommendedSteps = model.recommendedSteps
                ),
                hasEnoughDiskForInstall = false,
                hasEnoughRamToRun = false
            )
        }

        val speedFactor = when {
            device.cpuCores >= 8 && device.totalRamMb >= 7600L -> 1.0f
            device.cpuCores >= 8 && device.totalRamMb >= 5600L -> 1.35f
            device.totalRamMb >= 4000L -> 1.85f
            else -> 2.5f
        } * (if (device.isThermalThrottled) 1.35f else 1.0f)

        val baseSecPerStep = when {
            model.architecture == GenArchitecture.TINY_SD -> 2.4f
            model.architecture == GenArchitecture.SMALL_SD -> 3.6f
            model.precision == GenPrecision.FP32 -> 8.2f
            model.architecture == GenArchitecture.SD_2_X -> 6.0f
            else -> 4.8f
        }
        val recSteps = when {
            device.totalRamMb < 4800L && model.defaultScheduler == GenSchedulerType.LCM -> model.recommendedSteps.coerceAtMost(6)
            device.totalRamMb < 4800L -> model.recommendedSteps.coerceAtMost(12)
            else -> model.recommendedSteps
        }
        val recResLabel = when {
            device.totalRamMb >= 7500L -> "512×512"
            device.totalRamMb >= 5200L -> "384×384 o 512×512"
            else -> "256×256 o 384×384"
        }
        val resMultiplier = when {
            device.totalRamMb >= 5200L -> 1.0f
            else -> 0.58f
        }
        val rawSec = (recSteps * baseSecPerStep * speedFactor * resMultiplier + 8f)
        val minSec = (rawSec * 0.8f).roundToInt().coerceAtLeast(6)
        val maxSec = (rawSec * 1.45f).roundToInt().coerceAtLeast(minSec + 5)

        val hasEnoughRam = device.totalRamMb >= model.minRequiredRamMb
        val tier = when {
            !device.primaryAbi.contains("arm64") && model.totalSizeBytes > 1_800_000_000L ->
                GenCompatibilityTier.NO_RECOMENDADO
            device.totalRamMb < model.minRequiredRamMb - 500L ->
                GenCompatibilityTier.NO_RECOMENDADO
            device.totalRamMb >= model.recommendedRamMb && model.precision == GenPrecision.FP16 ->
                GenCompatibilityTier.EXCELENTE
            device.totalRamMb >= model.minRequiredRamMb &&
                (model.architecture == GenArchitecture.TINY_SD || model.architecture == GenArchitecture.SMALL_SD) ->
                GenCompatibilityTier.EXCELENTE
            device.totalRamMb >= model.minRequiredRamMb ->
                GenCompatibilityTier.BUENO
            else ->
                GenCompatibilityTier.LIMITADO
        }

        val reason = buildString {
            when (tier) {
                GenCompatibilityTier.EXCELENTE ->
                    append("RAM holgada (${device.totalRamMb} MB) y pesos ${model.precision.label} compatibles con ejecución secuencial.")
                GenCompatibilityTier.BUENO ->
                    append("Viable en este equipo (${device.totalRamMb} MB RAM). Se recomienda cerrar apps pesadas antes de generar.")
                GenCompatibilityTier.LIMITADO ->
                    append("Memoria ajustada (${device.totalRamMb} MB vs ${model.minRequiredRamMb} MB sugeridos). Usa 256×256 o 384×384.")
                GenCompatibilityTier.NO_RECOMENDADO ->
                    append("Riesgo alto de cierre por falta de memoria (${device.totalRamMb} MB disponibles frente a ~${model.estimatedPeakRamMb} MB de pico).")
            }
            if (!hasDisk) {
                append(" Espacio libre insuficiente en almacenamiento interno.")
            }
        }

        return GenModelDeviceRating(
            tier = tier,
            summaryReason = reason,
            estimate = GenPerformanceEstimate(
                estimatedGenerationSecondsMin = minSec,
                estimatedGenerationSecondsMax = maxSec,
                estimatedPeakRamMb = model.estimatedPeakRamMb,
                downloadSizeBytes = model.totalSizeBytes,
                tempWorkspaceExtraBytes = tempExtraBytes,
                recommendedResolutionLabel = recResLabel,
                recommendedSteps = recSteps
            ),
            hasEnoughDiskForInstall = hasDisk,
            hasEnoughRamToRun = hasEnoughRam
        )
    }

    fun sortRecommendedFirst(
        models: List<GenModelSpec>,
        device: GenDeviceCapabilities,
        downloadedIds: Set<String>
    ): List<GenModelSpec> {
        return models.sortedWith(
            compareByDescending<GenModelSpec> { it.isCompatible }
                .thenByDescending { it.id in downloadedIds }
                .thenBy { evaluateModel(it, device).tier.ordinal }
                .thenBy { it.totalSizeBytes }
        )
    }

    fun loadMeasuredBenchmarks(context: Context): List<GenMeasuredBenchmark> {
        val file = File(context.filesDir, BENCHMARK_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<GenMeasuredBenchmark>>(file.readText())
        }.getOrDefault(emptyList())
    }

    fun recordMeasuredBenchmark(context: Context, benchmark: GenMeasuredBenchmark) {
        val current = loadMeasuredBenchmarks(context).toMutableList()
        current.add(0, benchmark)
        val trimmed = current.take(25)
        runCatching {
            File(context.filesDir, BENCHMARK_FILE).writeText(json.encodeToString(trimmed))
        }
    }

    private fun readThermalStatus(context: Context): Pair<String, Boolean> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "No reportado (< Android 10)" to false
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return "Normal" to false
        val status = runCatching { pm.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "Óptima (sin restricción)" to false
            PowerManager.THERMAL_STATUS_LIGHT -> "Tibia (carga ligera)" to false
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderada (enfriar entre lotes)" to false
            PowerManager.THERMAL_STATUS_SEVERE -> "Alta (reducción térmica activa)" to true
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Crítica (pausa recomendada)" to true
            else -> "Normal" to false
        }
    }

    private fun readBatteryTempCelsius(context: Context): Float? {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            if (tenths == Int.MIN_VALUE) null else tenths / 10f
        }.getOrNull()
    }

    private fun queryGpuRendererSafe(): String {
        cachedGpuRenderer?.let { return it }
        val queried = runCatching {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return@runCatching null
            val vers = IntArray(2)
            if (!EGL14.eglInitialize(display, vers, 0, vers, 1)) return@runCatching null
            val configAttrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, numConfig, 0) || configs[0] == null) {
                EGL14.eglTerminate(display)
                return@runCatching null
            }
            val surf = EGL14.eglCreatePbufferSurface(
                display, configs[0],
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
            )
            val ctx = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            var renderer: String? = null
            if (surf != null && surf != EGL14.EGL_NO_SURFACE && ctx != null && ctx != EGL14.EGL_NO_CONTEXT) {
                if (EGL14.eglMakeCurrent(display, surf, surf, ctx)) {
                    val r = GLES20.glGetString(GLES20.GL_RENDERER)?.trim().orEmpty()
                    val v = GLES20.glGetString(GLES20.GL_VENDOR)?.trim().orEmpty()
                    renderer = listOf(v, r).filter { it.isNotBlank() }.distinct().joinToString(" · ").ifBlank { null }
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                }
            }
            if (ctx != null && ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, ctx)
            if (surf != null && surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surf)
            EGL14.eglTerminate(display)
            renderer
        }.getOrNull() ?: "GPU OpenGL ES (detección diferida)"
        cachedGpuRenderer = queried
        return queried
    }
}
