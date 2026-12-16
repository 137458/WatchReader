package com.watchreader.app

import com.watchreader.core.Book

object ReaderResume {
    fun resolveBookId(requestedBookId: String?, books: List<Book>): String? {
        return requestedBookId?.takeIf { requestedId -> books.any { it.id == requestedId } }
    }
}
