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

    @Test fun recentSummaryAggregatesSevenDaysAndIgnoresOlderRecords() {
        val days = listOf(
            DailyReading("2026-12-17", 150),
            DailyReading("2026-12-15", 90),
            DailyReading("2026-12-11", 60),
            DailyReading("2026-12-10", 600)
        )

        val summary = ReadingLedger.recentSummary(days, "2026-12-17", windowDays = 7)

        assertEquals(2L, summary.todayMinutes)
        assertEquals(5L, summary.weekMinutes)
        assertEquals(3, summary.activeDays)
        assertEquals(7, summary.dailyMinutes.size)
        assertEquals("2026-12-11", summary.dailyMinutes.first().day)
        assertEquals("2026-12-17", summary.dailyMinutes.last().day)
        assertEquals(1L, summary.dailyMinutes.first().minutes)
        assertEquals(2L, summary.dailyMinutes.last().minutes)
    }

    @Test fun recentSummaryHandlesMalformedDateGracefully() {
        val summary = ReadingLedger.recentSummary(listOf(DailyReading("2026-12-17", 120)), "bad-date")
        assertEquals(0L, summary.todayMinutes)
        assertEquals(0L, summary.weekMinutes)
        assertEquals(0, summary.activeDays)
        assertEquals(0, summary.dailyMinutes.size)
    }

    @Test fun recentSummaryTracksCustomDailyGoalCompletion() {
        val days = listOf(DailyReading("2026-12-17", 1800))
        val summary = ReadingLedger.recentSummary(days, "2026-12-17", windowDays = 7, dailyGoalMinutes = 30)
        assertEquals(30, summary.dailyGoalMinutes)
        assertEquals(1f, summary.todayGoalFraction)
        org.junit.Assert.assertTrue(summary.goalReachedToday)

        val higherGoal = ReadingLedger.recentSummary(days, "2026-12-17", windowDays = 7, dailyGoalMinutes = 60)
        assertEquals(60, higherGoal.dailyGoalMinutes)
        assertEquals(0.5f, higherGoal.todayGoalFraction)
        org.junit.Assert.assertFalse(higherGoal.goalReachedToday)
    }

    @Test fun crossedDailyGoalTriggersOnlyOnFirstTransitionToReached() {
        val before = listOf(DailyReading("2026-12-19", 840))
        val stillShort = ReadingLedger.add(before, "2026-12-19", 30)
        val reached = ReadingLedger.add(stillShort, "2026-12-19", 30)
        val alreadyReached = ReadingLedger.add(reached, "2026-12-19", 120)

        org.junit.Assert.assertFalse(ReadingLedger.crossedDailyGoal(before, stillShort, "2026-12-19", 15))
        org.junit.Assert.assertTrue(ReadingLedger.crossedDailyGoal(stillShort, reached, "2026-12-19", 15))
        org.junit.Assert.assertFalse(ReadingLedger.crossedDailyGoal(reached, alreadyReached, "2026-12-19", 15))
        org.junit.Assert.assertFalse(ReadingLedger.crossedDailyGoal(emptyList(), reached, "2026-12-20", 15))
    }
}
