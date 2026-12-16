package com.watchreader.device

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

class GearVibration(private val vibrator: Vibrator, threshold: Int) {
    private val ticks = DistanceTick(threshold.coerceAtLeast(1))
    fun onConsumed(pixels: Int) {
        if (ticks.consume(pixels) == 0 || !vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(7L, 55)) else @Suppress("DEPRECATION") vibrator.vibrate(7L)
    }
}
