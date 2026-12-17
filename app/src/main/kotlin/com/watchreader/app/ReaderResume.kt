package com.watchreader.app

import com.watchreader.core.Book

object ReaderResume {
    fun resolveBookId(requestedBookId: String?, books: List<Book>): String? {
        return requestedBookId?.takeIf { requestedId -> books.any { it.id == requestedId } }
    }

    fun resolveInitialOffset(savedProgress: Int, requestedOffset: Int?, documentLength: Int): Int {
        val maximum = documentLength.coerceAtLeast(0)
        return (requestedOffset ?: savedProgress).coerceIn(0, maximum)
    }
}
