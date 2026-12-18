package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow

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
    val chapters = open.document.index.chapters
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    LaunchedEffect(open.book.id, currentChapterStart) {
        val chapterIndex = chapters.indexOfFirst { it.start == currentChapterStart }
        if (chapterIndex >= 0) state.scrollToItem(chapterIndex + 1)
    }
    Box(Modifier.fillMaxSize()) {
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = pad.calculateLeftPadding(layoutDirection),
                end = pad.calculateRightPadding(layoutDirection),
                top = pad.calculateTopPadding() + 6.dp,
                bottom = pad.calculateBottomPadding() + 8.dp
            ),
            autoCentering = AutoCenteringParams(itemIndex = 0),
            state = state
        ) {
            item(key = "chapter-header") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "目录",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    if (chapters.isNotEmpty()) {
                        Text(
                            "共 ${chapters.size} 章",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
            if (chapters.isEmpty()) {
                item(key = "chapter-empty") {
                    Text(
                        "没有章节",
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                items(chapters.size, key = { "${chapters[it].start}-$it" }) { index ->
                    val chapter = chapters[index]
                    val isCurrent = chapter.start == currentChapterStart
                    FilledTonalButton(
                        onClick = { select(chapter.start) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                            contentDescription = if (isCurrent) "当前章节 ${chapter.title}" else "打开章节 ${chapter.title}"
                            selected = isCurrent
                        },
                        colors = if (isCurrent) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = M3MaterialTheme.colorScheme.primaryContainer,
                                contentColor = M3MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = M3MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = M3MaterialTheme.colorScheme.onSurface
                            )
                        },
                        border = if (isCurrent) BorderStroke(1.5.dp, M3MaterialTheme.colorScheme.primary) else null
                    ) {
                        Text(
                            if (isCurrent) "当前 · ${chapter.title}" else chapter.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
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
    onDelete: (String) -> Unit = {}
) {
    val bookmarks = open.book.bookmarks
    val layoutDirection = LocalLayoutDirection.current
    Box(Modifier.fillMaxSize()) {
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = pad.calculateLeftPadding(layoutDirection),
                end = pad.calculateRightPadding(layoutDirection),
                top = pad.calculateTopPadding() + 6.dp,
                bottom = pad.calculateBottomPadding() + 8.dp
            ),
            autoCentering = AutoCenteringParams(itemIndex = 0)
        ) {
            item(key = "bookmark-header") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "书签",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    if (bookmarks.isNotEmpty()) {
                        Text(
                            "共 ${bookmarks.size} 个 · 长按删除",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
            if (bookmarks.isEmpty()) {
                item(key = "bookmark-empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "还没有书签",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "阅读页点击底部「书签」即可添加",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    val excerpt = open.document.excerptAround(bookmark.offset, 36)
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    Card(
                        onClick = { select(bookmark.offset) },
                        onLongClick = { onDelete(bookmark.id) },
                        onLongClickLabel = "删除书签 $label",
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = "跳转到书签 $label，$excerpt"
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = M3MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = M3MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = M3MaterialTheme.colorScheme.tertiary,
                                style = MaterialTheme.typography.labelLarge
                            )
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
