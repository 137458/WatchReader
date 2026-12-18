package com.watchreader.library

import com.watchreader.core.Book
import com.watchreader.core.SizeLimitExceeded
import com.watchreader.text.DocumentBuilder
import com.watchreader.text.FormatParser
import com.watchreader.text.TextDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * 书籍存储管理：负责原子导入、去重指纹计算、目录发布、原件解析及异常恢复。
 */
class BookStorage(private val root: File, private val store: LibraryStore) {
    companion object {
        const val MAX_BYTES = 64L * 1024 * 1024
        private const val MAX_TEXT_CHARS = 12_000_000
        private const val IO_BUFFER_SIZE = 32 * 1024
        private val bookIdPattern = Regex("[A-Za-z0-9_-]{1,80}")
    }

    /**
     * 通过输入流导入书籍，支持进度回调及指纹去重。
     */
    suspend fun import(name: String, input: InputStream, onProgress: (Long) -> Unit = {}): Book =
        LibraryMutationLock.withLock(root) {
            val id = UUID.randomUUID().toString()
            val staging = createStagingDir(id)
            var published: File? = null
            try {
                val source = File(staging, "source.bin")
                val (sourceBytes, fingerprint) = captureSource(input, source, onProgress)
                deduplicateAndPublish(id, name, staging, source, sourceBytes, fingerprint) { published = it }
            } catch (error: Throwable) {
                staging.deleteRecursively()
                if (error !is CancellationException) published?.deleteRecursively()
                throw error
            }
        }

    /**
     * 直接接管已落盘的暂存文件完成导入，避免传书链路中的二次磁盘拷贝。
     */
    suspend fun importStagedFile(name: String, stagedSource: File, onProgress: (Long) -> Unit = {}): Book =
        LibraryMutationLock.withLock(root) {
            var staging: File? = null
            var published: File? = null
            try {
                require(stagedSource.isFile) { "导入文件不存在" }
                val sourceBytes = stagedSource.length()
                if (sourceBytes > MAX_BYTES) throw SizeLimitExceeded(MAX_BYTES)
                require(sourceBytes > 0L) { "文件为空" }

                val fingerprint = computeFingerprint(stagedSource, onProgress)
                findExistingByFingerprint(fingerprint)?.let { existing ->
                    return@withLock existing
                }

                val id = UUID.randomUUID().toString()
                val dir = createStagingDir(id)
                staging = dir
                val source = File(dir, "source.bin")
                moveOrCopyTo(stagedSource, source)
                deduplicateAndPublish(id, name, dir, source, sourceBytes, fingerprint) { published = it }
            } catch (error: Throwable) {
                staging?.deleteRecursively()
                if (error !is CancellationException) published?.deleteRecursively()
                throw error
            } finally {
                if (stagedSource.exists()) {
                    stagedSource.delete()
                }
            }
        }

    fun open(book: Book): TextDocument = TextDocument.load(File(root, "books/${book.id}"))

    /**
     * 校验书架元数据并解析可导出的安全文件名与物理原件（不存在 source.bin 时回退 body.txt）。
     */
    fun resolveSourceFile(bookId: String): Pair<String, File>? {
        if (!bookId.matches(bookIdPattern)) return null
        val booksDir = File(root, "books")
        val bookDir = File(booksDir, bookId)
        val safePath = runCatching {
            bookDir.canonicalFile.parentFile == booksDir.canonicalFile && bookDir.isDirectory
        }.getOrDefault(false)
        if (!safePath) return null

        val book = runBlocking(Dispatchers.IO) {
            LibraryMutationLock.withLock(root) {
                store.state.first().books.firstOrNull { it.id == bookId }
            }
        } ?: return null

        val sourceBin = File(bookDir, "source.bin")
        if (sourceBin.isFile) {
            val rawName = book.sourceName.takeIf { it.isNotBlank() }
                ?: "${book.title.ifBlank { "book" }}.${safeFormatExtension(book.format)}"
            return sanitizeFileName(rawName) to sourceBin
        }
        val bodyTxt = File(bookDir, "body.txt")
        if (bodyTxt.isFile) {
            val baseName = book.title.ifBlank { book.sourceName.substringBeforeLast('.') }.ifBlank { "book" }
            val cleanBase = sanitizeFileName(baseName).removeSuffix(".txt")
            return "${cleanBase.ifBlank { "book" }}.txt" to bodyTxt
        }
        return null
    }

