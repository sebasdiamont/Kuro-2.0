package com.example.data.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.web.HighSpeedDownloadEngine
import com.example.data.web.KuroDownloadWorker
import java.util.Locale

/**
 * DataSync Foreground Service keeping video downloads alive at maximum speed when the user
 * switches out of Kuro while the app remains open in recents.
 */
class VideoDownloadForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancelRequested?.invoke()
                releaseLocksAndStop()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                releaseLocksAndStop()
                return START_NOT_STICKY
            }
            ACTION_START_OR_UPDATE -> {
                ensureChannel()
                acquireLocksIfNeeded()
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Descargando vídeo" }
                val status = intent.getStringExtra(EXTRA_STATUS).orEmpty()
                val downloaded = intent.getLongExtra(EXTRA_DOWNLOADED_BYTES, 0L)
                val total = intent.getLongExtra(EXTRA_TOTAL_BYTES, -1L)
                val speed = intent.getLongExtra(EXTRA_SPEED_BPS, 0L)
                val connections = intent.getIntExtra(EXTRA_CONNECTIONS, 1).coerceAtLeast(1)
                val notif = buildNotification(title, status, downloaded, total, speed, connections)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                }
                return START_NOT_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Closing the app from Recents cancels the active video download and stops the service cleanly.
        onCancelRequested?.invoke()
        releaseLocksAndStop()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocksIfNeeded() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = runCatching {
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KuroLibrary:VideoDownloadLock")?.apply {
                    setReferenceCounted(false)
                    acquire(4L * 60L * 60L * 1000L)
                }
            }.getOrNull()
        }
        if (wifiLock?.isHeld != true) {
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiLock = runCatching {
                wm?.createWifiLock(mode, "KuroLibrary:VideoWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
        }
    }

    private fun releaseLocks() {
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wifiLock = null
        wakeLock = null
    }

    private fun releaseLocksAndStop() {
        releaseLocks()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(KuroDownloadWorker.CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    KuroDownloadWorker.CHANNEL_ID,
                    "Descargas y conversiones Kuro",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Progreso de descargas de vídeos, mangas y novelas en segundo plano"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(
        title: String,
        status: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBps: Long,
        connections: Int
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, VideoDownloadForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = formatNotificationContent(
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speedBytesPerSec = speedBps,
            activeConnections = connections,
            statusText = status
        )
        val hasTotal = totalBytes > 0L
        val pct = if (hasTotal) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0

        return NotificationCompat.Builder(this, KuroDownloadWorker.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(summary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, pct, !hasTotal)
            .setContentIntent(openPi)
            .addAction(0, "Cancelar", cancelPi)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 4455
        const val ACTION_START_OR_UPDATE = "com.example.action.VIDEO_DL_START_UPDATE"
        const val ACTION_CANCEL = "com.example.action.VIDEO_DL_CANCEL"
        const val ACTION_STOP = "com.example.action.VIDEO_DL_STOP"

        private const val EXTRA_TITLE = "title"
        private const val EXTRA_STATUS = "status"
        private const val EXTRA_DOWNLOADED_BYTES = "downloaded_bytes"
        private const val EXTRA_TOTAL_BYTES = "total_bytes"
        private const val EXTRA_SPEED_BPS = "speed_bps"
        private const val EXTRA_CONNECTIONS = "connections"

        @Volatile
        var onCancelRequested: (() -> Unit)? = null

        fun startOrUpdate(
            context: Context,
            title: String,
            status: String,
            downloadedBytes: Long,
            totalBytes: Long,
            speedBps: Long,
            connections: Int
        ) {
            val intent = Intent(context, VideoDownloadForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_STATUS, status)
                putExtra(EXTRA_DOWNLOADED_BYTES, downloadedBytes)
                putExtra(EXTRA_TOTAL_BYTES, totalBytes)
                putExtra(EXTRA_SPEED_BPS, speedBps)
                putExtra(EXTRA_CONNECTIONS, connections)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VideoDownloadForegroundService::class.java)
            runCatching { context.stopService(intent) }
        }

        fun formatBytesShort(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }

        fun formatNotificationContent(
            downloadedBytes: Long,
            totalBytes: Long,
            speedBytesPerSec: Long,
            activeConnections: Int,
            statusText: String = ""
        ): String {
            val parts = mutableListOf<String>()
            if (totalBytes > 0L) {
                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                parts += "$pct% (${formatBytesShort(downloadedBytes)} / ${formatBytesShort(totalBytes)})"
            } else if (downloadedBytes > 0L) {
                parts += formatBytesShort(downloadedBytes)
            } else if (statusText.isNotBlank()) {
                parts += statusText
            }
            val speed = HighSpeedDownloadEngine.formatSpeedLabel(speedBytesPerSec)
            if (speed.isNotBlank() && speedBytesPerSec > 0L) {
                parts += speed
            }
            if (activeConnections > 1) {
                parts += "$activeConnections flujos"
            }
            return parts.joinToString(" · ").ifBlank { "Descargando vídeo en segundo plano…" }
        }
    }
}
