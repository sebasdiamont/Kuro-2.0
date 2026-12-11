package com.example.data.web

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.model.ChapterDownloadStatus
import com.example.data.model.CrawlTargetType
import kotlinx.coroutines.CancellationException

/**
 * Persistent background execution worker backed by WorkManager + Android DataSync ForegroundService.
 * Holds PARTIAL_WAKE_LOCK + high-performance WifiLock while active so transfers stay fast
 * when switching apps or turning off the screen, releasing both safely in finally.
 */
class KuroDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val CHANNEL_ID = "kuro_downloads"
        const val NOTIFICATION_ID = 4401
        const val KEY_TASK_ID = "task_id"
        const val KEY_AD_GUARD = "ad_guard"
        const val EXTRA_OPEN_TAB = "open_tab"
        const val TAB_DOWNLOADS = "DOWNLOADS"

        fun formatSpeedBytesPerSec(bps: Long): String {
            if (bps <= 0L) return ""
            val kb = bps / 1024.0
            return if (kb >= 1024.0) {
                String.format("%.1f MB/s", kb / 1024.0)
            } else {
                String.format("%.0f KB/s", kb.coerceAtLeast(1.0))
            }
        }
    }

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val adGuardEnabled = inputData.getBoolean(KEY_AD_GUARD, true)
        ensureChannel()

        val manager = BackgroundTaskManagerRegistry.getOrCreate(applicationContext)
        manager.ensureTasksLoaded()
        val initialTask = manager.tasks.value.firstOrNull { it.id == taskId }
            ?: return Result.success()

        runCatching { setForeground(buildForegroundInfo(initialTask)) }

        val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KuroLibrary:DownloadLock_$taskId")?.apply {
                setReferenceCounted(false)
                acquire(4L * 60L * 60L * 1000L)
            }
        }.getOrNull()

        @Suppress("DEPRECATION")
        val wifiLockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        val wifiManager = applicationContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiLock = runCatching {
            wifiManager?.createWifiLock(wifiLockMode, "KuroLibrary:WifiDownloadLock_$taskId")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        return try {
            var lastNotifMs = 0L
            val finalStatus = manager.executeTaskBlockingForWorker(
                taskId = taskId,
                adGuardEnabled = adGuardEnabled,
                onTaskUpdated = { updated ->
                    val now = System.currentTimeMillis()
                    if (now - lastNotifMs >= 650L || updated.status != BackgroundTaskStatus.RUNNING) {
                        lastNotifMs = now
                        runCatching { setForegroundAsync(buildForegroundInfo(updated)) }
                    }
                }
            )
            when (finalStatus) {
                BackgroundTaskStatus.FAILED -> Result.failure()
                else -> Result.success()
            }
        } catch (_: CancellationException) {
            manager.onWorkerCancelled(taskId)
            Result.success()
        } finally {
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureChannel()
        val taskId = inputData.getString(KEY_TASK_ID)
        val manager = BackgroundTaskManagerRegistry.getOrCreate(applicationContext)
        manager.ensureTasksLoaded()
        val task = taskId?.let { id -> manager.tasks.value.firstOrNull { it.id == id } }
        return buildForegroundInfo(task)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Descargas y conversiones Kuro",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Progreso de descargas de mangas, novelas y traducciones en segundo plano"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildForegroundInfo(task: BackgroundBookTask?): ForegroundInfo {
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, TAB_DOWNLOADS)
        }
        val openPi = PendingIntent.getActivity(
            applicationContext,
            4401,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelPi = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)

        val pct = ((task?.progressFraction ?: 0f) * 100f).toInt().coerceIn(0, 100)
        val speedStr = formatSpeedBytesPerSec(task?.currentSpeedBytesPerSec ?: 0L)
        val subLine = when {
            task == null -> "Preparando descarga en segundo plano..."
            task.targetType == CrawlTargetType.MANGA && task.chapterStates.isNotEmpty() -> {
                val doneCh = task.chapterStates.count { it.status == ChapterDownloadStatus.COMPLETED }
                buildString {
                    append("Cap. $doneCh/${task.chapterStates.size} · $pct%")
                    if (speedStr.isNotBlank()) {
                        append(" · $speedStr")
                    }
                }
            }
            else -> {
                buildString {
                    append("Etapa ${task.stage.stepIndex}/${BackgroundTaskStage.entries.size}: ${task.stage.labelEs}")
                    if (speedStr.isNotBlank()) {
                        append(" · $speedStr")
                    }
                }
            }
        }
        val detailLine = task?.statusDetail?.takeIf { it.isNotBlank() } ?: subLine

        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(task?.title?.ifBlank { "Descarga Kuro" } ?: "Descarga Kuro")
            .setContentText(subLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$subLine\n$detailLine"))
            .setProgress(100, pct, (task?.totalUnits ?: 0) <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancelar", cancelPi)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notif)
        }
    }
}
