package com.watchreader

import com.watchreader.app.ReaderResume
import com.watchreader.core.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderResumeTest {
    private val books = listOf(
        Book("book-1", "One", format = "TXT", bytes = 1, characters = 1, chapters = 1),
        Book("book-2", "Two", format = "TXT", bytes = 1, characters = 1, chapters = 1)
    )

    @Test fun existingRequestedBookTakesPriority() {
        assertEquals("book-1", ReaderResume.resolveBookId("book-1", books))
    }

    @Test fun deletedRequestedBookDoesNotFallBackToLastBook() {
        assertNull(ReaderResume.resolveBookId("deleted", books))
    }

    @Test fun missingRequestedBookDoesNotRestoreLastBook() {
        assertNull(ReaderResume.resolveBookId(null, books))
    }
}
