package com.watchreader.library

import com.watchreader.core.Book
import com.watchreader.core.DailyReading
import com.watchreader.core.LibraryState
import com.watchreader.core.StateCodec
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import kotlinx.coroutines.flow.first

data class BackupPreview(val source: File, val state: LibraryState, val bookIds: List<String>, val duplicateIds: List<String>)

class BackupManager(private val root: File, private val store: LibraryStore) {
    companion object {
        private const val MAX_STATE_BYTES = 8L * 1024 * 1024
        private const val MAX_BOOK_TEXT_CHARS = 12_000_000
        private const val MAX_BODY_BYTES = MAX_BOOK_TEXT_CHARS * 4L
        private const val MAX_HASH_BYTES = 128L
        private const val MAX_INDEX_LINE_CHARS = 320
        private const val FREE_SPACE_RESERVE = 8L * 1024 * 1024
        private const val COPY_BUFFER_SIZE = 32 * 1024
        private val bookIdPattern = Regex("[A-Za-z0-9_-]{1,80}")
        private val fingerprintPattern = Regex("[0-9a-f]{64}")
    }

    private data class EntryDescriptor(val book: Book, val kind: String)
    private data class BodyMetrics(val bytes: Long, val characters: Int)
    private data class IndexMetrics(val finalBodyBytes: Long)

