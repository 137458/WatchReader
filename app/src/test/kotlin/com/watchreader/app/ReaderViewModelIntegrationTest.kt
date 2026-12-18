package com.watchreader.app

import android.app.Application
import com.watchreader.core.Book
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = ReaderViewModelIntegrationTest.IsolatedApplication::class)
class ReaderViewModelIntegrationTest {
    private lateinit var app: Application
    private lateinit var model: ReaderViewModel

    @Before fun setUp() {
        IsolatedApplication.directoryName = "vm-int-${UUID.randomUUID()}"
        app = RuntimeEnvironment.getApplication()
        model = ReaderViewModel(app)
    }

    private fun importSync(name: String, content: String): Book = runBlocking {
        val temp = File(app.cacheDir, name).apply { writeText(content, Charsets.UTF_8) }
        model.importStagedFileBlocking(name, temp)
    }

    private suspend fun awaitBook(bookId: String): Book = withTimeout(5_000) {
        while (true) {
            ShadowLooper.idleMainLooper()
            val found = model.state.value.books.firstOrNull { it.id == bookId }
            if (found != null) return@withTimeout found
            delay(20)
        }
        error("unreachable")
    }

    private suspend fun awaitBookCondition(bookId: String, predicate: (Book) -> Boolean): Book = withTimeout(5_000) {
        while (true) {
            ShadowLooper.idleMainLooper()
            val found = model.state.value.books.firstOrNull { it.id == bookId }
            if (found != null && predicate(found)) return@withTimeout found
            delay(20)
        }
        error("unreachable")
    }

    @Test fun addBookmarkExtractsCleanFirstLineSnippetAndSupportsNote() = runBlocking {
        val book = importSync("snippet.txt", "第一章 海边\n   春风吹拂着青草，夜色温柔。\n第二段继续。")
        model.open(book).join()

        val offset = "第一章 海边\n   ".length
        model.addBookmark(book.id, offset, note = "开篇景色").join()

        val updated = awaitBookCondition(book.id) { it.bookmarks.isNotEmpty() }
        val bookmark = updated.bookmarks.single()
        assertTrue("自动摘要应包含首行干净文本: ${bookmark.label}", bookmark.label.contains("春风吹拂着青草"))
        assertEquals("开篇景色", bookmark.note)
    }

    @Test fun reachingBookEndMarksFinishedOnceAndAllowsManualToggle() = runBlocking {
        val book = importSync("finish.txt", "短篇故事正文共二十余字结尾在此。")
        model.savePosition(book.id, book.characters).join()

        val afterFinish = awaitBookCondition(book.id) { it.finished }
        assertTrue("到达全书末尾应自动标记为已读完", afterFinish.finished)

        model.toggleFinished(book.id).join()
        val afterManualUnread = awaitBookCondition(book.id) { !it.finished }
        assertFalse("应支持手动切换回未读状态", afterManualUnread.finished)

        // 已经在末尾重新触发 savePosition(characters) 不应覆盖用户手动改回的未读标记
        model.savePosition(book.id, book.characters).join()
        delay(50)
        ShadowLooper.idleMainLooper()
        val persisted = awaitBook(book.id)
        assertFalse(persisted.finished)
    }

    @Test fun togglePinPersistsWithoutChangingLastBookId() = runBlocking {
        val first = importSync("first.txt", "第一本正文内容足够长。")
        val second = importSync("second.txt", "第二本正文内容足够长。")
        val beforeLast = withTimeout(5_000) {
            while (model.state.value.books.size < 2) {
                ShadowLooper.idleMainLooper()
                delay(20)
            }
            model.state.value.lastBookId
        }
        assertEquals(second.id, beforeLast)

        model.togglePin(first.id).join()
        val updated = awaitBookCondition(first.id) { it.pinned }
        assertTrue("置顶操作应持久化 pinned=true", updated.pinned)
        assertEquals(beforeLast, model.state.value.lastBookId)
    }

    @Test fun deleteBookBlocksSubsequentSavePositionRaceAndRemoteDeleteClosesOpenedBook() = runBlocking {
        val book = importSync("race.txt", "竞态测试正文内容。")
        model.open(book).join()
        assertNotNull(model.opened.value)

        val ops = model.createTransferLibraryOps()
        assertEquals(1, ops.listBooks().size)
        assertNotNull(ops.openBookSource(book.id))

        assertTrue(ops.deleteBook(book.id))
        assertNull("远程删书必须同步关闭当前打开会话", model.opened.value)

        // 模拟 ReaderScreen 退出时延迟落盘
        model.savePosition(book.id, 3).join()
        delay(50)
        val booksAfter = model.state.first().books
        assertTrue("删书后的延迟 savePosition 不得让已删书籍重新写入或恢复", booksAfter.none { it.id == book.id })
    }

    @Test fun scopedSearchFiltersSingleBookAndReportsProgress() = runBlocking {
        val bookA = importSync("a.txt", "甲书里包含特定关键词星辰大海。")
        val bookB = importSync("b.txt", "乙书里也包含特定关键词星辰大海。")

        model.search("星辰大海", bookId = bookA.id)
        val finalHits = withTimeout(3_000) { model.search.first { it.isNotEmpty() } }
        val finalProgress = model.searchProgress.value

        assertEquals(bookA.id, model.searchBookId.value)
        assertTrue(finalHits.all { it.bookId == bookA.id })
        assertTrue(finalHits.none { it.bookId == bookB.id })
        assertEquals(1, finalProgress.totalBooks)
        assertEquals(1, finalProgress.scannedBooks)
    }

    @Test fun updateBookmarkNotePersistsTrimmedValueAndAllowsClearing() = runBlocking {
        val book = importSync("note.txt", "第一章\n海风穿过窗户，带来淡淡盐味。")
        model.open(book).join()
        model.addBookmark(book.id, 4, label = "海风").join()
        val markId = awaitBookCondition(book.id) { it.bookmarks.isNotEmpty() }.bookmarks.single().id

        model.updateBookmarkNote(book.id, markId, "  夜读喜欢这句  ").join()
        val withNote = awaitBookCondition(book.id) { it.bookmarks.single().note == "夜读喜欢这句" }
        assertEquals("夜读喜欢这句", withNote.bookmarks.single().note)

        model.updateBookmarkNote(book.id, markId, "   ").join()
        val cleared = awaitBookCondition(book.id) { it.bookmarks.single().note.isEmpty() }
        assertEquals("", cleared.bookmarks.single().note)
    }

    @Test fun recordReadingEmitsGoalReachedEventOncePerCrossing() = runBlocking {
        val events = mutableListOf<Unit>()
        val job = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            model.goalReachedEvents.collect { events.add(it) }
        }
        try {
            model.recordReading(14 * 60L).join()
            delay(30)
            assertEquals(0, events.size)

            model.recordReading(60L).join()
            withTimeout(2_000) {
                while (events.isEmpty()) delay(15)
            }
            assertEquals(1, events.size)

            model.recordReading(120L).join()
            delay(50)
            assertEquals(1, events.size)
        } finally {
            job.cancel()
        }
    }

    class IsolatedApplication : Application() {
        override fun getFilesDir(): File =
            File(super.getFilesDir(), directoryName).apply { check(isDirectory || mkdirs()) }

        companion object {
            var directoryName = "vm-int"
        }
    }
}
