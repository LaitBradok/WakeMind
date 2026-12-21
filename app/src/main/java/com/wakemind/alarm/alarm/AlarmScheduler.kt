package com.wakemind.alarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.wakemind.alarm.MainActivity
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.utils.TimeUtils

object AlarmScheduler {

    const val ACTION_ALARM = "com.wakemind.alarm.ACTION_ALARM"

    private const val REQUEST_ALARM = 1001
    private const val REQUEST_SHOW = 1002
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    private fun alarmManager(context: Context): AlarmManager {
        return context.applicationContext
            .getSystemService(Context.ALARM_SERVICE) as AlarmManager
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(
            context.applicationContext,
            AlarmReceiver::class.java
        ).setAction(ACTION_ALARM)

        return PendingIntent.getBroadcast(
            context.applicationContext,
            REQUEST_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showPendingIntent(context: Context): PendingIntent {
        val intent = Intent(
            context.applicationContext,
            MainActivity::class.java
        )

        return PendingIntent.getActivity(
            context.applicationContext,
            REQUEST_SHOW,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun canScheduleExact(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager(context).canScheduleExactAlarms()
    }

    /**
     * Ставит ближайший будильник по сохранённому времени.
     * notBefore — время, раньше которого будильник ставить нельзя
     * (нужно, чтобы после срабатывания не поставить тот же самый).
     * Возвращает время срабатывания или null, если будильник выключен.
     */
    fun schedule(
        context: Context,
        notBefore: Long = System.currentTimeMillis()
    ): Long? {

        val prefs = AppPreferences(context)

        if (!prefs.alarmEnabled) {
            cancel(context)
            return null
        }

        var triggerAt = TimeUtils.nextAlarmTime(
            prefs.alarmHour,
            prefs.alarmMinute
        )

        while (triggerAt <= notBefore) {
            triggerAt += DAY_MILLIS
        }

        val manager = alarmManager(context)
        val pending = alarmPendingIntent(context)

        var done = false

        if (canScheduleExact(context)) {
            try {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pending
                )
                done = true
            } catch (e: SecurityException) {
                done = false
            }
        }

        if (!done) {
            manager.setAlarmClock(
                AlarmManager.AlarmClockInfo(
                    triggerAt,
                    showPendingIntent(context)
                ),
                pending
            )
        }

        return triggerAt
    }

    fun cancel(context: Context) {
        alarmManager(context).cancel(alarmPendingIntent(context))
    }
}
