package com.example.data.ai

import android.content.Context
import com.example.data.system.AdaptiveResourceManager

data class AiRamPresetOption(
    val mb: Int,
    val labelEs: String,
    val labelEn: String,
    val badgeEs: String,
    val badgeEn: String
)

data class AiExecutionProfile(
    val configuredRamMb: Int,
    val effectiveBudgetMb: Int,
    val tileSize: Int,
    val overlap: Int,
    val threadsPerSession: Int,
    val parallelSessionWorkers: Int,
    val pagePreloadAhead: Int,
    val pageEncodeConcurrency: Int,
    val allowNnapi: Boolean,
    val enableCpuMemArena: Boolean,
    val maxDecodeDimension: Int,
    val maxOutputDimension: Int,
    val maxOutputPixels: Long,
    val tierLabelEs: String,
    val tierLabelEn: String
)

object AiRamBudgetManager {

    @Volatile
    private var configuredRamMbState: Int = 0

    fun configureRamBudgetMb(maxRamMb: Int) {
        configuredRamMbState = if (maxRamMb <= 0) 0 else maxRamMb.coerceIn(384, 8192)
    }

    fun getConfiguredRamBudgetMb(): Int = configuredRamMbState

    fun availableRamPresets(deviceTotalRamMb: Long): List<AiRamPresetOption> {
        val safeTotal = deviceTotalRamMb.coerceAtLeast(1024L)
        val presets = mutableListOf(
            AiRamPresetOption(
                mb = 0,
                labelEs = "Auto",
                labelEn = "Auto",
                badgeEs = "Adaptativo",
                badgeEn = "Adaptive"
            ),
            AiRamPresetOption(
                mb = 512,
                labelEs = "512 MB",
                labelEn = "512 MB",
                badgeEs = "Ahorro",
                badgeEn = "Saver"
            ),
            AiRamPresetOption(
                mb = 1024,
                labelEs = "1 GB",
                labelEn = "1 GB",
                badgeEs = "Equilibrado",
                badgeEn = "Balanced"
            ),
            AiRamPresetOption(
                mb = 1536,
                labelEs = "1.5 GB",
                labelEn = "1.5 GB",
                badgeEs = "Rápido",
                badgeEn = "Fast"
            ),
            AiRamPresetOption(
                mb = 2048,
                labelEs = "2 GB",
                labelEn = "2 GB",
                badgeEs = "Alto",
                badgeEn = "High"
            )
        )
        if (safeTotal >= 3500L) {
            presets.add(
                AiRamPresetOption(
                    mb = 3072,
                    labelEs = "3 GB",
                    labelEn = "3 GB",
                    badgeEs = "Turbo",
                    badgeEn = "Turbo"
                )
            )
        }
        if (safeTotal >= 4800L) {
            presets.add(
                AiRamPresetOption(
                    mb = 4096,
                    labelEs = "4 GB",
                    labelEn = "4 GB",
                    badgeEs = "Ultra",
                    badgeEn = "Ultra"
                )
            )
        }
        if (safeTotal >= 7200L) {
            presets.add(
                AiRamPresetOption(
                    mb = 6144,
                    labelEs = "6 GB",
                    labelEn = "6 GB",
                    badgeEs = "Máximo",
                    badgeEn = "Max"
                )
            )
        }
        return presets
    }

    fun resolveProfile(
        context: Context,
        tileMode: AiTileQualityMode = AiTileQualityMode.BALANCED,
        overrideConfiguredRamMb: Int? = null
    ): AiExecutionProfile {
        val sysProfile = AdaptiveResourceManager.recommendProfile(context, activeHeavyOperations = 1)
        val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val configured = overrideConfiguredRamMb ?: configuredRamMbState
        return resolveProfile(
            configuredRamMb = configured,
            deviceTotalRamMb = sysProfile.totalRamMb,
            deviceAvailableRamMb = sysProfile.availableRamMb,
            cpuCores = cpus,
            isLowRamDevice = sysProfile.isLowRamDevice,
            tileMode = tileMode
        )
    }

