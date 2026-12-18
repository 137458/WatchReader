package com.watchreader.reading

import com.watchreader.core.ChapterInfo
import com.watchreader.text.DocumentIndex
import kotlin.math.roundToInt

/**
 * 全书进度寻道预览快照。
 */
data class SeekPreview(
    val offset: Int,
    val fraction: Float,
    val percent: Int,
    val chapter: ChapterInfo,
    val chapterTitle: String,
    val chapterIndex: Int,
    val totalChapters: Int
)

/**
 * 全书百分比 <-> UTF-16 偏移 <-> 当前所属章节名预览的纯逻辑映射与快速寻道器。
 */
object SeekPlanner {
    private val FALLBACK_CHAPTER = ChapterInfo("正文", 0, 0)

    fun offsetToFraction(offset: Int, documentLength: Int): Float {
        if (documentLength <= 0) return 0f
        return (offset.coerceIn(0, documentLength).toFloat() / documentLength).coerceIn(0f, 1f)
    }

    fun offsetToPercent(offset: Int, documentLength: Int): Int = when {
        documentLength <= 0 || offset <= 0 -> 0
        offset >= documentLength -> 100
        else -> (offsetToFraction(offset, documentLength) * 100f).roundToInt().coerceIn(0, 99)
    }

    fun fractionToOffset(fraction: Float, documentLength: Int): Int {
        if (documentLength <= 0 || fraction.isNaN()) return 0
        val clamped = fraction.coerceIn(0f, 1f)
        return (clamped * documentLength.toDouble()).roundToInt().coerceIn(0, documentLength)
    }

    fun percentToOffset(percent: Int, documentLength: Int): Int = when {
        documentLength <= 0 || percent <= 0 -> 0
        percent >= 100 -> documentLength
        else -> fractionToOffset(percent / 100f, documentLength)
    }

    /**
     * 基于有序 `DocumentIndex.chapters` 进行 O(log N) 二分寻道，定位偏移所属章节索引。
     */
    fun chapterIndexAt(index: DocumentIndex, offset: Int): Int {
        val chapters = index.chapters
        if (chapters.isEmpty()) return 0
        val safeOffset = offset.coerceIn(0, index.length.coerceAtLeast(0))
        var low = 0
        var high = chapters.lastIndex
        var best = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (chapters[mid].start <= safeOffset) {
                best = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }

    fun chapterAt(index: DocumentIndex, offset: Int): ChapterInfo {
        if (index.chapters.isEmpty()) return FALLBACK_CHAPTER.copy(end = index.length.coerceAtLeast(0))
        return index.chapters[chapterIndexAt(index, offset)]
    }

    fun chapterProgress(chapter: ChapterInfo, offset: Int): Float {
        val len = chapter.length
        if (len <= 0) return 0f
        return ((offset - chapter.safeStart).toFloat() / len).coerceIn(0f, 1f)
    }

    fun previewAtOffset(index: DocumentIndex, offset: Int): SeekPreview {
        val safeLength = index.length.coerceAtLeast(0)
        val safeOffset = offset.coerceIn(0, safeLength)
        val chapters = index.chapters
        val chapterIdx = if (chapters.isEmpty()) 0 else chapterIndexAt(index, safeOffset)
        val chapter = chapters.getOrNull(chapterIdx) ?: FALLBACK_CHAPTER.copy(end = safeLength)
        return SeekPreview(
            offset = safeOffset,
            fraction = offsetToFraction(safeOffset, safeLength),
            percent = offsetToPercent(safeOffset, safeLength),
            chapter = chapter,
            chapterTitle = chapter.title,
            chapterIndex = chapterIdx,
            totalChapters = chapters.size
        )
    }

    fun previewAtFraction(index: DocumentIndex, fraction: Float): SeekPreview =
        previewAtOffset(index, fractionToOffset(fraction, index.length))

    fun previewAtPercent(index: DocumentIndex, percent: Int): SeekPreview =
        previewAtOffset(index, percentToOffset(percent, index.length))

    fun previewChapter(index: DocumentIndex, chapterIndex: Int): SeekPreview {
        val chapters = index.chapters
        if (chapters.isEmpty()) return previewAtOffset(index, 0)
        val safeIdx = chapterIndex.coerceIn(0, chapters.lastIndex)
        return previewAtOffset(index, chapters[safeIdx].safeStart)
    }

    fun stepByPercent(index: DocumentIndex, currentOffset: Int, deltaPercent: Int): SeekPreview {
        val currentPercent = offsetToPercent(currentOffset, index.length)
        val targetPercent = (currentPercent + deltaPercent).coerceIn(0, 100)
        return previewAtPercent(index, targetPercent)
    }
}
