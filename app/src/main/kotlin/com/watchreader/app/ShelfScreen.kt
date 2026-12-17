package com.watchreader.app

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.watchreader.core.Book
import com.watchreader.device.CrownFocusStepper
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.CompactButton as WearCompactButton
import androidx.wear.compose.material3.LinearProgressIndicator as WearLinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState

@Composable
internal fun Shelf(
    books: List<Book>,
    days: List<com.watchreader.core.DailyReading>,
    importing: com.watchreader.core.ImportProgress,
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
    state: androidx.wear.compose.foundation.lazy.ScalingLazyListState = rememberScalingLazyListState()
) {
    var emptyShelfFocus by rememberSaveable { mutableIntStateOf(0) }
    val focusStepper = remember(books.isEmpty()) { CrownFocusStepper() }
    val layoutDirection = LocalLayoutDirection.current
    val focusColor = MaterialTheme.colorScheme.primary
    fun Modifier.actionFocus(index: Int): Modifier =
        if (books.isNotEmpty()) this else border(
            2.dp,
            if (emptyShelfFocus == index) focusColor else Color.Transparent,
            CircleShape
        ).semantics { selected = emptyShelfFocus == index }

    LaunchedEffect(focusCrown, books.isEmpty(), hapticsEnabled, vibration, state) {
        if (books.isNotEmpty()) return@LaunchedEffect
        CrownEventCollector.collect(focusCrown) { delta ->
            val next = focusStepper.consume(delta, emptyShelfFocus, 6)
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
        modifier = Modifier.fillMaxSize().padding(
            start = pad.calculateLeftPadding(layoutDirection),
            end = pad.calculateRightPadding(layoutDirection)
        ),
        contentPadding = PaddingValues(
            top = pad.calculateTopPadding() + 8.dp,
            bottom = pad.calculateBottomPadding() + 8.dp
        ),
        rotaryEnabled = books.isNotEmpty(),
        state = state
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("WatchReader", style = WearMaterialTheme.typography.titleLarge)
                Text(
                    "今日阅读 ${days.firstOrNull()?.seconds?.div(60) ?: 0} 分",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WearCompactButton(import, Modifier.weight(1f).actionFocus(0)) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = androidx.wear.compose.material3.LocalContentColor.current)
                    Text("导入")
                }
                WearCompactButton(search, Modifier.weight(1f).actionFocus(1)) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = androidx.wear.compose.material3.LocalContentColor.current)
                    Text("搜索")
                }
            }
        }
        if (books.isEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WearCompactButton(transfer, Modifier.weight(1f).actionFocus(2)) { Text("传书") }
                    WearCompactButton(settings, Modifier.weight(1f).actionFocus(3)) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = androidx.wear.compose.material3.LocalContentColor.current)
                        Text("设置")
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("还没有书", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "导入 TXT、EPUB、FB2 或 MOBI",
                        modifier = Modifier.padding(vertical = 4.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WearCompactButton(backup, Modifier.weight(1f).actionFocus(4)) { Text("备份") }
                    WearCompactButton(restore, Modifier.weight(1f).actionFocus(5)) { Text("恢复") }
                }
            }
        } else {
            books.sortedByDescending { it.openedAt }.forEach { book ->
                item { BookCard(book, open, delete) }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WearCompactButton(transfer, Modifier.weight(1f)) { Text("传书") }
                    WearCompactButton(settings, Modifier.weight(1f)) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = androidx.wear.compose.material3.LocalContentColor.current)
                        Text("设置")
                    }
                }
            }
        }
        if (importing.active) {
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(importing.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun BookCard(book: Book, open: (Book) -> Unit, delete: (Book) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        WearButton(onClick = { open(book) }, modifier = Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                WearLinearProgressIndicator(
                    progress = { book.fraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "${book.format} · ${book.percent}% · ${book.chapters} 章",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        WearCompactButton(onClick = { delete(book) }) {
            Icon(Icons.Default.Delete, contentDescription = "删除《${book.title}》", tint = androidx.wear.compose.material3.LocalContentColor.current)
        }
    }
}
