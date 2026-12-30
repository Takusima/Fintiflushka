package com.fintiflushka.newyear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

class MusicAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uriString = intent.getStringExtra(EXTRA_TRACK_URI) ?: return
        val serviceIntent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY
            data = Uri.parse(uriString)
            putExtra(EXTRA_TRACK_URI, uriString)
            putExtra(EXTRA_PLAY_AT_MILLIS, intent.getLongExtra(EXTRA_PLAY_AT_MILLIS, 0L))
            putExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, intent.getLongExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, 0L))
        }
        try {
            context.startForegroundService(serviceIntent)
        } catch (error: Exception) {
            Log.e(TAG, "Could not start playback service", error)
        }
    }

    companion object {
        private const val TAG = "FintiflushkaAlarm"
        private const val EXTRA_TRACK_URI = "track_uri"
        private const val EXTRA_PLAY_AT_MILLIS = "play_at_millis"
        private const val EXTRA_MIDNIGHT_ELAPSED_MILLIS = "midnight_elapsed_millis"
    }
}
