package com.wakemind.alarm

import android.Manifest
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.wakemind.alarm.alarm.AlarmScheduler
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.databinding.ActivityMainBinding
import com.wakemind.alarm.sleep.SleepCalculator
import com.wakemind.alarm.sleep.SleepTracker
import com.wakemind.alarm.sleep.SleepTrackingService
import com.wakemind.alarm.utils.TimeUtils

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AppPreferences
    private var updating = false

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        prefs = AppPreferences(this)

        binding.switchAlarm.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            onAlarmToggled(checked)
        }

        binding.btnSetTime.setOnClickListener {
            showTimePicker()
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
    }

    override fun onResume() {
        super.onResume()

        if (prefs.alarmRinging) {
            startActivity(
                Intent(this, AlarmActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        }

        if (prefs.alarmEnabled) {
            AlarmScheduler.schedule(this)
        }

        if (prefs.trackerEnabled) {
            try {
                SleepTrackingService.start(this)
            } catch (e: Exception) {
            }
        }

        refresh()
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

    private fun onAlarmToggled(enabled: Boolean) {

        prefs.alarmEnabled = enabled

        if (enabled) {
            AlarmScheduler.schedule(this)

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
            AlarmScheduler.cancel(this)
        }

        refresh()
    }

    private fun showTimePicker() {
        TimePickerDialog(
            this,
            { _, hour, minute ->
                prefs.setAlarmTime(hour, minute)

                if (prefs.alarmEnabled) {
                    AlarmScheduler.schedule(this)
                }

                refresh()
            },
            prefs.alarmHour,
            prefs.alarmMinute,
            true
        ).show()
    }

    private fun onTrackerToggled(enabled: Boolean) {

        prefs.trackerEnabled = enabled

        if (enabled) {
            if (needsNotificationPermission()) {
                permissionsLauncher.launch(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS)
                )
            }

            prefs.clearSleepSession()

            try {
                SleepTrackingService.start(this)
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "Не удалось запустить трекер",
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            SleepTrackingService.stop(this)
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

        val missing = mutableListOf<String>()

        if (!hasPermission(Manifest.permission.CAMERA)) {
            missing.add(Manifest.permission.CAMERA)
        }

        if (needsNotificationPermission()) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (missing.isNotEmpty()) {
            permissionsLauncher.launch(missing.toTypedArray())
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
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (ignored: Exception) {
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
    }
}
