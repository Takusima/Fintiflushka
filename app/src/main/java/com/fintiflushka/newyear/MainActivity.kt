package com.fintiflushka.newyear

import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {
    private var selectedUri: Uri? = null
    private var selectedTrackName: String? = null
    private lateinit var trackText: TextView
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16, 13, 22)
        window.navigationBarColor = Color.rgb(16, 13, 22)

        selectedUri = getPreferences(MODE_PRIVATE).getString(KEY_TRACK_URI, null)?.let(Uri::parse)
        selectedTrackName = getPreferences(MODE_PRIVATE).getString(KEY_TRACK_NAME, null)
        buildScreen()
        updateTrackLabel()
        requestNotificationPermission()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(16, 13, 22))
            clipToPadding = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(28))
        }
        scroll.addView(content)

        content.addView(text("FINTIFLUSHKA  /  SPECIAL", 12, 0xFFB58CFF.toInt(), true).apply {
            letterSpacing = 0.12f
        })
        content.addView(text("Midnight\nSync", 38, 0xFFF4EFFB.toInt(), true).apply {
            setPadding(0, dp(12), 0, dp(8))
        })
        content.addView(text("Один трек. Один момент. Ровно в полночь.", 15, 0xFFB8AFC4.toInt(), false))

        val eventCard = card()
        eventCard.addView(text("НОВОГОДНЯЯ НОЧЬ", 11, 0xFFB58CFF.toInt(), true))
        eventCard.addView(text("01 января 2027 · 00:00:00", 21, 0xFFF4EFFB.toInt(), true).apply {
            setPadding(0, dp(9), 0, dp(5))
        })
        eventCard.addView(text("Точка в треке: 03:30  •  Старт: 23:56:30", 13, 0xFFB8AFC4.toInt(), false))
        content.addView(eventCard, blockParams(top = 22))

        val trackCard = card()
        trackCard.addView(text("ТРЕК", 11, 0xFFB58CFF.toInt(), true))
        trackText = text("Аудиофайл ещё не выбран", 16, 0xFFF4EFFB.toInt(), true).apply {
            setPadding(0, dp(9), 0, dp(14))
        }
        trackCard.addView(trackText)
        trackCard.addView(actionButton("Выбрать аудиофайл", primary = false) { chooseTrack() })
        trackCard.addView(actionButton("Проверить воспроизведение", primary = false) { testPlayback() }, blockParams(top = 8))
        content.addView(trackCard, blockParams(top = 14))

        content.addView(actionButton("Установить таймер", primary = true) { scheduleAlarm() }, blockParams(top = 18))
        content.addView(actionButton("Отменить таймер", primary = false) { cancelAlarm() }, blockParams(top = 10))

        val statusCard = card()
        statusCard.addView(text("СОСТОЯНИЕ", 11, 0xFFB58CFF.toInt(), true))
        statusText = text("Таймер ещё не установлен", 14, 0xFFF4EFFB.toInt(), false).apply {
            setPadding(0, dp(9), 0, 0)
        }
        statusCard.addView(statusText)
        content.addView(statusCard, blockParams(top = 18))

        content.addView(text(
            "Важно: выбери именно скачанный аудиофайл песни. Стриминговыми плейлистами Spotify / YouTube Music приложение не управляет. Для надёжности оставь телефон включённым, проверь громкость и не используй Bluetooth.",
            12, 0xFF8F879A.toInt(), false
        ).apply { setPadding(dp(2), dp(20), dp(2), 0) })

        setContentView(scroll)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(0xFF201A2B.toInt(), dp(18))
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean): TextView = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = true
    }

    private fun actionButton(title: String, primary: Boolean, action: () -> Unit): Button = Button(this).apply {
        text = title
        isAllCaps = false
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (primary) 0xFF17111F.toInt() else 0xFFF4EFFB.toInt())
        background = rounded(if (primary) 0xFFB58CFF.toInt() else 0xFF342A43.toInt(), dp(14))
        minHeight = dp(54)
        minWidth = 0
        stateListAnimator = null
        setPadding(dp(14), dp(8), dp(14), dp(8))
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun blockParams(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun chooseTrack() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(picker, REQUEST_PICK_TRACK)
    }

    @Deprecated("Uses the system document picker for a persistable audio URI")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_TRACK && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                Toast.makeText(this, "Не удалось сохранить доступ к файлу", Toast.LENGTH_LONG).show()
                return
            }
            selectedTrackName = readTrackName(uri)
            try {
                val localFile = copyAudioToInternal(uri)
                selectedUri = Uri.fromFile(localFile)
                getPreferences(MODE_PRIVATE).edit()
                    .putString(KEY_TRACK_URI, selectedUri.toString())
                    .putString(KEY_TRACK_NAME, selectedTrackName)
                    .apply()
                updateTrackLabel()
                statusText.text = "Файл скопирован во внутреннюю память приложения. Нажми «Проверить воспроизведение»."
            } catch (error: Exception) {
                statusText.text = "Не удалось прочитать файл: " + (error.message ?: error.javaClass.simpleName)
                Toast.makeText(this, "Не удалось открыть аудиофайл", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun readTrackName(uri: Uri): String {
        val fromProvider = contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        return fromProvider ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Аудиофайл"
    }

    private fun copyAudioToInternal(uri: Uri): File {
        val temporary = File(filesDir, "selected_track.tmp")
        val destination = File(filesDir, "selected_track.audio")
        val input = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Поставщик файлов не открыл поток чтения")
        input.use { source ->
            FileOutputStream(temporary).use { target -> source.copyTo(target) }
        }
        if (!temporary.exists() || temporary.length() == 0L) {
            temporary.delete()
            throw IllegalStateException("Файл пустой или недоступен")
        }
        if (destination.exists() && !destination.delete()) {
            temporary.delete()
            throw IllegalStateException("Не удалось заменить предыдущий аудиофайл")
        }
        if (!temporary.renameTo(destination)) {
            temporary.copyTo(destination, overwrite = true)
            temporary.delete()
        }
        return destination
    }

    private fun ensureLocalTrack(): File? {
        val uri = selectedUri ?: return null
        if (uri.scheme == "file") {
            return uri.path?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
        }
        return try {
            val file = copyAudioToInternal(uri)
            selectedUri = Uri.fromFile(file)
            getPreferences(MODE_PRIVATE).edit()
                .putString(KEY_TRACK_URI, selectedUri.toString())
                .apply()
            file
        } catch (error: Exception) {
            statusText.text = "Нет доступа к аудио: " + (error.message ?: error.javaClass.simpleName)
            null
        }
    }

    private fun updateTrackLabel() {
        val uri = selectedUri
        trackText.text = if (uri == null) {
            "Аудиофайл ещё не выбран"
        } else {
            selectedTrackName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Локальный аудиофайл"
        }
    }

    private fun testPlayback() {
        val file = ensureLocalTrack()
        if (file == null) {
            Toast.makeText(this, "Сначала выбери доступный аудиофайл", Toast.LENGTH_LONG).show()
            return
        }
        val testIntent = Intent(this, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_TEST
            putExtra(EXTRA_TRACK_URI, Uri.fromFile(file).toString())
            putExtra(EXTRA_PLAY_AT_MILLIS, SystemClock.elapsedRealtime())
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(testIntent)
            else startService(testIntent)
            statusText.text = "Тест запущен. Проверь звук и уведомление Fintiflushka."
        } catch (error: Exception) {
            statusText.text = "Не удалось запустить плеер: " + (error.message ?: error.javaClass.simpleName)
        }
    }

    private fun scheduleAlarm() {
        val file = ensureLocalTrack()
        if (file == null) {
            Toast.makeText(this, "Сначала выбери доступный аудиофайл", Toast.LENGTH_LONG).show()
            return
        }
        val uri = Uri.fromFile(file)

        val alarmManager = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            statusText.text = "Разреши приложению точные будильники в настройках, вернись сюда и нажми кнопку ещё раз."
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            })
            return
        }

        val midnight = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val playAt = midnight.timeInMillis - TRACK_CUE_MILLIS
        val nowWall = System.currentTimeMillis()
        if (playAt <= nowWall) {
            statusText.text = "Время запуска 31.12.2026 уже прошло на этом устройстве."
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val playAtElapsed = nowElapsed + (playAt - nowWall)
        val midnightAtElapsed = nowElapsed + (midnight.timeInMillis - nowWall)
        val prepareAt = playAt - PREPARE_LEAD_MILLIS

        val alarmIntent = Intent(this, MusicAlarmReceiver::class.java).apply {
            action = ACTION_PLAY_AT_MIDNIGHT_CUE
            putExtra(EXTRA_TRACK_URI, uri.toString())
            putExtra(EXTRA_PLAY_AT_MILLIS, playAtElapsed)
            putExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, midnightAtElapsed)
        }
        val pending = PendingIntent.getBroadcast(
            this,
            ALARM_REQUEST_CODE,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // RTC_WAKEUP is retained for the alarm trigger; the service uses elapsed realtime
        // for the actual MediaPlayer start after it has loaded the local audio file.
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prepareAt, pending)
        showCountdownNotification(midnightAtElapsed)

        val formatter = SimpleDateFormat("dd.MM.yyyy 'в' HH:mm:ss z", Locale.getDefault())
        statusText.text = "Установлено. Подготовка: " + formatter.format(prepareAt) +
            "\nСтарт музыки: " + formatter.format(playAt) +
            "\nОтсчёт до 00:00 отображается в уведомлении."
        Toast.makeText(this, "Таймер установлен", Toast.LENGTH_LONG).show()
    }

    private fun showCountdownNotification(midnightElapsedMillis: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            statusText.text = "Таймер установлен, но для отображения обратного отсчёта разреши уведомления Fintiflushka."
            return
        }

        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                COUNTDOWN_CHANNEL_ID,
                "Обратный отсчёт до полуночи",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Показывает время до музыкального момента в полночь"
            }
            manager.createNotificationChannel(channel)
        }

        val openApp = PendingIntent.getActivity(
            this,
            3,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, COUNTDOWN_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("До новогоднего момента")
            .setContentText("The World Looks Red · точка 03:30")
            .setWhen(midnightElapsedMillis)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .setCategory(Notification.CATEGORY_ALARM)
            .setColor(0xFFB58CFF.toInt())
            .build()

        manager.notify(COUNTDOWN_NOTIFICATION_ID, notification)
    }

    private fun cancelAlarm() {
        val alarmIntent = Intent(this, MusicAlarmReceiver::class.java).apply {
            action = ACTION_PLAY_AT_MIDNIGHT_CUE
        }
        val pending = PendingIntent.getBroadcast(
            this,
            ALARM_REQUEST_CODE,
            alarmIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            getSystemService(AlarmManager::class.java).cancel(pending)
            pending.cancel()
        }
        getSystemService(NotificationManager::class.java).cancel(COUNTDOWN_NOTIFICATION_ID)
        statusText.text = "Таймер отменён"
        Toast.makeText(this, "Таймер отменён", Toast.LENGTH_SHORT).show()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    companion object {
        private const val REQUEST_PICK_TRACK = 100
        private const val REQUEST_NOTIFICATIONS = 101
        private const val KEY_TRACK_URI = "selected_track_uri"
        private const val KEY_TRACK_NAME = "selected_track_name"
        private const val ALARM_REQUEST_CODE = 2027
        private const val TRACK_CUE_MILLIS = 210_000L
        private const val PREPARE_LEAD_MILLIS = 30_000L
        private const val ACTION_PLAY_AT_MIDNIGHT_CUE = "com.fintiflushka.newyear.PLAY_TRACK"
        private const val EXTRA_TRACK_URI = "track_uri"
        private const val EXTRA_PLAY_AT_MILLIS = "play_at_millis"
        private const val EXTRA_MIDNIGHT_ELAPSED_MILLIS = "midnight_elapsed_millis"
        private const val COUNTDOWN_CHANNEL_ID = "new_year_countdown"
        private const val COUNTDOWN_NOTIFICATION_ID = 334
    }
}
