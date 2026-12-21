package com.wakemind.alarm.sleep

import com.wakemind.alarm.data.SleepRecord
import com.wakemind.alarm.utils.TimeUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

object SleepCalculator {

    data class Statistics(
        val totalMinutes: Long,
        val averageMinutes: Long,
        val averageWakeTime: String,
        val balanceMinutes: Long,
        val recordedDays: Int,
        val normMinutes: Long,
        val recommendedMinutes: Long,
        val bedtime: String
    )

    fun getSleepNorm(age: Int): Long {
        return when {
            age < 6 -> 660L
            age <= 13 -> 600L
            age <= 17 -> 540L
            age <= 25 -> 480L
            age <= 64 -> 450L
            else -> 450L
        }
    }

    fun calculate(
        records: List<SleepRecord>,
        age: Int,
        alarmHour: Int,
        alarmMinute: Int
    ): Statistics {

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val firstDay = today.minusDays(6)
        val now = System.currentTimeMillis()

        val norm = getSleepNorm(age)

        val weeklyRecords = records.filter { record ->

            val date = Instant
                .ofEpochMilli(record.wakeTime)
                .atZone(zone)
                .toLocalDate()

            record.isValid() &&
                record.wakeTime <= now &&
                !date.isBefore(firstDay) &&
                !date.isAfter(today)
        }

        val dailyRecords = weeklyRecords.groupBy {
            Instant.ofEpochMilli(it.wakeTime)
                .atZone(zone)
                .toLocalDate()
        }

        val days = dailyRecords.size

        val totalMinutes = weeklyRecords.sumOf {
            it.durationMinutes
        }

        val averageMinutes = if (days > 0) {
            (totalMinutes.toDouble() / days)
                .roundToLong()
        } else {
            0L
        }

        val finalWakeRecords = dailyRecords.values
            .mapNotNull { day ->
                day.maxByOrNull { it.wakeTime }
            }

        val averageWake = calculateAverageWake(
            finalWakeRecords
        )

        val expectedMinutes = norm * days

        val balance = totalMinutes -
            expectedMinutes

        val compensation = if (balance < 0L) {
            ((-balance + 2L) / 3L)
                .coerceAtMost(60L)
        } else {
            0L
        }

        val recommended = norm + compensation

        val bedtime = TimeUtils.calculateBedtime(
            alarmHour,
            alarmMinute,
            recommended
        )

        return Statistics(
            totalMinutes = totalMinutes,
            averageMinutes = averageMinutes,
            averageWakeTime = averageWake,
            balanceMinutes = balance,
            recordedDays = days,
            normMinutes = norm,
            recommendedMinutes = recommended,
            bedtime = bedtime
        )
    }

    private fun calculateAverageWake(
        records: List<SleepRecord>
    ): String {

        if (records.isEmpty()) {
            return "—"
        }

        var sumSin = 0.0
        var sumCos = 0.0

        for (record in records) {
            val angle = record.wakeMinutesOfDay *
                2.0 * PI / 1440.0

            sumSin += sin(angle)
            sumCos += cos(angle)
        }

        if (sumSin * sumSin +
            sumCos * sumCos < 0.000001
        ) {
            return "—"
        }

        var angle = atan2(sumSin, sumCos)

        if (angle < 0.0) {
            angle += 2.0 * PI
        }

        val minutes = (
            angle * 1440.0 / (2.0 * PI)
        ).roundToInt()

        return TimeUtils.formatMinutesOfDay(
            minutes
        )
    }

    fun getRecommendation(
        stats: Statistics
    ): String {

        val duration = TimeUtils.formatDuration(
            stats.recommendedMinutes
        )

        val extra = stats.recommendedMinutes -
            stats.normMinutes

        return when {

            stats.recordedDays == 0 ->
                "Ваша цель сна: $duration. " +
                "Начните отслеживание сна для " +
                "персональных рекомендаций."

            stats.balanceMinutes < 0L ->
                "Рекомендуем спать $duration. " +
                "Добавьте $extra мин к обычной " +
                "продолжительности сна для " +
                "постепенной компенсации недосыпа."

            stats.balanceMinutes > 0L ->
                "По записям вы спали больше цели. " +
                "Сохраняйте стабильный режим. " +
                "Рекомендуем спать $duration."

            else ->
                "Вы выполняете цель сна. " +
                "Продолжайте спать $duration " +
                "каждую ночь."
        }
    }
}
