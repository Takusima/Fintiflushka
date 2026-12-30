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
        startForeground(NOTIFICATION_ID, buildNotification())

        val uri = intent?.getStringExtra(EXTRA_TRACK_URI)?.let(Uri::parse)
        if (uri == null) {
            finishPlayback()
            return START_NOT_STICKY
        }

        val isTest = intent.action == ACTION_TEST
        val playAtElapsedMillis = if (isTest) {
            SystemClock.elapsedRealtime()
        } else {
            intent.getLongExtra(EXTRA_PLAY_AT_MILLIS, 0L)
        }
        val midnightAtElapsedMillis = if (isTest) 0L else
            intent.getLongExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, 0L)
        startPlayback(uri, playAtElapsedMillis, midnightAtElapsedMillis)
        return START_NOT_STICKY
    }

    private fun startPlayback(uri: Uri, playAtElapsedMillis: Long, midnightAtElapsedMillis: Long) {
        releasePlayer()
        try {
            val powerManager = getSystemService(PowerManager::class.java)
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fintiflushka:PreloadAndPlay").apply {
                acquire(10 * 60 * 1000L)
            }

            if (midnightAtElapsedMillis > 0L) {
                val clearCountdownDelay = (midnightAtElapsedMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                handler.postDelayed({
                    getSystemService(NotificationManager::class.java).cancel(COUNTDOWN_NOTIFICATION_ID)
                }, clearCountdownDelay)
            }

            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (uri.scheme == "file") {
                    setDataSource(uri.path ?: throw IllegalArgumentException("Пустой путь к аудиофайлу"))
                } else {
                    setDataSource(this@MusicPlaybackService, uri)
                }
                setOnPreparedListener { mediaPlayer ->
                    val delay = (playAtElapsedMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    handler.postDelayed({
                        if (player === mediaPlayer) {
                            try {
                                mediaPlayer.start()
                                getSystemService(NotificationManager::class.java)
                                    .notify(NOTIFICATION_ID, buildNotification("Воспроизведение началось"))
                            } catch (error: Exception) {
                                showPlaybackError("Ошибка старта: " + (error.message ?: error.javaClass.simpleName))
                                finishPlayback()
                            }
                        }
                    }, delay)
                }
                setOnCompletionListener { finishPlayback() }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "Playback error: $what / $extra")
                    showPlaybackError("MediaPlayer: $what / $extra")
                    finishPlayback()
                    true
                }
                prepareAsync()
            }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to play selected audio", error)
            showPlaybackError(error.message ?: error.javaClass.simpleName)
            finishPlayback()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Новогоднее воспроизведение",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Показывает, что новогодний трек воспроизводится"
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
            .setContentTitle("Fintiflushka: не удалось воспроизвести аудио")
            .setContentText(message.take(120))
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(ERROR_NOTIFICATION_ID, notification)
    }

    private fun buildNotification(status: String = "Heaven Pierce Her · подготовка аудио"): Notification {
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
        val builder = Notification.Builder(this, CHANNEL_ID)
        return builder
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
        getSystemService(NotificationManager::class.java).cancel(COUNTDOWN_NOTIFICATION_ID)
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
