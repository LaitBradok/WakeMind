package com.wakemind.alarm

import android.Manifest
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.wakemind.alarm.alarm.AlarmScheduler
import com.wakemind.alarm.alarm.AlarmService
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.databinding.ActivityMainBinding
import com.wakemind.alarm.sleep.SleepCalculator
import com.wakemind.alarm.sleep.SleepPlanner
import com.wakemind.alarm.sleep.SleepTracker
import com.wakemind.alarm.sleep.SleepTrackingService
import com.wakemind.alarm.ui.TimePickerBottomSheet
import com.wakemind.alarm.utils.TimeUtils
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlin.math.roundToInt
import kotlin.system.exitProcess

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AppPreferences
    private var updating = false
    private var alarmLaunchWarningShown = false
    private var trackerStartWarningShown = false

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (::binding.isInitialized) {
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        installCrashHandler()
        prefs = AppPreferences(this)
        resetStuckAlarmFlagIfNeeded()

        // Диалог показывается до загрузки основной разметки. Благодаря этому
        // сохранённый стек-трейс доступен даже после краша внутри inflate().
        val lastCrash = readLastCrash()
        if (!lastCrash.isNullOrEmpty()) {
            showCrashDialog(lastCrash)
            return
        }

        initializeMainScreen()
    }

    private fun initializeMainScreen() {
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.switchAlarm.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            onAlarmToggled(checked)
        }

        binding.btnSetTime.setOnClickListener {
            showTimePicker()
        }

        binding.tvAlarmTime.setOnClickListener {
            showTimePicker()
        }

        supportFragmentManager.setFragmentResultListener(
            TimePickerBottomSheet.REQUEST_KEY,
            this
        ) { _, result ->
            onAlarmTimeChosen(
                result.getInt(
                    TimePickerBottomSheet.KEY_HOUR,
                    prefs.alarmHour
                ),
                result.getInt(
                    TimePickerBottomSheet.KEY_MINUTE,
                    prefs.alarmMinute
                )
            )
        }

        binding.switchTracker.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            onTrackerToggled(checked)
        }

        binding.btnSaveAge.setOnClickListener {
            saveAge()
        }

        binding.btnPermissions.setOnClickListener {
            requestNextPermission()
        }

        binding.root.post {
            if (!isFinishing && !isDestroyed) {
                requestInitialPermissionsIfNeeded()
            }
        }
    }

    override fun onResume() {
        super.onResume()

        // В режиме показа отчёта о краше главный экран намеренно не создан.
        if (!::binding.isInitialized || !::prefs.isInitialized) return

        if (prefs.alarmRinging) {
            openAlarmScreenSafely()
        }

        if (prefs.alarmEnabled) {
            runCatching {
                AlarmScheduler.schedule(this)
            }
        }

        if (prefs.trackerEnabled) {
            startSleepTrackerSafely(notifyAboutError = true)
        }

        refresh()
    }

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return

        synchronized(crashHandlerLock) {
            if (crashHandlerInstalled) return

            val app = applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

            val installed = runCatching {
                Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                    runCatching {
                        val report = buildCrashReport(app, thread, throwable)

                        // commit() используется намеренно: процесс сейчас будет
                        // завершён, и отложенная запись apply() могла бы потеряться.
                        app.getSharedPreferences(
                            DIAGNOSTICS_PREFS,
                            Context.MODE_PRIVATE
                        ).edit()
                            .putString(KEY_LAST_CRASH, report)
                            .commit()
                    }

                    if (previousHandler != null) {
                        previousHandler.uncaughtException(thread, throwable)
                    } else {
                        Process.killProcess(Process.myPid())
                        exitProcess(10)
                    }
                }
            }.isSuccess

            crashHandlerInstalled = installed
        }
    }

    private fun readLastCrash(): String? {
        return runCatching {
            getSharedPreferences(
                DIAGNOSTICS_PREFS,
                Context.MODE_PRIVATE
            ).getString(KEY_LAST_CRASH, null)
        }.getOrNull()
    }

    private fun clearLastCrash(): Boolean {
        return runCatching {
            getSharedPreferences(
                DIAGNOSTICS_PREFS,
                Context.MODE_PRIVATE
            ).edit()
                .remove(KEY_LAST_CRASH)
                .commit()
        }.getOrDefault(false)
    }

    private fun showCrashDialog(report: String) {
        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()

        val reportText = TextView(this).apply {
            text = report
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(padding, padding, padding, padding)
        }

        val scrollView = ScrollView(this).apply {
            addView(reportText)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("WakeMind: последний сбой")
            .setMessage(
                "Ниже точная причина предыдущего вылета. " +
                    "Скопируйте текст и отправьте его для диагностики."
            )
            .setView(scrollView)
            .setPositiveButton("Скопировать") { _, _ ->
                val copied = runCatching {
                    val clipboard = getSystemService(
                        Context.CLIPBOARD_SERVICE
                    ) as ClipboardManager
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText("WakeMind crash report", report)
                    )
                }.isSuccess

                if (!copied) {
                    Toast.makeText(
                        this,
                        "Не удалось скопировать отчёт. Откройте приложение ещё раз.",
                        Toast.LENGTH_LONG
                    ).show()
                    // Отчёт не удалён: recovery-диалог появится снова.
                    finish()
                    return@setPositiveButton
                }

                if (clearLastCrash()) {
                    Toast.makeText(
                        this,
                        "Отчёт скопирован",
                        Toast.LENGTH_SHORT
                    ).show()
                    recreate()
                } else {
                    Toast.makeText(
                        this,
                        "Отчёт скопирован, но не удалось очистить журнал",
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
            .setNeutralButton("Удалить") { _, _ ->
                if (clearLastCrash()) {
                    recreate()
                } else {
                    Toast.makeText(
                        this,
                        "Не удалось удалить отчёт",
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
            .setNegativeButton("Закрыть") { _, _ ->
                // Отчёт сохраняется и будет доступен при следующем запуске.
                finish()
            }
            .setCancelable(false)
            .create()

        val shown = runCatching {
            dialog.show()
        }.isSuccess

        if (!shown && !::binding.isInitialized) {
            Toast.makeText(
                this,
                "Не удалось показать отчёт. Он сохранён для следующего запуска.",
                Toast.LENGTH_LONG
            ).show()
            initializeMainScreen()
        }
    }

    private fun resetStuckAlarmFlagIfNeeded() {
        if (!prefs.alarmRinging) return

        if (!isAlarmServiceRunning()) {
            prefs.alarmRinging = false
        }
    }

    @Suppress("DEPRECATION")
    private fun isAlarmServiceRunning(): Boolean {
        return runCatching {
            val manager = getSystemService(
                Context.ACTIVITY_SERVICE
            ) as ActivityManager

            manager.getRunningServices(Int.MAX_VALUE).any { service ->
                service.service.packageName == packageName &&
                    service.service.className == AlarmService::class.java.name
            }
        }.getOrDefault(false)
    }

    private fun openAlarmScreenSafely() {
        runCatching {
            startActivity(
                Intent(this, AlarmActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        }.onFailure { error ->
            if (!alarmLaunchWarningShown) {
                alarmLaunchWarningShown = true
                Toast.makeText(
                    this,
                    "Не удалось открыть экран будильника: " +
                        error.javaClass.simpleName,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun startSleepTrackerSafely(notifyAboutError: Boolean) {
        runCatching {
            SleepTrackingService.start(this)
        }.onFailure { error ->
            if (notifyAboutError && !trackerStartWarningShown) {
                trackerStartWarningShown = true
                Toast.makeText(
                    this,
                    "HiOS не разрешила запустить трекер: " +
                        error.javaClass.simpleName,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun needsNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasPermission(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun missingRuntimePermissions(): List<String> {
        val missing = mutableListOf<String>()

        if (!hasPermission(Manifest.permission.CAMERA)) {
            missing.add(Manifest.permission.CAMERA)
        }

        if (needsNotificationPermission()) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        return missing
    }

    private fun requestInitialPermissionsIfNeeded() {
        val diagnostics = getSharedPreferences(
            DIAGNOSTICS_PREFS,
            Context.MODE_PRIVATE
        )

        if (diagnostics.getBoolean(KEY_PERMISSIONS_REQUESTED, false)) return

        val missing = missingRuntimePermissions()
        diagnostics.edit()
            .putBoolean(KEY_PERMISSIONS_REQUESTED, true)
            .apply()

        if (missing.isEmpty()) return

        runCatching {
            permissionsLauncher.launch(missing.toTypedArray())
        }.onFailure {
            diagnostics.edit()
                .remove(KEY_PERMISSIONS_REQUESTED)
                .apply()
            Toast.makeText(
                this,
                "Не удалось открыть запрос разрешений",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun onAlarmToggled(enabled: Boolean) {
        prefs.alarmEnabled = enabled

        if (enabled) {
            val scheduled = runCatching {
                AlarmScheduler.schedule(this)
            }.isSuccess

            if (!scheduled) {
                Toast.makeText(
                    this,
                    "Не удалось установить будильник. Проверьте разрешения.",
                    Toast.LENGTH_LONG
                ).show()
            }

            if (!AlarmScheduler.canScheduleExact(this) ||
                !hasPermission(Manifest.permission.CAMERA) ||
                needsNotificationPermission()
            ) {
                Toast.makeText(
                    this,
                    "Нажмите «Разрешения» внизу, чтобы будильник сработал",
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            runCatching {
                AlarmScheduler.cancel(this)
            }
        }

        refresh()
    }

    private fun showTimePicker() {
        if (isFinishing || isDestroyed) return

        val manager = supportFragmentManager

        if (manager.isStateSaved) return
        if (manager.findFragmentByTag(TimePickerBottomSheet.TAG) != null) return

        runCatching {
            TimePickerBottomSheet
                .newInstance(prefs.alarmHour, prefs.alarmMinute)
                .show(manager, TimePickerBottomSheet.TAG)
        }.onFailure { error ->
            Toast.makeText(
                this,
                "Не удалось открыть выбор времени: " +
                    error.javaClass.simpleName,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun onAlarmTimeChosen(hour: Int, minute: Int) {
        prefs.setAlarmTime(hour, minute)

        if (prefs.alarmEnabled) {
            runCatching {
                AlarmScheduler.schedule(this)
            }
        } else {
            Toast.makeText(
                this,
                "Время сохранено. Включите будильник переключателем",
                Toast.LENGTH_LONG
            ).show()
        }

        refresh()
    }

    private fun onTrackerToggled(enabled: Boolean) {
        prefs.trackerEnabled = enabled

        if (enabled) {
            if (needsNotificationPermission()) {
                runCatching {
                    permissionsLauncher.launch(
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS)
                    )
                }
            }

            prefs.clearSleepSession()
            startSleepTrackerSafely(notifyAboutError = true)
        } else {
            runCatching {
                SleepTrackingService.stop(this)
            }
            prefs.clearSleepSession()
        }

        refresh()
    }

    private fun saveAge() {
        val age = binding.etAge.text.toString().trim().toIntOrNull()

        if (age == null || age < 1 || age > 120) {
            Toast.makeText(
                this,
                "Введите возраст от 1 до 120",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        prefs.age = age

        val imm = getSystemService(
            Context.INPUT_METHOD_SERVICE
        ) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etAge.windowToken, 0)
        binding.etAge.clearFocus()

        refresh()
    }

    private fun requestNextPermission() {
        val missing = missingRuntimePermissions()

        if (missing.isNotEmpty()) {
            runCatching {
                permissionsLauncher.launch(missing.toTypedArray())
            }.onFailure {
                Toast.makeText(
                    this,
                    "Не удалось открыть запрос разрешений",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }

        if (!AlarmScheduler.canScheduleExact(this) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            Toast.makeText(
                this,
                "Разрешите «Будильники и напоминания» для WakeMind",
                Toast.LENGTH_LONG
            ).show()
            openSettings(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val manager = getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            if (!manager.canUseFullScreenIntent()) {
                Toast.makeText(
                    this,
                    "Разрешите показ на весь экран для WakeMind",
                    Toast.LENGTH_LONG
                ).show()
                openSettings(
                    Intent(
                        Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                        Uri.parse("package:$packageName")
                    )
                )
                return
            }
        }

        Toast.makeText(
            this,
            "Выберите WakeMind и поставьте «Без ограничений» для батареи",
            Toast.LENGTH_LONG
        ).show()

        openSettings(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        )
    }

    private fun openSettings(intent: Intent) {
        runCatching {
            startActivity(intent)
        }.onFailure {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
    }

    private fun refresh() {
        updating = true

        // Будильник
        binding.switchAlarm.isChecked = prefs.alarmEnabled
        binding.tvAlarmTime.text = TimeUtils.formatTime(
            prefs.alarmHour,
            prefs.alarmMinute
        )

        binding.tvAlarmStatus.text = if (prefs.alarmEnabled) {
            "Сработает через " + TimeUtils.timeUntilAlarm(
                prefs.alarmHour,
                prefs.alarmMinute
            )
        } else {
            getString(R.string.alarm_disabled)
        }

        // Трекер
        binding.switchTracker.isChecked = prefs.trackerEnabled

        var trackerText = if (prefs.trackerEnabled) {
            getString(R.string.tracker_active)
        } else {
            getString(R.string.tracker_inactive)
        }

        if (prefs.trackerEnabled && SleepTracker(this).isSleeping()) {
            trackerText += "\nСейчас фиксируется ночной сон"
        }

        binding.tvTrackerStatus.text = trackerText

        // Возраст
        val age = prefs.age

        if (!binding.etAge.hasFocus()) {
            binding.etAge.setText(age.toString())
        }

        updating = false

        // Статистика
        val stats = SleepCalculator.calculate(
            prefs.getSleepRecords(),
            age,
            prefs.alarmHour,
            prefs.alarmMinute
        )

        binding.tvSleepNorm.text =
            "Норма сна для $age лет: " +
                TimeUtils.formatDuration(stats.normMinutes) + " в сутки"

        if (stats.recordedDays == 0) {
            binding.tvTotalSleep.text = "Всего за 7 дней: нет данных"
            binding.tvAverageSleep.text = "Среднее за ночь: нет данных"
            binding.tvAverageWake.text = "Среднее время подъёма: —"
            binding.tvBalance.setTextColor(
                ContextCompat.getColor(this, R.color.text_secondary)
            )
            binding.tvBalance.text = getString(R.string.sleep_no_data)
        } else {
            binding.tvTotalSleep.text = "Всего за 7 дней: " +
                TimeUtils.formatDuration(stats.totalMinutes) +
                " (ночей: ${stats.recordedDays})"

            binding.tvAverageSleep.text = "Среднее за ночь: " +
                TimeUtils.formatDuration(stats.averageMinutes)

            binding.tvAverageWake.text =
                "Среднее время подъёма: ${stats.averageWakeTime}"

            when {
                stats.balanceMinutes < 0L -> {
                    binding.tvBalance.setTextColor(
                        ContextCompat.getColor(this, R.color.error)
                    )
                    binding.tvBalance.text = "Недосып за неделю: " +
                        TimeUtils.formatDuration(stats.balanceMinutes)
                }

                stats.balanceMinutes > 0L -> {
                    binding.tvBalance.setTextColor(
                        ContextCompat.getColor(this, R.color.success)
                    )
                    binding.tvBalance.text = "Запас сна за неделю: " +
                        TimeUtils.formatDuration(stats.balanceMinutes)
                }

                else -> {
                    binding.tvBalance.setTextColor(
                        ContextCompat.getColor(this, R.color.success)
                    )
                    binding.tvBalance.text = "Баланс сна: 0 мин"
                }
            }
        }

        binding.tvBedtime.text = "Лечь сегодня в ${stats.bedtime}, " +
            "спать ${TimeUtils.formatDuration(stats.recommendedMinutes)}"

        var recommendation = SleepCalculator.getRecommendation(stats)

        if (!prefs.alarmEnabled) {
            recommendation += "\n\nВремя отбоя рассчитано для " +
                "будильника на " +
                TimeUtils.formatTime(prefs.alarmHour, prefs.alarmMinute) +
                ". Сейчас будильник выключен."
        }

        binding.tvRecommendation.text = recommendation

        runCatching { updateAlarmPlan(age) }
        runCatching { updateVisualStats(stats) }
    }

    // Живой расчёт сна под временем будильника
    private fun updateAlarmPlan(age: Int) {
        val plan = SleepPlanner.plan(
            prefs.alarmHour,
            prefs.alarmMinute,
            age
        )

        val color = ContextCompat.getColor(
            this,
            SleepPlanner.colorRes(plan.level)
        )

        binding.dotAlarmPlan.backgroundTintList =
            ColorStateList.valueOf(color)

        binding.tvAlarmPlan.text =
            "Если лечь сейчас — сон " +
                TimeUtils.formatDuration(plan.sleepMinutes) +
                " (" + SleepPlanner.statusTitle(plan).lowercase() + ")\n" +
                "Чтобы выспаться, лягте в ${plan.bedtime}"
    }

    // Кольцо недельного баланса и столбики по дням Пн–Вс
    private fun updateVisualStats(stats: SleepCalculator.Statistics) {
        val accentStart = ContextCompat.getColor(this, R.color.accent_start)
        val accentEnd = ContextCompat.getColor(this, R.color.accent_end)

        if (stats.recordedDays == 0) {
            binding.sleepRing.setData(
                0f,
                "—",
                "нет данных",
                accentStart,
                accentEnd
            )
        } else {
            val expected = (stats.normMinutes * stats.recordedDays).toFloat()
            val ratio = if (expected > 0f) {
                stats.totalMinutes.toFloat() / expected
            } else {
                0f
            }

            val base = ContextCompat.getColor(
                this,
                when {
                    ratio >= 0.95f -> R.color.success
                    ratio >= 0.80f -> R.color.warning
                    else -> R.color.error
                }
            )
            val light = ColorUtils.blendARGB(base, Color.WHITE, 0.30f)

            binding.sleepRing.setData(
                ratio.coerceIn(0f, 1f),
                "${(ratio * 100f).roundToInt()}%",
                "недельной нормы",
                base,
                light
            )
        }

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val dayMinutes = LongArray(7)

        for (record in prefs.getSleepRecords()) {
            if (!record.isValid()) continue

            val date = Instant.ofEpochMilli(record.wakeTime)
                .atZone(zone)
                .toLocalDate()

            val index = ChronoUnit.DAYS.between(monday, date).toInt()

            if (index in 0..6) {
                dayMinutes[index] += record.durationMinutes
            }
        }

        binding.weekBars.setData(
            dayMinutes,
            stats.normMinutes,
            today.dayOfWeek.value - 1
        )
    }

    companion object {
        private const val DIAGNOSTICS_PREFS = "wakemind_diagnostics"
        private const val KEY_LAST_CRASH = "last_uncaught_exception"
        private const val KEY_PERMISSIONS_REQUESTED = "initial_permissions_requested"

        @Volatile
        private var crashHandlerInstalled = false
        private val crashHandlerLock = Any()

        @Suppress("DEPRECATION")
        private fun buildCrashReport(
            context: Context,
            thread: Thread,
            throwable: Throwable
        ): String {
            val stackTrace = StringWriter().also { writer ->
                PrintWriter(writer).use { printWriter ->
                    throwable.printStackTrace(printWriter)
                }
            }.toString()

            val appVersion = runCatching {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    0
                ).versionName ?: "неизвестна"
            }.getOrElse {
                "неизвестна"
            }

            return buildString {
                appendLine("WakeMind — необработанное исключение")
                appendLine("Дата: ${Date()}")
                appendLine("Поток: ${thread.name} (id=${thread.id})")
                appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Оболочка/прошивка: ${Build.DISPLAY}")
                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("Версия приложения: $appVersion")
                appendLine()
                appendLine("Стек-трейс:")
                append(stackTrace)
            }
        }
    }
}
 
