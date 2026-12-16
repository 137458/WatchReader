package com.watchreader.text

import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.io.path.createTempFile

data class ParsedBook(val title: String, val author: String, val format: String, val text: String, val sourceBytes: Long)

object FormatParser {
    const val MAX_TEXT_CHARS = 12_000_000
    private const val MAX_PALM_TEXT_BYTES = MAX_TEXT_CHARS.toLong() * 4
    private const val MAX_EPUB_ENTRY_BYTES = 32L * 1024 * 1024
    private const val MAX_EPUB_SPINE_BYTES = 128L * 1024 * 1024
    private const val MAX_EPUB_METADATA_BYTES = 1024L * 1024
    private val extension = Regex("\\.([A-Za-z0-9]{1,8})$")

    fun parse(name: String, bytes: ByteArray): ParsedBook {
        val ext = extension.find(name.lowercase())?.groupValues?.get(1) ?: "txt"
        return when (ext) {
            "epub" -> parseEpub(bytes)
            "html", "htm", "xhtml" -> parseMarkup(bytes, "HTML")
            "fb2" -> parseFb2(bytes)
            "mobi", "prc", "azw" -> parsePalm(bytes, ext.uppercase())
            "md", "markdown" -> parseText(bytes, "Markdown")
            else -> parseText(bytes, "TXT")
        }.copy(sourceBytes = bytes.size.toLong())
    }

    private fun parseText(bytes: ByteArray, format: String): ParsedBook {
        val text = decode(bytes)
        val title = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(100) ?: "未命名"
        return ParsedBook(title, "", format, text, bytes.size.toLong())
    }

    private fun parseMarkup(bytes: ByteArray, format: String): ParsedBook {
        val doc = Jsoup.parse(decode(bytes))
        doc.select("script,style,noscript,svg,template").remove()
        val title = doc.title().ifBlank { doc.selectFirst("h1,h2")?.text().orEmpty() }.ifBlank { "未命名" }
        return ParsedBook(title.take(100), "", format, doc.body().wholeText(), bytes.size.toLong())
    }

    private fun parseFb2(bytes: ByteArray): ParsedBook {
        val doc = Jsoup.parse(decode(bytes), "", org.jsoup.parser.Parser.xmlParser())
        val title = doc.selectFirst("book-title")?.text().orEmpty().ifBlank { "未命名" }
        val author = doc.selectFirst("author")?.text().orEmpty()
        val body = doc.select("body").firstOrNull()
        body?.select("binary")?.remove()
        return ParsedBook(title.take(100), author.take(100), "FB2", body?.wholeText().orEmpty(), bytes.size.toLong())
    }

