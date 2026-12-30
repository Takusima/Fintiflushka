package com.fintiflushka.newyear

import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.SeekBar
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
    private var trackDurationMillis = 0L
    private var cueMillis = DEFAULT_CUE_MILLIS
    private var targetHour = 0
    private var targetMinute = 0
    private var targetSecond = 0

    private lateinit var trackText: TextView
    private lateinit var statusText: TextView
    private lateinit var cueValueText: TextView
    private lateinit var cueInput: EditText
    private lateinit var cueSeekBar: SeekBar
    private lateinit var targetTimeButton: Button
    private lateinit var planText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16, 13, 22)
        window.navigationBarColor = Color.rgb(16, 13, 22)

        val prefs = getPreferences(MODE_PRIVATE)
        selectedUri = prefs.getString(KEY_TRACK_URI, null)?.let(Uri::parse)
        selectedTrackName = prefs.getString(KEY_TRACK_NAME, null)
        cueMillis = prefs.getLong(KEY_CUE_MILLIS, DEFAULT_CUE_MILLIS)
        targetHour = prefs.getInt(KEY_TARGET_HOUR, 0)
        targetMinute = prefs.getInt(KEY_TARGET_MINUTE, 0)
        targetSecond = prefs.getInt(KEY_TARGET_SECOND, 0)

        buildScreen()
        restoreTrackMetadata()
        updateTrackLabel()
        updateTargetTimeButton()
        updateCueControls()
        refreshPlanPreview()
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
        content.addView(text("Настрой точку в песне и момент, когда она должна прозвучать.", 15, 0xFFB8AFC4.toInt(), false))

        val eventCard = card()
        eventCard.addView(text("ЦЕЛЕВОЙ МОМЕНТ", 11, 0xFFB58CFF.toInt(), true))
        targetTimeButton = actionButton("01.01.2027 · 00:00:00", primary = false) {
            chooseTargetTime()
        }
        eventCard.addView(targetTimeButton, blockParams(top = 8))
        planText = text("", 13, 0xFFB8AFC4.toInt(), false).apply {
            setPadding(0, dp(10), 0, 0)
        }
        eventCard.addView(planText)
        content.addView(eventCard, blockParams(top = 22))

        val trackCard = card()
        trackCard.addView(text("АУДИОФАЙЛ", 11, 0xFFB58CFF.toInt(), true))
        trackText = text("Аудиофайл ещё не выбран", 16, 0xFFF4EFFB.toInt(), true).apply {
            setPadding(0, dp(9), 0, dp(12))
        }
        trackCard.addView(trackText)
        trackCard.addView(actionButton("Выбрать аудиофайл", primary = false) { chooseTrack() })

        trackCard.addView(dividerLine(), blockParams(top = 16))
        trackCard.addView(text("ТОЧКА В ТРЕКЕ", 11, 0xFFB58CFF.toInt(), true).apply {
            setPadding(0, dp(14), 0, 0)
        })
        cueValueText = text("00:03:30.000", 25, 0xFFF4EFFB.toInt(), true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, dp(2))
        }
        trackCard.addView(cueValueText)
        cueSeekBar = SeekBar(this).apply {
            max = 1
            progress = 0
            isEnabled = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        cueMillis = progress.toLong()
                        cueInput.setText(formatCue(cueMillis))
                        updateCueValue()
                        refreshPlanPreview()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    saveCue()
                }
            })
        }
        trackCard.addView(cueSeekBar, blockParams(top = 2))
        trackCard.addView(text("По умолчанию выбрана последняя миллисекунда файла. Перемести ползунок на нужный музыкальный момент или введи его вручную.", 12, 0xFF8F879A.toInt(), false))
        cueInput = EditText(this).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            hint = "мм:сс.мс  например 03:30.250"
            setTextColor(0xFFF4EFFB.toInt())
            setHintTextColor(0xFF8F879A.toInt())
            textSize = 16f
            setPadding(dp(14), dp(4), dp(14), dp(4))
            background = rounded(0xFF342A43.toInt(), dp(12))
        }
        trackCard.addView(cueInput, blockParams(top = 8))
        trackCard.addView(actionButton("Применить точку", primary = false) { applyCueInput() }, blockParams(top = 8))
        trackCard.addView(actionButton("Проверить воспроизведение", primary = false) { testPlayback() }, blockParams(top = 8))
        trackCard.addView(actionButton("Проверить таймер через 10 секунд", primary = false) { testScheduledPlayback() }, blockParams(top = 8))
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
            "Для таймера песня копируется в память приложения. Оставь телефон включённым, не включай для Fintiflushka жёсткое ограничение фоновой работы и проверь громкость. Bluetooth может добавить задержку звука.",
            12, 0xFF8F879A.toInt(), false
        ).apply { setPadding(dp(2), dp(20), dp(2), 0) })

        setContentView(scroll)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(0xFF201A2B.toInt(), dp(18))
    }

    private fun dividerLine(): android.view.View = android.view.View(this).apply {
        setBackgroundColor(0xFF3B304A.toInt())
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(1)
        )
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
        minHeight = dp(52)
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

    @Deprecated("Uses the system document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_TRACK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        selectedTrackName = readTrackName(uri)
        try {
            val file = copyAudioToInternal(uri)
            selectedUri = Uri.fromFile(file)
            getPreferences(MODE_PRIVATE).edit()
                .putString(KEY_TRACK_URI, selectedUri.toString())
                .putString(KEY_TRACK_NAME, selectedTrackName)
                .apply()
            trackDurationMillis = readTrackDuration(file)
            cueMillis = if (trackDurationMillis > 0L) trackDurationMillis else DEFAULT_CUE_MILLIS
            saveCue()
            updateTrackLabel()
            updateCueControls()
            refreshPlanPreview()
            statusText.text = "Файл подготовлен. Нажми «Проверить воспроизведение» перед установкой таймера."
        } catch (error: Exception) {
            statusText.text = "Не удалось скопировать аудио: " + (error.message ?: error.javaClass.simpleName)
            Toast.makeText(this, "Не удалось открыть аудиофайл", Toast.LENGTH_LONG).show()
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
            ?: throw IllegalStateException("Android не открыл поток чтения")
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

    private fun readTrackDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            retriever.release()
        }
    }

    private fun restoreTrackMetadata() {
        val uri = selectedUri ?: return
        val file = uri.path?.let(::File)
        if (uri.scheme != "file" || file == null || !file.isFile || file.length() == 0L) {
            statusText.text = "Сохранённый аудиофайл не найден. Выбери его заново."
            selectedUri = null
            return
        }
        trackDurationMillis = readTrackDuration(file)
        if (trackDurationMillis > 0L) {
            cueMillis = if (getPreferences(MODE_PRIVATE).contains(KEY_CUE_MILLIS)) {
                cueMillis.coerceIn(0L, trackDurationMillis)
            } else {
                trackDurationMillis
            }
            saveCue()
        }
    }

    private fun ensureLocalTrack(): File? {
        val uri = selectedUri ?: return null
        if (uri.scheme == "file") {
            return uri.path?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
        }
        return try {
            val file = copyAudioToInternal(uri)
            selectedUri = Uri.fromFile(file)
            getPreferences(MODE_PRIVATE).edit().putString(KEY_TRACK_URI, selectedUri.toString()).apply()
            file
        } catch (error: Exception) {
            statusText.text = "Нет доступа к аудио: " + (error.message ?: error.javaClass.simpleName)
            null
        }
    }

    private fun updateTrackLabel() {
        trackText.text = if (selectedUri == null) {
            "Аудиофайл ещё не выбран"
        } else {
            val durationText = if (trackDurationMillis > 0L) " · " + formatCue(trackDurationMillis) else ""
            (selectedTrackName ?: "Локальный аудиофайл") + durationText
        }
    }

    private fun updateCueControls() {
        val max = trackDurationMillis.coerceAtLeast(1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        cueSeekBar.max = max
        cueSeekBar.isEnabled = trackDurationMillis > 0L
        cueMillis = cueMillis.coerceAtLeast(0L)
        if (trackDurationMillis > 0L) cueMillis = cueMillis.coerceAtMost(trackDurationMillis)
        cueSeekBar.progress = cueMillis.coerceAtMost(max.toLong()).toInt()
        cueInput.setText(formatCue(cueMillis))
        updateCueValue()
    }

    private fun updateCueValue() {
        cueValueText.text = if (trackDurationMillis > 0L) {
            formatCue(cueMillis) + "  /  " + formatCue(trackDurationMillis)
        } else {
            formatCue(cueMillis)
        }
    }

    private fun applyCueInput() {
        val parsed = parseCue(cueInput.text.toString())
        if (parsed == null) {
            statusText.text = "Введи время как 03:30.250 или 00:03:30.250."
            return
        }
        if (trackDurationMillis > 0L && parsed > trackDurationMillis) {
            statusText.text = "Эта точка дальше конца аудиофайла (" + formatCue(trackDurationMillis) + ")."
            return
        }
        cueMillis = parsed
        cueSeekBar.progress = cueMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        saveCue()
        updateCueValue()
        cueInput.setText(formatCue(cueMillis))
        refreshPlanPreview()
        statusText.text = "Точка в треке установлена: " + formatCue(cueMillis) + "."
    }

    private fun parseCue(value: String): Long? {
        val parts = value.trim().split(":")
        if (parts.size !in 2..3) return null
        val secondsParts = parts.last().split(".", limit = 2)
        val seconds = secondsParts[0].toIntOrNull() ?: return null
        val fractionText = secondsParts.getOrNull(1) ?: "0"
        if (fractionText.isEmpty() || fractionText.length > 3 || !fractionText.all(Char::isDigit)) return null
        val millis = fractionText.padEnd(3, '0').toIntOrNull() ?: return null
        if (seconds !in 0..59) return null

        val minutes = parts[parts.size - 2].toIntOrNull() ?: return null
        val hours = if (parts.size == 3) parts[0].toIntOrNull() ?: return null else 0
        if (minutes !in 0..59 || hours < 0) return null
        return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + millis
    }

    private fun formatCue(value: Long): String {
        val total = value.coerceAtLeast(0L)
        val hours = total / 3_600_000L
        val minutes = (total / 60_000L) % 60L
        val seconds = (total / 1_000L) % 60L
        val millis = total % 1_000L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
        } else {
            String.format(Locale.US, "%02d:%02d.%03d", total / 60_000L, seconds, millis)
        }
    }

    private fun saveCue() {
        getPreferences(MODE_PRIVATE).edit().putLong(KEY_CUE_MILLIS, cueMillis).apply()
    }

    private fun chooseTargetTime() {
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        val pickers = listOf(
            NumberPicker(this).apply {
                minValue = 0
                maxValue = 23
                value = targetHour
                setFormatter { String.format(Locale.US, "%02d", it) }
                wrapSelectorWheel = true
                contentDescription = "Часы"
            },
            NumberPicker(this).apply {
                minValue = 0
                maxValue = 59
                value = targetMinute
                setFormatter { String.format(Locale.US, "%02d", it) }
                wrapSelectorWheel = true
                contentDescription = "Минуты"
            },
            NumberPicker(this).apply {
                minValue = 0
                maxValue = 59
                value = targetSecond
                setFormatter { String.format(Locale.US, "%02d", it) }
                wrapSelectorWheel = true
                contentDescription = "Секунды"
            }
        )
        val labels = listOf("ЧАСЫ", "МИНУТЫ", "СЕКУНДЫ")
        pickers.forEachIndexed { index, picker ->
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            column.addView(text(labels[index], 10, 0xFF8F879A.toInt(), true))
            column.addView(picker, LinearLayout.LayoutParams(
                dp(84),
                dp(132)
            ))
            fields.addView(column, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        AlertDialog.Builder(this)
            .setTitle("Целевое время · 01.01.2027")
            .setView(fields)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Применить") { _, _ ->
                targetHour = pickers[0].value
                targetMinute = pickers[1].value
                targetSecond = pickers[2].value
                getPreferences(MODE_PRIVATE).edit()
                    .putInt(KEY_TARGET_HOUR, targetHour)
                    .putInt(KEY_TARGET_MINUTE, targetMinute)
                    .putInt(KEY_TARGET_SECOND, targetSecond)
                    .apply()
                updateTargetTimeButton()
                refreshPlanPreview()
            }
            .show()
    }

    private fun targetCalendar(): Calendar = Calendar.getInstance().apply {
        set(2027, Calendar.JANUARY, 1, targetHour, targetMinute, targetSecond)
        set(Calendar.MILLISECOND, 0)
    }

    private fun updateTargetTimeButton() {
        targetTimeButton.text = String.format(
            Locale.getDefault(),
            "01.01.2027 · %02d:%02d:%02d  (изменить)",
            targetHour,
            targetMinute,
            targetSecond
        )
    }

    private fun refreshPlanPreview() {
        val targetMillis = targetCalendar().timeInMillis
        val playAtMillis = targetMillis - cueMillis
        val clockFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
        planText.text = "Точка в песне: " + formatCue(cueMillis) +
            "\nНачало воспроизведения: " + clockFormat.format(java.util.Date(playAtMillis))
    }

    private fun testPlayback() {
        val file = ensureLocalTrack()
        if (file == null) {
            Toast.makeText(this, "Сначала выбери аудиофайл", Toast.LENGTH_LONG).show()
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

    private fun testScheduledPlayback() {
        val file = ensureLocalTrack()
        if (file == null) {
            Toast.makeText(this, "Сначала выбери аудиофайл", Toast.LENGTH_LONG).show()
            return
        }

        val alarmManager = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            statusText.text = "Для проверки таймера разреши точные будильники Android."
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            })
            return
        }

        val now = SystemClock.elapsedRealtime()
        val serviceIntent = Intent(this, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY
            data = Uri.parse(TEST_PENDING_INTENT_URI)
            putExtra(EXTRA_TRACK_URI, Uri.fromFile(file).toString())
            putExtra(EXTRA_PLAY_AT_MILLIS, now + TEST_PLAY_DELAY_MILLIS)
            putExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, 0L)
        }
        val pending = PendingIntent.getForegroundService(
            this,
            TEST_ALARM_REQUEST_CODE,
            serviceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                now + TEST_PREPARE_DELAY_MILLIS,
                pending
            )
            statusText.text = "Проверка таймера поставлена. Подготовка начнётся сейчас, звук должен стартовать примерно через 10 секунд."
        } catch (error: SecurityException) {
            statusText.text = "Android отклонил проверку таймера: " + (error.message ?: "нет разрешения")
        }
    }

    private fun scheduleAlarm() {
        val file = ensureLocalTrack()
        if (file == null) {
            Toast.makeText(this, "Сначала выбери аудиофайл", Toast.LENGTH_LONG).show()
            return
        }
        val duration = readTrackDuration(file)
        if (duration > 0L) trackDurationMillis = duration
        if (trackDurationMillis > 0L && cueMillis > trackDurationMillis) {
            statusText.text = "Точка в треке позже конца файла. Передвинь ползунок."
            return
        }

        val alarmManager = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            statusText.text = "Разреши точные будильники в настройках Android и вернись сюда."
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            })
            return
        }

        val targetAt = targetCalendar().timeInMillis
        val playAt = targetAt - cueMillis
        val nowWall = System.currentTimeMillis()
        if (playAt <= nowWall) {
            val fmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault())
            statusText.text = "Расчётное начало " + fmt.format(java.util.Date(playAt)) + " уже прошло."
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val playAtElapsed = nowElapsed + (playAt - nowWall)
        val targetAtElapsed = nowElapsed + (targetAt - nowWall)
        val prepareAt = (playAt - PREPARE_LEAD_MILLIS).coerceAtLeast(nowWall + 500L)
        val prepareAtElapsed = nowElapsed + (prepareAt - nowWall)

        val serviceIntent = Intent(this, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY
            data = Uri.parse(SCHEDULED_PENDING_INTENT_URI)
            putExtra(EXTRA_TRACK_URI, Uri.fromFile(file).toString())
            putExtra(EXTRA_PLAY_AT_MILLIS, playAtElapsed)
            putExtra(EXTRA_MIDNIGHT_ELAPSED_MILLIS, targetAtElapsed)
        }
        val pending = PendingIntent.getForegroundService(
            this,
            ALARM_REQUEST_CODE,
            serviceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                prepareAtElapsed,
                pending
            )
            showCountdownNotification(targetAt)
            val formatter = SimpleDateFormat("dd.MM.yyyy 'в' HH:mm:ss", Locale.getDefault())
            statusText.text = "Таймер установлен.\nПодготовка плеера: " + formatter.format(java.util.Date(prepareAt)) +
                "\nСтарт файла: " + formatter.format(java.util.Date(playAt)) +
                "\nЦелевой момент: " + formatter.format(java.util.Date(targetAt)) +
                "\nВ треке: " + formatCue(cueMillis) + "."
            Toast.makeText(this, "Таймер установлен", Toast.LENGTH_LONG).show()
        } catch (error: SecurityException) {
            statusText.text = "Android отклонил точный таймер: " + (error.message ?: "нет разрешения")
        }
    }

    private fun showCountdownNotification(targetMillis: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            statusText.text = "Таймер установлен, но для отсчёта разреши уведомления Fintiflushka."
            return
        }

        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                COUNTDOWN_CHANNEL_ID,
                "Обратный отсчёт",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Время до выбранного момента в аудиотреке"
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
            .setContentTitle("До выбранного момента")
            .setContentText("The World Looks Red · точка " + formatCue(cueMillis))
            .setWhen(targetMillis)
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
        val intent = Intent(this, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY
            data = Uri.parse(SCHEDULED_PENDING_INTENT_URI)
        }
        val pending = PendingIntent.getForegroundService(
            this,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            getSystemService(AlarmManager::class.java).cancel(pending)
            pending.cancel()
        }

        val oldReceiverIntent = Intent(this, MusicAlarmReceiver::class.java).apply {
            action = ACTION_PLAY_AT_MIDNIGHT_CUE
        }
        val oldPending = PendingIntent.getBroadcast(
            this,
            ALARM_REQUEST_CODE,
            oldReceiverIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (oldPending != null) {
            getSystemService(AlarmManager::class.java).cancel(oldPending)
            oldPending.cancel()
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
        private const val KEY_CUE_MILLIS = "selected_cue_millis"
        private const val KEY_TARGET_HOUR = "target_hour"
        private const val KEY_TARGET_MINUTE = "target_minute"
        private const val KEY_TARGET_SECOND = "target_second"
        private const val ALARM_REQUEST_CODE = 2027
        private const val TEST_ALARM_REQUEST_CODE = 2028
        private const val TEST_PLAY_DELAY_MILLIS = 10_000L
        private const val TEST_PREPARE_DELAY_MILLIS = 500L
        private const val TEST_PENDING_INTENT_URI = "fintiflushka://scheduled-test"
        private const val DEFAULT_CUE_MILLIS = 210_000L
        private const val PREPARE_LEAD_MILLIS = 30_000L
        private const val EXTRA_TRACK_URI = "track_uri"
        private const val EXTRA_PLAY_AT_MILLIS = "play_at_millis"
        private const val EXTRA_MIDNIGHT_ELAPSED_MILLIS = "midnight_elapsed_millis"
        private const val COUNTDOWN_CHANNEL_ID = "new_year_countdown"
        private const val COUNTDOWN_NOTIFICATION_ID = 334
        private const val SCHEDULED_PENDING_INTENT_URI = "fintiflushka://scheduled-playback"
        private const val ACTION_PLAY_AT_MIDNIGHT_CUE = "com.fintiflushka.newyear.PLAY_TRACK"
    }
}
