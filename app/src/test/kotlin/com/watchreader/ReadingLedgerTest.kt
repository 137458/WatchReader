package com.watchreader

import com.watchreader.core.DailyReading
import com.watchreader.core.ReadingLedger
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingLedgerTest {
    @Test fun addingTimeAccumulatesForTheDayAndSortsNewestFirst() {
        val days = listOf(
            DailyReading("2026-12-15", 90),
            DailyReading("2026-12-16", 60)
        )

        assertEquals(
            listOf(DailyReading("2026-12-17", 30), DailyReading("2026-12-16", 60), DailyReading("2026-12-15", 90)),
            ReadingLedger.add(days, "2026-12-17", 30)
        )
        assertEquals(
            listOf(DailyReading("2026-12-16", 120), DailyReading("2026-12-15", 90)),
            ReadingLedger.add(days, "2026-12-16", 60)
        )
    }

    @Test fun nonPositiveTimeStillDeduplicatesAndCapsHistory() {
        val days = listOf(
            DailyReading("2026-01-01", 1),
            DailyReading("2026-01-01", 2)
        ) + (2..95).map { day -> DailyReading(day.toString().padStart(2, '0'), day.toLong()) }

        val result = ReadingLedger.add(days, "ignored", 0)

        assertEquals(90, result.size)
        assertEquals(result.map { it.day }.distinct().size, result.size)
        assertEquals(result.sortedByDescending { it.day }, result)
        assertEquals(DailyReading("95", 95), result.first())
    }

    @Test fun dailyTimeAdditionSaturatesInsteadOfOverflowing() {
        assertEquals(
            listOf(DailyReading("2026-12-17", Long.MAX_VALUE)),
            ReadingLedger.add(listOf(DailyReading("2026-12-17", Long.MAX_VALUE - 5)), "2026-12-17", 10)
        )
    }

    @Test fun minutesForDayMatchesRequestedDateOnly() {
        val days = listOf(
            DailyReading("2026-12-17", 360),
            DailyReading("2026-12-16", 900)
        )
        assertEquals(6L, ReadingLedger.minutesForDay(days, "2026-12-17"))
        assertEquals(0L, ReadingLedger.minutesForDay(days, "2026-12-18"))
    }
}
