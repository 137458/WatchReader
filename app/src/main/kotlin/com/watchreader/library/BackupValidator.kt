package com.watchreader.library

import com.watchreader.core.Book
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.LibraryState
import com.watchreader.core.SortMode
import com.watchreader.core.StateCodec
import com.watchreader.core.TapMode
import com.watchreader.core.TextAlignMode
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.math.BigDecimal

/**
 * 备份状态与索引校验器：负责 JSON Schema 严格校验（兼容旧版 v1 缺省字段）与索引流式核验。
 */
internal object BackupValidator {
    val bookIdPattern = Regex("[A-Za-z0-9_-]{1,80}")
    val fingerprintPattern = Regex("[0-9a-f]{64}")
    private val dayPattern = Regex("\\d{4}-\\d{2}-\\d{2}")

    private val displayModes = DisplayMode.entries.mapTo(HashSet()) { it.name }
    private val fontModes = FontMode.entries.mapTo(HashSet()) { it.name }
    private val tapModes = TapMode.entries.mapTo(HashSet()) { it.name }
    private val sortModes = SortMode.entries.mapTo(HashSet()) { it.name }
    private val textAlignModes = TextAlignMode.entries.mapTo(HashSet()) { it.name }

    fun decodeState(bytes: ByteArray): LibraryState {
        try {
            val encoded = BackupArchive.decodeUtf8(bytes)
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

    fun validateBackupJson(json: JSONObject) {
        require(integerField(json, "version") == 1L) { "备份版本无效" }
        val lastBookId = json.opt("lastBookId")
        require(!json.has("lastBookId") || lastBookId == JSONObject.NULL || lastBookId is String) { "最近阅读书籍字段无效" }

        validatePreferencesJson(json.getJSONObject("preferences"))
        validateDaysJson(json)
        validateBooksJson(json)
    }

    fun validateState(state: LibraryState) {
        require(state.version == 1) { "备份版本不受支持" }
        val prefs = state.preferences
        require(prefs.textSize in 12..26) { "字号无效" }
        require(prefs.lineSpacing.isFinite() && prefs.lineSpacing in 1f..2f) { "行距无效" }
        require(prefs.readingSpeed in 60..900) { "阅读速度无效" }
        require(prefs.letterSpacingEm.isFinite() && prefs.letterSpacingEm in 0f..0.12f) { "字距无效" }
        require(prefs.dailyGoalMinutes in 5..240) { "每日目标无效" }
        require(prefs.autoScrollSpeed in 12..120) { "滚屏速度无效" }

        require(state.books.distinctBy { it.id }.size == state.books.size) { "书籍标识重复" }
        state.books.forEach { book ->
            require(book.id.matches(bookIdPattern)) { "书籍标识无效" }
            require(book.fingerprint.isBlank() || book.fingerprint.matches(fingerprintPattern)) { "书籍指纹无效" }
            require(book.sourceName.length <= 160 && book.sourceName.none(Char::isISOControl)) { "书籍来源文件名无效" }
            require(book.bytes in 1..BookStorage.MAX_BYTES) { "书籍原件大小无效" }
            require(book.characters in 1..BackupArchive.MAX_BOOK_TEXT_CHARS && book.chapters in 1..book.characters) { "书籍正文元数据无效" }
            require(book.progress in 0..book.characters) { "书籍阅读进度无效" }
            book.bookmarks.forEach { bookmark ->
                require(bookmark.id.isNotBlank() && bookmark.offset in 0..book.characters) { "书签状态无效" }
            }
        }
        require(state.days.size <= 90 && state.days.all { it.day.matches(dayPattern) && it.seconds >= 0 }) {
            "阅读统计状态无效"
        }
        require(state.lastBookId == null || state.books.any { it.id == state.lastBookId }) { "最近阅读书籍无效" }
    }

    fun readAndValidateIndex(
        zip: InputStream,
        output: OutputStream?,
        limit: Long,
        budget: BackupArchive.ExpansionBudget,
        book: Book,
        storageRoot: File,
        availableSpace: (File) -> Long
    ): BackupArchive.IndexMetrics {
        val entry = BackupArchive.boundedEntry(zip, output, limit, budget, storageRoot, availableSpace)
        try {
            val reader = BufferedReader(InputStreamReader(entry, BackupArchive.strictUtf8Decoder()), 8192)
            val length = BackupArchive.boundedLine(reader, 32)?.toIntOrNull() ?: error("索引长度无效")
            require(length == book.characters)
            require(BackupArchive.boundedLine(reader, 32) == "[chapters]") { "索引章节区段无效" }

            var previousEnd = 0
            repeat(book.chapters) { index ->
                val line = BackupArchive.boundedLine(reader, BackupArchive.MAX_INDEX_LINE_CHARS) ?: error("索引章节不完整")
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
            require(BackupArchive.boundedLine(reader, 32) == "[checkpoints]") { "索引偏移区段无效" }

            val maximumCheckpointCount = ((book.characters.toLong() + 4095L) / 4096L + 1L).toInt()
            val checkpoints = ArrayList<Pair<Int, Long>>(maximumCheckpointCount)
            var previousChars = -1
            var previousBytes = -1L
            while (true) {
                val line = BackupArchive.boundedLine(reader, 64) ?: break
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
            return BackupArchive.IndexMetrics(previousBytes)
        } finally {
            output?.close()
        }
    }

    private fun validatePreferencesJson(preferences: JSONObject) {
        requireString(preferences, "display")
        require(preferences.getString("display") in displayModes) { "显示主题无效" }
        requireString(preferences, "font")
        require(preferences.getString("font") in fontModes) { "字体无效" }
        requireString(preferences, "tapMode")
        require(preferences.getString("tapMode") in tapModes) { "翻页方式无效" }
        requireString(preferences, "sort")
        require(preferences.getString("sort") in sortModes) { "排序方式无效" }
        require(integerField(preferences, "textSize") in 12L..26L) { "字号无效" }
        val lineSpacing = numberField(preferences, "lineSpacing")
        require(lineSpacing.isFinite() && lineSpacing in 1.0..2.0) { "行距无效" }
        require(integerField(preferences, "readingSpeed") in 60L..900L) { "阅读速度无效" }
        listOf("cleanTypography", "keepScreenOn", "haptics", "autoAdvance").forEach { key ->
            require(preferences.get(key) is Boolean) { "偏好设置字段无效：$key" }
        }

        if (preferences.has("textAlign")) {
            requireString(preferences, "textAlign")
            require(preferences.getString("textAlign") in textAlignModes) { "文本对齐方式无效" }
        }
        if (preferences.has("letterSpacingEm")) {
            val spacing = numberField(preferences, "letterSpacingEm")
            require(spacing.isFinite() && spacing in 0.0..0.12) { "字距无效" }
        }
        if (preferences.has("enhancedClean")) {
            require(preferences.get("enhancedClean") is Boolean) { "偏好设置字段无效：enhancedClean" }
        }
        if (preferences.has("dailyGoalMinutes")) {
            require(integerField(preferences, "dailyGoalMinutes") in 5L..240L) { "每日目标无效" }
        }
        if (preferences.has("autoScrollSpeed")) {
            require(integerField(preferences, "autoScrollSpeed") in 12L..120L) { "滚屏速度无效" }
        }
        if (preferences.has("brightness")) {
            val brightness = integerField(preferences, "brightness")
            require(brightness == 0L || brightness in 10L..100L) { "屏幕亮度无效" }
        }
    }

    private fun validateDaysJson(json: JSONObject) {
        val days = json.getJSONArray("days")
        require(days.length() <= 90) { "阅读统计条目过多" }
        val seenDays = HashSet<String>()
        for (index in 0 until days.length()) {
            val day = days.getJSONObject(index)
            requireString(day, "day")
            val dayText = day.getString("day")
            require(dayText.matches(dayPattern) && seenDays.add(dayText)) { "阅读统计日期无效或重复" }
            require(integerField(day, "seconds") >= 0L) { "阅读统计时长无效" }
        }
    }

    private fun validateBooksJson(json: JSONObject) {
        val books = json.getJSONArray("books")
        for (index in 0 until books.length()) {
            val book = books.getJSONObject(index)
            listOf("id", "title", "author", "format", "fingerprint").forEach { requireString(book, it) }
            if (book.has("sourceName")) {
                requireString(book, "sourceName")
                val sourceName = book.getString("sourceName")
                require(sourceName.length <= 160 && sourceName.none(Char::isISOControl)) { "书籍来源文件名字段无效" }
            }
            if (book.has("pinned")) {
                require(book.get("pinned") is Boolean) { "书籍置顶字段无效" }
            }
            if (book.has("finished")) {
                require(book.get("finished") is Boolean) { "书籍读完状态字段无效" }
            }
            listOf("bytes", "characters", "chapters", "progress", "addedAt", "openedAt").forEach { integerField(book, it) }
            val bookmarks = book.getJSONArray("bookmarks")
            for (bookmarkIndex in 0 until bookmarks.length()) {
                val bookmark = bookmarks.getJSONObject(bookmarkIndex)
                listOf("id", "label").forEach { requireString(bookmark, it) }
                listOf("offset", "createdAt").forEach { integerField(bookmark, it) }
                if (bookmark.has("note")) {
                    requireString(bookmark, "note")
                }
            }
        }
    }

    private fun requireString(json: JSONObject, key: String) {
        require(json.get(key) is String) { "备份状态字段无效：$key" }
    }

    private fun integerField(json: JSONObject, key: String): Long {
        val number = json.get(key) as? Number ?: error("备份状态数字字段无效：$key")
        return try {
            BigDecimal(number.toString()).longValueExact()
        } catch (error: ArithmeticException) {
            throw IllegalArgumentException("备份状态数字字段无效：$key", error)
        } catch (error: NumberFormatException) {
            throw IllegalArgumentException("备份状态数字字段无效：$key", error)
        }
    }

    private fun numberField(json: JSONObject, key: String): Double {
        val number = json.get(key) as? Number ?: error("备份状态数字字段无效：$key")
        return number.toDouble()
    }
}
