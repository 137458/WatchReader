package com.watchreader.text

import com.watchreader.core.ChapterInfo
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.io.path.createTempFile

data class ParsedBook(
    val title: String,
    val author: String,
    val format: String,
    val text: String,
    val sourceBytes: Long,
    val chapters: List<ChapterInfo> = emptyList()
)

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

    fun parse(name: String, source: File): ParsedBook {
        require(source.isFile && source.length() in 1..(64L * 1024 * 1024)) { "源文件大小无效" }
        val ext = extension.find(name.lowercase())?.groupValues?.get(1) ?: "txt"
        val parsed = when (ext) {
            "epub" -> parseEpub(source)
            "html", "htm", "xhtml" -> parseMarkup(source, "HTML")
            "fb2" -> parseFb2(source)
            "mobi", "prc", "azw" -> parsePalm(source, ext.uppercase())
            "md", "markdown" -> parseText(source, "Markdown")
            else -> parseText(source, "TXT")
        }
        require(parsed.text.length <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        return parsed.copy(sourceBytes = source.length())
    }

    private fun parseText(bytes: ByteArray, format: String): ParsedBook {
        val text = decode(bytes)
        val title = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(100) ?: "未命名"
        return ParsedBook(title, "", format, text, bytes.size.toLong())
    }

    private fun parseText(source: File, format: String): ParsedBook {
        val text = decode(source)
        val title = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(100) ?: "未命名"
        return ParsedBook(title, "", format, text, source.length())
    }

    private fun parseMarkup(bytes: ByteArray, format: String): ParsedBook {
        val doc = Jsoup.parse(decodeMarkupBytes(bytes))
        doc.select("script,style,noscript,svg,template").remove()
        val title = doc.title().ifBlank { doc.selectFirst("h1,h2")?.text().orEmpty() }.ifBlank { "未命名" }
        val extracted = extractBlockText(doc.body()).text
        return ParsedBook(title.take(100), "", format, extracted, bytes.size.toLong())
    }

    private fun parseMarkup(source: File, format: String): ParsedBook {
        val bytes = source.readBytes()
        val doc = Jsoup.parse(decodeMarkupBytes(bytes))
        doc.select("script,style,noscript,svg,template").remove()
        val title = doc.title().ifBlank { doc.selectFirst("h1,h2")?.text().orEmpty() }.ifBlank { "未命名" }
        val extracted = extractBlockText(doc.body()).text
        return ParsedBook(title.take(100), "", format, extracted, source.length())
    }

    private fun parseFb2(bytes: ByteArray): ParsedBook {
        val doc = Jsoup.parse(decode(bytes), "", org.jsoup.parser.Parser.xmlParser())
        val title = doc.selectFirst("book-title")?.text().orEmpty().ifBlank { "未命名" }
        val author = doc.selectFirst("author")?.text().orEmpty()
        val body = doc.select("body").firstOrNull()
        body?.select("binary")?.remove()
        return ParsedBook(title.take(100), author.take(100), "FB2", body?.wholeText().orEmpty(), bytes.size.toLong())
    }

    private fun parseFb2(source: File): ParsedBook {
        val doc = source.inputStream().use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
        val title = doc.selectFirst("book-title")?.text().orEmpty().ifBlank { "未命名" }
        val author = doc.selectFirst("author")?.text().orEmpty()
        val body = doc.select("body").firstOrNull()
        body?.select("binary")?.remove()
        return ParsedBook(title.take(100), author.take(100), "FB2", body?.wholeText().orEmpty(), source.length())
    }

    private fun parseEpub(bytes: ByteArray): ParsedBook {
        val temp = createTempFile("watchreader-", ".epub").toFile()
        temp.writeBytes(bytes)
        try {
            return parseEpub(temp)
        } finally { temp.delete() }
    }

    private fun parseEpub(source: File): ParsedBook {
        ZipFile(source).use { zip ->
            val containerEntry = zip.getEntry("META-INF/container.xml") ?: error("EPUB 缺少 container.xml")
            val containerBytes = zip.getInputStream(containerEntry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }
            val containerDoc = Jsoup.parse(decodeMarkupBytes(containerBytes), "", Parser.xmlParser())
            val rootRaw = containerDoc.getElementsByTag("rootfile").firstOrNull()?.attr("full-path")
                ?.takeIf(String::isNotBlank) ?: error("EPUB 缺少 OPF")
            val root = percentDecode(rootRaw)
            val opfEntry = findZipEntry(zip, root, rootRaw) ?: error("EPUB OPF 不存在")
            val opfBytes = zip.getInputStream(opfEntry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }
            val opfDoc = Jsoup.parse(decodeMarkupBytes(opfBytes), "", Parser.xmlParser())
            val base = root.substringBeforeLast('/', "")

            data class ManifestItem(
                val id: String,
                val path: String,
                val rawPath: String,
                val mediaType: String,
                val properties: Set<String>
            )

            val manifest = LinkedHashMap<String, ManifestItem>()
            opfDoc.getElementsByTag("item").forEach { item ->
                val id = item.attr("id")
                val href = item.attr("href")
                if (id.isNotBlank() && href.isNotBlank()) {
                    val resolved = resolve(base, href)
                    val rawResolved = resolveRaw(base, href)
                    val mediaType = item.attr("media-type").lowercase()
                    val props = item.attr("properties").split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
                    manifest[id] = ManifestItem(id, resolved, rawResolved, mediaType, props)
                }
            }
            val spineEl = opfDoc.getElementsByTag("spine").firstOrNull()
            val spine = opfDoc.getElementsByTag("itemref").mapNotNull { manifest[it.attr("idref")] }
            val title = opfDoc.getElementsByTag("dc:title").firstOrNull()?.text().orEmpty().ifBlank {
                opfDoc.getElementsByTag("title").firstOrNull()?.text().orEmpty()
            }.ifBlank { "未命名" }
            val author = opfDoc.getElementsByTag("dc:creator").firstOrNull()?.text().orEmpty()

            val navItem = manifest.values.firstOrNull { "nav" in it.properties }
            val ncxId = spineEl?.attr("toc").orEmpty()
            val ncxItem = manifest[ncxId]
                ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
                ?: manifest.values.firstOrNull { it.path.endsWith(".ncx", ignoreCase = true) }

            val tocEntries = parseEpubToc(zip, navItem?.let { it.path to it.rawPath }, ncxItem?.let { it.path to it.rawPath })
            val neededFragmentsByPath = HashMap<String, MutableSet<String>>()
            tocEntries.forEach { entry ->
                val frag = entry.fragment
                if (!frag.isNullOrBlank()) {
                    neededFragmentsByPath.getOrPut(entry.path) { LinkedHashSet() }.add(frag)
                }
            }

            val spineOffsets = HashMap<String, Int>()
            val fragmentOffsets = HashMap<Pair<String, String>, Int>()
            var expandedSpineBytes = 0L
            val builder = StringBuilder()

            spine.forEach { item ->
                val entry = findZipEntry(zip, item.path, item.rawPath) ?: return@forEach
                val remaining = MAX_EPUB_SPINE_BYTES - expandedSpineBytes
                require(remaining > 0) { "EPUB 解压正文超过安全上限" }
                val entryLimit = minOf(MAX_EPUB_ENTRY_BYTES, remaining)
                val rawBytes = zip.getInputStream(entry).use { readBounded(it, entryLimit, "EPUB 条目超过安全上限") }
                expandedSpineBytes += rawBytes.size

                val doc = Jsoup.parse(decodeMarkupBytes(rawBytes), "")
                doc.select("script,style,noscript,svg,template").remove()
                val spineStartOffset = builder.length
                spineOffsets.putIfAbsent(item.path, spineStartOffset)

                val needed = neededFragmentsByPath[item.path].orEmpty()
                val extracted = extractBlockText(doc.body(), needed)
                require(builder.length + extracted.text.length + 2 <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
                extracted.anchorOffsets.forEach { (frag, relOffset) ->
                    fragmentOffsets.putIfAbsent(item.path to frag, spineStartOffset + relOffset)
                }
                if (extracted.text.isNotEmpty()) {
                    builder.append(extracted.text).append("\n\n")
                }
            }

            val finalText = builder.toString().trimEnd()
            val chapters = buildEpubChapters(tocEntries, spineOffsets, fragmentOffsets, finalText.length)
            return ParsedBook(title.take(100), author.take(100), "EPUB", finalText, source.length(), chapters)
        }
    }

    private data class TocEntry(val title: String, val path: String, val fragment: String?)
    private data class ExtractedText(val text: String, val anchorOffsets: Map<String, Int>)

    private fun findZipEntry(zip: ZipFile, path: String, rawPath: String? = null): ZipEntry? {
        return zip.getEntry(path) ?: rawPath?.takeIf { it != path }?.let { zip.getEntry(it) }
    }

    private fun parseEpubToc(
        zip: ZipFile,
        navPaths: Pair<String, String>?,
        ncxPaths: Pair<String, String>?
    ): List<TocEntry> {
        if (navPaths != null) {
            val navEntries = parseEpub3Nav(zip, navPaths.first, navPaths.second)
            if (navEntries.isNotEmpty()) return navEntries
        }
        if (ncxPaths != null) {
            val ncxEntries = parseEpub2Ncx(zip, ncxPaths.first, ncxPaths.second)
            if (ncxEntries.isNotEmpty()) return ncxEntries
        }
        return emptyList()
    }

    private fun parseEpub3Nav(zip: ZipFile, path: String, rawPath: String): List<TocEntry> {
        val entry = findZipEntry(zip, path, rawPath) ?: return emptyList()
        val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }
        val doc = Jsoup.parse(decodeMarkupBytes(bytes), "")
        val navEl = doc.select("nav").firstOrNull { nav ->
            nav.attr("epub:type").split(Regex("\\s+")).any { it.equals("toc", ignoreCase = true) } ||
                nav.attr("role").equals("doc-toc", ignoreCase = true)
        } ?: doc.selectFirst("nav") ?: return emptyList()

        val navBase = path.substringBeforeLast('/', "")
        val result = ArrayList<TocEntry>()
        navEl.select("a[href]").forEach { link ->
            val rawHref = link.attr("href").trim()
            val title = link.text().trim().replace(Regex("\\s+"), " ")
            if (rawHref.isNotBlank() && title.isNotBlank()) {
                val targetPath = resolve(navBase, rawHref)
                val fragment = rawHref.substringAfter('#', "").takeIf { it.isNotBlank() }?.let(::percentDecode)
                result += TocEntry(title, targetPath, fragment)
            }
        }
        return result
    }

    private fun parseEpub2Ncx(zip: ZipFile, path: String, rawPath: String): List<TocEntry> {
        val entry = findZipEntry(zip, path, rawPath) ?: return emptyList()
        val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }
        val doc = Jsoup.parse(decodeMarkupBytes(bytes), "", Parser.xmlParser())
        val navMap = doc.getElementsByTag("navMap").firstOrNull() ?: return emptyList()
        val ncxBase = path.substringBeforeLast('/', "")
        val result = ArrayList<TocEntry>()

        fun walkNavPoints(parent: Element) {
            parent.children().forEach { child ->
                if (child.tagName().equals("navPoint", ignoreCase = true)) {
                    val label = child.children()
                        .firstOrNull { it.tagName().equals("navLabel", ignoreCase = true) }
                        ?.getElementsByTag("text")?.firstOrNull()?.text().orEmpty()
                        .trim().replace(Regex("\\s+"), " ")
                    val src = child.children()
                        .firstOrNull { it.tagName().equals("content", ignoreCase = true) }
                        ?.attr("src").orEmpty().trim()
                    if (label.isNotBlank() && src.isNotBlank()) {
                        val targetPath = resolve(ncxBase, src)
                        val fragment = src.substringAfter('#', "").takeIf { it.isNotBlank() }?.let(::percentDecode)
                        result += TocEntry(label, targetPath, fragment)
                    }
                    walkNavPoints(child)
                }
            }
        }

        walkNavPoints(navMap)
        return result
    }

    private fun buildEpubChapters(
        tocEntries: List<TocEntry>,
        spineOffsets: Map<String, Int>,
        fragmentOffsets: Map<Pair<String, String>, Int>,
        totalLength: Int
    ): List<ChapterInfo> {
        if (tocEntries.isEmpty() || totalLength <= 0) return emptyList()
        val mapped = tocEntries.mapNotNull { entry ->
            val offset = entry.fragment?.let { fragmentOffsets[entry.path to it] } ?: spineOffsets[entry.path]
            offset?.takeIf { it in 0 until totalLength }?.let { it to entry.title.take(80) }
        }
        if (mapped.isEmpty()) return emptyList()
        val sorted = mapped.sortedBy { it.first }.distinctBy { it.first }
        val starts = if (sorted.first().first > 0) listOf(0 to "开篇") + sorted else sorted
        return starts.mapIndexed { i, item ->
            ChapterInfo(item.second, item.first, starts.getOrNull(i + 1)?.first ?: totalLength)
        }
    }

    private fun extractBlockText(root: Element?, anchorIds: Set<String> = emptySet()): ExtractedText {
        if (root == null) return ExtractedText("", emptyMap())
        val sb = StringBuilder()
        val markerList = ArrayList<Pair<String, String>>(anchorIds.size)
        val recordedIds = HashSet<String>()
        val blockTags = setOf(
            "p", "div", "h1", "h2", "h3", "h4", "h5", "h6",
            "li", "blockquote", "pre", "tr", "section", "article", "header", "footer", "dt", "dd"
        )
        val skipTags = setOf("script", "style", "noscript", "svg", "template")

        fun ensureNewline() {
            if (sb.isNotEmpty() && sb.last() != '\n') {
                sb.append('\n')
            }
        }

        fun walk(node: Node, inPre: Boolean) {
            when (node) {
                is TextNode -> {
                    val raw = node.wholeText
                    if (inPre) {
                        sb.append(raw)
                    } else {
                        val collapsed = raw.replace(Regex("[\\s\\u00A0]+"), " ")
                        val atLineStart = sb.isEmpty() || sb.last() == '\n'
                        val toAppend = if (atLineStart) collapsed.trimStart() else collapsed
                        if (toAppend.isNotEmpty()) {
                            if (sb.isNotEmpty() && sb.last() == ' ' && toAppend.startsWith(' ')) {
                                sb.append(toAppend.substring(1))
                            } else {
                                sb.append(toAppend)
                            }
                        }
                    }
                }
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag in skipTags) return
                    val isBlock = tag in blockTags
                    if (isBlock) ensureNewline()
                    val id = node.id()
                    if (id.isNotEmpty() && id in anchorIds && recordedIds.add(id)) {
                        val token = "\uE000\uE001${markerList.size}\uE002\uE003"
                        markerList += id to token
                        sb.append(token)
                    }
                    if (tag == "br") {
                        sb.append('\n')
                        return
                    }
                    val childPre = inPre || tag == "pre"
                    node.childNodes().forEach { walk(it, childPre) }
                    if (isBlock) ensureNewline()
                }
            }
        }

        walk(root, false)
        if (markerList.isEmpty()) {
            val cleaned = sb.toString()
                .replace(Regex("[ \\t]+(?=\\n)"), "")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            return ExtractedText(cleaned, emptyMap())
        }

        val tokenToId = markerList.associate { it.second to it.first }
        val rawStr = sb.toString()
        val stripped = StringBuilder(rawStr.length)
        val rawAnchorPositions = HashMap<String, Int>()
        var i = 0
        while (i < rawStr.length) {
            if (rawStr[i] == '\uE000' && i + 1 < rawStr.length && rawStr[i + 1] == '\uE001') {
                val endMarker = rawStr.indexOf("\uE002\uE003", i + 2)
                if (endMarker >= 0) {
                    val token = rawStr.substring(i, endMarker + 2)
                    val id = tokenToId[token]
                    if (id != null) {
                        rawAnchorPositions[id] = stripped.length
                        i = endMarker + 2
                        continue
                    }
                }
            }
            stripped.append(rawStr[i])
            i++
        }

        var leadingTrim = 0
        while (leadingTrim < stripped.length && stripped[leadingTrim].isWhitespace()) leadingTrim++
        var trailingTrim = stripped.length
        while (trailingTrim > leadingTrim && stripped[trailingTrim - 1].isWhitespace()) trailingTrim--

        val finalStr = stripped.substring(leadingTrim, trailingTrim)
            .replace(Regex("[ \\t]+(?=\\n)"), "")
            .replace(Regex("\\n{3,}"), "\n\n")
        val finalAnchors = rawAnchorPositions.mapValues { (_, pos) ->
            (pos - leadingTrim).coerceIn(0, finalStr.length)
        }
        return ExtractedText(finalStr, finalAnchors)
    }

    private fun decodeMarkupBytes(bytes: ByteArray): String {
        val bomCharset = when {
            bytes.startsWith(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) -> StandardCharsets.UTF_8 to 3
            bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xFE.toByte())) -> Charsets.UTF_16LE to 2
            bytes.startsWith(byteArrayOf(0xFE.toByte(), 0xFF.toByte())) -> Charsets.UTF_16BE to 2
            else -> null
        }
        if (bomCharset != null) {
            val (charset, skip) = bomCharset
            return charset.decode(ByteBuffer.wrap(bytes, skip, bytes.size - skip)).toString()
        }
        val declared = detectDeclaredCharset(bytes)
        if (declared != null) {
            return runCatching { declared.decode(ByteBuffer.wrap(bytes)).toString() }
                .getOrElse { decode(bytes) }
        }
        return decode(bytes)
    }

    private fun detectDeclaredCharset(bytes: ByteArray): Charset? {
        val headLen = minOf(bytes.size, 2048)
        val asciiHead = String(bytes, 0, headLen, StandardCharsets.ISO_8859_1)
        val xmlMatch = Regex("""<\?xml[^>]*encoding\s*=\s*["']([A-Za-z0-9._-]+)["']""", RegexOption.IGNORE_CASE).find(asciiHead)
        val metaMatch = Regex("""<meta[^>]*charset\s*=\s*["']?\s*([A-Za-z0-9._-]+)""", RegexOption.IGNORE_CASE).find(asciiHead)
        val name = (xmlMatch ?: metaMatch)?.groupValues?.get(1)?.trim() ?: return null
        return runCatching { if (Charset.isSupported(name)) Charset.forName(name) else null }.getOrNull()
    }

    private fun readBounded(input: InputStream, limit: Long, message: String = "EPUB 条目超过安全上限"): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { message }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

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

    private fun parsePalm(bytes: ByteArray, format: String): ParsedBook =
        ByteArrayPalmSource(bytes).use { parsePalm(it, format) }

    private fun parsePalm(source: File, format: String): ParsedBook =
        FilePalmSource(source).use { parsePalm(it, format) }

    private fun parsePalm(source: PalmRandomSource, format: String): ParsedBook {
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
        val record0Len = minOf(record0End - headerStart, MAX_EPUB_METADATA_BYTES).toInt()
        val record0 = source.readRange(headerStart, record0Len)
        val rec0Buf = ByteBuffer.wrap(record0).order(ByteOrder.BIG_ENDIAN)

        val compression = rec0Buf.getShort(0).toInt() and 0xffff
        require(compression == 1 || compression == 2) { "不支持的 PalmDOC 压缩类型" }
        val textLength = rec0Buf.getInt(4).toLong() and 0xffff_ffffL
        require(textLength <= MAX_PALM_TEXT_BYTES) { "PalmDOC 正文超过安全上限" }
        val textRecords = rec0Buf.getShort(8).toInt() and 0xffff
        val encryption = rec0Buf.getShort(12).toInt() and 0xffff
        require(encryption == 0) { "DRM 加密的 PalmDOC 不受支持" }
        require(textRecords > 0 && textRecords <= recordCount - 1) { "PalmDOC 正文记录数无效" }

        val metadata = parseMobiMetadata(record0, palmDbName)

        val out = ByteArrayOutputStream(minOf(textLength, 512L * 1024).toInt())
        for (i in 1..textRecords) {
            val start = starts[i]
            val end = if (i + 1 < starts.size) starts[i + 1] else source.length
            require(start in 0..end && end <= source.length) { "PalmDOC 记录越界" }
            val recordLen = (end - start).toInt()
            val record = source.readRange(start, recordLen)
            val remaining = (textLength - out.size()).toInt()
            val expanded = if (compression == 2) expandPalm(record, remaining) else record
            require(expanded.size <= remaining) { "PalmDOC 正文超过声明长度" }
            out.write(expanded)
        }
        require(out.size().toLong() == textLength) { "PalmDOC 正文长度不完整" }

        val rawBytes = out.toByteArray()
        val decoded = if (metadata.charset != null) {
            runCatching { metadata.charset.decode(ByteBuffer.wrap(rawBytes)).toString() }.getOrElse { decode(rawBytes) }
        } else {
            decode(rawBytes)
        }
        val cleaned = cleanPalmHtml(decoded)
        return ParsedBook(metadata.title.take(100), metadata.author.take(100), format, cleaned, source.length)
    }

    private data class MobiMetadata(val title: String, val author: String, val charset: Charset?)

    private fun decodePalmDbName(raw: ByteArray): String {
        val zero = raw.indexOf(0)
        val slice = if (zero >= 0) raw.copyOfRange(0, zero) else raw
        return decode(slice).trim()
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
        val charset = when (encodingCode) {
            65001 -> StandardCharsets.UTF_8
            1252 -> runCatching { Charset.forName("windows-1252") }.getOrElse { StandardCharsets.ISO_8859_1 }
            else -> null
        }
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

    private fun cleanPalmHtml(raw: String): String {
        if ('<' !in raw && '&' !in raw) return raw
        val withoutScripts = raw
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), "")
        val withBreaks = withoutScripts
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(?:p|div|h[1-6]|li|tr|blockquote)>"), "\n")
            .replace(Regex("(?i)<(?:p|div|h[1-6]|li|tr|blockquote)(?:\\s[^>]*)?>"), "\n")
        val stripped = withBreaks.replace(Regex("<[^>]+>"), "")
        val unescaped = Parser.unescapeEntities(stripped, false)
        return unescaped
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("[ \\t]+(?=\\n)"), "")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()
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
        val clean = percentDecode(raw.substringBefore('#'))
        return normalizePath(base, clean)
    }

    private fun resolveRaw(base: String, raw: String): String {
        return normalizePath(base, raw.substringBefore('#'))
    }

    private fun normalizePath(base: String, clean: String): String {
        val parts = (if (base.isBlank()) clean else "$base/$clean").split('/')
        val out = ArrayDeque<String>()
        parts.forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (out.isNotEmpty()) out.removeLast() else error("EPUB 路径越界")
                else -> out.addLast(part)
            }
        }
        return out.joinToString("/")
    }

    private fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val out = ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val hi = value[i + 1].digitToIntOrNull(16)
                val lo = value[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val bytes = c.toString().toByteArray(StandardCharsets.UTF_8)
            out.write(bytes)
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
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

    private fun decode(source: File): String {
        val prefix = source.inputStream().use { input ->
            ByteArray(3).also { bytes ->
                var offset = 0
                while (offset < bytes.size) {
                    val count = input.read(bytes, offset, bytes.size - offset)
                    if (count < 0) break
                    offset += count
                }
            }
        }
        val signature = when {
            prefix.startsWith(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) -> StandardCharsets.UTF_8 to 3L
            prefix.startsWith(byteArrayOf(0xFF.toByte(), 0xFE.toByte())) -> Charsets.UTF_16LE to 2L
            prefix.startsWith(byteArrayOf(0xFE.toByte(), 0xFF.toByte())) -> Charsets.UTF_16BE to 2L
            else -> null
        }
        if (signature != null) return readText(source, signature.first, signature.second)
        return try {
            readText(source, StandardCharsets.UTF_8, 0L)
        } catch (_: CharacterCodingException) {
            readText(source, Charset.forName("GB18030"), 0L)
        }
    }

    private fun readText(source: File, charset: Charset, skipBytes: Long): String {
        val builder = StringBuilder(minOf(source.length(), 1024L * 1024).toInt())
        source.inputStream().buffered().use { input ->
            var skipped = 0L
            while (skipped < skipBytes) {
                val count = input.skip(skipBytes - skipped)
                if (count > 0) skipped += count else if (input.read() >= 0) skipped++ else break
            }
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            InputStreamReader(input, decoder).use { reader ->
                val buffer = CharArray(16 * 1024)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    require(builder.length.toLong() + count <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
                    builder.append(buffer, 0, count)
                }
            }
        }
        return builder.toString()
    }

    private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
