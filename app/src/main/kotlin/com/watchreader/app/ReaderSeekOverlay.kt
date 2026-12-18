package com.watchreader.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.OutlinedButton as WearOutlinedButton
import androidx.wear.compose.material3.Slider as WearSlider
import androidx.wear.compose.material3.Text
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.GearVibration
import com.watchreader.reading.SeekPlanner
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.swipeBack
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.roundToInt

/**
 * 圆屏防误触全书快速寻道浮层：实时预览目标章节与百分比，显式确认后才跳转位置。
 */
@Composable
internal fun ReaderSeekOverlay(
    open: OpenBook,
    currentOffset: Int,
    hapticsEnabled: Boolean,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    pad: PaddingValues,
    listHorizontal: Dp,
    onConfirmSeek: (Int) -> Unit,
    onCancel: () -> Unit
) {
    val index = open.document.index
    val initialPercent = remember(open.book.id, currentOffset) {
        SeekPlanner.offsetToPercent(currentOffset, index.length)
    }
    var targetPercent by remember(open.book.id, currentOffset) {
        mutableIntStateOf(initialPercent)
    }
    val preview = remember(index, targetPercent) {
        SeekPlanner.previewAtPercent(index, targetPercent)
    }

    BackHandler(onBack = onCancel)

    LaunchedEffect(open.book.id, crown, hapticsEnabled) {
        var carry = 0f
        CrownEventCollector.collect(crown) { delta ->
            carry += delta
            val steps = (carry / 36f).toInt()
            if (steps != 0) {
                carry -= steps * 36f
                val next = (targetPercent + steps).coerceIn(0, 100)
                if (next != targetPercent) {
                    targetPercent = next
                    if (hapticsEnabled) vibration.onFocusStep()
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .swipeBack(enabled = true, navigationKey = "seek-${open.book.id}", onBack = onCancel)
    ) {
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            rotaryEnabled = false,
            modifier = Modifier.fillMaxSize(),
            showEdgeFade = true,
            autoCentering = AutoCenteringParams(itemIndex = 1),
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = (pad.calculateTopPadding() - 14.dp).coerceAtLeast(18.dp),
                bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(22.dp)
            )
        ) {
            item(key = "seek-title") {
                Text(
                    "快速寻道",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.primary,
                    style = WearMaterialTheme.typography.titleMedium
                )
            }
            item(key = "seek-preview") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${preview.percent}%",
                            color = MaterialTheme.colorScheme.primary,
                            style = WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        if (preview.totalChapters > 0) {
                            Text(
                                "第 ${preview.chapterIndex + 1}/${preview.totalChapters} 章",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = WearMaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Text(
                        preview.chapterTitle.ifBlank { open.book.title },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = WearMaterialTheme.typography.bodySmall
                    )
                }
            }
            item(key = "seek-slider") {
                WearSlider(
                    value = targetPercent.toFloat(),
                    onValueChange = { value ->
                        val next = value.roundToInt().coerceIn(0, 100)
                        if (next != targetPercent) {
                            targetPercent = next
                            if (hapticsEnabled) vibration.onFocusStep()
                        }
                    },
                    valueRange = 0f..100f,
                    steps = 19,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "寻道进度百分比" }
                )
            }
            if (preview.totalChapters > 1) {
                item(key = "seek-chapter-steps") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WearFilledTonalButton(
                            onClick = {
                                val prevChapter = SeekPlanner.previewChapter(index, preview.chapterIndex - 1)
                                targetPercent = prevChapter.percent
                            },
                            enabled = preview.chapterIndex > 0,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("上一章", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        WearFilledTonalButton(
                            onClick = {
                                val nextChapter = SeekPlanner.previewChapter(index, preview.chapterIndex + 1)
                                targetPercent = nextChapter.percent
                            },
                            enabled = preview.chapterIndex < preview.totalChapters - 1,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("下一章", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            item(key = "seek-actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WearOutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics { role = Role.Button }
                    ) { Text("取消") }
                    WearButton(
                        onClick = { onConfirmSeek(preview.offset) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics { role = Role.Button }
                    ) { Text("跳转") }
                }
            }
        }
    }
}
