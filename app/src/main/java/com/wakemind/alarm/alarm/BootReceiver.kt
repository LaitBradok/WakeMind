package com.wakemind.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.sleep.SleepTrackingService

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        val app = context.applicationContext
        val prefs = AppPreferences(app)
        val action = intent.action ?: return

        if (action == Intent.ACTION_BOOT_COMPLETED) {
            prefs.alarmRinging = false
        }

        if (prefs.alarmEnabled) {
            AlarmScheduler.schedule(app)
        }

        val restartTracker =
            action == Intent.ACTION_BOOT_COMPLETED ||
                action == Intent.ACTION_MY_PACKAGE_REPLACED

        if (restartTracker && prefs.trackerEnabled) {
            try {
                SleepTrackingService.start(app)
            } catch (e: Exception) {
                // Система может запретить запуск — трекер включится при открытии приложения
            }
        }
    }
}
