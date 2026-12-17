package com.watchreader.reading

object ReaderWindow {
    const val CAPACITY = 12000

    fun startFor(offset: Int, documentLength: Int): Int {
        val length = documentLength.coerceAtLeast(0)
        val anchor = offset.coerceIn(0, length)
        val lastStart = (length - CAPACITY).coerceAtLeast(0)
        return (anchor - CAPACITY / 2).coerceIn(0, lastStart)
    }
}
