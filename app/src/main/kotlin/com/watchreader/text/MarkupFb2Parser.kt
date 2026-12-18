package com.watchreader.text

import com.watchreader.core.ChapterInfo
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/**
 * HTML/XHTML 与 FictionBook 2 (FB2) 深度解析器，共享块级文本提取与精确 UTF-16 偏移定位引擎。
 */
internal object MarkupFb2Parser {
    data class ExtractedBlockResult(
        val text: String,
        val anchorOffsets: Map<String, Int>,
        val headingChapters: List<ChapterInfo>
    )

    private data class MarkerEntry(
        val id: String?,
        val headingTitle: String?,
        val token: String
    )

    private val HTML_BLOCK_TAGS = setOf(
        "p", "div", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "blockquote", "pre", "tr", "section", "article", "header", "footer", "dt", "dd"
    )
    private val FB2_BLOCK_TAGS = setOf(
        "p", "div", "section", "title", "subtitle", "v", "stanza", "poem",
        "cite", "epigraph", "text-author", "annotation", "table", "tr", "td", "th"
    )
    private val SKIP_TAGS = setOf("script", "style", "noscript", "svg", "template")
    private val HEADING_TAGS = setOf("h1", "h2", "h3")
    private val FB2_IGNORED_BODIES = setOf("notes", "comments", "footnotes")

    fun parseHtml(bytes: ByteArray, format: String): ParsedBook {
        val decoded = CharsetDecoder.decodeMarkupBytes(bytes)
        return buildHtmlBook(Jsoup.parse(decoded), format, bytes.size.toLong())
    }

    fun parseHtmlFile(source: java.io.File, format: String): ParsedBook {
        val decoded = CharsetDecoder.readMarkup(source)
        return buildHtmlBook(Jsoup.parse(decoded), format, source.length())
    }

    fun parseFb2(bytes: ByteArray): ParsedBook {
        val decoded = CharsetDecoder.decodeMarkupBytes(bytes)
        return buildFb2Book(Jsoup.parse(decoded, "", Parser.xmlParser()), bytes.size.toLong())
    }

    fun parseFb2(source: java.io.File): ParsedBook {
        val decoded = CharsetDecoder.readMarkup(source)
        return buildFb2Book(Jsoup.parse(decoded, "", Parser.xmlParser()), source.length())
    }

    private fun buildHtmlBook(doc: Document, format: String, sourceBytes: Long): ParsedBook {
        doc.select("script,style,noscript,svg,template").remove()
        val title = doc.title().ifBlank { doc.selectFirst("h1,h2")?.text().orEmpty() }.ifBlank { "未命名" }
        val extracted = extractBlockText(doc.body(), collectHtmlHeadings = true)
        return ParsedBook(title.take(100), "", format, extracted.text, sourceBytes, extracted.headingChapters)
    }

