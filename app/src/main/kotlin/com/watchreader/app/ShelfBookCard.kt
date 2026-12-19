package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.RevealDirection
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberRevealState
import com.watchreader.core.Book
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone

/**
 * 书架书籍卡片：支持大卡片（首本/当前在读）与标准舒展大卡片两种层级，
 * 直观呈现进度百分比、章节、字数、书签与状态徽章，保留左滑删除与长按操作面板。
 */
@Composable
internal fun BookCard(
    book: Book,
    isLatest: Boolean,
    open: (Book) -> Unit,
    delete: (Book) -> Unit,
    hero: Boolean = false,
    onTogglePin: (Book) -> Unit = {},
    onToggleFinished: (Book) -> Unit = {}
) {
    val revealState = rememberRevealState()
    val (badgeBg, badgeFg) = formatBadgeColors(book.format)
    val formatLabel = displayFormatLabel(book.format)
    var actionsExpanded by remember(book.id) { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(if (hero) 24.dp else 20.dp)
    val barHeight = if (hero) 6.dp else 4.dp
    val metaText = remember(book.chapters, book.characters, book.bookmarks.size) {
        buildList {
            add("${book.chapters}章")
            if (book.characters > 0) add(formatCharacterCount(book.characters))
            if (book.bookmarks.isNotEmpty()) add("${book.bookmarks.size}签")
        }.joinToString(" · ")
    }

    SwipeToReveal(
        primaryAction = {
            PrimaryActionButton(
                onClick = { delete(book) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = "删除《${book.title}》"
                        role = Role.Button
                    },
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
            onLongClick = { actionsExpanded = !actionsExpanded },
            onLongClickLabel = "操作《${book.title}》",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            colors = CardDefaults.cardColors(
                containerColor = when {
                    hero -> MaterialTheme.colorScheme.surfaceContainerHigh
                    book.pinned || isLatest -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surfaceContainer
                },
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = when {
                book.pinned -> BorderStroke(1.2.dp, MaterialTheme.colorScheme.tertiary)
                hero || isLatest -> BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                else -> BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
            },
            contentPadding = if (hero) {
                PaddingValues(horizontal = 13.dp, vertical = 12.dp)
            } else {
                PaddingValues(horizontal = 12.dp, vertical = 11.dp)
            }
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (hero) 7.dp else 6.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (book.pinned) {
                            CardStatusBadge(
                                label = "置顶",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        } else if (hero && isLatest) {
                            CardStatusBadge(
                                label = "继续阅读",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else if (isLatest) {
                            CardStatusBadge(
                                label = "最近",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (book.isFinished) {
                            CardStatusBadge(
                                label = "已读",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                semanticDescription = "阅读状态：已读完"
                            )
                        }
                    }
                    Text(
                        formatLabel,
                        modifier = Modifier
                            .background(badgeBg, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = badgeFg,
                        style = WearMaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (book.pinned || hero || isLatest) {
                        Box(
                            Modifier
                                .width(if (hero) 3.5.dp else 3.dp)
                                .fillMaxHeight()
                                .padding(vertical = 2.dp)
                                .background(
                                    if (book.pinned) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.primary,
                                    CircleShape
                                )
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            book.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = if (hero) {
                                WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            } else {
                                WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            }
                        )
                        if (book.author.isNotBlank()) {
                            Text(
                                book.author,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = WearMaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (!actionsExpanded) {
                        Text(
                            if (book.isFinished) "100%" else "${book.percent}%",
                            color = when {
                                book.isFinished -> MaterialTheme.colorScheme.secondary
                                hero || isLatest -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            style = (if (hero) {
                                WearMaterialTheme.typography.titleLarge
                            } else {
                                WearMaterialTheme.typography.titleSmall
                            }).copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }

                if (actionsExpanded) {
                    BookCardActionPanel(
                        book = book,
                        onPinClick = {
                            actionsExpanded = false
                            onTogglePin(book)
                        },
                        onFinishedClick = {
                            actionsExpanded = false
                            onToggleFinished(book)
                        },
                        onDeleteClick = {
                            actionsExpanded = false
                            delete(book)
                        },
                        onCollapseClick = { actionsExpanded = false }
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(if (book.isFinished) 1f else book.fraction.coerceIn(0f, 1f))
                                .height(barHeight)
                                .background(
                                    when {
                                        book.isFinished -> MaterialTheme.colorScheme.secondary
                                        hero || isLatest -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.secondary
                                    },
                                    CircleShape
                                )
                        )
                    }
                    Text(
                        metaText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun formatCharacterCount(count: Int): String = when {
    count >= 10_000 -> {
        val wan = count / 10_000
        val tenth = (count % 10_000) / 1_000
        if (tenth > 0) "${wan}.${tenth}万字" else "${wan}万字"
    }
    else -> "${count}字"
}

@Composable
private fun CardStatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    semanticDescription: String? = null
) {
    val modifier = Modifier
        .background(containerColor, RoundedCornerShape(6.dp))
        .padding(horizontal = 5.dp, vertical = 2.dp)
        .let { base ->
            if (semanticDescription != null) {
                base.semantics { contentDescription = semanticDescription }
            } else {
                base
            }
        }
    Text(
        label,
        modifier = modifier,
        color = contentColor,
        style = WearMaterialTheme.typography.labelSmall,
        maxLines = 1
    )
}

@Composable
private fun BookCardActionPanel(
    book: Book,
    onPinClick: () -> Unit,
    onFinishedClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onCollapseClick: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WatchActionButton(
                label = if (book.pinned) "取消置顶" else "置顶",
                onClick = onPinClick,
                modifier = Modifier.weight(1f),
                tone = WatchActionTone.SURFACE,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            )
            WatchActionButton(
                label = if (book.isFinished) "标为未读" else "标为已读",
                onClick = onFinishedClick,
                modifier = Modifier.weight(1f),
                tone = WatchActionTone.SURFACE,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WatchActionButton(
                label = "删除",
                onClick = onDeleteClick,
                modifier = Modifier.weight(1f),
                tone = WatchActionTone.DESTRUCTIVE,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            )
            WatchActionButton(
                label = "收起",
                onClick = onCollapseClick,
                modifier = Modifier.weight(1f),
                tone = WatchActionTone.OUTLINED,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }
}

internal fun displayFormatLabel(format: String): String = when (format.uppercase()) {
    "MARKDOWN" -> "MD"
    else -> format.uppercase()
}

@Composable
internal fun formatBadgeColors(format: String): Pair<Color, Color> = when (format.uppercase()) {
    "EPUB" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    "MOBI", "AZW3", "AZW", "PRC" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    "FB2", "HTML", "HTM", "XHTML" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    "MD", "MARKDOWN" -> MaterialTheme.colorScheme.tertiaryFixed to MaterialTheme.colorScheme.onTertiaryFixed
    else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.primary
}
