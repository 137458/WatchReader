package com.watchreader

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Text
import com.watchreader.device.GearVibration
import com.watchreader.core.Book
import com.watchreader.core.Bookmark
import com.watchreader.core.DailyReading
import com.watchreader.core.DisplayMode
import com.watchreader.core.ImportProgress
import com.watchreader.core.Preferences
import com.watchreader.core.SearchHit
import com.watchreader.core.SearchProgress
import com.watchreader.core.ShelfFilter
import com.watchreader.app.BookmarkScreen
import com.watchreader.app.Search
import com.watchreader.app.Settings
import com.watchreader.app.Shelf
import com.watchreader.app.TransferScreen
import com.watchreader.transfer.TransferLibraryOps
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchTheme
import com.watchreader.ui.WatchOverlay
import com.watchreader.ui.swipeBack
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w233dp-h233dp-round")
@LooperMode(LooperMode.Mode.PAUSED)
class WatchInteractionTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<ComponentActivity>

    @Before fun createHost() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    }

    @After fun destroyHost() {
        activity.pause().stop().destroy()
    }

    @Test fun searchInputRemainsVisibleWhileCrownScrollsResults() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val books = List(12) { index ->
            Book(
                id = "search-$index",
                title = "Search book $index",
                format = "TXT",
                bytes = 1,
                characters = 1,
                chapters = 1
            )
        }
        val hits = books.mapIndexed { index, book ->
            SearchHit(book.id, index, "Matching passage $index")
        }
        setContent {
            Search(
                query = "match",
                setQuery = {},
                hits = hits,
                books = books,
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                open = { _, _ -> },
                pad = PaddingValues(0.dp)
            )
        }

        compose.onNodeWithText("搜索全书").assertIsDisplayed()
        compose.waitUntil { crown.subscriptionCount.value == 1 }
        compose.runOnIdle { crown.tryEmit(10_000f) }
        compose.waitUntil {
            compose.onAllNodesWithText("Search book 11").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Search book 11").assertIsDisplayed()
        compose.onNodeWithText("搜索全书").assertIsDisplayed()
    }

    @Test fun crownScrollsToLastItemAndBackToFirstItem() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        setContent {
            CrownScalingList(crown, false, vibration, Modifier.size(233.dp)) {
                items(12) { index ->
                    Text("Item $index", Modifier.fillMaxWidth().height(48.dp).testTag("item-$index"))
                }
            }
        }
        compose.onNodeWithTag("item-0").assertIsDisplayed()
        compose.waitUntil { crown.subscriptionCount.value == 1 }

        compose.runOnIdle { crown.tryEmit(10_000f) }
        compose.waitUntil { compose.onAllNodesWithTag("item-11").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("item-11").assertIsDisplayed()
        compose.onNodeWithTag("item-0").assertDoesNotExist()

        compose.runOnIdle { crown.tryEmit(-10_000f) }
        compose.waitUntil { compose.onAllNodesWithTag("item-0").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("item-0").assertIsDisplayed()
        compose.onNodeWithTag("item-11").assertDoesNotExist()
    }

    @Test fun bookshelfCardsScrollToBothEndsWithTheCrown() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val books = List(12) { index ->
            Book(
                id = "book-$index",
                title = "Book $index",
                format = "TXT",
                bytes = 1,
                characters = 1,
                chapters = 1
            )
        }
        setContent {
            Shelf(
                books = books,
                days = emptyList(),
                importing = ImportProgress(),
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                pad = PaddingValues(0.dp),
                import = {},
                search = {},
                settings = {},
                transfer = {},
                backup = {},
                restore = {},
                open = {},
                delete = {},
                state = androidx.wear.compose.foundation.lazy.rememberScalingLazyListState(initialCenterItemIndex = 0)
            )
        }
        compose.onNodeWithText("Book 0").assertIsDisplayed()
        compose.waitUntil { crown.subscriptionCount.value == 1 }

        compose.runOnIdle { crown.tryEmit(10_000f) }
        compose.waitUntil { compose.onAllNodesWithText("Book 11").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Book 11").assertIsDisplayed()

        compose.runOnIdle { crown.tryEmit(-10_000f) }
        compose.waitUntil { compose.onAllNodesWithText("Book 0").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Book 0").assertIsDisplayed()
    }

    @Test fun modalOverlayPublishesItsTitleAsAnAccessibilityPane() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        setContent {
            WatchOverlay(
                title = "导入进度",
                crown = crown,
                hapticsEnabled = false,
                vibration = GearVibration(24, {}, {})
            ) {
                item { Text("正在读取") }
            }
        }

        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "导入进度")
        ).assertIsDisplayed()
        compose.onNodeWithText("正在读取").assertIsDisplayed()
    }

    @Test fun rightSwipeReturnsToShelf() {
        setNavigationContent()

        compose.onNodeWithTag("reader").performTouchInput { swipeRight(durationMillis = 300) }
        compose.mainClock.advanceTimeBy(500)

        compose.onNodeWithTag("shelf").assertIsDisplayed()
        compose.onNodeWithTag("reader").assertDoesNotExist()
    }

    @Test fun verticalSwipeKeepsReaderOpen() {
        setNavigationContent()

        compose.onNodeWithTag("reader").performTouchInput { swipeUp(durationMillis = 300) }
        compose.mainClock.advanceTimeBy(500)

        compose.onNodeWithTag("reader").assertIsDisplayed()
        compose.onNodeWithTag("shelf").assertDoesNotExist()
    }

    @Test fun readerShowsNonOverlappingActionsAndFontTools() {
        val dir = kotlin.io.path.createTempDirectory("reader-ui-test").toFile()
        try {
            com.watchreader.text.DocumentBuilder.write("第一章\n测试正文段落内容", dir)
            val doc = com.watchreader.text.TextDocument.load(dir)
            val app = activity.get().application
            val vm = com.watchreader.app.ReaderViewModel(app)
            val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
            val vibration = GearVibration(24, {}, {})
            val book = Book("reader-1", "测试书", format = "TXT", bytes = 24, characters = doc.index.length, chapters = 1)
            try {
                setContent {
                    var tools by androidx.compose.runtime.remember { mutableStateOf(false) }
                    com.watchreader.app.Reader(
                        open = com.watchreader.app.OpenBook(book, doc),
                        prefs = com.watchreader.core.Preferences(),
                        crown = crown,
                        vibration = vibration,
                        model = vm,
                        pad = PaddingValues(horizontal = 24.dp, vertical = 44.dp),
                        requestedOffset = 0,
                        onPositionChange = {},
                        showTools = tools,
                        setShowTools = { tools = it },
                        chapters = {},
                        bookmarks = {},
                        rsvp = {}
                    )
                }

                // 默认阅读态极简纯净，不常驻底部“书签/工具”按钮；长按正文才弹出工具栏。
                assertTrue(compose.onAllNodesWithText("书签").fetchSemanticsNodes().isEmpty())
                assertTrue(compose.onAllNodesWithText("工具").fetchSemanticsNodes().isEmpty())
                compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具")
                    .assertIsDisplayed()
                    .performTouchInput { longClick() }
                compose.waitForIdle()
                compose.onNodeWithText("阅读工具").assertIsDisplayed()
                compose.onNodeWithText("继续阅读").assertIsDisplayed()
                compose.onNodeWithText("添加书签").assertIsDisplayed().performClick()
                compose.waitForIdle()
                compose.onNodeWithText("已添书签").assertIsDisplayed()
                compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具")
                    .performTouchInput { longClick() }
                compose.waitForIdle()
                compose.waitUntil { crown.subscriptionCount.value == 1 }
                compose.runOnIdle { crown.tryEmit(10_000f) }
                compose.waitUntil {
                    compose.onAllNodesWithText("A+").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("A+").assertIsDisplayed()
                compose.onNodeWithText("A-").assertIsDisplayed()
                compose.runOnIdle { crown.tryEmit(-10_000f) }
                compose.waitUntil {
                    compose.onAllNodesWithText("继续阅读").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("继续阅读").performClick()
                compose.waitForIdle()
                assertTrue(compose.onAllNodesWithText("阅读工具").fetchSemanticsNodes().isEmpty())
            } finally {
                doc.close()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun setNavigationContent() {
        setContent {
            var page by androidx.compose.runtime.remember { mutableStateOf("reader") }
            if (page == "reader") {
                Box(
                    Modifier.size(233.dp).testTag("reader")
                        .swipeBack(enabled = true, navigationKey = page, onBack = { page = "shelf" })
                ) {
                    Text("Reader")
                }
            } else {
                Text("Shelf", Modifier.testTag("shelf"))
            }
        }
    }

    private fun setContent(content: @Composable () -> Unit) {
        activity.get().setContent { WatchTheme(dark = true, content = content) }
        compose.waitForIdle()
    }

    @Test fun emptyShelfShowsAllEightSupportedFormats() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        setContent {
            Shelf(
                books = emptyList(),
                days = emptyList(),
                importing = ImportProgress(),
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                pad = PaddingValues(0.dp),
                import = {},
                search = {},
                settings = {},
                transfer = {},
                backup = {},
                restore = {},
                open = {},
                delete = {}
            )
        }

        compose.waitUntil { crown.subscriptionCount.value == 1 }
        scrollCrownUntilTextFound(crown, "支持 TXT · MD · HTML · FB2 · EPUB · MOBI · PRC · AZW")
        compose.onNodeWithText("支持 TXT · MD · HTML · FB2 · EPUB · MOBI · PRC · AZW").assertIsDisplayed()
    }

    @Test fun shelfFilterPillsFilterBooksAndShowPinAndFinishedBadges() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val normalBook = Book("b1", "普通未读", format = "TXT", bytes = 10, characters = 100, chapters = 1, openedAt = 300L)
        val pinnedBook = Book("b2", "置顶未读", format = "Markdown", bytes = 10, characters = 100, chapters = 1, openedAt = 100L, pinned = true)
        val finishedBook = Book("b3", "已读书籍", format = "AZW", bytes = 10, characters = 100, chapters = 1, progress = 100, openedAt = 200L, finished = true)
        var currentFilter by mutableStateOf(ShelfFilter.ALL)

        setContent {
            Shelf(
                books = listOf(normalBook, pinnedBook, finishedBook),
                days = emptyList(),
                importing = ImportProgress(),
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                pad = PaddingValues(0.dp),
                import = {},
                search = {},
                settings = {},
                transfer = {},
                backup = {},
                restore = {},
                open = {},
                delete = {},
                filter = currentFilter,
                onFilterChange = { currentFilter = it },
                state = androidx.wear.compose.foundation.lazy.rememberScalingLazyListState(initialCenterItemIndex = 0)
            )
        }

        compose.waitUntil { compose.onAllNodesWithText("置顶未读").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("置顶").assertIsDisplayed()
        compose.onNodeWithText("MD").assertIsDisplayed()
        compose.waitUntil { crown.subscriptionCount.value == 1 }
        scrollCrownUntilTextFound(crown, "全部")
        compose.onNodeWithText("全部").assertIsDisplayed()
        compose.onNodeWithText("未读完").assertIsDisplayed()
        compose.onNodeWithText("已读完").assertIsDisplayed()

        compose.onNodeWithText("已读完").performClick()
        compose.waitForIdle()
        assertEquals(ShelfFilter.FINISHED, currentFilter)
        compose.waitUntil { compose.onAllNodesWithText("已读书籍").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("已读书籍").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("普通未读").fetchSemanticsNodes().isEmpty())

        scrollCrownUntilTextFound(crown, "未读完")
        compose.onNodeWithText("未读完").performClick()
        compose.waitForIdle()
        assertEquals(ShelfFilter.UNFINISHED, currentFilter)
        compose.waitUntil { compose.onAllNodesWithText("置顶未读").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("已读书籍").fetchSemanticsNodes().isEmpty())
    }

    @Test fun bookCardLongPressRevealsPinFinishAndDeleteActions() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        var book by mutableStateOf(
            Book("pin-1", "长按测试书", format = "EPUB", bytes = 10, characters = 100, chapters = 1)
        )
        var pinToggled = 0
        var finishToggled = 0
        var deleted = 0

        setContent {
            Shelf(
                books = listOf(book),
                days = emptyList(),
                importing = ImportProgress(),
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                pad = PaddingValues(0.dp),
                import = {},
                search = {},
                settings = {},
                transfer = {},
                backup = {},
                restore = {},
                open = {},
                delete = { deleted++ },
                onTogglePin = {
                    pinToggled++
                    book = book.copy(pinned = !book.pinned)
                },
                onToggleFinished = {
                    finishToggled++
                    book = book.copy(finished = !book.finished)
                },
                state = androidx.wear.compose.foundation.lazy.rememberScalingLazyListState(initialCenterItemIndex = 0)
            )
        }

        compose.waitUntil { compose.onAllNodesWithText("长按测试书").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil { crown.subscriptionCount.value == 1 }
        compose.runOnIdle { crown.tryEmit(160f) }
        compose.waitForIdle()
        compose.onNodeWithText("长按测试书").performTouchInput { longClick() }
        compose.waitForIdle()

        scrollCrownUntilTextFound(crown, "置顶")
        compose.onNodeWithText("置顶").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, pinToggled)

        compose.onNodeWithText("长按测试书").performTouchInput { longClick() }
        compose.waitForIdle()
        scrollCrownUntilTextFound(crown, "取消置顶")
        compose.onNodeWithText("取消置顶").assertIsDisplayed()
        compose.onNodeWithText("标为已读").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, finishToggled)

        compose.onNodeWithText("长按测试书").performTouchInput { longClick() }
        compose.waitForIdle()
        scrollCrownUntilTextFound(crown, "标为未读")
        compose.onNodeWithText("标为未读").assertIsDisplayed()
        compose.onNodeWithText("删除").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, deleted)
    }

    @Test fun searchDisplaysScopedBookChipAndProgressOrTruncatedStatus() {
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val scoped = Book("s1", "三体", format = "TXT", bytes = 10, characters = 100, chapters = 1)
        val hits = listOf(SearchHit("s1", 5, "测试命中上下文"))
        var scopeCleared = 0
        var searchingState by mutableStateOf(true)
        var progressState by mutableStateOf(SearchProgress(scannedBooks = 2, totalBooks = 5, hitCount = 1, truncated = false))

        setContent {
            Search(
                query = "命中",
                setQuery = {},
                hits = hits,
                books = listOf(scoped),
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                open = { _, _ -> },
                pad = PaddingValues(0.dp),
                searching = searchingState,
                searchProgress = progressState,
                scopedBook = scoped,
                onClearScope = { scopeCleared++ }
            )
        }

        compose.onNodeWithText("书内搜索：《三体》").assertIsDisplayed()
        compose.onNodeWithText("切回全库").assertIsDisplayed().performClick()
        assertEquals(1, scopeCleared)
        compose.onNodeWithText("已扫 2/5 本 · 找到 1 处").assertIsDisplayed()

        searchingState = false
        progressState = SearchProgress(scannedBooks = 5, totalBooks = 5, hitCount = 1, truncated = true)
        compose.waitForIdle()
        compose.onNodeWithText("已达显示上限（1 条）").assertIsDisplayed()
    }

    @Test fun settingsExposesNewTypographyOptionsAndGoalReachedCard() {
        val app = activity.get().application
        val vm = com.watchreader.app.ReaderViewModel(app)
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val today = java.time.LocalDate.now().toString()
        val days = listOf(DailyReading(today, 30L * 60L))

        setContent {
            Settings(
                prefs = Preferences(dailyGoalMinutes = 30),
                model = vm,
                hapticsEnabled = false,
                crown = crown,
                vibration = vibration,
                pad = PaddingValues(0.dp),
                backup = {},
                restore = {},
                days = days
            )
        }

        compose.waitUntil { crown.subscriptionCount.value == 1 }
        listOf(
            "增强段落净化",
            "自动规范段首两格缩进",
            "两端对齐",
            "疏朗",
            "夜视",
            "宋体",
            "极速",
            "30 分钟",
            "今日阅读",
            "已达标",
            "1/7天"
        ).forEach { expectedText ->
            scrollCrownUntilTextFound(crown, expectedText)
            compose.onNodeWithText(expectedText).assertIsDisplayed()
        }
    }

    @Test fun bookmarkScreenPrioritizesBookmarkNoteWhileKeepingExcerpt() {
        val dir = kotlin.io.path.createTempDirectory("bookmark-ui-test").toFile()
        try {
            com.watchreader.text.DocumentBuilder.write("第一章\n春风吹过山野，远方灯火微明。", dir)
            val doc = com.watchreader.text.TextDocument.load(dir)
            val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
            val vibration = GearVibration(24, {}, {})
            val book = Book(
                id = "bm-1",
                title = "书签测试",
                format = "TXT",
                bytes = 64,
                characters = doc.index.length,
                chapters = 1,
                bookmarks = listOf(
                    Bookmark(
                        id = "mark-1",
                        offset = 5,
                        label = "伏笔",
                        note = "主角身份首次揭晓"
                    )
                )
            )
            try {
                setContent {
                    BookmarkScreen(
                        open = com.watchreader.app.OpenBook(book, doc),
                        select = {},
                        crown = crown,
                        hapticsEnabled = false,
                        vibration = vibration,
                        pad = PaddingValues(0.dp)
                    )
                }

                compose.onNodeWithText("伏笔").assertIsDisplayed()
                compose.onNodeWithText("主角身份首次揭晓").assertIsDisplayed()
                compose.waitUntil {
                    compose.onAllNodesWithText("春风吹过山野", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("春风吹过山野", substring = true).assertIsDisplayed()
            } finally {
                doc.close()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun watchThemeNightRedProvidesPureBlackAndLowBlueSurface() {
        var m3Background: androidx.compose.ui.graphics.Color? = null
        var wearBackground: androidx.compose.ui.graphics.Color? = null
        activity.get().setContent {
            WatchTheme(displayMode = DisplayMode.NIGHT_RED) {
                m3Background = androidx.compose.material3.MaterialTheme.colorScheme.background
                wearBackground = androidx.wear.compose.material3.MaterialTheme.colorScheme.background
                Text("夜视模式")
            }
        }
        compose.waitForIdle()
        assertEquals(androidx.compose.ui.graphics.Color.Black, m3Background)
        assertEquals(androidx.compose.ui.graphics.Color.Black, wearBackground)
        compose.onNodeWithText("夜视模式").assertIsDisplayed()
    }

    @Test fun transferScreenDisplaysBidirectionalManagementHint() {
        val app = activity.get().application
        val vm = com.watchreader.app.ReaderViewModel(app)
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        setContent {
            TransferScreen(
                model = vm,
                crown = crown,
                hapticsEnabled = false,
                vibration = vibration,
                pad = PaddingValues(0.dp),
                onBack = {},
                libraryOps = object : TransferLibraryOps {},
                onStagedImport = { _, _ -> }
            )
        }
        compose.onNodeWithText("无线传书").assertIsDisplayed()
        compose.onNodeWithText("手机扫码上传或管理书架（下载/删除）；离开此页后服务自动关闭。").assertIsDisplayed()
    }

    @Test fun watchThemeLightSyncsWearContentColorAndRsvpDoesNotOverlapHint() {
        val dir = kotlin.io.path.createTempDirectory("rsvp-light-ui-test").toFile()
        try {
            com.watchreader.text.DocumentBuilder.write("星海 远航", dir)
            val doc = com.watchreader.text.TextDocument.load(dir)
            val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
            val vibration = GearVibration(24, {}, {})
            val book = Book("rsvp-light", "星海", format = "TXT", bytes = 12, characters = doc.index.length, chapters = 1)
            var m3Content: androidx.compose.ui.graphics.Color? = null
            var wearContent: androidx.compose.ui.graphics.Color? = null
            var m3OnBackground: androidx.compose.ui.graphics.Color? = null
            try {
                activity.get().setContent {
                    WatchTheme(displayMode = DisplayMode.LIGHT) {
                        m3OnBackground = androidx.compose.material3.MaterialTheme.colorScheme.onBackground
                        m3Content = androidx.compose.material3.LocalContentColor.current
                        wearContent = androidx.wear.compose.material3.LocalContentColor.current
                        com.watchreader.app.RsvpScreen(
                            open = com.watchreader.app.OpenBook(book, doc),
                            prefs = Preferences(display = DisplayMode.LIGHT, readingSpeed = 240),
                            crown = crown,
                            vibration = vibration,
                            pad = PaddingValues(0.dp),
                            active = false
                        )
                    }
                }
                compose.waitForIdle()
                assertEquals(m3OnBackground, m3Content)
                assertEquals(m3OnBackground, wearContent)
                val wordBounds = compose.onNodeWithTag("rsvp-word", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
                val hintBounds = compose.onNodeWithTag("rsvp-hint", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
                assertTrue(
                    "RSVP word bottom (${wordBounds.bottom}) must stay above hint top (${hintBounds.top})",
                    wordBounds.bottom <= hintBounds.top
                )
                compose.onNodeWithContentDescription("返回正文").assertIsDisplayed()
                compose.onNodeWithContentDescription("回退五词").assertIsDisplayed()
                compose.onNodeWithContentDescription("暂停").assertIsDisplayed().performClick()
                compose.waitForIdle()
                compose.onNodeWithContentDescription("继续").assertIsDisplayed()
            } finally {
                doc.close()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun bookmarkLongPressRequiresConfirmationBeforeDeletingAndDeduplicatesExcerpt() {
        val dir = kotlin.io.path.createTempDirectory("bookmark-confirm-test").toFile()
        try {
            com.watchreader.text.DocumentBuilder.write("第一章 潮汐\n晨雾漫过码头铁锚链。", dir)
            val doc = com.watchreader.text.TextDocument.load(dir)
            val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
            val vibration = GearVibration(24, {}, {})
            val deleted = mutableListOf<String>()
            val book = Book(
                id = "bm-confirm",
                title = "书签确认",
                format = "TXT",
                bytes = 40,
                characters = doc.index.length,
                chapters = 1,
                bookmarks = listOf(Bookmark(id = "m1", offset = 0, label = "第一章 潮汐"))
            )
            try {
                setContent {
                    BookmarkScreen(
                        open = com.watchreader.app.OpenBook(book, doc),
                        select = {},
                        crown = crown,
                        hapticsEnabled = false,
                        vibration = vibration,
                        pad = PaddingValues(0.dp),
                        onDelete = { deleted += it }
                    )
                }
                compose.onNodeWithText("第一章 潮汐").assertIsDisplayed()
                compose.onNodeWithText("晨雾漫过码头铁锚链。", substring = true).assertIsDisplayed()
                compose.onNodeWithText("第一章 潮汐").performTouchInput { longClick() }
                compose.waitForIdle()
                compose.onNodeWithText("取消").assertIsDisplayed().performClick()
                compose.waitForIdle()
                assertTrue(deleted.isEmpty())

                compose.onNodeWithText("第一章 潮汐").performTouchInput { longClick() }
                compose.waitForIdle()
                compose.onNodeWithText("删除").assertIsDisplayed().performClick()
                compose.waitForIdle()
                assertEquals(listOf("m1"), deleted)
            } finally {
                doc.close()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun scrollCrownUntilTextFound(crown: MutableSharedFlow<Float>, text: String) {
        repeat(80) {
            val visible = runCatching {
                compose.onNodeWithText(text).assertIsDisplayed()
            }.isSuccess
            if (visible) return
            compose.runOnIdle { crown.tryEmit(180f) }
            compose.waitForIdle()
        }
    }
}
