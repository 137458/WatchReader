package com.watchreader.core

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

object StateCodec {
    private val bookIdPattern = Regex("[A-Za-z0-9_-]{1,80}")
    private val fingerprintPattern = Regex("[0-9a-f]{64}")
    private const val MAX_BOOK_BYTES = 64L * 1024 * 1024
    private const val MAX_BOOK_CHARACTERS = 12_000_000

    fun encode(state: LibraryState): String {
        val root = JSONObject()
        root.put("version", state.version)
        root.put("lastBookId", state.lastBookId)
        root.put("preferences", preferences(state.preferences))
        root.put("days", JSONArray().apply { state.days.forEach { put(JSONObject().put("day", it.day).put("seconds", it.seconds)) } })
        root.put("books", JSONArray().apply {
            state.books.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id); put("title", b.title); put("author", b.author); put("format", b.format); put("fingerprint", b.fingerprint)
                    put("bytes", b.bytes); put("characters", b.characters); put("chapters", b.chapters)
                    put("progress", b.progress); put("addedAt", b.addedAt); put("openedAt", b.openedAt)
                    put("sourceName", b.sourceName)
                    put("pinned", b.pinned)
                    put("finished", b.finished)
                    put("bookmarks", JSONArray().apply { b.bookmarks.forEach { n -> put(JSONObject().put("id", n.id).put("offset", n.offset).put("label", n.label).put("createdAt", n.createdAt).put("note", n.note)) } })
                })
            }
        })
        return root.toString()
    }

    fun decode(value: String?): LibraryState {
        if (value.isNullOrBlank()) return LibraryState()
        try {
            val root = JSONObject(value)
            require(root.optInt("version", -1) == 1) { "书架状态版本无效" }
            val rawPreferences = root.optJSONObject("preferences")
                ?: throw IllegalArgumentException("书架偏好设置无效")
            requireFields(rawPreferences, "display", "font", "textSize", "lineSpacing", "cleanTypography", "keepScreenOn", "haptics", "tapMode", "sort", "readingSpeed", "autoAdvance")
            val rawDays = root.optJSONArray("days")
                ?: throw IllegalArgumentException("阅读统计状态无效")
            require(rawDays.length() <= 90) { "阅读统计条目过多" }
            val rawBooks = root.optJSONArray("books")
                ?: throw IllegalArgumentException("书架状态无效")
            val p = readPreferences(rawPreferences)
            val seenDays = HashSet<String>()
            val days = rawDays.toList {
                requireFields(it, "day", "seconds")
                val day = it.getString("day")
                val seconds = requiredLong(it, "seconds")
                require(day.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && seenDays.add(day) && seconds >= 0) {
                    "阅读统计状态无效"
                }
                DailyReading(day, seconds)
            }
            val ids = HashSet<String>()
            val books = rawBooks.toList { b ->
                requireFields(b, "id", "title", "author", "format", "fingerprint", "bytes", "characters", "chapters", "progress", "addedAt", "openedAt", "bookmarks")
                val id = b.getString("id")
                require(id.matches(bookIdPattern) && ids.add(id)) { "书籍标识无效或重复" }
                val bytes = requiredLong(b, "bytes")
                val characters = requiredInt(b, "characters")
                val chapters = requiredInt(b, "chapters")
                val progress = requiredInt(b, "progress")
                val fingerprint = b.getString("fingerprint")
                require(!b.has("sourceName") || b.get("sourceName") is String) { "书籍来源文件名无效" }
                val sourceName = b.optString("sourceName", "")
                require(sourceName.length <= 160 && sourceName.none(Char::isISOControl)) { "书籍来源文件名无效" }
                require(bytes in 1..MAX_BOOK_BYTES) { "书籍原件大小无效" }
                require(characters in 1..MAX_BOOK_CHARACTERS && chapters in 1..characters) { "书籍正文元数据无效" }
                require(progress in 0..characters) { "书籍阅读进度无效" }
                require(fingerprint.isEmpty() || fingerprint.matches(fingerprintPattern)) { "书籍指纹无效" }
                val pinned = if (b.has("pinned")) requiredBoolean(b, "pinned") else false
                val finished = if (b.has("finished")) requiredBoolean(b, "finished") else false
                Book(
                    id = id, title = b.getString("title"), author = b.getString("author"),
                    format = b.getString("format"), fingerprint = fingerprint, bytes = bytes, characters = characters,
                    chapters = chapters, progress = progress, addedAt = requiredLong(b, "addedAt"),
                    openedAt = requiredLong(b, "openedAt"),
                    sourceName = sourceName,
                    pinned = pinned,
                    finished = finished,
                    bookmarks = b.getJSONArray("bookmarks").toList {
                        requireFields(it, "id", "offset", "label", "createdAt")
                        val bookmarkId = it.getString("id")
                        val offset = requiredInt(it, "offset")
                        require(bookmarkId.isNotBlank() && offset in 0..characters) { "书签状态无效" }
                        val note = if (it.has("note") && !it.isNull("note")) {
                            val rawNote = it.get("note")
                            require(rawNote is String) { "书签备注无效" }
                            rawNote
                        } else ""
                        Bookmark(bookmarkId, offset, it.getString("label"), requiredLong(it, "createdAt"), note)
                    }
                )
            }
            val lastBookId = if (!root.has("lastBookId") || root.isNull("lastBookId")) null
            else root.getString("lastBookId").also { require(it.isNotBlank()) { "最近阅读书籍标识无效" } }
            require(lastBookId == null || books.any { it.id == lastBookId }) { "最近阅读书籍不存在" }
            return LibraryState(books, p, days, lastBookId, root.optInt("version", 1)).normalized()
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("书架状态损坏或格式无效", error)
        }
    }

    private fun requireFields(value: JSONObject, vararg names: String) {
        names.forEach { require(value.has(it) && !value.isNull(it)) { "书架状态字段缺失: $it" } }
    }

    private fun preferences(p: Preferences) = JSONObject().apply {
        put("display", p.display.name); put("font", p.font.name); put("textSize", p.textSize)
        put("lineSpacing", p.lineSpacing.toDouble()); put("cleanTypography", p.cleanTypography)
        put("keepScreenOn", p.keepScreenOn); put("haptics", p.haptics); put("tapMode", p.tapMode.name)
        put("sort", p.sort.name); put("readingSpeed", p.readingSpeed); put("autoAdvance", p.autoAdvance)
        put("textAlign", p.textAlign.name)
        put("letterSpacingEm", p.letterSpacingEm.toDouble())
        put("enhancedClean", p.enhancedClean)
        put("dailyGoalMinutes", p.dailyGoalMinutes)
        put("autoScrollSpeed", p.autoScrollSpeed)
        put("brightness", p.brightness)
    }

    private fun readPreferences(o: JSONObject) = Preferences(
        display = requiredEnum(o, "display"),
        font = requiredEnum(o, "font"),
        textSize = requiredInt(o, "textSize").also { require(it in 12..26) { "字号无效" } },
        lineSpacing = requiredDouble(o, "lineSpacing").also { require(it.isFinite() && it in 1.0..2.0) { "行距无效" } }.toFloat(),
        cleanTypography = requiredBoolean(o, "cleanTypography"),
        keepScreenOn = requiredBoolean(o, "keepScreenOn"),
        haptics = requiredBoolean(o, "haptics"),
        tapMode = requiredEnum(o, "tapMode"),
        sort = requiredEnum(o, "sort"),
        readingSpeed = requiredInt(o, "readingSpeed").also { require(it in 60..900) { "阅读速度无效" } },
        autoAdvance = requiredBoolean(o, "autoAdvance"),
        textAlign = if (o.has("textAlign")) requiredEnum(o, "textAlign") else TextAlignMode.START,
        letterSpacingEm = if (o.has("letterSpacingEm")) {
            requiredDouble(o, "letterSpacingEm").also { require(it.isFinite() && it in 0.0..0.12) { "字距无效" } }.toFloat()
        } else 0f,
        enhancedClean = if (o.has("enhancedClean")) requiredBoolean(o, "enhancedClean") else false,
        dailyGoalMinutes = if (o.has("dailyGoalMinutes")) {
            requiredInt(o, "dailyGoalMinutes").also { require(it in 5..240) { "每日目标无效" } }
        } else 15,
        autoScrollSpeed = if (o.has("autoScrollSpeed")) {
            requiredInt(o, "autoScrollSpeed").also { require(it in 12..120) { "滚屏速度无效" } }
        } else 36,
        brightness = if (o.has("brightness")) {
            requiredInt(o, "brightness").also { require(it == 0 || it in 10..100) { "屏幕亮度无效" } }
        } else 0
    )

    private inline fun <reified T : Enum<T>> requiredEnum(json: JSONObject, key: String): T =
        enumValueOf(json.getString(key))

    private fun requiredInt(json: JSONObject, key: String): Int {
        val value = requiredLong(json, key)
        require(value in Int.MIN_VALUE..Int.MAX_VALUE) { "书架状态整数越界: $key" }
        return value.toInt()
    }

    private fun requiredLong(json: JSONObject, key: String): Long {
        val value = json.get(key)
        require(value is Number) { "书架状态整数无效: $key" }
        return try {
            BigDecimal(value.toString()).longValueExact()
        } catch (error: ArithmeticException) {
            throw IllegalArgumentException("书架状态整数无效: $key", error)
        } catch (error: NumberFormatException) {
            throw IllegalArgumentException("书架状态整数无效: $key", error)
        }
    }

    private fun requiredDouble(json: JSONObject, key: String): Double {
        val value = json.get(key)
        require(value is Number) { "书架状态数值无效: $key" }
        return value.toDouble()
    }

    private fun requiredBoolean(json: JSONObject, key: String): Boolean {
        val value = json.get(key)
        require(value is Boolean) { "书架状态布尔值无效: $key" }
        return value
    }

    private fun <T> JSONArray?.toList(factory: (JSONObject) -> T): List<T> {
        requireNotNull(this) { "书架状态数组缺失" }
        return buildList {
            for (i in 0 until length()) {
                val value = optJSONObject(i) ?: throw IllegalArgumentException("书架状态数组元素无效")
                add(factory(value))
            }
        }
    }
}
