package com.watchreader

import com.watchreader.reading.ReaderWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderWindowTest {
    @Test fun readingInTheMiddleKeepsPrecedingTextAvailable() {
        assertEquals(14000, ReaderWindow.startFor(20000, 50000))
        assertEquals(2000, ReaderWindow.startFor(8000, 50000))
    }

    @Test fun firstAndLastWindowsStayWithinTheDocument() {
        assertEquals(0, ReaderWindow.startFor(100, 50000))
        assertEquals(38000, ReaderWindow.startFor(49900, 50000))
        assertEquals(38000, ReaderWindow.startFor(Int.MAX_VALUE, 50000))
        assertEquals(0, ReaderWindow.startFor(Int.MIN_VALUE, 50000))
    }

    @Test fun shortAndEmptyDocumentsStartAtZero() {
        assertEquals(0, ReaderWindow.startFor(7000, 10000))
        assertEquals(0, ReaderWindow.startFor(12000, 12000))
        assertEquals(0, ReaderWindow.startFor(0, 0))
        assertEquals(0, ReaderWindow.startFor(100, -1))
    }
}
