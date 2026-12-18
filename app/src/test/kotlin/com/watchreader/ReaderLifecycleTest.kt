package com.watchreader

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import com.watchreader.app.OpenBook
import com.watchreader.app.RsvpScreen
import com.watchreader.core.Book
import com.watchreader.core.Preferences
import com.watchreader.device.GearVibration
import com.watchreader.reading.ReadingSessionTracker
import com.watchreader.text.DocumentBuilder
import com.watchreader.text.TextDocument
import com.watchreader.ui.WatchTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w233dp-h233dp-round")
@LooperMode(LooperMode.Mode.PAUSED)
class ReaderLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var document: TextDocument

    @Before fun setUp() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val dir = temporary.newFolder()
        DocumentBuilder.write("第一段话。\n\n第二段话。", dir)
        document = TextDocument.load(dir)
    }

    @After fun tearDown() {
        activity.pause().stop().destroy()
        document.close()
    }

    @Test fun sessionTrackerExcludesBackgroundAndScreenOffTime() {
        val tracker = ReadingSessionTracker()
        assertFalse(tracker.isActive())

        tracker.onResume(1_000L)
        assertTrue(tracker.isActive())

        // 前台阅读 15 秒后切后台/息屏
        assertEquals(15L, tracker.onPauseOrStop(16_000L))
        assertFalse(tracker.isActive())

        // 息屏后再次触发 ON_STOP 或 onDispose，幂等返回 0
        assertEquals(0L, tracker.onPauseOrStop(120_000L))

        // 亮屏回到前台重新计时，25 秒后退出
        tracker.onResume(300_000L)
        assertEquals(25L, tracker.onPauseOrStop(325_000L))

        // 异常超长段截断到 1800 秒上限
        tracker.onResume(400_000L)
        assertEquals(1800L, tracker.onPauseOrStop(4_000_000L))
    }

    @Test fun rsvpFlushesPositionOnLifecyclePause() {
        val book = Book("life-book", "Life", format = "TXT", bytes = 20, characters = 20, chapters = 1, progress = 0)
        val positions = mutableListOf<Int>()
        val crown = MutableSharedFlow<Float>()
        val vibration = GearVibration(24, {}, {})

        activity.get().setContent {
            WatchTheme(dark = true) {
                RsvpScreen(
                    open = OpenBook(book, document),
                    prefs = Preferences(readingSpeed = 240),
                    crown = crown,
                    vibration = vibration,
                    pad = PaddingValues(0.dp),
                    active = true,
                    wait = { kotlinx.coroutines.awaitCancellation() },
                    onPositionChange = { positions += it }
                )
            }
        }
        compose.waitForIdle()
        positions.clear()

        activity.pause()
        compose.waitForIdle()

        assertTrue("切后台 ON_PAUSE 时应立即触发位置落盘回调", positions.isNotEmpty())
    }
}
