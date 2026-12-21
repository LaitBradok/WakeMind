package com.wakemind.alarm.sleep

import android.content.Context
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.data.SleepRecord
import com.wakemind.alarm.utils.TimeUtils

class SleepTracker(context: Context) {

    private val prefs = AppPreferences(
        context.applicationContext
    )

    companion object {

        const val MIN_SLEEP_DURATION =
            3L * 60 * 60 * 1000

        const val SHORT_SCREEN_CHECK =
            60L * 1000

        const val MAX_SLEEP_DURATION =
            24L * 60 * 60 * 1000
    }

    fun onScreenOff() {

        if (!prefs.trackerEnabled) return

        val now = System.currentTimeMillis()
        val screenOn = prefs.lastScreenOn
        val start = prefs.sleepStartTime

        if (prefs.alarmRinging) {
            prefs.lastScreenOff = now
            prefs.lastScreenOn = 0L
            return
        }

        if (start > 0L) {

            val elapsed = now - start

            if (elapsed < 0L ||
                elapsed > MAX_SLEEP_DURATION
            ) {
                prefs.clearSleepSession()
            } else if (screenOn > 0L) {

                val screenDuration = now - screenOn

                if (screenDuration >= 0L &&
                    screenDuration < SHORT_SCREEN_CHECK
                ) {
                    prefs.lastScreenOff = now
                    prefs.lastScreenOn = 0L
                    return
                }

                prefs.clearSleepSession()

            } else {
                prefs.lastScreenOff = now
                return
            }
        }

        prefs.lastScreenOff = now
        prefs.lastScreenOn = 0L

        if (TimeUtils.isNightTime(now)) {
            prefs.sleepStartTime = now
        }
    }

    fun onScreenOn() {

        if (!prefs.trackerEnabled) return

        val now = System.currentTimeMillis()
        val start = prefs.sleepStartTime

        if (start > 0L) {

            val elapsed = now - start

            if (elapsed < 0L ||
                elapsed > MAX_SLEEP_DURATION
            ) {
                prefs.clearSleepSession()
            }
        }

        if (prefs.lastScreenOn == 0L) {
            prefs.lastScreenOn = now
        }
    }

    fun onScreenTimeout() {

        if (!prefs.trackerEnabled) return
        if (prefs.alarmRinging) return

        val screenOn = prefs.lastScreenOn

        if (screenOn <= 0L) return

        val elapsed = System.currentTimeMillis() -
            screenOn

        if (elapsed >= SHORT_SCREEN_CHECK) {
            prefs.clearSleepSession()
        }
    }

    fun onAlarmStarted() {

        if (!prefs.trackerEnabled) return

        val now = System.currentTimeMillis()
        val screenOn = prefs.lastScreenOn

        if (screenOn > 0L &&
            now - screenOn >= SHORT_SCREEN_CHECK
        ) {
            prefs.clearSleepSession()
        }
    }

    fun onFaceVerified(): Boolean {

        if (!prefs.trackerEnabled) {
            return false
        }

        val now = System.currentTimeMillis()
        val start = prefs.sleepStartTime

        if (start <= 0L) {
            prefs.clearSleepSession()
            return false
        }

        val duration = now - start

        if (duration < MIN_SLEEP_DURATION ||
            duration > MAX_SLEEP_DURATION
        ) {
            prefs.clearSleepSession()
            return false
        }

        if (start <= prefs.lastWakeTime) {
            prefs.clearSleepSession()
            return false
        }

        val record = SleepRecord(
            sleepTime = start,
            wakeTime = now,
            verifiedByFace = true
        )

        prefs.addSleepRecord(record)
        prefs.clearSleepSession()

        return true
    }

    fun onEmergencyStop() {
        prefs.clearSleepSession()
    }

    fun isSleeping(): Boolean {

        if (!prefs.trackerEnabled) {
            return false
        }

        val start = prefs.sleepStartTime

        if (start <= 0L) return false

        val now = System.currentTimeMillis()
        val elapsed = now - start
        val screenOn = prefs.lastScreenOn

        if (!prefs.alarmRinging &&
            screenOn > 0L &&
            now - screenOn >= SHORT_SCREEN_CHECK
        ) {
            return false
        }

        return elapsed in
            MIN_SLEEP_DURATION..MAX_SLEEP_DURATION
    }

    fun reset() {
        prefs.clearSleepSession()
    }
}
