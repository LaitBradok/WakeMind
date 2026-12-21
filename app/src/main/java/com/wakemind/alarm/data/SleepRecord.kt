package com.wakemind.alarm.data

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

data class SleepRecord(
    val sleepTime: Long,
    val wakeTime: Long,
    val verifiedByFace: Boolean = true
) {

    val durationMillis: Long
        get() = (wakeTime - sleepTime).coerceAtLeast(0L)

    val durationMinutes: Long
        get() = durationMillis / 60000L

    val durationHours: Double
        get() = durationMillis / 3600000.0

    val wakeMinutesOfDay: Int
        get() {
            val time = Instant.ofEpochMilli(wakeTime)
                .atZone(ZoneId.systemDefault())

            return time.hour * 60 + time.minute
        }

    fun isValid(): Boolean {
        return sleepTime > 0L &&
            wakeTime > sleepTime &&
            durationMillis >= 3L * 60 * 60 * 1000
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("sleepTime", sleepTime)
            put("wakeTime", wakeTime)
            put("verifiedByFace", verifiedByFace)
        }
    }

    companion object {

        fun fromJson(json: JSONObject): SleepRecord {
            return SleepRecord(
                sleepTime = json.getLong("sleepTime"),
                wakeTime = json.getLong("wakeTime"),
                verifiedByFace = json.optBoolean(
                    "verifiedByFace",
                    true
                )
            )
        }
    }
}
