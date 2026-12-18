package com.watchreader.library

import com.watchreader.core.Book
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 备份压缩包底层 IO 工具：负责可用磁盘空间探测、防路径穿越检查、有界流式解压与解压预算控制。
 */
internal object BackupArchive {
    const val MAX_STATE_BYTES = 8L * 1024 * 1024
    const val MAX_BOOK_TEXT_CHARS = 12_000_000
    const val MAX_BODY_BYTES = MAX_BOOK_TEXT_CHARS * 4L
    const val MAX_HASH_BYTES = 128L
    const val MAX_INDEX_LINE_CHARS = 320
    const val FREE_SPACE_RESERVE = 8L * 1024 * 1024
    const val COPY_BUFFER_SIZE = 32 * 1024

    data class BodyMetrics(val bytes: Long, val characters: Int)
    data class IndexMetrics(val finalBodyBytes: Long)

    class ExpansionBudget(private val limit: Long) {
        var total = 0L
            private set

        fun consume(bytes: Long) {
            require(bytes >= 0 && total <= limit - bytes) { "备份解压总量超过可用空间" }
            total += bytes
        }
    }

    class BoundedEntryInputStream(
        private val source: InputStream,
        private val output: OutputStream?,
        private val limit: Long,
        private val budget: ExpansionBudget,
        private val storageRoot: File,
        private val availableSpace: (File) -> Long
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
            if (output != null) {
                require(availableSpace(storageRoot) >= count + FREE_SPACE_RESERVE) { "剩余空间不足，无法恢复备份" }
            }
        }
    }

    /**
     * 使用 NIO FileStore 获取所在分区可用字节数（避免 File.usableSpace Lint 警告）。
     * 若目标目录尚未创建，则向上查找首个存在的父目录。
     */
    fun availableBytes(dir: File): Long {
        var current: File? = runCatching { dir.absoluteFile }.getOrNull()
        while (current != null && !current.exists()) {
            current = current.parentFile
        }
        val existing = current ?: return 0L
        return runCatching {
            Files.getFileStore(existing.toPath()).usableSpace.coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    /**
     * 校验 ZIP 条目路径是否安全，严禁路径穿越、盘符或控制字符。
     */
    fun isSafeArchiveEntryPath(name: String): Boolean {
        if (name.isEmpty() || name.length > 240) return false
        if (name.startsWith('/') || name.contains('\\') || name.contains(':')) return false
        if (name.any(Char::isISOControl)) return false
        val segments = name.split('/')
        return segments.none { it.isEmpty() || it == "." || it == ".." }
    }

    fun writeFileEntry(zip: ZipOutputStream, name: String, file: File, limit: Long) {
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

    fun copyToPending(
        pending: File,
        input: InputStream,
        storageRoot: File,
        availableSpace: (File) -> Long
    ): File {
        require(pending.isDirectory || pending.mkdirs()) { "无法创建备份暂存目录" }
        val archive = File(pending, "backup-${UUID.randomUUID()}.zip")
        try {
            input.use { source ->
                BufferedOutputStream(archive.outputStream()).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        require(availableSpace(storageRoot) >= count + FREE_SPACE_RESERVE) { "剩余空间不足，无法暂存备份" }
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

    fun targetFile(stageRoot: File?, targetId: String?, entryName: String): OutputStream? {
        if (stageRoot == null || targetId == null) return null
        val kind = entryName.substringAfterLast('/')
        val directory = File(stageRoot, "books/$targetId")
        require(directory.isDirectory || directory.mkdirs()) { "无法创建书籍暂存目录" }
        return BufferedOutputStream(File(directory, kind).outputStream())
    }

    fun readBoundedBytes(input: InputStream, limit: Long): ByteArray {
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

    fun readBoundedEntry(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: ExpansionBudget,
        storageRoot: File,
        availableSpace: (File) -> Long
    ): ByteArray {
        val entry = boundedEntry(zip, output, limit, budget, storageRoot, availableSpace)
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

    fun readBody(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: ExpansionBudget,
        book: Book,
        storageRoot: File,
        availableSpace: (File) -> Long
    ): BodyMetrics {
        val entry = boundedEntry(zip, output, limit, budget, storageRoot, availableSpace)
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

    fun readSource(
        zip: InputStream,
        output: OutputStream?,
        budget: ExpansionBudget,
        book: Book,
        storageRoot: File,
        availableSpace: (File) -> Long
    ) {
        val entry = boundedEntry(zip, output, BookStorage.MAX_BYTES, budget, storageRoot, availableSpace)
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

    fun boundedEntry(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: ExpansionBudget,
        storageRoot: File,
        availableSpace: (File) -> Long
    ): BoundedEntryInputStream = BoundedEntryInputStream(zip, output, limit, budget, storageRoot, availableSpace)

    fun bodyLimit(book: Book): Long = minOf(MAX_BODY_BYTES, book.characters.toLong() * 4L)

    fun indexLimit(book: Book): Long {
        val checkpoints = (book.characters.toLong() + 4095L) / 4096L + 1L
        return 1024L + book.chapters.toLong() * 300L + checkpoints * 24L
    }

    fun addSaturated(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    fun decodeUtf8(bytes: ByteArray): String =
        strictUtf8Decoder()
            .decode(ByteBuffer.wrap(bytes))
            .toString()

    fun strictUtf8Decoder() = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)

    fun boundedLine(reader: BufferedReader, limit: Int): String? {
        val line = StringBuilder()
        while (true) {
            val char = reader.read()
            if (char < 0) return if (line.isEmpty()) null else line.toString()
            if (char == '\n'.code) return line.toString()
            require(char != '\r'.code && line.length < limit) { "备份索引行超过安全上限" }
            line.append(char.toChar())
        }
    }
}
