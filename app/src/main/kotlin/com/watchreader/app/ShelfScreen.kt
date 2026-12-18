package com.watchreader.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.BookSorting
import com.watchreader.core.DailyReading
import com.watchreader.core.ImportProgress
import com.watchreader.core.ReadingLedger
import com.watchreader.core.ShelfFilter
import com.watchreader.core.SortMode
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownFocusStepper
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

private val EMPTY_FOCUS_LABELS = listOf("导入", "搜索", "传书", "设置", "备份", "恢复")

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
    focusCrown: MutableSharedFlow<Float>,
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
    state: ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 1),
    filter: ShelfFilter = ShelfFilter.ALL,
    onFilterChange: (ShelfFilter) -> Unit = {},
    onTogglePin: (Book) -> Unit = {},
    onToggleFinished: (Book) -> Unit = {}
) {
    var emptyShelfFocus by rememberSaveable { mutableIntStateOf(0) }
    var activeFilter by rememberSaveable(filter) { mutableStateOf(filter) }
    val focusStepper = remember(books.isEmpty()) { CrownFocusStepper() }
    val emptyFocusRequester = remember { FocusRequester() }
    val metrics = rememberRoundMetrics()
    val horizontalPad = metrics.listHorizontalDp.dp
    val currentDay = rememberCurrentDay()
    val todayMinutes = remember(days, currentDay) { ReadingLedger.minutesForDay(days, currentDay) }
    val orderedBooks = remember(books, sortMode, activeFilter) {
        BookSorting.sort(books, sortMode, activeFilter)
    }

    val triggerFocusedEmptyAction: () -> Unit = {
        when (emptyShelfFocus) {
            0 -> import()
            1 -> search()
            2 -> transfer()
            3 -> settings()
            4 -> backup()
            5 -> restore()
        }
    }

    LaunchedEffect(books.isEmpty()) {
        if (books.isEmpty()) {
            emptyShelfFocus = 0
            state.scrollToItem(1)
            runCatching { emptyFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(focusCrown, books.isEmpty(), hapticsEnabled, vibration, state) {
        if (books.isNotEmpty()) return@LaunchedEffect
        CrownEventCollector.collect(focusCrown) { delta ->
            val next = focusStepper.consume(delta, emptyShelfFocus, EMPTY_FOCUS_LABELS.size)
            if (next != emptyShelfFocus) {
                emptyShelfFocus = next
                if (hapticsEnabled) vibration.onFocusStep()
                state.scrollToItem(when (next) { 0, 1 -> 1; 2, 3 -> 2; else -> 4 })
            }
        }
    }

    CrownScalingList(
        crown = crown,
        hapticsEnabled = hapticsEnabled,
        vibration = vibration,
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(emptyFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (!books.isEmpty()) return@onPreviewKeyEvent false
                val isConfirmKey = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                if (!isConfirmKey) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) {
                    triggerFocusedEmptyAction()
                }
                true
            },
        showEdgeFade = true,
        contentPadding = PaddingValues(
            start = horizontalPad,
            end = horizontalPad,
            top = if (books.isEmpty()) {
                (pad.calculateTopPadding() - 16.dp).coerceAtLeast(18.dp)
            } else {
                (pad.calculateTopPadding() - 24.dp).coerceAtLeast(14.dp)
            },
            bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
        ),
        rotaryEnabled = books.isNotEmpty(),
        verticalArrangement = Arrangement.spacedBy(if (books.isEmpty()) 6.dp else 4.dp),
        autoCentering = if (books.isEmpty()) AutoCenteringParams(itemIndex = 0) else null,
        state = state
    ) {
        item(key = "shelf-header") {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "WatchReader",
                    style = WearMaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (books.isEmpty()) "今日阅读 $todayMinutes 分" else "今日 $todayMinutes 分 · ${books.size} 本",
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (books.isEmpty()) {
                        Text(
                            "表冠·${EMPTY_FOCUS_LABELS[emptyShelfFocus]}",
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            style = WearMaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (books.isEmpty()) {
            item(key = "actions-primary") {
                ShelfActionPairRow(
                    leftLabel = "导入", leftIcon = Icons.Default.Add, leftFocused = emptyShelfFocus == 0, onLeftClick = import,
                    rightLabel = "搜索", rightIcon = Icons.Default.Search, rightFocused = emptyShelfFocus == 1, onRightClick = search
                )
            }
            item(key = "actions-secondary-empty") {
                ShelfActionPairRow(
                    leftLabel = "传书", leftIcon = null, leftFocused = emptyShelfFocus == 2, onLeftClick = transfer,
                    rightLabel = "设置", rightIcon = Icons.Default.Settings, rightFocused = emptyShelfFocus == 3, onRightClick = settings
                )
            }
            item(key = "empty-hint") {
                ShelfEmptyHintCard()
            }
            item(key = "actions-backup-empty") {
                ShelfActionPairRow(
                    leftLabel = "备份", leftIcon = null, leftFocused = emptyShelfFocus == 4, onLeftClick = backup,
                    rightLabel = "恢复", rightIcon = null, rightFocused = emptyShelfFocus == 5, onRightClick = restore
                )
            }
        } else {
            item(key = "actions-populated-row") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShelfCompactActionChip("导入", import, Modifier.weight(1f))
                    ShelfCompactActionChip("搜索", search, Modifier.weight(1f))
                    ShelfCompactActionChip("传书", transfer, Modifier.weight(1f))
                    ShelfCompactActionChip("设置", settings, Modifier.weight(1f))
                }
            }
            item(key = "shelf-filter-bar") {
                ShelfFilterBar(
                    activeFilter = activeFilter,
                    onSelect = { next ->
                        activeFilter = next
                        onFilterChange(next)
                    }
                )
            }
            if (orderedBooks.isEmpty()) {
                item(key = "shelf-filter-empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "当前筛选下没有书籍",
                            style = WearMaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        FilledTonalButton(
                            onClick = {
                                activeFilter = ShelfFilter.ALL
                                onFilterChange(ShelfFilter.ALL)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics { role = Role.Button }
                        ) {
                            Text("显示全部")
                        }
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
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(importing.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = WearMaterialTheme.typography.labelMedium)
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
private fun ShelfActionPairRow(
    leftLabel: String,
    leftIcon: ImageVector?,
    leftFocused: Boolean,
    onLeftClick: () -> Unit,
    rightLabel: String,
    rightIcon: ImageVector?,
    rightFocused: Boolean,
    onRightClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ShelfActionPill(leftLabel, leftIcon, leftFocused, true, onLeftClick, Modifier.weight(1f))
        ShelfActionPill(rightLabel, rightIcon, rightFocused, true, onRightClick, Modifier.weight(1f))
    }
}

@Composable
private fun ShelfEmptyHintCard() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text("还没有书", style = WearMaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "支持 TXT · MD · HTML · FB2 · EPUB · MOBI · PRC · AZW",
            style = WearMaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ShelfCompactActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button },
        shape = CircleShape,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 3.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = WearMaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun ShelfFilterBar(
    activeFilter: ShelfFilter,
    onSelect: (ShelfFilter) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SHELF_FILTER_OPTIONS.forEach { (option, label) ->
            val isSelected = activeFilter == option
            FilledTonalButton(
                onClick = { onSelect(option) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    },
                shape = CircleShape,
                colors = if (isSelected) {
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                border = if (isSelected) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text(
                    label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = WearMaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun ShelfActionPill(
    label: String,
    icon: ImageVector?,
    focused: Boolean,
    selectionTrackable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(WatchMotion.DUR_CONTENT_CHANGE),
        label = "pill-focus-scale"
    )
    val colors = if (focused) {
        ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    } else {
        ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    }
    val border = if (focused) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val pillModifier = (if (selectionTrackable) {
        modifier.heightIn(min = 48.dp).semantics { selected = focused }
    } else {
        modifier.heightIn(min = 48.dp)
    }).graphicsLayer {
        scaleX = scale
        scaleY = scale
    }

    FilledTonalButton(
        onClick = onClick,
        modifier = pillModifier,
        shape = CircleShape,
        colors = colors,
        border = border,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = LocalContentColor.current
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = WearMaterialTheme.typography.labelLarge
            )
        }
    }
}
