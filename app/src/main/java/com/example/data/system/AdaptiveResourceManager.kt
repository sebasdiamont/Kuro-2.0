package com.example.data.system

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class ResourceProfile(
    val isLowRamDevice: Boolean,
    val availableRamMb: Long,
    val totalRamMb: Long,
    val jvmMaxHeapMb: Long,
    val freeStorageBytes: Long,
    val novelExtractConcurrency: Int,
    val mangaImageConcurrency: Int,
    val translationConcurrency: Int,
    val translationBatchChars: Int,
    val imageDecodeMaxDim: Int,
    val shouldAggressiveTrimCaches: Boolean
)

data class DiskCheckResult(
    val hasEnoughSpace: Boolean,
    val availableBytes: Long,
    val requiredBytes: Long
)

data class CleanupSummary(
    val deletedFiles: Int,
    val freedBytes: Long
)

object AdaptiveResourceManager {

    private const val ONE_MB = 1024L * 1024L

    fun getAvailableStorageBytes(context: Context): Long {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
    }

    fun recommendProfile(context: Context, activeHeavyOperations: Int = 1): ResourceProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMemInfo = runCatching {
            am?.getMemoryInfo(memInfo)
            am != null
        }.getOrDefault(false)

        val isLowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false) ||
            (hasMemInfo && memInfo.lowMemory)
        val availRamMb = if (hasMemInfo) (memInfo.availMem / ONE_MB).coerceAtLeast(64L) else 512L
        val totalRamMb = if (hasMemInfo) (memInfo.totalMem / ONE_MB).coerceAtLeast(512L) else 2048L
        val runtime = Runtime.getRuntime()
        val jvmMaxHeapMb = (runtime.maxMemory() / ONE_MB).coerceAtLeast(128L)
        val jvmFreeHeapMb = ((runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())) / ONE_MB)
            .coerceAtLeast(16L)
        val freeStorageBytes = getAvailableStorageBytes(context)

        val loadDivisor = activeHeavyOperations.coerceIn(1, 3)

        val baseNovelConc: Int
        val baseMangaConc: Int
        val baseTransConc: Int
        val batchChars: Int
        val maxImageDim: Int

        when {
            isLowRam || totalRamMb <= 2600L || availRamMb < 420L || jvmFreeHeapMb < 48L -> {
                baseNovelConc = 8
                baseMangaConc = 10
                baseTransConc = 2
                batchChars = 3200
                maxImageDim = 1600
            }
            totalRamMb >= 5600L && availRamMb >= 1400L && jvmMaxHeapMb >= 256L -> {
                baseNovelConc = 24
                baseMangaConc = 28
                baseTransConc = 4
                batchChars = 4200
                maxImageDim = 2200
            }
            else -> {
                baseNovelConc = 16
                baseMangaConc = 20
                baseTransConc = 3
                batchChars = 3800
                maxImageDim = 2000
            }
        }

        return ResourceProfile(
            isLowRamDevice = isLowRam,
            availableRamMb = availRamMb,
            totalRamMb = totalRamMb,
            jvmMaxHeapMb = jvmMaxHeapMb,
            freeStorageBytes = freeStorageBytes,
            novelExtractConcurrency = (baseNovelConc / loadDivisor).coerceAtLeast(4),
            mangaImageConcurrency = (baseMangaConc / loadDivisor).coerceAtLeast(6),
            translationConcurrency = if (loadDivisor > 1) (baseTransConc / loadDivisor).coerceAtLeast(1) else baseTransConc,
            translationBatchChars = batchChars,
            imageDecodeMaxDim = maxImageDim,
            shouldAggressiveTrimCaches = isLowRam || availRamMb < 480L || jvmFreeHeapMb < 56L
        )
    }

    @Volatile
    private var adaptivePenaltyLevel: Int = 0
    @Volatile
    private var recentSuccessStreak: Int = 0

    fun recordNetworkOutcome(durationMs: Long, isRateLimited: Boolean, isSuccess: Boolean) {
        when {
            isRateLimited -> {
                recentSuccessStreak = 0
                adaptivePenaltyLevel = (adaptivePenaltyLevel + 1).coerceAtMost(3)
            }
            isSuccess -> {
                recentSuccessStreak++
                if (recentSuccessStreak >= 2 && adaptivePenaltyLevel > 0) {
                    adaptivePenaltyLevel--
                    recentSuccessStreak = 0
                }
            }
            else -> {
                // Transient connection error: keep speed unlocked unless rate limited
                recentSuccessStreak = 0
            }
        }
    }

    fun recommendAdaptiveNetConcurrency(context: Context, activeHeavyOperations: Int = 1): Int {
        val profile = recommendProfile(context, activeHeavyOperations)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceIn(2, 16)
        val coreBoost = ((cpuCores - 4).coerceAtLeast(0) * 3)
        val ceiling = when {
            profile.isLowRamDevice -> (24 + coreBoost).coerceAtMost(32)
            profile.totalRamMb >= 5600L -> (64 + coreBoost).coerceAtMost(72)
            else -> (48 + coreBoost).coerceAtMost(64)
        }
        val adjusted = (ceiling - adaptivePenaltyLevel * 2) / activeHeavyOperations.coerceIn(1, 3)
        return adjusted.coerceIn(16, 64)
    }

    fun ensureFreeSpace(
        context: Context,
        estimatedBytes: Long,
        safetyMarginBytes: Long = 16L * ONE_MB
    ): DiskCheckResult {
        val available = getAvailableStorageBytes(context)
        val required = estimatedBytes.coerceAtLeast(0L) + safetyMarginBytes
        return DiskCheckResult(
            hasEnoughSpace = available <= 0L || available >= required,
            availableBytes = available,
            requiredBytes = required
        )
    }

    /**
     * Writes [targetFile] atomically using a staged `.tmp` sibling and `.bak` recovery backup
     * so crashes or interruptions never corrupt previously valid files.
     */
    @Throws(IOException::class)
    fun writeFileAtomically(
        targetFile: File,
        validateStaging: ((File) -> Boolean)? = null,
        writer: (File) -> Unit
    ) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent, "${targetFile.name}.${System.nanoTime()}.tmp")
        val backupFile = File(parent, "${targetFile.name}.bak")
        try {
            writer(tmpFile)
            if (!tmpFile.exists() || tmpFile.length() == 0L) {
                throw IOException("El archivo temporal generado quedó vacío: ${targetFile.name}")
            }
            if (validateStaging != null && !validateStaging(tmpFile)) {
                throw IOException("La validación de integridad falló antes de guardar ${targetFile.name}")
            }
            if (backupFile.exists()) {
                backupFile.delete()
            }
            val hadOriginal = targetFile.exists()
            if (hadOriginal && !targetFile.renameTo(backupFile)) {
                throw IOException("No se pudo respaldar el archivo previo ${targetFile.name}")
            }
            if (!tmpFile.renameTo(targetFile)) {
                if (hadOriginal && backupFile.exists()) {
                    backupFile.renameTo(targetFile)
                }
                throw IOException("No se pudo mover el archivo temporal al destino final ${targetFile.name}")
            }
            if (backupFile.exists()) {
                backupFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { if (tmpFile.exists()) tmpFile.delete() }
            if (!targetFile.exists() && backupFile.exists()) {
                runCatching { backupFile.renameTo(targetFile) }
            }
            if (t is IOException) throw t
            throw IOException(t.message ?: "Error de escritura atómica en ${targetFile.name}", t)
        }
    }

    @Throws(IOException::class)
    fun writeAtomicText(targetFile: File, content: String, syncToDisk: Boolean = true) {
        writeFileAtomically(targetFile) { tmp ->
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                if (syncToDisk) {
                    out.fd.sync()
                }
            }
        }
    }

    /**
     * Cleans only orphaned temporary `.tmp` / `.bak` artifacts and expired cache staging dirs,
     * never touching valid user EPUBs, CBZs, covers, fonts, or Room databases.
     */
    fun purgeOrphanedTempFiles(
        context: Context,
        maxAgeMs: Long = 35L * 60L * 1000L
    ): CleanupSummary {
        var deleted = 0
        var freed = 0L
        val cutoff = System.currentTimeMillis() - maxAgeMs

        fun sweepDir(dir: File?, recursive: Boolean) {
            if (dir == null || !dir.exists() || !dir.isDirectory) return
            val children = dir.listFiles() ?: return
            for (entry in children) {
                if (entry.isDirectory) {
                    val isTempDir = entry.name.startsWith("kuro_tmp_") ||
                        entry.name.startsWith("web_extract_") ||
                        entry.name.startsWith("img_stage_")
                    if (isTempDir && entry.lastModified() < cutoff) {
                        val size = entry.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                        val count = entry.walkTopDown().filter { it.isFile }.count()
                        if (entry.deleteRecursively()) {
                            deleted += count
                            freed += size
                        }
                    } else if (recursive) {
                        sweepDir(entry, recursive = true)
                    }
                } else {
                    val isOrphanTemp = entry.name.endsWith(".tmp") || entry.name.endsWith(".part")
                    val isStaleBak = entry.name.endsWith(".bak") && entry.lastModified() < cutoff
                    if ((isOrphanTemp && entry.lastModified() < cutoff) || isStaleBak) {
                        val len = entry.length()
                        if (entry.delete()) {
                            deleted += 1
                            freed += len
                        }
                    }
                }
            }
        }

        sweepDir(File(context.filesDir, "kuro_tasks"), recursive = false)
        sweepDir(File(context.filesDir, "kuro_diagnostics"), recursive = false)
        sweepDir(File(context.filesDir, "kuro_offline_status"), recursive = false)
        sweepDir(File(context.filesDir, "mangas"), recursive = true)
        sweepDir(File(context.filesDir, "kuro_videos/staging"), recursive = true)
        sweepDir(File(context.filesDir, "kuro_music/staging"), recursive = true)

        // Clean stale archive/epub extraction caches when expired (> maxAgeMs)
        context.cacheDir?.listFiles()?.forEach { entry ->
            val n = entry.name
            val isStaleCacheExtract = (
                n.startsWith("kuro_archive_") ||
                    n.startsWith("epub_tmp_") ||
                    n.startsWith("conv_src_") ||
                    n.startsWith("opt_arch_") ||
                    n.startsWith("opt_ref_") ||
                    n.startsWith("probe_arch_") ||
                    n.startsWith("parse_") ||
                    n.startsWith("kuro_local_stage_") ||
                    n.startsWith("lang_probe_") ||
                    n.startsWith("read_") && n.endsWith(".tmp") ||
                    n == "kuro_direct_extract" ||
                    n == "kuro_web_chunks" ||
                    n == "kuro_web_downloads" ||
                    n == "vault_restore_stage" ||
                    n == "kuro_vault_open"
                ) && entry.lastModified() < cutoff
            if (isStaleCacheExtract) {
                val size = if (entry.isDirectory) entry.walkTopDown().filter { it.isFile }.sumOf { it.length() } else entry.length()
                val count = if (entry.isDirectory) entry.walkTopDown().filter { it.isFile }.count() else 1
                if (runCatching { entry.deleteRecursively() }.getOrDefault(false)) {
                    deleted += count
                    freed += size
                }
            }
        }

        sweepDir(context.cacheDir, recursive = true)

        return CleanupSummary(deletedFiles = deleted, freedBytes = freed)
    }
}

object KuroMemoryPressureRegistry {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun register(listener: () -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun dispatchTrim() {
        for (listener in listeners) {
            runCatching { listener() }
        }
    }
}

