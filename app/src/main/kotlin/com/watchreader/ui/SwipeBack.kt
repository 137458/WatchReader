package com.watchreader.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.watchreader.ui.WatchMotion
import kotlin.math.abs
import kotlin.math.max

object SwipeBackPolicy {
    const val EDGE_RATIO = 0.18f
    const val MIN_EDGE_DP = 32f

    fun edgeThresholdPx(widthPx: Float, minEdgePx: Float = 0f): Float {
        if (widthPx <= 0f) return 0f
        return max(minEdgePx, widthPx * EDGE_RATIO).coerceAtMost(widthPx)
    }

    fun canStartFromEdge(startX: Float, widthPx: Float, minEdgePx: Float = 0f): Boolean {
        if (startX < 0f || widthPx <= 0f) return false
        return startX <= edgeThresholdPx(widthPx, minEdgePx)
    }

    fun shouldConsumeHorizontalDrag(
        startX: Float,
        deltaX: Float,
        deltaY: Float,
        widthPx: Float,
        minEdgePx: Float = 0f
    ): Boolean {
        if (!canStartFromEdge(startX, widthPx, minEdgePx)) return false
        if (deltaX <= 0f) return false
        return abs(deltaX) > abs(deltaY)
    }

    fun shouldDismiss(deltaX: Float, deltaY: Float, widthPx: Float): Boolean {
        if (deltaX <= 0f || widthPx <= 0f) return false
        return deltaX >= max(60f, widthPx * 0.25f) && abs(deltaX) > abs(deltaY)
    }

    fun progress(offsetPx: Float, widthPx: Float): Float {
        if (widthPx <= 0f) return 0f
        return (offsetPx / widthPx).coerceIn(0f, 1f)
    }
}

fun Modifier.swipeBack(
    enabled: Boolean,
    navigationKey: Any? = enabled,
    onBack: () -> Unit
): Modifier = composed {
    var widthPx by remember { mutableIntStateOf(0) }
    var offsetPx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }
    var completedBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(enabled, navigationKey) {
        dragging = false
        dismissing = false
        offsetPx = 0f
        completedBack = null
    }
    val animatedOffset by animateFloatAsState(
        targetValue = offsetPx,
        animationSpec = when {
            dragging -> snap()
            dismissing -> tween(WatchMotion.DUR_FADE_OUT, easing = FastOutLinearInEasing)
            else -> spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "swipe-back",
        finishedListener = { value ->
            val callback = completedBack
            if (dismissing && value >= widthPx && callback != null) {
                dismissing = false
                offsetPx = 0f
                completedBack = null
                callback()
            }
        }
    )

    onSizeChanged { widthPx = it.width }
        .drawWithContent {
            val progress = SwipeBackPolicy.progress(animatedOffset, widthPx.toFloat())
            if (progress > 0.005f) {
                drawRect(Color.Black.copy(alpha = 0.28f * (1f - progress)))
            }
            drawContent()
        }
        .graphicsLayer {
            val progress = SwipeBackPolicy.progress(animatedOffset, widthPx.toFloat())
            val scale = 1f - 0.10f * progress
            translationX = animatedOffset
            scaleX = scale
            scaleY = scale
            alpha = 1f - 0.22f * progress
            if (progress > 0.005f) {
                clip = true
                shape = RoundedCornerShape((progress * 120f).coerceAtLeast(28f).dp)
            }
        }
        .pointerInput(enabled, navigationKey, widthPx) {
            if (!enabled) return@pointerInput
            val minEdgePx = SwipeBackPolicy.MIN_EDGE_DP.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val currentWidth = widthPx.toFloat()
                if (!SwipeBackPolicy.canStartFromEdge(down.position.x, currentWidth, minEdgePx)) {
                    return@awaitEachGesture
                }
                var totalX = 0f
                var totalY = 0f
                var started = false
                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (over > 0f && SwipeBackPolicy.shouldConsumeHorizontalDrag(
                            startX = down.position.x,
                            deltaX = dx,
                            deltaY = dy,
                            widthPx = currentWidth,
                            minEdgePx = minEdgePx
                        )
                    ) {
                        change.consume()
                        started = true
                        dragging = true
                        dismissing = false
                        offsetPx = over.coerceIn(0f, currentWidth)
                        totalX = dx
                        totalY = dy
                        completedBack = onBack
                    }
                }
                if (drag == null || !started) {
                    dragging = false
                    return@awaitEachGesture
                }
                var lastX = drag.position.x
                var lastY = drag.position.y
                val completed = horizontalDrag(drag.id) { change ->
                    val deltaX = change.position.x - lastX
                    val deltaY = change.position.y - lastY
                    lastX = change.position.x
                    lastY = change.position.y
                    totalX += deltaX
                    totalY += deltaY
                    offsetPx = (offsetPx + deltaX).coerceIn(0f, currentWidth)
                    change.consume()
                }
                dragging = false
                if (completed && SwipeBackPolicy.shouldDismiss(totalX, totalY, currentWidth)) {
                    dismissing = true
                    offsetPx = currentWidth
                } else {
                    dismissing = false
                    completedBack = null
                    offsetPx = 0f
                }
            }
        }
}
