package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.watchreader.core.DailyReading
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.core.ReadingLedger
import com.watchreader.core.SearchHit
import com.watchreader.core.SortMode
import com.watchreader.core.TapMode
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.delay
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
    pad: PaddingValues,
    searching: Boolean = false
) {
    val metrics = rememberRoundMetrics()
    val listHorizontal = metrics.listHorizontalDp.dp
    val topArcHorizontal = metrics.topBarHorizontalDp.dp
    val cleanQuery = query.trim()

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(
                    start = topArcHorizontal,
                    end = topArcHorizontal,
                    top = 10.dp,
                    bottom = 4.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "搜索全书",
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            "书名、作者或关键词…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = WearMaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = setQuery,
                        singleLine = true,
                        textStyle = WearMaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "清空搜索") { setQuery("") }
                            .semantics { contentDescription = "清空搜索" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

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
            if (cleanQuery.length < 2) {
                item(key = "search-prompt") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            "输入书名、作者或正文关键词",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = WearMaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "至少输入 2 个字符开始匹配",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = WearMaterialTheme.typography.labelSmall
                        )
                    }
                }
            } else if (searching && hits.isEmpty()) {
                item(key = "search-loading") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "正在搜索…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = WearMaterialTheme.typography.bodyMedium
                        )
                    }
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
                item(key = "search-count") {
                    Text(
                        if (searching) "已找到 ${hits.size} 处匹配（搜索中…）" else "共 ${hits.size} 处匹配",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall
                    )
                }
                items(hits.size, key = { "${hits[it].bookId}-${hits[it].offset}-$it" }) { index ->
                    val hit = hits[index]
                    val book = books.firstOrNull { it.id == hit.bookId } ?: return@items
                    val highlightColor = MaterialTheme.colorScheme.primary
                    val highlightedContext = remember(hit.context, cleanQuery, highlightColor) {
                        highlightKeyword(hit.context, cleanQuery, highlightColor)
                    }
                    Card(
                        onClick = { open(book, hit.offset) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                highlightedContext,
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

private fun highlightKeyword(text: String, keyword: String, color: androidx.compose.ui.graphics.Color) =
    buildAnnotatedString {
        append(text)
        if (keyword.isBlank()) return@buildAnnotatedString
        var start = 0
        while (start < text.length) {
            val found = text.indexOf(keyword, startIndex = start, ignoreCase = true)
            if (found < 0) break
            addStyle(
                SpanStyle(color = color, fontWeight = FontWeight.Bold),
                found,
                found + keyword.length
            )
            start = found + keyword.length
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
    restore: () -> Unit,
    days: List<DailyReading> = emptyList()
) {
    val metrics = rememberRoundMetrics()
    val listHorizontal = metrics.listHorizontalDp.dp
    val currentDay = rememberCurrentDay()
    val weeklySummary = remember(days, currentDay) { ReadingLedger.recentSummary(days, currentDay, 7) }
    var draftTextSize by remember(prefs.textSize) { mutableIntStateOf(prefs.textSize) }
    LaunchedEffect(draftTextSize) {
        if (draftTextSize != prefs.textSize) {
            delay(220)
            model.updatePreferences { current -> current.copy(textSize = draftTextSize) }
        }
    }
    val previewFamily = when (prefs.font) {
        FontMode.SERIF -> FontFamily.Serif
        FontMode.MONO -> FontFamily.Monospace
        FontMode.SANS -> FontFamily.SansSerif
    }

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
                    "山高月小，水落石出。当前预览 ${draftTextSize}sp · ${prefs.lineSpacing}x",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = draftTextSize.sp,
                    lineHeight = (draftTextSize * prefs.lineSpacing).sp,
                    fontFamily = previewFamily,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
            item(key = "pref-weekly-summary") {
                WeeklyReadingCard(
                    todayMinutes = weeklySummary.todayMinutes,
                    weekMinutes = weeklySummary.weekMinutes,
                    activeDays = weeklySummary.activeDays,
                    dailyMinutes = weeklySummary.dailyMinutes.map { it.minutes }
                )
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

@Composable
private fun WeeklyReadingCard(
    todayMinutes: Long,
    weekMinutes: Long,
    activeDays: Int,
    dailyMinutes: List<Long>
) {
    val maxMinutes = (dailyMinutes.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "近 7 日阅读",
                style = WearMaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "本周 $weekMinutes 分",
                style = WearMaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            val bars = if (dailyMinutes.isEmpty()) List(7) { 0L } else dailyMinutes
            bars.forEach { minutes ->
                val ratio = if (minutes <= 0L) 0.16f else (minutes.toFloat() / maxMinutes).coerceIn(0.22f, 1f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height((20f * ratio).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (minutes > 0L) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                )
            }
        }
        Text(
            "今日 $todayMinutes 分 · 活跃 $activeDays/7 天",
            style = WearMaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
