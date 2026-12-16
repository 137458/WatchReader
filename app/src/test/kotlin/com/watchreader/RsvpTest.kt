package com.watchreader

import com.watchreader.reading.Rsvp
import com.watchreader.reading.RsvpCrownInput
import com.watchreader.reading.StrongDamper
import com.watchreader.reading.Token
import org.junit.Assert.*
import org.junit.Test

class RsvpTest {
    @Test fun punctuationAddsPause() {
        val tokens = Rsvp.tokenize("海风。 远方")
        assertTrue(Rsvp.millis(tokens[0], 300) > Rsvp.millis(tokens[1], 300))
    }

    @Test fun focusIndexCentersToken() {
        assertEquals(0, Rsvp.focusIndex(Token("海", 0, 1, 1f)))
        assertEquals(0, Rsvp.focusIndex(Token("海风", 0, 2, 1f)))
    }

    @Test fun strongDamperRequiresAccumulation() {
        val damper = StrongDamper()
        assertEquals(0, damper.step(1f, 100))
        assertTrue(damper.step(2f, 110) > 0)
    }

    @Test fun crownHapticsCanChangeWithoutResettingRateDamping() {
        val input = RsvpCrownInput()

        val enabled = input.consume(1f, 100, hapticsEnabled = true)
        val disabled = input.consume(2f, 110, hapticsEnabled = false)
        val reenabled = input.consume(1f, 120, hapticsEnabled = true)

        assertEquals(0, enabled.rateDelta)
        assertEquals(1, enabled.vibrationPixels)
        assertEquals(3, disabled.rateDelta)
        assertEquals(0, disabled.vibrationPixels)
        assertEquals(0, reenabled.rateDelta)
        assertEquals(1, reenabled.vibrationPixels)
    }
}
