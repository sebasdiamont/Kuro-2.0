package com.example.data.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Foreground playback service ensuring TTS audiobook narration continues reliably in background
 * and lockscreen with interactive media notification controls.
 */
class AudiobookPlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "kuro_audiobook_playback"
        const val NOTIF_ID = 7742
        const val ACTION_START_OR_UPDATE = "com.example.kuro.AUDIOBOOK_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.kuro.AUDIOBOOK_PLAY_PAUSE"
        const val ACTION_PREV = "com.example.kuro.AUDIOBOOK_PREV"
        const val ACTION_NEXT = "com.example.kuro.AUDIOBOOK_NEXT"
        const val ACTION_STOP = "com.example.kuro.AUDIOBOOK_STOP"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_IS_PLAYING = "extra_playing"

        fun updateNotification(context: Context, title: String, subtitle: String, isPlaying: Boolean) {
            val intent = Intent(context, AudiobookPlaybackService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun stopService(context: Context) {
            runCatching {
                context.stopService(Intent(context, AudiobookPlaybackService::class.java))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> AudiobookTtsController.getInstance(applicationContext).togglePlayPause()
            ACTION_PREV -> AudiobookTtsController.getInstance(applicationContext).previousParagraph()
            ACTION_NEXT -> AudiobookTtsController.getInstance(applicationContext).nextParagraph()
            ACTION_STOP -> {
                AudiobookTtsController.getInstance(applicationContext).stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Kuro Audiolibro"
                val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "Narración activa"
                val playing = intent?.getBooleanExtra(EXTRA_IS_PLAYING, true) ?: true
                val notif = buildNotification(title, subtitle, playing)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTIF_ID, notif)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String, subtitle: String, isPlaying: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun servicePi(action: String, code: Int): PendingIntent {
            val i = Intent(this, AudiobookPlaybackService::class.java).apply { this.action = action }
            return PendingIntent.getService(
                this, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val playLabel = if (isPlaying) "Pausar" else "Reanudar"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentPi)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Anterior", servicePi(ACTION_PREV, 1))
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                playLabel,
                servicePi(ACTION_PLAY_PAUSE, 2)
            )
            .addAction(android.R.drawable.ic_media_next, "Siguiente", servicePi(ACTION_NEXT, 3))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", servicePi(ACTION_STOP, 4))
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Audiolibros Kuro",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controles de narración y audiolibros en segundo plano"
            }
            mgr.createNotificationChannel(ch)
        }
    }
}
