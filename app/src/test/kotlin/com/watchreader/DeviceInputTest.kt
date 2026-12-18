package com.watchreader

import com.watchreader.device.CrownInput
import com.watchreader.device.DistanceTick
import com.watchreader.device.RoundLayout
import org.junit.Assert.*
import org.junit.Test

class DeviceInputTest {
    @Test fun pointerCrownReversesVerticalAxis() {
        assertEquals(-2f, CrownInput.raw(false, true, 0f, 2f), 0f)
        assertEquals(-1, CrownInput.pixels(-2f, 1f))
    }

    @Test fun rotarySourceUsesScrollAxis() {
        assertEquals(3f, CrownInput.raw(true, false, 3f, -4f), 0f)
        assertEquals(2, CrownInput.pixels(3f, 1f))
    }

    @Test fun minimumOnePixelKeepsSmallTurnsAlive() {
        assertEquals(1, CrownInput.pixels(0.1f, 1f))
        assertEquals(-1, CrownInput.pixels(-0.1f, 1f))
    }

    @Test fun halfDampingRoundsEachEventAndKeepsOnePixelFloor() {
        assertEquals(2, CrownInput.pixels(3f, 1f))
        assertEquals(-1, CrownInput.pixels(-1f, 1f))
    }

    @Test fun scrollUsesNormalizedPixelsAndClampsBothEdges() {
        assertEquals(105, CrownInput.scrollTarget(100, 1000, 5))
        assertEquals(0, CrownInput.scrollTarget(2, 100, -5))
        assertEquals(100, CrownInput.scrollTarget(95, 100, 10))
        assertEquals(Int.MAX_VALUE, CrownInput.scrollTarget(Int.MAX_VALUE - 1, Int.MAX_VALUE, 100))
        assertEquals(0, CrownInput.scrollTarget(10, Int.MAX_VALUE, Int.MIN_VALUE))
    }

    @Test fun distanceTicksCarryRemainderAndReverse() {
        val gate = DistanceTick(24)
        assertEquals(0, gate.consume(23))
        assertEquals(1, gate.consume(1))
        assertEquals(0, gate.consume(-12))
        assertEquals(-1, gate.consume(-12))
    }

    @Test fun roundSafeAreaStaysWithinRecordedBands() {
        val insets = RoundLayout.insets(466f, 466f)
        assertTrue(insets.top in 44f..52f)
        assertTrue(insets.bottom in 56f..64f)
        assertTrue(insets.horizontal >= 30f)
    }

    @Test fun roundSafeAreaUsesCurrentSmallerWindowDimensions() {
        val insets = RoundLayout.insets(240f, 240f)

        assertEquals(27.13f, insets.horizontal, 0.02f)
        assertEquals(44f, insets.top, 0f)
        assertEquals(56f, insets.bottom, 0f)
    }

    @Test fun roundSafeAreaFitsTheNarrowestCircleChordInContentBand() {
        val insets = RoundLayout.insets(233f, 233f)

        assertEquals(25.31f, insets.horizontal, 0.02f)
    }

    @Test fun rectangularScreenUsesNonRoundInsets() {
        assertEquals(
            com.watchreader.device.SafeInsets(20f, 18f, 24f),
            RoundLayout.insets(320f, 240f, round = false)
        )
    }

    @Test fun readingHorizontalInsetUnlocksWiderMiddleChordWhileKeepingSafeMargin() {
        val full = RoundLayout.insets(233f, 233f, round = true)
        val body = RoundLayout.readingHorizontalDp(233f, 233f, round = true)
        assertTrue(body < full.horizontal)
        assertTrue(body >= 14f)
        assertEquals(20f, RoundLayout.readingHorizontalDp(320f, 240f, round = false), 0f)
    }

    @Test fun listAndArcEdgeInsetsScaleFromRoundGeometry() {
        val full = RoundLayout.insets(233f, 233f, round = true)
        val listSide = RoundLayout.listHorizontalDp(233f, 233f, round = true)
        val topArcSide = RoundLayout.arcEdgeHorizontalDp(233f, 233f, 22f, round = true)
        val bottomArcSide = RoundLayout.arcEdgeHorizontalDp(233f, 233f, 32f, round = true)
        assertTrue(listSide in 12f..18f)
        assertTrue(listSide < full.horizontal)
        assertTrue(topArcSide > bottomArcSide)
        assertTrue(bottomArcSide > listSide)
        assertEquals(16f, RoundLayout.listHorizontalDp(320f, 240f, round = false), 0f)
    }

    @Test fun bandHorizontalInsetUsesNarrowestChordAndFallsBackOnRectangles() {
        val nearTopBand = RoundLayout.bandHorizontalDp(233f, 233f, topYDp = 18f, bottomYDp = 34f, minMarginDp = 18f, round = true)
        val equatorBand = RoundLayout.bandHorizontalDp(233f, 233f, topYDp = 100f, bottomYDp = 132f, minMarginDp = 18f, round = true)
        assertTrue("top arc band ($nearTopBand) should inset deeper than equator ($equatorBand)", nearTopBand > equatorBand)
        assertEquals(18f, equatorBand, 0.01f)
        assertEquals(22f, RoundLayout.bandHorizontalDp(320f, 240f, topYDp = 10f, bottomYDp = 30f, minMarginDp = 22f, round = false), 0f)
    }
}
