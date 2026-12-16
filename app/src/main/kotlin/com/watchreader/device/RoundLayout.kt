package com.watchreader.device

import kotlin.math.min

data class SafeInsets(val horizontal: Float, val top: Float, val bottom: Float)

object RoundLayout {
    fun insets(widthDp: Float, heightDp: Float, round: Boolean = true): SafeInsets {
        if (!round) return SafeInsets(20f, 18f, 24f)
        val side = min(widthDp, heightDp) * 0.073f
        val top = min(heightDp * 0.12f, 52f).coerceAtLeast(44f)
        val bottom = min(heightDp * 0.14f, 64f).coerceAtLeast(56f)
        return SafeInsets(side, top, bottom)
    }
}
