package com.watchreader.ui

import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.wear.compose.material3.Text
import com.watchreader.app.WristActivity
import com.watchreader.core.DisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w233dp-h233dp-round")
@LooperMode(LooperMode.Mode.PAUSED)
class WatchWindowSystemBarsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun isWatchDarkDisplayMatchesDisplayModePolicy() {
        assertFalse(isWatchDarkDisplay(DisplayMode.LIGHT, systemDark = false))
        assertFalse(isWatchDarkDisplay(DisplayMode.LIGHT, systemDark = true))
        assertTrue(isWatchDarkDisplay(DisplayMode.DARK, systemDark = false))
        assertTrue(isWatchDarkDisplay(DisplayMode.DARK, systemDark = true))
        assertTrue(isWatchDarkDisplay(DisplayMode.NIGHT_RED, systemDark = false))
        assertTrue(isWatchDarkDisplay(DisplayMode.NIGHT_RED, systemDark = true))
        assertFalse(isWatchDarkDisplay(DisplayMode.SYSTEM, systemDark = false))
        assertTrue(isWatchDarkDisplay(DisplayMode.SYSTEM, systemDark = true))
    }

    @Test
    fun wristActivityEnablesEdgeToEdgeAndHidesWatchSystemBars() {
        val controller = Robolectric.buildActivity(WristActivity::class.java).setup()
        try {
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            val window = controller.get().window
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)

            assertEquals(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                insetsController.systemBarsBehavior
            )
            assertFalse(window.isNavigationBarContrastEnforced)
            assertEquals(
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,
                window.attributes.layoutInDisplayCutoutMode
            )
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun watchThemeAppliesLightAndDarkSystemBarAppearance() {
        val lightController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = lightController.get()
            activity.setContent {
                WatchTheme(displayMode = DisplayMode.LIGHT) {
                    Text("LIGHT")
                }
            }
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertTrue(insets.isAppearanceLightStatusBars)
            assertTrue(insets.isAppearanceLightNavigationBars)
            assertEquals(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                insets.systemBarsBehavior
            )
        } finally {
            lightController.pause().stop().destroy()
        }

        val darkController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = darkController.get()
            // 先置亮色标志，再验证 NIGHT_RED 主题会主动清回深色系统栏外观。
            val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            insets.isAppearanceLightStatusBars = true
            insets.isAppearanceLightNavigationBars = true
            val modeState = mutableStateOf(DisplayMode.NIGHT_RED)
            activity.setContent {
                WatchTheme(displayMode = modeState.value) {
                    Text(modeState.value.name)
                }
            }
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            compose.onNodeWithText("NIGHT_RED").assertIsDisplayed()
            assertFalse(insets.isAppearanceLightStatusBars)
            assertFalse(insets.isAppearanceLightNavigationBars)
            assertEquals(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                insets.systemBarsBehavior
            )
        } finally {
            darkController.pause().stop().destroy()
        }
    }
}
