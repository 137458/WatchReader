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
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Text
import com.watchreader.device.GearVibration
import com.watchreader.core.Book
import com.watchreader.core.ImportProgress
import com.watchreader.core.SearchHit
import com.watchreader.app.Search
import com.watchreader.app.Shelf
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchTheme
import com.watchreader.ui.WatchOverlay
import com.watchreader.ui.swipeBack
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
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
        val focusCrown = MutableSharedFlow<Float>(extraBufferCapacity = 4)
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
                focusCrown = focusCrown,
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
                state = androidx.wear.compose.foundation.lazy.rememberScalingLazyListState()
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
}
