package com.watchreader.reading

/**
 * 原文窗口与排版渲染文本的双向坐标投影。
 */
data class ReaderTextProjection(
    val text: String,
    private val sourceOffsets: IntArray
) {
    fun sourceOffset(renderedOffset: Int): Int =
        sourceOffsets[renderedOffset.coerceIn(0, sourceOffsets.lastIndex)]

    fun renderedOffset(sourceOffset: Int): Int {
        val lo = lowerBound(sourceOffsets, sourceOffset)
        if (lo < sourceOffsets.size && sourceOffsets[lo] == sourceOffset) {
            return lo.coerceIn(0, text.length)
        }
        return (lo - 1).coerceIn(0, text.length)
    }

    companion object {
        private fun lowerBound(arr: IntArray, target: Int): Int {
            var left = 0
            var right = arr.size
            while (left < right) {
                val mid = (left + right) ushr 1
                if (arr[mid] < target) left = mid + 1 else right = mid
            }
            return left
        }

        @JvmOverloads
        fun create(
            source: String,
            cleanTypography: Boolean,
            enhancedClean: Boolean = false
        ): ReaderTextProjection {
            if (cleanTypography && enhancedClean) {
                return createEnhanced(source)
            }
            val text = StringBuilder(source.length)
            val offsets = ArrayList<Int>(source.length + 1)
            var index = 0
            while (index < source.length) {
                val current = source[index]
                if (cleanTypography && (current == ' ' || current == '\t')) {
                    offsets += index
                    text.append(' ')
                    while (index < source.length && (source[index] == ' ' || source[index] == '\t')) index++
                } else if (cleanTypography && current == '\n') {
                    val start = index
                    while (index < source.length && source[index] == '\n') index++
                    val kept = if (index - start >= 3) 2 else index - start
                    repeat(kept) { part ->
                        offsets += start + part
                        text.append('\n')
                    }
                } else {
                    offsets += index
                    text.append(current)
                    index++
                }
            }
            offsets += source.length
            return ReaderTextProjection(text.toString(), offsets.toIntArray())
        }

        private fun createEnhanced(source: String): ReaderTextProjection {
            if (source.isEmpty()) return ReaderTextProjection("", intArrayOf(0))

            val out = StringBuilder(source.length + 64)
            val offsets = ArrayList<Int>(source.length + 65)

            var hasContent = false
            val gapNewlines = ArrayList<Int>()
            var pos = 0

            while (pos < source.length) {
                val lineStart = pos
                var contentStart = pos
                while (contentStart < source.length && isIndentChar(source[contentStart])) {
                    contentStart++
                }
                if (contentStart >= source.length || source[contentStart] == '\n') {
                    if (contentStart < source.length && source[contentStart] == '\n') {
                        if (hasContent) gapNewlines += contentStart
                        pos = contentStart + 1
                    } else {
                        pos = contentStart
                    }
                    continue
                }

                // 遇到非空段落前输出段落间隔（1 个 \n 为紧邻换行，>=2 个 \n 压缩为空行 \n\n）
                if (hasContent && gapNewlines.isNotEmpty()) {
                    val kept = minOf(2, gapNewlines.size)
                    for (k in 0 until kept) {
                        offsets += gapNewlines[k]
                        out.append('\n')
                    }
                }
                gapNewlines.clear()
                hasContent = true

                // 统一规范补齐两格全角段首缩进（映射至段首起始偏移）
                offsets += lineStart
                out.append('\u3000')
                offsets += lineStart
                out.append('\u3000')

                // 查找物理行尾（排除行尾水平空白）
                var lineEnd = contentStart
                while (lineEnd < source.length && source[lineEnd] != '\n') {
                    lineEnd++
                }
                var trimmedEnd = lineEnd
                while (trimmedEnd > contentStart && (source[trimmedEnd - 1] == ' ' || source[trimmedEnd - 1] == '\t')) {
                    trimmedEnd--
                }

                var idx = contentStart
                while (idx < trimmedEnd) {
                    val ch = source[idx]
                    if (ch == ' ' || ch == '\t') {
                        offsets += idx
                        out.append(' ')
                        while (idx < trimmedEnd && (source[idx] == ' ' || source[idx] == '\t')) idx++
                    } else {
                        offsets += idx
                        out.append(ch)
                        idx++
                    }
                }

                if (lineEnd < source.length && source[lineEnd] == '\n') {
                    gapNewlines += lineEnd
                    pos = lineEnd + 1
                } else {
                    pos = lineEnd
                }
            }

            offsets += source.length
            return ReaderTextProjection(out.toString(), offsets.toIntArray())
        }

        private fun isIndentChar(ch: Char): Boolean = ch == ' ' || ch == '\t' || ch == '\u3000'
    }
}
