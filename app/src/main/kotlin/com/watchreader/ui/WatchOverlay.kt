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
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.device.GearVibration
import kotlinx.coroutines.flow.MutableSharedFlow

@Composable
fun WatchOverlay(
    title: String,
    crown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    onDismiss: (() -> Unit)? = null,
    accentColor: Color = Color.Unspecified,
    icon: ImageVector? = null,
    content: ScalingLazyListScope.() -> Unit
) {
    val metrics = rememberRoundMetrics()
    val horizontalPad = if (metrics.isRound) {
        (metrics.widthDp * 0.08f).coerceIn(16f, 22f).dp
    } else {
        16.dp
    }
    val topPad = if (metrics.isRound) (metrics.heightDp * 0.16f).coerceIn(32f, 44f).dp else 20.dp
    val bottomPad = if (metrics.isRound) (metrics.heightDp * 0.22f).coerceIn(44f, 58f).dp else 24.dp
    val titleColor = if (accentColor == Color.Unspecified) MaterialTheme.colorScheme.primary else accentColor
    val currentDismiss by rememberUpdatedState(onDismiss)

    if (onDismiss != null) {
        BackHandler { currentDismiss?.invoke() }
    }

    val overlayContent: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics { paneTitle = title }
        ) {
            val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
            CrownScalingList(
                crown = crown,
                hapticsEnabled = hapticsEnabled,
                vibration = vibration,
                modifier = Modifier.fillMaxSize(),
                showEdgeFade = true,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = topPad,
                    bottom = bottomPad
                ),
                state = state
            ) {
                item(key = "overlay-title") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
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

    if (onDismiss != null) {
        WatchSwipeToDismiss(
            userSwipeEnabled = true,
            backgroundKey = "overlay-bg-$title",
            contentKey = "overlay-fg-$title",
            onDismissed = { currentDismiss?.invoke() }
        ) { isBackground ->
            if (!isBackground) {
                overlayContent()
            }
        }
    } else {
        overlayContent()
    }
}
