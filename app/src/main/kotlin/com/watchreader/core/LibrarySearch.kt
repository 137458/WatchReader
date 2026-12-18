package com.watchreader.core

data class SearchProgress(
    val scannedBooks: Int = 0,
    val totalBooks: Int = 0,
    val hitCount: Int = 0,
    val truncated: Boolean = false
)

/**
 * 全库搜索编排器：同时匹配书名、作者与正文，支持按书流式增量回调、进度播报与命中上限控制。
 */
object LibrarySearch {
    const val DEFAULT_MAX_TOTAL_HITS = 200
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
    ): List<SearchHit> = searchStreamWithProgress(
        books = books,
        query = query,
        maxTotalHits = DEFAULT_MAX_TOTAL_HITS,
        isCancelled = isCancelled,
        searchBody = searchBody,
        onProgress = {},
        onUpdate = onUpdate
    )

    inline fun searchStreamWithProgress(
        books: List<Book>,
        query: String,
        maxTotalHits: Int = DEFAULT_MAX_TOTAL_HITS,
        isCancelled: () -> Boolean = { false },
        searchBody: (Book, String) -> List<Pair<Int, String>>,
        onProgress: (SearchProgress) -> Unit = {},
        onUpdate: (List<SearchHit>) -> Unit
    ): List<SearchHit> {
        val normalized = query.trim()
        if (normalized.length < 2) return emptyList()
        val limit = maxTotalHits.coerceAtLeast(1)
        val accumulated = mutableListOf<SearchHit>()
        var scanned = 0
        var truncated = false
        for (book in books) {
            if (isCancelled() || accumulated.size >= limit) {
                if (accumulated.size >= limit) truncated = true
                break
            }
            val bookHits = mutableListOf<SearchHit>()
            matchMetadata(book, normalized)?.let(bookHits::add)
            if (accumulated.size + bookHits.size < limit) {
                searchBody(book, normalized).forEach { (offset, context) ->
                    if (accumulated.size + bookHits.size < limit) {
                        bookHits.add(SearchHit(book.id, offset, context))
                    } else {
                        truncated = true
                    }
                }
            } else if (bookHits.isNotEmpty()) {
                truncated = true
            }
            scanned++
            if (bookHits.isNotEmpty() && !isCancelled()) {
                val room = (limit - accumulated.size).coerceAtLeast(0)
                if (bookHits.size > room) {
                    accumulated.addAll(bookHits.take(room))
                    truncated = true
                } else {
                    accumulated.addAll(bookHits)
                }
                onUpdate(accumulated.toList())
            }
            if (!isCancelled()) {
                onProgress(
                    SearchProgress(
                        scannedBooks = scanned,
                        totalBooks = books.size,
                        hitCount = accumulated.size,
                        truncated = truncated || accumulated.size >= limit
                    )
                )
            }
            if (accumulated.size >= limit) {
                truncated = true
                break
            }
        }
        return accumulated.toList()
    }
}
