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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Slider as WearSlider
import androidx.wear.compose.material3.SwitchButton as WearSwitchButton
import androidx.wear.compose.material3.Text
import com.watchreader.core.DailyReading
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.core.ReadingLedger
import com.watchreader.core.SortMode
import com.watchreader.core.TapMode
import com.watchreader.core.TextAlignMode
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone
import com.watchreader.ui.WatchSectionHeader
import com.watchreader.ui.WatchSegmentedSelector
import com.watchreader.ui.rememberRoundMetrics
import com.watchreader.ui.watchSliderColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 阅读设置页：顶部随表冠一体滚屏，以分段胶囊控件高密度展示主题、字体、排版、
 * 自动滚速、阅读目标与近 7 日阅读统计。
 */
@Composable
internal fun Settings(
    prefs: Preferences,
    model: ReaderViewModel,
    hapticsEnabled: Boolean,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    pad: PaddingValues,
    backup: () -> Unit,
    restore: () -> Unit,
    days: List<DailyReading> = emptyList()
) {
    val metrics = rememberRoundMetrics()
    val listHorizontal = metrics.listHorizontalDp.dp
    val currentDay = rememberCurrentDay()
    val weeklySummary = remember(days, currentDay, prefs.dailyGoalMinutes) {
        ReadingLedger.recentSummary(days, currentDay, 7, dailyGoalMinutes = prefs.dailyGoalMinutes)
    }
    var draftTextSize by remember(prefs.textSize) { mutableIntStateOf(prefs.textSize) }
    LaunchedEffect(draftTextSize) {
        if (draftTextSize != prefs.textSize) {
            delay(220)
            model.updatePreferences { current -> current.copy(textSize = draftTextSize) }
        }
    }
    val previewFamily = remember(prefs.font) { resolveReaderFontFamily(prefs.font) }
    val previewSample = if (prefs.enhancedClean) {
        "\u3000\u3000山高月小，水落石出。清风徐来，水波不兴。预览 ${draftTextSize}sp · ${prefs.lineSpacing}x"
    } else {
        "山高月小，水落石出。清风徐来，水波不兴。预览 ${draftTextSize}sp · ${prefs.lineSpacing}x"
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            "设置",
            Modifier
                .fillMaxWidth()
                .padding(
                    start = metrics.topStatusHorizontalDp.dp,
                    end = metrics.topStatusHorizontalDp.dp,
                    top = 9.dp,
                    bottom = 2.dp
                ),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
            style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
        )
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            showEdgeFade = true,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = 3.dp,
                bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
            ),
            autoCentering = null
        ) {
            settingsSwitchItems(prefs, model)
        item(key = "pref-size-label") {
            WatchSectionHeader("字号 ${draftTextSize}sp")
        }
        item(key = "pref-size-slider") {
            WearSlider(
                value = draftTextSize.toFloat(),
                onValueChange = { value -> draftTextSize = value.roundToInt() },
                valueRange = 12f..26f,
                steps = 13,
                colors = watchSliderColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item(key = "pref-typography-preview") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "实时排版预览",
                        color = MaterialTheme.colorScheme.primary,
                        style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        "${draftTextSize}sp · ${prefs.lineSpacing}x",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall
                    )
                }
                Text(
                    previewSample,
                    fontSize = draftTextSize.sp,
                    lineHeight = (draftTextSize * prefs.lineSpacing).sp,
                    fontFamily = previewFamily,
                    textAlign = if (prefs.textAlign == TextAlignMode.JUSTIFY) TextAlign.Justify else TextAlign.Start,
                    letterSpacing = prefs.letterSpacingEm.em,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        settingsChoiceSections(prefs, model)
        item(key = "pref-stats-header") {
            WatchSectionHeader("阅读统计与备份")
        }
        item(key = "pref-weekly-summary") {
            WeeklyReadingCard(summary = weeklySummary)
        }
        item(key = "pref-backup-actions") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatchActionButton(
                    label = "备份",
                    onClick = backup,
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE
                )
                WatchActionButton(
                    label = "恢复",
                    onClick = restore,
                    modifier = Modifier.weight(1f),
                    tone = WatchActionTone.SURFACE
                )
            }
        }
        }
    }
}

