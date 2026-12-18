package com.watchreader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.Text
import com.watchreader.device.GearVibration
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme

@Composable
fun WatchOverlay(
    title: String,
    crown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    onDismiss: (() -> Unit)? = null,
    content: ScalingLazyListScope.() -> Unit
) {
    val currentDismiss by rememberUpdatedState(onDismiss)
    val layoutDirection = LocalLayoutDirection.current
    BackHandler { currentDismiss?.invoke() }
    Box(
        Modifier.fillMaxSize()
            .semantics {
                paneTitle = title
                isTraversalGroup = true
            }
            .background(MaterialTheme.colorScheme.background)
            .swipeBack(
                enabled = onDismiss != null,
                navigationKey = title,
                onBack = { currentDismiss?.invoke() }
            )
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
    ) {
        WatchScaffold { pad ->
            CrownScalingList(
                crown = crown,
                hapticsEnabled = hapticsEnabled,
                vibration = vibration,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = pad.calculateLeftPadding(layoutDirection),
                    end = pad.calculateRightPadding(layoutDirection),
                    top = pad.calculateTopPadding() + 8.dp,
                    bottom = pad.calculateBottomPadding() + 8.dp
                )
            ) {
                item {
                    Text(
                        title,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = WearMaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
                content()
            }
        }
    }
}
