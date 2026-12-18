package com.watchreader

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Text
import com.watchreader.app.OpenBook
import com.watchreader.app.RsvpScreen
import com.watchreader.core.Book
import com.watchreader.core.Preferences
import com.watchreader.device.GearVibration
import com.watchreader.text.DocumentBuilder
import com.watchreader.text.TextDocument
import com.watchreader.ui.WatchTheme
import kotlinx.coroutines.CompletableDeferred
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
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w233dp-h233dp-round")
@LooperMode(LooperMode.Mode.PAUSED)
class RsvpVisibilityTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var document: TextDocument

    @Before fun createHost() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val directory = temporary.newFolder()
        DocumentBuilder.write("one two three four", directory)
        document = TextDocument.load(directory)
    }

    @After fun destroyHost() {
        activity.pause().stop().destroy()
        document.close()
    }

    @Test fun coveredReaderWaitsAndResumesAtTheNextWord() {
        val timer = ManualTimer()
        showReader(initiallyActive = false, timer = timer)

        compose.onNodeWithText("one").assertIsDisplayed()
        compose.onNodeWithText("two").assertDoesNotExist()
        assertEquals(0, timer.count())

        compose.onNodeWithText("显示闪读").assertIsDisplayed().performClick()
        compose.onNodeWithText("遮挡闪读").assertIsDisplayed()
        compose.waitUntil { timer.count() == 1 }
        assertEquals(1_000L, timer.duration(0))
        timer.release(0)
        compose.waitUntil { timer.count() == 2 }

        compose.onNodeWithText("two").assertIsDisplayed()
        compose.onNodeWithText("one").assertDoesNotExist()
    }

    @Test fun coveringAnActiveReaderStopsFurtherWordAdvance() {
        val timer = ManualTimer()
        showReader(initiallyActive = true, timer = timer)
        compose.waitUntil { timer.count() == 1 }
        timer.release(0)
        compose.waitUntil { timer.count() == 2 }
        compose.onNodeWithText("two").assertIsDisplayed()

        compose.onNodeWithText("遮挡闪读").assertIsDisplayed().performClick()
        compose.onNodeWithText("显示闪读").assertIsDisplayed()
        compose.waitUntil { timer.cancelledWaits() == 1 }

        compose.onNodeWithText("two").assertIsDisplayed()
        compose.onNodeWithText("three").assertDoesNotExist()
        compose.onNodeWithText("four").assertDoesNotExist()
    }

    @Test fun showsSessionPositionAndAnExplicitReturnToReaderAction() {
        val timer = ManualTimer()
        val returnedToReader = AtomicBoolean()
        showReader(initiallyActive = false, timer = timer, onBack = { returnedToReader.set(true) })

        compose.onNodeWithText("1 / 4").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回正文").assertIsDisplayed().performClick()
        assertTrue(returnedToReader.get())
    }

    @Test fun advancesAcross64KbWindowAndReportsTokenPosition() {
        val dir = temporary.newFolder("cross-window")
        val content = "first " + " ".repeat(65530) + "second"
        DocumentBuilder.write(content, dir)
        val largeDoc = TextDocument.load(dir)
        try {
            val timer = ManualTimer()
            val positions = mutableListOf<Int>()
            val book = Book("large-rsvp", "Large", format = "TXT", bytes = content.length.toLong(), characters = content.length, chapters = 1)
            val vibration = GearVibration(24, {}, {})
            val crown = MutableSharedFlow<Float>()
            activity.get().setContent {
                WatchTheme(dark = true) {
                    RsvpScreen(
                        open = OpenBook(book, largeDoc),
                        prefs = Preferences(readingSpeed = 60),
                        crown = crown,
                        vibration = vibration,
                        pad = PaddingValues(0.dp),
                        active = true,
                        wait = timer::wait,
                        onPositionChange = { positions += it }
                    )
                }
            }
            compose.waitForIdle()
            compose.onNodeWithText("first").assertIsDisplayed()
            compose.waitUntil { timer.count() == 1 }
            timer.release(0)
            compose.waitUntil { timer.count() == 2 }
            compose.onNodeWithText("second").assertIsDisplayed()
            assertTrue("应回写跨窗后的 Token 起始偏移", positions.any { it >= 65536 })
        } finally {
            largeDoc.close()
        }
    }

    @Test fun updatesDisplayedRateWhenExternalPreferencesChange() {
        val timer = ManualTimer()
        val book = Book("speed-book", "Speed", format = "TXT", bytes = 18, characters = 18, chapters = 1)
        val vibration = GearVibration(24, {}, {})
        val crown = MutableSharedFlow<Float>()
        activity.get().setContent {
            var speed by remember { mutableStateOf(240) }
            WatchTheme(dark = true) {
                Column {
                    Text(
                        "加速",
                        Modifier.clickable(role = Role.Button) { speed = 420 }
                    )
                    RsvpScreen(
                        open = OpenBook(book, document),
                        prefs = Preferences(readingSpeed = speed),
                        crown = crown,
                        vibration = vibration,
                        pad = PaddingValues(0.dp),
                        active = false,
                        wait = timer::wait
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("240 WPM").assertIsDisplayed()
        compose.onNodeWithText("加速").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("420 WPM").assertIsDisplayed()
    }

    private fun showReader(initiallyActive: Boolean, timer: ManualTimer, onBack: () -> Unit = {}) {
        val book = Book("rsvp-book", "RSVP", format = "TXT", bytes = 18, characters = 18, chapters = 1)
        val vibration = GearVibration(24, {}, {})
        val crown = MutableSharedFlow<Float>()
        activity.get().setContent {
            var active by remember { mutableStateOf(initiallyActive) }
            WatchTheme(dark = true) {
                Column {
                    Text(
                        if (active) "遮挡闪读" else "显示闪读",
                        Modifier.clickable(role = Role.Button) { active = !active }
                    )
                    RsvpScreen(
                        OpenBook(book, document),
                        Preferences(readingSpeed = 60),
                        crown,
                        vibration,
                        PaddingValues(0.dp),
                        onBack = onBack,
                        active = active,
                        wait = timer::wait
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("one").assertIsDisplayed()
    }

    private class ManualTimer {
        private val gates = ConcurrentLinkedQueue<CompletableDeferred<Unit>>()
        private val durations = ConcurrentLinkedQueue<Long>()
        private val count = AtomicInteger()
        private val cancellations = AtomicInteger()

        suspend fun wait(durationMillis: Long) {
            val gate = CompletableDeferred<Unit>()
            durations.add(durationMillis)
            gates.add(gate)
            count.incrementAndGet()
            try {
                gate.await()
            } finally {
                if (!gate.isCompleted) cancellations.incrementAndGet()
            }
        }

        fun count(): Int = count.get()
        fun cancelledWaits(): Int = cancellations.get()
        fun duration(index: Int): Long = durations.elementAt(index)
        fun gate(index: Int): CompletableDeferred<Unit> = gates.elementAt(index)
        fun release(index: Int) { gate(index).complete(Unit) }
    }
}
