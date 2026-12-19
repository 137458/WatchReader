package com.watchreader.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.BookSorting
import com.watchreader.core.DailyReading
import com.watchreader.core.ImportProgress
import com.watchreader.core.ReadingLedger
import com.watchreader.core.ShelfFilter
import com.watchreader.core.SortMode
import com.watchreader.device.GearVibration
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone
import com.watchreader.ui.WatchCompactGridButton
import com.watchreader.ui.WatchListScreen
import com.watchreader.ui.WatchPageTitle
import com.watchreader.ui.WatchSegmentedSelector
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

private val SHELF_FILTER_OPTIONS = listOf(
    ShelfFilter.ALL to "全部",
    ShelfFilter.UNFINISHED to "未读完",
    ShelfFilter.FINISHED to "已读完"
)

@Composable
internal fun rememberCurrentDay(): String {
    var currentDay by remember { mutableStateOf(LocalDate.now().toString()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val today = LocalDate.now().toString()
                if (today != currentDay) currentDay = today
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay()
            val waitMillis = ChronoUnit.MILLIS.between(now, nextMidnight).coerceAtLeast(1_000L)
            delay(waitMillis)
            currentDay = LocalDate.now().toString()
        }
    }
    return currentDay
}

/**
 * 重设计后的 Wear M3 Expressive 书架首页：
 * - 基于 [WatchListScreen]（ScreenScaffold + ScalingLazyColumn + CrownScrollPhysics），
 *   消除圆屏裁切、滑动掉帧与边缘误吞点击；
 * - 快捷操作栏（传书/导入/搜索/设置）全部采用统一中性风格，紧邻主卡一滑即达，彻底修复「传书」常亮问题；
 * - 首页仅保留轻量一行阅读摘要，7 日柱状图完整统计收敛至设置页，首屏聚焦阅读。
 */
