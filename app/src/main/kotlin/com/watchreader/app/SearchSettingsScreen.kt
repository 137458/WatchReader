package com.watchreader.app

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.RadioButton as WearRadioButton
import androidx.wear.compose.material3.Slider as WearSlider
import androidx.wear.compose.material3.SwitchButton as WearSwitchButton
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.core.SearchHit
import com.watchreader.core.SortMode
import com.watchreader.core.TapMode
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun Search(
    query: String,
    setQuery: (String) -> Unit,
    hits: List<SearchHit>,
    books: List<Book>,
    hapticsEnabled: Boolean,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    open: (Book, Int?) -> Unit,
    pad: PaddingValues
) {
    val layoutDirection = LocalLayoutDirection.current
    val startPad = pad.calculateLeftPadding(layoutDirection)
    val endPad = pad.calculateRightPadding(layoutDirection)
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = setQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = startPad, end = endPad, top = pad.calculateTopPadding() + 2.dp),
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            label = { Text("搜索全书") }
        )
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = startPad,
                end = endPad,
                top = 6.dp,
                bottom = pad.calculateBottomPadding() + 8.dp
            ),
            autoCentering = AutoCenteringParams(itemIndex = 0)
        ) {
            if (query.isBlank()) {
                item(key = "search-prompt") {
                    Text(
                        "输入书名或正文关键词",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.bodyMedium
                    )
                }
            } else if (hits.isEmpty()) {
                item(key = "search-empty") {
                    Text(
                        "没有匹配内容",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                items(hits.size, key = { "${hits[it].bookId}-${hits[it].offset}-$it" }) { index ->
                    val hit = hits[index]
                    val book = books.firstOrNull { it.id == hit.bookId } ?: return@items
                    Card(
                        onClick = { open(book, hit.offset) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                book.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.primary,
                                style = WearMaterialTheme.typography.labelLarge
                            )
                            Text(
                                hit.context,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                style = WearMaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Settings(
    prefs: Preferences,
    model: ReaderViewModel,
    hapticsEnabled: Boolean,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    pad: PaddingValues,
    backup: () -> Unit,
    restore: () -> Unit
) {
    val layoutDirection = LocalLayoutDirection.current
    val startPad = pad.calculateLeftPadding(layoutDirection)
    val endPad = pad.calculateRightPadding(layoutDirection)
    Column(Modifier.fillMaxSize()) {
        Text(
            "设置",
            Modifier
                .fillMaxWidth()
                .padding(
                    start = startPad,
                    end = endPad,
                    top = pad.calculateTopPadding() + 2.dp,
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
            contentPadding = PaddingValues(
                start = startPad,
                end = endPad,
                top = 4.dp,
                bottom = pad.calculateBottomPadding() + 8.dp
            ),
            autoCentering = AutoCenteringParams(itemIndex = 0)
        ) {
            item(key = "pref-keep-screen") {
                WearSwitchButton(
                    checked = prefs.keepScreenOn,
                    onCheckedChange = { checked -> model.updatePreferences { it.copy(keepScreenOn = checked) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("保持亮屏") }
                )
            }
            item(key = "pref-haptics") {
                WearSwitchButton(
                    checked = prefs.haptics,
                    onCheckedChange = { checked -> model.updatePreferences { it.copy(haptics = checked) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("表冠振感") }
                )
            }
            item(key = "pref-clean") {
                WearSwitchButton(
                    checked = prefs.cleanTypography,
                    onCheckedChange = { checked -> model.updatePreferences { it.copy(cleanTypography = checked) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("净化排版") }
                )
            }
            item(key = "pref-size-label") {
                ListSubHeader {
                    Text("字号 ${prefs.textSize}sp", fontWeight = FontWeight.SemiBold)
                }
            }
            item(key = "pref-size-slider") {
                WearSlider(
                    value = prefs.textSize.toFloat(),
                    onValueChange = { value ->
                        model.updatePreferences { current -> current.copy(textSize = value.roundToInt()) }
                    },
                    valueRange = 12f..26f,
                    steps = 13,
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
                keyPrefix = "display",
                label = "显示主题",
                selected = prefs.display,
                choices = listOf(
                    DisplayMode.SYSTEM to "系统",
                    DisplayMode.LIGHT to "浅色",
                    DisplayMode.DARK to "深色"
                ),
                onSelected = { mode -> model.updatePreferences { it.copy(display = mode) } }
            )
            settingChoiceSection(
                keyPrefix = "font",
                label = "字体",
                selected = prefs.font,
                choices = listOf(
                    FontMode.SANS to "默认",
                    FontMode.SERIF to "衬线",
                    FontMode.MONO to "等宽"
                ),
                onSelected = { mode -> model.updatePreferences { it.copy(font = mode) } }
            )
            item(key = "pref-backup-actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WearFilledTonalButton(backup, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("备份") }
                    WearFilledTonalButton(restore, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("恢复") }
                }
            }
        }
    }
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
