package com.watchreader.app

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import com.watchreader.core.FontMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ReaderFontResolverTest {
    @Test
    fun candidatePathsPreferChineseSerifAndKeepNotoSerifCjkFallback() {
        val paths = CjkSerifFont.CANDIDATE_PATHS
        assertTrue(paths.size >= 2)
        assertTrue(paths.none { it.contains("DroidSansFallback", ignoreCase = true) })
        val fallbackIndex = paths.indexOf("/system/fonts/NotoSerifCJK-Regular.ttc")
        assertTrue("NotoSerifCJK-Regular.ttc should exist as fallback", fallbackIndex > 0)
    }

    @Test
    fun findFirstReadableFontPathSelectsEarliestReadableCandidate() {
        val candidates = listOf(
            "/system/fonts/Missing-1.otf",
            "/system/fonts/Preferred-Song.otf",
            "/system/fonts/NotoSerifCJK-Regular.ttc"
        )
        val matched = CjkSerifFont.findFirstReadableFontPath(candidates) { path ->
            path != "/system/fonts/Missing-1.otf"
        }
        assertEquals("/system/fonts/Preferred-Song.otf", matched)

        val noneMatched = CjkSerifFont.findFirstReadableFontPath(candidates) { false }
        assertNull(noneMatched)
    }

    @Test
    fun resolveCustomSerifFamilyReturnsNullSilentlyWhenNoFontFileExists() {
        val family = CjkSerifFont.resolveCustomSerifFamily(
            paths = listOf("/non/existent/Song.otf", "/system/fonts/NotoSerifCJK-Regular.ttc"),
            isReadableFile = { false },
            typefaceLoader = { error("should not attempt load when unreadable") }
        )
        assertNull(family)
        assertEquals(FontFamily.Serif, resolveReaderFontFamily(FontMode.SERIF, customSerif = null))
    }

    @Test
    fun resolveCustomSerifFamilyHandlesBrokenFontAndFallsBackToNextReadable() {
        val brokenOnly = CjkSerifFont.resolveCustomSerifFamily(
            paths = listOf("/broken/Song.otf"),
            isReadableFile = { true },
            typefaceLoader = { throw RuntimeException("corrupt font") }
        )
        assertNull(brokenOnly)

        val recovered = CjkSerifFont.resolveCustomSerifFamily(
            paths = listOf("/broken/Song.otf", "/good/NotoSerifCJK-Regular.ttc"),
            isReadableFile = { true },
            typefaceLoader = { path ->
                if (path == "/broken/Song.otf") throw IllegalStateException("corrupt")
                Typeface.SERIF
            }
        )
        assertNotNull(recovered)
        assertNotEquals(FontFamily.Serif, recovered)
    }

    @Test
    fun resolveReaderFontFamilyMapsAllFontModesWithCustomAndFallbackSerif() {
        val customSerif = FontFamily(Typeface.SERIF)

        assertEquals(FontFamily.SansSerif, resolveReaderFontFamily(FontMode.SANS, customSerif = customSerif))
        assertEquals(FontFamily.Monospace, resolveReaderFontFamily(FontMode.MONO, customSerif = customSerif))
        assertEquals(customSerif, resolveReaderFontFamily(FontMode.SERIF, customSerif = customSerif))
        assertEquals(FontFamily.Serif, resolveReaderFontFamily(FontMode.SERIF, customSerif = null))
    }
}
