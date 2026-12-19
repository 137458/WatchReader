package com.watchreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ScrollIndicator
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.GearVibration
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.roundToInt

object CrownScrollFeedback {
    fun vibrationPixels(consumedPixels: Float, enabled: Boolean): Int =
        if (enabled) consumedPixels.roundToInt() else 0
}

@Composable
fun CrownScalingList(
    crown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    rotaryEnabled: Boolean = true,
    showScrollIndicator: Boolean = true,
    showEdgeFade: Boolean = false,
    autoCentering: AutoCenteringParams? = AutoCenteringParams(itemIndex = 0),
    anchorType: ScalingLazyListAnchorType = ScalingLazyListAnchorType.ItemCenter,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(6.dp),
    state: ScalingLazyListState = rememberScalingLazyListState(),
    content: ScalingLazyListScope.() -> Unit
) {
    LaunchedEffect(crown, state, hapticsEnabled, vibration, rotaryEnabled) {
        if (!rotaryEnabled) return@LaunchedEffect
        CrownEventCollector.collect(crown) { requestedPixels ->
            val consumedPixels = state.scrollBy(requestedPixels)
            val feedbackPixels = CrownScrollFeedback.vibrationPixels(consumedPixels, hapticsEnabled)
            if (feedbackPixels != 0) vibration.onConsumed(feedbackPixels)
        }
    }
    Box(modifier) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            autoCentering = autoCentering,
            anchorType = anchorType,
            rotaryScrollableBehavior = null,
            content = content
        )
        if (showEdgeFade) {
            val bg = MaterialTheme.colorScheme.background
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(20.dp)
                    .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0.55f), Color.Transparent)))
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.55f), bg)))
            )
        }
        if (showScrollIndicator) {
            ScrollIndicator(
                state = state,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}
