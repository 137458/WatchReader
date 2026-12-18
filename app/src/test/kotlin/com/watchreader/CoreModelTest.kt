package com.watchreader

import com.watchreader.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreModelTest {
    @Test fun boundedPreferencesClampUnsafeValues() {
        val p = Preferences(textSize = 99, lineSpacing = -1f, readingSpeed = 5000).bounded()
        assertEquals(26, p.textSize)
        assertEquals(1f, p.lineSpacing)
        assertEquals(900, p.readingSpeed)
    }

    @Test fun stateCodecRoundTripsBookmarksAndPreferences() {
        val state = LibraryState(
            books = listOf(Book("a", "潮声", "作者", "TXT", "0".repeat(64), 12, 40, 7, bookmarks = listOf(Bookmark(offset = 8, label = "喜欢")))),
            preferences = Preferences(display = DisplayMode.DARK, font = FontMode.MONO, textSize = 22),
            days = listOf(DailyReading("2026-12-15", 120))
        )
        assertEquals(state, StateCodec.decode(StateCodec.encode(state)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidStateIsNotSilentlyReplacedWithAnEmptyLibrary() {
        StateCodec.decode("{broken")
    }

    @Test fun shelfSortOrdersRecentTitleAndProgress() {
        val books = listOf(
            Book("1", "B-Book", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 80, openedAt = 10L),
            Book("2", "A-Book", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 20, openedAt = 30L),
            Book("3", "C-Book", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 50, openedAt = 20L)
        )
        assertEquals(listOf("2", "3", "1"), BookSorting.sort(books, SortMode.RECENT).map { it.id })
        assertEquals(listOf("2", "1", "3"), BookSorting.sort(books, SortMode.TITLE).map { it.id })
        assertEquals(listOf("1", "3", "2"), BookSorting.sort(books, SortMode.PROGRESS).map { it.id })
    }
}
