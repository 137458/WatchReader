package com.watchreader.text

import com.watchreader.core.ChapterInfo
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min

data class Checkpoint(val chars: Int, val bytes: Long)
data class DocumentIndex(val length: Int, val chapters: List<ChapterInfo>, val checkpoints: List<Checkpoint>) {
    fun chapterAt(offset: Int): ChapterInfo = chapters.lastOrNull { it.start <= offset } ?: chapters.first()
}

class TextDocument private constructor(val body: File, val index: DocumentIndex) : AutoCloseable {
    private val lock = Any()
    private val file = RandomAccessFile(body, "r")
    private var closed = false
    private val blockCache = object : LinkedHashMap<Int, String>(MAX_CACHED_BLOCKS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, String>?): Boolean = size > MAX_CACHED_BLOCKS
    }

    fun read(offset: Int, count: Int): String = synchronized(lock) {
        check(!closed) { "TextDocument 已关闭" }
        val start = offset.coerceIn(0, index.length)
        if (count <= 0 || start >= index.length) return ""
        val end = min(index.length, start + count)
        val firstBlock = start / BLOCK_CHARS
        val lastBlock = (end - 1) / BLOCK_CHARS
        if (firstBlock == lastBlock) {
            val block = loadBlockLocked(firstBlock)
            val blockStart = firstBlock * BLOCK_CHARS
            return block.substring(start - blockStart, end - blockStart)
        }
        val out = StringBuilder(end - start)
        for (blockIndex in firstBlock..lastBlock) {
            val block = loadBlockLocked(blockIndex)
            val blockStart = blockIndex * BLOCK_CHARS
            val sliceStart = max(0, start - blockStart)
            val sliceEnd = min(block.length, end - blockStart)
            if (sliceStart < sliceEnd) {
                out.append(block, sliceStart, sliceEnd)
            }
        }
        out.toString()
    }

    private fun loadBlockLocked(blockIndex: Int): String {
        blockCache[blockIndex]?.let { return it }
        val blockStart = blockIndex * BLOCK_CHARS
        val blockLen = min(BLOCK_CHARS, index.length - blockStart)
        val point = index.checkpoints.lastOrNull { it.chars <= blockStart } ?: Checkpoint(0, 0)
        file.seek(point.bytes)
        val input = object : java.io.InputStream() {
            override fun read(): Int = file.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = file.read(b, off, len)
        }
        val reader = java.io.InputStreamReader(input, StandardCharsets.UTF_8)
        var remaining = blockStart - point.chars
        val scratch = CharArray(2048)
        while (remaining > 0) {
            val n = reader.read(scratch, 0, min(remaining, scratch.size))
            if (n < 0) break
            remaining -= n
        }
        val out = StringBuilder(blockLen)
        var left = blockLen
        while (left > 0) {
            val n = reader.read(scratch, 0, min(left, scratch.size))
            if (n < 0) break
            out.append(scratch, 0, n)
            left -= n
        }
        val text = out.toString()
        blockCache[blockIndex] = text
        return text
    }

    fun excerptAround(offset: Int, radius: Int = 80): String {
        val start = max(0, offset - radius)
        return read(start, min(index.length - start, radius * 2))
    }

    /**
     * 从指定 UTF-16 偏移处抽取首行干净非空文本（跳过纯空白行，压缩连续空格，截断至 [maxChars]）。
     */
    fun snippetAt(offset: Int, maxChars: Int = 36): String {
        if (index.length <= 0 || maxChars <= 0) return ""
        var cursor = offset.coerceIn(0, index.length)
        if (cursor >= index.length) return ""

        // 避免从代理对中间起步产生孤立低代理字符
        if (cursor > 0) {
            val boundary = read(cursor - 1, 2)
            if (boundary.length == 2 && boundary[0].isHighSurrogate() && boundary[1].isLowSurrogate()) {
                cursor++
            }
        }

        val out = StringBuilder(maxChars)
        var startedLine = false
        var pendingSpace = false
        val stepSize = maxOf(256, maxChars * 4)

        while (cursor < index.length) {
            val chunk = read(cursor, stepSize)
            if (chunk.isEmpty()) break
            for (ch in chunk) {
                if (ch == '\n' || ch == '\r') {
                    if (startedLine) return trimSafeSurrogate(out, maxChars)
                    continue
                }
                if (ch.isWhitespace()) {
                    if (startedLine) pendingSpace = true
                    continue
                }
                if (!startedLine) {
                    startedLine = true
                } else if (pendingSpace && out.isNotEmpty()) {
                    out.append(' ')
                    if (out.length >= maxChars) return trimSafeSurrogate(out, maxChars)
                }
                pendingSpace = false
                if (ch.isHighSurrogate() && out.length + 2 > maxChars) {
                    return trimSafeSurrogate(out, maxChars)
                }
                out.append(ch)
                if (out.length >= maxChars && !ch.isHighSurrogate()) {
                    return trimSafeSurrogate(out, maxChars)
                }
            }
            cursor += chunk.length
        }
        return if (startedLine) trimSafeSurrogate(out, maxChars) else ""
    }

    private fun trimSafeSurrogate(out: StringBuilder, maxChars: Int): String {
        var len = min(out.length, maxChars)
        while (len > 0 && out[len - 1].isWhitespace()) len--
        if (len > 0 && out[len - 1].isHighSurrogate()) {
            len--
        }
        return out.substring(0, len).trim()
    }

    fun search(query: String, limit: Int = 100, shouldStop: () -> Boolean = { false }): List<Pair<Int, String>> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val result = ArrayList<Pair<Int, String>>()
        val chunkSize = 8192
        var cursor = 0
        var carry = ""
        while (cursor < index.length && result.size < limit) {
            if (shouldStop()) return result
            val chunk = carry + read(cursor, chunkSize)
            val base = cursor - carry.length
            var at = 0
            while (result.size < limit) {
                if (shouldStop()) return result
                val hit = chunk.indexOf(needle, at, ignoreCase = true)
                if (hit < 0) break
                val absolute = base + hit
                result += absolute to excerptAround(absolute, 52).replace('\n', ' ')
                at = hit + max(1, needle.length)
            }
            carry = if (chunk.length >= needle.length) chunk.takeLast(needle.length - 1) else chunk
            cursor += chunkSize
        }
        return result
    }

    override fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            blockCache.clear()
            file.close()
        }
    }

    companion object {
        private const val BLOCK_CHARS = 4096
        private const val MAX_CACHED_BLOCKS = 16

        fun load(root: File): TextDocument {
            val body = File(root, "body.txt")
            val indexFile = File(root, "index.json")
            require(body.isFile && indexFile.isFile) { "书籍索引不完整" }
            return TextDocument(body, IndexCodec.decode(indexFile.readText()))
        }
    }
}

