package com.watchreader

import com.watchreader.ui.CrownScrollFeedback
import org.junit.Assert.assertEquals
import org.junit.Test

class CrownScalingListTest {
    @Test fun feedbackUsesConsumedPixelsInsteadOfRequestedPixels() {
        assertEquals(4, CrownScrollFeedback.vibrationPixels(3.6f, enabled = true))
        assertEquals(-2, CrownScrollFeedback.vibrationPixels(-1.6f, enabled = true))
    }

    @Test fun disabledHapticsProduceNoFeedback() {
        assertEquals(0, CrownScrollFeedback.vibrationPixels(12f, enabled = false))
    }

    @Test fun noConsumedMovementProducesNoFeedback() {
        assertEquals(0, CrownScrollFeedback.vibrationPixels(0f, enabled = true))
    }
}
