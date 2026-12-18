package com.watchreader

import com.watchreader.ui.SwipeBackPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeBackTest {
    @Test fun rightwardHorizontalGestureDismissesAtThreshold() {
        assertTrue(SwipeBackPolicy.shouldDismiss(60f, 12f, 240f))
        assertTrue(SwipeBackPolicy.shouldDismiss(117f, 20f, 466f))
    }

    @Test fun leftwardOrMostlyVerticalGestureDoesNotDismiss() {
        assertFalse(SwipeBackPolicy.shouldDismiss(-100f, 0f, 240f))
        assertFalse(SwipeBackPolicy.shouldDismiss(80f, 85f, 240f))
        assertFalse(SwipeBackPolicy.shouldDismiss(59f, 0f, 240f))
    }

    @Test fun progressTracksRightwardDragAndStaysWithinPageBounds() {
        assertEquals(0f, SwipeBackPolicy.progress(-24f, 240f), 0f)
        assertEquals(0.5f, SwipeBackPolicy.progress(120f, 240f), 0f)
        assertEquals(1f, SwipeBackPolicy.progress(360f, 240f), 0f)
    }

    @Test fun canStartFromEdgeAllowsLeftEdgeAndRejectsContentArea() {
        assertEquals(43.2f, SwipeBackPolicy.edgeThresholdPx(240f, 32f), 0.01f)
        assertTrue(SwipeBackPolicy.canStartFromEdge(0f, 240f, 32f))
        assertTrue(SwipeBackPolicy.canStartFromEdge(43f, 240f, 32f))
        assertFalse(SwipeBackPolicy.canStartFromEdge(44f, 240f, 32f))
        assertFalse(SwipeBackPolicy.canStartFromEdge(120f, 240f, 32f))

        assertEquals(83.88f, SwipeBackPolicy.edgeThresholdPx(466f, 64f), 0.01f)
        assertTrue(SwipeBackPolicy.canStartFromEdge(80f, 466f, 64f))
        assertFalse(SwipeBackPolicy.canStartFromEdge(100f, 466f, 64f))
        assertFalse(SwipeBackPolicy.canStartFromEdge(-1f, 240f, 32f))
        assertFalse(SwipeBackPolicy.canStartFromEdge(10f, 0f, 32f))
    }

    @Test fun shouldConsumeHorizontalDragOnlyConsumesRightwardEdgeDrag() {
        assertTrue(SwipeBackPolicy.shouldConsumeHorizontalDrag(16f, 24f, 4f, 240f, 32f))
        assertFalse(SwipeBackPolicy.shouldConsumeHorizontalDrag(16f, -24f, 4f, 240f, 32f))
        assertFalse(SwipeBackPolicy.shouldConsumeHorizontalDrag(16f, 10f, 20f, 240f, 32f))
        assertFalse(SwipeBackPolicy.shouldConsumeHorizontalDrag(120f, 40f, 4f, 240f, 32f))
    }
}
