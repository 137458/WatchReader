package com.watchreader

import com.watchreader.reading.ReaderWindow
import com.watchreader.reading.WindowShiftDirection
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

    @Test fun preloadsOrShiftsOnlyNearUncoveredWindowEdgesWithSafeOverlapBuffer() {
        val total = 50_000
        // 短文不切窗
        assertFalse(ReaderWindow.shouldPreloadOrShift(0, 8_000, 7_500, 8_000))
        // 首页顶部不向前切窗
        assertFalse(ReaderWindow.shouldPreloadOrShift(0, 12_000, 100, total))
        // 末页底部不向后切窗
        assertFalse(ReaderWindow.shouldPreloadOrShift(38_000, 12_000, 49_800, total))
        // 中间窗口中部安全区不切窗
        assertFalse(ReaderWindow.shouldPreloadOrShift(14_000, 12_000, 20_000, total))

        // 靠近中间窗口上边缘（距离 windowStart <= edgeBuffer）触发 BACKWARD
        assertTrue(ReaderWindow.shouldPreloadOrShift(14_000, 12_000, 15_000, total, edgeBuffer = 1_500))
        assertEquals(
            WindowShiftDirection.BACKWARD,
            ReaderWindow.detectShiftDirection(14_000, 12_000, 15_000, total, edgeBuffer = 1_500)
        )

        // 靠近中间窗口下边缘（距离 windowEnd <= edgeBuffer）触发 FORWARD
        assertTrue(ReaderWindow.shouldPreloadOrShift(14_000, 12_000, 25_000, total, edgeBuffer = 1_500))
        assertEquals(
            WindowShiftDirection.FORWARD,
            ReaderWindow.detectShiftDirection(14_000, 12_000, 25_000, total, edgeBuffer = 1_500)
        )

        // 切窗后在锚点周围保留重叠安全缓冲区，防止长段丢失视觉焦点
        val plan = ReaderWindow.planWindowShift(
            windowStart = 14_000,
            projectionSourceEndOffset = 12_000,
            currentOffset = 25_000,
            documentLength = total,
            edgeBuffer = 1_500,
            overlap = 4_000
        )
        assertTrue(plan.shouldShift)
        assertEquals(WindowShiftDirection.FORWARD, plan.direction)
        assertEquals(25_000, plan.anchorOffset)
        assertEquals(21_000, plan.nextWindowStart)
        assertTrue("新窗口应与锚点前方保留至少 4000 字符重叠缓冲", plan.anchorOffset - plan.nextWindowStart >= 4_000)
        assertTrue("新窗口锚点不应再触发反向或前向边缘重切", !ReaderWindow.shouldPreloadOrShift(plan.nextWindowStart, 12_000, plan.anchorOffset, total, edgeBuffer = 1_500))
    }
}
