package com.watchreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ScreenScaffold
import com.watchreader.device.CrownScrollPhysics
import com.watchreader.device.GearVibration
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Wear Material 3 Expressive 圆屏列表标准容器：
 * - 使用 [ScreenScaffold] 联动顶部弯曲 TimeText 淡隐、右侧贴弧 ScrollIndicator 与底部弧形 EdgeButton；
 * - 使用 [ScalingLazyColumn] 配合圆屏弧形曲线缩放与精确几何安全边距（top 避让顶部弧区、bottom 避让底弧区），
 *   首屏饱满不空置、滚到底绝不裁切且 100% 精准响应点击；
 * - 内置 [CrownScrollPhysics] 物理惯性引擎，表冠快拨平滑滑行、慢拨精准步进、反向与触屏即时打断。
 */
@Composable
internal fun WatchListScreen(
    crown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    modifier: Modifier = Modifier,
    state: ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 0),
    rotaryEnabled: Boolean = true,
    showTimeText: Boolean = true,
    itemSpacing: Dp = 6.dp,
    autoCentering: AutoCenteringParams? = null,
    anchorType: ScalingLazyListAnchorType = ScalingLazyListAnchorType.ItemStart,
    topPaddingOverride: Dp? = null,
    bottomPaddingOverride: Dp? = null,
    edgeButton: (@Composable BoxScope.() -> Unit)? = null,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null,
    content: ScalingLazyListScope.() -> Unit
) {
    val metrics = rememberRoundMetrics()
    val layoutDirection = LocalLayoutDirection.current

    LaunchedEffect(crown, state, hapticsEnabled, vibration, rotaryEnabled) {
        if (!rotaryEnabled) return@LaunchedEffect
        CrownScrollPhysics.collectWithInertia(
            crown = crown,
            scrollableState = state,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration
        )
    }

    // 圆屏水平内收 + 上下弧形安全区：
    // 233dp 圆屏在 y=26dp（短标题）与 y=50dp（首卡片）及 y=179dp（底卡片）弦宽均满足四角不裁切
    val horizontalPad = if (metrics.isRound) {
        (metrics.widthDp * 0.075f).coerceIn(15f, 20f).dp
    } else {
        16.dp
    }
    val topPad = topPaddingOverride ?: if (metrics.isRound) {
        (metrics.heightDp * if (showTimeText) 0.12f else 0.09f).coerceIn(18f, 30f).dp
    } else {
        14.dp
    }
    val bottomPad = bottomPaddingOverride ?: if (metrics.isRound) {
        if (edgeButton != null) 14.dp else (metrics.heightDp * 0.22f).coerceIn(44f, 56f).dp
    } else {
        24.dp
    }

    val basePadding = PaddingValues(
        start = horizontalPad,
        end = horizontalPad,
        top = topPad,
        bottom = bottomPad
    )

    if (edgeButton != null) {
        ScreenScaffold(
            scrollState = state,
            modifier = modifier.fillMaxSize(),
            contentPadding = basePadding,
            timeText = if (showTimeText) null else ({}),
            edgeButton = edgeButton,
            edgeButtonSpacing = 10.dp
        ) { scaffoldPadding ->
            ScalingLazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = scaffoldPadding.calculateStartPadding(layoutDirection),
                    end = scaffoldPadding.calculateEndPadding(layoutDirection),
                    top = scaffoldPadding.calculateTopPadding(),
                    bottom = scaffoldPadding.calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
                autoCentering = autoCentering,
                anchorType = anchorType,
                rotaryScrollableBehavior = null,
                content = content
            )
            overlayContent?.invoke(this)
        }
    } else {
        ScreenScaffold(
            scrollState = state,
            modifier = modifier.fillMaxSize(),
            contentPadding = basePadding,
            timeText = if (showTimeText) null else ({})
        ) { scaffoldPadding ->
            ScalingLazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = scaffoldPadding.calculateStartPadding(layoutDirection),
                    end = scaffoldPadding.calculateEndPadding(layoutDirection),
                    top = scaffoldPadding.calculateTopPadding(),
                    bottom = scaffoldPadding.calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
                autoCentering = autoCentering,
                anchorType = anchorType,
                rotaryScrollableBehavior = null,
                content = content
            )
            overlayContent?.invoke(this)
        }
    }
}
