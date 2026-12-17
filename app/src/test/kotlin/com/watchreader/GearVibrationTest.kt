package com.watchreader

import com.watchreader.device.GearVibration
import org.junit.Assert.assertEquals
import org.junit.Test

class GearVibrationTest {
    @Test
    fun scrollFeedbackFollowsConsumedDistanceAndCarriesRemainders() {
        val scrollTicks = mutableListOf<Int>()
        val focusTicks = mutableListOf<Int>()
        val gear = GearVibration(24, { scrollTicks += it }, { focusTicks += 1 })

        gear.onConsumed(23)
        gear.onConsumed(1)
        gear.onConsumed(79)
        gear.onConsumed(-12)
        gear.onConsumed(-19)

        assertEquals(listOf(1, 3, 1), scrollTicks)
        assertEquals(emptyList<Int>(), focusTicks)
    }

    @Test
    fun focusFeedbackIsDistinctAndResetsScrollCarry() {
        val scrollTicks = mutableListOf<Int>()
        val focusTicks = mutableListOf<Int>()
        val gear = GearVibration(24, { scrollTicks += it }, { focusTicks += 1 })

        gear.onConsumed(23)
        gear.onFocusStep()
        gear.onConsumed(1)

        assertEquals(emptyList<Int>(), scrollTicks)
        assertEquals(listOf(1), focusTicks)
    }
}
