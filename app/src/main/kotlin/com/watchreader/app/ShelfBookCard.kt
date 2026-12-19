package com.watchreader.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone

/**
 * 轻量高性能书架书籍卡片：
 * - 移除重型 SwipeToReveal 与 IntrinsicSize.Min 二次测量，保障手表端 60fps 流畅滚动；
 * - 去除杂乱硬边框，使用 Wear M3 无边框 OLED 容器色阶 + SurfaceTransformation 圆屏弧边形变；
 * - 保留长按展开快捷操作面板（置顶 / 已读 / 删除）。
 */
@Composable
internal fun BookCard(
    book: Book,
    isLatest: Boolean,
    open: (Book) -> Unit,
    delete: (Book) -> Unit,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    transformation: SurfaceTransformation? = null,
    onTogglePin: (Book) -> Unit = {},
    onToggleFinished: (Book) -> Unit = {}
) {
    val formatLabel = displayFormatLabel(book.format)
    var actionsExpanded by remember(book.id) { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(if (hero) 24.dp else 20.dp)
    val metaText = remember(book.chapters, book.characters, book.bookmarks.size) {
        buildList {
            add("${book.chapters}章")
            if (book.characters > 0) add(formatCharacterCount(book.characters))
            if (book.bookmarks.isNotEmpty()) add("${book.bookmarks.size}签")
        }.joinToString(" · ")
    }

    Card(
        onClick = { open(book) },
        onLongClick = { actionsExpanded = !actionsExpanded },
        onLongClickLabel = "操作《${book.title}》",
        modifier = modifier.fillMaxWidth(),
        shape = cardShape,
        transformation = transformation,
        colors = CardDefaults.cardColors(
            containerColor = when {
                hero -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        contentPadding = if (hero) {
            PaddingValues(horizontal = 14.dp, vertical = 12.dp)
        } else {
            PaddingValues(horizontal = 13.dp, vertical = 10.dp)
        }
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (hero) 7.dp else 5.dp)
        ) {
            // 顶部极简状态行：仅在存在状态徽章或作为主卡时凸显，格式标克制展示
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
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Text(
                    formatLabel,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = WearMaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }

            // 书名与作者（平铺无 IntrinsicSize.Min）
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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

            // 精简进度与元数据行
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    metaText,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = WearMaterialTheme.typography.labelSmall
                )
                Text(
                    "${book.percent}%",
                    color = if (book.isFinished) {
                        MaterialTheme.colorScheme.secondary
                    } else if (hero || book.percent > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = WearMaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            LinearProgressIndicator(
                progress = { (book.percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (hero) 5.dp else 3.5.dp)
                    .clip(CircleShape),
                color = if (book.isFinished) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )

            // 长按展开的操作区
            if (actionsExpanded) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WatchActionButton(
                            label = if (book.pinned) "取消置顶" else "置顶",
                            onClick = {
                                actionsExpanded = false
                                onTogglePin(book)
                            },
                            modifier = Modifier.weight(1f),
                            tone = if (book.pinned) WatchActionTone.TONAL else WatchActionTone.SURFACE,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        )
                        WatchActionButton(
                            label = if (book.isFinished) "标为未读" else "标为已读",
                            onClick = {
                                actionsExpanded = false
                                onToggleFinished(book)
                            },
                            modifier = Modifier.weight(1f),
                            tone = if (book.isFinished) WatchActionTone.TONAL else WatchActionTone.SURFACE,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    WatchActionButton(
                        label = "删除",
                        onClick = {
                            actionsExpanded = false
                            delete(book)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        tone = WatchActionTone.DESTRUCTIVE,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CardStatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 7.dp, vertical = 1.dp)
    ) {
        Text(
            label,
            color = contentColor,
            style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1
        )
    }
}

internal fun displayFormatLabel(format: String): String = when (format.uppercase()) {
    "MARKDOWN" -> "MD"
    "XHTML" -> "HTML"
    else -> format.uppercase().ifBlank { "TXT" }
}

internal fun formatCharacterCount(characters: Int): String = when {
    characters >= 10_000 -> String.format(java.util.Locale.US, "%.1f万字", characters / 10_000f)
    characters > 0 -> "${characters}字"
    else -> ""
}