    private fun buildFb2Book(doc: Document, sourceBytes: Long): ParsedBook {
        doc.select("binary").remove()
        val title = doc.selectFirst("description > title-info > book-title")?.text().orEmpty()
            .ifBlank { doc.selectFirst("book-title")?.text().orEmpty() }
            .ifBlank { "未命名" }
        val author = extractFb2Authors(doc)

        val allBodies = doc.select("body")
        val mainBodies = allBodies.filterNot { it.attr("name").lowercase() in FB2_IGNORED_BODIES }
            .ifEmpty { allBodies.take(1) }

        if (mainBodies.isEmpty()) {
            return ParsedBook(title.take(100), author.take(100), "FB2", "", sourceBytes)
        }

        val combinedText = StringBuilder()
        val rawChapters = ArrayList<Pair<Int, String>>()
        for (body in mainBodies) {
            val extracted = extractBlockText(body, fb2Mode = true)
            if (extracted.text.isEmpty()) continue
            val baseOffset = if (combinedText.isNotEmpty()) {
                combinedText.append("\n\n")
                combinedText.length
            } else {
                0
            }
            extracted.headingChapters.forEach { ch ->
                // 仅汇总带有显式章节意义的条目（非“开篇”填充，后面统一闭合并补齐首段）
                if (ch.title != "开篇" || ch.start > 0) {
                    rawChapters += (baseOffset + ch.start) to ch.title
                }
            }
            combinedText.append(extracted.text)
            require(combinedText.length <= FormatParser.MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        }
        val finalText = combinedText.toString()
        val chapters = finalizeChapters(rawChapters, finalText.length)
        return ParsedBook(title.take(100), author.take(100), "FB2", finalText, sourceBytes, chapters)
    }

    private fun extractFb2Authors(doc: Document): String {
        val authorNodes = doc.select("description > title-info > author").ifEmpty { doc.select("author") }
        val names = authorNodes.mapNotNull { el ->
            val parts = listOf("first-name", "middle-name", "last-name")
                .mapNotNull { tag -> el.selectFirst(tag)?.text()?.trim()?.takeIf { it.isNotEmpty() } }
            val structured = parts.joinToString(" ").ifBlank {
                el.selectFirst("nickname")?.text()?.trim().orEmpty()
            }.ifBlank {
                el.text().trim()
            }.replace(Regex("\\s+"), " ")
            structured.takeIf { it.isNotBlank() }
        }
        return names.distinct().joinToString(" / ")
    }

    /**
     * 从 HTML/EPUB/FB2 树提取保留自然换行的块级文本，并同步映射锚点与章节偏移。
     */
    fun extractBlockText(
        root: Element?,
        anchorIds: Set<String> = emptySet(),
        collectHtmlHeadings: Boolean = false,
        fb2Mode: Boolean = false
    ): ExtractedBlockResult {
        if (root == null) return ExtractedBlockResult("", emptyMap(), emptyList())
        val sb = StringBuilder()
        val markers = ArrayList<MarkerEntry>()
        val recordedIds = HashSet<String>()
        val blockTags = if (fb2Mode) FB2_BLOCK_TAGS else HTML_BLOCK_TAGS
        var lineHasVisibleContent = false

        fun ensureNewline() {
            if (lineHasVisibleContent) {
                sb.append('\n')
                lineHasVisibleContent = false
            }
        }

        fun addMarker(id: String? = null, headingTitle: String? = null) {
            val token = "\uE000\uE001${markers.size}\uE002\uE003"
            markers += MarkerEntry(id, headingTitle, token)
            sb.append(token)
        }

        fun extractHeadingTitle(element: Element): String {
            val raw = if (fb2Mode) {
                val paras = element.select("> p")
                if (paras.isNotEmpty()) paras.joinToString(" ") { it.text().trim() } else element.text()
            } else {
                element.text()
            }
            return raw.trim().replace(Regex("\\s+"), " ").take(80)
        }

        fun walk(node: Node, inPre: Boolean, inHeadingDepth: Int) {
            when (node) {
                is TextNode -> {
                    val raw = node.wholeText
                    if (inPre) {
                        sb.append(raw)
                        if (raw.isNotEmpty()) {
                            lineHasVisibleContent = raw.last() != '\n'
                        }
                    } else {
                        val collapsed = raw.replace(Regex("[\\s\\u00A0]+"), " ")
                        val atLineStart = !lineHasVisibleContent
                        val toAppend = if (atLineStart) collapsed.trimStart() else collapsed
                        if (toAppend.isNotEmpty()) {
                            if (lineHasVisibleContent && sb.isNotEmpty() && sb.last() == ' ' && toAppend.startsWith(' ')) {
                                sb.append(toAppend.substring(1))
                            } else {
                                sb.append(toAppend)
                            }
                            lineHasVisibleContent = toAppend.last() != '\n'
                        }
                    }
                }
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag in SKIP_TAGS || (fb2Mode && tag == "binary")) return
                    if (fb2Mode && tag == "empty-line") {
                        ensureNewline()
                        sb.append('\n')
                        lineHasVisibleContent = false
                        return
                    }
                    val isBlock = tag in blockTags
                    if (isBlock) ensureNewline()

                    val id = node.id()
                    if (id.isNotEmpty() && id in anchorIds && recordedIds.add(id)) {
                        addMarker(id = id)
                    }

                    var nextHeadingDepth = inHeadingDepth
                    if (fb2Mode && tag == "title" && node.parent()?.tagName()?.equals("section", ignoreCase = true) == true) {
                        val titleText = extractHeadingTitle(node)
                        if (titleText.isNotEmpty()) {
                            addMarker(headingTitle = titleText)
                        }
                    } else if (collectHtmlHeadings && tag in HEADING_TAGS && inHeadingDepth == 0) {
                        val titleText = extractHeadingTitle(node)
                        if (titleText.isNotEmpty()) {
                            addMarker(headingTitle = titleText)
                        }
                        nextHeadingDepth = 1
                    }

                    if (tag == "br") {
                        sb.append('\n')
                        lineHasVisibleContent = false
                        return
                    }
                    val childPre = inPre || tag == "pre"
                    node.childNodes().forEach { walk(it, childPre, nextHeadingDepth) }
                    if (isBlock) ensureNewline()
                }
            }
        }

