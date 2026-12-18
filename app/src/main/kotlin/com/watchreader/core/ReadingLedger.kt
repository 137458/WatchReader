package com.watchreader.core

import java.time.LocalDate

data class DayMinutes(val day: String, val minutes: Long)

data class ReadingSummary(
    val todayMinutes: Long = 0L,
    val weekMinutes: Long = 0L,
    val activeDays: Int = 0,
    val dailyMinutes: List<DayMinutes> = emptyList(),
    val dailyGoalMinutes: Int = 15
) {
    val goalReachedToday: Boolean get() = todayMinutes >= dailyGoalMinutes.coerceAtLeast(1)
    val todayGoalFraction: Float get() = (todayMinutes.toFloat() / dailyGoalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
}

object ReadingLedger {
    fun add(days: List<DailyReading>, day: String, seconds: Long): List<DailyReading> {
        if (seconds <= 0) return days.distinctBy { it.day }.sortedByDescending { it.day }.take(90)
        val existing = days.firstOrNull { it.day == day }?.seconds ?: 0L
        val total = if (Long.MAX_VALUE - existing < seconds) Long.MAX_VALUE else existing + seconds
        return (days.filterNot { it.day == day } + DailyReading(day, total))
            .distinctBy { it.day }
            .sortedByDescending { it.day }
            .take(90)
    }

    fun minutesForDay(days: List<DailyReading>, day: String): Long =
        (days.firstOrNull { it.day == day }?.seconds ?: 0L) / 60L

    /**
     * 判断当次记录是否首次让指定日期跨越每日阅读目标阈值。
     */
    fun crossedDailyGoal(
        beforeDays: List<DailyReading>,
        afterDays: List<DailyReading>,
        day: String,
        dailyGoalMinutes: Int
    ): Boolean {
        val goal = dailyGoalMinutes.coerceIn(5, 240).toLong()
        return minutesForDay(beforeDays, day) < goal && minutesForDay(afterDays, day) >= goal
    }

    fun recentSummary(days: List<DailyReading>, today: String, windowDays: Int = 7, dailyGoalMinutes: Int = 15): ReadingSummary {
        val endDate = runCatching { LocalDate.parse(today) }.getOrNull() ?: return ReadingSummary()
        val count = windowDays.coerceAtLeast(1)
        val startDate = endDate.minusDays((count - 1).toLong())
        val byDay = days.associate { it.day to it.seconds.coerceAtLeast(0L) }
        var totalSeconds = 0L
        var activeDays = 0
        val daily = (0 until count).map { index ->
            val day = startDate.plusDays(index.toLong()).toString()
            val sec = byDay[day] ?: 0L
            if (sec > 0L) activeDays++
            totalSeconds = if (Long.MAX_VALUE - totalSeconds < sec) Long.MAX_VALUE else totalSeconds + sec
            DayMinutes(day, sec / 60L)
        }
        return ReadingSummary(
            todayMinutes = (byDay[today] ?: 0L) / 60L,
            weekMinutes = totalSeconds / 60L,
            activeDays = activeDays,
            dailyMinutes = daily,
            dailyGoalMinutes = dailyGoalMinutes.coerceIn(5, 240)
        )
    }
}
