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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.semantics.Role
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
    onFilterChange: (ShelfFilter) -> Unit = {},
    onTogglePin: (Book) -> Unit = {},
    onToggleFinished: (Book) -> Unit = {}
) {
    var activeFilter by rememberSaveable(filter) { mutableStateOf(filter) }
    val metrics = rememberRoundMetrics()
    val horizontalPad = metrics.listHorizontalDp.dp
    val currentDay = rememberCurrentDay()
    val todayMinutes = remember(days, currentDay) { ReadingLedger.minutesForDay(days, currentDay) }
    val orderedBooks = remember(books, sortMode, activeFilter) {
        BookSorting.sort(books, sortMode, activeFilter)
    }

    LaunchedEffect(books.isEmpty()) {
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
        verticalArrangement = Arrangement.spacedBy(4.dp),
        autoCentering = null,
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
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 1.dp),
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "WatchReader",
                        style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                    Text(
                        "今日 $todayMinutes 分 · ${books.size} 本",
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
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
            item(key = "actions-populated-row") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    WatchCompactGridButton("导入", Icons.Default.Add, import, Modifier.weight(1f))
                    WatchCompactGridButton("搜索", Icons.Default.Search, search, Modifier.weight(1f))
                    WatchCompactGridButton("传书", Icons.Default.Share, transfer, Modifier.weight(1f))
                    WatchCompactGridButton("设置", Icons.Default.Settings, settings, Modifier.weight(1f))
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
            if (orderedBooks.isEmpty()) {
                item(key = "shelf-filter-empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(18.dp))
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
                                onFilterChange(ShelfFilter.ALL)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            tone = WatchActionTone.TONAL
                        )
                    }
                }
            } else {
                items(orderedBooks.size, key = { orderedBooks[it].id }) { index ->
                    BookCard(
                        book = orderedBooks[index],
                        isLatest = index == 0 && sortMode == SortMode.RECENT,
                        open = open,
                        delete = delete,
                        onTogglePin = onTogglePin,
                        onToggleFinished = onToggleFinished
                    )
                }
            }
        }

        if (importing.active) {
            item(key = "import-progress") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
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
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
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
