package com.watchreader.text

import com.watchreader.core.ChapterInfo
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * PalmDOC / MOBI / PRC / AZW 流式解析器。
 * 特性：
 * - 逐记录解压并流式跨记录解码，避免整本二次大数组堆分配；
 * - 完整支持东亚与西文代码页（UTF-8/1252/936/54936/950/932/949/1200/1201/1251）；
 * - 单遍清洗 HTML 保留自然段落，并抽取 `h1`~`h3`、`<mbp:pagebreak/>`、锚点及常见章标题。
 */
internal object PalmMobiParser {
    private const val MAX_PALM_TEXT_BYTES = FormatParser.MAX_TEXT_CHARS.toLong() * 4
    private const val MAX_METADATA_BYTES = 1024L * 1024
    private const val SNIFF_LIMIT_BYTES = 64 * 1024

    private val PALM_BLOCK_TAGS = setOf(
        "p", "div", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "tr", "blockquote", "pre", "section", "article", "dt", "dd"
    )
    private val HEADING_TAGS = setOf("h1", "h2", "h3")
    private val CHAPTER_LINE_REGEX = Regex(
        """^(?:(?:第[一二三四五六七八九十百千万零两0-9]+[章节回卷篇部集幕][^\n]{0,80})|(?:卷[一二三四五六七八九十百千万零两0-9]+[^\n]{0,80})|(?:(?:序章|序言|楔子|番外|后记|尾声|引子|前言|终章)(?:[ \t:：\-\u2014][^\n]{0,70})?)|(?:(?:chapter|part|book|section)\s+[0-9ivxlcdm]+[^\n]{0,80})|(?:(?:prologue|epilogue)(?:\s*[:\-\u2014][^\n]{0,70})?))$""",
        RegexOption.IGNORE_CASE
    )
    private val ATTR_ID_OR_NAME = Regex("""\b(?:id|name)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_HREF = Regex("""\bhref\s*=""", RegexOption.IGNORE_CASE)

    private interface PalmRandomSource : AutoCloseable {
        val length: Long
        fun readRange(offset: Long, count: Int): ByteArray
    }

    private class ByteArrayPalmSource(private val bytes: ByteArray) : PalmRandomSource {
        override val length: Long get() = bytes.size.toLong()
        override fun readRange(offset: Long, count: Int): ByteArray {
            val start = offset.toInt()
            return bytes.copyOfRange(start, start + count)
        }
        override fun close() = Unit
    }

    private class FilePalmSource(file: File) : PalmRandomSource {
        private val raf = RandomAccessFile(file, "r")
        override val length: Long = raf.length()
        override fun readRange(offset: Long, count: Int): ByteArray {
            val buf = ByteArray(count)
            raf.seek(offset)
            raf.readFully(buf)
            return buf
        }
        override fun close() = raf.close()
    }

    private data class MobiMetadata(val title: String, val author: String, val charset: Charset?)

    fun parse(bytes: ByteArray, format: String): ParsedBook =
        ByteArrayPalmSource(bytes).use { parseSource(it, format) }

    fun parse(source: File, format: String): ParsedBook =
        FilePalmSource(source).use { parseSource(it, format) }

    private fun parseSource(source: PalmRandomSource, format: String): ParsedBook {
        require(source.length >= 78) { "PalmDOC 文件过短" }
        val header78 = source.readRange(0L, 78)
        val palmDbName = decodePalmDbName(header78.copyOfRange(0, 32))
        val recordCount = ByteBuffer.wrap(header78, 76, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xffff
        require(78L + recordCount * 8L <= source.length) { "PalmDOC 记录表无效" }

        val tableBytes = source.readRange(78L, recordCount * 8)
        val tableBuf = ByteBuffer.wrap(tableBytes).order(ByteOrder.BIG_ENDIAN)
        val starts = LongArray(recordCount) { tableBuf.getInt(it * 8).toLong() and 0xffff_ffffL }
        require(starts.isNotEmpty()) { "PalmDOC 没有正文记录" }

        val headerStart = starts.first()
        require(headerStart in 0..(source.length - 16)) { "PalmDOC 头部不完整" }
        val record0End = if (starts.size > 1) starts[1] else source.length
        require(record0End in (headerStart + 16)..source.length) { "PalmDOC 头部不完整" }
        val record0Len = minOf(record0End - headerStart, MAX_METADATA_BYTES).toInt()
        val record0 = source.readRange(headerStart, record0Len)
        val rec0Buf = ByteBuffer.wrap(record0).order(ByteOrder.BIG_ENDIAN)

        val compression = rec0Buf.getShort(0).toInt() and 0xffff
        if (compression == 17480) {
            throw IllegalArgumentException("不支持 HUFF/CDIC 压缩格式的 PalmDOC/MOBI")
        }
        require(compression == 1 || compression == 2) { "不支持的 PalmDOC 压缩类型: $compression" }

        val textLength = rec0Buf.getInt(4).toLong() and 0xffff_ffffL
        require(textLength <= MAX_PALM_TEXT_BYTES) { "PalmDOC 正文超过安全上限" }
        val textRecords = rec0Buf.getShort(8).toInt() and 0xffff
        val encryption = rec0Buf.getShort(12).toInt() and 0xffff
        require(encryption == 0) { "DRM 加密的 PalmDOC 不受支持" }
        require(textRecords > 0 && textRecords <= recordCount - 1) { "PalmDOC 正文记录数无效" }

        val metadata = parseMobiMetadata(record0, palmDbName)
        val decoded = decodeRecordsStreaming(source, starts, textRecords, textLength, compression, metadata.charset)
        val (cleaned, chapters) = cleanPalmHtmlWithChapters(decoded)
        require(cleaned.length <= FormatParser.MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        return ParsedBook(metadata.title.take(100), metadata.author.take(100), format, cleaned, source.length, chapters)
    }

    private fun decodeRecordsStreaming(
        source: PalmRandomSource,
        starts: LongArray,
        textRecords: Int,
        textLength: Long,
        compression: Int,
        declaredCharset: Charset?
    ): String {
        var totalExpanded = 0L
        var streamingDecoder: StreamingByteDecoder? = declaredCharset?.let {
            StreamingByteDecoder(it, FormatParser.MAX_TEXT_CHARS, minOf(textLength, 512L * 1024).toInt())
        }
        val sniffBuffer = if (declaredCharset == null) ByteArrayOutputStream(minOf(textLength, SNIFF_LIMIT_BYTES.toLong()).toInt()) else null

        for (i in 1..textRecords) {
            val start = starts[i]
            val end = if (i + 1 < starts.size) starts[i + 1] else source.length
            require(start in 0..end && end <= source.length) { "PalmDOC 记录越界" }
            val recordLen = (end - start).toInt()
            val record = source.readRange(start, recordLen)
            val remaining = (textLength - totalExpanded).toInt()
            val expanded = if (compression == 2) expandPalm(record, remaining) else record
            require(expanded.size <= remaining) { "PalmDOC 正文超过声明长度" }
            totalExpanded += expanded.size

            val isLast = i == textRecords
            if (streamingDecoder != null) {
                streamingDecoder.feed(expanded, isEnd = isLast)
            } else {
                val buf = sniffBuffer!!
                buf.write(expanded)
                if (buf.size() >= SNIFF_LIMIT_BYTES || isLast) {
                    val sample = buf.toByteArray()
                    val guessed = CharsetDecoder.sniffBytesCharset(sample)
                    val dec = StreamingByteDecoder(guessed, FormatParser.MAX_TEXT_CHARS, minOf(textLength, 512L * 1024).toInt())
                    dec.feed(sample, isEnd = isLast)
                    streamingDecoder = dec
                }
            }
        }
        require(totalExpanded == textLength) { "PalmDOC 正文长度不完整" }
        return streamingDecoder?.output?.toString().orEmpty()
    }

    private fun decodePalmDbName(raw: ByteArray): String {
        val zero = raw.indexOf(0)
        val slice = if (zero >= 0) raw.copyOfRange(0, zero) else raw
        return CharsetDecoder.decode(slice).trim()
    }

    private fun parseMobiMetadata(record0: ByteArray, palmDbName: String): MobiMetadata {
        if (record0.size < 24 || record0[16] != 'M'.code.toByte() || record0[17] != 'O'.code.toByte() ||
            record0[18] != 'B'.code.toByte() || record0[19] != 'I'.code.toByte()
        ) {
            return MobiMetadata(palmDbName.ifBlank { "未命名" }, "", null)
        }
        val buf = ByteBuffer.wrap(record0).order(ByteOrder.BIG_ENDIAN)
        val mobiHeaderLen = buf.getInt(20).toLong() and 0xffff_ffffL
        val encodingCode = if (record0.size >= 32) buf.getInt(28) else 65001
        val charset = resolveMobiCharset(encodingCode)
        val metaCharset = charset ?: StandardCharsets.UTF_8

        var fullName = ""
        if (record0.size >= 92) {
            val fnOffset = buf.getInt(84).toLong() and 0xffff_ffffL
            val fnLen = buf.getInt(88).toLong() and 0xffff_ffffL
            if (fnOffset > 0 && fnLen > 0 && fnOffset + fnLen <= record0.size) {
                fullName = String(record0, fnOffset.toInt(), fnLen.toInt(), metaCharset).trim()
            }
        }

        var exthTitle = ""
        val authors = ArrayList<String>()
        val hasExth = record0.size >= 132 && (buf.getInt(128) and 0x40) != 0
        val exthStart = 16L + mobiHeaderLen
        if (hasExth && exthStart + 12 <= record0.size) {
            val pos = exthStart.toInt()
            if (record0[pos] == 'E'.code.toByte() && record0[pos + 1] == 'X'.code.toByte() &&
                record0[pos + 2] == 'T'.code.toByte() && record0[pos + 3] == 'H'.code.toByte()
            ) {
                val count = buf.getInt(pos + 8)
                var cursor = pos + 12
                repeat(minOf(count, 512)) {
                    if (cursor + 8 > record0.size) return@repeat
                    val recType = buf.getInt(cursor)
                    val recLen = buf.getInt(cursor + 4)
                    if (recLen < 8 || cursor + recLen > record0.size) return@repeat
                    val payloadLen = recLen - 8
                    if (payloadLen > 0) {
                        when (recType) {
                            100 -> String(record0, cursor + 8, payloadLen, metaCharset).trim().takeIf { it.isNotBlank() }?.let { authors += it }
                            503 -> if (exthTitle.isBlank()) exthTitle = String(record0, cursor + 8, payloadLen, metaCharset).trim()
                        }
                    }
                    cursor += recLen
                }
            }
        }

        val finalTitle = exthTitle.ifBlank { fullName }.ifBlank { palmDbName }.ifBlank { "未命名" }
        val finalAuthor = authors.distinct().joinToString(" / ")
        return MobiMetadata(finalTitle, finalAuthor, charset)
    }

    private fun resolveMobiCharset(encodingCode: Int): Charset? = when (encodingCode) {
        65001 -> StandardCharsets.UTF_8
        1252 -> charsetOrNull("windows-1252") ?: StandardCharsets.ISO_8859_1
        1251 -> charsetOrNull("windows-1251")
        936, 54936 -> charsetOrNull("GB18030") ?: charsetOrNull("GBK")
        950 -> charsetOrNull("Big5")
        932 -> charsetOrNull("Shift_JIS")
        949 -> charsetOrNull("EUC-KR")
        1200 -> StandardCharsets.UTF_16LE
        1201 -> StandardCharsets.UTF_16BE
        else -> null
    }

    private fun charsetOrNull(name: String): Charset? =
        runCatching { if (Charset.isSupported(name)) Charset.forName(name) else null }.getOrNull()

    /**
     * 单遍清洗 PalmHTML 并抽取 `h1`~`h3`、`<mbp:pagebreak/>`、锚点及常见章标题偏移。
     */
    private fun cleanPalmHtmlWithChapters(raw: String): Pair<String, List<ChapterInfo>> {
        if ('<' !in raw && '&' !in raw) {
            return raw to emptyList()
        }

        val output = StringBuilder(minOf(raw.length, 512 * 1024))
        val lineBuf = StringBuilder()
        val rawChapters = ArrayList<Pair<Int, String>>()

        var activeHeadingTag: String? = null
        var headingLineCaptured = false
        var pendingPagebreak = false
        var pendingAnchorAtLine = false
        var inAnchorTag = false
        var anchorStartInLine = 0

        fun flushLine() {
            val cleaned = lineBuf.toString().trim()
            lineBuf.setLength(0)
            if (cleaned.isEmpty()) return

            val lineStartOffset = if (output.isNotEmpty()) {
                output.append('\n')
                output.length
            } else {
                0
            }
            output.append(cleaned)

            val isChapterLine = CHAPTER_LINE_REGEX.matches(cleaned)
            val fromPagebreak = pendingPagebreak && cleaned.length <= 80
            val fromNamedAnchor = pendingAnchorAtLine && cleaned.length <= 80 && isChapterLine
            if (headingLineCaptured || fromPagebreak || fromNamedAnchor || isChapterLine) {
                rawChapters += lineStartOffset to cleaned.take(80)
            }
            headingLineCaptured = false
            pendingPagebreak = false
            pendingAnchorAtLine = false
        }

        fun appendDecodedSegment(segment: String) {
            if (segment.isEmpty()) return
            val unescaped = if ('&' in segment) Parser.unescapeEntities(segment, false) else segment
            for (ch in unescaped) {
                when (ch) {
                    '\r', '\n' -> if (lineBuf.isNotEmpty() && lineBuf.last() != ' ') lineBuf.append(' ')
                    '\t' -> if (lineBuf.isNotEmpty() && lineBuf.last() != ' ') lineBuf.append(' ')
                    else -> lineBuf.append(ch)
                }
            }
        }

        var i = 0
        val n = raw.length
        while (i < n) {
            val lt = raw.indexOf('<', i)
            if (lt < 0) {
                appendDecodedSegment(raw.substring(i))
                break
            }
            if (lt > i) {
                appendDecodedSegment(raw.substring(i, lt))
            }
            val gt = raw.indexOf('>', lt + 1)
            if (gt < 0) {
                appendDecodedSegment(raw.substring(lt))
                break
            }
            val tagBody = raw.substring(lt + 1, gt).trim()
            i = gt + 1

            if (tagBody.isEmpty() || tagBody.startsWith("!") || tagBody.startsWith("?")) continue

            val isClosing = tagBody.startsWith("/")
            val tagContent = if (isClosing) tagBody.substring(1).trim() else tagBody
            val tagName = tagContent.substringBefore(' ').substringBefore('\t').substringBefore('/').lowercase()

            if (!isClosing && (tagName == "script" || tagName == "style")) {
                val closeTag = "</$tagName"
                val closePos = raw.indexOf(closeTag, i, ignoreCase = true)
                if (closePos >= 0) {
                    val closeEnd = raw.indexOf('>', closePos + closeTag.length)
                    if (closeEnd >= 0) {
                        i = closeEnd + 1
                        continue
                    }
                }
            }

            when {
                tagName == "br" || tagName == "hr" -> flushLine()
                tagName == "mbp:pagebreak" -> {
                    flushLine()
                    pendingPagebreak = true
                }
                tagName in PALM_BLOCK_TAGS -> {
                    if (!isClosing && tagName in HEADING_TAGS) {
                        flushLine()
                        activeHeadingTag = tagName
                    } else if (isClosing && tagName == activeHeadingTag) {
                        if (lineBuf.isNotEmpty()) headingLineCaptured = true
                        activeHeadingTag = null
                        flushLine()
                    } else {
                        flushLine()
                    }
                }
                tagName == "a" -> {
                    if (!isClosing) {
                        val hasHref = ATTR_HREF.containsMatchIn(tagContent)
                        val anchorMatch = ATTR_ID_OR_NAME.find(tagContent)
                        if (!hasHref && anchorMatch != null) {
                            pendingAnchorAtLine = true
                            inAnchorTag = true
                            anchorStartInLine = lineBuf.length
                        }
                    } else if (inAnchorTag) {
                        val anchorText = lineBuf.substring(anchorStartInLine).trim()
                        if (anchorText.isNotEmpty() && anchorText.length <= 60 && CHAPTER_LINE_REGEX.matches(anchorText)) {
                            headingLineCaptured = true
                        }
                        inAnchorTag = false
                    }
                }
            }
        }
        flushLine()

        val finalText = output.toString()
        val chapters = finalizeChapters(rawChapters, finalText.length)
        return finalText to chapters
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

    private fun expandPalm(data: ByteArray, maxOutputSize: Int): ByteArray {
        val out = PalmOutput(minOf(data.size, maxOutputSize), maxOutputSize)
        var i = 0
        while (i < data.size) {
            val c = data[i++].toInt() and 0xff
            when {
                c in 1..8 -> {
                    require(i + c <= data.size)
                    out.write(data, i, c)
                    i += c
                }
                c in 0xC0..0xFF -> {
                    out.write(' '.code)
                    out.write(c)
                }
                c >= 0x80 -> {
                    require(i < data.size)
                    val pair = (c shl 8) or (data[i++].toInt() and 0xff)
                    val distance = (pair shr 3) and 0x7ff
                    val length = (pair and 7) + 3
                    require(distance in 1..out.size)
                    repeat(length) { out.write(out[out.size - distance].toInt()) }
                }
                else -> out.write(c)
            }
        }
        return out.toByteArray()
    }

    private class PalmOutput(initialCapacity: Int, private val limit: Int) {
        private var bytes = ByteArray(initialCapacity)
        var size: Int = 0
            private set

        operator fun get(index: Int): Byte = bytes[index]

        fun write(value: Int) {
            ensureCapacity(1)
            bytes[size++] = value.toByte()
        }

        fun write(source: ByteArray, offset: Int, count: Int) {
            ensureCapacity(count)
            source.copyInto(bytes, size, offset, offset + count)
            size += count
        }

        fun toByteArray(): ByteArray = bytes.copyOf(size)

        private fun ensureCapacity(additional: Int) {
            require(additional >= 0 && additional <= limit - size) { "PalmDOC 正文超过声明长度" }
            val required = size + additional
            if (required <= bytes.size) return
            var capacity = maxOf(1, bytes.size)
            while (capacity < required) {
                capacity = if (capacity > limit / 2) limit else capacity * 2
            }
            bytes = bytes.copyOf(capacity)
        }
    }
}
