package com.watchreader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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

/**
 * 左边缘右滑返回修饰符。
 *
 * 使用独立的 [Animatable] 驱动位移，避免切换动画规格导致的抽动回弹；
 * 不在 `graphicsLayer` 外层叠加矩形黑底或突变圆角裁剪，避免圆屏上的双层边框。
 * 滑出完成后先保持离屏状态再触发 [onBack]，待 [navigationKey] 变化时直接归零，
 * 确保不会出现滑出后又弹回左侧的闪烁。
 */
fun Modifier.swipeBack(
    enabled: Boolean,
    navigationKey: Any? = enabled,
    onBack: () -> Unit
): Modifier = composed {
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentOnBack by rememberUpdatedState(onBack)
    var settledDismissKey by remember { mutableStateOf<Any?>(null) }
    val isAwaitingExit = settledDismissKey != null && settledDismissKey == navigationKey

    // 导航目标切换或禁用后立刻无动画归零，绝不使用弹簧动画把页面弹回左侧。
    LaunchedEffect(enabled, navigationKey) {
        settledDismissKey = null
        offsetX.snapTo(0f)
    }

    graphicsLayer {
        val currentWidth = size.width
        val progress = SwipeBackPolicy.progress(offsetX.value, currentWidth)
        translationX = offsetX.value
        alpha = if (isAwaitingExit) 0f else (1f - 0.16f * progress).coerceIn(0f, 1f)
    }
        .drawWithContent {
            drawContent()
            val progress = SwipeBackPolicy.progress(offsetX.value, size.width)
            if (progress > 0.005f && !isAwaitingExit) {
                val shadowWidth = 18.dp.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.28f * (1f - progress)), Color.Transparent),
                        startX = -shadowWidth,
                        endX = 0f
                    ),
                    topLeft = Offset(-shadowWidth, 0f),
                    size = Size(shadowWidth, size.height)
                )
            }
        }
        .pointerInput(enabled, navigationKey) {
            if (!enabled) return@pointerInput
            val minEdgePx = SwipeBackPolicy.MIN_EDGE_DP.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val currentWidth = size.width.toFloat()
                if (!SwipeBackPolicy.canStartFromEdge(down.position.x, currentWidth, minEdgePx)) {
                    return@awaitEachGesture
                }
                var totalX = 0f
                var totalY = 0f
                var dragOffset = 0f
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
                        totalX = dx
                        totalY = dy
                        dragOffset = over.coerceIn(0f, currentWidth)
                        scope.launch {
                            offsetX.snapTo(dragOffset)
                        }
                    }
                }
                if (drag == null || !started) {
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
                    dragOffset = (dragOffset + deltaX).coerceIn(0f, currentWidth)
                    val target = dragOffset
                    scope.launch {
                        offsetX.snapTo(target)
                    }
                    change.consume()
                }
                if (completed && SwipeBackPolicy.shouldDismiss(totalX, totalY, currentWidth)) {
                    scope.launch {
                        offsetX.animateTo(
                            targetValue = currentWidth,
                            animationSpec = tween(
                                durationMillis = WatchMotion.DUR_FADE_OUT,
                                easing = FastOutLinearInEasing
                            )
                        )
                        settledDismissKey = navigationKey
                        currentOnBack()
                    }
                } else {
                    scope.launch {
                        offsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
            }
        }
}