    suspend fun export(out: OutputStream) = LibraryMutationLock.withLock(root) {
        val state = store.state.first()
        validateState(state)
        val encodedState = StateCodec.encode(state).toByteArray(StandardCharsets.UTF_8)
        require(encodedState.size <= MAX_STATE_BYTES) { "书架状态超过备份上限" }
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("state.json"))
            zip.write(encodedState)
            zip.closeEntry()
            state.books.forEach { book ->
                val dir = File(root, "books/${book.id}")
                val body = File(dir, "body.txt")
                val index = File(dir, "index.json")
                require(body.isFile && index.isFile) { "书籍索引不完整：${book.title}" }
                writeFileEntry(zip, "books/${book.id}/body.txt", body, bodyLimit(book))
                writeFileEntry(zip, "books/${book.id}/index.json", index, indexLimit(book))
                val sourceHash = File(dir, "source.sha256")
                if (sourceHash.isFile) writeFileEntry(zip, "books/${book.id}/source.sha256", sourceHash, MAX_HASH_BYTES)
                val original = File(dir, "source.bin")
                if (original.isFile) {
                    require(original.length() == book.bytes) { "书籍原件大小与元数据不一致：${book.title}" }
                    writeFileEntry(zip, "books/${book.id}/source.bin", original, BookStorage.MAX_BYTES)
                }
            }
        }
    }

    suspend fun preview(input: InputStream): BackupPreview = LibraryMutationLock.withLock(root) {
        val archive = copyToPending(input)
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

    private suspend fun scanArchive(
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
                val stateBytes = readBoundedBytes(zip, MAX_STATE_BYTES)
                zip.closeEntry()
                val incoming = decodeState(stateBytes)
                require(expectedState == null || incoming == expectedState) { "备份预览与文件内容不一致" }

                val descriptors = HashMap<String, EntryDescriptor>()
                incoming.books.forEach { book ->
                    descriptors["books/${book.id}/body.txt"] = EntryDescriptor(book, "body")
                    descriptors["books/${book.id}/index.json"] = EntryDescriptor(book, "index")
                    descriptors["books/${book.id}/source.sha256"] = EntryDescriptor(book, "hash")
                    descriptors["books/${book.id}/source.bin"] = EntryDescriptor(book, "source")
                }
                val duplicateAllowance = duplicatePayloadBytes(current, incoming)
                val budget = ExpansionBudget(addSaturated((root.usableSpace - FREE_SPACE_RESERVE).coerceAtLeast(0L), duplicateAllowance))
                budget.consume(stateBytes.size.toLong())
                val seen = HashSet<String>()
                seen += "state.json"
                val bodyMetrics = HashMap<String, BodyMetrics>()
                val indexMetrics = HashMap<String, IndexMetrics>()
                val hashSeen = HashSet<String>()
                val sourceSeen = HashSet<String>()

                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(!entry.isDirectory && entry.name.length <= 240) { "备份路径无效" }
                    require(seen.add(entry.name)) { "备份包含重复条目" }
                    val descriptor = descriptors[entry.name] ?: error("备份包含未知条目")
                    val targetId = targetIds[descriptor.book.id]
                    val output = targetFile(stageRoot, targetId, entry.name)
                    when (descriptor.kind) {
                        "body" -> {
                            val metrics = readBody(zip, output, bodyLimit(descriptor.book), budget, descriptor.book)
                            bodyMetrics[descriptor.book.id] = metrics
                        }
                        "index" -> {
                            val metrics = readIndex(zip, output, indexLimit(descriptor.book), budget, descriptor.book)
                            indexMetrics[descriptor.book.id] = metrics
                        }
                        "hash" -> {
                            val bytes = readBoundedEntry(zip, output, MAX_HASH_BYTES, budget)
                            val hash = decodeUtf8(bytes)
                            require(hash.matches(fingerprintPattern) && (descriptor.book.fingerprint.isBlank() || hash == descriptor.book.fingerprint)) {
                                "备份来源校验值无效"
                            }
                            hashSeen += descriptor.book.id
                        }
                        "source" -> {
                            readSource(zip, output, budget, descriptor.book)
                            sourceSeen += descriptor.book.id
                        }
                        else -> error("备份条目类型无效")
                    }
                    zip.closeEntry()
                }

                incoming.books.forEach { book ->
                    require(bodyMetrics.containsKey(book.id) && indexMetrics.containsKey(book.id)) { "备份缺少书籍正文或索引" }
                    val body = bodyMetrics.getValue(book.id)
                    require(body.characters == book.characters) { "正文长度与书籍元数据不一致" }
                    require(indexMetrics.getValue(book.id).finalBodyBytes == body.bytes) { "索引偏移与正文不一致" }
                    if (book.fingerprint.isNotBlank() && book.id in hashSeen) {
                        require(book.fingerprint.matches(fingerprintPattern)) { "书籍指纹无效" }
                    }
                    if (book.sourceName.isNotBlank()) require(book.id in sourceSeen) { "备份缺少原始书籍文件" }
                }
                return incoming
            }
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("备份文件无效或损坏", error)
        }
    }

    private fun readBody(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: ExpansionBudget,
        book: Book
    ): BodyMetrics {
        val entry = boundedEntry(zip, output, limit, budget)
        try {
            val reader = BufferedReader(InputStreamReader(entry, strictUtf8Decoder()), 8192)
            val buffer = CharArray(8192)
            var characters = 0L
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                characters += count
                require(characters <= MAX_BOOK_TEXT_CHARS && characters <= book.characters) { "正文超过书籍元数据长度" }
            }
            require(characters == book.characters.toLong()) { "正文长度与书籍元数据不一致" }
            return BodyMetrics(entry.bytesRead, characters.toInt())
        } finally {
            output?.close()
        }
    }

    private fun readIndex(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: ExpansionBudget,
        book: Book
    ): IndexMetrics {
        val entry = boundedEntry(zip, output, limit, budget)
        try {
            val reader = BufferedReader(InputStreamReader(entry, strictUtf8Decoder()), 8192)
            val length = boundedLine(reader, 32)?.toIntOrNull() ?: error("索引长度无效")
            require(length == book.characters)
            require(boundedLine(reader, 32) == "[chapters]") { "索引章节区段无效" }

            var previousEnd = 0
            repeat(book.chapters) { index ->
                val line = boundedLine(reader, MAX_INDEX_LINE_CHARS) ?: error("索引章节不完整")
                val parts = line.split('\t', limit = 3)
                require(parts.size == 3) { "索引章节格式无效" }
                val start = parts[0].toIntOrNull() ?: error("索引章节起点无效")
                val end = parts[1].toIntOrNull() ?: error("索引章节终点无效")
                require(parts[2].isNotBlank() && parts[2].length <= 80)
                require(start == previousEnd && end in start..book.characters)
                if (index == 0) require(start == 0)
                previousEnd = end
            }
            require(previousEnd == book.characters) { "索引章节范围与正文不一致" }
            require(boundedLine(reader, 32) == "[checkpoints]") { "索引偏移区段无效" }

            val maximumCheckpointCount = ((book.characters.toLong() + 4095L) / 4096L + 1L).toInt()
            val checkpoints = ArrayList<Pair<Int, Long>>(maximumCheckpointCount)
            var previousChars = -1
            var previousBytes = -1L
            while (true) {
                val line = boundedLine(reader, 64) ?: break
                require(checkpoints.size < maximumCheckpointCount) { "索引偏移条目过多" }
                val parts = line.split('\t')
                require(parts.size == 2) { "索引偏移格式无效" }
                val chars = parts[0].toIntOrNull() ?: error("索引字符偏移无效")
                val bytes = parts[1].toLongOrNull() ?: error("索引字节偏移无效")
                require(chars in 0..book.characters && bytes >= 0)
                if (previousChars < 0) require(chars == 0 && bytes == 0L)
                else require(chars > previousChars && bytes > previousBytes)
                checkpoints += chars to bytes
                previousChars = chars
                previousBytes = bytes
            }
            require(
                checkpoints.size >= 2 &&
                    (checkpoints.size == maximumCheckpointCount || checkpoints.size == maximumCheckpointCount - 1) &&
                    previousChars == book.characters
            ) { "索引末尾无效" }
            checkpoints.drop(1).dropLast(1).forEachIndexed { index, checkpoint ->
                val expected = (index + 1L) * 4096L
                require(checkpoint.first.toLong() in expected..(expected + 1L)) { "索引偏移间距无效" }
            }
            return IndexMetrics(previousBytes)
        } finally {
            output?.close()
        }
    }

    private fun readBoundedEntry(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: ExpansionBudget
    ): ByteArray {
        val entry = boundedEntry(zip, output, limit, budget)
        try {
            val result = ByteArrayOutputStream()
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            while (true) {
                val count = entry.read(buffer)
                if (count < 0) break
                result.write(buffer, 0, count)
            }
            return result.toByteArray()
        } finally {
            output?.close()
        }
    }

    private fun readSource(
        zip: InputStream,
        output: OutputStream?,
        budget: ExpansionBudget,
        book: Book
    ) {
        val entry = boundedEntry(zip, output, BookStorage.MAX_BYTES, budget)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        try {
            while (true) {
                val count = entry.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            require(entry.bytesRead == book.bytes) { "原始书籍文件大小与元数据不一致" }
            val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }
            require(book.fingerprint.isBlank() || fingerprint == book.fingerprint) { "原始书籍文件指纹不一致" }
        } finally {
            output?.close()
        }
    }

    private fun boundedEntry(zip: InputStream, output: OutputStream?, limit: Long, budget: ExpansionBudget): BoundedEntryInputStream =
        BoundedEntryInputStream(zip, output, limit, budget, root)

    private fun readBoundedBytes(input: InputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "备份状态超过安全上限" }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun decodeState(bytes: ByteArray): LibraryState {
        try {
            val encoded = decodeUtf8(bytes)
            val json = JSONObject(encoded)
            validateBackupJson(json)
            require(json.getInt("version") == 1) { "备份版本不受支持" }
            val rawBooks = json.getJSONArray("books")
            val ids = HashSet<String>()
            for (index in 0 until rawBooks.length()) {
                val book = rawBooks.getJSONObject(index)
                val id = book.getString("id")
                require(id.matches(bookIdPattern) && ids.add(id)) { "备份书籍标识无效或重复" }
            }
            val decoded = StateCodec.decode(encoded)
            require(decoded.version == 1 && decoded.books.size == rawBooks.length()) { "备份状态无法解码" }
            validateState(decoded)
            return decoded
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("备份状态无效", error)
        }
    }

    private fun validateBackupJson(json: JSONObject) {
        require(integerField(json, "version") == 1L) { "备份版本无效" }
        val lastBookId = json.opt("lastBookId")
        require(!json.has("lastBookId") || lastBookId == JSONObject.NULL || lastBookId is String) { "最近阅读书籍字段无效" }

        val preferences = json.getJSONObject("preferences")
        requireString(preferences, "display")
        require(preferences.getString("display") in setOf("SYSTEM", "LIGHT", "DARK")) { "显示主题无效" }
        require(preferences.getString("font") in setOf("SANS", "SERIF", "MONO")) { "字体无效" }
        require(preferences.getString("tapMode") in setOf("LEFT_RIGHT", "VERTICAL", "OFF")) { "翻页方式无效" }
        require(preferences.getString("sort") in setOf("RECENT", "TITLE", "PROGRESS")) { "排序方式无效" }
        require(integerField(preferences, "textSize") in 12L..26L) { "字号无效" }
        val lineSpacing = numberField(preferences, "lineSpacing")
        require(lineSpacing.isFinite() && lineSpacing in 1.0..2.0) { "行距无效" }
        require(integerField(preferences, "readingSpeed") in 60L..900L) { "阅读速度无效" }
        listOf("cleanTypography", "keepScreenOn", "haptics", "autoAdvance").forEach { key ->
            require(preferences.get(key) is Boolean) { "偏好设置字段无效：$key" }
        }

        val days = json.getJSONArray("days")
        require(days.length() <= 90) { "阅读统计条目过多" }
        val seenDays = HashSet<String>()
        for (index in 0 until days.length()) {
            val day = days.getJSONObject(index)
            requireString(day, "day")
            integerField(day, "seconds")
            require(seenDays.add(day.getString("day"))) { "阅读统计日期重复" }
        }

        val books = json.getJSONArray("books")
        for (index in 0 until books.length()) {
            val book = books.getJSONObject(index)
            listOf("id", "title", "author", "format", "fingerprint").forEach { requireString(book, it) }
            require(!book.has("sourceName") || book.get("sourceName") is String) { "书籍来源文件名字段无效" }
            if (book.has("sourceName")) require(book.getString("sourceName").length <= 160 && book.getString("sourceName").none(Char::isISOControl)) {
                "书籍来源文件名字段无效"
            }
            listOf("bytes", "characters", "chapters", "progress", "addedAt", "openedAt").forEach { integerField(book, it) }
            val bookmarks = book.getJSONArray("bookmarks")
            for (bookmarkIndex in 0 until bookmarks.length()) {
                val bookmark = bookmarks.getJSONObject(bookmarkIndex)
                listOf("id", "label").forEach { requireString(bookmark, it) }
                listOf("offset", "createdAt").forEach { integerField(bookmark, it) }
            }
        }
    }

    private fun requireString(json: JSONObject, key: String) {
        require(json.get(key) is String) { "备份状态字段无效：$key" }
    }

    private fun integerField(json: JSONObject, key: String): Long {
        val number = json.get(key) as? Number ?: error("备份状态数字字段无效：$key")
        return BigDecimal(number.toString()).longValueExact()
    }

    private fun numberField(json: JSONObject, key: String): Double {
        val number = json.get(key) as? Number ?: error("备份状态数字字段无效：$key")
        return number.toDouble()
    }

    private fun validateState(state: LibraryState) {
        require(state.version == 1) { "备份版本不受支持" }
        require(state.books.distinctBy { it.id }.size == state.books.size) { "书籍标识重复" }
        state.books.forEach { book ->
            require(book.id.matches(bookIdPattern)) { "书籍标识无效" }
            require(book.fingerprint.isBlank() || book.fingerprint.matches(fingerprintPattern)) { "书籍指纹无效" }
            require(book.sourceName.length <= 160 && book.sourceName.none(Char::isISOControl)) { "书籍来源文件名无效" }
            require(book.bytes in 1..BookStorage.MAX_BYTES) { "书籍原件大小无效" }
            require(book.characters in 1..MAX_BOOK_TEXT_CHARS && book.chapters in 1..book.characters) { "书籍正文元数据无效" }
            require(book.progress in 0..book.characters) { "书籍阅读进度无效" }
            book.bookmarks.forEach { bookmark ->
                require(bookmark.id.isNotBlank() && bookmark.offset in 0..book.characters) { "书签状态无效" }
            }
        }
        require(state.days.size <= 90 && state.days.all { it.day.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && it.seconds >= 0 }) {
            "阅读统计状态无效"
        }
        require(state.lastBookId == null || state.books.any { it.id == state.lastBookId }) { "最近阅读书籍无效" }
    }

    private fun writeFileEntry(zip: ZipOutputStream, name: String, file: File, limit: Long) {
        require(file.length() <= limit) { "备份条目超过安全上限" }
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= limit) { "备份条目超过安全上限" }
                zip.write(buffer, 0, count)
            }
        }
        zip.closeEntry()
    }

    private fun copyToPending(input: InputStream): File {
        val pending = pendingDirectory()
        require(pending.isDirectory || pending.mkdirs()) { "无法创建备份暂存目录" }
        val archive = File(pending, "backup-${UUID.randomUUID()}.zip")
        try {
            input.use { source ->
                BufferedOutputStream(archive.outputStream()).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        require(root.usableSpace >= count + FREE_SPACE_RESERVE) { "剩余空间不足，无法暂存备份" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            return archive
        } catch (error: Throwable) {
            archive.delete()
            throw error
        }
    }

    private fun targetFile(stageRoot: File?, targetId: String?, entryName: String): OutputStream? {
        if (stageRoot == null || targetId == null) return null
        val kind = entryName.substringAfterLast('/')
        val directory = File(stageRoot, "books/$targetId")
        require(directory.isDirectory || directory.mkdirs()) { "无法创建书籍暂存目录" }
        return BufferedOutputStream(File(directory, kind).outputStream())
    }

    private fun bodyLimit(book: Book): Long = minOf(MAX_BODY_BYTES, book.characters.toLong() * 4L)

    private fun indexLimit(book: Book): Long {
        val checkpoints = (book.characters.toLong() + 4095L) / 4096L + 1L
        return 1024L + book.chapters.toLong() * 300L + checkpoints * 24L
    }

    private fun duplicateBooks(current: LibraryState, incoming: LibraryState): List<Book> =
        incoming.books.filter { book -> hasStoredDuplicate(current, book) }

    private fun hasStoredDuplicate(current: LibraryState, incoming: Book): Boolean {
        if (incoming.fingerprint.isBlank()) return false
        return current.books.any { existing ->
            if (existing.fingerprint != incoming.fingerprint || !existing.id.matches(bookIdPattern)) return@any false
            val directory = File(root, "books/${existing.id}")
            val body = File(directory, "body.txt")
            val index = File(directory, "index.json")
            body.isFile && index.isFile && body.length() <= bodyLimit(existing) && index.length() <= indexLimit(existing)
        }
    }

    private fun duplicatePayloadBytes(current: LibraryState, incoming: LibraryState): Long {
        var total = 0L
        duplicateBooks(current, incoming).forEach { book ->
            val existing = current.books.first { it.fingerprint == book.fingerprint && it.id.matches(bookIdPattern) }
            val directory = File(root, "books/${existing.id}")
            total = addSaturated(total, File(directory, "body.txt").length())
            total = addSaturated(total, File(directory, "index.json").length())
            total = addSaturated(total, File(directory, "source.sha256").length().coerceAtMost(MAX_HASH_BYTES))
            total = addSaturated(total, File(directory, "source.bin").length().coerceAtMost(BookStorage.MAX_BYTES))
        }
        return total
    }

    private fun uniqueBookId(preferred: String, merged: List<Book>): String {
        fun available(id: String) = id !in merged.map { it.id } && !File(root, "books/$id").exists()
        if (available(preferred)) return preferred
        while (true) {
            val candidate = UUID.randomUUID().toString()
            if (available(candidate)) return candidate
        }
    }

    private fun mergeDays(current: List<DailyReading>, incoming: List<DailyReading>): List<DailyReading> =
        (current + incoming).groupBy { it.day }
            .map { (day, values) -> DailyReading(day, values.fold(0L) { sum, value -> addSaturated(sum, value.seconds) }) }

    private fun pendingDirectory() = File(root, ".pending")

    private fun isOwnedArchive(file: File): Boolean = runCatching {
        val pending = pendingDirectory().canonicalFile
        val archive = file.canonicalFile
        archive.isFile && archive.name.startsWith("backup-") && archive.parentFile == pending
    }.getOrDefault(false)

    private fun decodeUtf8(bytes: ByteArray): String =
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()

    private fun strictUtf8Decoder() = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)

    private fun boundedLine(reader: BufferedReader, limit: Int): String? {
        val line = StringBuilder()
        while (true) {
            val char = reader.read()
            if (char < 0) return if (line.isEmpty()) null else line.toString()
            if (char == '\n'.code) return line.toString()
            require(char != '\r'.code && line.length < limit) { "备份索引行超过安全上限" }
            line.append(char.toChar())
        }
    }

    private fun addSaturated(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    private class ExpansionBudget(private val limit: Long) {
        var total = 0L
            private set

        fun consume(bytes: Long) {
            require(bytes >= 0 && total <= limit - bytes) { "备份解压总量超过可用空间" }
            total += bytes
        }
    }

    private class BoundedEntryInputStream(
        private val source: InputStream,
        private val output: OutputStream?,
        private val limit: Long,
        private val budget: ExpansionBudget,
        private val storageRoot: File
    ) : InputStream() {
        var bytesRead = 0L
            private set

        override fun read(): Int {
            val value = source.read()
            if (value >= 0) {
                count(1)
                output?.write(value)
            }
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = source.read(buffer, offset, length)
            if (count > 0) {
                count(count)
                output?.write(buffer, offset, count)
            }
            return count
        }

        private fun count(count: Int) {
            bytesRead += count
            require(bytesRead <= limit) { "备份条目超过安全上限" }
            budget.consume(count.toLong())
            if (output != null) require(storageRoot.usableSpace >= count + FREE_SPACE_RESERVE) { "剩余空间不足，无法恢复备份" }
        }
    }
}
