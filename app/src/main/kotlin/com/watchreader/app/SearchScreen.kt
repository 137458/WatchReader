package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.SearchHit
import com.watchreader.core.SearchProgress
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * 全库与书内关键词搜索页：贴合圆屏顶部弧弦安全区，支持单书范围切换、扫描进度播报与命中高亮。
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
    val listHorizontal = metrics.listHorizontalDp.dp
    val titleArcHorizontal = metrics.topStatusHorizontalDp.dp
    val inputArcHorizontal = RoundLayout.bandHorizontalDp(
        widthDp = metrics.widthDp,
        heightDp = metrics.heightDp,
        topYDp = 32f,
        bottomYDp = 78f,
        minMarginDp = 16f,
        round = metrics.isRound
    ).dp
    val cleanQuery = query.trim()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val density = LocalDensity.current
    var headerHeightDp by remember { mutableStateOf(80.dp) }
    val bg = MaterialTheme.colorScheme.background

    Box(Modifier.fillMaxSize()) {
        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.fillMaxSize(),
            showScrollIndicator = false,
            showEdgeFade = true,
            state = listState,
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = headerHeightDp + 4.dp,
                bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
            ),
            autoCentering = null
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
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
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
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to bg,
                        0.82f to bg.copy(alpha = 0.94f),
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
        ScrollIndicator(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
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
    val activeBorderColor = if (query.isNotEmpty()) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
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
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                .border(BorderStroke(1.dp, activeBorderColor), CircleShape)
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
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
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
            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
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
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(18.dp))
            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 14.dp),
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
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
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
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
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
