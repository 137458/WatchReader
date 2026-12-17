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
}
