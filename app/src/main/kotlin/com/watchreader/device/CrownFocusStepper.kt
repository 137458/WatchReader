package com.watchreader.device

class CrownFocusStepper {
    private var remainderPx = 0f

    fun consume(deltaPx: Float, currentIndex: Int, itemCount: Int): Int {
        if (itemCount <= 0) {
            remainderPx = 0f
            return currentIndex
        }
        if (itemCount == 1) {
            remainderPx = 0f
            return 0
        }

        val index = ((currentIndex.toLong() % itemCount + itemCount) % itemCount).toInt()
        if (!deltaPx.isFinite()) return index

        remainderPx += deltaPx.coerceIn(-MAX_EVENT_DELTA_PX, MAX_EVENT_DELTA_PX)
        val step = when {
            remainderPx >= STEP_THRESHOLD_PX -> 1
            remainderPx <= -STEP_THRESHOLD_PX -> -1
            else -> 0
        }
        if (step == 0) return index

        remainderPx -= step * STEP_THRESHOLD_PX
        return ((index.toLong() + step + itemCount) % itemCount).toInt()
    }

    private companion object {
        const val MAX_EVENT_DELTA_PX = 79f
        const val STEP_THRESHOLD_PX = 120f
    }
}