        walk(root, inPre = false, inHeadingDepth = 0)
        if (markers.isEmpty()) {
            val cleaned = compactTextWithMarkers(sb.toString(), emptyList()).first
            return ExtractedBlockResult(cleaned, emptyMap(), emptyList())
        }

        val tokenToEntry = markers.associateBy { it.token }
        val rawStr = sb.toString()
        val stripped = StringBuilder(rawStr.length)
        val rawPositions = ArrayList<Pair<MarkerEntry, Int>>(markers.size)

        var i = 0
        while (i < rawStr.length) {
            if (rawStr[i] == '\uE000' && i + 1 < rawStr.length && rawStr[i + 1] == '\uE001') {
                val endMarker = rawStr.indexOf("\uE002\uE003", i + 2)
                if (endMarker >= 0) {
                    val token = rawStr.substring(i, endMarker + 2)
                    val entry = tokenToEntry[token]
                    if (entry != null) {
                        rawPositions += entry to stripped.length
                        i = endMarker + 2
                        continue
                    }
                }
            }
            stripped.append(rawStr[i])
            i++
        }

        val (finalStr, mappedOffsets) = compactTextWithMarkers(stripped.toString(), rawPositions.map { it.second })
        val anchorOffsets = LinkedHashMap<String, Int>()
        val rawHeadings = ArrayList<Pair<Int, String>>()

        rawPositions.forEachIndexed { idx, (entry, _) ->
            val finalPos = mappedOffsets[idx].coerceIn(0, finalStr.length)
            entry.id?.let { anchorOffsets.putIfAbsent(it, finalPos) }
            entry.headingTitle?.let { rawHeadings += finalPos to it }
        }

        val chapters = finalizeChapters(rawHeadings, finalStr.length)
        return ExtractedBlockResult(finalStr, anchorOffsets, chapters)
    }

    /**
     * 清理首尾空白、行尾水平空白及连续 3+ 换行，同时在线性扫描中同步映射所有标记的 UTF-16 偏移。
     */
    private fun compactTextWithMarkers(raw: String, rawPositions: List<Int>): Pair<String, IntArray> {
        val mapped = IntArray(rawPositions.size)
        var leading = 0
        while (leading < raw.length && raw[leading].isWhitespace()) leading++
        var trailing = raw.length
        while (trailing > leading && raw[trailing - 1].isWhitespace()) trailing--

        if (leading >= trailing) {
            return "" to mapped
        }

        val out = StringBuilder(trailing - leading)
        val sortedMarkerIndices = rawPositions.indices.sortedBy { rawPositions[it] }
        var markerCursor = 0

        fun flushMarkersUpTo(index: Int) {
            while (markerCursor < sortedMarkerIndices.size && rawPositions[sortedMarkerIndices[markerCursor]] <= index) {
                mapped[sortedMarkerIndices[markerCursor]] = out.length
                markerCursor++
            }
        }

        flushMarkersUpTo(leading)

        var idx = leading
        while (idx < trailing) {
            val ch = raw[idx]
            if (ch == ' ' || ch == '\t') {
                // 检查紧随其后是否直接到换行或尾部
                var probe = idx
                while (probe < trailing && (raw[probe] == ' ' || raw[probe] == '\t')) probe++
                if (probe == trailing || raw[probe] == '\n') {
                    for (k in idx until probe) flushMarkersUpTo(k + 1)
                    idx = probe
                    continue
                }
            }
            if (ch == '\n') {
                var endNl = idx
                while (endNl < trailing && raw[endNl] == '\n') endNl++
                val kept = if (endNl - idx >= 3) 2 else endNl - idx
                repeat(kept) { part ->
                    flushMarkersUpTo(idx + part)
                    out.append('\n')
                }
                for (k in idx + kept until endNl) flushMarkersUpTo(k + 1)
                idx = endNl
                continue
            }
            flushMarkersUpTo(idx)
            out.append(ch)
            idx++
        }

        while (markerCursor < sortedMarkerIndices.size) {
            mapped[sortedMarkerIndices[markerCursor]] = out.length
            markerCursor++
        }

        return out.toString() to mapped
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
