package com.watchreader

import com.watchreader.reading.ReaderWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun scrollingToBottomOfFinalWindowReachesFullDocumentLength() {
        assertTrue(ReaderWindow.coversDocumentEnd(windowStart = 38000, projectionSourceEndOffset = 12000, documentLength = 50000))
        assertFalse(ReaderWindow.coversDocumentEnd(windowStart = 14000, projectionSourceEndOffset = 12000, documentLength = 50000))

        // 到达末窗底部，突破视口首行偏移，直接推进到全书终点以达到 100% 完读
        assertEquals(
            50000,
            ReaderWindow.resolveScrollOffset(
                windowStart = 38000,
                lineStartSourceOffset = 11200,
                scrollY = 2400,
                maxScroll = 2400,
                windowCoversEnd = true,
                documentLength = 50000
            )
        )

        // 中间窗口即使滚动到该窗底部，也不应误判完读
        assertEquals(
            25200,
            ReaderWindow.resolveScrollOffset(
                windowStart = 14000,
                lineStartSourceOffset = 11200,
                scrollY = 2400,
                maxScroll = 2400,
                windowCoversEnd = false,
                documentLength = 50000
            )
        )

        // 短文且已处于末尾时，重新打开保持完读偏移不被 0 覆盖
        assertEquals(
            500,
            ReaderWindow.resolveScrollOffset(
                windowStart = 0,
                lineStartSourceOffset = 0,
                scrollY = 0,
                maxScroll = 0,
                windowCoversEnd = true,
                documentLength = 500,
                currentOffset = 500
            )
        )
    }
}
