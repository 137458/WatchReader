package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RevealDirection
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberRevealState
import com.watchreader.core.Bookmark
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone
import com.watchreader.ui.WatchOverlay
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ChapterScreen(
    open: OpenBook,
    currentOffset: Int,
    select: (Int) -> Unit,
    crown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    pad: PaddingValues
) {
    val metrics = rememberRoundMetrics()
    val listHorizontal = metrics.listHorizontalDp.dp
    val currentChapterStart = open.document.index.chapterAt(currentOffset).start
    val chapters = open.document.index.chapters
    val documentLength = open.document.index.length.coerceAtLeast(1)
    val currentIndex = chapters.indexOfFirst { it.start == currentChapterStart }
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val scope = rememberCoroutineScope()

    LaunchedEffect(open.book.id, currentChapterStart) {
        if (currentIndex >= 0) state.scrollToItem(currentIndex + 1)
    }

    Box(Modifier.fillMaxSize()) {
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.fillMaxSize(),
            showEdgeFade = true,
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = (pad.calculateTopPadding() - 20.dp).coerceAtLeast(20.dp),
                bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
            ),
            autoCentering = null,
            state = state
        ) {
            item(key = "chapter-header") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        "目录",
                        color = M3MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center
                    )
                    if (chapters.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "共 ${chapters.size} 章",
                                color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall
                            )
                            if (currentIndex >= 0) {
                                Text(
                                    "定位第 ${currentIndex + 1} 章",
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(M3MaterialTheme.colorScheme.primaryContainer)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    color = M3MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
            if (chapters.isEmpty()) {
                item(key = "chapter-empty") {
                    Text(
                        "没有章节",
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(chapters.size, key = { "${chapters[it].start}-$it" }) { index ->
                    val chapter = chapters[index]
                    val isCurrent = chapter.start == currentChapterStart
                    val chapterPercent = (chapter.start.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
                    Card(
                        onClick = { select(chapter.start) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription = if (isCurrent) "当前章节 ${chapter.title}" else "打开章节 ${chapter.title}"
                                role = Role.Button
                                selected = isCurrent
                            },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrent) M3MaterialTheme.colorScheme.primaryContainer else M3MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (isCurrent) M3MaterialTheme.colorScheme.onPrimaryContainer else M3MaterialTheme.colorScheme.onSurface
                        ),
                        border = if (isCurrent) BorderStroke(1.dp, M3MaterialTheme.colorScheme.primary) else BorderStroke(0.8.dp, M3MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCurrent) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(M3MaterialTheme.colorScheme.primary)
                                )
                            }
                            Text(
                                (index + 1).toString().padStart(2, '0'),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isCurrent) M3MaterialTheme.colorScheme.primary
                                        else M3MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                color = if (isCurrent) M3MaterialTheme.colorScheme.onPrimary else M3MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                chapter.title,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isCurrent) M3MaterialTheme.colorScheme.onPrimaryContainer else M3MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                if (isCurrent) "当前" else "$chapterPercent%",
                                color = if (isCurrent) M3MaterialTheme.colorScheme.primary else M3MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal),
                                maxLines = 1
                            )
                        }
                    }
                }
                if (currentIndex >= 0 && chapters.size > 6) {
                    item(key = "chapter-back-to-current") {
                        WatchActionButton(
                            label = "回到当前章",
                            onClick = { scope.launch { state.animateScrollToItem(currentIndex + 1) } },
                            modifier = Modifier.fillMaxWidth(),
                            tone = WatchActionTone.TONAL
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BookmarkScreen(
    open: OpenBook,
    select: (Int) -> Unit,
    crown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    pad: PaddingValues,
    onDelete: (String) -> Unit = {},
    onUpdateNote: (String, String) -> Unit = { _, _ -> }
) {
    val bookmarks = open.book.bookmarks
    val documentLength = open.document.index.length.coerceAtLeast(1)
    val metrics = rememberRoundMetrics()
    val listHorizontal = metrics.listHorizontalDp.dp
    var editingBookmark by remember(open.book.id) { mutableStateOf<Bookmark?>(null) }
    var noteDraft by remember(open.book.id) { mutableStateOf("") }
    val suspendedCrown = remember { MutableSharedFlow<Float>() }
    val listCrown = if (editingBookmark != null) suspendedCrown else crown

    Box(Modifier.fillMaxSize()) {
        CrownScalingList(
            crown = listCrown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.fillMaxSize(),
            showEdgeFade = true,
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = (pad.calculateTopPadding() - 20.dp).coerceAtLeast(20.dp),
                bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
            ),
            autoCentering = null
        ) {
            item(key = "bookmark-header") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "书签",
                        color = M3MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center
                    )
                    if (bookmarks.isNotEmpty()) {
                        Text(
                            "共 ${bookmarks.size} 个 · 左滑或长按删除",
                            color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
            if (bookmarks.isEmpty()) {
                item(key = "bookmark-empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(M3MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "还没有书签",
                            color = M3MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "阅读页点击底部「书签」即可添加",
                            color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(bookmarks.size, key = { bookmarks[it].id }) { index ->
                    val bookmark = bookmarks[index]
                    val chapter = open.document.index.chapterAt(bookmark.offset)
                    val label = bookmark.label.ifBlank { chapter.title }
                    val note = bookmark.note.trim()
                    val rawExcerpt = open.document.excerptAround(bookmark.offset, 42)
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    val dedupExcerpt = if (note.isBlank() && rawExcerpt.startsWith(label)) {
                        rawExcerpt.removePrefix(label).trim().ifBlank { chapter.title }
                    } else {
                        rawExcerpt.ifBlank { chapter.title }
                    }
                    val bookmarkPercent = (bookmark.offset.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
                    val revealState = rememberRevealState()
                    var confirmDelete by remember(bookmark.id) { mutableStateOf(false) }

                    SwipeToReveal(
                        primaryAction = {
                            PrimaryActionButton(
                                onClick = { onDelete(bookmark.id) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics {
                                        contentDescription = "删除书签 $label"
                                        role = Role.Button
                                    },
                                icon = { Icon(Icons.Default.Delete, contentDescription = "删除书签 $label") },
                                text = { Text("删除") }
                            )
                        },
                        onSwipePrimaryAction = { onDelete(bookmark.id) },
                        revealState = revealState,
                        revealDirection = RevealDirection.RightToLeft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Card(
                            onClick = { if (confirmDelete) confirmDelete = false else select(bookmark.offset) },
                            onLongClick = { confirmDelete = !confirmDelete },
                            onLongClickLabel = "管理书签 $label",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics {
                                    contentDescription = if (note.isNotBlank()) {
                                        "跳转到书签 $label，备注 $note，$dedupExcerpt"
                                    } else {
                                        "跳转到书签 $label，$dedupExcerpt"
                                    }
                                    role = Role.Button
                                },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = M3MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = M3MaterialTheme.colorScheme.onSurface
                            ),
                            border = BorderStroke(
                                if (confirmDelete) 1.dp else 0.8.dp,
                                if (confirmDelete) M3MaterialTheme.colorScheme.error else M3MaterialTheme.colorScheme.outlineVariant
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        label,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = M3MaterialTheme.colorScheme.tertiary,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        "$bookmarkPercent%",
                                        color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                if (confirmDelete) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            WatchActionButton(
                                                label = "备注",
                                                onClick = {
                                                    confirmDelete = false
                                                    noteDraft = bookmark.note
                                                    editingBookmark = bookmark
                                                },
                                                modifier = Modifier.weight(1f),
                                                tone = WatchActionTone.TONAL,
                                                shape = RoundedCornerShape(14.dp),
                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                            )
                                            WatchActionButton(
                                                label = "删除",
                                                onClick = { onDelete(bookmark.id) },
                                                modifier = Modifier.weight(1f),
                                                tone = WatchActionTone.DESTRUCTIVE,
                                                shape = RoundedCornerShape(14.dp),
                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                            )
                                        }
                                        WatchActionButton(
                                            label = "取消",
                                            onClick = { confirmDelete = false },
                                            modifier = Modifier.fillMaxWidth(),
                                            tone = WatchActionTone.OUTLINED,
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                        )
                                    }
                                } else {
                                    if (note.isNotBlank()) {
                                        Text(
                                            note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = M3MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        dedupExcerpt,
                                        style = if (note.isNotBlank()) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                                        color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        editingBookmark?.let { target ->
            WatchOverlay(
                title = "书签备注",
                crown = crown,
                hapticsEnabled = hapticsEnabled,
                vibration = vibration,
                onDismiss = { editingBookmark = null }
            ) {
                item(key = "note-input") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(M3MaterialTheme.colorScheme.surfaceContainer)
                            .border(BorderStroke(1.dp, M3MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = noteDraft,
                            onValueChange = { noteDraft = it.take(120) },
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = M3MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(M3MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (noteDraft.isEmpty()) {
                                    Text(
                                        "输入备注（最多 120 字）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = M3MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                inner()
                            }
                        )
                    }
                }
                item(key = "note-save") {
                    WatchActionButton(
                        label = "保存备注",
                        onClick = {
                            onUpdateNote(target.id, noteDraft)
                            editingBookmark = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        tone = WatchActionTone.PRIMARY
                    )
                }
                if (target.note.isNotBlank()) {
                    item(key = "note-clear") {
                        WatchActionButton(
                            label = "清空备注",
                            onClick = {
                                onUpdateNote(target.id, "")
                                editingBookmark = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            tone = WatchActionTone.DESTRUCTIVE
                        )
                    }
                }
                item(key = "note-cancel") {
                    WatchActionButton(
                        label = "取消",
                        onClick = { editingBookmark = null },
                        modifier = Modifier.fillMaxWidth(),
                        tone = WatchActionTone.OUTLINED
                    )
                }
            }
        }
    }
}
