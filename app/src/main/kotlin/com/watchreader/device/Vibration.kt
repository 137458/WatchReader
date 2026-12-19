package com.watchreader.device

import android.os.Handler
import kotlin.math.abs

internal class ReplacePendingHaptic(
    private val handler: Handler,
    perform: () -> Unit
) {
    private val tick = Runnable(perform)

    fun request() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun cancel() {
        handler.removeCallbacks(tick)
    }
}

class GearVibration(
    threshold: Int,
    private val playScrollTicks: (Int) -> Unit,
    private val playFocusTick: () -> Unit
) {
    private val ticks = DistanceTick(threshold.coerceAtLeast(1))
    fun onConsumed(pixels: Int) {
        val count = abs(ticks.consume(pixels))
        if (count > 0) playScrollTicks(count)
    }

    fun onFocusStep() {
        ticks.reset()
        playFocusTick()
    }

    fun reset() {
        ticks.reset()
    }
}
