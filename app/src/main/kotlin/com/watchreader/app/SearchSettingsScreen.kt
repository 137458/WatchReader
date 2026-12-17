package com.watchreader.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.selected
import com.watchreader.core.Book
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.core.SearchHit
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.roundToInt
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.CompactButton as WearCompactButton
import androidx.wear.compose.material3.RadioButton as WearRadioButton
import androidx.wear.compose.material3.Slider as WearSlider
import androidx.wear.compose.material3.SwitchButton as WearSwitchButton
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme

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
    Column(
        Modifier.fillMaxSize().padding(
            start = pad.calculateLeftPadding(layoutDirection),
            end = pad.calculateRightPadding(layoutDirection),
            top = pad.calculateTopPadding(),
            bottom = pad.calculateBottomPadding()
        )
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = setQuery,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            singleLine = true,
            label = { Text("搜索全书") }
        )
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp)
        ) {
            if (query.isBlank()) {
                item {
                    Text(
                        "输入书名或正文关键词",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (hits.isEmpty()) {
                item {
                    Text(
                        "没有匹配内容",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                hits.forEach { hit ->
                    val book = books.firstOrNull { it.id == hit.bookId } ?: return@forEach
                    item {
                        WearButton(onClick = { open(book, hit.offset) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(hit.context, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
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
    Column(
        Modifier.fillMaxSize().padding(
            start = pad.calculateLeftPadding(layoutDirection),
            end = pad.calculateRightPadding(layoutDirection),
            top = pad.calculateTopPadding(),
            bottom = pad.calculateBottomPadding()
        )
    ) {
        Text(
            "设置",
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            textAlign = TextAlign.Center,
            style = WearMaterialTheme.typography.titleLarge
        )
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            item {
                WearSwitchButton(
                    checked = prefs.keepScreenOn,
                    onCheckedChange = { checked -> model.updatePreferences { it.copy(keepScreenOn = checked) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("保持亮屏") }
                )
            }
            item {
                WearSwitchButton(
                    checked = prefs.haptics,
                    onCheckedChange = { checked -> model.updatePreferences { it.copy(haptics = checked) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("表冠振感") }
                )
            }
            item {
                WearSwitchButton(
                    checked = prefs.cleanTypography,
                    onCheckedChange = { checked -> model.updatePreferences { it.copy(cleanTypography = checked) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("净化排版") }
                )
            }
            item { Text("字号 ${prefs.textSize}sp", style = MaterialTheme.typography.titleSmall) }
            item {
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
            item {
                SettingChoice(
                    label = "显示主题",
                    selected = prefs.display,
                    choices = listOf(
                        DisplayMode.SYSTEM to "系统",
                        DisplayMode.LIGHT to "浅色",
                        DisplayMode.DARK to "深色"
                    ),
                    onSelected = { mode -> model.updatePreferences { it.copy(display = mode) } }
                )
            }
            item {
                SettingChoice(
                    label = "字体",
                    selected = prefs.font,
                    choices = listOf(
                        FontMode.SANS to "默认",
                        FontMode.SERIF to "衬线",
                        FontMode.MONO to "等宽"
                    ),
                    onSelected = { mode -> model.updatePreferences { it.copy(font = mode) } }
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WearCompactButton(backup, Modifier.weight(1f)) { Text("备份") }
                    WearCompactButton(restore, Modifier.weight(1f)) { Text("恢复") }
                }
            }
        }
    }
}

@Composable
private fun <T> SettingChoice(
    label: String,
    selected: T,
    choices: List<Pair<T, String>>,
    onSelected: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        choices.forEach { (value, text) ->
            WearRadioButton(
                selected = value == selected,
                onSelect = { onSelected(value) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
}
