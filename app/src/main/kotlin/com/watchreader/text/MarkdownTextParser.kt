package com.watchreader.text

import com.watchreader.core.ChapterInfo
import java.io.BufferedReader
import java.io.File
import java.io.StringReader

/**
 * Markdown 深度解析器：
 * - 提取 ATX `#`~`######` 标题生成 `ChapterInfo`；
 * - 正确跳过围栏代码块（```` ``` ```` 与 `~~~`）内部的 `#` 与行内标记；
 * - 清洗链接/图片 `[text](url)`、反引号、粗斜体/删除线与引用符号 `>`，同时严密对齐清洗后正文的 UTF-16 偏移。
 */
internal object MarkdownTextParser {
    private val ATX_HEADING = Regex("""^[ ]{0,3}(#{1,6})(?:[ \t]+(.*)|[ \t]*)$""")
    private val TRAILING_HASHES = Regex("""^(.*?)[ \t]+#+[ \t]*$""")
    private val QUOTE_PREFIX = Regex("""^[ ]{0,3}>+[ ]?""")
    private val ESCAPABLE = setOf('\\', '`', '*', '_', '{', '}', '[', ']', '(', ')', '#', '+', '-', '.', '!', '>', '~')

    fun parse(bytes: ByteArray): ParsedBook {
        val raw = CharsetDecoder.decode(bytes)
        return parseReader(BufferedReader(StringReader(raw)), bytes.size.toLong())
    }

    fun parse(source: File): ParsedBook {
        val raw = CharsetDecoder.decode(source)
        return parseReader(BufferedReader(StringReader(raw)), source.length())
    }

    private fun parseReader(reader: BufferedReader, sourceBytes: Long): ParsedBook {
        val output = StringBuilder()
        val rawChapters = ArrayList<Pair<Int, String>>()
        var firstHeadingTitle: String? = null
        var firstNonBlankLine: String? = null

        var inFence = false
        var fenceChar = ' '
        var fenceLen = 0
        var pendingBlank = false

        fun appendLineWithSpacing(lineText: String) {
            if (output.isNotEmpty()) {
                output.append(if (pendingBlank) "\n\n" else "\n")
            }
            pendingBlank = false
            output.append(lineText)
            require(output.length <= FormatParser.MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        }

        reader.use { br ->
            var isFirstLine = true
            while (true) {
                var line = br.readLine() ?: break
                if (isFirstLine) {
                    line = line.removePrefix("\uFEFF")
                    isFirstLine = false
                }

                if (!inFence) {
                    val fenceOpen = parseFenceOpen(line)
                    if (fenceOpen != null) {
                        inFence = true
                        fenceChar = fenceOpen.first
                        fenceLen = fenceOpen.second
                        continue
                    }
                } else {
                    if (isFenceClose(line, fenceChar, fenceLen)) {
                        inFence = false
                        continue
                    }
                    val trimmedCode = line.trimEnd(' ', '\t')
                    if (trimmedCode.isEmpty()) {
                        if (output.isNotEmpty()) pendingBlank = true
                    } else {
                        appendLineWithSpacing(trimmedCode)
                        if (firstNonBlankLine == null) firstNonBlankLine = trimmedCode.trim()
                    }
                    continue
                }

                if (line.isBlank()) {
                    if (output.isNotEmpty()) pendingBlank = true
                    continue
                }

                val headingMatch = ATX_HEADING.matchEntire(line)
                if (headingMatch != null) {
                    val rawTitle = headingMatch.groupValues[2]
                    val withoutTrail = TRAILING_HASHES.matchEntire(rawTitle)?.groupValues?.get(1) ?: rawTitle
                    val cleanTitle = cleanInlineMarkdown(withoutTrail).trim()
                    if (cleanTitle.isNotEmpty()) {
                        if (output.isNotEmpty()) {
                            output.append(if (pendingBlank) "\n\n" else "\n")
                        }
                        pendingBlank = false
                        val startOffset = output.length
                        output.append(cleanTitle)
                        require(output.length <= FormatParser.MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
                        rawChapters += startOffset to cleanTitle.take(80)
                        if (firstHeadingTitle == null) firstHeadingTitle = cleanTitle
                    } else if (output.isNotEmpty()) {
                        pendingBlank = true
                    }
                    continue
                }

                var unquoted = line
                while (true) {
                    val stripped = QUOTE_PREFIX.replaceFirst(unquoted, "")
                    if (stripped == unquoted) break
                    unquoted = stripped
                }
                val cleaned = cleanInlineMarkdown(unquoted).trimEnd(' ', '\t')
                if (cleaned.isBlank()) {
                    if (output.isNotEmpty()) pendingBlank = true
                } else {
                    appendLineWithSpacing(cleaned)
                    if (firstNonBlankLine == null) firstNonBlankLine = cleaned.trim()
                }
            }
        }

        val finalText = output.toString()
        val chapters = finalizeChapters(rawChapters, finalText.length)
        val title = (firstHeadingTitle ?: firstNonBlankLine ?: "未命名").take(100)
        return ParsedBook(title, "", "Markdown", finalText, sourceBytes, chapters)
    }

    private fun parseFenceOpen(line: String): Pair<Char, Int>? {
        var indent = 0
        while (indent < line.length && indent < 3 && line[indent] == ' ') indent++
        if (indent >= line.length) return null
        val ch = line[indent]
        if (ch != '`' && ch != '~') return null
        var count = 0
        var i = indent
        while (i < line.length && line[i] == ch) {
            count++
            i++
        }
        if (count < 3) return null
        if (ch == '`' && line.indexOf('`', i) >= 0) return null
        return ch to count
    }

    private fun isFenceClose(line: String, fenceChar: Char, minLen: Int): Boolean {
        var indent = 0
        while (indent < line.length && indent < 3 && line[indent] == ' ') indent++
        var count = 0
        var i = indent
        while (i < line.length && line[i] == fenceChar) {
            count++
            i++
        }
        if (count < minLen) return false
        while (i < line.length) {
            if (line[i] != ' ' && line[i] != '\t') return false
            i++
        }
        return true
    }

    private fun cleanInlineMarkdown(raw: String): String {
        val noLinks = stripImagesAndLinks(raw)
        val noCode = stripInlineCode(noLinks)
        val noEmphasis = stripEmphasisAndStrikethrough(noCode)
        return unescapeMarkdown(noEmphasis)
    }

    /**
     * 线性剥离 `![alt](url)` 与 `[text](url)`，保留可读文本并避免正则嵌套括号回溯。
     */
    private fun stripImagesAndLinks(input: String): String {
        if ('[' !in input) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val isImage = input[i] == '!' && i + 1 < input.length && input[i + 1] == '['
            val bracketStart = if (isImage) i + 1 else if (input[i] == '[') i else -1
            if (bracketStart >= 0) {
                val bracketEnd = findClosingBracket(input, bracketStart)
                if (bracketEnd > bracketStart && bracketEnd + 1 < input.length && input[bracketEnd + 1] == '(') {
                    val parenEnd = findClosingParen(input, bracketEnd + 1)
                    if (parenEnd > bracketEnd + 1) {
                        val label = input.substring(bracketStart + 1, bracketEnd)
                        sb.append(stripImagesAndLinks(label))
                        i = parenEnd + 1
                        continue
                    }
                }
            }
            sb.append(input[i])
            i++
        }
        return sb.toString()
    }

    private fun findClosingBracket(text: String, openPos: Int): Int {
        var depth = 0
        var i = openPos
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (c == '[') depth++
            else if (c == ']') {
                depth--
                if (depth == 0) return i
            }
            i++
        }
        return -1
    }

