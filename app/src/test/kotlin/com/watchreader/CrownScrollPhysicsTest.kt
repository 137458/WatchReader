package com.watchreader

import com.watchreader.device.CrownInertiaTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrownScrollPhysicsTest {
    @Test
    fun singleSlowNotchDoesNotTriggerFlingVelocity() {
        val tracker = CrownInertiaTracker()
        val sample = tracker.record(deltaPx = 12f, timestampMs = 1000L)
        assertFalse(sample.reversed)
        assertEquals(0f, tracker.flingVelocity(nowMs = 1050L), 0.01f)
    }

    @Test
    fun rapidRepeatedNotchesBuildPositiveFlingVelocityWithinCap() {
        val tracker = CrownInertiaTracker()
        tracker.record(24f, 1000L)
        tracker.record(28f, 1018L)
        tracker.record(32f, 1036L)
        tracker.record(36f, 1054L)

        val velocity = tracker.flingVelocity(nowMs = 1070L)
        assertTrue("expected positive fling velocity > 500, got $velocity", velocity > 500f)
        assertTrue("expected velocity capped <= ${CrownInertiaTracker.MAX_VELOCITY_PX_PER_SEC}, got $velocity", velocity <= CrownInertiaTracker.MAX_VELOCITY_PX_PER_SEC)
    }

    @Test
    fun rapidUpwardNotchesBuildNegativeFlingVelocity() {
        val tracker = CrownInertiaTracker()
        tracker.record(-26f, 2000L)
        tracker.record(-30f, 2016L)
        tracker.record(-34f, 2032L)

        val velocity = tracker.flingVelocity(nowMs = 2048L)
        assertTrue("expected negative fling velocity < -500, got $velocity", velocity < -500f)
        assertTrue("expected velocity capped >= -${CrownInertiaTracker.MAX_VELOCITY_PX_PER_SEC}, got $velocity", velocity >= -CrownInertiaTracker.MAX_VELOCITY_PX_PER_SEC)
    }

    @Test
    fun reversingDirectionResetsPriorMomentumImmediately() {
        val tracker = CrownInertiaTracker()
        tracker.record(30f, 1000L)
        tracker.record(30f, 1015L)
        tracker.record(30f, 1030L)
        assertTrue(tracker.flingVelocity(1045L) > 500f)

        val reverseSample = tracker.record(-18f, 1046L)
        assertTrue(reverseSample.reversed)
        assertEquals(0f, tracker.flingVelocity(1055L), 0.01f)
    }

    @Test
    fun staleSamplesExpireAfterIdleGap() {
        val tracker = CrownInertiaTracker()
        tracker.record(30f, 1000L)
        tracker.record(30f, 1015L)
        tracker.record(30f, 1030L)

        assertEquals(0f, tracker.flingVelocity(nowMs = 1350L), 0.01f)
    }
}
