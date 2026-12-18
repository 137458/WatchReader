package com.watchreader.device

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

data class SafeInsets(val horizontal: Float, val top: Float, val bottom: Float)

object RoundLayout {
    fun insets(widthDp: Float, heightDp: Float, round: Boolean = true): SafeInsets {
        if (!round) return SafeInsets(20f, 18f, 24f)
        val top = min(heightDp * 0.12f, 52f).coerceAtLeast(44f)
        val bottom = min(heightDp * 0.14f, 64f).coerceAtLeast(56f)
        val radius = min(widthDp, heightDp) / 2f
        val topY = top.coerceIn(0f, heightDp)
        val bottomY = (heightDp - bottom).coerceIn(0f, heightDp)
        val safeWidth = min(chordWidth(widthDp, heightDp, radius, topY), chordWidth(widthDp, heightDp, radius, bottomY))
        val side = ((widthDp - safeWidth) / 2f).coerceAtLeast(0f)
        return SafeInsets(side, top, bottom)
    }

    fun readingHorizontalDp(widthDp: Float, heightDp: Float, round: Boolean = true): Float {
        if (!round) return 20f
        return (insets(widthDp, heightDp, round).horizontal * 0.62f).coerceAtLeast(14f)
    }

    private fun chordWidth(width: Float, height: Float, radius: Float, y: Float): Float {
        val distance = abs(y - height / 2f)
        if (distance >= radius) return 0f
        return min(width, 2f * sqrt(radius * radius - distance * distance))
    }
}