private fun ScalingLazyListScope.settingsSwitchItems(
    prefs: Preferences,
    model: ReaderViewModel
) {
    item(key = "pref-keep-screen") {
        WearSwitchButton(
            checked = prefs.keepScreenOn,
            onCheckedChange = { checked -> model.updatePreferences { it.copy(keepScreenOn = checked) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("保持亮屏") },
            secondaryLabel = { Text("阅读正文时不自动息屏") }
        )
    }
    item(key = "pref-haptics") {
        WearSwitchButton(
            checked = prefs.haptics,
            onCheckedChange = { checked -> model.updatePreferences { it.copy(haptics = checked) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("表冠振感") },
            secondaryLabel = { Text("旋转表冠时提供棘轮反馈") }
        )
    }
    item(key = "pref-clean") {
        WearSwitchButton(
            checked = prefs.cleanTypography,
            onCheckedChange = { checked -> model.updatePreferences { it.copy(cleanTypography = checked) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("净化排版") },
            secondaryLabel = { Text("合并冗余空行与空格") }
        )
    }
    item(key = "pref-enhanced-clean") {
        WearSwitchButton(
            checked = prefs.enhancedClean,
            onCheckedChange = { checked -> model.updatePreferences { it.copy(enhancedClean = checked) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("增强段落净化") },
            secondaryLabel = { Text("自动规范段首两格缩进") }
        )
    }
    item(key = "pref-auto-advance") {
        WearSwitchButton(
            checked = prefs.autoAdvance,
            onCheckedChange = { checked -> model.updatePreferences { it.copy(autoAdvance = checked) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("进书自动滚屏") },
            secondaryLabel = { Text("打开书籍时按当前速度自动滚屏") }
        )
    }
}

private fun ScalingLazyListScope.settingsChoiceSections(
    prefs: Preferences,
    model: ReaderViewModel
) {
    settingChoiceSection(
        keyPrefix = "spacing",
        label = "行距",
        selected = prefs.lineSpacing,
        choices = listOf(
            1.2f to "紧凑",
            1.35f to "标准",
            1.6f to "宽松",
            1.85f to "疏朗"
        ),
        matches = { a, b -> abs(a - b) < 0.05f },
        onSelected = { spacing -> model.updatePreferences { it.copy(lineSpacing = spacing) } }
    )
    settingChoiceSection(
        keyPrefix = "align",
        label = "对齐方式",
        selected = prefs.textAlign,
        choices = listOf(
            TextAlignMode.START to "左对齐",
            TextAlignMode.JUSTIFY to "两端对齐"
        ),
        onSelected = { mode -> model.updatePreferences { it.copy(textAlign = mode) } }
    )
    settingChoiceSection(
        keyPrefix = "letter-spacing",
        label = "字距",
        selected = prefs.letterSpacingEm,
        choices = listOf(
            0f to "标准",
            0.03f to "宽松",
            0.06f to "疏朗"
        ),
        matches = { a, b -> abs(a - b) < 0.005f },
        onSelected = { value -> model.updatePreferences { it.copy(letterSpacingEm = value) } }
    )
    settingChoiceSection(
        keyPrefix = "display",
        label = "显示主题",
        selected = prefs.display,
        choices = listOf(
            DisplayMode.SYSTEM to "系统",
            DisplayMode.LIGHT to "浅色",
            DisplayMode.DARK to "深色",
            DisplayMode.NIGHT_RED to "夜视"
        ),
        onSelected = { mode -> model.updatePreferences { it.copy(display = mode) } }
    )
    settingChoiceSection(
        keyPrefix = "brightness",
        label = "屏幕亮度",
        selected = prefs.brightness,
        choices = listOf(
            0 to "系统",
            20 to "20%",
            45 to "45%",
            75 to "75%",
            100 to "100%"
        ),
        onSelected = { level -> model.updatePreferences { it.copy(brightness = level) } }
    )
    settingChoiceSection(
        keyPrefix = "font",
        label = "字体",
        selected = prefs.font,
        choices = listOf(
            FontMode.SANS to "默认",
            FontMode.SERIF to "宋体",
            FontMode.MONO to "等宽"
        ),
        onSelected = { mode -> model.updatePreferences { it.copy(font = mode) } }
    )
    settingChoiceSection(
        keyPrefix = "auto-scroll",
        label = "自动滚屏速度",
        selected = prefs.autoScrollSpeed,
        choices = listOf(
            24 to "慢速",
            36 to "标准",
            54 to "快速",
            78 to "极速"
        ),
        onSelected = { speed -> model.updatePreferences { it.copy(autoScrollSpeed = speed) } }
    )
    settingChoiceSection(
        keyPrefix = "tap",
        label = "点按翻页",
        selected = prefs.tapMode,
        choices = listOf(
            TapMode.LEFT_RIGHT to "左右翻页",
            TapMode.VERTICAL to "上下翻页",
            TapMode.OFF to "关闭点按"
        ),
        onSelected = { mode -> model.updatePreferences { it.copy(tapMode = mode) } }
    )
    settingChoiceSection(
        keyPrefix = "sort",
        label = "书架排序",
        selected = prefs.sort,
        choices = listOf(
            SortMode.RECENT to "最近阅读",
            SortMode.TITLE to "书名顺序",
            SortMode.PROGRESS to "阅读进度"
        ),
        onSelected = { mode -> model.updatePreferences { it.copy(sort = mode) } }
    )
    settingChoiceSection(
        keyPrefix = "daily-goal",
        label = "每日阅读目标",
        selected = prefs.dailyGoalMinutes,
        choices = listOf(
            15 to "15 分钟",
            30 to "30 分钟",
            60 to "60 分钟"
        ),
        onSelected = { minutes -> model.updatePreferences { it.copy(dailyGoalMinutes = minutes) } }
    )
}

private fun <T> ScalingLazyListScope.settingChoiceSection(
    keyPrefix: String,
    label: String,
    selected: T,
    choices: List<Pair<T, String>>,
    matches: (T, T) -> Boolean = { a, b -> a == b },
    onSelected: (T) -> Unit
) {
    item(key = "$keyPrefix-header") {
        WatchSectionHeader(label)
    }
    item(key = "$keyPrefix-options") {
        WatchSegmentedSelector(
            options = choices,
            selectedOption = selected,
            onSelect = onSelected,
            itemRole = Role.RadioButton,
            matches = matches
        )
    }
}
