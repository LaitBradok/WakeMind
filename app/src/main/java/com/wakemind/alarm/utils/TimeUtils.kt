package com.wakemind.alarm.utils

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object TimeUtils {

    private val timeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun formatTime(hour: Int, minute: Int): String {
        return String.format(
            Locale.ROOT,
            "%02d:%02d",
            hour,
            minute
        )
    }

    fun formatTimestamp(timestamp: Long): String {
        return Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .format(timeFormatter)
    }

    fun formatMinutesOfDay(minutes: Int): String {
        val normalized = Math.floorMod(minutes, 1440)

        return formatTime(
            normalized / 60,
            normalized % 60
        )
    }

    fun formatDuration(minutes: Long): String {
        val total = abs(minutes)
        val hours = total / 60
        val remaining = total % 60

        return when {
            hours == 0L -> "$remaining мин"
            remaining == 0L -> "$hours ч"
            else -> "$hours ч $remaining мин"
        }
    }

    fun formatBalance(minutes: Long): String {
        return when {
            minutes > 0 ->
                "+${formatDuration(minutes)}"

            minutes < 0 ->
                "−${formatDuration(minutes)}"

            else -> "0 мин"
        }
    }

    fun isNightTime(
        timestamp: Long = System.currentTimeMillis()
    ): Boolean {
        val hour = Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .hour

        return hour >= 21 || hour < 6
    }

    fun nextAlarmTime(
        hour: Int,
        minute: Int
    ): Long {
        val now = ZonedDateTime.now()
        val time = LocalTime.of(hour, minute)

        var alarm = now.toLocalDate()
            .atTime(time)
            .atZone(now.zone)

        if (!alarm.isAfter(now)) {
            alarm = now.toLocalDate()
                .plusDays(1)
                .atTime(time)
                .atZone(now.zone)
        }

        return alarm.toInstant().toEpochMilli()
    }

    fun timeUntilAlarm(
        hour: Int,
        minute: Int
    ): String {
        val alarm = nextAlarmTime(hour, minute)
        val now = System.currentTimeMillis()

        val minutes = (
            (alarm - now).coerceAtLeast(0L) + 59999L
        ) / 60000L

        return formatDuration(minutes)
    }

    fun calculateBedtime(
        alarmHour: Int,
        alarmMinute: Int,
        sleepMinutes: Long
    ): String {
        val alarmTime = nextAlarmTime(
            alarmHour,
            alarmMinute
        )

        val bedtime = alarmTime -
            sleepMinutes * 60000L

        return formatTimestamp(bedtime)
    }
}
