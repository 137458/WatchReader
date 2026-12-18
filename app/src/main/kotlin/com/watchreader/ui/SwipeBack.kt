package com.watchreader.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.watchreader.ui.WatchMotion
import kotlin.math.abs
import kotlin.math.max

object SwipeBackPolicy {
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
        .graphicsLayer {
            val progress = SwipeBackPolicy.progress(animatedOffset, widthPx.toFloat())
            val scale = 1f - 0.10f * progress
            translationX = animatedOffset
            scaleX = scale
            scaleY = scale
            alpha = 1f - 0.25f * progress
            if (progress > 0.005f) {
                clip = true
                shape = RoundedCornerShape((progress * 120f).coerceAtLeast(24f).dp)
            }
        }
        .pointerInput(enabled, navigationKey, widthPx) {
            if (!enabled) return@pointerInput
            var totalX = 0f
            var totalY = 0f
            var lastY = 0f
            detectHorizontalDragGestures(
                onDragStart = { position ->
                    dragging = true
                    dismissing = false
                    offsetPx = 0f
                    totalX = 0f
                    totalY = 0f
                    lastY = position.y
                    completedBack = onBack
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    totalX += dragAmount
                    totalY += change.position.y - lastY
                    lastY = change.position.y
                    offsetPx = (offsetPx + dragAmount).coerceIn(0f, widthPx.toFloat())
                },
                onDragEnd = {
                    dragging = false
                    if (SwipeBackPolicy.shouldDismiss(totalX, totalY, widthPx.toFloat())) {
                        dismissing = true
                        offsetPx = widthPx.toFloat()
                    } else {
                        dismissing = false
                        completedBack = null
                        offsetPx = 0f
                    }
                },
                onDragCancel = {
                    dragging = false
                    dismissing = false
                    completedBack = null
                    offsetPx = 0f
                }
            )
        }
}
