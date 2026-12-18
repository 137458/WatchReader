package com.watchreader.core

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
}
