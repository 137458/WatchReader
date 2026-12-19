package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.DisplayMode
import com.watchreader.core.Preferences
import com.watchreader.core.TapMode
import com.watchreader.core.TextAlignMode
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone
import com.watchreader.ui.WatchCompactGridButton
import com.watchreader.ui.WatchSectionHeader
import kotlinx.coroutines.flow.MutableSharedFlow

private val AUTO_SCROLL_SPEED_STEPS = listOf(24, 36, 54, 78)
private val BRIGHTNESS_STEPS = listOf(0, 20, 45, 75, 100)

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
    statusMetaText: String = "",
    autoScrollActive: Boolean,
    onToggleAutoScroll: () -> Unit,
    onOpenSeek: () -> Unit,
    onAddBookmark: () -> Unit,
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
    val brightnessLabel = if (prefs.brightness <= 0) "亮度·系统" else "亮度·${prefs.brightness}%"
    val nextBrightness = BRIGHTNESS_STEPS.firstOrNull { it > prefs.brightness }
        ?: BRIGHTNESS_STEPS.first()

    CrownScalingList(
        crown = crown,
        hapticsEnabled = prefs.haptics,
        vibration = vibration,
        modifier = Modifier.fillMaxSize(),
        showEdgeFade = true,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        autoCentering = null,
        contentPadding = PaddingValues(
            start = listHorizontal,
            end = listHorizontal,
            top = (pad.calculateTopPadding() - 22.dp).coerceAtLeast(18.dp),
            bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
        )
    ) {
        item(key = "tools-title") {
            Text(
                "阅读工具",
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
        item(key = "tools-chapter") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(18.dp))
                    .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        chapterTitle,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = WearMaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    if (statusMetaText.isNotEmpty()) {
                        Text(
                            statusMetaText,
                            modifier = Modifier.padding(start = 6.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = WearMaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "$percent%",
                        color = MaterialTheme.colorScheme.primary,
                        style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        "${open.book.bookmarks.size} 个书签",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        item(key = "tools-resume") {
            WatchActionButton(
                label = "继续阅读",
                onClick = onResume,
                modifier = Modifier.fillMaxWidth(),
                tone = WatchActionTone.PRIMARY,
                icon = Icons.Default.PlayArrow
            )
        }
        item(key = "tools-bookmark-quick") {
            WatchActionButton(
                label = "添加书签",
                onClick = onAddBookmark,
                modifier = Modifier.fillMaxWidth(),
                tone = WatchActionTone.TONAL,
                icon = Icons.Default.Star
            )
        }
        item(key = "tools-nav-1") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchCompactGridButton("目录", Icons.Default.Menu, chapters, Modifier.weight(1f))
                WatchCompactGridButton("书签", Icons.Default.Star, bookmarks, Modifier.weight(1f))
            }
        }
        item(key = "tools-nav-2") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchCompactGridButton("闪读", Icons.Default.PlayArrow, rsvp, Modifier.weight(1f))
                WatchCompactGridButton("书内搜索", Icons.Default.Search, searchInBook, Modifier.weight(1f))
            }
        }
        item(key = "tools-autoscroll-seek") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchActionButton(
                    label = if (autoScrollActive) "滚屏·开" else "自动滚屏",
                    onClick = onToggleAutoScroll,
                    modifier = Modifier.weight(1f),
                    tone = if (autoScrollActive) WatchActionTone.TONAL else WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
                WatchActionButton(
                    label = "快速寻道",
                    onClick = onOpenSeek,
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        item(key = "tools-section-typo") {
            WatchSectionHeader("排版与显示")
        }
        item(key = "tools-theme-scrollspeed") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchActionButton(
                    label = displayLabel,
                    onClick = { model.updatePreferences { it.copy(display = nextDisplay) } },
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
                WatchActionButton(
                    label = "滚速·$speedLabel",
                    onClick = { model.updatePreferences { it.copy(autoScrollSpeed = nextSpeed) } },
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        item(key = "tools-align-clean") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchActionButton(
                    label = if (prefs.textAlign == TextAlignMode.JUSTIFY) "两端对齐" else "左对齐",
                    onClick = {
                        val nextAlign = if (prefs.textAlign == TextAlignMode.START) TextAlignMode.JUSTIFY else TextAlignMode.START
                        model.updatePreferences { it.copy(textAlign = nextAlign) }
                    },
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
                WatchActionButton(
                    label = if (prefs.enhancedClean) "缩进·开" else "首行缩进",
                    onClick = { model.updatePreferences { it.copy(enhancedClean = !it.enhancedClean) } },
                    modifier = Modifier.weight(1f),
                    tone = if (prefs.enhancedClean) WatchActionTone.TONAL else WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        item(key = "tools-toggles") {
            WatchActionButton(
                label = tapLabel,
                onClick = { model.updatePreferences { it.copy(tapMode = nextTap) } },
                modifier = Modifier.fillMaxWidth(),
                tone = WatchActionTone.SURFACE,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
            )
        }
        item(key = "tools-brightness-autoadvance") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchActionButton(
                    label = brightnessLabel,
                    onClick = { model.updatePreferences { it.copy(brightness = nextBrightness) } },
                    modifier = Modifier.weight(1f),
                    tone = if (prefs.brightness > 0) WatchActionTone.TONAL else WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
                WatchActionButton(
                    label = if (prefs.autoAdvance) "续滚·开" else "进书续滚",
                    onClick = { model.updatePreferences { it.copy(autoAdvance = !it.autoAdvance) } },
                    modifier = Modifier.weight(1f),
                    tone = if (prefs.autoAdvance) WatchActionTone.TONAL else WatchActionTone.SURFACE,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        item(key = "tools-fontsize") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                    .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WatchActionButton(
                    label = "A-",
                    onClick = { model.updatePreferences { it.copy(textSize = it.textSize - 1) } },
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE,
                    enabled = prefs.textSize > 12,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                )
                Text(
                    "${prefs.textSize}sp",
                    modifier = Modifier.padding(horizontal = 6.dp),
                    style = WearMaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                WatchActionButton(
                    label = "A+",
                    onClick = { model.updatePreferences { it.copy(textSize = it.textSize + 1) } },
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE,
                    enabled = prefs.textSize < 26,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
        item(key = "tools-jump") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchActionButton(
                    label = "回到开头",
                    onClick = onJumpStart,
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.OUTLINED,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
                WatchActionButton(
                    label = "跳到末尾",
                    onClick = onJumpEnd,
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.OUTLINED,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}
