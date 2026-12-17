package com.watchreader.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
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
    ScalingLazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        rotaryScrollableBehavior = null,
        content = content
    )
}
