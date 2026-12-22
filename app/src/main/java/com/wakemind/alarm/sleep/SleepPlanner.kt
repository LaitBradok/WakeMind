package com.wakemind.alarm.sleep

import com.wakemind.alarm.R
import com.wakemind.alarm.utils.TimeUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar

/**
 * Живой расчёт сна для выбранного времени будильника.
 * Использует SleepCalculator.getSleepNorm() и TimeUtils, ничего в них не меняя.
 */
object SleepPlanner {

    enum class Level { GOOD, LOW, BAD }

    data class Plan(
        val sleepMinutes: Long,
        val normMinutes: Long,
        val ratio: Float,
        val level: Level,
        val bedtime: String,
        val alarmToday: Boolean
    )

    /**
     * sleepMinutes — сколько продлится сон, если лечь прямо сейчас
     * и проснуться по будильнику.
     * bedtime — во сколько нужно лечь, чтобы набрать норму по возрасту.
     */
    fun plan(alarmHour: Int, alarmMinute: Int, age: Int): Plan {
        val norm = SleepCalculator.getSleepNorm(age)
        val now = System.currentTimeMillis()
        val alarmAt = TimeUtils.nextAlarmTime(alarmHour, alarmMinute)

        val sleepMinutes =
            ((alarmAt - now).coerceAtLeast(0L) + 59_999L) / 60_000L

        val ratio = if (norm > 0L) {
            sleepMinutes.toFloat() / norm.toFloat()
        } else {
            1f
        }

        val level = when {
            ratio >= 0.95f -> Level.GOOD
            ratio >= 0.80f -> Level.LOW
            else -> Level.BAD
        }

        val bedtime = TimeUtils.formatMinutesOfDay(
            alarmHour * 60 + alarmMinute - norm.toInt()
        )

        val zone = ZoneId.systemDefault()
        val alarmDate = Instant.ofEpochMilli(alarmAt)
            .atZone(zone)
            .toLocalDate()

        return Plan(
            sleepMinutes = sleepMinutes,
            normMinutes = norm,
            ratio = ratio,
            level = level,
            bedtime = bedtime,
            alarmToday = alarmDate == LocalDate.now(zone)
        )
    }

    /** Час и минута будильника «через N минут от текущего момента». */
    fun presetAlarmTime(sleepMinutes: Int): Pair<Int, Int> {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.MINUTE, sleepMinutes)

        return Pair(
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE)
        )
    }

    fun colorRes(level: Level): Int {
        return when (level) {
            Level.GOOD -> R.color.success
            Level.LOW -> R.color.warning
            Level.BAD -> R.color.error
        }
    }

    fun statusTitle(plan: Plan): String {
        return when (plan.level) {
            Level.GOOD ->
                if (plan.ratio > 1.25f) "С запасом" else "В норме"

            Level.LOW -> "Лёгкий недосып"
            Level.BAD -> "Мало сна"
        }
    }
}
