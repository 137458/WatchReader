package com.watchreader.reading

import com.watchreader.core.ChapterInfo
import com.watchreader.text.Checkpoint
import com.watchreader.text.DocumentIndex
import org.junit.Assert.*
import org.junit.Test

class SeekPlannerTest {
    private val sampleIndex = DocumentIndex(
        length = 10_000,
        chapters = listOf(
            ChapterInfo("序章", 0, 1_500),
            ChapterInfo("第一章 海风", 1_500, 5_500),
            ChapterInfo("第二章 灯塔", 5_500, 10_000)
        ),
        checkpoints = listOf(Checkpoint(0, 0L))
    )

    @Test fun convertsBetweenOffsetPercentAndFractionConsistentlyWithBookPercent() {
        assertEquals(0, SeekPlanner.offsetToPercent(0, 10_000))
        assertEquals(50, SeekPlanner.offsetToPercent(5_000, 10_000))
        assertEquals(99, SeekPlanner.offsetToPercent(9_999, 10_000))
        assertEquals(100, SeekPlanner.offsetToPercent(10_000, 10_000))

        assertEquals(0, SeekPlanner.percentToOffset(0, 10_000))
        assertEquals(5_000, SeekPlanner.percentToOffset(50, 10_000))
        assertEquals(10_000, SeekPlanner.percentToOffset(100, 10_000))
        assertEquals(0, SeekPlanner.fractionToOffset(Float.NaN, 10_000))
        assertEquals(0, SeekPlanner.percentToOffset(50, 0))
    }

    @Test fun previewsChapterTitleAndProgressByOffsetAndPercent() {
        val mid = SeekPlanner.previewAtPercent(sampleIndex, 60)
        assertEquals(6_000, mid.offset)
        assertEquals(60, mid.percent)
        assertEquals(0.6f, mid.fraction, 0.0001f)
        assertEquals("第二章 灯塔", mid.chapterTitle)
        assertEquals(2, mid.chapterIndex)
        assertEquals(3, mid.totalChapters)

        val ch1 = SeekPlanner.previewChapter(sampleIndex, 1)
        assertEquals(1_500, ch1.offset)
        assertEquals(15, ch1.percent)
        assertEquals("第一章 海风", ch1.chapterTitle)

        val chProgress = SeekPlanner.chapterProgress(sampleIndex.chapters[1], 3_500)
        assertEquals(0.5f, chProgress, 0.0001f)
    }

    @Test fun locatesChapterViaBinarySearchAcrossLargeChapterList() {
        val count = 4000
        val chapters = (0 until count).map { i ->
            ChapterInfo("第${i + 1}章", i * 100, (i + 1) * 100)
        }
        val hugeIndex = DocumentIndex(count * 100, chapters, listOf(Checkpoint(0, 0L)))

        assertEquals(0, SeekPlanner.chapterIndexAt(hugeIndex, 0))
        assertEquals(2345, SeekPlanner.chapterIndexAt(hugeIndex, 234_567))
        assertEquals(count - 1, SeekPlanner.chapterIndexAt(hugeIndex, count * 100))
    }

    @Test fun stepsByPercentAndEnsuresProgressWithinBounds() {
        val forward = SeekPlanner.stepByPercent(sampleIndex, currentOffset = 1_500, deltaPercent = 10)
        assertEquals(2_500, forward.offset)
        assertEquals(25, forward.percent)
        assertEquals("第一章 海风", forward.chapterTitle)

        val clampedEnd = SeekPlanner.stepByPercent(sampleIndex, currentOffset = 9_500, deltaPercent = 20)
        assertEquals(10_000, clampedEnd.offset)
        assertEquals(100, clampedEnd.percent)
    }
}
