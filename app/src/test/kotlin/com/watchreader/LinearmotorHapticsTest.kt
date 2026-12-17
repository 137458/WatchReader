package com.watchreader

import android.os.Handler
import android.os.Looper
import com.watchreader.device.OppoCrownHapticPattern
import com.watchreader.device.ReplacePendingHaptic
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@LooperMode(LooperMode.Mode.PAUSED)
class LinearmotorHapticsTest {
    @Test
    fun crownTickUsesTheSystemSettingsWaveform() {
        assertEquals(302, OppoCrownHapticPattern.EFFECT_TYPE)
        assertEquals(2, OppoCrownHapticPattern.STRENGTH)
        assertEquals(false, OppoCrownHapticPattern.LOOP)
    }

    @Test
    fun rapidCrownTicksReplaceThePendingSystemVibration() {
        var vibrations = 0
        val looper = Looper.getMainLooper()
        val tick = ReplacePendingHaptic(Handler(looper)) { vibrations++ }

        tick.request()
        tick.request()

        assertEquals(0, vibrations)
        Shadows.shadowOf(looper).idle()
        assertEquals(1, vibrations)
    }
}
