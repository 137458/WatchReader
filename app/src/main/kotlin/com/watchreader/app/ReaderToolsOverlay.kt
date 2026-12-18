package com.watchreader.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.ButtonDefaults as WearButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.LinearProgressIndicator as WearLinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.OutlinedButton as WearOutlinedButton
import androidx.wear.compose.material3.Text
import com.watchreader.core.DisplayMode
import com.watchreader.core.Preferences
import com.watchreader.core.TapMode
import com.watchreader.core.TextAlignMode
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow

private val AUTO_SCROLL_SPEED_STEPS = listOf(24, 36, 54, 78)

/**
 * 阅读页工具面板：聚合目录、书签、闪读、书内搜索、自动滚屏、快速寻道与实时排版控制。
 */
@Composable
internal fun ReaderToolsOverlay(
    open: OpenBook,
    prefs: Preferences,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    model: ReaderViewModel,
    pad: PaddingValues,
    listHorizontal: Dp,
    chapterTitle: String,
    percent: Int,
    immersive: Boolean,
    autoScrollActive: Boolean,
    onToggleAutoScroll: () -> Unit,
    onOpenSeek: () -> Unit,
    onToggleImmersive: () -> Unit,
    onResume: () -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    chapters: () -> Unit,
    bookmarks: () -> Unit,
    rsvp: () -> Unit,
    searchInBook: () -> Unit
) {
    val displayLabel = when (prefs.display) {
        DisplayMode.SYSTEM -> "主题·系统"
        DisplayMode.DARK -> "主题·深色"
        DisplayMode.NIGHT_RED -> "主题·夜视"
        DisplayMode.LIGHT -> "主题·浅色"
    }
    val nextDisplay = when (prefs.display) {
        DisplayMode.SYSTEM -> DisplayMode.DARK
        DisplayMode.DARK -> DisplayMode.NIGHT_RED
        DisplayMode.NIGHT_RED -> DisplayMode.LIGHT
        DisplayMode.LIGHT -> DisplayMode.SYSTEM
    }
    val tapLabel = when (prefs.tapMode) {
        TapMode.LEFT_RIGHT -> "点按·左右"
        TapMode.VERTICAL -> "点按·上下"
        TapMode.OFF -> "点按·关闭"
    }
    val nextTap = when (prefs.tapMode) {
        TapMode.LEFT_RIGHT -> TapMode.VERTICAL
        TapMode.VERTICAL -> TapMode.OFF
        TapMode.OFF -> TapMode.LEFT_RIGHT
    }
    val speedLabel = when {
        prefs.autoScrollSpeed <= 28 -> "慢速"
        prefs.autoScrollSpeed <= 44 -> "标准"
        prefs.autoScrollSpeed <= 64 -> "快速"
        else -> "极速"
    }
    val nextSpeed = AUTO_SCROLL_SPEED_STEPS.firstOrNull { it > prefs.autoScrollSpeed }
        ?: AUTO_SCROLL_SPEED_STEPS.first()

    CrownScalingList(
        crown = crown,
        hapticsEnabled = prefs.haptics,
        vibration = vibration,
        modifier = Modifier.fillMaxSize(),
        showEdgeFade = true,
        autoCentering = AutoCenteringParams(itemIndex = 1),
        contentPadding = PaddingValues(
            start = listHorizontal,
            end = listHorizontal,
            top = (pad.calculateTopPadding() - 16.dp).coerceAtLeast(18.dp),
            bottom = (pad.calculateBottomPadding() - 16.dp).coerceAtLeast(20.dp)
        )
    ) {
        item(key = "tools-title") {
            Text(
                "阅读工具",
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.titleMedium
            )
        }
        item(key = "tools-chapter") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    chapterTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = WearMaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                )
                WearLinearProgressIndicator(
                    progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "$percent% · ${open.book.bookmarks.size} 个书签",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = WearMaterialTheme.typography.labelSmall
                )
            }
        }
        item(key = "tools-resume") {
            WearButton(
                onClick = onResume,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("继续阅读") }
        }
        item(key = "tools-nav-1") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(chapters, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("目录") }
                WearFilledTonalButton(bookmarks, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("书签") }
            }
        }
        item(key = "tools-nav-2") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(rsvp, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("闪读") }
                WearFilledTonalButton(searchInBook, Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("书内搜索", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item(key = "tools-autoscroll-seek") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(
                    onClick = onToggleAutoScroll,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = if (autoScrollActive) {
                        WearButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        WearButtonDefaults.filledTonalButtonColors()
                    }
                ) {
                    Text(if (autoScrollActive) "滚屏·开" else "自动滚屏", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                WearFilledTonalButton(
                    onClick = onOpenSeek,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("快速寻道", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        item(key = "tools-theme-scrollspeed") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(display = nextDisplay) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text(displayLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(autoScrollSpeed = nextSpeed) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("滚速·$speedLabel", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        item(key = "tools-align-clean") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(
                    onClick = {
                        val nextAlign = if (prefs.textAlign == TextAlignMode.START) TextAlignMode.JUSTIFY else TextAlignMode.START
                        model.updatePreferences { it.copy(textAlign = nextAlign) }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(
                        if (prefs.textAlign == TextAlignMode.JUSTIFY) "两端对齐" else "左对齐",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(enhancedClean = !it.enhancedClean) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = if (prefs.enhancedClean) {
                        WearButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else {
                        WearButtonDefaults.filledTonalButtonColors()
                    }
                ) {
                    Text(if (prefs.enhancedClean) "缩进·开" else "首行缩进", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item(key = "tools-toggles") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(
                    onClick = onToggleImmersive,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = if (immersive) {
                        WearButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        WearButtonDefaults.filledTonalButtonColors()
                    }
                ) { Text(if (immersive) "沉浸·开" else "沉浸阅读", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(tapMode = nextTap) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text(tapLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        item(key = "tools-fontsize") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(textSize = it.textSize - 1) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = prefs.textSize > 12
                ) { Text("A-") }
                Text(
                    "${prefs.textSize}sp",
                    modifier = Modifier.padding(horizontal = 6.dp),
                    style = WearMaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(textSize = it.textSize + 1) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = prefs.textSize < 26
                ) { Text("A+") }
            }
        }
        item(key = "tools-jump") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearOutlinedButton(
                    onClick = onJumpStart,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("回到开头", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                WearOutlinedButton(
                    onClick = onJumpEnd,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("跳到末尾", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