    fun resolveProfile(
        configuredRamMb: Int,
        deviceTotalRamMb: Long,
        deviceAvailableRamMb: Long,
        cpuCores: Int,
        isLowRamDevice: Boolean,
        tileMode: AiTileQualityMode
    ): AiExecutionProfile {
        val safeTotalMb = deviceTotalRamMb.coerceAtLeast(1024L)
        val safeCores = cpuCores.coerceAtLeast(2)

        val autoBudgetMb = when {
            isLowRamDevice || safeTotalMb <= 2600L -> 768
            safeTotalMb >= 7500L && deviceAvailableRamMb >= 1800L -> 3072
            safeTotalMb >= 5400L && deviceAvailableRamMb >= 1200L -> 2048
            else -> 1536
        }

        val maxSafeForDevice = ((safeTotalMb * 0.80).toInt()).coerceIn(512, 6144)
        val effectiveBudgetMb = if (configuredRamMb <= 0) {
            autoBudgetMb.coerceAtMost(maxSafeForDevice)
        } else {
            configuredRamMb.coerceIn(384, maxSafeForDevice)
        }

        val baseTile = when {
            effectiveBudgetMb >= 4096 -> 576
            effectiveBudgetMb >= 3072 -> 512
            effectiveBudgetMb >= 2048 -> 448
            effectiveBudgetMb >= 1536 -> 384
            effectiveBudgetMb >= 1024 -> 320
            effectiveBudgetMb >= 768 -> 256
            else -> 192
        }

        val scaledTile = when (tileMode) {
            AiTileQualityMode.CONSERVATIVE -> ((baseTile * 0.75f).toInt() / 32) * 32
            AiTileQualityMode.BALANCED -> baseTile
            AiTileQualityMode.HIGH -> ((baseTile * 1.15f).toInt() / 32) * 32
        }.coerceIn(160, 640)

        val overlap = when {
            scaledTile >= 448 -> 16
            scaledTile >= 288 -> 14
            else -> 12
        }

        val parallelWorkers = when {
            effectiveBudgetMb >= 2048 && safeCores >= 4 -> 2
            else -> 1
        }

        val threadsPerSession = when {
            parallelWorkers >= 2 -> (safeCores / 2).coerceIn(2, 4)
            effectiveBudgetMb >= 1536 -> safeCores.coerceIn(2, 8)
            effectiveBudgetMb >= 1024 -> safeCores.coerceIn(2, 6)
            else -> safeCores.coerceIn(2, 4)
        }

        val pagePreloadAhead = when {
            effectiveBudgetMb >= 3072 -> 3
            effectiveBudgetMb >= 1536 -> 2
            else -> 1
        }

        val pageEncodeConcurrency = when {
            effectiveBudgetMb >= 2048 && safeCores >= 4 -> 2
            else -> 1
        }

        val maxDecodeDim = when {
            effectiveBudgetMb >= 3072 -> 2400
            effectiveBudgetMb >= 1536 -> 2048
            effectiveBudgetMb >= 1024 -> 1800
            else -> 1440
        }

        val maxOutputDim = when {
            effectiveBudgetMb >= 3072 -> 5120
            effectiveBudgetMb >= 1536 -> 4400
            effectiveBudgetMb >= 1024 -> 3840
            else -> 3072
        }

        val maxOutputPixels = when {
            effectiveBudgetMb >= 3072 -> 24_000_000L
            effectiveBudgetMb >= 1536 -> 18_000_000L
            effectiveBudgetMb >= 1024 -> 14_000_000L
            else -> 9_500_000L
        }

        val (tierEs, tierEn) = when {
            effectiveBudgetMb >= 4096 -> "Ultra (${scaledTile}px · Dual)" to "Ultra (${scaledTile}px · Dual)"
            effectiveBudgetMb >= 2048 -> "Turbo (${scaledTile}px · Dual)" to "Turbo (${scaledTile}px · Dual)"
            effectiveBudgetMb >= 1024 -> "Rápido (${scaledTile}px)" to "Fast (${scaledTile}px)"
            else -> "Ligero (${scaledTile}px)" to "Light (${scaledTile}px)"
        }

        return AiExecutionProfile(
            configuredRamMb = configuredRamMb,
            effectiveBudgetMb = effectiveBudgetMb,
            tileSize = scaledTile,
            overlap = overlap,
            threadsPerSession = threadsPerSession,
            parallelSessionWorkers = parallelWorkers,
            pagePreloadAhead = pagePreloadAhead,
            pageEncodeConcurrency = pageEncodeConcurrency,
            allowNnapi = effectiveBudgetMb >= 768,
            enableCpuMemArena = effectiveBudgetMb >= 1024,
            maxDecodeDimension = maxDecodeDim,
            maxOutputDimension = maxOutputDim,
            maxOutputPixels = maxOutputPixels,
            tierLabelEs = tierEs,
            tierLabelEn = tierEn
        )
    }
}
