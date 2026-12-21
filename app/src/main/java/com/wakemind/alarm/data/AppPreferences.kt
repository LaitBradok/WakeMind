package com.wakemind.alarm.data

import android.content.Context
import org.json.JSONArray

class AppPreferences(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(
            "wakemind_preferences",
            Context.MODE_PRIVATE
        )

    var age: Int
        get() = prefs.getInt("age", 18)
        set(value) {
            prefs.edit().putInt("age", value).apply()
        }

    var alarmHour: Int
        get() = prefs.getInt("alarm_hour", 7)
        set(value) {
            prefs.edit().putInt("alarm_hour", value).apply()
        }

    var alarmMinute: Int
        get() = prefs.getInt("alarm_minute", 30)
        set(value) {
            prefs.edit().putInt("alarm_minute", value).apply()
        }

    var alarmEnabled: Boolean
        get() = prefs.getBoolean("alarm_enabled", false)
        set(value) {
            prefs.edit()
                .putBoolean("alarm_enabled", value)
                .apply()
        }

    var alarmRinging: Boolean
        get() = prefs.getBoolean("alarm_ringing", false)
        set(value) {
            prefs.edit()
                .putBoolean("alarm_ringing", value)
                .apply()
        }

    var trackerEnabled: Boolean
        get() = prefs.getBoolean("tracker_enabled", false)
        set(value) {
            prefs.edit()
                .putBoolean("tracker_enabled", value)
                .apply()
        }

    var sleepStartTime: Long
        get() = prefs.getLong("sleep_start", 0L)
        set(value) {
            prefs.edit()
                .putLong("sleep_start", value)
                .apply()
        }

    var lastScreenOff: Long
        get() = prefs.getLong("screen_off", 0L)
        set(value) {
            prefs.edit()
                .putLong("screen_off", value)
                .apply()
        }

    var lastScreenOn: Long
        get() = prefs.getLong("screen_on", 0L)
        set(value) {
            prefs.edit()
                .putLong("screen_on", value)
                .apply()
        }

    var lastWakeTime: Long
        get() = prefs.getLong("last_wake", 0L)
        set(value) {
            prefs.edit()
                .putLong("last_wake", value)
                .apply()
        }

    fun setAlarmTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt("alarm_hour", hour)
            .putInt("alarm_minute", minute)
            .apply()
    }

    fun getSleepRecords(): List<SleepRecord> {
        val records = mutableListOf<SleepRecord>()

        val raw = prefs.getString(
            "sleep_records",
            "[]"
        ) ?: "[]"

        val array = runCatching {
            JSONArray(raw)
        }.getOrElse {
            JSONArray()
        }

        val cutoff = System.currentTimeMillis() -
            90L * 24 * 60 * 60 * 1000

        for (i in 0 until array.length()) {
            val record = runCatching {
                SleepRecord.fromJson(
                    array.getJSONObject(i)
                )
            }.getOrNull() ?: continue

            if (record.isValid() &&
                record.wakeTime >= cutoff
            ) {
                records.add(record)
            }
        }

        return records.sortedByDescending {
            it.wakeTime
        }
    }

    fun addSleepRecord(record: SleepRecord) {
        if (!record.isValid()) return

        synchronized(historyLock) {
            val records = getSleepRecords()
                .toMutableList()

            val exists = records.any {
                it.sleepTime == record.sleepTime
            }

            if (exists) return

            records.add(record)

            val array = JSONArray()

            records.sortedByDescending {
                it.wakeTime
            }.forEach {
                array.put(it.toJson())
            }

            prefs.edit()
                .putString("sleep_records", array.toString())
                .putLong("last_wake", record.wakeTime)
                .apply()
        }
    }

    fun clearSleepSession() {
        prefs.edit()
            .remove("sleep_start")
            .remove("screen_off")
            .remove("screen_on")
            .apply()
    }

    companion object {
        private val historyLock = Any()
    }
}
