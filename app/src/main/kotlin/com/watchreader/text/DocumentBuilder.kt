package com.watchreader.text

import com.watchreader.core.ChapterInfo
import java.io.File
import java.nio.charset.StandardCharsets

object DocumentBuilder {
    private const val SEGMENT_THRESHOLD = 16_000
    private val heading = Regex(
        """^[ \t]*(?:(?:第[一二三四五六七八九十百千万零两0-9]+[章节回卷篇部集幕][^\n]{0,90})|(?:卷[一二三四五六七八九十百千万零两0-9]+[^\n]{0,90})|(?:(?:序章|序言|楔子|番外|后记|尾声|引子|前言|终章)(?:[ \t:：\-\u2014][^\n]{0,80})?[ \t]*$)|(?:(?:chapter|part|book|section)\s+[0-9ivxlcdm]+[^\n]{0,90})|(?:(?:prologue|epilogue)(?:\s*[:\-\u2014][^\n]{0,80})?[ \t]*$))""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    fun write(text: String, root: File, chapters: List<ChapterInfo> = emptyList()): DocumentIndex {
        val normalized = normalize(text)
        require(normalized.isNotBlank()) { "正文为空" }
        root.mkdirs()
        File(root, "body.txt").outputStream().buffered().use { it.write(normalized.toByteArray(StandardCharsets.UTF_8)) }
        val resolvedChapters = normalizeExplicitChapters(chapters, normalized) ?: headings(normalized)
        val index = DocumentIndex(normalized.length, resolvedChapters, checkpoints(normalized))
        File(root, "index.json").writeText(IndexCodec.encode(index))
        return index
    }

    fun normalize(value: String): String = value.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        .replace("\u0000", "").replace(Regex("[ \\t]+(?=\\n)"), "").trim()

    private fun normalizeExplicitChapters(chapters: List<ChapterInfo>, text: String): List<ChapterInfo>? {
        val totalLength = text.length
        if (chapters.isEmpty() || totalLength <= 0) return null
        val cleaned = chapters
            .mapNotNull { ch ->
                val title = ch.title.trim().replace(Regex("\\s+"), " ").take(80)
                if (title.isBlank() || ch.start !in 0 until totalLength) {
                    null
                } else {
                    val safeStart = alignSurrogateBoundary(text, ch.start)
                    safeStart to title
                }
            }
            .sortedBy { it.first }
            .distinctBy { it.first }
        if (cleaned.isEmpty()) return null
        val starts = if (cleaned.first().first > 0) listOf(0 to "开篇") + cleaned else cleaned
        return expandOversizedChapters(starts, text, hasRecognizedHeadings = true)
    }

    private fun alignSurrogateBoundary(text: String, offset: Int): Int {
        if (offset in 1 until text.length && text[offset].isLowSurrogate() && text[offset - 1].isHighSurrogate()) {
            return offset - 1
        }
        return offset
    }

    private fun headings(text: String): List<ChapterInfo> {
        val found = heading.findAll(text).map { it.range.first to it.value.trim().replace(Regex("\\s+"), " ") }.distinctBy { it.first }.toList()
        val initial = if (found.isEmpty() || found.first().first > 0) listOf(0 to "开篇") + found else found
        return expandOversizedChapters(initial, text, hasRecognizedHeadings = found.isNotEmpty())
    }

    private fun expandOversizedChapters(
        initial: List<Pair<Int, String>>,
        text: String,
        hasRecognizedHeadings: Boolean
    ): List<ChapterInfo> {
        val expanded = ArrayList<Pair<Int, String>>(initial.size)
        for (i in initial.indices) {
            val (start, title) = initial[i]
            val end = initial.getOrNull(i + 1)?.first ?: text.length
            if (start >= end) continue
            expanded += start to title
            if (end - start <= SEGMENT_THRESHOLD) continue

            var cursor = start
            var partIndex = 2
            while (end - cursor > SEGMENT_THRESHOLD) {
                val cut = alignSurrogateBoundary(text, findSegmentBreak(text, cursor, end))
                if (cut <= cursor || cut >= end) break
                val segTitle = if (!hasRecognizedHeadings && start == 0) {
                    "第 $partIndex 节"
                } else {
                    "${title.take(68)} (续 $partIndex)"
                }
                expanded += cut to segTitle
                cursor = cut
                partIndex++
            }
        }
        if (expanded.isEmpty()) return listOf(ChapterInfo("开篇", 0, text.length))
        return expanded.mapIndexed { i, item ->
            ChapterInfo(item.second.take(80), item.first, expanded.getOrNull(i + 1)?.first ?: text.length)
        }
    }

    private fun findSegmentBreak(text: String, start: Int, limit: Int): Int {
        val target = minOf(limit, start + SEGMENT_THRESHOLD)
        val searchFrom = maxOf(start + 1, start + SEGMENT_THRESHOLD / 2)
        val searchTo = minOf(limit - 1, target + 2000)
        var best = -1
        var bestDist = Int.MAX_VALUE
        for (pos in searchFrom until searchTo) {
            if (text[pos] == '\n') {
                val next = pos + 1
                if (next < limit) {
                    val dist = kotlin.math.abs(next - target)
                    if (dist < bestDist) {
                        bestDist = dist
                        best = next
                    }
                }
            }
        }
        return if (best > start) best else target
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
