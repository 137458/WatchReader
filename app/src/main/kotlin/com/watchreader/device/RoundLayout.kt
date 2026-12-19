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

    /**
     * 滚屏列表在表盘赤道区域展示，上下弧边已由 ScalingLazyColumn 与列表内边距避让，
     * 使用中等内收边距释放中间区域宽度。
     */
    fun listHorizontalDp(widthDp: Float, heightDp: Float, round: Boolean = true): Float {
        if (!round) return 16f
        return (insets(widthDp, heightDp, round).horizontal * 0.56f).coerceIn(14f, 18f)
    }

    /**
     * 贴近顶部或底部圆弧的窄条控件水平内收边距，按该垂直偏移处弦长计算，避免裁切。
     */
    fun arcEdgeHorizontalDp(widthDp: Float, heightDp: Float, edgeOffsetDp: Float, round: Boolean = true): Float {
        if (!round) return 20f
        val radius = min(widthDp, heightDp) / 2f
        val y = edgeOffsetDp.coerceIn(0f, heightDp / 2f)
        val chord = chordWidth(widthDp, heightDp, radius, y)
        return (((widthDp - chord) / 2f) + 6f).coerceIn(14f, widthDp * 0.3f)
    }

    /**
     * 计算指定垂直区间 `[topYDp, bottomYDp]` 在圆形表盘内最窄弦长对应的安全水平内收边距，
     * 用于顶部状态栏与底部胶囊栏，确保控件四角不被表盘圆弧裁切。
     */
    fun bandHorizontalDp(
        widthDp: Float,
        heightDp: Float,
        topYDp: Float,
        bottomYDp: Float,
        minMarginDp: Float = 16f,
        round: Boolean = true
    ): Float {
        if (!round) return minMarginDp
        val radius = min(widthDp, heightDp) / 2f
        val safeTop = topYDp.coerceIn(0f, heightDp)
        val safeBottom = bottomYDp.coerceIn(0f, heightDp)
        val minChord = min(
            chordWidth(widthDp, heightDp, radius, safeTop),
            chordWidth(widthDp, heightDp, radius, safeBottom)
        )
        return (((widthDp - minChord) / 2f) + 4f).coerceIn(minMarginDp, widthDp * 0.34f)
    }

    private fun chordWidth(width: Float, height: Float, radius: Float, y: Float): Float {
        val distance = abs(y - height / 2f)
        if (distance >= radius) return 0f
        return min(width, 2f * sqrt(radius * radius - distance * distance))
    }
}
