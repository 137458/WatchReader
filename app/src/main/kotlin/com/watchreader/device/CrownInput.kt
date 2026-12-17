package com.watchreader.device

import kotlin.math.abs
import kotlin.math.roundToInt

object CrownInput {
    fun raw(rotarySource: Boolean, pointerSource: Boolean, scroll: Float, vertical: Float): Float {
        if (rotarySource && scroll != 0f) return scroll
        if (pointerSource && vertical != 0f) return -vertical
        return if (scroll != 0f) scroll else vertical
    }

    fun pixels(raw: Float, systemFactor: Float): Int {
        if (raw == 0f) return 0
        val value = (raw * systemFactor * 0.5f).roundToInt()
        return if (value == 0) if (raw > 0) 1 else -1 else value
    }

    fun focusPixels(raw: Float, systemFactor: Float): Float =
        raw * systemFactor

    fun scrollTarget(current: Int, maximum: Int, pixels: Int): Int =
        (current.toLong() + pixels).coerceIn(0L, maximum.coerceAtLeast(0).toLong()).toInt()
}

class DistanceTick(private val threshold: Int) {
    private var carry = 0
    fun consume(actualPixels: Int): Int {
        if (actualPixels == 0) return 0
        carry += actualPixels
        var ticks = 0
        while (abs(carry) >= threshold) {
            ticks += if (carry > 0) 1 else -1
            carry += if (carry > 0) -threshold else threshold
        }
        return ticks
    }
    fun reset() { carry = 0 }
}

class RateDamper(private val threshold: Int = 2, private val windowMs: Long = 120) {
    private var value = 0f
    private var last = 0L
    fun step(delta: Float, now: Long): Int {
        if (now - last > windowMs) value = 0f
        last = now
        value += delta
        if (abs(value) < threshold) return 0
        val result = value.toInt().coerceIn(-3, 3)
        value -= result
        return result
    }
}
