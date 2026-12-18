package com.watchreader.library

import com.watchreader.core.Book
import com.watchreader.core.DailyReading
import com.watchreader.core.LibraryState
import com.watchreader.core.StateCodec
import kotlinx.coroutines.flow.first
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupPreview(val source: File, val state: LibraryState, val bookIds: List<String>, val duplicateIds: List<String>)

/**
 * 书架备份与恢复管理器：协调全量导出、恢复预览校验、事务性合并恢复及失败回滚。
 */
class BackupManager internal constructor(
    private val root: File,
    private val store: LibraryStore,
    private val availableSpaceProvider: (File) -> Long
) {
    constructor(root: File, store: LibraryStore) : this(root, store, BackupArchive::availableBytes)

    private data class EntryDescriptor(val book: Book, val kind: String)

    suspend fun export(out: OutputStream) = LibraryMutationLock.withLock(root) {
        val state = store.state.first()
        BackupValidator.validateState(state)
        val encodedState = StateCodec.encode(state).toByteArray(StandardCharsets.UTF_8)
        require(encodedState.size <= BackupArchive.MAX_STATE_BYTES) { "书架状态超过备份上限" }
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("state.json"))
            zip.write(encodedState)
            zip.closeEntry()
            state.books.forEach { book ->
                val dir = File(root, "books/${book.id}")
                val body = File(dir, "body.txt")
                val index = File(dir, "index.json")
                require(body.isFile && index.isFile) { "书籍索引不完整：${book.title}" }
                BackupArchive.writeFileEntry(zip, "books/${book.id}/body.txt", body, BackupArchive.bodyLimit(book))
                BackupArchive.writeFileEntry(zip, "books/${book.id}/index.json", index, BackupArchive.indexLimit(book))
                val sourceHash = File(dir, "source.sha256")
                if (sourceHash.isFile) {
                    BackupArchive.writeFileEntry(zip, "books/${book.id}/source.sha256", sourceHash, BackupArchive.MAX_HASH_BYTES)
                }
                val original = File(dir, "source.bin")
                if (original.isFile) {
                    require(original.length() == book.bytes) { "书籍原件大小与元数据不一致：${book.title}" }
                    BackupArchive.writeFileEntry(zip, "books/${book.id}/source.bin", original, BookStorage.MAX_BYTES)
                }
            }
        }
    }

    suspend fun preview(input: InputStream): BackupPreview = LibraryMutationLock.withLock(root) {
        val archive = BackupArchive.copyToPending(pendingDirectory(), input, root, availableSpaceProvider)
        try {
            val current = store.state.first()
            val incoming = scanArchive(archive, current, expectedState = null, stageRoot = null, targetIds = emptyMap())
            val duplicates = duplicateBooks(current, incoming).map { it.id }
            BackupPreview(archive, incoming, incoming.books.map { it.id }, duplicates)
        } catch (error: Throwable) {
            archive.delete()
            throw error
        }
    }

    suspend fun restore(preview: BackupPreview, keepSettings: Boolean): Int = LibraryMutationLock.withLock(root) {
        require(isOwnedArchive(preview.source)) { "备份预览已失效" }
        val current = store.state.first()
        val duplicateIds = duplicateBooks(current, preview.state).map { it.id }.toSet()
        val merged = current.books.toMutableList()
        val targetIds = LinkedHashMap<String, String>()

        preview.state.books.forEach { book ->
            if (book.id !in duplicateIds) {
                val newId = uniqueBookId(book.id, merged)
                targetIds[book.id] = newId
                merged += book.copy(id = newId)
            }
        }

        val stageRoot = File(pendingDirectory(), "restore-${UUID.randomUUID()}")
        require(stageRoot.mkdirs()) { "无法创建恢复暂存目录" }
        val published = ArrayList<File>()
        var restoredCount = 0
        try {
            val archiveState = scanArchive(preview.source, current, preview.state, stageRoot, targetIds)
            require(archiveState == preview.state) { "备份预览与文件内容不一致" }

            val booksRoot = File(root, "books")
            require(booksRoot.isDirectory || booksRoot.mkdirs()) { "无法创建书籍目录" }
            targetIds.values.forEach { id ->
                val source = File(stageRoot, "books/$id")
                val target = File(booksRoot, id)
                require(!target.exists()) { "书籍目录已存在" }
                Files.move(source.toPath(), target.toPath())
                published += target
            }

            val importedBooks = targetIds.map { (sourceId, targetId) ->
                preview.state.books.first { it.id == sourceId }.copy(id = targetId)
            }
            var committedIds = emptySet<String>()
            store.update { latest ->
                val existingIds = latest.books.mapTo(HashSet()) { it.id }
                val existingFingerprints = latest.books.mapNotNullTo(HashSet()) { book ->
                    book.fingerprint.takeIf { it.isNotBlank() }
                }
                val additions = importedBooks.filter { book ->
                    book.id !in existingIds &&
                        (book.fingerprint.isBlank() || book.fingerprint !in existingFingerprints)
                }
                committedIds = additions.mapTo(HashSet()) { it.id }
                restoredCount = additions.size
                latest.copy(
                    books = latest.books + additions,
                    preferences = if (keepSettings) preview.state.preferences else latest.preferences,
                    days = mergeDays(latest.days, preview.state.days)
                )
            }
            published.filterNot { it.name in committedIds }.forEach { it.deleteRecursively() }
        } catch (error: Throwable) {
            val referencedIds = runCatching { store.state.first().books.map { it.id }.toSet() }.getOrDefault(emptySet())
            published.filterNot { it.name in referencedIds }.forEach { it.deleteRecursively() }
            throw error
        } finally {
            stageRoot.deleteRecursively()
        }

        preview.source.delete()
        restoredCount
    }

    fun discard(preview: BackupPreview) {
        if (isOwnedArchive(preview.source)) preview.source.delete()
    }

    private fun scanArchive(
        archive: File,
        current: LibraryState,
        expectedState: LibraryState?,
        stageRoot: File?,
        targetIds: Map<String, String>
    ): LibraryState {
        try {
            ZipInputStream(BufferedInputStream(archive.inputStream())).use { zip ->
                val stateEntry = zip.nextEntry ?: error("备份为空")
                require(!stateEntry.isDirectory && stateEntry.name == "state.json") { "备份必须以 state.json 开始" }
                val stateBytes = BackupArchive.readBoundedBytes(zip, BackupArchive.MAX_STATE_BYTES)
                zip.closeEntry()
                val incoming = BackupValidator.decodeState(stateBytes)
                require(expectedState == null || incoming == expectedState) { "备份预览与文件内容不一致" }

                val descriptors = buildDescriptors(incoming)
                val duplicateAllowance = duplicatePayloadBytes(current, incoming)
                val freeBytes = (availableSpaceProvider(root) - BackupArchive.FREE_SPACE_RESERVE).coerceAtLeast(0L)
                val budget = BackupArchive.ExpansionBudget(BackupArchive.addSaturated(freeBytes, duplicateAllowance))
                budget.consume(stateBytes.size.toLong())

                val seen = HashSet<String>().apply { add("state.json") }
                val bodyMetrics = HashMap<String, BackupArchive.BodyMetrics>()
                val indexMetrics = HashMap<String, BackupArchive.IndexMetrics>()
                val hashSeen = HashSet<String>()
                val sourceSeen = HashSet<String>()

                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(!entry.isDirectory && BackupArchive.isSafeArchiveEntryPath(entry.name)) { "备份路径无效" }
                    require(seen.add(entry.name)) { "备份包含重复条目" }
                    val descriptor = descriptors[entry.name] ?: error("备份包含未知条目")
                    val output = BackupArchive.targetFile(stageRoot, targetIds[descriptor.book.id], entry.name)
                    dispatchEntry(zip, descriptor, output, budget, bodyMetrics, indexMetrics, hashSeen, sourceSeen)
                    zip.closeEntry()
                }

                verifyBookCompleteness(incoming, bodyMetrics, indexMetrics, hashSeen, sourceSeen)
                return incoming
            }
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("备份文件无效或损坏", error)
        }
    }

    private fun dispatchEntry(
        zip: InputStream,
        descriptor: EntryDescriptor,
        output: OutputStream?,
        budget: BackupArchive.ExpansionBudget,
        bodyMetrics: MutableMap<String, BackupArchive.BodyMetrics>,
        indexMetrics: MutableMap<String, BackupArchive.IndexMetrics>,
        hashSeen: MutableSet<String>,
        sourceSeen: MutableSet<String>
    ) {
        val book = descriptor.book
        when (descriptor.kind) {
            "body" -> bodyMetrics[book.id] = BackupArchive.readBody(
                zip, output, BackupArchive.bodyLimit(book), budget, book, root, availableSpaceProvider
            )
            "index" -> indexMetrics[book.id] = BackupValidator.readAndValidateIndex(
                zip, output, BackupArchive.indexLimit(book), budget, book, root, availableSpaceProvider
            )
            "hash" -> {
                val bytes = BackupArchive.readBoundedEntry(
                    zip, output, BackupArchive.MAX_HASH_BYTES, budget, root, availableSpaceProvider
                )
                val hash = BackupArchive.decodeUtf8(bytes)
                require(
                    hash.matches(BackupValidator.fingerprintPattern) &&
                        (book.fingerprint.isBlank() || hash == book.fingerprint)
                ) { "备份来源校验值无效" }
                hashSeen += book.id
            }
            "source" -> {
                BackupArchive.readSource(zip, output, budget, book, root, availableSpaceProvider)
                sourceSeen += book.id
            }
            else -> error("备份条目类型无效")
        }
    }

    private fun verifyBookCompleteness(
        incoming: LibraryState,
        bodyMetrics: Map<String, BackupArchive.BodyMetrics>,
        indexMetrics: Map<String, BackupArchive.IndexMetrics>,
        hashSeen: Set<String>,
        sourceSeen: Set<String>
    ) {
        incoming.books.forEach { book ->
            require(bodyMetrics.containsKey(book.id) && indexMetrics.containsKey(book.id)) { "备份缺少书籍正文或索引" }
            val body = bodyMetrics.getValue(book.id)
            require(body.characters == book.characters) { "正文长度与书籍元数据不一致" }
            require(indexMetrics.getValue(book.id).finalBodyBytes == body.bytes) { "索引偏移与正文不一致" }
            if (book.fingerprint.isNotBlank() && book.id in hashSeen) {
                require(book.fingerprint.matches(BackupValidator.fingerprintPattern)) { "书籍指纹无效" }
            }
            if (book.sourceName.isNotBlank()) require(book.id in sourceSeen) { "备份缺少原始书籍文件" }
        }
    }

    private fun buildDescriptors(incoming: LibraryState): Map<String, EntryDescriptor> = buildMap {
        incoming.books.forEach { book ->
            put("books/${book.id}/body.txt", EntryDescriptor(book, "body"))
            put("books/${book.id}/index.json", EntryDescriptor(book, "index"))
            put("books/${book.id}/source.sha256", EntryDescriptor(book, "hash"))
            put("books/${book.id}/source.bin", EntryDescriptor(book, "source"))
        }
    }

    private fun duplicateBooks(current: LibraryState, incoming: LibraryState): List<Book> =
        incoming.books.filter { book -> hasStoredDuplicate(current, book) }

    private fun hasStoredDuplicate(current: LibraryState, incoming: Book): Boolean {
        if (incoming.fingerprint.isBlank()) return false
        return current.books.any { existing ->
            if (existing.fingerprint != incoming.fingerprint || !existing.id.matches(BackupValidator.bookIdPattern)) {
                return@any false
            }
            val directory = File(root, "books/${existing.id}")
            val body = File(directory, "body.txt")
            val index = File(directory, "index.json")
            body.isFile &&
                index.isFile &&
                body.length() <= BackupArchive.bodyLimit(existing) &&
                index.length() <= BackupArchive.indexLimit(existing)
        }
    }

    private fun duplicatePayloadBytes(current: LibraryState, incoming: LibraryState): Long {
        var total = 0L
        duplicateBooks(current, incoming).forEach { book ->
            val existing = current.books.first {
                it.fingerprint == book.fingerprint && it.id.matches(BackupValidator.bookIdPattern)
            }
            val directory = File(root, "books/${existing.id}")
            total = BackupArchive.addSaturated(total, File(directory, "body.txt").length())
            total = BackupArchive.addSaturated(total, File(directory, "index.json").length())
            total = BackupArchive.addSaturated(
                total,
                File(directory, "source.sha256").length().coerceAtMost(BackupArchive.MAX_HASH_BYTES)
            )
            total = BackupArchive.addSaturated(
                total,
                File(directory, "source.bin").length().coerceAtMost(BookStorage.MAX_BYTES)
            )
        }
        return total
    }

    private fun uniqueBookId(preferred: String, merged: List<Book>): String {
        val used = merged.mapTo(HashSet()) { it.id }
        fun available(id: String) = id !in used && !File(root, "books/$id").exists()
        if (available(preferred)) return preferred
        while (true) {
            val candidate = UUID.randomUUID().toString()
            if (available(candidate)) return candidate
        }
    }

    private fun mergeDays(current: List<DailyReading>, incoming: List<DailyReading>): List<DailyReading> =
        (current + incoming).groupBy { it.day }
            .map { (day, values) ->
                DailyReading(day, values.fold(0L) { sum, value -> BackupArchive.addSaturated(sum, value.seconds) })
            }

    private fun pendingDirectory() = File(root, ".pending")

    private fun isOwnedArchive(file: File): Boolean = runCatching {
        val pending = pendingDirectory().canonicalFile
        val archive = file.canonicalFile
        archive.isFile && archive.name.startsWith("backup-") && archive.parentFile == pending
    }.getOrDefault(false)
}
