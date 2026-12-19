package com.watchreader.reading

/**
 * 阅读窗口内的单个惰性渲染段落块，关联投影文本与原始 UTF-16 文档偏移。
 */
data class ReaderParagraph(
    val index: Int,
    val text: String,
    val sourceStart: Int,
    val sourceEnd: Int,
    val isContinuationChunk: Boolean = false
)

/**
 * 将阅读窗口投影文本拆分为适合 [androidx.compose.foundation.lazy.LazyColumn] 流畅惯性滚动的轻量段落块：
 * - 按自然换行切分段落，去除段间多余换行并交由列表间距控制排版呼吸感；
 * - 超长无换行段落按标点/空白软切分，避免单块大文本拖垮手表布局与 Fling 帧率。
 */
object ReaderParagraphs {
    const val SOFT_MAX_CHUNK_CHARS = 240
    private const val MIN_BREAK_SEARCH_CHARS = 140
    private val SOFT_BREAK_CHARS = setOf('。', '！', '？', '；', '”', '」', '.', '!', '?', ';', ' ', '\t')

    fun split(windowStart: Int, projection: ReaderTextProjection): List<ReaderParagraph> {
        val text = projection.text
        if (text.isEmpty()) return emptyList()

        val result = ArrayList<ReaderParagraph>(64)
        var cursor = 0
        val len = text.length

        while (cursor < len) {
            // 跳过段间换行符
            while (cursor < len && (text[cursor] == '\n' || text[cursor] == '\r')) {
                cursor++
            }
            if (cursor >= len) break

            var lineEnd = cursor
            while (lineEnd < len && text[lineEnd] != '\n' && text[lineEnd] != '\r') {
                lineEnd++
            }

            if (lineEnd > cursor) {
                emitBoundedChunks(
                    fullText = text,
                    start = cursor,
                    end = lineEnd,
                    windowStart = windowStart,
                    projection = projection,
                    out = result
                )
            }
            cursor = lineEnd
        }

        if (result.isEmpty()) {
            val srcStart = windowStart + projection.sourceOffset(0)
            val srcEnd = windowStart + projection.sourceOffset(len)
            result.add(ReaderParagraph(index = 0, text = text, sourceStart = srcStart, sourceEnd = srcEnd))
        }
        return result
    }

    private fun emitBoundedChunks(
        fullText: String,
        start: Int,
        end: Int,
        windowStart: Int,
        projection: ReaderTextProjection,
        out: MutableList<ReaderParagraph>
    ) {
        var pos = start
        var continuation = false
        while (pos < end) {
            val remaining = end - pos
            val chunkEnd = if (remaining <= SOFT_MAX_CHUNK_CHARS) {
                end
            } else {
                findSoftBreak(fullText, pos, minOf(end, pos + SOFT_MAX_CHUNK_CHARS))
            }
            val srcStart = windowStart + projection.sourceOffset(pos)
            val srcEnd = windowStart + projection.sourceOffset(chunkEnd)
            out.add(
                ReaderParagraph(
                    index = out.size,
                    text = fullText.substring(pos, chunkEnd),
                    sourceStart = srcStart,
                    sourceEnd = srcEnd,
                    isContinuationChunk = continuation
                )
            )
            pos = chunkEnd
            continuation = true
        }
    }

    private fun findSoftBreak(text: String, start: Int, limit: Int): Int {
        val minIndex = (start + MIN_BREAK_SEARCH_CHARS).coerceAtMost(limit)
        for (i in (limit - 1) downTo minIndex) {
            if (text[i] in SOFT_BREAK_CHARS) {
                return (i + 1).coerceAtMost(limit)
            }
        }
        return limit
    }

    fun findIndexForSourceOffset(paragraphs: List<ReaderParagraph>, sourceOffset: Int): Int {
        if (paragraphs.isEmpty()) return 0
        if (sourceOffset <= paragraphs.first().sourceStart) return 0
        if (sourceOffset >= paragraphs.last().sourceStart) return paragraphs.lastIndex

        var low = 0
        var high = paragraphs.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val item = paragraphs[mid]
            when {
                sourceOffset < item.sourceStart -> high = mid - 1
                sourceOffset >= item.sourceEnd && mid < paragraphs.lastIndex -> low = mid + 1
                else -> return mid
            }
        }
        return high.coerceIn(0, paragraphs.lastIndex)
    }

    fun estimateSourceOffset(
        paragraphs: List<ReaderParagraph>,
        firstVisibleIndex: Int,
        firstVisibleScrollOffsetPx: Int,
        firstVisibleItemHeightPx: Int
    ): Int {
        if (paragraphs.isEmpty()) return 0
        val paragraph = paragraphs[firstVisibleIndex.coerceIn(0, paragraphs.lastIndex)]
        val span = (paragraph.sourceEnd - paragraph.sourceStart).coerceAtLeast(0)
        if (span == 0 || firstVisibleItemHeightPx <= 0 || firstVisibleScrollOffsetPx <= 0) {
            return paragraph.sourceStart
        }
        val fraction = (firstVisibleScrollOffsetPx.toFloat() / firstVisibleItemHeightPx.toFloat()).coerceIn(0f, 1f)
        return paragraph.sourceStart + (span * fraction).toInt()
    }
}
