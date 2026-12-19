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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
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
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone
import com.watchreader.ui.WatchCompactGridButton
import com.watchreader.ui.WatchSegmentedSelector
import com.watchreader.ui.rememberRoundMetrics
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
    val metrics = rememberRoundMetrics()
    val horizontalPad = metrics.listHorizontalDp.dp
    val currentDay = rememberCurrentDay()
    val todayMinutes = remember(days, currentDay) { ReadingLedger.minutesForDay(days, currentDay) }
    val weeklySummary = remember(days, currentDay, dailyGoalMinutes) {
        ReadingLedger.recentSummary(days, currentDay, 7, dailyGoalMinutes = dailyGoalMinutes)
    }
    val finishedCount = remember(books) { books.count { it.isFinished } }
    val orderedBooks = remember(books, sortMode, activeFilter, shelfQuery) {
        BookSorting.sort(books, sortMode, activeFilter, query = shelfQuery)
    }

    LaunchedEffect(books.isEmpty(), activeFilter) {
        state.scrollToItem(0)
    }

    CrownScalingList(
        crown = crown,
        hapticsEnabled = hapticsEnabled,
        vibration = vibration,
        modifier = Modifier.fillMaxSize(),
        showEdgeFade = true,
        contentPadding = PaddingValues(
            start = horizontalPad,
            end = horizontalPad,
            top = (pad.calculateTopPadding() - 28.dp).coerceAtLeast(12.dp),
            bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
        ),
        rotaryEnabled = true,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        autoCentering = null,
        anchorType = ScalingLazyListAnchorType.ItemStart,
        state = state
    ) {
        item(key = "shelf-header") {
            if (books.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "WatchReader",
                        style = WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                    Text(
                        "今日阅读 $todayMinutes 分",
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 1.dp),
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            } else {
                Text(
                    "WatchReader",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 1.dp),
                    textAlign = TextAlign.Center,
                    style = WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
            }
        }

        if (books.isEmpty()) {
            item(key = "actions-primary") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatchActionButton(
                        label = "传书",
                        onClick = transfer,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.TONAL,
                        icon = Icons.Default.Share
                    )
                    WatchActionButton(
                        label = "导入",
                        onClick = import,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.SURFACE,
                        icon = Icons.Default.Add
                    )
                }
            }
            item(key = "actions-secondary-empty") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatchActionButton(
                        label = "搜索",
                        onClick = search,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.SURFACE,
                        icon = Icons.Default.Search
                    )
                    WatchActionButton(
                        label = "设置",
                        onClick = settings,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.SURFACE,
                        icon = Icons.Default.Settings
                    )
                }
            }
            item(key = "empty-hint") {
                ShelfEmptyHintCard()
            }
            item(key = "actions-backup-empty") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatchActionButton(
                        label = "备份",
                        onClick = backup,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.OUTLINED
                    )
                    WatchActionButton(
                        label = "恢复",
                        onClick = restore,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.OUTLINED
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
                            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp))
                            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp, vertical = 12.dp),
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

            item(key = "shelf-reading-stats") {
                WeeklyReadingCard(
                    summary = weeklySummary,
                    totalBooks = books.size,
                    finishedBooks = finishedCount
                )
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

            if (showQuickFilter) {
                item(key = "shelf-quick-filter") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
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

            item(key = "actions-populated-1") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatchActionButton(
                        label = "传书",
                        onClick = transfer,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.TONAL,
                        icon = Icons.Default.Share
                    )
                    WatchActionButton(
                        label = "导入",
                        onClick = import,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.SURFACE,
                        icon = Icons.Default.Add
                    )
                }
            }
            item(key = "actions-populated-2") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatchActionButton(
                        label = "搜索",
                        onClick = search,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.SURFACE,
                        icon = Icons.Default.Search
                    )
                    WatchActionButton(
                        label = "设置",
                        onClick = settings,
                        modifier = Modifier.weight(1f),
                        tone = WatchActionTone.SURFACE,
                        icon = Icons.Default.Settings
                    )
                }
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
                    tone = WatchActionTone.OUTLINED
                )
            }
        }

        if (importing.active) {
            item(key = "import-progress") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp))
                        .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfEmptyHintCard() {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))
            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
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
