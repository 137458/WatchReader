package com.watchreader

import com.watchreader.device.CrownFocusStepper
import org.junit.Assert.assertEquals
import org.junit.Test

class CrownFocusStepperTest {
    @Test
    fun crownEventsAreClampedAndMoveAtMostOneItem() {
        val stepper = CrownFocusStepper()
        var index = 0

        index = stepper.consume(1000f, index, 5)
        assertEquals(0, index)
        index = stepper.consume(1000f, index, 5)
        assertEquals(1, index)
        index = stepper.consume(1000f, index, 5)
        assertEquals(1, index)
        index = stepper.consume(3f, index, 5)
        assertEquals(2, index)

        val reverse = CrownFocusStepper()
        var reverseIndex = reverse.consume(-1000f, 0, 5)
        assertEquals(0, reverseIndex)
        reverseIndex = reverse.consume(-1000f, reverseIndex, 5)
        assertEquals(4, reverseIndex)
        reverseIndex = reverse.consume(-1000f, reverseIndex, 5)
        assertEquals(4, reverseIndex)
        reverseIndex = reverse.consume(-3f, reverseIndex, 5)
        assertEquals(3, reverseIndex)
    }

    @Test
    fun thresholdIsReachedAtExactlyOneHundredTwentyPixels() {
        val stepper = CrownFocusStepper()

        assertEquals(0, stepper.consume(79f, 0, 3))
        assertEquals(0, stepper.consume(40f, 0, 3))
        assertEquals(1, stepper.consume(1f, 0, 3))
    }

    @Test
    fun reversingDirectionFirstCancelsTheExistingRemainder() {
        val stepper = CrownFocusStepper()

        assertEquals(0, stepper.consume(79f, 0, 3))
        assertEquals(0, stepper.consume(40f, 0, 3))
        assertEquals(0, stepper.consume(-79f, 0, 3))
        assertEquals(0, stepper.consume(-79f, 0, 3))
        assertEquals(0, stepper.consume(-79f, 0, 3))
        assertEquals(2, stepper.consume(-2f, 0, 3))
    }

    @Test
    fun focusWrapsAtBothEnds() {
        val forward = CrownFocusStepper()
        assertEquals(2, forward.consume(79f, 2, 3))
        assertEquals(0, forward.consume(41f, 2, 3))

        val backward = CrownFocusStepper()
        assertEquals(0, backward.consume(-79f, 0, 3))
        assertEquals(2, backward.consume(-41f, 0, 3))
    }

    @Test
    fun emptyAndSingleItemListsDoNotMoveOrCarryInputForward() {
        val stepper = CrownFocusStepper()

        assertEquals(0, stepper.consume(79f, 0, 0))
        assertEquals(0, stepper.consume(79f, 0, 1))
        assertEquals(0, stepper.consume(79f, 0, 2))
    }
}
