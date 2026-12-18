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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.RadioButton as WearRadioButton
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
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 阅读设置页：提供显示主题（含夜视）、字体（含宋体探测）、对齐、字距、段落净化、
 * 自动滚屏速度、每日阅读目标与近 7 日统计展示。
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

    Column(Modifier.fillMaxSize()) {
        Text(
            "设置",
            Modifier
                .fillMaxWidth()
                .padding(
                    start = metrics.topBarHorizontalDp.dp,
                    end = metrics.topBarHorizontalDp.dp,
                    top = 10.dp,
                    bottom = 2.dp
                ),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
            style = WearMaterialTheme.typography.titleMedium
        )
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            showEdgeFade = true,
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = 4.dp,
                bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
            ),
            autoCentering = AutoCenteringParams(itemIndex = 0)
        ) {
            settingsSwitchItems(prefs, model)
            item(key = "pref-size-label") {
                ListSubHeader {
                    Text("字号 ${draftTextSize}sp", fontWeight = FontWeight.SemiBold)
                }
            }
            item(key = "pref-size-slider") {
                WearSlider(
                    value = draftTextSize.toFloat(),
                    onValueChange = { value -> draftTextSize = value.roundToInt() },
                    valueRange = 12f..26f,
                    steps = 13,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item(key = "pref-typography-preview") {
                Text(
                    "山高月小，水落石出。清风徐来，水波不兴。预览 ${draftTextSize}sp · ${prefs.lineSpacing}x",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
            settingsChoiceSections(prefs, model)
            item(key = "pref-weekly-summary") {
                WeeklyReadingCard(summary = weeklySummary)
            }
            item(key = "pref-backup-actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WearFilledTonalButton(backup, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("备份") }
                    WearFilledTonalButton(restore, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("恢复") }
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
            1.6f to "宽松"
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
        ListSubHeader {
            Text(label, fontWeight = FontWeight.SemiBold)
        }
    }
    items(choices.size, key = { "$keyPrefix-$it" }) { index ->
        val (value, text) = choices[index]
        WearRadioButton(
            selected = matches(value, selected),
            onSelect = { onSelected(value) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        )
    }
}