@Composable
internal fun Shelf(
    books: List<Book>,
    days: List<DailyReading>,
    importing: ImportProgress,
    hapticsEnabled: Boolean,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    pad: PaddingValues,
    import: () -> Unit,
    search: () -> Unit,
    settings: () -> Unit,
    transfer: () -> Unit,
    backup: () -> Unit,
    restore: () -> Unit,
    open: (Book) -> Unit,
    delete: (Book) -> Unit,
    sortMode: SortMode = SortMode.RECENT,
    state: ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 0),
    filter: ShelfFilter = ShelfFilter.ALL,
    dailyGoalMinutes: Int = 15,
    onFilterChange: (ShelfFilter) -> Unit = {},
    onTogglePin: (Book) -> Unit = {},
    onToggleFinished: (Book) -> Unit = {}
) {
    var activeFilter by rememberSaveable(filter) { mutableStateOf(filter) }
    var showQuickFilter by rememberSaveable { mutableStateOf(false) }
    var shelfQuery by rememberSaveable { mutableStateOf("") }
    val currentDay = rememberCurrentDay()
    val todayMinutes = remember(days, currentDay) { ReadingLedger.minutesForDay(days, currentDay) }
    val weeklySummary = remember(days, currentDay, dailyGoalMinutes) {
        ReadingLedger.recentSummary(days, currentDay, 7, dailyGoalMinutes = dailyGoalMinutes)
    }
    val orderedBooks = remember(books, sortMode, activeFilter, shelfQuery) {
        BookSorting.sort(books, sortMode, activeFilter, query = shelfQuery)
    }

    LaunchedEffect(books.isEmpty(), activeFilter) {
        state.scrollToItem(0)
    }

    WatchListScreen(
        crown = crown,
        hapticsEnabled = hapticsEnabled,
        vibration = vibration,
        state = state,
        itemSpacing = 8.dp
    ) {
        item(key = "shelf-header") {
            WatchPageTitle(
                title = "WatchReader",
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (books.isEmpty()) {
            item(key = "actions-empty-grid") {
                ShelfQuickActionsGrid(
                    transfer = transfer,
                    import = import,
                    search = search,
                    settings = settings
                )
            }
            item(key = "shelf-today-pill") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "今日阅读 $todayMinutes 分",
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            item(key = "empty-hint") {
                ShelfEmptyHintCard()
            }
            item(key = "actions-backup-empty") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        } else {
            val heroBook = orderedBooks.firstOrNull()
            val restBooks = if (orderedBooks.size > 1) orderedBooks.drop(1) else emptyList()

            if (heroBook != null) {
                item(key = heroBook.id) {
                    BookCard(
                        book = heroBook,
                        isLatest = sortMode == SortMode.RECENT,
                        hero = true,
                        open = open,
                        delete = delete,
                        onTogglePin = onTogglePin,
                        onToggleFinished = onToggleFinished
                    )
                }
            } else {
                item(key = "shelf-filter-empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "当前筛选下没有书籍",
                            style = WearMaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        WatchActionButton(
                            label = "显示全部",
                            onClick = {
                                activeFilter = ShelfFilter.ALL
                                shelfQuery = ""
                                onFilterChange(ShelfFilter.ALL)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            tone = WatchActionTone.TONAL
                        )
                    }
                }
            }

            // 轻量一行阅读摘要（完整 7 日柱状图收敛在设置页，首页清爽不掉帧）
            item(key = "shelf-reading-digest") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable(role = Role.Button, onClick = settings)
                        .semantics { contentDescription = "今日阅读摘要，点按进入设置查看七日统计" }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "今日 ${weeklySummary.todayMinutes}/${weeklySummary.dailyGoalMinutes} 分",
                        style = WearMaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (weeklySummary.goalReachedToday) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1
                    )
                    Text(
                        "本周 ${weeklySummary.weekMinutes} 分 · ${books.size}本",
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            item(key = "shelf-filter-bar") {
                WatchSegmentedSelector(
                    options = SHELF_FILTER_OPTIONS,
                    selectedOption = activeFilter,
                    onSelect = { next ->
                        activeFilter = next
                        onFilterChange(next)
                    },
                    itemRole = Role.Tab
                )
            }

            item(key = "actions-filter-toggle") {
                WatchActionButton(
                    label = if (showQuickFilter) "收起书名筛选" else "筛选书名或作者",
                    onClick = {
                        if (showQuickFilter && shelfQuery.isNotBlank()) {
                            shelfQuery = ""
                        }
                        showQuickFilter = !showQuickFilter
                    },
                    modifier = Modifier.fillMaxWidth(),
                    tone = WatchActionTone.SURFACE
                )
            }

            if (showQuickFilter) {
                item(key = "shelf-quick-filter") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            BasicTextField(
                                value = shelfQuery,
                                onValueChange = { shelfQuery = it },
                                singleLine = true,
                                textStyle = WearMaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (shelfQuery.isEmpty()) {
                                        Text(
                                            "筛选书名或作者",
                                            style = WearMaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    inner()
                                }
                            )
                        }
                        if (shelfQuery.isNotEmpty()) {
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { shelfQuery = "" }
                                    .semantics { contentDescription = "清除筛选" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (restBooks.isNotEmpty()) {
                items(restBooks.size, key = { restBooks[it].id }) { index ->
                    BookCard(
                        book = restBooks[index],
                        isLatest = false,
                        hero = false,
                        open = open,
                        delete = delete,
                        onTogglePin = onTogglePin,
                        onToggleFinished = onToggleFinished
                    )
                }
            }

            // 紧凑单行 4 键统一中性快捷栏（高度仅 50dp，滚到底与末本书籍同屏可见，传书不再误导常亮）
            item(key = "actions-populated-row") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WatchCompactGridButton(
                        label = "传书",
                        icon = Icons.Default.Share,
                        onClick = transfer,
                        modifier = Modifier.weight(1f),
                        highlighted = false
                    )
                    WatchCompactGridButton(
                        label = "导入",
                        icon = Icons.Default.Add,
                        onClick = import,
                        modifier = Modifier.weight(1f),
                        highlighted = false
                    )
                    WatchCompactGridButton(
                        label = "搜索",
                        icon = Icons.Default.Search,
                        onClick = search,
                        modifier = Modifier.weight(1f),
                        highlighted = false
                    )
                    WatchCompactGridButton(
                        label = "设置",
                        icon = Icons.Default.Settings,
                        onClick = settings,
                        modifier = Modifier.weight(1f),
                        highlighted = false
                    )
                }
            }
        }

        if (importing.active) {
            item(key = "import-progress") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        importing.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = WearMaterialTheme.typography.labelMedium
                    )
                    LinearProgressIndicator(
                        progress = { if (importing.total > 0) importing.done.toFloat() / importing.total else 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfQuickActionsGrid(
    transfer: () -> Unit,
    import: () -> Unit,
    search: () -> Unit,
    settings: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WatchCompactGridButton(
                label = "传书",
                icon = Icons.Default.Share,
                onClick = transfer,
                modifier = Modifier.weight(1f),
                highlighted = false
            )
            WatchCompactGridButton(
                label = "导入",
                icon = Icons.Default.Add,
                onClick = import,
                modifier = Modifier.weight(1f),
                highlighted = false
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WatchCompactGridButton(
                label = "搜索",
                icon = Icons.Default.Search,
                onClick = search,
                modifier = Modifier.weight(1f),
                highlighted = false
            )
            WatchCompactGridButton(
                label = "设置",
                icon = Icons.Default.Settings,
                onClick = settings,
                modifier = Modifier.weight(1f),
                highlighted = false
            )
        }
    }
}

@Composable
private fun ShelfEmptyHintCard(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Star,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            "还没有书",
            style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            "可通过无线传书或本地导入添加电子书",
            style = WearMaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "支持 TXT · MD · HTML · FB2 · EPUB · MOBI · PRC · AZW",
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            style = WearMaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
