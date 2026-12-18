package com.watchreader.library

import com.watchreader.core.Book
import com.watchreader.core.LibraryState
import com.watchreader.core.SizeLimitExceeded
import com.watchreader.text.DocumentBuilder
import com.watchreader.text.DocumentIndex
import com.watchreader.text.FormatParser
import com.watchreader.text.TextDocument
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.flow.first

class BookStorage(private val root: File, private val store: LibraryStore) {
    companion object { const val MAX_BYTES = 64L * 1024 * 1024 }

    suspend fun import(name: String, input: InputStream, onProgress: (Long) -> Unit = {}): Book = LibraryMutationLock.withLock(root) {
        val id = UUID.randomUUID().toString()
        val staging = File(root, ".pending/$id").apply {
            deleteRecursively()
            require(mkdirs()) { "无法创建导入暂存目录" }
        }
        var published: File? = null
        try {
            val source = File(staging, "source.bin")
            val (sourceBytes, fingerprint) = captureSource(input, source, onProgress)
            var existing: Book? = null
            store.update { state ->
                existing = state.books.firstOrNull { it.fingerprint == fingerprint }
                state
            }
            existing?.let {
                staging.deleteRecursively()
                return@withLock it
            }
            val parsed = FormatParser.parse(name, source)
            require(parsed.text.length <= 12_000_000) { "正文过长，超过设备安全上限" }
            val index = DocumentBuilder.write(parsed.text, staging)
            File(staging, "source.sha256").writeText(fingerprint)
            val target = File(root, "books/$id")
            require(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) { "无法创建书籍目录" }
            require(staging.renameTo(target)) { "书籍发布失败" }
            published = target
            val book = Book(
                id = id,
                title = parsed.title.ifBlank { name },
                author = parsed.author,
                format = parsed.format,
                fingerprint = fingerprint,
                bytes = sourceBytes,
                characters = index.length,
                chapters = index.chapters.size,
                sourceName = name.filterNot(Char::isISOControl).take(160)
            )
            var winner: Book? = null
            store.update { state ->
                winner = state.books.firstOrNull { it.fingerprint == fingerprint }
                if (winner != null) state else state.copy(books = state.books + book, lastBookId = book.id)
            }
            if (winner != null) {
                target.deleteRecursively()
                published = null
                return@withLock winner!!
            }
            published = null
            book
        } catch (error: Throwable) {
            staging.deleteRecursively()
            if (error !is CancellationException) published?.deleteRecursively()
            throw error
        }
    }

    fun open(book: Book): TextDocument = TextDocument.load(File(root, "books/${book.id}"))

    suspend fun updateBook(id: String, transform: (Book) -> Book) = LibraryMutationLock.withLock(root) {
        store.update { state ->
            if (state.books.none { it.id == id }) state
            else state.copy(books = state.books.map { if (it.id == id) transform(it) else it }, lastBookId = id)
        }
    }

    suspend fun remove(id: String) = LibraryMutationLock.withLock(root) {
        var present = false
        store.update { state ->
            present = state.books.any { it.id == id }
            if (!present) state
            else state.copy(books = state.books.filterNot { it.id == id }, lastBookId = state.lastBookId.takeUnless { it == id })
        }
        if (present) File(root, "books/$id").deleteRecursively()
    }

    suspend fun recover() = LibraryMutationLock.withLock(root) {
        File(root, ".pending").listFiles()?.forEach { it.deleteRecursively() }
        val known = store.state.first().books.map { it.id }.toSet()
        File(root, "books").listFiles()?.filterNot { it.name in known }?.forEach { it.deleteRecursively() }
    }

    private fun captureSource(input: InputStream, destination: File, onProgress: (Long) -> Unit): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        input.use { source ->
            destination.outputStream().buffered().use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    total += count
                    if (total > MAX_BYTES) throw SizeLimitExceeded(MAX_BYTES)
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    onProgress(total)
                }
            }
        }
        require(total > 0L) { "文件为空" }
        val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }
        return total to fingerprint
    }
}
