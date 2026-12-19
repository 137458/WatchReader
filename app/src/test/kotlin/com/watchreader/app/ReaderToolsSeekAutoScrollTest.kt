package com.watchreader.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.watchreader.core.Book
import com.watchreader.core.DisplayMode
import com.watchreader.core.Preferences
import com.watchreader.core.TextAlignMode
import com.watchreader.device.GearVibration
import com.watchreader.text.DocumentBuilder
import com.watchreader.text.TextDocument
import com.watchreader.ui.WatchTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w233dp-h233dp-round", application = ReaderToolsSeekAutoScrollTest.IsolatedApplication::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ReaderToolsSeekAutoScrollTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var document: TextDocument

    @Before fun setUp() {
        IsolatedApplication.directoryName = "reader-ui-${UUID.randomUUID()}"
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val dir = temporary.newFolder()
        val content = buildString {
            append("第一章 起风\n")
            repeat(60) { append("这是第一章的测试阅读段落，用于检验自动滚屏与快速寻道定位。\n") }
            append("第二章 远航\n")
            repeat(60) { append("这是第二章的海面航行文字内容，用于确认章节跳转与百分比预览。\n") }
        }
        DocumentBuilder.write(content, dir)
        document = TextDocument.load(dir)
    }

    @After fun tearDown() {
        activity.pause().stop().destroy()
        document.close()
    }

    @Test fun seekOverlaySupportsChapterStepCancelAndConfirmJump() {
        val vm = ReaderViewModel(activity.get().application)
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val book = Book("seek-book", "寻道测试", format = "TXT", bytes = 2000, characters = document.index.length, chapters = document.index.chapters.size)
        var currentPos by mutableIntStateOf(0)
        var searchTriggered = 0

        activity.get().setContent {
            WatchTheme(displayMode = DisplayMode.NIGHT_RED) {
                var showTools by remember { mutableStateOf(false) }
                Reader(
                    open = OpenBook(book, document),
                    prefs = Preferences(
                        display = DisplayMode.NIGHT_RED,
                        textAlign = TextAlignMode.JUSTIFY,
                        letterSpacingEm = 0.03f,
                        enhancedClean = true
                    ),
                    crown = crown,
                    vibration = vibration,
                    model = vm,
                    pad = PaddingValues(horizontal = 24.dp, vertical = 40.dp),
                    requestedOffset = 0,
                    onPositionChange = { currentPos = it },
                    showTools = showTools,
                    setShowTools = { showTools = it },
                    chapters = {},
                    bookmarks = {},
                    rsvp = {},
                    onSearchInBook = { searchTriggered++ }
                )
            }
        }
        compose.waitForIdle()

        // 长按正文打开工具，进入快速寻道并步进到下一章，点击取消应保持位置不变
        compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具").assertIsDisplayed().performTouchInput { longClick() }
        scrollToolsUntilDisplayed(crown, "快速寻道")
        compose.onNodeWithText("快速寻道").performClick()
        compose.mainClock.advanceTimeBy(350)
        compose.waitForIdle()

        scrollCrownListUntilDisplayed(crown, "下一章")
        compose.onNodeWithText("下一章").assertIsDisplayed().performClick()
        scrollCrownListUntilDisplayed(crown, "取消")
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(350)
        compose.waitForIdle()
        assertEquals(0, currentPos)

        // 再次长按打开寻道，通过表冠滚动并步进到下一章后确认跳转
        compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具").assertIsDisplayed().performTouchInput { longClick() }
        scrollToolsUntilDisplayed(crown, "快速寻道")
        compose.onNodeWithText("快速寻道").performClick()
        compose.mainClock.advanceTimeBy(350)
        compose.waitForIdle()
        scrollCrownListUntilDisplayed(crown, "下一章")
        compose.onNodeWithText("下一章").assertIsDisplayed().performClick()
        scrollCrownListUntilDisplayed(crown, "跳转")
        compose.onNodeWithText("跳转").assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(350)
        compose.waitForIdle()

        assertTrue("确认寻道跳转后偏移量应前进到第二章区域: $currentPos", currentPos > 0)

        // 长按打开工具触发书内搜索
        compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具").assertIsDisplayed().performTouchInput { longClick() }
        scrollToolsUntilDisplayed(crown, "书内搜索")
        compose.onNodeWithText("书内搜索").performClick()
        assertEquals(1, searchTriggered)
    }

    @Test fun autoScrollTogglesAndStopsOnTapOrLifecyclePause() {
        val vm = ReaderViewModel(activity.get().application)
        val crown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
        val vibration = GearVibration(24, {}, {})
        val book = Book("scroll-book", "滚屏测试", format = "TXT", bytes = 2000, characters = document.index.length, chapters = document.index.chapters.size)

        activity.get().setContent {
            WatchTheme(displayMode = DisplayMode.DARK) {
                var showTools by remember { mutableStateOf(false) }
                Reader(
                    open = OpenBook(book, document),
                    prefs = Preferences(autoScrollSpeed = 48),
                    crown = crown,
                    vibration = vibration,
                    model = vm,
                    pad = PaddingValues(horizontal = 24.dp, vertical = 40.dp),
                    requestedOffset = 0,
                    onPositionChange = {},
                    showTools = showTools,
                    setShowTools = { showTools = it },
                    chapters = {},
                    bookmarks = {},
                    rsvp = {}
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具").assertIsDisplayed().performTouchInput { longClick() }
        scrollToolsUntilDisplayed(crown, "自动滚屏")

        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("自动滚屏").assertIsDisplayed().performClick()
            repeat(28) {
                compose.mainClock.advanceTimeByFrame()
                ShadowLooper.idleMainLooper()
            }

            compose.onNodeWithText("滚屏中 · 点按暂停").assertIsDisplayed()
            compose.onNodeWithContentDescription("自动滚屏中，点按暂停；长按打开阅读工具").performClick()
            repeat(18) {
                compose.mainClock.advanceTimeByFrame()
                ShadowLooper.idleMainLooper()
            }
            assertTrue(compose.onAllNodesWithText("滚屏中 · 点按暂停").fetchSemanticsNodes().isEmpty())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()

        // 重新开启后切后台应自动停表
        compose.onNodeWithContentDescription("阅读正文，长按打开阅读工具").assertIsDisplayed().performTouchInput { longClick() }
        scrollToolsUntilDisplayed(crown, "自动滚屏")

        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("自动滚屏").assertIsDisplayed().performClick()
            repeat(28) {
                compose.mainClock.advanceTimeByFrame()
                ShadowLooper.idleMainLooper()
            }
            compose.onNodeWithText("滚屏中 · 点按暂停").assertIsDisplayed()

            activity.pause()
            repeat(18) {
                compose.mainClock.advanceTimeByFrame()
                ShadowLooper.idleMainLooper()
            }
            activity.resume()
            repeat(18) {
                compose.mainClock.advanceTimeByFrame()
                ShadowLooper.idleMainLooper()
            }
            assertTrue("切后台 ON_PAUSE 时自动滚屏必须立即停表省电", compose.onAllNodesWithText("滚屏中 · 点按暂停").fetchSemanticsNodes().isEmpty())
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun isNodeDisplayed(text: String): Boolean = try {
        compose.onNodeWithText(text).assertIsDisplayed()
        true
    } catch (_: AssertionError) {
        false
    }

    private fun scrollToolsUntilDisplayed(crown: MutableSharedFlow<Float>, text: String) {
        compose.waitForIdle()
        compose.waitUntil { compose.onAllNodesWithText("阅读工具").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil { crown.subscriptionCount.value == 1 }
        repeat(20) {
            if (isNodeDisplayed(text)) return
            compose.runOnIdle { crown.tryEmit(300f) }
            compose.waitForIdle()
        }
    }

    private fun scrollCrownListUntilDisplayed(crown: MutableSharedFlow<Float>, text: String) {
        compose.waitForIdle()
        compose.waitUntil { crown.subscriptionCount.value == 1 }
        repeat(24) {
            if (isNodeDisplayed(text)) return
            compose.runOnIdle { crown.tryEmit(240f) }
            compose.waitForIdle()
        }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    class IsolatedApplication : Application() {
        override fun getFilesDir(): File =
            File(super.getFilesDir(), directoryName).apply { check(isDirectory || mkdirs()) }

        companion object {
            var directoryName = "reader-ui"
        }
    }
}
