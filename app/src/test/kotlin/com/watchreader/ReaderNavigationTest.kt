package com.watchreader

import com.watchreader.app.ReaderNavigation
import com.watchreader.app.ReaderPage
import com.watchreader.app.ReaderTapInput
import com.watchreader.core.TapMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderNavigationTest {
    @Test
    fun shelfDoesNotDismissTheApplication() {
        assertNull(ReaderNavigation.backTarget(ReaderPage.SHELF))
    }

    @Test
    fun readerReturnsToShelf() {
        assertEquals(ReaderPage.SHELF, ReaderNavigation.backTarget(ReaderPage.READER))
    }

    @Test
    fun readingToolsReturnToReader() {
        listOf(ReaderPage.CHAPTERS, ReaderPage.BOOKMARKS, ReaderPage.RSVP).forEach { page ->
            assertEquals(ReaderPage.READER, ReaderNavigation.backTarget(page))
        }
    }

    @Test
    fun topLevelToolsReturnToShelf() {
        listOf(ReaderPage.SEARCH, ReaderPage.SETTINGS, ReaderPage.TRANSFER).forEach { page ->
            assertEquals(ReaderPage.SHELF, ReaderNavigation.backTarget(page))
        }
    }

    @Test
    fun tapNavigationSplitsTheActualContentViewport() {
        assertEquals(-1, ReaderTapInput.direction(TapMode.LEFT_RIGHT, 20f, 20f, 100f, 80f))
        assertEquals(1, ReaderTapInput.direction(TapMode.LEFT_RIGHT, 70f, 20f, 100f, 80f))
        assertEquals(-1, ReaderTapInput.direction(TapMode.VERTICAL, 20f, 20f, 80f, 100f))
        assertEquals(1, ReaderTapInput.direction(TapMode.VERTICAL, 20f, 70f, 80f, 100f))
    }
}
