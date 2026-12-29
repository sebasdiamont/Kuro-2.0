package com.example.data.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * Dedicated Foreground MediaPlayback Service for Kuro Music playback,
 * backed by Media3 [MediaSession] for lockscreen, notification seekbar,
 * and Bluetooth/headset transport controls.
 */
@OptIn(UnstableApi::class)
class MusicPlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "kuro_music_playback"
        const val NOTIF_ID = 7788
        const val ACTION_UPDATE = "com.example.kuro.MUSIC_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.kuro.MUSIC_PLAY_PAUSE"
        const val ACTION_PREV = "com.example.kuro.MUSIC_PREV"
        const val ACTION_NEXT = "com.example.kuro.MUSIC_NEXT"
        const val ACTION_STOP = "com.example.kuro.MUSIC_STOP"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ARTIST = "extra_artist"
        private const val EXTRA_ALBUM = "extra_album"
        private const val EXTRA_ARTWORK = "extra_artwork"
        private const val EXTRA_IS_PLAYING = "extra_is_playing"

        fun updateNotification(
            context: Context,
            title: String,
            artist: String,
            album: String = "",
            artworkUri: String = "",
            isPlaying: Boolean
        ) {
            val intent = Intent(context, MusicPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_ARTWORK, artworkUri)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stopService(context: Context) {
            runCatching {
                context.stopService(Intent(context, MusicPlaybackService::class.java))
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var artworkLoadJob: Job? = null
    private var cachedArtworkKey: String? = null
    private var cachedArtworkBitmap: Bitmap? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        ensureMediaSession()
    }

    override fun onDestroy() {
        artworkLoadJob?.cancel()
        serviceScope.cancel()
        runCatching { mediaSession?.release() }
        mediaSession = null
        super.onDestroy()
    }

    private fun ensureMediaSession(): MediaSession? {
        mediaSession?.let { return it }
        return runCatching {
            val controller = MusicPlayerController.getInstance(applicationContext)
            val exo = controller.getExoPlayerInstance()
            val sessionPlayer = object : ForwardingPlayer(exo) {
                override fun getAvailableCommands(): Player.Commands {
                    return super.getAvailableCommands().buildUpon()
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build()
                }

                override fun isCommandAvailable(command: Int): Boolean {
                    return when (command) {
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                        else -> super.isCommandAvailable(command)
                    }
                }

                override fun seekToNext() {
                    controller.playNext()
                }

                override fun seekToNextMediaItem() {
                    controller.playNext()
                }

                override fun seekToPrevious() {
                    controller.playPrevious()
                }

                override fun seekToPreviousMediaItem() {
                    controller.playPrevious()
                }

                override fun play() {
                    if (!controller.state.value.isPlaying) {
                        controller.togglePlayPause()
                    } else {
                        super.play()
                    }
                }

                override fun pause() {
                    if (controller.state.value.isPlaying) {
                        controller.togglePlayPause()
                    } else {
                        super.pause()
                    }
                }

                override fun seekTo(positionMs: Long) {
                    controller.seekTo(positionMs)
                }
            }

            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPi = PendingIntent.getActivity(
                this,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            MediaSession.Builder(this, sessionPlayer)
                .setId("kuro_music_session")
                .setSessionActivity(contentPi)
                .build()
                .also { mediaSession = it }
        }.getOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> MusicPlayerController.getInstance(applicationContext).togglePlayPause()
            ACTION_PREV -> MusicPlayerController.getInstance(applicationContext).playPrevious()
            ACTION_NEXT -> MusicPlayerController.getInstance(applicationContext).playNext()
            ACTION_STOP -> {
                MusicPlayerController.getInstance(applicationContext).stopPlayback()
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    } else {
                        @Suppress("DEPRECATION")
                        stopForeground(true)
                    }
                }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val controllerState = MusicPlayerController.getInstance(applicationContext).state.value
                val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
                    .ifBlank { controllerState.currentTrack?.title ?: "Kuro Music" }
                val artist = intent?.getStringExtra(EXTRA_ARTIST).orEmpty()
                    .ifBlank { controllerState.currentTrack?.artist ?: "Reproduciendo" }
                val album = intent?.getStringExtra(EXTRA_ALBUM).orEmpty()
                    .ifBlank { controllerState.currentTrack?.album.orEmpty() }
                val artwork = intent?.getStringExtra(EXTRA_ARTWORK).orEmpty()
                    .ifBlank {
                        controllerState.currentTrack?.coverPath?.takeIf { it.isNotBlank() }
                            ?: controllerState.currentTrack?.thumbnailUrl.orEmpty()
                    }
                val playing = intent?.getBooleanExtra(EXTRA_IS_PLAYING, controllerState.isPlaying)
                    ?: controllerState.isPlaying

                val immediateBitmap = if (artwork.isNotBlank() && artwork == cachedArtworkKey) {
                    cachedArtworkBitmap
                } else {
                    null
                }
                val notif = buildNotification(title, artist, album, playing, immediateBitmap)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    } else {
                        startForeground(NOTIF_ID, notif)
                    }
                }

                if (artwork.isNotBlank() && artwork != cachedArtworkKey) {
                    loadArtworkAsync(artwork, title, artist, album)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun loadArtworkAsync(artworkKey: String, title: String, artist: String, album: String) {
        artworkLoadJob?.cancel()
        artworkLoadJob = serviceScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = if (artworkKey.startsWith("http", ignoreCase = true)) {
                        val req = Request.Builder().url(artworkKey).get().build()
                        MusicStreamRegistry.sharedStreamClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use null
                            val bytes = resp.body?.bytes() ?: return@use null
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                    } else {
                        val file = File(artworkKey)
                        if (file.exists() && file.length() > 0L) {
                            BitmapFactory.decodeFile(file.absolutePath)
                        } else {
                            null
                        }
                    } ?: return@runCatching null

                    val maxDim = 512
                    if (raw.width > maxDim || raw.height > maxDim) {
                        val scale = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
                        val w = (raw.width * scale).toInt().coerceAtLeast(1)
                        val h = (raw.height * scale).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(raw, w, h, true).also {
                            if (it !== raw) raw.recycle()
                        }
                    } else {
                        raw
                    }
                }.getOrNull()
            }
            if (bmp != null) {
                cachedArtworkKey = artworkKey
                cachedArtworkBitmap = bmp
                val latestState = MusicPlayerController.getInstance(applicationContext).state.value
                val latestNotif = buildNotification(
                    title = latestState.currentTrack?.title ?: title,
                    artist = latestState.currentTrack?.artist ?: artist,
                    album = latestState.currentTrack?.album ?: album,
                    isPlaying = latestState.isPlaying,
                    artworkBitmap = bmp
                )
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID, latestNotif)
                }
            }
        }
    }

    private fun buildNotification(
        title: String,
        artist: String,
        album: String,
        isPlaying: Boolean,
        artworkBitmap: Bitmap?
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun actionPi(action: String, code: Int): PendingIntent {
            val i = Intent(this, MusicPlaybackService::class.java).apply { this.action = action }
            return PendingIntent.getService(
                this,
                code,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val playLabel = if (isPlaying) "Pausar" else "Reproducir"
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(artist)
            .apply {
                if (album.isNotBlank() && !album.equals("Sencillos", ignoreCase = true)) {
                    setSubText(album)
                }
                if (artworkBitmap != null) {
                    setLargeIcon(artworkBitmap)
                }
            }
            .setContentIntent(contentPi)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Anterior", actionPi(ACTION_PREV, 1))
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                playLabel,
                actionPi(ACTION_PLAY_PAUSE, 2)
            )
            .addAction(android.R.drawable.ic_media_next, "Siguiente", actionPi(ACTION_NEXT, 3))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", actionPi(ACTION_STOP, 4))

        val session = ensureMediaSession()
        if (session != null) {
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        return builder.build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Kuro Music",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controles de reproducción de Kuro Music en segundo plano"
                setShowBadge(false)
            }
            mgr.createNotificationChannel(ch)
        }
    }
}
