package com.watchreader.reading

enum class WindowShiftDirection { NONE, BACKWARD, FORWARD }

data class WindowShiftDecision(
    val shouldShift: Boolean,
    val direction: WindowShiftDirection,
    val nextWindowStart: Int,
    val anchorOffset: Int
)

object ReaderWindow {
    const val CAPACITY = 12000
    const val DEFAULT_EDGE_BUFFER = 1500
    const val DEFAULT_OVERLAP = CAPACITY / 2

    fun shouldPreloadOrShift(
        windowStart: Int,
        projectionSourceEndOffset: Int,
        currentOffset: Int,
        documentLength: Int,
        edgeBuffer: Int = DEFAULT_EDGE_BUFFER
    ): Boolean = detectShiftDirection(
        windowStart = windowStart,
        projectionSourceEndOffset = projectionSourceEndOffset,
        currentOffset = currentOffset,
        documentLength = documentLength,
        edgeBuffer = edgeBuffer
    ) != WindowShiftDirection.NONE

    fun detectShiftDirection(
        windowStart: Int,
        projectionSourceEndOffset: Int,
        currentOffset: Int,
        documentLength: Int,
        edgeBuffer: Int = DEFAULT_EDGE_BUFFER
    ): WindowShiftDirection {
        val length = documentLength.coerceAtLeast(0)
        if (length <= CAPACITY) return WindowShiftDirection.NONE

        val safeStart = windowStart.coerceIn(0, length)
        val safeWindowEnd = (safeStart + projectionSourceEndOffset.coerceAtLeast(0)).coerceAtMost(length)
        if (safeWindowEnd <= safeStart) return WindowShiftDirection.NONE

        val safeEdge = edgeBuffer.coerceIn(0, CAPACITY / 3)
        val anchor = currentOffset.coerceIn(safeStart, safeWindowEnd)

        val nearStart = safeStart > 0 && (anchor - safeStart) <= safeEdge
        val nearEnd = safeWindowEnd < length && (safeWindowEnd - anchor) <= safeEdge

        return when {
            nearEnd && !nearStart -> WindowShiftDirection.FORWARD
            nearStart && !nearEnd -> WindowShiftDirection.BACKWARD
            nearEnd -> WindowShiftDirection.FORWARD
            else -> WindowShiftDirection.NONE
        }
    }

    fun adjacentWindowStart(
        anchorOffset: Int,
        currentWindowStart: Int,
        documentLength: Int,
        overlap: Int = DEFAULT_OVERLAP
    ): Int {
        val length = documentLength.coerceAtLeast(0)
        if (length <= CAPACITY) return 0
        val lastStart = (length - CAPACITY).coerceAtLeast(0)
        val anchor = anchorOffset.coerceIn(0, length)
        val safeOverlap = overlap.coerceIn(0, CAPACITY / 2)
        val movingForward = anchor >= currentWindowStart + CAPACITY / 2
        val rawStart = if (movingForward) {
            anchor - safeOverlap
        } else {
            anchor - (CAPACITY - safeOverlap)
        }
        return rawStart.coerceIn(0, lastStart)
    }

    fun adjacentWindowStart(
        anchorOffset: Int,
        documentLength: Int,
        overlap: Int = DEFAULT_OVERLAP
    ): Int = startFor(anchorOffset, documentLength)

    fun planWindowShift(
        windowStart: Int,
        projectionSourceEndOffset: Int,
        currentOffset: Int,
        documentLength: Int,
        edgeBuffer: Int = DEFAULT_EDGE_BUFFER,
        overlap: Int = DEFAULT_OVERLAP
    ): WindowShiftDecision {
        val length = documentLength.coerceAtLeast(0)
        val safeStart = windowStart.coerceIn(0, length)
        val safeWindowEnd = (safeStart + projectionSourceEndOffset.coerceAtLeast(0)).coerceAtMost(length)
        val anchor = currentOffset.coerceIn(safeStart, safeWindowEnd)
        val direction = detectShiftDirection(safeStart, projectionSourceEndOffset, anchor, length, edgeBuffer)
        if (direction == WindowShiftDirection.NONE) {
            return WindowShiftDecision(false, WindowShiftDirection.NONE, safeStart, anchor)
        }
        val nextStart = adjacentWindowStart(anchor, safeStart, length, overlap)
        if (nextStart == safeStart) {
            return WindowShiftDecision(false, WindowShiftDirection.NONE, safeStart, anchor)
        }
        return WindowShiftDecision(true, direction, nextStart, anchor)
    }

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
