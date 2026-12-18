package com.watchreader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
    accentColor: Color? = null,
    icon: ImageVector? = null,
    content: ScalingLazyListScope.() -> Unit
) {
    val currentDismiss by rememberUpdatedState(onDismiss)
    val metrics = rememberRoundMetrics()
    val horizontalPad = metrics.listHorizontalDp.dp
    val titleColor = accentColor ?: MaterialTheme.colorScheme.primary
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
                showEdgeFade = true,
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = (pad.calculateTopPadding() - 14.dp).coerceAtLeast(22.dp),
                    bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(26.dp)
                )
            ) {
                item(key = "overlay-title") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (icon != null) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = titleColor
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(titleColor)
                            )
                        }
                        Text(
                            title,
                            color = titleColor,
                            style = WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                content()
            }
        }
    }
}
