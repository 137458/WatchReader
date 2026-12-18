package com.watchreader.text

import com.watchreader.core.ChapterInfo
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.io.path.createTempFile

/**
 * EPUB 2/3 解析器：解析 container.xml、OPF manifest/spine、nav.xhtml 与 toc.ncx，并精确映射锚点偏移。
 */
internal object EpubParser {
    private const val MAX_EPUB_ENTRY_BYTES = 32L * 1024 * 1024
    private const val MAX_EPUB_SPINE_BYTES = 128L * 1024 * 1024
    private const val MAX_EPUB_METADATA_BYTES = 1024L * 1024

    private data class TocEntry(val title: String, val path: String, val fragment: String?)
    private data class ManifestItem(
        val id: String,
        val path: String,
        val rawPath: String,
        val mediaType: String,
        val properties: Set<String>
    )

    fun parse(bytes: ByteArray): ParsedBook {
        val temp = createTempFile("watchreader-", ".epub").toFile()
        temp.writeBytes(bytes)
        try {
            return parse(temp)
        } finally {
            temp.delete()
        }
    }

    fun parse(source: File): ParsedBook {
        ZipFile(source).use { zip ->
            val containerEntry = zip.getEntry("META-INF/container.xml") ?: error("EPUB 缺少 container.xml")
            val containerBytes = zip.getInputStream(containerEntry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }
            val containerDoc = Jsoup.parse(CharsetDecoder.decodeMarkupBytes(containerBytes), "", Parser.xmlParser())
            val rootRaw = containerDoc.getElementsByTag("rootfile").firstOrNull()?.attr("full-path")
                ?.takeIf(String::isNotBlank) ?: error("EPUB 缺少 OPF")
            val root = percentDecode(rootRaw)
            val opfEntry = findZipEntry(zip, root, rootRaw) ?: error("EPUB OPF 不存在")
            val opfBytes = zip.getInputStream(opfEntry).use { readBounded(it, MAX_EPUB_METADATA_BYTES) }
            val opfDoc = Jsoup.parse(CharsetDecoder.decodeMarkupBytes(opfBytes), "", Parser.xmlParser())
            val base = root.substringBeforeLast('/', "")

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

            val tocEntries = parseToc(zip, navItem?.let { it.path to it.rawPath }, ncxItem?.let { it.path to it.rawPath })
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

                val doc = Jsoup.parse(CharsetDecoder.decodeMarkupBytes(rawBytes), "")
                doc.select("script,style,noscript,svg,template").remove()
                val spineStartOffset = builder.length
                spineOffsets.putIfAbsent(item.path, spineStartOffset)

                val needed = neededFragmentsByPath[item.path].orEmpty()
                val extracted = MarkupFb2Parser.extractBlockText(doc.body(), needed)
                require(builder.length + extracted.text.length + 2 <= FormatParser.MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
                extracted.anchorOffsets.forEach { (frag, relOffset) ->
                    fragmentOffsets.putIfAbsent(item.path to frag, spineStartOffset + relOffset)
                }
                if (extracted.text.isNotEmpty()) {
                    builder.append(extracted.text).append("\n\n")
                }
            }

            val finalText = builder.toString().trimEnd()
            val chapters = buildChapters(tocEntries, spineOffsets, fragmentOffsets, finalText.length)
            return ParsedBook(title.take(100), author.take(100), "EPUB", finalText, source.length(), chapters)
        }
    }

    private fun findZipEntry(zip: ZipFile, path: String, rawPath: String? = null): ZipEntry? =
        zip.getEntry(path) ?: rawPath?.takeIf { it != path }?.let { zip.getEntry(it) }

    private fun parseToc(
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
        val doc = Jsoup.parse(CharsetDecoder.decodeMarkupBytes(bytes), "")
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
        val doc = Jsoup.parse(CharsetDecoder.decodeMarkupBytes(bytes), "", Parser.xmlParser())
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

    private fun buildChapters(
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

    private fun resolve(base: String, raw: String): String {
        val clean = percentDecode(raw.substringBefore('#'))
        return normalizePath(base, clean)
    }

    private fun resolveRaw(base: String, raw: String): String =
        normalizePath(base, raw.substringBefore('#'))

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
            out.write(c.toString().toByteArray(StandardCharsets.UTF_8))
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }
}
