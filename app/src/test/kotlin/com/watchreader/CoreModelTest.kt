package com.watchreader

import com.watchreader.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreModelTest {
    @Test fun boundedPreferencesClampUnsafeValues() {
        val p = Preferences(
            textSize = 99,
            lineSpacing = -1f,
            readingSpeed = 5000,
            letterSpacingEm = 1.5f,
            dailyGoalMinutes = 999,
            autoScrollSpeed = 2,
            brightness = 150
        ).bounded()
        assertEquals(26, p.textSize)
        assertEquals(1f, p.lineSpacing)
        assertEquals(900, p.readingSpeed)
        assertEquals(0.12f, p.letterSpacingEm, 0.0001f)
        assertEquals(240, p.dailyGoalMinutes)
        assertEquals(12, p.autoScrollSpeed)
        assertEquals(100, p.brightness)

        assertEquals(0, Preferences(brightness = 5).bounded().brightness)
        assertEquals(-1f, Preferences(brightness = 0).screenBrightnessOverride(), 0.0001f)
        assertEquals(0.45f, Preferences(brightness = 45).screenBrightnessOverride(), 0.0001f)
    }

    @Test fun stateCodecRoundTripsExtendedPreferencesAndBookFlags() {
        val state = LibraryState(
            books = listOf(
                Book(
                    id = "a",
                    title = "潮声",
                    author = "作者",
                    format = "EPUB",
                    fingerprint = "0".repeat(64),
                    bytes = 12,
                    characters = 40,
                    chapters = 7,
                    bookmarks = listOf(Bookmark(offset = 8, label = "喜欢", note = "夜读段落")),
                    pinned = true,
                    finished = true
                )
            ),
            preferences = Preferences(
                display = DisplayMode.NIGHT_RED,
                font = FontMode.SERIF,
                textSize = 20,
                textAlign = TextAlignMode.JUSTIFY,
                letterSpacingEm = 0.04f,
                enhancedClean = true,
                dailyGoalMinutes = 30,
                autoScrollSpeed = 48,
                brightness = 45
            ),
            days = listOf(DailyReading("2026-12-15", 120))
        )
        assertEquals(state, StateCodec.decode(StateCodec.encode(state)))
    }

    @Test fun pinnedBooksAlwaysComeFirstAndFilterRespectsFinishedStatus() {
        val books = listOf(
            Book("1", "B-Book", author = "Alice", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 100, openedAt = 30L, finished = true),
            Book("2", "A-Book", author = "Bob", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 20, openedAt = 10L, pinned = true),
            Book("3", "C-Book", author = "Charlie", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 50, openedAt = 20L)
        )
        assertEquals(listOf("2", "1", "3"), BookSorting.sort(books, SortMode.RECENT, ShelfFilter.ALL).map { it.id })
        assertEquals(listOf("2", "3"), BookSorting.sort(books, SortMode.RECENT, ShelfFilter.UNFINISHED).map { it.id })
        assertEquals(listOf("1"), BookSorting.sort(books, SortMode.RECENT, ShelfFilter.FINISHED).map { it.id })
        assertEquals(listOf("2"), BookSorting.sort(books, SortMode.RECENT, ShelfFilter.ALL, query = "bob").map { it.id })
        assertEquals(listOf("1"), BookSorting.sort(books, SortMode.RECENT, ShelfFilter.FINISHED, query = "B-book").map { it.id })
        assertTrue(BookSorting.sort(books, SortMode.RECENT, ShelfFilter.UNFINISHED, query = "alice").isEmpty())
    }

    @Test fun librarySearchWithProgressReportsScanProgressAndCapsTotalHits() {
        val books = listOf(
            Book("b1", "Book1", format = "TXT", bytes = 10, characters = 100, chapters = 1),
            Book("b2", "Book2", format = "TXT", bytes = 10, characters = 100, chapters = 1)
        )
        val progressEvents = mutableListOf<SearchProgress>()
        val hits = LibrarySearch.searchStreamWithProgress(
            books = books,
            query = "keyword",
            maxTotalHits = 3,
            searchBody = { book, _ ->
                if (book.id == "b1") listOf(1 to "k1", 2 to "k2") else listOf(3 to "k3", 4 to "k4")
            },
            onProgress = { progressEvents.add(it) },
            onUpdate = {}
        )
        assertEquals(3, hits.size)
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(2, progressEvents.last().totalBooks)
        assertTrue(progressEvents.last().truncated)
    }

    @Test fun stateCodecRoundTripsBookmarksAndPreferences() {
        val state = LibraryState(
            books = listOf(Book("a", "潮声", "作者", "TXT", "0".repeat(64), 12, 40, 7, bookmarks = listOf(Bookmark(offset = 8, label = "喜欢")))),
            preferences = Preferences(display = DisplayMode.DARK, font = FontMode.MONO, textSize = 22),
            days = listOf(DailyReading("2026-12-15", 120))
        )
        assertEquals(state, StateCodec.decode(StateCodec.encode(state)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidStateIsNotSilentlyReplacedWithAnEmptyLibrary() {
        StateCodec.decode("{broken")
    }

    @Test fun stateCodecDefaultsMissingBrightnessAndRejectsOutOfRange() {
        val encoded = StateCodec.encode(LibraryState(preferences = Preferences(brightness = 45)))
        val withoutBrightness = encoded.replace("\"brightness\":45,", "")
            .replace(",\"brightness\":45", "")
        assertEquals(0, StateCodec.decode(withoutBrightness).preferences.brightness)

        val invalid = encoded.replace("\"brightness\":45", "\"brightness\":5")
        val failed = runCatching { StateCodec.decode(invalid) }.exceptionOrNull()
        assertTrue(failed is IllegalArgumentException)
    }

    @Test fun shelfSortOrdersRecentTitleAndProgress() {
        val books = listOf(
            Book("1", "B-Book", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 80, openedAt = 10L),
            Book("2", "A-Book", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 20, openedAt = 30L),
            Book("3", "C-Book", format = "TXT", bytes = 10, characters = 100, chapters = 1, progress = 50, openedAt = 20L)
        )
        assertEquals(listOf("2", "3", "1"), BookSorting.sort(books, SortMode.RECENT).map { it.id })
        assertEquals(listOf("2", "1", "3"), BookSorting.sort(books, SortMode.TITLE).map { it.id })
        assertEquals(listOf("1", "3", "2"), BookSorting.sort(books, SortMode.PROGRESS).map { it.id })
    }

    @Test fun bookPercentDoesNotReportCompletedBeforeFullLength() {
        val almostDone = Book("b1", "Almost", format = "TXT", bytes = 1000, characters = 1000, chapters = 1, progress = 999)
        val completed = Book("b2", "Done", format = "TXT", bytes = 1000, characters = 1000, chapters = 1, progress = 1000)
        val empty = Book("b3", "Empty", format = "TXT", bytes = 1, characters = 0, chapters = 1, progress = 10)
        val negative = Book("b4", "Neg", format = "TXT", bytes = 100, characters = 100, chapters = 1, progress = -5)

        assertEquals(99, almostDone.percent)
        assertEquals(100, completed.percent)
        assertEquals(0, empty.percent)
        assertEquals(0f, empty.fraction)
        assertEquals(0, negative.percent)
        assertEquals(0f, negative.fraction)
    }

    @Test fun chapterInfoClampsNegativeOffsetsAndComputesLength() {
        val normalized = ChapterInfo("  第一章  ", -10, 50).normalized()
        assertEquals("第一章", normalized.title)
        assertEquals(0, normalized.safeStart)
        assertEquals(50, normalized.safeEnd)
        assertEquals(50, normalized.length)
        assertTrue(normalized.contains(0))
        assertTrue(normalized.contains(50))
        assertFalse(normalized.contains(51))

        val reversed = ChapterInfo("末章", 80, 40).normalized()
        assertEquals(80, reversed.safeStart)
        assertEquals(80, reversed.safeEnd)
        assertEquals(0, reversed.length)
    }

    @Test fun librarySearchMatchesTitleAuthorAndStreamsIncrementally() {
        val bookA = Book("a", "海底两万里", author = "凡尔纳", format = "TXT", bytes = 100, characters = 200, chapters = 2, progress = 15)
        val bookB = Book("b", "三体", author = "刘慈欣", format = "EPUB", bytes = 100, characters = 200, chapters = 2, progress = 0)
        val snapshots = mutableListOf<List<SearchHit>>()

        val hitsByAuthor = LibrarySearch.searchStream(
            books = listOf(bookA, bookB),
            query = "凡尔纳",
            searchBody = { _, _ -> emptyList() },
            onUpdate = { snapshots.add(it) }
        )

        assertEquals(1, hitsByAuthor.size)
        assertEquals("a", hitsByAuthor.first().bookId)
        assertEquals(15, hitsByAuthor.first().offset)
        assertTrue(hitsByAuthor.first().context.contains("凡尔纳"))
        assertEquals(1, snapshots.size)

        snapshots.clear()
        val hitsByTitleAndBody = LibrarySearch.searchStream(
            books = listOf(bookA, bookB),
            query = "三体",
            searchBody = { book, _ -> if (book.id == "b") listOf(42 to "三体世界") else emptyList() },
            onUpdate = { snapshots.add(it) }
        )

        assertEquals(2, hitsByTitleAndBody.size)
        assertEquals(1, snapshots.size)
        assertEquals(0, LibrarySearch.searchStream(listOf(bookA), "a", searchBody = { _, _ -> emptyList() }, onUpdate = {}).size)
    }

    @Test fun messageQueuePreservesImportantErrorsAndQueuesSubsequentMessages() {
        val queue = MessageQueue()
        assertNull(queue.currentText())

        assertEquals("已导入 1 本", queue.enqueue("已导入 1 本", important = false))
        assertEquals("读取失败", queue.enqueue("读取失败", important = true))
        assertEquals("读取失败", queue.enqueue("普通提示", important = false))
        assertEquals("读取失败", queue.enqueue("读取失败", important = true))

        assertEquals("普通提示", queue.dismiss())
        assertNull(queue.dismiss())
    }
}
