package com.watchreader.reading

data class ReaderTextProjection(
    val text: String,
    private val sourceOffsets: IntArray
) {
    fun sourceOffset(renderedOffset: Int): Int =
        sourceOffsets[renderedOffset.coerceIn(0, sourceOffsets.lastIndex)]

    fun renderedOffset(sourceOffset: Int): Int {
        val match = sourceOffsets.binarySearch(sourceOffset)
        return if (match >= 0) match else (-match - 2).coerceIn(0, text.length)
    }

    companion object {
        fun create(source: String, cleanTypography: Boolean): ReaderTextProjection {
            val text = StringBuilder(source.length)
            val offsets = ArrayList<Int>(source.length + 1)
            var index = 0
            while (index < source.length) {
                val current = source[index]
                if (cleanTypography && (current == ' ' || current == '\t')) {
                    offsets += index
                    text.append(' ')
                    while (index < source.length && (source[index] == ' ' || source[index] == '\t')) index++
                } else if (cleanTypography && current == '\n') {
                    val start = index
                    while (index < source.length && source[index] == '\n') index++
                    val kept = if (index - start >= 3) 2 else index - start
                    repeat(kept) { part ->
                        offsets += start + part
                        text.append('\n')
                    }
                } else {
                    offsets += index
                    text.append(current)
                    index++
                }
            }
            offsets += source.length
            return ReaderTextProjection(text.toString(), offsets.toIntArray())
        }
    }
}
