package com.watchreader

import com.watchreader.reading.ReaderTextProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTextProjectionTest {
    @Test fun cleanTypographyPreservesParagraphBreaksAsNewlines() {
        val projection = ReaderTextProjection.create("第一段\n\n\n第二段", cleanTypography = true)

        assertEquals("第一段\n\n第二段", projection.text)
    }

    @Test fun renderedOffsetsMapBackAcrossCollapsedWhitespace() {
        val projection = ReaderTextProjection.create("a \t b", cleanTypography = true)

        assertEquals("a b", projection.text)
        assertEquals(4, projection.sourceOffset(2))
        assertEquals(5, projection.sourceOffset(projection.text.length))
    }

    @Test fun renderedOffsetsMapPastCollapsedParagraphBreaks() {
        val projection = ReaderTextProjection.create("a\n\n\nb", cleanTypography = true)

        assertEquals(4, projection.sourceOffset(3))
    }

    @Test fun uncleanProjectionKeepsUtf16OffsetsAndClampsLineBoundaries() {
        val projection = ReaderTextProjection.create("海🌊风", cleanTypography = false)

        assertEquals("海🌊风", projection.text)
        assertEquals(2, projection.sourceOffset(2))
        assertEquals(4, projection.sourceOffset(Int.MAX_VALUE))
    }

    @Test fun sourceOffsetsMapToThePrecedingVisibleCharacterWhenWhitespaceWasCollapsed() {
        val projection = ReaderTextProjection.create("a \t b", cleanTypography = true)

        assertEquals(1, projection.renderedOffset(1))
        assertEquals(1, projection.renderedOffset(2))
        assertEquals(1, projection.renderedOffset(3))
        assertEquals(2, projection.renderedOffset(4))
    }

    @Test fun sourceOffsetsMapAcrossCollapsedParagraphsAndClampBothEnds() {
        val projection = ReaderTextProjection.create("a\n\n\nb", cleanTypography = true)

        assertEquals(2, projection.renderedOffset(3))
        assertEquals(3, projection.renderedOffset(4))
        assertEquals(0, projection.renderedOffset(-100))
        assertEquals(4, projection.renderedOffset(100))
    }

    @Test fun uncleanAndEmptyProjectionsKeepSourceCoordinates() {
        val unclean = ReaderTextProjection.create("海🌊风", cleanTypography = false)
        val empty = ReaderTextProjection.create("", cleanTypography = true)

        assertEquals(2, unclean.renderedOffset(2))
        assertEquals(4, unclean.renderedOffset(Int.MAX_VALUE))
        assertEquals(0, empty.renderedOffset(0))
        assertEquals(0, empty.renderedOffset(10))
    }

    @Test fun enhancedCleanNormalizesIndentCompressesBlankLinesAndKeepsBijectiveOffsets() {
        val source = "  \u3000第一段   内容\n   \n\u3000\n\t 第二段\n\n\n\u3000\u3000\u3000第三段🌊测试"
        val projection = ReaderTextProjection.create(source, cleanTypography = true, enhancedClean = true)

        assertEquals(
            "\u3000\u3000第一段 内容\n\n\u3000\u3000第二段\n\n\u3000\u3000第三段🌊测试",
            projection.text
        )

        // 验证所有下标不越界、单调非降及末尾精确对齐
        assertEquals(source.length, projection.sourceOffset(projection.text.length))
        assertEquals(projection.text.length, projection.renderedOffset(source.length))

        var prevSource = -1
        for (r in 0..projection.text.length) {
            val s = projection.sourceOffset(r)
            assertTrue("sourceOffset($r)=$s 越界或倒退", s in 0..source.length && s >= prevSource)
            prevSource = s
        }
        var prevRendered = -1
        for (s in 0..source.length) {
            val r = projection.renderedOffset(s)
            assertTrue("renderedOffset($s)=$r 越界或倒退", r in 0..projection.text.length && r >= prevRendered)
            prevRendered = r
        }

        // 校验可见正文字符与表情代理对双向精确还原
        val wordStartSource = source.indexOf("第三段")
        val wordStartRendered = projection.text.indexOf("第三段")
        assertEquals(wordStartRendered, projection.renderedOffset(wordStartSource))
        assertEquals(wordStartSource, projection.sourceOffset(wordStartRendered))

        val emojiSource = source.indexOf("🌊")
        val emojiRendered = projection.text.indexOf("🌊")
        assertEquals(emojiRendered, projection.renderedOffset(emojiSource))
        assertEquals(emojiSource, projection.sourceOffset(emojiRendered))

        // cleanTypography = false 时即使 enhancedClean = true 也保持原文不改
        val raw = ReaderTextProjection.create(source, cleanTypography = false, enhancedClean = true)
        assertEquals(source, raw.text)
        assertEquals(source.length, raw.sourceOffset(raw.text.length))
    }

    @Test fun enhancedCleanHandlesAllWhitespaceSourceWithoutBreakingEndOffset() {
        val source = "   \n\u3000\t  \n "
        val projection = ReaderTextProjection.create(source, cleanTypography = true, enhancedClean = true)

        assertEquals("", projection.text)
        assertEquals(source.length, projection.sourceOffset(0))
        assertEquals(0, projection.renderedOffset(0))
        assertEquals(0, projection.renderedOffset(source.length))
    }
}
