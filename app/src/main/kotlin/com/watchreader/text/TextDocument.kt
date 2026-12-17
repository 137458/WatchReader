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

    fun read(offset: Int, count: Int): String = synchronized(lock) {
        val start = offset.coerceIn(0, index.length)
        if (count <= 0 || start >= index.length) return ""
        val point = index.checkpoints.lastOrNull { it.chars <= start } ?: Checkpoint(0, 0)
        RandomAccessFile(body, "r").use { file ->
            file.seek(point.bytes)
            val input = object : java.io.InputStream() {
                override fun read(): Int = file.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int = file.read(b, off, len)
            }
            java.io.InputStreamReader(input, StandardCharsets.UTF_8).use { reader ->
                var remaining = start - point.chars
                val scratch = CharArray(2048)
                while (remaining > 0) {
                    val n = reader.read(scratch, 0, min(remaining, scratch.size))
                    if (n < 0) break
                    remaining -= n
                }
                val out = StringBuilder(min(count, 8192))
                var left = count
                while (left > 0) {
                    val n = reader.read(scratch, 0, min(left, scratch.size))
                    if (n < 0) break
                    out.append(scratch, 0, n)
                    left -= n
                }
                out.toString()
            }
        }
    }

    fun excerptAround(offset: Int, radius: Int = 80): String {
        val start = max(0, offset - radius)
        return read(start, min(index.length - start, radius * 2))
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

    override fun close() = Unit

    companion object {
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
