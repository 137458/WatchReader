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
}
