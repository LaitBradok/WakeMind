package com.wakemind.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.wakemind.alarm.data.AppPreferences

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        if (intent.action != AlarmScheduler.ACTION_ALARM) return

        val app = context.applicationContext
        val prefs = AppPreferences(app)

        // Сразу ставим будильник на следующие сутки
        AlarmScheduler.schedule(
            app,
            System.currentTimeMillis() + 60_000L
        )

        if (!prefs.alarmEnabled) return

        prefs.alarmRinging = true

        ContextCompat.startForegroundService(
            app,
            Intent(app, AlarmService::class.java)
                .setAction(AlarmService.ACTION_START)
        )
    }
}
