package com.watchreader

import com.watchreader.reading.ReaderParagraphs
import com.watchreader.reading.ReaderTextProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderParagraphsTest {
    @Test
    fun splitsMultipleParagraphsAndMapsSourceOffsetsAccurately() {
        val raw = "第一段文字内容。\n\n第二段稍微长一些的文字。\n第三段结尾。"
        val projection = ReaderTextProjection.create(raw, cleanTypography = false, enhancedClean = false)
        val paragraphs = ReaderParagraphs.split(windowStart = 100, projection = projection)

        assertEquals(3, paragraphs.size)
        assertEquals("第一段文字内容。", paragraphs[0].text)
        assertEquals("第二段稍微长一些的文字。", paragraphs[1].text)
        assertEquals("第三段结尾。", paragraphs[2].text)

        assertEquals(100, paragraphs[0].sourceStart)
        assertTrue(paragraphs[1].sourceStart > paragraphs[0].sourceStart)
        assertTrue(paragraphs[2].sourceStart > paragraphs[1].sourceStart)

        assertEquals(0, ReaderParagraphs.findIndexForSourceOffset(paragraphs, 100))
        assertEquals(1, ReaderParagraphs.findIndexForSourceOffset(paragraphs, paragraphs[1].sourceStart + 2))
        assertEquals(2, ReaderParagraphs.findIndexForSourceOffset(paragraphs, paragraphs[2].sourceStart + 1))
    }

    @Test
    fun splitsVeryLongSingleParagraphIntoBoundedChunksForSmoothLazyScrolling() {
        val sentence = "清风徐来，水波不兴。举酒属客，诵明月之诗，歌窈窕之章。"
        val longRaw = buildString { repeat(30) { append(sentence) } }
        val projection = ReaderTextProjection.create(longRaw, cleanTypography = false, enhancedClean = false)
        val paragraphs = ReaderParagraphs.split(windowStart = 0, projection = projection)

        assertTrue("expected long paragraph to split into multiple chunks, got ${paragraphs.size}", paragraphs.size >= 3)
        assertTrue(paragraphs.all { it.text.length <= ReaderParagraphs.SOFT_MAX_CHUNK_CHARS + 40 })
        assertEquals(longRaw, paragraphs.joinToString("") { it.text })
    }

    @Test
    fun estimatesOffsetWithinPartiallyScrolledParagraph() {
        val raw = "0123456789\nABCDEFGHIJ"
        val projection = ReaderTextProjection.create(raw, cleanTypography = false, enhancedClean = false)
        val paragraphs = ReaderParagraphs.split(windowStart = 50, projection = projection)

        val midOffset = ReaderParagraphs.estimateSourceOffset(
            paragraphs = paragraphs,
            firstVisibleIndex = 0,
            firstVisibleScrollOffsetPx = 50,
            firstVisibleItemHeightPx = 100
        )
        assertTrue("expected offset near middle of first paragraph, got $midOffset", midOffset in 53..57)
    }
}
