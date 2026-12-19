package com.watchreader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.LocalContentColor as WearLocalContentColor
import androidx.wear.compose.material3.TimeText
import com.watchreader.device.RoundLayout

@Composable
fun WatchScaffold(
    showTimeText: Boolean = true,
    content: @Composable (PaddingValues) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val configuration = LocalConfiguration.current
        val inset = RoundLayout.insets(
            widthDp = maxWidth.value,
            heightDp = maxHeight.value,
            round = configuration.isScreenRound
        )
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            CompositionLocalProvider(WearLocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                AppScaffold(
                    modifier = Modifier.fillMaxSize(),
                    timeText = {
                        if (showTimeText) {
                            TimeText()
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                    Box(Modifier.fillMaxSize()) {
                        content(
                            PaddingValues(
                                start = inset.horizontal.dp,
                                end = inset.horizontal.dp,
                                top = inset.top.dp,
                                bottom = inset.bottom.dp
                            )
                        )
                    }
                }
            }
        }
    }
}

/**
 * 计算当前屏幕尺寸下适用于滚屏列表与贴弧控件的圆屏安全边距，
 * 避免全页面均被最窄弦长压缩宽度。
 */
@Composable
fun rememberRoundMetrics(): RoundMetrics {
    val configuration = LocalConfiguration.current
    val container = LocalWindowInfo.current.containerDpSize
    val rawWidth = if (container.isSpecified && container.width.value > 0f) container.width.value else configuration.screenWidthDp.toFloat()
    val rawHeight = if (container.isSpecified && container.height.value > 0f) container.height.value else configuration.screenHeightDp.toFloat()
    val widthDp = rawWidth.coerceAtLeast(180f)
    val heightDp = rawHeight.coerceAtLeast(180f)
    val isRound = configuration.isScreenRound
    return RoundMetrics(
        widthDp = widthDp,
        heightDp = heightDp,
        isRound = isRound,
        listHorizontalDp = RoundLayout.listHorizontalDp(widthDp, heightDp, isRound),
        readingHorizontalDp = RoundLayout.readingHorizontalDp(widthDp, heightDp, isRound),
        topBarHorizontalDp = RoundLayout.arcEdgeHorizontalDp(widthDp, heightDp, 22f, isRound),
        bottomBarHorizontalDp = RoundLayout.arcEdgeHorizontalDp(widthDp, heightDp, 32f, isRound),
        topStatusHorizontalDp = RoundLayout.bandHorizontalDp(widthDp, heightDp, topYDp = 10f, bottomYDp = 30f, minMarginDp = 18f, round = isRound),
        bottomActionHorizontalDp = RoundLayout.bandHorizontalDp(widthDp, heightDp, topYDp = heightDp - 56f, bottomYDp = heightDp - 12f, minMarginDp = 20f, round = isRound)
    )
}

data class RoundMetrics(
    val widthDp: Float,
    val heightDp: Float,
    val isRound: Boolean,
    val listHorizontalDp: Float,
    val readingHorizontalDp: Float,
    val topBarHorizontalDp: Float,
    val bottomBarHorizontalDp: Float,
    val topStatusHorizontalDp: Float = topBarHorizontalDp,
    val bottomActionHorizontalDp: Float = bottomBarHorizontalDp
)
