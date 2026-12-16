package com.watchreader.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialPaletteTest {
    @Test
    fun lightAndDarkSurfaceContainersFollowMaterial3EmphasisOrder() {
        val light = watchColorScheme(dark = false)
        val dark = watchColorScheme(dark = true)

        assertEquals(Color(0xFFF3F7FA), light.surfaceContainerLow)
        assertEquals(Color(0xFF0B1F29), dark.surfaceContainerLow)
        assertOrdered(
            listOf(
                light.surfaceContainerLowest,
                light.surfaceContainerLow,
                light.surfaceContainer,
                light.surfaceContainerHigh,
                light.surfaceContainerHighest
            ),
            descending = true
        )
        assertOrdered(
            listOf(
                dark.surfaceContainerLowest,
                dark.surfaceContainerLow,
                dark.surfaceContainer,
                dark.surfaceContainerHigh,
                dark.surfaceContainerHighest
            ),
            descending = false
        )
    }

    @Test
    fun bothSchemesKeepFixedAccentRolesConsistent() {
        val light = watchColorScheme(dark = false)
        val dark = watchColorScheme(dark = true)

        assertEquals(light.primaryFixed, dark.primaryFixed)
        assertEquals(light.primaryFixedDim, dark.primaryFixedDim)
        assertEquals(light.secondaryFixed, dark.secondaryFixed)
        assertEquals(light.secondaryFixedDim, dark.secondaryFixedDim)
        assertEquals(light.tertiaryFixed, dark.tertiaryFixed)
        assertEquals(light.tertiaryFixedDim, dark.tertiaryFixedDim)
    }

    @Test
    fun wearThemeBridgeUsesStandardMaterial3SemanticColors() {
        listOf(false, true).forEach { dark ->
            val standard = watchColorScheme(dark)
            val wear = watchWearColorSchemeOf(standard)

            assertEquals(standard.primary, wear.primary)
            assertEquals(standard.primaryContainer, wear.primaryContainer)
            assertEquals(standard.secondary, wear.secondary)
            assertEquals(standard.tertiary, wear.tertiary)
            assertEquals(standard.surfaceContainerLow, wear.surfaceContainerLow)
            assertEquals(standard.onSurfaceVariant, wear.onSurfaceVariant)
            assertEquals(standard.error, wear.error)
            assertNotEquals(standard.primary, wear.primaryDim)
        }
    }

    @Test
    fun allTextColorRolesMeetNormalTextContrastInBothSchemes() {
        listOf(watchColorScheme(dark = false), watchColorScheme(dark = true))
            .forEachIndexed { index, scheme ->
                readablePairs(scheme).forEach { (name, foreground, background) ->
                    assertTrue(
                        "scheme $index $name contrast=${contrast(foreground, background)}",
                        contrast(foreground, background) >= 4.5
                    )
                }
            }
    }
}

private fun readablePairs(scheme: ColorScheme) = listOf(
    Triple("primary", scheme.onPrimary, scheme.primary),
    Triple("primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer),
    Triple("secondary", scheme.onSecondary, scheme.secondary),
    Triple("secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer),
    Triple("tertiary", scheme.onTertiary, scheme.tertiary),
    Triple("tertiaryContainer", scheme.onTertiaryContainer, scheme.tertiaryContainer),
    Triple("background", scheme.onBackground, scheme.background),
    Triple("surface", scheme.onSurface, scheme.surface),
    Triple("surfaceVariant", scheme.onSurfaceVariant, scheme.surfaceVariant),
    Triple("error", scheme.onError, scheme.error),
    Triple("errorContainer", scheme.onErrorContainer, scheme.errorContainer),
    Triple("inverseSurface", scheme.inverseOnSurface, scheme.inverseSurface),
    Triple("primaryFixed", scheme.onPrimaryFixed, scheme.primaryFixed),
    Triple("primaryFixedVariant", scheme.onPrimaryFixedVariant, scheme.primaryFixed),
    Triple("secondaryFixed", scheme.onSecondaryFixed, scheme.secondaryFixed),
    Triple("secondaryFixedVariant", scheme.onSecondaryFixedVariant, scheme.secondaryFixed),
    Triple("tertiaryFixed", scheme.onTertiaryFixed, scheme.tertiaryFixed),
    Triple("tertiaryFixedVariant", scheme.onTertiaryFixedVariant, scheme.tertiaryFixed)
)

private fun assertOrdered(colors: List<Color>, descending: Boolean) {
    colors.zipWithNext().forEach { (first, second) ->
        val firstLuminance = first.wcagLuminance()
        val secondLuminance = second.wcagLuminance()
        val order = if (descending) firstLuminance >= secondLuminance else firstLuminance <= secondLuminance
        assertTrue("surface container order is inconsistent", order)
    }
}

private fun contrast(foreground: Color, background: Color): Double {
    val first = foreground.wcagLuminance()
    val second = background.wcagLuminance()
    return (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
}

private fun Color.wcagLuminance(): Double {
    fun linearize(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linearize(red) + 0.7152 * linearize(green) + 0.0722 * linearize(blue)
}
