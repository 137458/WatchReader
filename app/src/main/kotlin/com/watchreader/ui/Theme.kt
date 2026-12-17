package com.watchreader.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.MotionScheme

internal object WatchMotion {
    const val DUR_PAGE_ENTER = 300
    const val DUR_FADE_IN = 200
    const val DUR_FADE_OUT = 150
    const val DUR_CONTENT_CHANGE = 200
    const val DUR_CONTENT_EXIT = 100
}

private val Dark = darkColorScheme(
    primary = Color(0xFF91CEFF),
    onPrimary = Color(0xFF00344D),
    primaryContainer = Color(0xFF164D6B),
    onPrimaryContainer = Color(0xFFC9E7FF),
    inversePrimary = Color(0xFF00638F),
    secondary = Color(0xFF70D9BA),
    onSecondary = Color(0xFF00382C),
    secondaryContainer = Color(0xFF125143),
    onSecondaryContainer = Color(0xFF8CF5D5),
    tertiary = Color(0xFFFFCA68),
    onTertiary = Color(0xFF402D00),
    tertiaryContainer = Color(0xFF5C4300),
    onTertiaryContainer = Color(0xFFFFDEA0),
    background = Color.Black,
    onBackground = Color(0xFFEAF2F8),
    surface = Color(0xFF071923),
    onSurface = Color(0xFFEAF2F8),
    surfaceVariant = Color(0xFF1A2B35),
    onSurfaceVariant = Color(0xFFC0CDD5),
    surfaceTint = Color(0xFF91CEFF),
    inverseSurface = Color(0xFFF6FAFC),
    inverseOnSurface = Color(0xFF101416),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8A9AA5),
    outlineVariant = Color(0xFF414E57),
    scrim = Color.Black,
    surfaceBright = Color(0xFF283A45),
    surfaceDim = Color(0xFF06141B),
    surfaceContainer = Color(0xFF102630),
    surfaceContainerHigh = Color(0xFF192F3A),
    surfaceContainerHighest = Color(0xFF233943),
    surfaceContainerLow = Color(0xFF0B1F29),
    surfaceContainerLowest = Color.Black,
    primaryFixed = Color(0xFFC7E7FF),
    primaryFixedDim = Color(0xFF91CEFF),
    onPrimaryFixed = Color(0xFF001D2C),
    onPrimaryFixedVariant = Color(0xFF003A56),
    secondaryFixed = Color(0xFF89F8D8),
    secondaryFixedDim = Color(0xFF70D9BA),
    onSecondaryFixed = Color(0xFF002019),
    onSecondaryFixedVariant = Color(0xFF004529),
    tertiaryFixed = Color(0xFFFFDEA0),
    tertiaryFixedDim = Color(0xFFFFCA68),
    onTertiaryFixed = Color(0xFF261A00),
    onTertiaryFixedVariant = Color(0xFF402D00)
)

private val Light = lightColorScheme(
    primary = Color(0xFF00638F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC7E7FF),
    onPrimaryContainer = Color(0xFF001D2C),
    inversePrimary = Color(0xFF91CEFF),
    secondary = Color(0xFF006B3A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF89F8D8),
    onSecondaryContainer = Color(0xFF002019),
    tertiary = Color(0xFF745A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDEA0),
    onTertiaryContainer = Color(0xFF261A00),
    background = Color(0xFFF6FAFC),
    onBackground = Color(0xFF101416),
    surface = Color.White,
    onSurface = Color(0xFF101416),
    surfaceVariant = Color(0xFFDCE5EA),
    onSurfaceVariant = Color(0xFF3F484D),
    surfaceTint = Color(0xFF00638F),
    inverseSurface = Color(0xFF101416),
    inverseOnSurface = Color(0xFFF6FAFC),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF6F797F),
    outlineVariant = Color(0xFFC2CCD2),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD5E0E5),
    surfaceContainer = Color(0xFFEDF2F5),
    surfaceContainerHigh = Color(0xFFE6EDF1),
    surfaceContainerHighest = Color(0xFFDEE7EC),
    surfaceContainerLow = Color(0xFFF3F7FA),
    surfaceContainerLowest = Color.White,
    primaryFixed = Color(0xFFC7E7FF),
    primaryFixedDim = Color(0xFF91CEFF),
    onPrimaryFixed = Color(0xFF001D2C),
    onPrimaryFixedVariant = Color(0xFF003A56),
    secondaryFixed = Color(0xFF89F8D8),
    secondaryFixedDim = Color(0xFF70D9BA),
    onSecondaryFixed = Color(0xFF002019),
    onSecondaryFixedVariant = Color(0xFF004529),
    tertiaryFixed = Color(0xFFFFDEA0),
    tertiaryFixedDim = Color(0xFFFFCA68),
    onTertiaryFixed = Color(0xFF261A00),
    onTertiaryFixedVariant = Color(0xFF402D00)
)

internal fun watchColorScheme(dark: Boolean): ColorScheme = if (dark) Dark else Light

@Composable
fun WatchTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = watchColorScheme(dark)
    MaterialTheme(colorScheme = colors) {
        WearMaterialTheme(
            colorScheme = watchWearColorSchemeOf(colors),
            typography = watchWearTypography(),
            shapes = watchWearShapes(),
            motionScheme = MotionScheme.standard()
        ) {
            content()
        }
    }
}