    private fun parseEpub(bytes: ByteArray): ParsedBook {
        val temp = createTempFile("watchreader-", ".epub").toFile()
        temp.writeBytes(bytes)
        try {
            ZipFile(temp).use { zip ->
                val containerEntry = zip.getEntry("META-INF/container.xml") ?: error("EPUB 缺少 container.xml")
                val container = zip.getInputStream(containerEntry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }.toString(Charsets.UTF_8)
                val root = Regex("""full-path\s*=\s*[\"']([^\"']+)[\"']""").find(container)?.groupValues?.get(1) ?: error("EPUB 缺少 OPF")
                val opfEntry = zip.getEntry(root) ?: error("EPUB OPF 不存在")
                val opf = zip.getInputStream(opfEntry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }.toString(Charsets.UTF_8)
                val base = root.substringBeforeLast('/', "")
                val manifest = Regex("""<item\b[^>]*id=[\"']([^\"']+)[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>""", RegexOption.IGNORE_CASE)
                    .findAll(opf).associate { it.groupValues[1] to resolve(base, it.groupValues[2]) }
                val spine = Regex("""<itemref\b[^>]*idref=[\"']([^\"']+)[\"'][^>]*/?>""", RegexOption.IGNORE_CASE)
                    .findAll(opf).mapNotNull { manifest[it.groupValues[1]] }.toList()
                val title = Regex("""<dc:title[^>]*>(.*?)</dc:title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(opf)?.groupValues?.get(1)?.let { Jsoup.parse(it).text() }.orEmpty().ifBlank { "未命名" }
                val author = Regex("""<dc:creator[^>]*>(.*?)</dc:creator>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(opf)?.groupValues?.get(1)?.let { Jsoup.parse(it).text() }.orEmpty()
                var expandedSpineBytes = 0L
                val text = buildString {
                    spine.forEach { path ->
                        val entry = zip.getEntry(path) ?: return@forEach
                        val remaining = MAX_EPUB_SPINE_BYTES - expandedSpineBytes
                        require(remaining > 0) { "EPUB 解压正文超过安全上限" }
                        val entryLimit = minOf(MAX_EPUB_ENTRY_BYTES, remaining)
                        val chapterBytes = zip.getInputStream(entry).use { readBounded(it, entryLimit) }
                        expandedSpineBytes += chapterBytes.size
                        val doc = Jsoup.parse(chapterBytes.toString(Charsets.UTF_8), "")
                        doc.select("script,style,noscript,svg,template").remove()
                        val chapterText = doc.body().wholeText()
                        require(length + chapterText.length + 2 <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
                        append(chapterText).append("\n\n")
                    }
                }
                return ParsedBook(title.take(100), author.take(100), "EPUB", text, bytes.size.toLong())
            }
        } finally { temp.delete() }
    }

    private fun readBounded(input: java.io.InputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "EPUB 条目超过安全上限" }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun parsePalm(bytes: ByteArray, format: String): ParsedBook {
        require(bytes.size >= 78) { "PalmDOC 文件过短" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val recordCount = buffer.getShort(76).toInt() and 0xffff
        require(78 + recordCount * 8 <= bytes.size) { "PalmDOC 记录表无效" }
        val starts = IntArray(recordCount) { buffer.getInt(78 + it * 8) }
        require(starts.isNotEmpty()) { "PalmDOC 没有正文记录" }
        val header = starts.first()
        require(header >= 0 && header + 16 <= bytes.size) { "PalmDOC 头部不完整" }
        val compression = buffer.getShort(header).toInt() and 0xffff
        require(compression == 1 || compression == 2) { "不支持的 PalmDOC 压缩类型" }
        val textLength = buffer.getInt(header + 4).toLong() and 0xffff_ffffL
        require(textLength <= MAX_PALM_TEXT_BYTES) { "PalmDOC 正文超过安全上限" }
        val textRecords = buffer.getShort(header + 8).toInt() and 0xffff
        val encryption = buffer.getShort(header + 12).toInt() and 0xffff
        require(encryption == 0) { "DRM 加密的 PalmDOC 不受支持" }
        require(textRecords > 0 && textRecords <= recordCount - 1) { "PalmDOC 正文记录数无效" }
        val out = ByteArrayOutputStream()
        for (i in 1..textRecords) {
            val start = starts[i]
            val end = if (i + 1 < starts.size) starts[i + 1] else bytes.size
            require(start in 0..end && end <= bytes.size) { "PalmDOC 记录越界" }
            val record = bytes.copyOfRange(start, end)
            val remaining = (textLength - out.size()).toInt()
            val expanded = if (compression == 2) expandPalm(record, remaining) else record
            require(expanded.size <= remaining) { "PalmDOC 正文超过声明长度" }
            out.write(expanded)
        }
        require(out.size().toLong() == textLength) { "PalmDOC 正文长度不完整" }
        val text = decode(out.toByteArray()).replace(Regex("<[^>]+>"), "")
        return ParsedBook("未命名", "", format, text, bytes.size.toLong())
    }

    private fun expandPalm(data: ByteArray, maxOutputSize: Int): ByteArray {
        val out = PalmOutput(minOf(data.size, maxOutputSize), maxOutputSize)
        var i = 0
        while (i < data.size) {
            val c = data[i++].toInt() and 0xff
            when {
                c in 1..8 -> { require(i + c <= data.size); out.write(data, i, c); i += c }
                c in 0xC0..0xFF -> { out.write(' '.code); out.write(c) }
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

    private fun resolve(base: String, raw: String): String {
        val clean = raw.substringBefore('#').replace("%20", " ")
        val parts = (if (base.isBlank()) clean else base + "/" + clean).split('/')
        val out = ArrayDeque<String>()
        parts.forEach { part ->
            when (part) { "", "." -> Unit; ".." -> if (out.isNotEmpty()) out.removeLast() else error("EPUB 路径越界"); else -> out.addLast(part) }
        }
        return out.joinToString("/")
    }

    private fun decode(bytes: ByteArray): String {
        val charset = when {
            bytes.startsWith(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) -> StandardCharsets.UTF_8
            bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xFE.toByte())) -> Charsets.UTF_16LE
            bytes.startsWith(byteArrayOf(0xFE.toByte(), 0xFF.toByte())) -> Charsets.UTF_16BE
            else -> null
        }
        if (charset != null) {
            val skip = when {
                bytes.startsWith(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) -> 3
                bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xFE.toByte())) -> 2
                bytes.startsWith(byteArrayOf(0xFE.toByte(), 0xFF.toByte())) -> 2
                else -> 0
            }
            return charset.decode(ByteBuffer.wrap(bytes, skip, bytes.size - skip)).toString()
        }
        val utf8 = runCatching { StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
        if (utf8 != null && utf8.count { it == '\uFFFD' } < 3) return utf8
        return runCatching { Charset.forName("GB18030").decode(ByteBuffer.wrap(bytes)).toString() }.getOrElse { utf8.orEmpty() }
    }

    private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
