package com.watchreader

import com.watchreader.core.Book
import com.watchreader.core.DailyReading
import com.watchreader.core.LibraryState
import com.watchreader.core.StateCodec
import org.junit.Assert.assertThrows
import org.junit.Assert.assertNotEquals
import org.junit.Test

class StateCodecCorruptionTest {
    @Test fun malformedSnapshotIsNotInterpretedAsAnEmptyLibrary() {
        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode("{broken")
        }
    }

    @Test fun incompleteSnapshotIsNotInterpretedAsAnEmptyLibrary() {
        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode("""{"version":1}""")
        }
    }

    @Test fun unrecognizedPreferenceEnumIsNotSilentlyReplacedWithDefault() {
        val encoded = StateCodec.encode(LibraryState())
        val corrupted = encoded.replace("\"display\":\"SYSTEM\"", "\"display\":\"UNKNOWN\"")
        assertNotEquals(encoded, corrupted)

        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode(corrupted)
        }
    }

    @Test fun bookIdentifierCannotEscapeTheLibraryDirectory() {
        val state = LibraryState(
            books = listOf(Book("../outside", "Outside", format = "TXT", bytes = 1, characters = 1, chapters = 1))
        )

        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode(StateCodec.encode(state))
        }
    }

    @Test fun outOfRangePreferencesAreNotSilentlyClamped() {
        val encoded = StateCodec.encode(LibraryState())
        val corrupted = encoded.replace("\"textSize\":17", "\"textSize\":99")
        assertNotEquals(encoded, corrupted)

        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode(corrupted)
        }
    }

    @Test fun readingProgressCannotExceedBookLength() {
        val state = LibraryState(
            books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1, progress = 5))
        )

        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode(StateCodec.encode(state))
        }
    }

    @Test fun excessiveReadingHistoryIsNotSilentlyTruncated() {
        val days = (1..91).map { day ->
            DailyReading("2026-12-${day.toString().padStart(2, '0')}", 60)
        }

        assertThrows(IllegalArgumentException::class.java) {
            StateCodec.decode(StateCodec.encode(LibraryState(days = days)))
        }
    }

    @Test fun outOfRangeExtendedPreferencesAreRejected() {
        val encoded = StateCodec.encode(LibraryState())
        val badGoal = encoded.replace("\"dailyGoalMinutes\":15", "\"dailyGoalMinutes\":999")
        assertNotEquals(encoded, badGoal)
        assertThrows(IllegalArgumentException::class.java) { StateCodec.decode(badGoal) }

        val badAlign = encoded.replace("\"textAlign\":\"START\"", "\"textAlign\":\"CENTER\"")
        assertNotEquals(encoded, badAlign)
        assertThrows(IllegalArgumentException::class.java) { StateCodec.decode(badAlign) }
    }
}
