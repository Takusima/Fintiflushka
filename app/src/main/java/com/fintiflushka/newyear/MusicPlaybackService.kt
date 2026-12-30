package com.fintiflushka.newyear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.io.FileInputStream

class MusicPlaybackService : Service() {
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishPlayback()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Запускаю аудиофайл"))

        val uri = intent?.getStringExtra(EXTRA_TRACK_URI)?.let(Uri::parse)
        if (uri == null) {
            showPlaybackError("В таймере не найден путь к аудиофайлу")
            finishPlayback()
            return START_NOT_STICKY
        }

        val isTest = intent.action == ACTION_TEST
        val playAtElapsedMillis = if (isTest) {
            SystemClock.elapsedRealtime()
        } else {
            intent.getLongExtra(EXTRA_PLAY_AT_MILLIS, 0L)
        }
        val targetAtElapsedMillis = if (isTest) 0L else
            intent.getLongExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, 0L)

        startPlayback(uri, playAtElapsedMillis, targetAtElapsedMillis)
        return START_NOT_STICKY
    }

    private fun startPlayback(uri: Uri, playAtElapsedMillis: Long, targetAtElapsedMillis: Long) {
        releasePlayer()
        try {
            val powerManager = getSystemService(PowerManager::class.java)
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fintiflushka:PreloadAndPlay").apply {
                acquire(10 * 60 * 1000L)
            }

            if (targetAtElapsedMillis > 0L) {
                val clearCountdownDelay = (targetAtElapsedMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                handler.postDelayed({
                    getSystemService(NotificationManager::class.java).cancel(COUNTDOWN_NOTIFICATION_ID)
                }, clearCountdownDelay)
            }

            val mediaPlayer = MediaPlayer()
            player = mediaPlayer
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )

            if (uri.scheme == "file") {
                val path = uri.path ?: throw IllegalArgumentException("Пустой путь к аудиофайлу")
                FileInputStream(path).use { input ->
                    mediaPlayer.setDataSource(input.fd)
                }
            } else {
                mediaPlayer.setDataSource(this@MusicPlaybackService, uri)
            }

            mediaPlayer.setOnPreparedListener { preparedPlayer ->
                val delay = (playAtElapsedMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                Log.i(TAG, "Audio prepared; scheduled start delay=" + delay + "ms")
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification("Аудио готово · ожидаю время старта"))
                val startAction = Runnable {
                    if (player === preparedPlayer) {
                        try {
                            preparedPlayer.start()
                            Log.i(TAG, "Scheduled audio playback started")
                            getSystemService(NotificationManager::class.java)
                                .notify(NOTIFICATION_ID, buildNotification("Воспроизведение началось"))
                        } catch (error: Exception) {
                            Log.e(TAG, "MediaPlayer.start failed", error)
                            showPlaybackError("Не удалось начать звук: " + (error.message ?: error.javaClass.simpleName))
                            finishPlayback()
                        }
                    }
                }
                if (delay == 0L) startAction.run() else handler.postDelayed(startAction, delay)
            }

            mediaPlayer.setOnCompletionListener {
                Log.i(TAG, "Audio playback completed")
                finishPlayback()
            }
            mediaPlayer.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "MediaPlayer error: " + what + " / " + extra)
                showPlaybackError("MediaPlayer: " + what + " / " + extra)
                finishPlayback()
                true
            }
            mediaPlayer.prepareAsync()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to prepare selected audio", error)
            showPlaybackError("Не удалось подготовить аудио: " + (error.message ?: error.javaClass.simpleName))
            finishPlayback()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Воспроизведение музыки",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Статус подготовки и воспроизведения аудио"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun showPlaybackError(message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ERROR_CHANNEL_ID,
                "Ошибки воспроизведения",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = Notification.Builder(this, ERROR_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Fintiflushka: ошибка воспроизведения")
            .setContentText(message.take(120))
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(ERROR_NOTIFICATION_ID, notification)
    }

    private fun buildNotification(status: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopService = PendingIntent.getService(
            this,
            2,
            Intent(this, MusicPlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("The World Looks Red")
            .setContentText(status)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Остановить", stopService)
            .build()
    }

    private fun finishPlayback() {
        releasePlayer()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        handler.removeCallbacksAndMessages(null)
        try {
            player?.release()
        } catch (_: IllegalStateException) {
        }
        player = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: RuntimeException) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PLAY = "com.fintiflushka.newyear.PLAY"
        const val ACTION_STOP = "com.fintiflushka.newyear.STOP"
        const val ACTION_TEST = "com.fintiflushka.newyear.TEST_PLAYBACK"
        private const val EXTRA_TRACK_URI = "track_uri"
        private const val EXTRA_PLAY_AT_MILLIS = "play_at_millis"
        private const val EXTRA_MIDNIGHT_ELAPSED_MILLIS = "midnight_elapsed_millis"
        private const val CHANNEL_ID = "new_year_music"
        private const val NOTIFICATION_ID = 333
        private const val COUNTDOWN_NOTIFICATION_ID = 334
        private const val ERROR_CHANNEL_ID = "audio_playback_errors"
        private const val ERROR_NOTIFICATION_ID = 335
        private const val TAG = "FintiflushkaPlayer"
    }
}
