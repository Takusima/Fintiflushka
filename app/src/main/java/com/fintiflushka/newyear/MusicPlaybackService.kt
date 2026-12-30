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

        val playAtElapsedMillis = intent.getLongExtra(EXTRA_PLAY_AT_MILLIS, 0L)
        val midnightAtElapsedMillis = intent.getLongExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, 0L)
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
                setDataSource(this@MusicPlaybackService, uri)
                setOnPreparedListener { mediaPlayer ->
                    val delay = (playAtElapsedMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    handler.postDelayed({
                        if (player === mediaPlayer) mediaPlayer.start()
                    }, delay)
                }
                setOnCompletionListener { finishPlayback() }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "Playback error: $what / $extra")
                    finishPlayback()
                    true
                }
                prepareAsync()
            }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to play selected audio", error)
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

    private fun buildNotification(): Notification {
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
            .setContentText("Heaven Pierce Her · воспроизведение")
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
        private const val EXTRA_TRACK_URI = "track_uri"
        private const val EXTRA_PLAY_AT_MILLIS = "play_at_millis"
        private const val EXTRA_MIDNIGHT_ELAPSED_MILLIS = "midnight_elapsed_millis"
        private const val CHANNEL_ID = "new_year_music"
        private const val NOTIFICATION_ID = 333
        private const val COUNTDOWN_NOTIFICATION_ID = 334
        private const val TAG = "FintiflushkaPlayer"
    }
}
