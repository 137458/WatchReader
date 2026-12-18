package com.watchreader.reading

import org.junit.Assert.*
import org.junit.Test

class AutoScrollEngineTest {
    @Test fun accumulatesFractionalPixelsAcrossFramesAtLowSpeed() {
        val engine = AutoScrollEngine(initialSpeed = 12, densityScale = 1f)
        engine.start()
        assertTrue(engine.isRunning)

        // 12 px/s * 16 ms = 0.192 px/frame -> 前5帧累计 0.96 (< 1.0), 第6帧达 1.152 (>= 1.0)
        var totalScrolled = 0
        val deltas = (1..6).map {
            val step = engine.step(deltaMillis = 16L, scrollY = totalScrolled, maxScroll = 1000, windowCoversEnd = true)
            totalScrolled += step.deltaPx
            step.deltaPx
        }

        assertEquals(listOf(0, 0, 0, 0, 0, 1), deltas)
        assertEquals(1, totalScrolled)
        assertTrue(engine.fractionalRemainder in 0.14f..0.17f)
        assertTrue(engine.isRunning)
    }

    @Test fun stopsAutomaticallyAtDocumentEndAndClampsFinalDelta() {
        val engine = AutoScrollEngine(initialSpeed = 100, densityScale = 1f)
        engine.start()

        // 100 px/s * 50ms = 5px, 距离底部只剩 3px
        val step = engine.step(deltaMillis = 50L, scrollY = 97, maxScroll = 100, windowCoversEnd = true)

        assertEquals(3, step.deltaPx)
        assertTrue(step.reachedEnd)
        assertFalse(step.isRunning)
        assertFalse(engine.isRunning)
        assertEquals(0f, engine.fractionalRemainder, 0.0001f)
    }

    @Test fun staysRunningWhenReachingNonTerminalWindowBottom() {
        val engine = AutoScrollEngine(initialSpeed = 60, densityScale = 1f)
        engine.start()

        val step = engine.step(deltaMillis = 50L, scrollY = 500, maxScroll = 500, windowCoversEnd = false)

        assertEquals(0, step.deltaPx)
        assertFalse(step.reachedEnd)
        assertTrue(step.isRunning)
        assertTrue(engine.isRunning)
    }

    @Test fun resetsImmediatelyOnUserInteractionOrLifecyclePause() {
        val engine = AutoScrollEngine(initialSpeed = 12, densityScale = 1f)
        engine.start()
        engine.step(deltaMillis = 40L, scrollY = 0, maxScroll = 500) // 0.48 px 余额
        assertTrue(engine.fractionalRemainder > 0.4f)

        engine.onUserInteraction()
        assertFalse(engine.isRunning)
        assertEquals(0f, engine.fractionalRemainder, 0.0001f)
        assertEquals(0, engine.step(deltaMillis = 40L, scrollY = 0, maxScroll = 500).deltaPx)

        engine.start()
        engine.step(deltaMillis = 40L, scrollY = 0, maxScroll = 500)
        engine.onLifecyclePause()
        assertFalse(engine.isRunning)
        assertEquals(0f, engine.fractionalRemainder, 0.0001f)
    }

    @Test fun clampsSpeedBoundsAndLargeFrameDelaySpikes() {
        val low = AutoScrollEngine(initialSpeed = 2, densityScale = 1f)
        assertEquals(12, low.speed)

        val high = AutoScrollEngine(initialSpeed = 300, densityScale = 1f)
        assertEquals(120, high.speed)
        high.start()

        // 5000ms 卡顿限幅到 MAX_FRAME_MILLIS (100ms) -> 120 * 0.1 = 12px
        val step = high.step(deltaMillis = 5000L, scrollY = 0, maxScroll = 1000)
        assertEquals(12, step.deltaPx)
    }
}
