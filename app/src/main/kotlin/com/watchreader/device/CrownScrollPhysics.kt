package com.watchreader.device

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

data class CrownSampleResult(val reversed: Boolean)

/**
 * 表冠角速度与惯性估算器：
 * - 单格慢拨保持精确步进，不产生误滑；
 * - 连续快拨按时间窗加权计算初速度并限幅，松手后平滑滑行减速；
 * - 反向旋转或长时间停顿立刻清零动量，确保跟手无粘滞。
 */
class CrownInertiaTracker(
    private val sampleWindowMs: Long = SAMPLE_WINDOW_MS,
    private val minSamplesForFling: Int = 3,
    private val minVelocityPxPerSec: Float = MIN_FLING_VELOCITY_PX_PER_SEC,
    private val maxVelocityPxPerSec: Float = MAX_VELOCITY_PX_PER_SEC
) {
    private data class Sample(val deltaPx: Float, val timestampMs: Long)

    private val samples = ArrayDeque<Sample>()

    fun record(deltaPx: Float, timestampMs: Long): CrownSampleResult {
        if (deltaPx == 0f) return CrownSampleResult(reversed = false)
        // 超大单次合成跳转脉冲直接复位速度，避免无物理意义的假高速滑行
        if (abs(deltaPx) > MAX_PHYSICAL_SINGLE_DELTA_PX) {
            samples.clear()
            return CrownSampleResult(reversed = false)
        }
        val last = samples.lastOrNull()
        val reversed = last != null && sign(last.deltaPx) != sign(deltaPx)
        if (reversed || (last != null && timestampMs - last.timestampMs > sampleWindowMs)) {
            samples.clear()
        }
        samples.addLast(Sample(deltaPx, timestampMs))
        prune(timestampMs)
        return CrownSampleResult(reversed = reversed)
    }

    fun flingVelocity(nowMs: Long): Float {
        prune(nowMs)
        if (samples.size < minSamplesForFling) return 0f
        val newest = samples.last()
        if (nowMs - newest.timestampMs > STALE_GAP_MS) return 0f
        val oldest = samples.first()
        val spanMs = (newest.timestampMs - oldest.timestampMs).coerceAtLeast(MIN_SPAN_MS)
        var totalDelta = 0f
        for (sample in samples) {
            totalDelta += sample.deltaPx
        }
        val rawVelocity = (totalDelta / (spanMs / 1000f)) * VELOCITY_BOOST
        if (abs(rawVelocity) < minVelocityPxPerSec) return 0f
        return rawVelocity.coerceIn(-maxVelocityPxPerSec, maxVelocityPxPerSec)
    }

    fun reset() {
        samples.clear()
    }

    private fun prune(nowMs: Long) {
        while (samples.isNotEmpty() && nowMs - samples.first().timestampMs > sampleWindowMs) {
            samples.removeFirst()
        }
        while (samples.size > MAX_SAMPLES) {
            samples.removeFirst()
        }
    }

    companion object {
        const val SAMPLE_WINDOW_MS = 160L
        const val STALE_GAP_MS = 110L
        const val MIN_SPAN_MS = 18L
        const val MIN_FLING_VELOCITY_PX_PER_SEC = 220f
        const val MAX_VELOCITY_PX_PER_SEC = 4200f
        const val MAX_PHYSICAL_SINGLE_DELTA_PX = 240f
        const val VELOCITY_BOOST = 0.88f
        private const val MAX_SAMPLES = 10
    }
}

/**
 * 统一表冠带物理惯性滚动收集器：
 * 1. 旋转瞬间直接通过 [ScrollableState.scrollBy] 响应，零延迟跟手；
 * 2. 停转 48ms 内若达到快拨速度，则在 [ScrollableState.scroll] 作用域内启动指数衰减滑行；
 * 3. 每帧实际消费像素均回传至 [GearVibration]，速度低于截止阈值或到达边界时干脆止停，不吞用户点击；
 * 4. 收到新表冠脉冲或用户触屏拖拽时（MutatePriority.UserInput 自动抢占）立即打断滑行。
 */
