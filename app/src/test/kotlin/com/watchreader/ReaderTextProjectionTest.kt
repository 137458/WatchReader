package com.watchreader

import com.watchreader.reading.ReaderTextProjection
import org.junit.Assert.assertEquals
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
}