    suspend fun updateBook(id: String, transform: (Book) -> Book) =
        updateBookInternal(id, updateLastBook = true, transform = transform)

    /**
     * 静默更新书籍元数据（如置顶、读完状态），不改变最近阅读书籍标识 lastBookId。
     */
    suspend fun updateBookWithoutLastChange(id: String, transform: (Book) -> Book) =
        updateBookInternal(id, updateLastBook = false, transform = transform)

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

    private suspend fun updateBookInternal(id: String, updateLastBook: Boolean, transform: (Book) -> Book) =
        LibraryMutationLock.withLock(root) {
            store.update { state ->
                if (state.books.none { it.id == id }) state
                else state.copy(
                    books = state.books.map { if (it.id == id) transform(it) else it },
                    lastBookId = if (updateLastBook) id else state.lastBookId
                )
            }
        }

    private fun createStagingDir(id: String): File = File(root, ".pending/$id").apply {
        deleteRecursively()
        require(mkdirs()) { "无法创建导入暂存目录" }
    }

    private suspend fun findExistingByFingerprint(fingerprint: String): Book? {
        return store.state.first().books.firstOrNull { it.fingerprint == fingerprint }
    }

    private suspend fun deduplicateAndPublish(
        id: String,
        name: String,
        staging: File,
        source: File,
        sourceBytes: Long,
        fingerprint: String,
        onPublished: (File?) -> Unit
    ): Book {
        findExistingByFingerprint(fingerprint)?.let { existing ->
            staging.deleteRecursively()
            return existing
        }

        val parsed = FormatParser.parse(name, source)
        require(parsed.text.length <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        val index = DocumentBuilder.write(parsed.text, staging, parsed.chapters)
        File(staging, "source.sha256").writeText(fingerprint)

        val target = File(root, "books/$id")
        require(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) { "无法创建书籍目录" }
        require(staging.renameTo(target)) { "书籍发布失败" }
        onPublished(target)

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
            onPublished(null)
            return winner!!
        }
        onPublished(null)
        return book
    }

    private fun captureSource(input: InputStream, destination: File, onProgress: (Long) -> Unit): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        input.use { source ->
            destination.outputStream().buffered().use { output ->
                val buffer = ByteArray(IO_BUFFER_SIZE)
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

    private fun computeFingerprint(sourceFile: File, onProgress: (Long) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        sourceFile.inputStream().buffered().use { input ->
            val buffer = ByteArray(IO_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                total += count
                if (total > MAX_BYTES) throw SizeLimitExceeded(MAX_BYTES)
                digest.update(buffer, 0, count)
                onProgress(total)
            }
        }
        require(total > 0L) { "文件为空" }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun moveOrCopyTo(source: File, target: File) {
        if (source.renameTo(target)) return
        source.inputStream().buffered().use { input ->
            target.outputStream().buffered().use { output ->
                input.copyTo(output, IO_BUFFER_SIZE)
            }
        }
        require(source.delete()) { "无法清理已导入的暂存文件" }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .filterNot(Char::isISOControl)
            .map { ch -> if (ch in charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')) '_' else ch }
            .joinToString("")
            .trim()
            .trimStart('.')
            .take(160)
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "book" else cleaned
    }

    private fun safeFormatExtension(format: String): String {
        val cleaned = format.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(8)
        return cleaned.ifBlank { "bin" }
    }
}
