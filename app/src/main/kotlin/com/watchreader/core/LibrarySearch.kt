package com.watchreader.core

/**
 * 全库搜索编排器：同时匹配书名、作者与正文，支持按书流式增量回调。
 */
object LibrarySearch {
    fun matchMetadata(book: Book, query: String): SearchHit? {
        val normalized = query.trim()
        if (normalized.length < 2) return null
        val titleMatch = book.title.contains(normalized, ignoreCase = true)
        val authorMatch = book.author.isNotBlank() && book.author.contains(normalized, ignoreCase = true)
        if (!titleMatch && !authorMatch) return null
        val context = if (book.author.isNotBlank()) {
            "${book.title} · ${book.author}"
        } else {
            book.title
        }
        return SearchHit(
            bookId = book.id,
            offset = book.progress.coerceAtLeast(0),
            context = context
        )
    }

    inline fun searchStream(
        books: List<Book>,
        query: String,
        isCancelled: () -> Boolean = { false },
        searchBody: (Book, String) -> List<Pair<Int, String>>,
        onUpdate: (List<SearchHit>) -> Unit
    ): List<SearchHit> {
        val normalized = query.trim()
        if (normalized.length < 2) return emptyList()
        val accumulated = mutableListOf<SearchHit>()
        for (book in books) {
            if (isCancelled()) break
            val bookHits = mutableListOf<SearchHit>()
            matchMetadata(book, normalized)?.let(bookHits::add)
            searchBody(book, normalized).forEach { (offset, context) ->
                bookHits.add(SearchHit(book.id, offset, context))
            }
            if (bookHits.isNotEmpty() && !isCancelled()) {
                accumulated.addAll(bookHits)
                onUpdate(accumulated.toList())
            }
        }
        return accumulated.toList()
    }
}
