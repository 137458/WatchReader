package com.watchreader.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.RevealDirection
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberRevealState
import com.watchreader.core.Book
import com.watchreader.core.BookSorting
import com.watchreader.core.DailyReading
import com.watchreader.core.ImportProgress
import com.watchreader.core.ReadingLedger
import com.watchreader.core.SortMode
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownFocusStepper
import com.watchreader.device.GearVibration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

private val EMPTY_FOCUS_LABELS = listOf("导入", "搜索", "传书", "设置", "备份", "恢复")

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
    state: ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 1)
) {
    var emptyShelfFocus by rememberSaveable { mutableIntStateOf(0) }
    val focusStepper = remember(books.isEmpty()) { CrownFocusStepper() }
    val emptyFocusRequester = remember { FocusRequester() }
    val metrics = rememberRoundMetrics()
    val horizontalPad = metrics.listHorizontalDp.dp
    val currentDay = rememberCurrentDay()
    val todayMinutes = remember(days, currentDay) { ReadingLedger.minutesForDay(days, currentDay) }
    val orderedBooks = remember(books, sortMode) { BookSorting.sort(books, sortMode) }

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
            top = (pad.calculateTopPadding() - 16.dp).coerceAtLeast(18.dp),
            bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
        ),
        rotaryEnabled = books.isNotEmpty(),
        autoCentering = if (books.isEmpty()) AutoCenteringParams(itemIndex = 0) else AutoCenteringParams(itemIndex = 1),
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

        item(key = "actions-primary") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ShelfActionPill(
                    label = "导入",
                    icon = Icons.Default.Add,
                    focused = books.isEmpty() && emptyShelfFocus == 0,
                    selectionTrackable = books.isEmpty(),
                    onClick = import,
                    modifier = Modifier.weight(1f)
                )
                ShelfActionPill(
                    label = "搜索",
                    icon = Icons.Default.Search,
                    focused = books.isEmpty() && emptyShelfFocus == 1,
                    selectionTrackable = books.isEmpty(),
                    onClick = search,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (books.isEmpty()) {
            item(key = "actions-secondary-empty") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShelfActionPill(
                        label = "传书",
                        icon = null,
                        focused = emptyShelfFocus == 2,
                        selectionTrackable = true,
                        onClick = transfer,
                        modifier = Modifier.weight(1f)
                    )
                    ShelfActionPill(
                        label = "设置",
                        icon = Icons.Default.Settings,
                        focused = emptyShelfFocus == 3,
                        selectionTrackable = true,
                        onClick = settings,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item(key = "empty-hint") {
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
                        "支持 TXT · EPUB · FB2 · MOBI",
                        style = WearMaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item(key = "actions-backup-empty") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShelfActionPill(
                        label = "备份",
                        icon = null,
                        focused = emptyShelfFocus == 4,
                        selectionTrackable = true,
                        onClick = backup,
                        modifier = Modifier.weight(1f)
                    )
                    ShelfActionPill(
                        label = "恢复",
                        icon = null,
                        focused = emptyShelfFocus == 5,
                        selectionTrackable = true,
                        onClick = restore,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            item(key = "actions-secondary-populated") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShelfActionPill(
                        label = "传书",
                        icon = null,
                        focused = false,
                        selectionTrackable = false,
                        onClick = transfer,
                        modifier = Modifier.weight(1f)
                    )
                    ShelfActionPill(
                        label = "设置",
                        icon = Icons.Default.Settings,
                        focused = false,
                        selectionTrackable = false,
                        onClick = settings,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            items(orderedBooks.size, key = { orderedBooks[it].id }) { index ->
                BookCard(
                    book = orderedBooks[index],
                    isLatest = index == 0 && sortMode == SortMode.RECENT,
                    open = open,
                    delete = delete
                )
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

@Composable
private fun BookCard(
    book: Book,
    isLatest: Boolean,
    open: (Book) -> Unit,
    delete: (Book) -> Unit
) {
    val revealState = rememberRevealState()
    val (badgeBg, badgeFg) = formatBadgeColors(book.format)
    SwipeToReveal(
        primaryAction = {
            PrimaryActionButton(
                onClick = { delete(book) },
                icon = { Icon(Icons.Default.Delete, contentDescription = "删除《${book.title}》") },
                text = { Text("删除") }
            )
        },
        onSwipePrimaryAction = { delete(book) },
        revealState = revealState,
        revealDirection = RevealDirection.RightToLeft,
        modifier = Modifier.fillMaxWidth()
    ) {
        Card(
            onClick = { open(book) },
            onLongClick = { delete(book) },
            onLongClickLabel = "删除《${book.title}》",
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isLatest) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = if (isLatest) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        book.title,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        book.format,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeBg)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                        color = badgeFg,
                        style = WearMaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(book.fraction.coerceIn(0f, 1f))
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (book.percent >= 100) "已读完 · ${book.chapters} 章" else "${book.percent}% · ${book.chapters} 章",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val trailingLabel = when {
                        isLatest && book.bookmarks.isNotEmpty() -> "最近 · ${book.bookmarks.size}签"
                        isLatest -> "最近 · 继续"
                        book.bookmarks.isNotEmpty() -> "${book.bookmarks.size} 签"
                        else -> null
                    }
                    if (trailingLabel != null) {
                        Text(
                            trailingLabel,
                            color = if (isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                            style = WearMaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun formatBadgeColors(format: String): Pair<Color, Color> = when (format.uppercase()) {
    "EPUB" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    "MOBI", "AZW3", "AZW", "PRC" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    "FB2", "HTML", "HTM" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.primary
}
