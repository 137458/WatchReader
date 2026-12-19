package com.watchreader.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.SearchHit
import com.watchreader.core.SearchProgress
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.ui.WatchListScreen
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * 重设计后的全库与书内关键词搜索页：
 * - 顶部固定搜索框严格落于圆屏安全弦宽内，不被表盘圆弧裁切；
 * - 结果列表采用 [WatchListScreen]（ScreenScaffold + ScalingLazyColumn + CrownScrollPhysics），支持表冠惯性滚动。
 */
@Composable
internal fun Search(
    query: String,
    setQuery: (String) -> Unit,
    hits: List<SearchHit>,
    books: List<Book>,
    hapticsEnabled: Boolean,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    open: (Book, Int?) -> Unit,
    pad: PaddingValues,
    searching: Boolean = false,
    searchProgress: SearchProgress = SearchProgress(),
    scopedBook: Book? = null,
    onClearScope: () -> Unit = {}
) {
    val metrics = rememberRoundMetrics()
    val titleArcHorizontal = RoundLayout.bandHorizontalDp(
        widthDp = metrics.widthDp,
        heightDp = metrics.heightDp,
        topYDp = 14f,
        bottomYDp = 36f,
        minMarginDp = 24f,
        round = metrics.isRound
    ).dp
    val inputArcHorizontal = RoundLayout.bandHorizontalDp(
        widthDp = metrics.widthDp,
        heightDp = metrics.heightDp,
        topYDp = 36f,
        bottomYDp = 82f,
        minMarginDp = 18f,
        round = metrics.isRound
    ).dp
    val cleanQuery = query.trim()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val density = LocalDensity.current
    var headerHeightDp by remember { mutableStateOf(86.dp) }
    val bg = MaterialTheme.colorScheme.background

    WatchListScreen(
        crown = crown,
        hapticsEnabled = hapticsEnabled,
        vibration = vibration,
        state = listState,
        showTimeText = false,
        itemSpacing = 6.dp,
        autoCentering = null,
        anchorType = ScalingLazyListAnchorType.ItemStart,
        topPaddingOverride = headerHeightDp + 6.dp,
        overlayContent = {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to bg,
                            0.84f to bg.copy(alpha = 0.96f),
                            1f to Color.Transparent
                        )
                    )
                    .onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp() }
                        if (measured > 0.dp) headerHeightDp = measured
                    }
            ) {
                SearchHeaderBar(
                    query = query,
                    setQuery = setQuery,
                    scopedBook = scopedBook,
                    onClearScope = onClearScope,
                    titleHorizontalPadding = titleArcHorizontal,
                    inputHorizontalPadding = inputArcHorizontal
                )
            }
        }
    ) {
        if (cleanQuery.length < 2) {
            item(key = "search-prompt") {
                SearchPromptCard()
            }
        } else if (searching && hits.isEmpty()) {
            item(key = "search-loading") {
                SearchLoadingRow(searchProgress, hits.size)
            }
        } else if (hits.isEmpty()) {
            item(key = "search-empty") {
                Text(
                    "没有匹配内容",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = WearMaterialTheme.typography.bodyMedium
                )
            }
        } else {
            item(key = "search-count") {
                SearchResultSummary(
                    searching = searching,
                    hitCount = hits.size,
                    searchProgress = searchProgress
                )
            }
            items(hits.size, key = { "${hits[it].bookId}-${hits[it].offset}-$it" }) { index ->
                val hit = hits[index]
                val book = books.firstOrNull { it.id == hit.bookId } ?: return@items
                SearchHitCard(
                    book = book,
                    hit = hit,
                    cleanQuery = cleanQuery,
                    onOpen = { open(book, hit.offset) }
                )
            }
        }
    }
}

@Composable
private fun SearchHeaderBar(
    query: String,
    setQuery: (String) -> Unit,
    scopedBook: Book?,
    onClearScope: () -> Unit,
    titleHorizontalPadding: Dp,
    inputHorizontalPadding: Dp
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (scopedBook != null) {
            Box(Modifier.padding(horizontal = titleHorizontalPadding)) {
                SearchScopeBanner(
                    bookTitle = scopedBook.title,
                    onClearScope = onClearScope
                )
            }
        } else {
            Text(
                "搜索全书",
                modifier = Modifier.padding(horizontal = titleHorizontalPadding),
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = inputHorizontalPadding)
                .heightIn(min = 42.dp)
                .clip(CircleShape)
                .background(
                    if (query.isNotEmpty()) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .padding(start = 12.dp, top = 4.dp, end = if (query.isNotEmpty()) 4.dp else 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        "书名、作者或关键词…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = setQuery,
                    singleLine = true,
                    textStyle = WearMaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(role = Role.Button, onClickLabel = "清空搜索") { setQuery("") }
                        .semantics { contentDescription = "清空搜索" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchScopeBanner(
    bookTitle: String,
    onClearScope: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "书内搜索：《$bookTitle》",
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary,
            style = WearMaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "切回全库",
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable(role = Role.Button, onClick = onClearScope)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1
        )
    }
}

@Composable
private fun SearchPromptCard() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 13.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "输入书名、作者或正文关键词",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            style = WearMaterialTheme.typography.bodyMedium
        )
        Text(
            "至少输入 2 个字符开始匹配",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = WearMaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun SearchLoadingRow(searchProgress: SearchProgress, hitCount: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(8.dp))
        val text = if (searchProgress.totalBooks > 0) {
            "已扫 ${searchProgress.scannedBooks}/${searchProgress.totalBooks} 本 · 找到 $hitCount 处"
        } else {
            "正在搜索…"
        }
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = WearMaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun SearchResultSummary(
    searching: Boolean,
    hitCount: Int,
    searchProgress: SearchProgress
) {
    val label = when {
        searching && searchProgress.totalBooks > 0 ->
            "已扫 ${searchProgress.scannedBooks}/${searchProgress.totalBooks} 本 · 找到 $hitCount 处"
        searching -> "已找到 $hitCount 处匹配（搜索中…）"
        searchProgress.truncated -> "已达显示上限（$hitCount 条）"
        else -> "共 $hitCount 处匹配"
    }
    Text(
        label,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        textAlign = TextAlign.Center,
        color = if (searchProgress.truncated && !searching) {
            MaterialTheme.colorScheme.tertiary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        style = WearMaterialTheme.typography.labelSmall
    )
}

@Composable
private fun SearchHitCard(
    book: Book,
    hit: SearchHit,
    cleanQuery: String,
    onOpen: () -> Unit
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightedContext = remember(hit.context, cleanQuery, highlightColor, highlightBg) {
        highlightKeyword(hit.context, cleanQuery, highlightColor, highlightBg)
    }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp)
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                book.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.labelLarge
            )
            Text(
                highlightedContext,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
                style = WearMaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun highlightKeyword(text: String, keyword: String, color: Color, background: Color) =
    buildAnnotatedString {
        append(text)
        if (keyword.isBlank()) return@buildAnnotatedString
        var start = 0
        while (start < text.length) {
            val found = text.indexOf(keyword, startIndex = start, ignoreCase = true)
            if (found < 0) break
            addStyle(
                SpanStyle(color = color, background = background, fontWeight = FontWeight.Bold),
                found,
                found + keyword.length
            )
            start = found + keyword.length
        }
    }