object IndexCodec {
    fun encode(index: DocumentIndex): String {
        val result = StringBuilder().append(index.length).append('\n').append("[chapters]\n")
        index.chapters.forEach { result.append(it.start).append('\t').append(it.end).append('\t').append(it.title.replace('\t', ' ')).append('\n') }
        result.append("[checkpoints]\n")
        index.checkpoints.forEach { result.append(it.chars).append('\t').append(it.bytes).append('\n') }
        return result.toString()
    }

    fun decode(value: String): DocumentIndex {
        val lines = value.split('\n')
        val length = lines.firstOrNull()?.toIntOrNull() ?: error("索引长度无效")
        val section = lines.indexOf("[chapters]")
        val pointSection = lines.indexOf("[checkpoints]")
        require(section >= 0 && pointSection > section)
        val chapters = lines.subList(section + 1, pointSection).filter { it.isNotBlank() }.map {
            val p = it.split('\t', limit = 3)
            ChapterInfo(p[2], p[0].toInt(), p[1].toInt())
        }
        val points = lines.drop(pointSection + 1).filter { it.isNotBlank() }.map {
            val p = it.split('\t')
            Checkpoint(p[0].toInt(), p[1].toLong())
        }
        require(chapters.isNotEmpty() && points.isNotEmpty())
        return DocumentIndex(length, chapters, points)
    }
}
