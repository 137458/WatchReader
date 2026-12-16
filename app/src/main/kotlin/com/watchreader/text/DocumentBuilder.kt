package com.watchreader.text

import com.watchreader.core.ChapterInfo
import java.io.File
import java.nio.charset.StandardCharsets

object DocumentBuilder {
    private val heading = Regex("""(?m)^[ \t]*(?:(?:第[一二三四五六七八九十百千万0-9]+[章节回卷篇部])|(?:序章|序言|楔子|番外|后记|尾声|引子)|(?:chapter\s+[0-9ivxlcdm]+))[^\n]{0,90}""", RegexOption.IGNORE_CASE)

    fun write(text: String, root: File): DocumentIndex {
        val normalized = normalize(text)
        require(normalized.isNotBlank()) { "正文为空" }
        root.mkdirs()
        File(root, "body.txt").outputStream().buffered().use { it.write(normalized.toByteArray(StandardCharsets.UTF_8)) }
        val index = DocumentIndex(normalized.length, headings(normalized), checkpoints(normalized))
        File(root, "index.json").writeText(IndexCodec.encode(index))
        return index
    }

    fun normalize(value: String): String = value.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        .replace("\u0000", "").replace(Regex("[ \\t]+(?=\\n)"), "").trim()

    private fun headings(text: String): List<ChapterInfo> {
        val found = heading.findAll(text).map { it.range.first to it.value.trim().replace(Regex("\\s+"), " ") }.distinctBy { it.first }.toList()
        val starts = if (found.isEmpty() || found.first().first > 0) listOf(0 to "开篇") + found else found
        return starts.mapIndexed { i, item -> ChapterInfo(item.second.take(80), item.first, starts.getOrNull(i + 1)?.first ?: text.length) }
    }

    private fun checkpoints(text: String): List<Checkpoint> {
        val out = ArrayList<Checkpoint>()
        var chars = 0
        var bytes = 0L
        var next = 0
        while (chars < text.length) {
            val c = text[chars]
            if (chars >= next) { out += Checkpoint(chars, bytes); next += 4096 }
            if (c.isHighSurrogate() && chars + 1 < text.length && text[chars + 1].isLowSurrogate()) {
                bytes += text.substring(chars, chars + 2).toByteArray(StandardCharsets.UTF_8).size
                chars += 2
            } else {
                bytes += c.toString().toByteArray(StandardCharsets.UTF_8).size
                chars++
            }
        }
        if (out.isEmpty() || out.last().chars != text.length) out += Checkpoint(text.length, bytes)
        return out
    }
}
