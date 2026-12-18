package com.watchreader.reading

/**
 * 单帧自动滚屏步进结果。
 */
data class AutoScrollStep(
    val deltaPx: Int,
    val reachedEnd: Boolean,
    val isRunning: Boolean,
    val accumulatedFraction: Float
)

/**
 * 纯逻辑自动滚屏节拍与速度计算器。
 * 支持根据 `autoScrollSpeed` 档位（12..120）换算每帧像素步长并累积亚像素小数部分，
 * 触底自动停止，并在手势交互或生命周期切出时立即重置状态。
 */
class AutoScrollEngine(
    initialSpeed: Int = DEFAULT_SPEED,
    private val densityScale: Float = 1f
) {
    var speed: Int = initialSpeed.coerceIn(MIN_SPEED, MAX_SPEED)
        private set

    var isRunning: Boolean = false
        private set

    var fractionalRemainder: Float = 0f
        private set

    fun start() {
        isRunning = true
        fractionalRemainder = 0f
    }

    fun stop() {
        isRunning = false
        fractionalRemainder = 0f
    }

    fun reset() = stop()

    fun toggle(): Boolean {
        if (isRunning) stop() else start()
        return isRunning
    }

    fun updateSpeed(newSpeed: Int) {
        speed = newSpeed.coerceIn(MIN_SPEED, MAX_SPEED)
    }

    fun onUserInteraction() = stop()

    fun onLifecyclePause() = stop()

    fun step(
        deltaMillis: Long,
        scrollY: Int,
        maxScroll: Int,
        windowCoversEnd: Boolean = true,
        speedOverride: Int? = null
    ): AutoScrollStep {
        if (!isRunning) {
            return AutoScrollStep(0, reachedEnd = false, isRunning = false, accumulatedFraction = fractionalRemainder)
        }
        val safeMax = maxScroll.coerceAtLeast(0)
        val remainingPx = (safeMax - scrollY).coerceAtLeast(0)
        if (remainingPx <= 0) {
            return if (windowCoversEnd) {
                stop()
                AutoScrollStep(0, reachedEnd = true, isRunning = false, accumulatedFraction = 0f)
            } else {
                AutoScrollStep(0, reachedEnd = false, isRunning = true, accumulatedFraction = fractionalRemainder)
            }
        }

        val clampedMillis = deltaMillis.coerceIn(0L, MAX_FRAME_MILLIS)
        if (clampedMillis == 0L) {
            return AutoScrollStep(0, reachedEnd = false, isRunning = true, accumulatedFraction = fractionalRemainder)
        }

        val effectiveSpeed = (speedOverride ?: speed).coerceIn(MIN_SPEED, MAX_SPEED)
        val totalPixels = fractionalRemainder + pixelsPerSecond(effectiveSpeed, densityScale) * (clampedMillis / 1000f)
        val wholePx = totalPixels.toInt().coerceAtLeast(0)
        val nextFraction = (totalPixels - wholePx).coerceIn(0f, 1f)

        if (wholePx >= remainingPx && windowCoversEnd) {
            stop()
            return AutoScrollStep(
                deltaPx = remainingPx,
                reachedEnd = true,
                isRunning = false,
                accumulatedFraction = 0f
            )
        }

        val appliedPx = wholePx.coerceAtMost(remainingPx)
        fractionalRemainder = nextFraction
        return AutoScrollStep(
            deltaPx = appliedPx,
            reachedEnd = false,
            isRunning = true,
            accumulatedFraction = fractionalRemainder
        )
    }

    companion object {
        const val MIN_SPEED = 12
        const val MAX_SPEED = 120
        const val DEFAULT_SPEED = 36
        const val MAX_FRAME_MILLIS = 100L

        fun pixelsPerSecond(speed: Int, densityScale: Float = 1f): Float =
            speed.coerceIn(MIN_SPEED, MAX_SPEED) * densityScale.coerceAtLeast(0.5f)
    }
}
