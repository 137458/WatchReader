package com.watchreader

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import com.watchreader.app.ReaderViewModel
import com.watchreader.app.WristActivity
import org.junit.After
import org.junit.Assert.assertNull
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
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w233dp-h233dp-round", application = WristInputTest.IsolatedApplication::class)
@LooperMode(LooperMode.Mode.PAUSED)
class WristInputTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<WristActivity>
    private lateinit var model: ReaderViewModel

    @Before fun launchEmptyLibrary() {
        IsolatedApplication.directoryName = "wrist-input-${UUID.randomUUID()}"
        activity = Robolectric.buildActivity(WristActivity::class.java).setup()
        model = ViewModelProvider(activity.get())[ReaderViewModel::class.java]
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 5_000) { model.stateLoaded.value }
        compose.waitForIdle()
        assertNull(model.message.value)
        compose.onNodeWithText("WatchReader").assertIsDisplayed()
    }

    @After fun destroyHost() {
        activity.pause().stop().destroy()
    }

    @Test fun rotaryEventsScrollEmptyShelfToRestoreAndBack() {
        scrollEmptyShelfWithCrown(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 20f, -20f)
    }

    @Test fun mouseStyleCrownEventsScrollEmptyShelfToRestoreAndBack() {
        scrollEmptyShelfWithCrown(InputDevice.SOURCE_MOUSE, MotionEvent.AXIS_VSCROLL, -20f, 20f)
    }

    @Test fun populatedShelfCrownScrollsThroughBooksInBothDirections() {
        val imports = List(12) { index ->
            val title = "书目 ${index.toString().padStart(2, '0')}"
            val source = "$title\n${"正文内容\n".repeat(24)}".toByteArray(Charsets.UTF_8)
            model.importStream("$title.txt", ByteArrayInputStream(source))
        }
        compose.waitUntil(timeoutMillis = 15_000) { imports.all { it.isCompleted } }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(
            "message=${model.message.value}, progress=${model.progress.value}, loaded=${model.stateLoaded.value}",
            12,
            model.state.value.books.size
        )
        model.clearMessage()
        compose.waitForIdle()

        val ordered = model.state.value.books.sortedByDescending { it.openedAt }
        val topTitle = ordered.first().title
        val bottomTitle = ordered.last().title
        compose.waitUntil(timeoutMillis = 5_000) { activity.get().crown.subscriptionCount.value == 1 }
        compose.onNodeWithText(topTitle).assertIsDisplayed()
        val rotarySteps = scrollUntilDisplayed(
            InputDevice.SOURCE_ROTARY_ENCODER,
            MotionEvent.AXIS_SCROLL,
            20f,
            bottomTitle
        )
        org.junit.Assert.assertEquals(1, activity.get().crown.subscriptionCount.value)
        compose.onNodeWithText(topTitle).assertIsNotDisplayed()

        repeat(rotarySteps) {
            dispatchBurst(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, -20f, 1)
        }
        awaitDisplayed(topTitle)
        org.junit.Assert.assertEquals(1, activity.get().crown.subscriptionCount.value)
        compose.onNodeWithText(bottomTitle).assertIsNotDisplayed()

        val mouseSteps = scrollUntilDisplayed(
            InputDevice.SOURCE_MOUSE,
            MotionEvent.AXIS_VSCROLL,
            -20f,
            bottomTitle
        )
        compose.onNodeWithText(topTitle).assertIsNotDisplayed()

        repeat(mouseSteps) {
            dispatchBurst(InputDevice.SOURCE_MOUSE, MotionEvent.AXIS_VSCROLL, 20f, 1)
        }
        awaitDisplayed(topTitle)
        compose.onNodeWithText(bottomTitle).assertIsNotDisplayed()
    }

    @Test fun settingsKeepAVisibleTitleAndReachableListEnd() {
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("保持亮屏").assertIsDisplayed()

        dispatchBurst(InputDevice.SOURCE_MOUSE, MotionEvent.AXIS_VSCROLL, -20f, 180)
        compose.onNodeWithText("恢复").assertIsDisplayed()
        compose.onNodeWithText("保持亮屏").assertIsNotDisplayed()

        dispatchBurst(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, -20f, 180)
        compose.onNodeWithText("设置").assertIsDisplayed()
        compose.onNodeWithText("保持亮屏").assertIsDisplayed()
    }

    @Test fun transferPageUsesContinuousCrownScrolling() {
        compose.onNodeWithText("传书").performClick()
        awaitDisplayed("开启服务")
        compose.waitUntil(timeoutMillis = 5_000) {
            activity.get().crown.subscriptionCount.value == 1
        }

        val steps = scrollUntilDisplayed(
            InputDevice.SOURCE_ROTARY_ENCODER,
            MotionEvent.AXIS_SCROLL,
            20f,
            "返回书架"
        )
        compose.onNodeWithText("返回书架").assertIsDisplayed()

        repeat(steps + 4) {
            dispatchBurst(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, -20f, 1)
        }
        awaitDisplayed("无线传书")
        compose.onNodeWithText("无线传书").assertIsDisplayed()
    }

    @Test fun emptyShelfHasNoDiscreteCrownCueAndKeepsContinuousScrolling() {
        assertTrue(
            "统一表冠滚动模式下空书架不应再显示离散焦轮提示",
            compose.onAllNodes(androidx.compose.ui.test.hasText("表冠·", substring = true))
                .fetchSemanticsNodes().isEmpty()
        )
        assertEquals(1, activity.get().crown.subscriptionCount.value)
        scrollUntilDisplayed(
            InputDevice.SOURCE_ROTARY_ENCODER,
            MotionEvent.AXIS_SCROLL,
            20f,
            "恢复"
        )
        compose.onNodeWithText("恢复").assertIsDisplayed()
    }

    @Test fun populatedShelfCrownCanScrollUpToTopHeader() {
        val imports = List(8) { index ->
            val title = "顶栏书目 ${index.toString().padStart(2, '0')}"
            val source = "$title\n${"正文\n".repeat(16)}".toByteArray(Charsets.UTF_8)
            model.importStream("$title.txt", ByteArrayInputStream(source))
        }
        compose.waitUntil(timeoutMillis = 15_000) { imports.all { it.isCompleted } }
        compose.waitForIdle()
        model.clearMessage()
        compose.waitForIdle()

        val ordered = model.state.value.books.sortedByDescending { it.openedAt }
        scrollUntilDisplayed(
            InputDevice.SOURCE_ROTARY_ENCODER,
            MotionEvent.AXIS_SCROLL,
            20f,
            ordered.last().title
        )
        dispatchBurst(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, -20f, 60)

        awaitDisplayed("WatchReader")
        compose.onNodeWithText("WatchReader").assertIsDisplayed()
    }

    @Test fun settingsExposeSpacingTapAndSortPreferences() {
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("保持亮屏").assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            !model.state.value.preferences.keepScreenOn
        }

        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "行距")
        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "宽松")
        compose.onNodeWithText("宽松").assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            kotlin.math.abs(model.state.value.preferences.lineSpacing - 1.6f) < 0.01f
        }

        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "点按翻页")
        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "上下翻页")
        compose.onNodeWithText("上下翻页").assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            model.state.value.preferences.tapMode == com.watchreader.core.TapMode.VERTICAL
        }

        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "书架排序")
        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "阅读进度")
        compose.onNodeWithText("阅读进度").assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            model.state.value.preferences.sort == com.watchreader.core.SortMode.PROGRESS
        }
    }

    @Test fun emptyShelfScrollsDirectlyToSettingsAndRestore() {
        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "恢复")
        compose.onNodeWithText("恢复").assertIsDisplayed()

        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, -2f, "设置")
        compose.onNodeWithText("设置").assertIsDisplayed().performClick()
        awaitDisplayed("保持亮屏")
        compose.onNodeWithText("保持亮屏").assertIsDisplayed()
    }

    @Test fun populatedShelfExposesTransferAndSettingsNearTopWithoutScrollingToBottom() {
        val imports = List(8) { index ->
            val title = "置顶书目 ${index.toString().padStart(2, '0')}"
            val source = "$title\n${"正文\n".repeat(16)}".toByteArray(Charsets.UTF_8)
            model.importStream("$title.txt", ByteArrayInputStream(source))
        }
        compose.waitUntil(timeoutMillis = 15_000) { imports.all { it.isCompleted } }
        compose.waitForIdle()
        model.clearMessage()
        compose.waitForIdle()

        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 20f, "传书")
        compose.onNodeWithText("传书").assertIsDisplayed()
        compose.onNodeWithText("设置").assertIsDisplayed().performClick()
        awaitDisplayed("保持亮屏")
    }

    @Test fun settingsDisplaysWeeklyReadingSummaryCard() {
        compose.onNodeWithText("设置").performClick()
        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 2f, "今日阅读")
        compose.onNodeWithText("今日阅读").assertIsDisplayed()
    }

    @Test fun searchShowsLoadingInsteadOfEmptyStateDuringDebounceAndMatchesTitle() {
        val source = "星海航路\n这是一段宇宙航行正文内容。".toByteArray(Charsets.UTF_8)
        val importJob = model.importStream("星海航路.txt", ByteArrayInputStream(source))
        compose.waitUntil(timeoutMillis = 10_000) { importJob.isCompleted }
        compose.waitForIdle()
        model.clearMessage()
        compose.waitForIdle()

        scrollUntilDisplayed(InputDevice.SOURCE_ROTARY_ENCODER, MotionEvent.AXIS_SCROLL, 20f, "搜索")
        compose.onNodeWithText("搜索").performClick()
        compose.onNodeWithText("书名、作者或关键词…").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("宇宙航行")
        compose.waitForIdle()
        compose.onNodeWithText("没有匹配内容").assertDoesNotExist()

        compose.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            model.search.value.isNotEmpty()
        }
        compose.waitForIdle()
        awaitDisplayed("星海航路")
    }

    private fun scrollEmptyShelfWithCrown(source: Int, axis: Int, downValue: Float, upValue: Float) {
        assertEquals(1, activity.get().crown.subscriptionCount.value)
        compose.onNodeWithText("恢复").assertIsNotDisplayed()

        val downSteps = scrollUntilDisplayed(source, axis, downValue, "恢复")
        compose.onNodeWithText("恢复").assertIsDisplayed()
        compose.onNodeWithText("WatchReader").assertIsNotDisplayed()

        repeat(downSteps + 8) {
            dispatchBurst(source, axis, upValue, 1)
        }
        awaitDisplayed("WatchReader")
        compose.onNodeWithText("WatchReader").assertIsDisplayed()
        compose.onNodeWithText("恢复").assertIsNotDisplayed()
    }

    private fun dispatchBurst(source: Int, axis: Int, value: Float, count: Int) {
        compose.runOnIdle {
            repeat(count) {
                val event = scrollEvent(source, axis, value)
                try {
                    assertTrue(activity.get().dispatchGenericMotionEvent(event))
                } finally {
                    event.recycle()
                }
            }
        }
        compose.waitForIdle()
    }

    private fun scrollUntilDisplayed(source: Int, axis: Int, value: Float, text: String): Int {
        repeat(80) { step ->
            dispatchBurst(source, axis, value, 1)
            if (isDisplayed(text)) return step + 1
        }
        throw AssertionError("Crown input did not reveal $text")
    }

    private fun awaitDisplayed(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            try {
                compose.onNodeWithText(text).assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }

    private fun isDisplayed(text: String): Boolean =
        try {
            compose.onNodeWithText(text).assertIsDisplayed()
            true
        } catch (_: AssertionError) {
            false
        }

    private fun scrollEvent(source: Int, axis: Int, value: Float): MotionEvent {
        val now = SystemClock.uptimeMillis()
        val pointer = MotionEvent.PointerProperties().apply { id = 0 }
        val coordinates = MotionEvent.PointerCoords().apply { setAxisValue(axis, value) }
        return MotionEvent.obtain(
            now, now, MotionEvent.ACTION_SCROLL, 1,
            arrayOf(pointer), arrayOf(coordinates),
            0, 0, 1f, 1f, 0, 0, source, 0
        )
    }

    class IsolatedApplication : Application() {
        // The cached AndroidViewModelFactory can retain a prior Application between tests.
        override fun getFilesDir(): File =
            File(super.getFilesDir(), directoryName).apply { check(isDirectory || mkdirs()) }

        companion object {
            var directoryName = "wrist-input"
        }
    }
}
