package com.watchreader.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.Text
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState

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
    val layoutDirection = LocalLayoutDirection.current
    val currentChapterStart = open.document.index.chapterAt(currentOffset).start
    val state = rememberScalingLazyListState()
    LaunchedEffect(open.book.id, currentChapterStart) {
        val chapterIndex = open.document.index.chapters.indexOfFirst { it.start == currentChapterStart }
        if (chapterIndex >= 0) state.scrollToItem(chapterIndex + 1)
    }
    Box(Modifier.fillMaxSize()) {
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
            state = state
        ) {
            item {
                Text(
                    "目录",
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
            if (open.document.index.chapters.isEmpty()) {
                item {
                    Text(
                        "没有章节",
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(open.document.index.chapters.size) { index ->
                    val chapter = open.document.index.chapters[index]
                    val isCurrent = chapter.start == currentChapterStart
                    OutlinedButton(
                        onClick = { select(chapter.start) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                            contentDescription = if (isCurrent) "当前章节 ${chapter.title}" else "打开章节 ${chapter.title}"
                            selected = isCurrent
                        }
                    ) {
                        Text(
                            if (isCurrent) "当前 · ${chapter.title}" else chapter.title,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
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
    pad: PaddingValues
) {
    val bookmarks = open.book.bookmarks
    val layoutDirection = LocalLayoutDirection.current
    Box(Modifier.fillMaxSize()) {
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
            )
        ) {
            item {
                Text(
                    "书签",
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
            if (bookmarks.isEmpty()) {
                item {
                    Text(
                        "还没有书签",
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(bookmarks.size) { index ->
                    val bookmark = bookmarks[index]
                    val chapter = open.document.index.chapterAt(bookmark.offset)
                    val label = bookmark.label.ifBlank { chapter.title }
                    val excerpt = open.document.excerptAround(bookmark.offset, 36)
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    OutlinedButton(
                        onClick = { select(bookmark.offset) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                            contentDescription = "跳转到书签 $label，$excerpt"
                        }
                    ) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                excerpt.ifBlank { chapter.title },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