    private fun findClosingParen(text: String, openPos: Int): Int {
        var depth = 0
        var i = openPos
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (c == '(') depth++
            else if (c == ')') {
                depth--
                if (depth == 0) return i
            }
            i++
        }
        return -1
    }

    private fun stripInlineCode(input: String): String {
        if ('`' !in input) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            if (input[i] == '\\' && i + 1 < input.length) {
                sb.append(input[i]).append(input[i + 1])
                i += 2
                continue
            }
            if (input[i] == '`') {
                var ticks = 0
                while (i + ticks < input.length && input[i + ticks] == '`') ticks++
                val close = findMatchingTicks(input, i + ticks, ticks)
                if (close >= 0) {
                    var inner = input.substring(i + ticks, close)
                    if (inner.length >= 2 && inner.startsWith(' ') && inner.endsWith(' ') && inner.any { it != ' ' }) {
                        inner = inner.substring(1, inner.length - 1)
                    }
                    sb.append(inner)
                    i = close + ticks
                    continue
                }
                repeat(ticks) { sb.append('`') }
                i += ticks
                continue
            }
            sb.append(input[i])
            i++
        }
        return sb.toString()
    }

    private fun findMatchingTicks(text: String, startFrom: Int, count: Int): Int {
        var i = startFrom
        while (i < text.length) {
            if (text[i] == '`') {
                var run = 0
                while (i + run < text.length && text[i + run] == '`') run++
                if (run == count) return i
                i += run
            } else {
                i++
            }
        }
        return -1
    }

    private fun stripEmphasisAndStrikethrough(input: String): String {
        var out = input
        out = out.replace(Regex("""\*\*\*([^\s*](?:.*?[^\s*])?)\*\*\*"""), "$1")
        out = out.replace(Regex("""\*\*([^\s*](?:.*?[^\s*])?)\*\*"""), "$1")
        out = out.replace(Regex("""__([^\s_](?:.*?[^\s_])?)__"""), "$1")
        out = out.replace(Regex("""~~([^\s~](?:.*?[^\s~])?)~~"""), "$1")
        out = out.replace(Regex("""\*([^\s*](?:[^*]*[^\s*])?)\*"""), "$1")
        // 下划线斜体需保护 snake_case_name 标识符，仅在前后非字母数字下划线时剥离
        out = out.replace(Regex("""(?<![\p{L}\p{N}_])_([^\s_](?:[^_]*[^\s_])?)_(?![\p{L}\p{N}_])"""), "$1")
        return out
    }

    private fun unescapeMarkdown(input: String): String {
        if ('\\' !in input) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            if (input[i] == '\\' && i + 1 < input.length && input[i + 1] in ESCAPABLE) {
                sb.append(input[i + 1])
                i += 2
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun finalizeChapters(rawHeadings: List<Pair<Int, String>>, totalLength: Int): List<ChapterInfo> {
        if (rawHeadings.isEmpty() || totalLength <= 0) return emptyList()
        val valid = rawHeadings
            .filter { (start, title) -> title.isNotBlank() && start in 0 until totalLength }
            .sortedBy { it.first }
            .distinctBy { it.first }
        if (valid.isEmpty()) return emptyList()
        val starts = if (valid.first().first > 0) listOf(0 to "开篇") + valid else valid
        return starts.mapIndexed { i, item ->
            ChapterInfo(item.second.take(80), item.first, starts.getOrNull(i + 1)?.first ?: totalLength)
        }
    }
}
