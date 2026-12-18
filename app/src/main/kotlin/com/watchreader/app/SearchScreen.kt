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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.SearchHit
import com.watchreader.core.SearchProgress
import com.watchreader.device.GearVibration
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * 全库与书内关键词搜索页：支持单书范围切换、扫描进度播报与命中高亮。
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
    val topArcHorizontal = metrics.topBarHorizontalDp.dp
    val cleanQuery = query.trim()

    Column(Modifier.fillMaxSize()) {
        SearchHeaderBar(
            query = query,
            setQuery = setQuery,
            scopedBook = scopedBook,
            onClearScope = onClearScope,
            horizontalPaddingDp = topArcHorizontal
        )

        CrownScalingList(
            crown = crown,
            hapticsEnabled = hapticsEnabled,
            vibration = vibration,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            showEdgeFade = true,
            contentPadding = PaddingValues(
                start = listHorizontal,
                end = listHorizontal,
                top = 2.dp,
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
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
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
}

@Composable
private fun SearchHeaderBar(
    query: String,
    setQuery: (String) -> Unit,
    scopedBook: Book?,
    onClearScope: () -> Unit,
    horizontalPaddingDp: androidx.compose.ui.unit.Dp
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPaddingDp,
                end = horizontalPaddingDp,
                top = 8.dp,
                bottom = 4.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (scopedBook != null) {
            SearchScopeBanner(
                bookTitle = scopedBook.title,
                onClearScope = onClearScope
            )
        } else {
            Text(
                "搜索全书",
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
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
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "清空搜索") { setQuery("") }
                        .semantics { contentDescription = "清空搜索" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
            .padding(start = 10.dp, end = 4.dp),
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
        FilledTonalButton(
            onClick = onClearScope,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics { role = Role.Button },
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("切回全库", maxLines = 1, style = WearMaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SearchPromptCard() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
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
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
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
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            color = if (searchProgress.truncated && !searching) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            style = WearMaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun SearchHitCard(
    book: Book,
    hit: SearchHit,
    cleanQuery: String,
    onOpen: () -> Unit
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val highlightedContext = remember(hit.context, cleanQuery, highlightColor) {
        highlightKeyword(hit.context, cleanQuery, highlightColor)
    }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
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
                style = WearMaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun highlightKeyword(text: String, keyword: String, color: Color) =
    buildAnnotatedString {
        append(text)
        if (keyword.isBlank()) return@buildAnnotatedString
        var start = 0
        while (start < text.length) {
            val found = text.indexOf(keyword, startIndex = start, ignoreCase = true)
            if (found < 0) break
            addStyle(
                SpanStyle(color = color, fontWeight = FontWeight.Bold),
                found,
                found + keyword.length
            )
            start = found + keyword.length
        }
    }