object CrownScrollPhysics {
    private const val FLING_TRIGGER_IDLE_MS = 48L
    private const val DEFAULT_FRICTION_MULTIPLIER = 2.2f
    private const val STOP_VELOCITY_THRESHOLD_PX_PER_SEC = 75f
    private const val MAX_DRAIN_PASSES = 64

    /**
     * TransformingLazyColumn 单次 scrollBy 可能按单屏高度限幅；
     * 循环消费直到全部消化或到达滚动边界，避免大增量脉冲被截断。
     */
    private suspend fun consumeAllPixels(
        scrollableState: ScrollableState,
        requestedPixels: Float
    ): Float {
        var remaining = requestedPixels
        var totalConsumed = 0f
        var pass = 0
        while (abs(remaining) >= 0.5f && pass < MAX_DRAIN_PASSES) {
            val step = scrollableState.scrollBy(remaining)
            totalConsumed += step
            if (abs(step) < 0.5f) break
            remaining -= step
            if (sign(remaining) != sign(requestedPixels)) break
            pass++
        }
        return totalConsumed
    }

    suspend fun collectWithInertia(
        crown: Flow<Float>,
        scrollableState: ScrollableState,
        hapticsEnabled: Boolean,
        vibration: GearVibration,
        onBeforeScroll: () -> Unit = {},
        shouldAbortFling: () -> Boolean = { false },
        frictionMultiplier: Float = DEFAULT_FRICTION_MULTIPLIER
    ) = supervisorScope {
        val tracker = CrownInertiaTracker()
        var flingJob: Job? = null

        crown.collect { requestedPixels ->
            if (requestedPixels == 0f) return@collect
            onBeforeScroll()
            val nowMs = System.currentTimeMillis()
            val sample = tracker.record(requestedPixels, nowMs)
            if (flingJob?.isActive == true) {
                flingJob?.cancel()
                flingJob = null
            }
            if (sample.reversed) {
                vibration.reset()
            }

            val consumed = try {
                consumeAllPixels(scrollableState, requestedPixels)
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) throw cancelled
                0f
            }
            if (hapticsEnabled) {
                val feedback = consumed.roundToInt()
                if (feedback != 0) vibration.onConsumed(feedback)
            }

            if (abs(consumed) < 0.5f) {
                tracker.reset()
                return@collect
            }

            flingJob = launch {
                delay(FLING_TRIGGER_IDLE_MS)
                if (shouldAbortFling()) {
                    tracker.reset()
                    return@launch
                }
                val initialVelocity = tracker.flingVelocity(System.currentTimeMillis())
                tracker.reset()
                if (initialVelocity == 0f) return@launch

                val decaySpec = exponentialDecay<Float>(frictionMultiplier = frictionMultiplier)
                try {
                    scrollableState.scroll(MutatePriority.UserInput) {
                        var lastValue = 0f
                        AnimationState(initialValue = 0f, initialVelocity = initialVelocity)
                            .animateDecay(decaySpec) {
                                if (shouldAbortFling() || abs(velocity) < STOP_VELOCITY_THRESHOLD_PX_PER_SEC) {
                                    cancelAnimation()
                                    return@animateDecay
                                }
                                val delta = value - lastValue
                                lastValue = value
                                if (abs(delta) < 0.1f) return@animateDecay
                                val stepConsumed = scrollBy(delta)
                                if (hapticsEnabled) {
                                    val feedback = stepConsumed.roundToInt()
                                    if (feedback != 0) vibration.onConsumed(feedback)
                                }
                                if (abs(delta) > 0.5f && abs(stepConsumed) < 0.2f) {
                                    cancelAnimation()
                                }
                            }
                    }
                } catch (cancelled: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw cancelled
                }
            }
        }
    }
}
