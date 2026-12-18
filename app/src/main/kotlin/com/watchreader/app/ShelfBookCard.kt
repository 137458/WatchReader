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
 * 书架书籍卡片：采用左色条视觉锚点与精致微描边，支持左滑删除与长按双行居中动作面板。
 */
@Composable
internal fun BookCard(
    book: Book,
    isLatest: Boolean,
    open: (Book) -> Unit,
    delete: (Book) -> Unit,
    onTogglePin: (Book) -> Unit = {},
    onToggleFinished: (Book) -> Unit = {}
) {
    val revealState = rememberRevealState()
    val (badgeBg, badgeFg) = formatBadgeColors(book.format)
    val formatLabel = displayFormatLabel(book.format)
    var actionsExpanded by remember(book.id) { mutableStateOf(false) }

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
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (book.pinned || isLatest) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = when {
                book.pinned -> BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                isLatest -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                else -> BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
            },
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 10.dp)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (book.pinned || isLatest) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .padding(vertical = 2.dp)
                            .clip(CircleShape)
                            .background(
                                if (book.pinned) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.primary
                            )
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (book.pinned) {
                            CardStatusBadge(
                                label = "置顶",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            book.title,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            formatLabel,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeBg)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            color = badgeFg,
                            style = WearMaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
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
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(book.fraction.coerceIn(0f, 1f))
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(if (isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (book.isFinished) "已读完 · ${book.chapters} 章" else "${book.percent}% · ${book.chapters} 章",
                                modifier = Modifier.weight(1f),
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
                            if (book.isFinished) {
                                CardStatusBadge(
                                    label = "已读",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    semanticDescription = "阅读状态：已读完"
                                )
                            } else if (trailingLabel != null) {
                                Text(
                                    trailingLabel,
                                    color = if (isLatest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                                    style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardStatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    semanticDescription: String? = null
) {
    val modifier = Modifier
        .clip(RoundedCornerShape(6.dp))
        .background(containerColor)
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
