package com.watchreader.reading

object ReaderWindow {
    const val CAPACITY = 12000

    fun startFor(offset: Int, documentLength: Int): Int {
        val length = documentLength.coerceAtLeast(0)
        val anchor = offset.coerceIn(0, length)
        val lastStart = (length - CAPACITY).coerceAtLeast(0)
        return (anchor - CAPACITY / 2).coerceIn(0, lastStart)
    }

    fun coversDocumentEnd(
        windowStart: Int,
        projectionSourceEndOffset: Int,
        documentLength: Int
    ): Boolean {
        val length = documentLength.coerceAtLeast(0)
        return length > 0 && windowStart + projectionSourceEndOffset >= length
    }

    fun resolveScrollOffset(
        windowStart: Int,
        lineStartSourceOffset: Int,
        scrollY: Int,
        maxScroll: Int,
        windowCoversEnd: Boolean,
        documentLength: Int,
        currentOffset: Int = 0
    ): Int {
        val length = documentLength.coerceAtLeast(0)
        if (length == 0) return 0
        if (maxScroll > 0 && scrollY >= maxScroll && windowCoversEnd) {
            return length
        }
        if (maxScroll == 0 && windowCoversEnd && currentOffset >= length) {
            return length
        }
        return (windowStart + lineStartSourceOffset).coerceIn(0, length)
    }
}
