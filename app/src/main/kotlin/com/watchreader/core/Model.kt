package com.watchreader.core

import java.util.UUID
import kotlin.math.roundToInt

enum class DisplayMode { SYSTEM, LIGHT, DARK, NIGHT_RED }
enum class FontMode { SANS, SERIF, MONO }
enum class TapMode { LEFT_RIGHT, VERTICAL, OFF }
enum class SortMode { RECENT, TITLE, PROGRESS }
enum class TextAlignMode { START, JUSTIFY }
enum class ShelfFilter { ALL, UNFINISHED, FINISHED }

data class Bookmark(
    val id: String = UUID.randomUUID().toString(),
    val offset: Int,
    val label: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val note: String = ""
)

data class Book(
    val id: String,
    val title: String,
    val author: String = "",
    val format: String,
    val fingerprint: String = "",
    val bytes: Long,
    val characters: Int,
    val chapters: Int,
    val progress: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val openedAt: Long = addedAt,
    val bookmarks: List<Bookmark> = emptyList(),
    val sourceName: String = "",
    val pinned: Boolean = false,
    val finished: Boolean = false
) {
    val isFinished: Boolean get() = finished || (characters > 0 && progress >= characters)
    val fraction: Float get() = if (characters <= 0) 0f else (progress.toFloat() / characters).coerceIn(0f, 1f)
    val percent: Int
        get() = when {
            characters <= 0 || progress <= 0 -> 0
            progress >= characters -> 100
            else -> (fraction * 100).roundToInt().coerceIn(0, 99)
        }
}

data class Preferences(
    val display: DisplayMode = DisplayMode.SYSTEM,
    val font: FontMode = FontMode.SANS,
    val textSize: Int = 17,
    val lineSpacing: Float = 1.35f,
    val cleanTypography: Boolean = true,
    val keepScreenOn: Boolean = true,
    val haptics: Boolean = true,
    val tapMode: TapMode = TapMode.LEFT_RIGHT,
    val sort: SortMode = SortMode.RECENT,
    val readingSpeed: Int = 260,
    val autoAdvance: Boolean = false,
    val textAlign: TextAlignMode = TextAlignMode.START,
    val letterSpacingEm: Float = 0f,
    val enhancedClean: Boolean = false,
    val dailyGoalMinutes: Int = 15,
    val autoScrollSpeed: Int = 36,
    val brightness: Int = 0
) {
    /**
     * 换算为 WindowManager.LayoutParams.screenBrightness；0 表示跟随系统（-1f）。
     */
    fun screenBrightnessOverride(): Float {
        return if (brightness < 10) -1f else brightness.coerceIn(10, 100) / 100f
    }

    fun bounded() = copy(
        textSize = textSize.coerceIn(12, 26),
        lineSpacing = lineSpacing.coerceIn(1f, 2f),
        readingSpeed = readingSpeed.coerceIn(60, 900),
        letterSpacingEm = letterSpacingEm.coerceIn(0f, 0.12f),
        dailyGoalMinutes = dailyGoalMinutes.coerceIn(5, 240),
        autoScrollSpeed = autoScrollSpeed.coerceIn(12, 120),
        brightness = if (brightness < 10) 0 else brightness.coerceIn(10, 100)
    )
}

data class DailyReading(val day: String, val seconds: Long)

data class LibraryState(
    val books: List<Book> = emptyList(),
    val preferences: Preferences = Preferences(),
    val days: List<DailyReading> = emptyList(),
    val lastBookId: String? = null,
    val version: Int = 1
) {
    fun normalized(): LibraryState = copy(
        books = books.distinctBy { it.id },
        preferences = preferences.bounded(),
        days = days.distinctBy { it.day }.sortedByDescending { it.day }.take(90)
    )
}

data class ImportProgress(val active: Boolean = false, val label: String = "", val done: Long = 0L, val total: Long = 0L)
data class SearchHit(val bookId: String, val offset: Int, val context: String)
data class ReaderPage(val offset: Int, val text: String, val chapter: ChapterInfo, val progress: Float)
data class ChapterInfo(val title: String, val start: Int, val end: Int) {
    val safeStart: Int get() = start.coerceAtLeast(0)
    val safeEnd: Int get() = end.coerceAtLeast(safeStart)
    val length: Int get() = (safeEnd - safeStart).coerceAtLeast(0)

    fun normalized(): ChapterInfo = copy(
        title = title.trim(),
        start = safeStart,
        end = safeEnd
    )

    fun contains(offset: Int): Boolean = offset in safeStart..safeEnd
}

object BookSorting {
    fun sort(
        books: List<Book>,
        mode: SortMode,
        filter: ShelfFilter = ShelfFilter.ALL,
        query: String = ""
    ): List<Book> {
        val normalizedQuery = query.trim()
        val filtered = when (filter) {
            ShelfFilter.ALL -> books
            ShelfFilter.UNFINISHED -> books.filterNot { it.isFinished }
            ShelfFilter.FINISHED -> books.filter { it.isFinished }
        }.let { list ->
            if (normalizedQuery.isEmpty()) {
                list
            } else {
                list.filter { book ->
                    book.title.contains(normalizedQuery, ignoreCase = true) ||
                        book.author.contains(normalizedQuery, ignoreCase = true)
                }
            }
        }
        val comparator = when (mode) {
            SortMode.RECENT -> compareByDescending<Book> { it.pinned }.thenByDescending { it.openedAt }
            SortMode.TITLE -> compareByDescending<Book> { it.pinned }.thenBy { it.title }
            SortMode.PROGRESS -> compareByDescending<Book> { it.pinned }.thenByDescending { it.fraction }
        }
        return filtered.sortedWith(comparator)
    }
}
